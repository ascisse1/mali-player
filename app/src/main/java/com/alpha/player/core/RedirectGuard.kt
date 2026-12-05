package com.alpha.player.core

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import java.net.URI

/**
 * Garde-fou des redirections pour les appels qui transportent les identifiants (API Xtream,
 * téléchargement de liste). Le trafic HTTP en clair étant autorisé au niveau Android (les relais
 * vidéo du fournisseur changent de domaine en permanence), la restriction est appliquée ici :
 *  - jamais de rétrogradation HTTPS -> HTTP ;
 *  - une URL contenant des identifiants ne suit une redirection que vers le même hôte.
 * Fonctions pures, testées unitairement.
 */
object RedirectGuard {
    private val credentialParam = Regex("(?i)(^|[?&])(username|password|user|pass|token)=")

    fun carriesCredentials(url: String): Boolean = try {
        val u = URI(url)
        u.rawUserInfo != null || credentialParam.containsMatchIn("?" + (u.rawQuery ?: ""))
    } catch (_: Exception) {
        true // URL illisible : on applique la règle la plus stricte.
    }

    fun allowed(from: String, to: String): Boolean {
        val a = try { URI(from) } catch (_: Exception) { return false }
        val b = try { URI(to) } catch (_: Exception) { return false }
        val fromScheme = a.scheme?.lowercase()
        val toScheme = b.scheme?.lowercase()
        if (toScheme != "http" && toScheme != "https") return false
        if (fromScheme == "https" && toScheme == "http") return false
        val sameHost = a.host != null && a.host.equals(b.host, ignoreCase = true)
        return sameHost || !carriesCredentials(from)
    }
}

/** Suit les redirections à la main (le client doit avoir followRedirects(false)) en appliquant [RedirectGuard]. */
class RedirectGuardInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        var request = chain.request()
        var response = chain.proceed(request)
        var hops = 0
        while (response.code in REDIRECTS) {
            val location = response.header("Location") ?: return response
            val target = request.url.resolve(location) ?: return response
            response.close()
            if (++hops > MAX_HOPS) throw IOException("REDIRECT_BLOCKED too many redirects")
            if (!RedirectGuard.allowed(request.url.toString(), target.toString())) {
                throw IOException("REDIRECT_BLOCKED " + target.host)
            }
            request = request.newBuilder().url(target).build()
            response = chain.proceed(request)
        }
        return response
    }

    private companion object {
        val REDIRECTS = setOf(301, 302, 303, 307, 308)
        const val MAX_HOPS = 5
    }
}
