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
    WAIT_NETWORK,
    NETWORK_BACK,
    SWITCH_SOURCE,
    LIVE_RESYNC,
    RECONNECT_SLOWED,
    QUALITY_CHANGED,
    MEMORY_PRESSURE,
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
