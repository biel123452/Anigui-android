package moe.twicestans.anigui.android.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Private token is encrypted with a key held by Android Keystore. */
internal class DebridTokenStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("debrid_private", Context.MODE_PRIVATE)
    fun read(): String? = readSecret("token")
    fun readTvKey(): String? = readSecret("tv_pair")
    fun saveTvKey(value: String) = saveSecret("tv_pair", value)
    fun clearTvKey() = clearSecret("tv_pair")

    fun readTorrentio(): String? = readSecret("torrentio")

    private fun readSecret(slot: String): String? = runCatching {
        val payload = Base64.decode(prefs.getString(slot, null) ?: return null, Base64.NO_WRAP)
        require(payload.size > 28)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, payload.copyOfRange(0, 12)))
        String(cipher.doFinal(payload.copyOfRange(12, payload.size)), Charsets.UTF_8)
    }.getOrNull()

    fun save(token: String) = saveSecret("token", token)
    fun saveTorrentio(manifest: String) = saveSecret("torrentio", manifest)

    private fun saveSecret(slot: String, token: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val data = cipher.iv + cipher.doFinal(token.toByteArray(Charsets.UTF_8))
        if (!prefs.edit().putString(slot, Base64.encodeToString(data, Base64.NO_WRAP)).commit())
            throw java.io.IOException("Não foi possível guardar o token no aparelho.")
    }

    fun clearTorrentio() = clearSecret("torrentio")
    fun clear() = clearSecret("token")

    private fun clearSecret(slot: String) {
        if (!prefs.edit().remove(slot).commit()) throw java.io.IOException("Não foi possível desconectar neste aparelho.")
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }

    private companion object { const val KEY = "anigui_debrid_token" }
}
