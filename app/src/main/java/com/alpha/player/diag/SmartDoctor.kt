package com.alpha.player.diag

import com.alpha.player.player.ErrorKind
import com.alpha.player.player.MetricsSnapshot

enum class Severity { OK, INFO, WARNING, CRITICAL }

enum class DiagCode {
    CONNECTION_INTERRUPTED,
    WIFI_WEAK,
    PATH_LATENCY,
    INTERNET_LOSS,
    INTERNET_SLOW,
    SERVER_UNREACHABLE,
    SERVER_SLOW,
    ACCESS_DENIED,
    STREAM_UNAVAILABLE,
    CODEC_INCOMPATIBLE,
    CLEARTEXT_BLOCKED,
    STREAM_CORRUPT,
    CONNECTION_UNSTABLE,
    DECODING_OVERLOAD,
    SLOW_START,
    FREQUENT_BUFFERING,
    STREAM_STABLE,
    NETWORK_OK,
    NOT_ENOUGH_DATA,
}

/** Un diagnostic et les mesures qui le justifient ([evidence] ne contient que des valeurs relevées). */
data class Diagnosis(val code: DiagCode, val severity: Severity, val evidence: List<String> = emptyList())

/**
 * SMART DOCTOR — transforme les mesures (test réseau + session de lecture) en diagnostics
 * compréhensibles, chacun associé à une recommandation dans l'interface.
 *
 * Règle de prudence : le fournisseur n'est mis en cause ([DiagCode.SERVER_SLOW]) que si TOUTES
 * les preuves sont réunies — Wi-Fi local sain, débit Internet de référence mesuré et correct,
 * et malgré cela un débit insuffisant ou des erreurs HTTP 5xx répétées venant du serveur.
 * Une latence élevée seule est rapportée comme un problème de « chemin », sans coupable désigné.
 *
 * Fonction pure, testée unitairement.
 */
object SmartDoctor {
    const val SLOW_START_MS = 6_000L

    fun diagnose(net: NetInputs?, session: MetricsSnapshot?): List<Diagnosis> {
        val out = LinkedHashMap<DiagCode, Diagnosis>()
        fun add(code: DiagCode, severity: Severity, vararg evidence: String?) {
            if (code !in out) out[code] = Diagnosis(code, severity, evidence.filterNotNull())
        }

        var networkCauseFound = false
        if (net != null) {
            for (f in NetworkVerdict.classify(net)) {
                when (f) {
                    Finding.NO_CONNECTIVITY -> add(DiagCode.CONNECTION_INTERRUPTED, Severity.CRITICAL)
                    Finding.WEAK_WIFI -> add(
                        DiagCode.WIFI_WEAK, Severity.WARNING,
                        net.rssiDbm?.let { "RSSI $it dBm" },
                        net.gatewayLossPct?.takeIf { it > 0 }?.let { "pertes box ${it.toInt()} %" },
                        net.gatewayRttMs?.takeIf { it >= 60 }?.let { "latence box ${it.toInt()} ms" },
                        net.linkSpeedMbps?.takeIf { it in 1..19 }?.let { "lien $it Mb/s" },
                    )
                    Finding.HIGH_LATENCY -> add(DiagCode.PATH_LATENCY, Severity.WARNING, net.serverRttMs?.let { "${it.toInt()} ms" })
                    Finding.PACKET_LOSS -> add(DiagCode.INTERNET_LOSS, Severity.WARNING, net.serverLossPct?.let { "${it.toInt()} %" })
                    Finding.LOW_INTERNET_RATE -> add(DiagCode.INTERNET_SLOW, Severity.WARNING, net.referenceMbps?.let { "%.1f Mb/s".format(it) })
                    Finding.SERVER_UNREACHABLE -> add(DiagCode.SERVER_UNREACHABLE, Severity.CRITICAL)
                    Finding.SERVER_SATURATION -> add(
                        DiagCode.SERVER_SLOW, Severity.WARNING,
                        net.referenceMbps?.let { "Internet %.1f Mb/s".format(it) },
                        net.streamEstimateMbps?.let { "flux %.1f Mb/s".format(it) },
                        net.serverErrors.takeIf { it > 0 }?.let { "HTTP 5xx ×$it" },
                    )
                    else -> Unit
                }
            }
            networkCauseFound = out.isNotEmpty()
        }

        if (session != null) {
            val errors = session.errors.groupingBy { it.kind }.eachCount()
            fun n(kind: ErrorKind) = errors[kind] ?: 0

            if (n(ErrorKind.AUTH) > 0) add(DiagCode.ACCESS_DENIED, Severity.CRITICAL, "×${n(ErrorKind.AUTH)}")
            if (n(ErrorKind.NOT_FOUND) > 0) add(DiagCode.STREAM_UNAVAILABLE, Severity.CRITICAL, "×${n(ErrorKind.NOT_FOUND)}")
            if (n(ErrorKind.CLEARTEXT) > 0) add(DiagCode.CLEARTEXT_BLOCKED, Severity.CRITICAL)
            if (n(ErrorKind.DECODER) > 0) add(DiagCode.CODEC_INCOMPATIBLE, Severity.CRITICAL, session.videoCodec, session.videoDecoder)
            if (n(ErrorKind.SOURCE) > 0) add(DiagCode.STREAM_CORRUPT, Severity.WARNING, "×${n(ErrorKind.SOURCE)}")

            val watchSec = session.watchMs / 1000f
            val fps = if (session.frameRate > 1f) session.frameRate else 25f
            if (n(ErrorKind.DECODER) == 0 && watchSec > 30f) {
                val ratio = session.droppedFrames / (watchSec * fps)
                if (ratio >= 0.05f || session.decoderStalls >= 5) add(DiagCode.DECODING_OVERLOAD, Severity.WARNING, "${(ratio * 100).toInt()} %", session.videoCodec)
            }

            // Coupures constatées sans cause réseau identifiée : on le dit, sans désigner de coupable.
            val interruptions = n(ErrorKind.NETWORK) + n(ErrorKind.SERVER) + n(ErrorKind.OTHER)
            if (!networkCauseFound && interruptions > 0 && session.reconnectCount > 0) {
                add(DiagCode.CONNECTION_UNSTABLE, Severity.WARNING, "reconnexions ×${session.reconnectCount}")
            }

            val total = session.watchMs + session.rebufferMs
            if (total >= 60_000) {
                val ratio = session.rebufferMs.toFloat() / total
                val perHour = session.rebufferCount / (total / 3_600_000f)
                if (ratio > 0.03f || perHour > 6f) {
                    add(
                        DiagCode.FREQUENT_BUFFERING, Severity.WARNING,
                        "×${session.rebufferCount}", "${(session.rebufferMs / 1000)} s",
                    )
                }
            }
            session.startupMs?.takeIf { it > SLOW_START_MS }?.let { add(DiagCode.SLOW_START, Severity.INFO, "$it ms") }

            val troubled = out.values.any { it.severity >= Severity.WARNING }
            if (!troubled && (session.stability ?: 0) >= 90) {
                add(DiagCode.STREAM_STABLE, Severity.OK, "${session.stability}/100")
            }
        }

        if (net != null && out.values.none { it.severity >= Severity.WARNING } &&
            NetworkVerdict.classify(net) == listOf(Finding.ALL_GOOD)
        ) {
            add(DiagCode.NETWORK_OK, Severity.OK)
        }
        if (out.isEmpty()) add(DiagCode.NOT_ENOUGH_DATA, Severity.INFO)
        return out.values.sortedByDescending { it.severity }
    }

    /** Qualité de connexion synthétique, uniquement à partir de mesures. null = non mesurée. */
    fun connectionQuality(net: NetInputs?): Severity? {
        if (net == null) return null
        val findings = NetworkVerdict.classify(net)
        return when {
            Finding.INSUFFICIENT_DATA in findings -> null
            Finding.NO_CONNECTIVITY in findings || Finding.SERVER_UNREACHABLE in findings -> Severity.CRITICAL
            findings == listOf(Finding.ALL_GOOD) -> Severity.OK
            findings == listOf(Finding.DECODING_PROBLEM) -> Severity.OK
            else -> Severity.WARNING
        }
    }
}
