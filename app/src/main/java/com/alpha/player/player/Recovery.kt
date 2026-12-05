package com.alpha.player.player

import androidx.media3.common.PlaybackException
import kotlin.math.min

enum class ErrorKind {
    NETWORK, SERVER, AUTH, NOT_FOUND, CLEARTEXT, SOURCE, DECODER, BEHIND_LIVE, OTHER,

    /** Refus explicite du fournisseur (HTTP 429 ou 458) : limite de connexions ou blocage temporaire. */
    PROVIDER_LIMIT,
}

/** Traduit un code d'erreur Media3 (+ statut HTTP éventuel) en catégorie exploitable. */
object ErrorClassifier {
    private val CLEARTEXT_HOST = Regex("""Cleartext HTTP traffic to (\S+) not permitted""")

    /** Hôte réellement refusé par la politique réseau (souvent un relais atteint par redirection). */
    fun blockedCleartextHost(error: Throwable?): String? {
        var e = error
        repeat(8) {
            val m = e?.message?.let { CLEARTEXT_HOST.find(it) }
            if (m != null) return m.groupValues[1]
            e = e?.cause ?: return null
        }
        return null
    }

    fun classify(errorCode: Int, httpStatus: Int?): ErrorKind = when (errorCode) {
        PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> ErrorKind.BEHIND_LIVE
        PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED -> ErrorKind.CLEARTEXT
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE -> ErrorKind.NETWORK
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> ErrorKind.NOT_FOUND
        PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> ErrorKind.AUTH
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> when (httpStatus) {
            401, 403 -> ErrorKind.AUTH
            404, 410 -> ErrorKind.NOT_FOUND
            429, 458 -> ErrorKind.PROVIDER_LIMIT
            else -> ErrorKind.SERVER
        }
        PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE -> ErrorKind.SERVER
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED -> ErrorKind.SOURCE
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED,
        PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
        PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED -> ErrorKind.DECODER
        else -> ErrorKind.OTHER
    }
}

enum class RecoveryAction {
    /** Retour au direct sans compter de tentative. */
    RESUME_LIVE,

    /** Nouvelle tentative différée (backoff). */
    RETRY,

    /** Bascule sur l'URL alternative (ex. .ts -> .m3u8). */
    SWITCH_SOURCE,

    /** Abandon avec message explicite. */
    FAIL,
}

/**
 * Décide quoi faire après une erreur. Fonction pure, testée unitairement.
 * @param consecutive nombre d'erreurs consécutives de cette catégorie (celle-ci incluse).
 */
object RecoveryPlanner {
    fun decide(
        kind: ErrorKind,
        isLive: Boolean,
        autoReconnect: Boolean,
        consecutive: Int,
        hasAlternate: Boolean,
    ): RecoveryAction {
        if (kind == ErrorKind.BEHIND_LIVE) return RecoveryAction.RESUME_LIVE
        if (kind == ErrorKind.CLEARTEXT) return RecoveryAction.FAIL
        // Insister face à un refus du fournisseur prolonge le blocage : on s'arrête et on explique.
        if (kind == ErrorKind.PROVIDER_LIMIT) return RecoveryAction.FAIL
        if (!autoReconnect) return RecoveryAction.FAIL
        return when (kind) {
            ErrorKind.DECODER -> when {
                consecutive <= 1 -> RecoveryAction.RETRY
                hasAlternate -> RecoveryAction.SWITCH_SOURCE
                else -> RecoveryAction.FAIL
            }
            ErrorKind.AUTH -> if (consecutive <= 3) RecoveryAction.RETRY else RecoveryAction.FAIL
            ErrorKind.NOT_FOUND -> when {
                hasAlternate -> RecoveryAction.SWITCH_SOURCE
                consecutive <= 2 -> RecoveryAction.RETRY
                else -> RecoveryAction.FAIL
            }
            ErrorKind.SOURCE -> when {
                hasAlternate -> RecoveryAction.SWITCH_SOURCE
                isLive && consecutive <= 6 -> RecoveryAction.RETRY
                !isLive && consecutive <= 2 -> RecoveryAction.RETRY
                else -> RecoveryAction.FAIL
            }
            // Réseau / serveur : la continuité prime. En direct on insiste indéfiniment
            // (à cadence plafonnée) ; en VOD on s'arrête après 10 échecs consécutifs.
            else -> if (isLive || consecutive <= 10) RecoveryAction.RETRY else RecoveryAction.FAIL
        }
    }
}

/** Backoff exponentiel plafonné. */
class ReconnectPolicy(
    val baseDelayMs: Long = 2_000L,
    val maxDelayMs: Long = 30_000L,
    val networkBackDelayMs: Long = 800L,
) {
    fun delayFor(attempt: Int): Long {
        val shift = min(10, (attempt - 1).coerceAtLeast(0))
        return min(maxDelayMs, baseDelayMs shl shift)
    }
}

interface Scheduler {
    fun schedule(delayMs: Long, action: () -> Unit): Cancellable
}

fun interface Cancellable {
    fun cancel()
}

/**
 * Garantit qu'UNE SEULE reconnexion est en attente ou en cours à un instant donné.
 * Toutes les sources (erreur lecteur, watchdog de blocage, retour du réseau) passent par ici.
 */
class ReconnectController(
    private val scheduler: Scheduler,
    var policy: ReconnectPolicy,
    private val onReconnect: (attempt: Int) -> Unit,
) {
    enum class State { IDLE, SCHEDULED, WAITING_NETWORK }

    var state = State.IDLE
        private set
    var attempt = 0
        private set
    private var pending: Cancellable? = null

    /** @return le délai programmé, ou null si une reconnexion est déjà en attente (demande ignorée). */
    fun request(immediate: Boolean = false, minDelayMs: Long = 0L): Long? {
        if (state != State.IDLE) return null
        attempt++
        val delay = maxOf(if (immediate) 0L else policy.delayFor(attempt), minDelayMs)
        arm(delay)
        return delay
    }

    /** Le réseau est absent : inutile de marteler, on attend son retour. */
    fun waitForNetwork() {
        pending?.cancel()
        pending = null
        state = State.WAITING_NETWORK
    }

    fun onNetworkLost() {
        if (state == State.SCHEDULED) waitForNetwork()
    }

    fun onNetworkAvailable() {
        if (state == State.WAITING_NETWORK) {
            if (attempt == 0) attempt = 1
            arm(policy.networkBackDelayMs)
        }
    }

    /** La lecture est stable : on repart de zéro pour les prochains incidents. */
    fun onHealthy() {
        attempt = 0
    }

    fun cancel() {
        pending?.cancel()
        pending = null
        state = State.IDLE
        attempt = 0
    }

    private fun arm(delayMs: Long) {
        state = State.SCHEDULED
        pending = scheduler.schedule(delayMs) {
            pending = null
            state = State.IDLE
            onReconnect(attempt)
        }
    }
}
