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

    fun save(account: Account) {
        val json = JSONObject()
        when (account) {
            is Account.Xtream -> json.put("k", "x").put("b", account.account.baseUrl)
                .put("u", account.account.username).put("p", account.account.password)
            is Account.M3u -> json.put("k", "m").put("url", account.url)
        }
        val plain = json.toString().toByteArray(Charsets.UTF_8)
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
        edit.apply()
    }

    fun load(): Account? {
        val data = prefs.getString(DATA, null) ?: return null
        return try {
            val bytes = Base64.decode(data, Base64.NO_WRAP)
            val plain = if (prefs.getString(MODE, null) == "ks") {
                val iv = Base64.decode(prefs.getString(IV, null), Base64.NO_WRAP)
                val cipher = Cipher.getInstance(TRANSFORM)
                cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
                cipher.doFinal(bytes)
            } else {
                bytes
            }
            val json = JSONObject(String(plain, Charsets.UTF_8))
            when (json.getString("k")) {
                "x" -> Account.Xtream(XtreamAccount(json.getString("b"), json.getString("u"), json.getString("p")))
                "m" -> Account.M3u(json.getString("url"))
                else -> null
            }
        } catch (_: Exception) {
            // Clé invalidée (réinitialisation du Keystore) : il faudra se reconnecter.
            null
        }
    }

    fun clear() {
        prefs.edit().clear().apply()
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

    private companion object {
        const val STORE = "AndroidKeyStore"
        const val ALIAS = "alpha_credentials"
        const val TRANSFORM = "AES/GCM/NoPadding"
        const val MODE = "mode"
        const val IV = "iv"
        const val DATA = "data"
    }
}
