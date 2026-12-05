package com.alpha.player.player

/** Une URL lisible, avec indication de type MIME quand l'extension ne suffit pas. */
data class SourceCandidate(val url: String, val mime: String?)

data class PlayRequest(
    val type: Int,
    val id: Long,
    val title: String,
    val icon: String?,
    val ext: String?,
    val directUrl: String?,
    val isLive: Boolean,
    val candidates: List<SourceCandidate>,
    val startPositionMs: Long,
)

/** Conditions réseau artificielles pour le banc d'essai (Diagnostic). Désactivé par défaut. */
class NetworkSimulation {
    @Volatile
    var maxKbps: Int = 0

    @Volatile
    var extraLatencyMs: Int = 0

    /** Fenêtre (SystemClock.elapsedRealtime) pendant laquelle toute lecture réseau échoue. */
    @Volatile
    var outageFrom: Long = 0

    @Volatile
    var outageUntil: Long = 0

    fun scheduleOutage(nowMs: Long, startInMs: Long, durationMs: Long) {
        outageFrom = nowMs + startInMs
        outageUntil = outageFrom + durationMs
    }

    fun inOutage(nowMs: Long) = nowMs in outageFrom until outageUntil

    private var nextFree = 0L

    val active: Boolean get() = maxKbps > 0 || extraLatencyMs > 0

    fun label(): String? {
        if (!active) return null
        val parts = ArrayList<String>()
        if (maxKbps > 0) parts += "${maxKbps / 1000f} Mb/s"
        if (extraLatencyMs > 0) parts += "+$extraLatencyMs ms"
        return parts.joinToString(" ")
    }

    fun reset() {
        maxKbps = 0
        extraLatencyMs = 0
        outageFrom = 0
        outageUntil = 0
    }

    /**
     * Seau partagé entre toutes les connexions : retourne le temps d'attente (ms) à respecter
     * après avoir lu [bytes] octets pour ne pas dépasser le débit simulé.
     */
    @Synchronized
    fun reserve(bytes: Int, nowMs: Long): Long {
        val kbps = maxKbps
        if (kbps <= 0) return 0
        val start = maxOf(nowMs, nextFree)
        nextFree = start + bytes * 8L / kbps
        return nextFree - nowMs
    }
}

/**
 * Avance / retour dans un film à la télécommande : un appui bref déplace de 10 s ; en maintenant
 * la touche, le pas grandit pour traverser un film en quelques secondes. Fonction pure, testée.
 */
object SeekSteps {
    fun stepMs(repeatCount: Int): Long = when {
        repeatCount < 5 -> 10_000L
        repeatCount < 15 -> 30_000L
        repeatCount < 30 -> 60_000L
        else -> 180_000L
    }

    /** Position visée par la barre de navigation (progression sur 1000) ; 0 si la durée est inconnue. */
    fun barTarget(progress: Int, durationMs: Long): Long =
        if (durationMs <= 0) 0L else (durationMs * progress.coerceIn(0, 1000) / 1000).coerceAtMost((durationMs - 1_000).coerceAtLeast(0))
}
