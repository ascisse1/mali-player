package com.alpha.player.data

import android.content.Context
import com.alpha.player.player.BufferLevel
import com.alpha.player.player.PlaybackProfile
import java.security.MessageDigest

/** Réglages non sensibles (SharedPreferences privées). Les identifiants sont dans [CredentialStore]. */
class Settings(ctx: Context) {
    private val p = ctx.getSharedPreferences("alpha_settings", Context.MODE_PRIVATE)

    var profile: PlaybackProfile
        get() = runCatching { PlaybackProfile.valueOf(p.getString("profile", "AUTO")!!) }.getOrDefault(PlaybackProfile.AUTO)
        set(v) = p.edit().putString("profile", v.name).apply()

    /** null = automatique (déterminé par le profil). */
    var bufferLevel: BufferLevel?
        get() = p.getString("buffer", null)?.let { runCatching { BufferLevel.valueOf(it) }.getOrNull() }
        set(v) = p.edit().putString("buffer", v?.name).apply()

    /** AUTO PILOT : adaptation du tampon, watchdog, garde-fou anti-boucle, précautions réseau. */
    var autoPilot: Boolean
        get() = p.getBoolean("auto_pilot", true)
        set(v) = p.edit().putBoolean("auto_pilot", v).apply()

    /**
     * Envoi du son encodé (Dolby/DTS) tel quel vers la TV ou l'ampli. Désactivé par défaut : beaucoup
     * de box annoncent cette capacité alors que la TV ne décode pas, ce qui donne une image sans son.
     */
    var audioPassthrough: Boolean
        get() = p.getBoolean("audio_passthrough", false)
        set(v) = p.edit().putBoolean("audio_passthrough", v).apply()

    /** Préférer le décodeur audio logiciel (FFmpeg) aux décodeurs du boîtier. */
    var audioSoftwareFirst: Boolean
        get() = p.getBoolean("audio_software_first", false)
        set(v) = p.edit().putBoolean("audio_software_first", v).apply()

    var autoReconnect: Boolean
        get() = p.getBoolean("auto_reconnect", true)
        set(v) = p.edit().putBoolean("auto_reconnect", v).apply()

    var retryDelaySec: Int
        get() = p.getInt("retry_delay", 2)
        set(v) = p.edit().putInt("retry_delay", v).apply()

    var resumeLastChannel: Boolean
        get() = p.getBoolean("resume_last", false)
        set(v) = p.edit().putBoolean("resume_last", v).apply()

    var lastChannelId: Long
        get() = p.getLong("last_channel", -1)
        set(v) = p.edit().putLong("last_channel", v).apply()

    /** "" = langue du système, sinon "fr" / "en". */
    var language: String
        get() = p.getString("language", "")!!
        set(v) = p.edit().putString("language", v).apply()

    /** "" = piste par défaut du flux. */
    var audioLanguage: String
        get() = p.getString("audio_lang", "")!!
        set(v) = p.edit().putString("audio_lang", v).apply()

    var subtitlesEnabled: Boolean
        get() = p.getBoolean("subs", false)
        set(v) = p.edit().putBoolean("subs", v).apply()

    var subtitleLanguage: String
        get() = p.getString("subs_lang", "")!!
        set(v) = p.edit().putString("subs_lang", v).apply()

    /** "auto" | "ts" | "hls" */
    var liveFormat: String
        get() = p.getString("live_format", "auto")!!
        set(v) = p.edit().putString("live_format", v).apply()

    var showStatsOverlay: Boolean
        get() = p.getBoolean("stats_overlay", false)
        set(v) = p.edit().putBoolean("stats_overlay", v).apply()

    // --- Contrôle parental -----------------------------------------------------------------
    var hideAdult: Boolean
        get() = p.getBoolean("hide_adult", true)
        set(v) = p.edit().putBoolean("hide_adult", v).apply()

    val hasPin: Boolean get() = p.getString("pin_hash", null) != null

    fun setPin(pin: String?) {
        p.edit().putString("pin_hash", pin?.let(::hash)).apply()
    }

    fun checkPin(pin: String): Boolean = p.getString("pin_hash", null) == hash(pin)

    private fun hash(pin: String): String {
        val salt = p.getString("pin_salt", null) ?: java.util.UUID.randomUUID().toString().also {
            p.edit().putString("pin_salt", it).apply()
        }
        val digest = MessageDigest.getInstance("SHA-256").digest("$salt:$pin".toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    // --- Informations de compte (non secrètes) ---------------------------------------------
    var accountExpirySec: Long
        get() = p.getLong("acc_exp", 0)
        set(v) = p.edit().putLong("acc_exp", v).apply()

    var accountMaxConnections: Int
        get() = p.getInt("acc_max", 0)
        set(v) = p.edit().putInt("acc_max", v).apply()

    var allowedFormats: List<String>
        get() = p.getString("acc_formats", "")!!.split(',').filter { it.isNotBlank() }
        set(v) = p.edit().putString("acc_formats", v.joinToString(",")).apply()

    fun lastSync(type: Int): Long = p.getLong("sync_$type", 0)
    fun setLastSync(type: Int, at: Long) = p.edit().putLong("sync_$type", at).apply()

    fun clearAccountData() {
        p.edit().remove("acc_exp").remove("acc_max").remove("acc_formats").remove("last_channel")
            .remove("sync_0").remove("sync_1").remove("sync_2").apply()
    }
}
