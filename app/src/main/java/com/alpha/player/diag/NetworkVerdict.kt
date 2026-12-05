package com.alpha.player.diag

/** Mesures brutes collectées par le diagnostic réseau. null = non mesuré. */
data class NetInputs(
    val connected: Boolean,
    val isWifi: Boolean,
    val rssiDbm: Int? = null,
    val linkSpeedMbps: Int? = null,
    val gatewayLossPct: Float? = null,
    val gatewayRttMs: Float? = null,
    val serverReachable: Boolean? = null,
    val serverRttMs: Float? = null,
    val serverLossPct: Float? = null,
    /** Débit Internet de référence, mesuré vers un point neutre (pas vers le fournisseur). */
    val referenceMbps: Float? = null,
    /** Débit réellement observé par le lecteur depuis le serveur IPTV. */
    val streamEstimateMbps: Float? = null,
    val streamBitrateMbps: Float? = null,
    val serverErrors: Int = 0,
    val decoderErrors: Int = 0,
    val droppedFrameRatio: Float? = null,
    val rebuffers: Int = 0,
)

enum class Finding {
    NO_CONNECTIVITY,
    WEAK_WIFI,
    HIGH_LATENCY,
    PACKET_LOSS,
    LOW_INTERNET_RATE,
    SERVER_UNREACHABLE,
    SERVER_SATURATION,
    DECODING_PROBLEM,
    ALL_GOOD,
    INSUFFICIENT_DATA,
}

/**
 * Distingue les causes possibles d'une mauvaise lecture. Fonction pure, testée unitairement.
 *
 * Principe : on raisonne du plus proche au plus lointain.
 *  1. Wi-Fi local (signal, pertes vers la box Internet) ;
 *  2. chemin Internet (latence / pertes vers le serveur alors que le Wi-Fi est sain) ;
 *  3. débit Internet de référence ;
 *  4. serveur IPTV (Internet sain mais débit reçu du serveur insuffisant ou erreurs HTTP) ;
 *  5. décodage (réseau sain mais images perdues / erreurs décodeur).
 */
object NetworkVerdict {
    const val WEAK_RSSI = -72
    const val HIGH_RTT_MS = 250f
    const val LOSS_PCT = 5f
    const val LOW_RATE_MBPS = 5f

    fun classify(i: NetInputs): List<Finding> {
        if (!i.connected) return listOf(Finding.NO_CONNECTIVITY)
        val out = ArrayList<Finding>()

        val wifiWeak = i.isWifi && (
            (i.rssiDbm != null && i.rssiDbm <= WEAK_RSSI) ||
                (i.gatewayLossPct != null && i.gatewayLossPct >= LOSS_PCT) ||
                (i.gatewayRttMs != null && i.gatewayRttMs >= 60f) ||
                (i.linkSpeedMbps != null && i.linkSpeedMbps in 1..19)
            )
        if (wifiWeak) out += Finding.WEAK_WIFI

        val localOk = !wifiWeak
        if (i.serverReachable == false) {
            out += Finding.SERVER_UNREACHABLE
        } else {
            if (i.serverRttMs != null && i.serverRttMs >= HIGH_RTT_MS) out += Finding.HIGH_LATENCY
            if (localOk && i.serverLossPct != null && i.serverLossPct >= LOSS_PCT) out += Finding.PACKET_LOSS
        }

        val lowReference = i.referenceMbps != null && i.referenceMbps < LOW_RATE_MBPS
        if (lowReference) out += Finding.LOW_INTERNET_RATE

        // Saturation serveur : Internet est correct, mais le serveur IPTV ne suit pas.
        val needed = (i.streamBitrateMbps ?: 0f) * 1.2f
        val starving = i.streamEstimateMbps != null && needed > 0f && i.streamEstimateMbps < needed
        val referenceOk = i.referenceMbps != null && !lowReference &&
            (i.streamEstimateMbps == null || i.referenceMbps > i.streamEstimateMbps * 2f)
        if (localOk && referenceOk && (starving || i.serverErrors >= 2)) out += Finding.SERVER_SATURATION

        val dropping = i.droppedFrameRatio != null && i.droppedFrameRatio >= 0.05f
        if (i.decoderErrors > 0 || (dropping && out.isEmpty())) out += Finding.DECODING_PROBLEM

        if (out.isEmpty()) {
            val measured = i.gatewayRttMs != null || i.serverRttMs != null || i.referenceMbps != null
            out += if (measured) Finding.ALL_GOOD else Finding.INSUFFICIENT_DATA
        }
        return out
    }
}
