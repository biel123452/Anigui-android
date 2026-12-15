package moe.twicestans.lumetela.preview

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** The user transfers this random secret out of band; it is never sent over Wi-Fi. */
internal object TvPairWire {
    private val random = SecureRandom()
    fun secret() = ByteArray(16).also(random::nextBytes).joinToString("") { "%02x".format(it.toInt() and 255) }
    fun code(raw: String) = raw.filterNot { it == '-' || it.isWhitespace() }.lowercase(java.util.Locale.ROOT)
        .takeIf { it.matches(Regex("[a-f0-9]{32}")) }
    private fun key(secret: String, purpose: String): ByteArray {
        require(secret.matches(Regex("[a-f0-9]{32}")))
        val bytes = secret.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        return Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(bytes, "HmacSHA256")) }
            .doFinal(("LumeTela TV v1/" + purpose).toByteArray())
    }
    private fun encode(data: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(data)
    fun proof(secret: String, session: String) = encode(key(secret, "proof/$session"))
    fun matches(a: String, b: String) = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

    fun seal(secret: String, domain: String, payload: String): String {
        val iv = ByteArray(12).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key(secret, domain), "AES"), GCMParameterSpec(128, iv))
        return encode(iv + cipher.doFinal(payload.toByteArray(Charsets.UTF_8)))
    }

    fun open(secret: String, domain: String, payload: String): String {
        require(payload.length in 38..65_536)
        val bytes = Base64.getUrlDecoder().decode(payload)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key(secret, domain), "AES"),
            GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        return cipher.doFinal(bytes, 12, bytes.size - 12).toString(Charsets.UTF_8)
    }
}
