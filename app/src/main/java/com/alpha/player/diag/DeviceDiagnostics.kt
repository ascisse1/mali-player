package com.alpha.player.diag

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.net.wifi.WifiManager
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.Build
import android.os.Debug
import android.os.Process
import android.view.Display
import java.io.File
import java.net.NetworkInterface

data class ReportSection(val title: String, val lines: List<Pair<String, String>>)

/**
 * PHASE 1 — Identification matérielle. Tout est lu sur l'appareil réel : aucun champ n'est
 * supposé. Un champ illisible est rapporté tel quel (« indisponible »).
 */
object DeviceDiagnostics {
    private const val NA = "indisponible"

    fun collect(ctx: Context): List<ReportSection> = listOf(
        device(), cpu(), gpu(), memory(ctx), display(ctx), videoCodecs(), audioCodecs(), network(ctx),
    )

    fun toText(sections: List<ReportSection>): String = buildString {
        for (s in sections) {
            append("== ").append(s.title).append(" ==\n")
            for ((k, v) in s.lines) append(k).append(" : ").append(v).append('\n')
            append('\n')
        }
    }

    private fun prop(name: String): String? = try {
        val c = Class.forName("android.os.SystemProperties")
        (c.getMethod("get", String::class.java).invoke(null, name) as? String)?.takeIf { it.isNotBlank() }
    } catch (_: Throwable) {
        null
    }

    private fun readFile(path: String): String? = try {
        File(path).readText().trim().takeIf { it.isNotEmpty() }
    } catch (_: Throwable) {
        null
    }

    private fun device() = ReportSection(
        "Appareil",
        listOf(
            "Fabricant" to Build.MANUFACTURER,
            "Marque" to Build.BRAND,
            "Modèle" to Build.MODEL,
            "Produit / device" to "${Build.PRODUCT} / ${Build.DEVICE}",
            "Carte (board)" to Build.BOARD,
            "Matériel (hardware)" to Build.HARDWARE,
            "Android" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            "Correctif sécurité" to (Build.VERSION.SECURITY_PATCH ?: NA),
            "Build" to Build.DISPLAY,
            "Empreinte" to Build.FINGERPRINT,
        ),
    )

    private fun cpu(): ReportSection {
        val cpuinfo = readFile("/proc/cpuinfo").orEmpty()
        fun field(name: String) = cpuinfo.lineSequence()
            .firstOrNull { it.startsWith(name, true) }?.substringAfter(':')?.trim()?.takeIf { it.isNotEmpty() }

        val soc = if (Build.VERSION.SDK_INT >= 31) {
            "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}"
        } else {
            prop("ro.soc.model") ?: prop("ro.board.platform") ?: field("Hardware") ?: NA
        }
        val cores = Runtime.getRuntime().availableProcessors()
        val freqs = (0 until cores).mapNotNull {
            readFile("/sys/devices/system/cpu/cpu$it/cpufreq/cpuinfo_max_freq")?.toLongOrNull()?.div(1000)
        }
        val abis = Build.SUPPORTED_ABIS.toList()
        val has64 = Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()
        return ReportSection(
            "Processeur",
            listOf(
                "SoC" to soc,
                "Plateforme (ro.board.platform)" to (prop("ro.board.platform") ?: NA),
                "Hardware (/proc/cpuinfo)" to (field("Hardware") ?: NA),
                "Modèle CPU" to (field("model name") ?: field("Processor") ?: NA),
                "CPU implementer / part" to "${field("CPU implementer") ?: NA} / ${field("CPU part") ?: NA}",
                "Cœurs" to cores.toString(),
                "Fréquence max (MHz)" to (if (freqs.isEmpty()) NA else freqs.distinct().joinToString(", ")),
                "ABI supportées" to abis.joinToString(", "),
                "Espace utilisateur" to if (has64) "ARM64 (64 bits) disponible" else "32 bits uniquement (ARM32)",
                "Ce processus" to if (Process.is64Bit()) "64 bits" else "32 bits",
                "Architecture noyau (os.arch)" to (System.getProperty("os.arch") ?: NA),
                "Compatibilité APK" to "APK sans code natif : compatible avec toutes les ABI ci-dessus",
            ),
        )
    }

    /** Interroge le pilote graphique via un contexte EGL hors écran. */
    private fun gpu(): ReportSection {
        var renderer = NA
        var vendor = NA
        var version = NA
        try {
            val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val ver = IntArray(2)
            EGL14.eglInitialize(display, ver, 0, ver, 1)
            val attribs = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_NONE,
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val num = IntArray(1)
            EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, num, 0)
            if (num[0] > 0) {
                val context = EGL14.eglCreateContext(
                    display, configs[0], EGL14.EGL_NO_CONTEXT,
                    intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0,
                )
                val surface = EGL14.eglCreatePbufferSurface(
                    display, configs[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0,
                )
                if (EGL14.eglMakeCurrent(display, surface, surface, context)) {
                    renderer = GLES20.glGetString(GLES20.GL_RENDERER) ?: NA
                    vendor = GLES20.glGetString(GLES20.GL_VENDOR) ?: NA
                    version = GLES20.glGetString(GLES20.GL_VERSION) ?: NA
                }
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                EGL14.eglDestroySurface(display, surface)
                EGL14.eglDestroyContext(display, context)
            }
        } catch (_: Throwable) {
            // Les valeurs restent « indisponible ».
        }
        return ReportSection("GPU", listOf("Modèle" to renderer, "Fabricant" to vendor, "OpenGL ES" to version))
    }

    fun memory(ctx: Context): ReportSection {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val meminfo = readFile("/proc/meminfo").orEmpty()
        val memTotalKb = meminfo.lineSequence().firstOrNull { it.startsWith("MemTotal") }
            ?.filter { it.isDigit() }?.toLongOrNull()
        val rt = Runtime.getRuntime()
        return ReportSection(
            "Mémoire",
            listOf(
                "RAM totale (système)" to mb(mi.totalMem),
                "RAM totale (/proc/meminfo)" to (memTotalKb?.let { mb(it * 1024) } ?: NA),
                "RAM disponible" to mb(mi.availMem),
                "Seuil mémoire faible" to mb(mi.threshold),
                "Mémoire faible actuellement" to if (mi.lowMemory) "OUI" else "non",
                "Appareil classé low-RAM" to if (am.isLowRamDevice) "oui" else "non",
                "Tas Java accordé (memoryClass)" to "${am.memoryClass} Mo",
                "RAM utilisée par ALPHA PLAYER (PSS)" to mb(Debug.getPss() * 1024),
                "Tas Java utilisé" to mb(rt.totalMemory() - rt.freeMemory()),
            ),
        )
    }

    fun appPssBytes(): Long = Debug.getPss() * 1024

    fun availableBytes(ctx: Context): Long {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.availMem
    }

    fun mb(bytes: Long) = "${bytes / (1024 * 1024)} Mo"

    private fun display(ctx: Context): ReportSection {
        val dm = ctx.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        val d = dm.getDisplay(Display.DEFAULT_DISPLAY)
        val lines = ArrayList<Pair<String, String>>()
        if (d == null) {
            lines += "Écran" to NA
        } else {
            val mode = d.mode
            lines += "Sortie actuelle" to "${mode.physicalWidth}x${mode.physicalHeight} @ ${"%.2f".format(mode.refreshRate)} Hz"
            lines += "Modes supportés" to d.supportedModes
                .sortedWith(compareBy({ -it.physicalWidth }, { -it.refreshRate }))
                .joinToString(" | ") { "${it.physicalWidth}x${it.physicalHeight}@${"%.0f".format(it.refreshRate)}" }
            lines += "Fréquences supportées (Hz)" to d.supportedModes.map { "%.2f".format(it.refreshRate) }.distinct().joinToString(", ")
            val metrics = ctx.resources.displayMetrics
            lines += "Surface d'interface" to "${metrics.widthPixels}x${metrics.heightPixels} (densité ${metrics.densityDpi} dpi)"
            val hdr = d.hdrCapabilities?.supportedHdrTypes?.joinToString(", ") {
                when (it) {
                    Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION -> "Dolby Vision"
                    Display.HdrCapabilities.HDR_TYPE_HDR10 -> "HDR10"
                    Display.HdrCapabilities.HDR_TYPE_HLG -> "HLG"
                    Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS -> "HDR10+"
                    else -> "type $it"
                }
            }
            lines += "HDR" to (if (hdr.isNullOrEmpty()) "aucun signalé" else hdr)
        }
        return ReportSection("Affichage", lines)
    }

    private fun decoders(): List<MediaCodecInfo> = try {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { !it.isEncoder }
    } catch (_: Throwable) {
        emptyList()
    }

    private fun isHardware(info: MediaCodecInfo): Boolean =
        if (Build.VERSION.SDK_INT >= 29) {
            info.isHardwareAccelerated
        } else {
            val n = info.name.lowercase()
            !(n.startsWith("omx.google.") || n.startsWith("c2.android.") || n.contains(".sw."))
        }

    private fun videoCodecs(): ReportSection {
        val wanted = listOf(
            "video/avc" to "H.264 / AVC",
            "video/hevc" to "H.265 / HEVC",
            "video/mpeg2" to "MPEG-2",
            "video/mp4v-es" to "MPEG-4 Part 2",
            "video/x-vnd.on2.vp9" to "VP9",
            "video/av01" to "AV1",
            "video/x-vnd.on2.vp8" to "VP8",
        )
        val all = decoders()
        val lines = ArrayList<Pair<String, String>>()
        for ((mime, label) in wanted) {
            val found = all.filter { info -> info.supportedTypes.any { it.equals(mime, true) } }
            if (found.isEmpty()) {
                lines += label to "NON supporté"
                continue
            }
            val desc = found.joinToString(" ; ") { info ->
                val hw = if (isHardware(info)) "matériel" else "logiciel"
                val caps = try {
                    val vc = info.getCapabilitiesForType(mime).videoCapabilities
                    val w = vc.supportedWidths.upper
                    val h = vc.supportedHeights.upper
                    val checks = listOf(Triple(1920, 1080, 60.0), Triple(3840, 2160, 30.0), Triple(3840, 2160, 60.0))
                        .filter { (cw, ch, fps) -> runCatching { vc.areSizeAndRateSupported(cw, ch, fps) }.getOrDefault(false) }
                        .joinToString(",") { (_, ch, fps) -> "${ch}p${fps.toInt()}" }
                    "max ${w}x$h, ${vc.supportedFrameRates.upper} i/s" + if (checks.isNotEmpty()) " [$checks]" else ""
                } catch (_: Throwable) {
                    "capacités illisibles"
                }
                "${info.name} ($hw, $caps)"
            }
            lines += label to desc
        }
        val known = wanted.map { it.first.lowercase() }.toSet()
        val others = all.flatMap { it.supportedTypes.toList() }
            .filter { it.startsWith("video/") && it.lowercase() !in known }.distinct()
        if (others.isNotEmpty()) lines += "Autres codecs vidéo détectés" to others.joinToString(", ")
        return ReportSection("Décodeurs vidéo", lines)
    }

    private fun audioCodecs(): ReportSection {
        val wanted = listOf(
            "audio/mp4a-latm" to "AAC",
            "audio/mpeg" to "MP3",
            "audio/mpeg-L2" to "MPEG Audio Layer II (MP2)",
            "audio/ac3" to "AC3 (Dolby Digital)",
            "audio/eac3" to "E-AC3 (Dolby Digital Plus)",
            "audio/vnd.dts" to "DTS",
            "audio/opus" to "Opus",
        )
        val all = decoders()
        val lines = wanted.map { (mime, label) ->
            val found = all.filter { info -> info.supportedTypes.any { it.equals(mime, true) } }
            label to if (found.isEmpty()) "NON supporté (décodeur absent)" else found.joinToString(", ") { it.name }
        }.toMutableList()
        lines += "Remarque AC3/E-AC3" to "sans décodeur, le son n'est possible qu'en passthrough HDMI vers un ampli/TV compatible"
        return ReportSection("Décodeurs audio", lines)
    }

    private fun network(ctx: Context): ReportSection {
        val lines = ArrayList<Pair<String, String>>()
        val pm = ctx.packageManager
        lines += "Wi-Fi (fonction système)" to if (pm.hasSystemFeature(PackageManager.FEATURE_WIFI)) "oui" else "non"
        lines += "Ethernet (fonction système)" to if (pm.hasSystemFeature(PackageManager.FEATURE_ETHERNET)) "oui" else "non"
        try {
            val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            lines += "Wi-Fi 5 GHz supporté" to if (wm.is5GHzBandSupported) "oui" else "non"
            if (Build.VERSION.SDK_INT >= 30) lines += "Wi-Fi 6 GHz supporté" to if (wm.is6GHzBandSupported) "oui" else "non"
        } catch (_: Throwable) {
            lines += "Bandes Wi-Fi" to NA
        }
        try {
            val ifaces = NetworkInterface.getNetworkInterfaces().toList()
                .filter { !it.isLoopback }
                .joinToString(", ") { "${it.name}${if (it.isUp) " (actif)" else ""}" }
            lines += "Interfaces réseau" to ifaces.ifEmpty { NA }
        } catch (_: Throwable) {
            lines += "Interfaces réseau" to NA
        }
        return ReportSection("Interfaces réseau", lines)
    }
}
