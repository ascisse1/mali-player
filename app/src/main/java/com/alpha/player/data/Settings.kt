package com.alpha.player.data

import android.content.Context
import com.alpha.player.player.BufferLevel
import com.alpha.player.player.PlaybackProfile
import java.security.MessageDigest

/** Réglages non sensibles (SharedPreferences privées). Les identifiants sont dans [CredentialStore]. */
class Settings(ctx: Context) {
    private val p = ctx.getSharedPreferences("alpha_settings", Context.MODE_PRIVATE)

    /**
     * Compte actif : les informations propres à un compte (expiration, dates de synchronisation,
     * dernière chaîne) sont rangées sous ce suffixe. Vide pour le premier compte.
     */
    @Volatile
    var scope: String = ""

    private fun k(name: String) = if (scope.isEmpty()) name else "$name@$scope"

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
        get() = p.getLong(k("last_channel"), -1)
        set(v) = p.edit().putLong(k("last_channel"), v).apply()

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

    /** Format d'image par défaut (valeurs AspectRatioFrameLayout : 0 adapté, 3 étiré, 4 zoom). */
    var defaultResizeMode: Int
        get() = p.getInt("resize_mode", 0)
        set(v) = p.edit().putInt("resize_mode", v).apply()

    /** Films et séries : faux = catégories à gauche et grille d'affiches ; vrai = vitrine en rangées. */
    var showcaseLayout: Boolean
        get() = p.getBoolean("vod_showcase", false)
        set(v) = p.edit().putBoolean("vod_showcase", v).apply()

    var autoNextEpisode: Boolean
        get() = p.getBoolean("auto_next", true)
        set(v) = p.edit().putBoolean("auto_next", v).apply()

    /** Dernière vérification de mise à jour (ms) et version trouvée. */
    /** Dernier test de débit (commun à tous les comptes : il mesure la connexion du boîtier). */
    var lastSpeed: com.alpha.player.diag.SpeedResult?
        get() = com.alpha.player.diag.SpeedResult.decode(p.getString("speed_test", null))
        set(v) = p.edit().putString("speed_test", v?.encode()).apply()

    var lastUpdateCheck: Long
        get() = p.getLong("update_check", 0)
        set(v) = p.edit().putLong("update_check", v).apply()

    var availableVersion: String
        get() = p.getString("update_version", "")!!
        set(v) = p.edit().putString("update_version", v).apply()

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
        get() = p.getLong(k("acc_exp"), 0)
        set(v) = p.edit().putLong(k("acc_exp"), v).apply()

    var accountMaxConnections: Int
        get() = p.getInt(k("acc_max"), 0)
        set(v) = p.edit().putInt(k("acc_max"), v).apply()

    var allowedFormats: List<String>
        get() = p.getString(k("acc_formats"), "")!!.split(',').filter { it.isNotBlank() }
        set(v) = p.edit().putString(k("acc_formats"), v.joinToString(",")).apply()

    /** Le catalogue de ce type a été chargé depuis la version qui remplit année, genre, acteurs et langue. */
    fun filtersIndexed(type: Int): Boolean = p.getBoolean(k("filters_$type"), false)
    fun setFiltersIndexed(type: Int) = p.edit().putBoolean(k("filters_$type"), true).apply()

    /** Films et séries : n'afficher que les contenus en français (conservé d'une session à l'autre). */
    var frenchOnly: Boolean
        get() = p.getBoolean("french_only", false)
        set(v) = p.edit().putBoolean("french_only", v).apply()

    fun lastSync(type: Int): Long = p.getLong(k("sync_$type"), 0)
    fun setLastSync(type: Int, at: Long) = p.edit().putLong(k("sync_$type"), at).apply()

    fun clearAccountData() {
        p.edit().remove(k("acc_exp")).remove(k("acc_max")).remove(k("acc_formats")).remove(k("last_channel"))
            .remove(k("sync_0")).remove(k("sync_1")).remove(k("sync_2")).apply()
    }
}
