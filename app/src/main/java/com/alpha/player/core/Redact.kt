package com.alpha.player.core

/**
 * Masque les identifiants avant tout affichage ou journalisation.
 * Les URLs Xtream contiennent l'utilisateur et le mot de passe dans le chemin
 * (/live/USER/PASS/123.ts) ou dans la requête (?username=..&password=..).
 */
object Redact {
    private val pathCreds = Regex("(?i)/(live|movie|series|timeshift)/[^/]+/[^/]+/")
    private val bareCreds = Regex("(?i)^(https?://[^/]+)/[^/?]+/[^/?]+/(\\d+)(\\.[a-z0-9]+)?$")
    private val queryCreds = Regex("(?i)([?&](?:username|password|user|pass|token)=)[^&#]*")
    private val userInfo = Regex("(?i)^(https?://)[^/@]+@")

    fun url(value: String?): String {
        if (value.isNullOrEmpty()) return ""
        var s = userInfo.replace(value, "$1***@")
        s = pathCreds.replace(s) { "/${it.groupValues[1]}/***/***/" }
        s = bareCreds.replace(s) { "${it.groupValues[1]}/***/***/${it.groupValues[2]}${it.groupValues[3]}" }
        s = queryCreds.replace(s, "$1***")
        return s
    }

    /** Nettoie un message d'erreur pouvant contenir une URL complète. */
    fun message(value: String?): String {
        if (value.isNullOrEmpty()) return ""
        return Regex("https?://\\S+").replace(value) { url(it.value) }
    }

    fun host(value: String?): String = try {
        java.net.URI(value ?: "").host ?: ""
    } catch (_: Exception) {
        ""
    }
}
