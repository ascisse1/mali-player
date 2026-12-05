package com.alpha.player.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** Comparaison de numéros de version (« v1.2.0 », « 1.10 », « 1.1.0-beta2 »). Pure, testée. */
object VersionCompare {
    private fun parts(v: String): List<Int> =
        v.trim().removePrefix("v").removePrefix("V").substringBefore('-').substringBefore('+')
            .split('.').map { it.toIntOrNull() ?: 0 }

    /** Vrai si [candidate] est strictement plus récente que [current]. Une préversion précède sa version finale. */
    fun isNewer(candidate: String, current: String): Boolean {
        val a = parts(candidate)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return current.contains('-') && !candidate.contains('-')
    }
}

data class UpdateInfo(val version: String, val apkUrl: String, val sizeBytes: Long, val notes: String)

/**
 * Mise à jour depuis les publications GitHub du projet. Rien n'est installé sans l'accord de
 * l'utilisateur : Android affiche son propre écran de confirmation, et refuse tout fichier qui
 * n'est pas signé avec la même clé que l'application installée.
 */
class Updater(private val ctx: Context, private val http: OkHttpClient) {

    /** Dernière version publiée, ou null s'il n'y a pas de fichier APK joint. */
    suspend fun latest(): UpdateInfo? = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(LATEST_URL).header("Accept", "application/vnd.github+json").build()
        http.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            parseRelease(resp.body?.string().orEmpty())
        }
    }

    suspend fun download(info: UpdateInfo, onProgress: (Int) -> Unit): File = withContext(Dispatchers.IO) {
        if (!info.apkUrl.startsWith("https://github.com/")) throw IOException("unexpected host")
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val target = File(dir, "AlphaPlayer-update.apk")
        http.newCall(Request.Builder().url(info.apkUrl).build()).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            if (!resp.request.url.isHttps) throw IOException("insecure redirect")
            val body = resp.body ?: throw IOException("empty body")
            val total = body.contentLength().takeIf { it > 0 } ?: info.sizeBytes
            var done = 0L
            var shown = -1
            target.outputStream().use { out ->
                body.byteStream().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        done += n
                        val percent = if (total > 0) (done * 100 / total).toInt().coerceIn(0, 100) else 0
                        if (percent != shown) {
                            shown = percent
                            onProgress(percent)
                        }
                    }
                }
            }
        }
        // Le fichier doit être une APK de cette application, sinon on ne la propose pas.
        @Suppress("DEPRECATION")
        val pkg = ctx.packageManager.getPackageArchiveInfo(target.path, 0)
        if (pkg?.packageName != ctx.packageName) {
            target.delete()
            throw IOException("not an Alpha Player package")
        }
        target
    }

    /** Vrai si Android autorise cette application à lancer une installation. */
    fun canInstall(): Boolean = Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()

    /** Écran système « Installer des applications inconnues » pour Alpha Player. */
    fun permissionIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName))

    fun installIntent(apk: File): Intent {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", apk)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    companion object {
        const val LATEST_URL = "https://api.github.com/repos/ascisse1/mali-player/releases/latest"

        fun parseRelease(json: String): UpdateInfo? {
            val o = JSONObject(json)
            val tag = o.optString("tag_name").ifEmpty { return null }
            val assets = o.optJSONArray("assets") ?: return null
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.optString("name").endsWith(".apk", ignoreCase = true)) {
                    val url = a.optString("browser_download_url")
                    if (url.isNotEmpty()) return UpdateInfo(tag.removePrefix("v"), url, a.optLong("size"), o.optString("body"))
                }
            }
            return null
        }
    }
}
