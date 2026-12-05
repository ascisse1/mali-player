package com.alpha.player.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.alpha.player.data.xtream.XtreamAccount
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

sealed class Account {
    data class Xtream(val account: XtreamAccount) : Account()
    data class M3u(val url: String) : Account() {
        override fun toString() = "M3u(***)"
    }
}

/**
 * Stockage des identifiants IPTV chiffré en AES-256-GCM avec une clé détenue par l'Android Keystore
 * (la clé ne quitte jamais le Keystore et n'est pas exportable).
 *
 * Certains boîtiers à firmware modifié ont un Keystore défaillant. Dans ce cas uniquement, les
 * identifiants sont conservés dans le stockage privé de l'application (inaccessible aux autres
 * applications sans root) et [encryption] l'indique pour que l'écran Diagnostic le signale.
 */
class CredentialStore(ctx: Context) {
    enum class Encryption { KEYSTORE, PRIVATE_STORAGE_ONLY, NONE_STORED }

    private val prefs = ctx.getSharedPreferences("alpha_secure", Context.MODE_PRIVATE)

    val encryption: Encryption
        get() = when (prefs.getString(MODE, null)) {
            "ks" -> Encryption.KEYSTORE
            "plain" -> Encryption.PRIVATE_STORAGE_ONLY
            else -> Encryption.NONE_STORED
        }

    /** Compte enregistré : [id] vide pour le premier compte (base de données d'origine). */
    data class Stored(val id: String, val label: String, val account: Account) {
        override fun toString() = "Stored($id)"
    }

    private var cache: Pair<String, List<Stored>>? = null

    /** Identifiant du compte actif ; il détermine la base de données et les réglages propres au compte. */
    val activeId: String get() = state().first

    @Synchronized
    fun accounts(): List<Stored> = state().second

    @Synchronized
    fun load(): Account? = state().let { (active, list) -> list.firstOrNull { it.id == active }?.account }

    /** Remplace le compte actif (ou crée le premier). */
    @Synchronized
    fun save(account: Account) {
        val (active, list) = state()
        val entry = Stored(active, labelFor(account), account)
        write(active, if (list.any { it.id == active }) list.map { if (it.id == active) entry else it } else list + entry)
    }

    /** Ajoute un compte et le rend actif. Retourne son identifiant. */
    @Synchronized
    fun add(account: Account): String {
        val (_, list) = state()
        var id = java.util.UUID.randomUUID().toString().take(8)
        while (list.any { it.id == id }) id = java.util.UUID.randomUUID().toString().take(8)
        write(id, list + Stored(id, labelFor(account), account))
        return id
    }

    @Synchronized
    fun setActive(id: String) {
        val (_, list) = state()
        if (list.any { it.id == id }) write(id, list)
    }

    /** Retire un compte ; si c'était le compte actif, le premier restant le devient. */
    @Synchronized
    fun remove(id: String) {
        val (active, list) = state()
        val rest = list.filterNot { it.id == id }
        if (rest.isEmpty()) {
            clear()
        } else {
            write(if (active == id) rest.first().id else active, rest)
        }
    }

    private fun toJson(account: Account): JSONObject = when (account) {
        is Account.Xtream -> JSONObject().put("k", "x").put("b", account.account.baseUrl)
            .put("u", account.account.username).put("p", account.account.password)
        is Account.M3u -> JSONObject().put("k", "m").put("url", account.url)
    }

    private fun fromJson(json: JSONObject): Account? = when (json.optString("k")) {
        "x" -> Account.Xtream(XtreamAccount(json.getString("b"), json.getString("u"), json.getString("p")))
        "m" -> Account.M3u(json.getString("url"))
        else -> null
    }

    private fun write(active: String, list: List<Stored>) {
        val array = org.json.JSONArray()
        for (s in list) array.put(toJson(s.account).put("id", s.id).put("label", s.label))
        val plain = JSONObject().put("active", active).put("accounts", array).toString().toByteArray(Charsets.UTF_8)
        val edit = prefs.edit()
        try {
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val ct = cipher.doFinal(plain)
            edit.putString(MODE, "ks")
                .putString(IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
                .putString(DATA, Base64.encodeToString(ct, Base64.NO_WRAP))
        } catch (_: Exception) {
            edit.putString(MODE, "plain").remove(IV)
                .putString(DATA, Base64.encodeToString(plain, Base64.NO_WRAP))
        }
        // Écriture immédiate : l'application peut redémarrer juste après un changement de compte.
        edit.commit()
        cache = active to list
    }

    private fun state(): Pair<String, List<Stored>> {
        cache?.let { return it }
        val data = prefs.getString(DATA, null)
        val result: Pair<String, List<Stored>> = if (data == null) {
            "" to emptyList()
        } else {
            try {
                val bytes = Base64.decode(data, Base64.NO_WRAP)
                val plain = if (prefs.getString(MODE, null) == "ks") {
                    val iv = Base64.decode(prefs.getString(IV, null), Base64.NO_WRAP)
                    val cipher = Cipher.getInstance(TRANSFORM)
                    cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
                    cipher.doFinal(bytes)
                } else {
                    bytes
                }
                parse(JSONObject(String(plain, Charsets.UTF_8)))
            } catch (_: Exception) {
                // Clé invalidée (réinitialisation du Keystore) : il faudra se reconnecter.
                "" to emptyList()
            }
        }
        cache = result
        return result
    }

    /** Lit le format à plusieurs comptes, ou l'ancien format à compte unique (versions 1.0.x). */
    private fun parse(json: JSONObject): Pair<String, List<Stored>> {
        val array = json.optJSONArray("accounts")
        if (array == null) {
            val single = fromJson(json) ?: return "" to emptyList()
            return "" to listOf(Stored("", labelFor(single), single))
        }
        val list = ArrayList<Stored>()
        for (i in 0 until array.length()) {
            val o = array.getJSONObject(i)
            val account = fromJson(o) ?: continue
            list += Stored(o.optString("id"), o.optString("label").ifEmpty { labelFor(account) }, account)
        }
        val active = json.optString("active")
        return (if (list.any { it.id == active }) active else list.firstOrNull()?.id.orEmpty()) to list
    }

    @Synchronized
    fun clear() {
        cache = null
        prefs.edit().clear().commit()
        runCatching { KeyStore.getInstance(STORE).apply { load(null) }.deleteEntry(ALIAS) }
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance(STORE).apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE)
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    companion object {
        /** Nom affiché d'un compte : « utilisateur @ serveur », sans mot de passe. */
        fun labelFor(account: Account): String = when (account) {
            is Account.Xtream -> account.account.username + " @ " + hostOf(account.account.baseUrl)
            is Account.M3u -> if (account.url.startsWith("content://")) "M3U (fichier)" else "M3U @ " + hostOf(account.url)
        }

        private fun hostOf(url: String): String =
            runCatching { java.net.URI(url.trim()).host }.getOrNull() ?: url.substringAfter("://").substringBefore('/').substringBefore('?')

        fun databaseName(accountId: String) = if (accountId.isEmpty()) "alpha.db" else "alpha_$accountId.db"

        private const val STORE = "AndroidKeyStore"
        private const val ALIAS = "alpha_credentials"
        private const val TRANSFORM = "AES/GCM/NoPadding"
        private const val MODE = "mode"
        private const val IV = "iv"
        private const val DATA = "data"
    }
}
