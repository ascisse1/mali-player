package com.alpha.player.player

/**
 * AUTO PILOT — journal des interventions.
 *
 * Chaque décision automatique du moteur est enregistrée avec sa cause mesurée, puis expliquée
 * à l'utilisateur (bandeau dans le lecteur + tableau de bord). Rien n'est affiché qui n'ait
 * réellement eu lieu.
 */
enum class InterventionType {
    WEAK_WIFI_PRECAUTION,
    BUFFER_RAISED,
    BUFFER_LOWERED,
    RECONNECT,
    STALL_RESTART,

    /** Les données arrivent, mais moins vite que le flux n'en consomme : on attend, sans relancer. */
    SLOW_STREAM,

    /** Des données arrivent depuis longtemps sans que l'image reparte : le flux est redémarré. */
    STUCK_RESTART,
    WAIT_NETWORK,
    NETWORK_BACK,
    SWITCH_SOURCE,
    LIVE_RESYNC,
    RECONNECT_SLOWED,
    QUALITY_CHANGED,
    MEMORY_PRESSURE,

    /** Le décodeur audio du boîtier a échoué : la lecture reprend avec le décodeur logiciel. */
    AUDIO_SOFTWARE,
}

data class Intervention(
    val atMs: Long,
    val type: InterventionType,
    val arg1: String = "",
    val arg2: String = "",
)

/**
 * Garde-fou contre les boucles de reconnexion. Fonction pure, testée unitairement.
 *
 * Le backoff exponentiel repart de zéro dès que la lecture tient 10 s : un flux qui « bat »
 * (reprend puis retombe aussitôt) pourrait donc provoquer une rafale de connexions. Le garde-fou
 * compte les reconnexions réelles sur une fenêtre glissante et impose un délai plancher :
 *
 *  - [burstLimit] reconnexions en [burstWindowMs]  => au moins [burstDelayMs] entre deux essais ;
 *  - [stormLimit] reconnexions en [stormWindowMs]  => au moins [stormDelayMs].
 *
 * La lecture n'est jamais abandonnée pour autant (la continuité reste prioritaire) : elle est
 * simplement ralentie à une cadence inoffensive pour le serveur et pour le quota de connexions.
 */
class LoopGuard(
    private val burstWindowMs: Long = 3 * 60_000L,
    private val burstLimit: Int = 5,
    val burstDelayMs: Long = 30_000L,
    private val stormWindowMs: Long = 10 * 60_000L,
    private val stormLimit: Int = 12,
    val stormDelayMs: Long = 60_000L,
) {
    private val attempts = ArrayDeque<Long>()

    /** Enregistre une reconnexion effectivement lancée. */
    fun onReconnect(nowMs: Long) {
        attempts.addLast(nowMs)
        trim(nowMs)
    }

    /** Délai plancher (ms) à respecter avant la prochaine tentative ; 0 = aucune contrainte. */
    fun minDelay(nowMs: Long): Long {
        trim(nowMs)
        if (attempts.size >= stormLimit) return stormDelayMs
        val burst = attempts.count { nowMs - it <= burstWindowMs }
        return if (burst >= burstLimit) burstDelayMs else 0L
    }

    fun reset() = attempts.clear()

    private fun trim(nowMs: Long) {
        while (attempts.isNotEmpty() && nowMs - attempts.first() > stormWindowMs) attempts.removeFirst()
    }
}

enum class StallVerdict {
    /** Rien à faire pour l'instant. */
    WAIT,

    /** Le serveur n'envoie plus rien : seule une nouvelle connexion peut relancer la lecture. */
    FROZEN,

    /** Des données arrivent encore, trop lentement : relancer ferait perdre ce qui est déjà reçu. */
    SLOW,

    /** Des données arrivent depuis très longtemps sans que la lecture reparte : flux à redémarrer. */
    STUCK,
}

/**
 * Surveillance d'une lecture bloquée en mise en mémoire. Fonction pure, testée unitairement.
 *
 * Un blocage n'est pas toujours un flux figé : sur une connexion lente, les données continuent
 * d'arriver et la lecture repartira d'elle-même. La relancer coupe la connexion, jette ce qui est
 * déjà téléchargé et, chez un fournisseur limité à une connexion, peut déclencher un refus.
 * On ne relance donc que si plus rien n'arrive, ou si l'attente devient déraisonnable.
 */
object StallPolicy {
    /** Au-delà de [STUCK_FACTOR] × le délai de blocage, on redémarre même si des données arrivent. */
    const val STUCK_FACTOR = 4

    /**
     * @param bufferingMs durée du blocage en cours.
     * @param silentMs temps écoulé depuis le dernier octet reçu du réseau.
     * @param stallMs délai de blocage du profil.
     */
    fun judge(bufferingMs: Long, silentMs: Long, stallMs: Long): StallVerdict = when {
        bufferingMs < stallMs -> StallVerdict.WAIT
        silentMs >= stallMs -> StallVerdict.FROZEN
        bufferingMs >= stallMs * STUCK_FACTOR -> StallVerdict.STUCK
        else -> StallVerdict.SLOW
    }
}
