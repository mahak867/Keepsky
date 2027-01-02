package app.keepsky.core.server

/**
 * The key your own devices share: 32 random bytes, passed on by copy and paste or as a QR code. Everything else is
 * worked out from it (HKDF, as on the iPhone and the Mac), so the server never has it: it sees a token, of which it
 * keeps the SHA-256, and sealed text.
 */
class SyncKey private constructor(private val bytes: ByteArray) {
    /** What the server is shown, 64 hex digits. */
    val token: String by lazy { Sealing.hex(Sealing.derive(bytes, SALT, "auth")) }
    private val seal by lazy { Sealing.derive(bytes, SALT, "enc") }

    /** "CS1-", then the key and two bytes that catch a mistyped or cut one. */
    val text: String get() = PREFIX + Sealing.webText(bytes + check(bytes))

    internal fun seal(plain: String, nonce: ByteArray? = null): String =
        if (nonce == null) Sealing.seal(plain.toByteArray(), seal, SALT) else Sealing.seal(plain.toByteArray(), seal, SALT, nonce)

    /** Null when it was sealed with another key. */
    internal fun open(blob: String): String? = Sealing.open(blob, seal, SALT)?.toString(Charsets.UTF_8)

    override fun equals(other: Any?) = other is SyncKey && other.bytes.contentEquals(bytes)
    override fun hashCode() = bytes.contentHashCode()
    /** Never the key itself, which would end up in a log. */
    override fun toString() = "SyncKey"

    companion object {
        private const val PREFIX = "CS1-"
        private val SALT = "contrail-sync-v1".toByteArray()
        private fun check(bytes: ByteArray) = Sealing.sha256(bytes).copyOf(2)

        fun make() = SyncKey(Sealing.random(32))

        /** From what was pasted. Spaces and line breaks don't matter. */
        fun read(text: String): SyncKey? {
            val plain = text.filterNot(Char::isWhitespace)
            if (!plain.startsWith(PREFIX, ignoreCase = true)) return null
            val all = Sealing.webBytes(plain.drop(PREFIX.length))?.takeIf { it.size == 34 } ?: return null
            val bytes = all.copyOf(32)
            return if (check(bytes).contentEquals(all.copyOfRange(32, 34))) SyncKey(bytes) else null
        }

        internal fun of(bytes: ByteArray) = SyncKey(bytes)
    }
}
