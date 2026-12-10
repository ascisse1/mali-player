package com.alpha.player.diag

import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

/** Résultat d'un test de débit. Uniquement des valeurs mesurées ; null = mesure impossible. */
data class SpeedResult(
    val atMs: Long,
    val downMbps: Float?,
    val upMbps: Float?,
    val pingMs: Float?,
    val jitterMs: Float?,
    val downBytes: Long = 0,
) {
    /** Format de stockage : « at|down|up|ping|jitter|bytes », champ vide = non mesuré. */
    fun encode(): String = listOf(atMs, downMbps, upMbps, pingMs, jitterMs, downBytes).joinToString("|") { it?.toString().orEmpty() }

    companion object {
        fun decode(text: String?): SpeedResult? {
            val p = text?.split('|') ?: return null
            if (p.size < 6) return null
            val at = p[0].toLongOrNull() ?: return null
            return SpeedResult(at, p[1].toFloatOrNull(), p[2].toFloatOrNull(), p[3].toFloatOrNull(), p[4].toFloatOrNull(), p[5].toLongOrNull() ?: 0)
        }
    }
}

/** Ce que le débit descendant mesuré permet de regarder confortablement. */
enum class SpeedTier { INSUFFICIENT, SD, HD, FULL_HD, UHD }

/** Interprétation d'un débit. Fonctions pures, testées unitairement. */
object SpeedVerdict {
    /** Marge demandée entre le débit de la connexion et celui du flux pour une lecture sans coupure. */
    const val HEADROOM = 1.5f

    fun tier(downMbps: Float): SpeedTier = when {
        downMbps < 3f -> SpeedTier.INSUFFICIENT
        downMbps < 6f -> SpeedTier.SD
        downMbps < 12f -> SpeedTier.HD
        downMbps < 30f -> SpeedTier.FULL_HD
        else -> SpeedTier.UHD
    }

    /** La connexion suffit-elle pour un flux de [streamMbps] ? null si l'une des deux valeurs manque. */
    fun enoughFor(downMbps: Float?, streamMbps: Float?): Boolean? {
        if (downMbps == null || streamMbps == null || streamMbps <= 0f) return null
        return downMbps >= streamMbps * HEADROOM
    }

    /** Débit moyen en Mb/s, en écartant la montée en charge du début quand la mesure est assez longue. */
    fun rate(samples: List<Pair<Long, Long>>, warmupMs: Long = 1_000): Float? {
        if (samples.size < 2) return null
        val last = samples.last()
        val start = samples.firstOrNull { it.first >= warmupMs }?.takeIf { last.first - it.first >= 1_500 } ?: samples.first()
        val ms = last.first - start.first
        val bytes = last.second - start.second
        if (ms <= 0 || bytes <= 0) return null
        return bytes * 8f / (ms / 1000f) / 1_000_000f
    }

    /** Médiane et gigue (écart moyen entre deux mesures successives) d'une série de latences. */
    fun latency(samplesMs: List<Float>): Pair<Float, Float>? {
        if (samplesMs.isEmpty()) return null
        val sorted = samplesMs.sorted()
        val median = sorted[sorted.size / 2]
        val jitter = if (samplesMs.size < 2) 0f else samplesMs.zipWithNext { a, b -> abs(a - b) }.average().toFloat()
        return median to jitter
    }
}

/**
 * Test de débit de la connexion Internet, vers un point de mesure public et neutre (Cloudflare).
 * Jamais vers le fournisseur IPTV : aucun test de charge sur son serveur.
 *
 * Trois mesures : latence (petites requêtes), débit descendant (3 téléchargements en parallèle,
 * 8 s ou [MAX_DOWN_BYTES] au plus), débit montant (un envoi de [UP_BYTES]).
 * Consommation de données plafonnée à environ 32 Mo par test.
 */
class SpeedTest(private val client: OkHttpClient) {

    enum class Phase { PING, DOWNLOAD, UPLOAD }

    suspend fun run(onProgress: (Phase, Float?) -> Unit): SpeedResult = withContext(Dispatchers.IO) {
        onProgress(Phase.PING, null)
        val latency = SpeedVerdict.latency(pingSamples())
        onProgress(Phase.DOWNLOAD, null)
        val (down, bytes) = download { onProgress(Phase.DOWNLOAD, it) }
        var up: Float? = null
        if (down != null) {
            onProgress(Phase.UPLOAD, null)
            up = upload()
        }
        SpeedResult(System.currentTimeMillis(), down, up, latency?.first, latency?.second, bytes)
    }

    private fun pingSamples(): List<Float> {
        val quick = client.newBuilder().callTimeout(5, TimeUnit.SECONDS).build()
        val out = ArrayList<Float>()
        repeat(7) { i ->
            try {
                val t0 = SystemClock.elapsedRealtimeNanos()
                quick.newCall(Request.Builder().url("$BASE/__down?bytes=0").header("Cache-Control", "no-store").build())
                    .execute().use { it.body?.bytes() }
                // La première requête ouvre la connexion (DNS, TLS) : elle n'est pas une mesure de latence.
                if (i > 0) out += (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000f
            } catch (_: Exception) {
            }
        }
        return out
    }

    private suspend fun download(onRate: (Float) -> Unit): Pair<Float?, Long> = coroutineScope {
        val total = AtomicLong()
        val quick = client.newBuilder().callTimeout(20, TimeUnit.SECONDS).build()
        val calls = List(STREAMS) {
            quick.newCall(Request.Builder().url("$BASE/__down?bytes=$BYTES_PER_STREAM").header("Cache-Control", "no-store").build())
        }
        val t0 = SystemClock.elapsedRealtime()
        val jobs = calls.map { call ->
            async(Dispatchers.IO) {
                try {
                    call.execute().use { resp ->
                        val input = resp.body?.byteStream() ?: return@use
                        if (!resp.isSuccessful) return@use
                        val buffer = ByteArray(32 * 1024)
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            total.addAndGet(n.toLong())
                        }
                    }
                } catch (_: Exception) {
                }
            }
        }
        val samples = ArrayList<Pair<Long, Long>>()
        samples += 0L to 0L
        var previous = 0L to 0L
        while (jobs.any { it.isActive }) {
            delay(250)
            val now = SystemClock.elapsedRealtime() - t0
            val bytes = total.get()
            samples += now to bytes
            if (now - previous.first >= 750) {
                onRate((bytes - previous.second) * 8f / ((now - previous.first) / 1000f) / 1_000_000f)
                previous = now to bytes
            }
            if (now >= MAX_DOWN_MS || bytes >= MAX_DOWN_BYTES) break
        }
        calls.forEach { it.cancel() }
        jobs.awaitAll()
        val bytes = samples.last().second
        (if (bytes < 100_000) null else SpeedVerdict.rate(samples)) to bytes
    }

    private fun upload(): Float? = try {
        val quick = client.newBuilder().callTimeout(15, TimeUnit.SECONDS).writeTimeout(15, TimeUnit.SECONDS).build()
        val sent = AtomicLong()
        val body = object : RequestBody() {
            override fun contentType() = "application/octet-stream".toMediaType()
            override fun contentLength() = UP_BYTES
            override fun writeTo(sink: BufferedSink) {
                val chunk = ByteArray(16 * 1024) { (it * 31).toByte() }
                var left = UP_BYTES
                while (left > 0) {
                    val n = minOf(left, chunk.size.toLong()).toInt()
                    sink.write(chunk, 0, n)
                    sink.flush()
                    left -= n
                    sent.addAndGet(n.toLong())
                }
            }
        }
        val t0 = SystemClock.elapsedRealtime()
        val ok = quick.newCall(Request.Builder().url("$BASE/__up").post(body).build()).execute().use { it.isSuccessful }
        val seconds = (SystemClock.elapsedRealtime() - t0) / 1000f
        // Le temps court jusqu'à la réponse du serveur : tout a donc réellement été reçu.
        if (!ok || seconds <= 0f) null else sent.get() * 8f / seconds / 1_000_000f
    } catch (_: Exception) {
        null
    }

    companion object {
        const val BASE = "https://speed.cloudflare.com"
        const val STREAMS = 3
        const val BYTES_PER_STREAM = 25_000_000L
        const val MAX_DOWN_BYTES = 30_000_000L
        const val MAX_DOWN_MS = 8_000L
        const val UP_BYTES = 2_000_000L
    }
}
