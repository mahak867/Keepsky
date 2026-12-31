package app.keepsky.core.server

import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** AES-256-GCM and HKDF as the iPhone, the server and the live page's script use them. The fixed vectors of all three are in the tests. */
internal object Sealing {
    private const val NONCE = 12
    private const val TAG_BITS = 128
    private val random = SecureRandom()

    fun random(count: Int): ByteArray = ByteArray(count).also(random::nextBytes)

    fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)

    /** Base64 of the nonce, the ciphertext and the tag, in that order. [nonce] is only fixed in tests. */
    fun seal(plain: ByteArray, key: ByteArray, bound: ByteArray, nonce: ByteArray = random(NONCE)): String =
        Base64.getEncoder().encodeToString(nonce + cipher(Cipher.ENCRYPT_MODE, key, nonce, bound).doFinal(plain))

    /** Null when the key is another one, or the text was changed on the way. */
    fun open(blob: String, key: ByteArray, bound: ByteArray): ByteArray? = try {
        val bytes = Base64.getDecoder().decode(blob)
        if (bytes.size < NONCE + TAG_BITS / 8) null
        else cipher(Cipher.DECRYPT_MODE, key, bytes.copyOf(NONCE), bound).doFinal(bytes, NONCE, bytes.size - NONCE)
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun cipher(mode: Int, key: ByteArray, nonce: ByteArray, bound: ByteArray): Cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        updateAAD(bound)
    }

    /** HKDF-SHA256 (RFC 5869), for at most the 32 bytes one round gives. */
    fun derive(key: ByteArray, salt: ByteArray, info: String): ByteArray {
        fun mac(k: ByteArray, data: ByteArray) = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(k, "HmacSHA256")); doFinal(data) }
        return mac(mac(salt, key), info.toByteArray() + 1)
    }

    fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    fun webText(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    fun webBytes(text: String): ByteArray? = runCatching { Base64.getUrlDecoder().decode(text) }.getOrNull()
}
