package com.alpha.player.diag

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.util.concurrent.TimeUnit

data class PingResult(val sent: Int, val received: Int, val avgMs: Float?) {
    val lossPct: Float get() = if (sent == 0) 100f else (sent - received) * 100f / sent
}

data class ProbeResult(
    val connected: Boolean,
    val transport: String,
    val rssiDbm: Int?,
    val linkSpeedMbps: Int?,
    val frequencyMhz: Int?,
    val gateway: String?,
    val gatewayPing: PingResult?,
    val serverHost: String?,
    val serverDnsMs: Long?,
    val serverTcp: PingResult?,
    val serverPing: PingResult?,
    val referenceMbps: Float?,
)

/** Croise un test réseau avec la dernière session de lecture pour alimenter verdict et Smart Doctor. */
fun ProbeResult.toInputs(m: com.alpha.player.player.MetricsSnapshot?): NetInputs {
    val watchSec = (m?.watchMs ?: 0) / 1000f
    val fps = m?.frameRate?.takeIf { it > 1f } ?: 25f
    return NetInputs(
        connected = connected,
        isWifi = transport == "Wi-Fi",
        rssiDbm = rssiDbm,
        linkSpeedMbps = linkSpeedMbps,
        // Une box qui ne répond à aucun ping filtre l'ICMP : ce n'est pas une mesure de pertes.
        gatewayLossPct = gatewayPing?.takeIf { it.received > 0 }?.lossPct,
        gatewayRttMs = gatewayPing?.avgMs,
        serverReachable = serverTcp?.let { it.received > 0 },
        serverRttMs = serverTcp?.avgMs ?: serverPing?.avgMs,
        // Beaucoup de serveurs filtrent l'ICMP : une perte de 100 % au ping n'est pas significative.
        serverLossPct = serverPing?.takeIf { it.received > 0 }?.lossPct,
        referenceMbps = referenceMbps,
        streamEstimateMbps = m?.bitrateEstimate?.takeIf { it > 0 }?.let { it / 1e6f },
        streamBitrateMbps = m?.videoBitrate?.takeIf { it > 0 }?.let { it / 1e6f },
        serverErrors = m?.errors?.count { it.kind == com.alpha.player.player.ErrorKind.SERVER } ?: 0,
        decoderErrors = m?.errors?.count { it.kind == com.alpha.player.player.ErrorKind.DECODER } ?: 0,
        droppedFrameRatio = if (m != null && watchSec > 30f) m.droppedFrames / (watchSec * fps) else null,
        rebuffers = m?.rebufferCount ?: 0,
    )
}

/**
 * Diagnostic réseau à la demande. Mesure séparément :
 *  - le lien Wi-Fi local (signal, pertes et latence jusqu'à la passerelle) ;
 *  - le chemin jusqu'au serveur IPTV (DNS, 5 ouvertures TCP, 10 pings ICMP) — charge négligeable ;
 *  - le débit Internet de référence, vers un point NEUTRE (jamais vers le fournisseur IPTV).
 *
 * Le débit réellement reçu du serveur IPTV n'est pas testé ici : il est mesuré par le lecteur
 * pendant une lecture normale, ce qui évite tout test de charge.
 */
class NetworkProbe(private val ctx: Context, private val client: OkHttpClient) {

    suspend fun run(serverUrl: String?, withReference: Boolean, onStep: (String) -> Unit): ProbeResult = withContext(Dispatchers.IO) {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork
        val caps = network?.let { cm.getNetworkCapabilities(it) }
        val connected = caps != null
        val isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val transport = when {
            caps == null -> "aucun"
            isWifi -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile"
            else -> "autre"
        }

        var rssi: Int? = null
        var link: Int? = null
        var freq: Int? = null
        if (isWifi) {
            try {
                val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                @Suppress("DEPRECATION")
                val info = wm.connectionInfo
                if (info != null && info.rssi > -127) {
                    rssi = info.rssi
                    link = info.linkSpeed.takeIf { it > 0 }
                    freq = info.frequency.takeIf { it > 0 }
                }
            } catch (_: Throwable) {
            }
        }

        val gateway = network?.let { cm.getLinkProperties(it) }?.routes
            ?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway?.hostAddress

        var gatewayPing: PingResult? = null
        if (connected && gateway != null) {
            onStep("gateway")
            gatewayPing = ping(gateway, 10)
        }

        val host = serverUrl?.let { runCatching { URI(it) }.getOrNull() }
        val hostName = host?.host
        var dnsMs: Long? = null
        var tcp: PingResult? = null
        var serverPing: PingResult? = null
        if (connected && hostName != null) {
            onStep("server")
            val port = if (host.port > 0) host.port else if (host.scheme.equals("https", true)) 443 else 80
            val address = try {
                val t0 = SystemClock.elapsedRealtime()
                InetAddress.getByName(hostName).also { dnsMs = SystemClock.elapsedRealtime() - t0 }
            } catch (_: Exception) {
                null
            }
            if (address != null) {
                tcp = tcpConnect(address, port, 5)
                serverPing = ping(address.hostAddress ?: hostName, 10)
            } else {
                tcp = PingResult(1, 0, null)
            }
        }

        var reference: Float? = null
        if (connected && withReference) {
            onStep("reference")
            reference = referenceRate()
        }

        ProbeResult(connected, transport, rssi, link, freq, gateway, gatewayPing, hostName, dnsMs, tcp, serverPing, reference)
    }

    /** Ping ICMP via l'utilitaire système (aucun privilège requis). null si indisponible. */
    private fun ping(target: String, count: Int): PingResult? = try {
        val process = ProcessBuilder("/system/bin/ping", "-c", count.toString(), "-i", "0.25", "-W", "1", target)
            .redirectErrorStream(true).start()
        val out = process.inputStream.bufferedReader().readText()
        if (!process.waitFor(20, TimeUnit.SECONDS)) process.destroy()
        val summary = Regex("(\\d+) packets transmitted, (\\d+) (?:packets )?received").find(out)
        if (summary == null) {
            null
        } else {
            val avg = Regex("= [\\d.]+/([\\d.]+)/").find(out)?.groupValues?.get(1)?.toFloatOrNull()
            PingResult(summary.groupValues[1].toInt(), summary.groupValues[2].toInt(), avg)
        }
    } catch (_: Throwable) {
        null
    }

    private fun tcpConnect(address: InetAddress, port: Int, count: Int): PingResult {
        var ok = 0
        var total = 0L
        repeat(count) {
            try {
                val t0 = SystemClock.elapsedRealtime()
                Socket().use { it.connect(InetSocketAddress(address, port), 3_000) }
                total += SystemClock.elapsedRealtime() - t0
                ok++
            } catch (_: Exception) {
            }
            Thread.sleep(150)
        }
        return PingResult(count, ok, if (ok > 0) total.toFloat() / ok else null)
    }

    /** Téléchargement unique de 5 Mo depuis un point de mesure public (Cloudflare). */
    private fun referenceRate(): Float? = try {
        val quick = client.newBuilder().callTimeout(25, TimeUnit.SECONDS).build()
        val request = Request.Builder().url(REFERENCE_URL).header("Cache-Control", "no-store").build()
        quick.newCall(request).execute().use { resp ->
            val body = resp.body
            if (!resp.isSuccessful || body == null) {
                null
            } else {
                val buffer = ByteArray(32 * 1024)
                var bytes = 0L
                val input = body.byteStream()
                val t0 = SystemClock.elapsedRealtime()
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    bytes += n
                    if (SystemClock.elapsedRealtime() - t0 > 12_000) break
                }
                val seconds = (SystemClock.elapsedRealtime() - t0) / 1000f
                if (seconds <= 0f || bytes < 100_000) null else bytes * 8f / seconds / 1_000_000f
            }
        }
    } catch (_: Exception) {
        null
    }

    companion object {
        const val REFERENCE_URL = "https://speed.cloudflare.com/__down?bytes=5000000"

        fun band(frequencyMhz: Int?): String = when {
            frequencyMhz == null -> "indisponible"
            frequencyMhz in 2400..2500 -> "2,4 GHz ($frequencyMhz MHz)"
            frequencyMhz in 4900..5900 -> "5 GHz ($frequencyMhz MHz)"
            frequencyMhz in 5925..7125 -> "6 GHz ($frequencyMhz MHz)"
            else -> "$frequencyMhz MHz"
        }
    }
}
