package com.alpha.player.player

import kotlin.math.max
import kotlin.math.min

/** Les trois profils du Smart Adaptive Engine. */
enum class PlaybackProfile { AUTO, STABILITY, QUALITY }

enum class BufferLevel {
    SMALL, NORMAL, LARGE, XLARGE;

    fun plus(steps: Int): BufferLevel = entries[min(entries.size - 1, max(0, ordinal + steps))]
}

data class BufferParams(
    val minMs: Int,
    val maxMs: Int,
    /** Tampon requis avant le premier démarrage (temps de zapping). */
    val playMs: Int,
    /** Tampon requis pour repartir après une coupure (marge de sécurité). */
    val rebufferMs: Int,
    /** Plafond mémoire du tampon : c'est lui qui protège les 2 Go de RAM. */
    val targetBytes: Int,
)

data class NetTimeouts(val connectMs: Int, val readMs: Int, val stallMs: Long)

/**
 * Politique de buffering. Fonctions pures : testées unitairement, sans dépendance Android.
 *
 * - AUTO : la stabilité d'abord. Niveau LARGE d'emblée, relevé à XLARGE par [AutoTuner] si des
 *   coupures sont mesurées ; délais réseau tolérants.
 * - STABILITÉ : niveau LARGE fixe, qualité choisie plus prudemment encore.
 * - QUALITÉ : niveau NORMAL, la différence se joue sur la sélection de piste.
 * - Un niveau choisi par l'utilisateur prend toujours le dessus.
 */
object BufferPolicy {

    fun effectiveLevel(profile: PlaybackProfile, userLevel: BufferLevel?, autoBoost: Int): BufferLevel {
        if (userLevel != null) return userLevel
        return when (profile) {
            PlaybackProfile.STABILITY -> BufferLevel.LARGE
            PlaybackProfile.QUALITY -> BufferLevel.NORMAL
            PlaybackProfile.AUTO -> BufferLevel.LARGE.plus(autoBoost)
        }
    }

    /**
     * @param memoryClassMb tas Java accordé à l'application (ActivityManager.memoryClass).
     * Le tampon ne dépasse jamais un quart du tas.
     */
    fun params(level: BufferLevel, memoryClassMb: Int): BufferParams {
        val mb = 1024 * 1024
        val cap = max(12, memoryClassMb / 4)
        return when (level) {
            BufferLevel.SMALL -> BufferParams(8_000, 15_000, 1_000, 2_500, min(24, cap) * mb)
            BufferLevel.NORMAL -> BufferParams(15_000, 30_000, 1_500, 4_000, min(32, cap) * mb)
            BufferLevel.LARGE -> BufferParams(30_000, 50_000, 2_500, 6_000, min(40, cap) * mb)
            BufferLevel.XLARGE -> BufferParams(45_000, 60_000, 4_000, 10_000, min(48, cap) * mb)
        }
    }

    fun timeouts(profile: PlaybackProfile): NetTimeouts = when (profile) {
        PlaybackProfile.QUALITY -> NetTimeouts(connectMs = 8_000, readMs = 10_000, stallMs = 15_000)
        else -> NetTimeouts(connectMs = 12_000, readMs = 15_000, stallMs = 20_000)
    }

    /** Estimation de débit initiale (bits/s) avant toute mesure réelle. */
    fun initialBitrate(profile: PlaybackProfile, lastMeasured: Long?): Long {
        if (lastMeasured != null && lastMeasured > 0) return lastMeasured
        return when (profile) {
            PlaybackProfile.STABILITY -> 2_000_000L
            PlaybackProfile.AUTO -> 3_000_000L
            PlaybackProfile.QUALITY -> 15_000_000L
        }
    }
}

/**
 * Adaptation du profil AUTO à partir du comportement mesuré :
 * 2 coupures en moins de [windowMs] => on relève le niveau de tampon (max +2) ;
 * [calmMs] sans coupure => on redescend d'un cran.
 */
class AutoTuner(
    private val windowMs: Long = 5 * 60_000L,
    private val calmMs: Long = 15 * 60_000L,
    private val maxBoost: Int = 2,
) {
    var boost: Int = 0
        private set
    private val rebuffers = ArrayDeque<Long>()
    private var lastEvent = Long.MIN_VALUE

    /** @return true si le niveau vient d'être relevé. */
    fun onRebuffer(nowMs: Long): Boolean {
        lastEvent = nowMs
        rebuffers.addLast(nowMs)
        while (rebuffers.isNotEmpty() && nowMs - rebuffers.first() > windowMs) rebuffers.removeFirst()
        if (rebuffers.size >= 2 && boost < maxBoost) {
            boost++
            rebuffers.clear()
            return true
        }
        return false
    }

    /** @return true si le niveau vient d'être abaissé. */
    fun onTick(nowMs: Long): Boolean {
        if (boost == 0) return false
        if (lastEvent == Long.MIN_VALUE) lastEvent = nowMs
        if (nowMs - lastEvent >= calmMs) {
            boost--
            lastEvent = nowMs
            return true
        }
        return false
    }
}
