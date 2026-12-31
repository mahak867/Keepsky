package app.keepsky.platform

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import app.keepsky.core.travel.SharedText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reads text another app hands over, or a file the person picked. Any app can send anything, so only what a content
 * provider gives is read, never a path on the phone, never more than a set size, and never this app's own files.
 */
class SharedTextReader(private val context: Context) {
    /** True for a share that this app says it takes, in the manifest. */
    fun isShare(intent: Intent?): Boolean = intent?.action == Intent.ACTION_SEND && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0

    /** Null when there is nothing in it that can be read. */
    suspend fun read(intent: Intent): SharedText? {
        // Reading the extras opens what the other app packed, which can be broken on purpose.
        val file = runCatching { stream(intent) }.getOrNull()
        if (file != null) return read(file, intent.type)
        val text = runCatching { intent.getCharSequenceExtra(Intent.EXTRA_TEXT) }.getOrNull()?.toString() ?: return null
        return SharedText(text.take(SharedText.MAX_BYTES / 2), type = intent.type)
    }

    @Suppress("DEPRECATION")
    private fun stream(intent: Intent): Uri? = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)

    suspend fun read(uri: Uri, type: String? = null): SharedText? = withContext(Dispatchers.IO) {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT || uri.authority.orEmpty().startsWith(context.packageName)) return@withContext null
        runCatching {
            val bytes = checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                val kept = java.io.ByteArrayOutputStream()
                val part = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(part)
                    if (count < 0) break
                    if (kept.size() + count > SharedText.MAX_BYTES) return@withContext null
                    kept.write(part, 0, count)
                }
                kept.toByteArray()
            }
            SharedText.decode(bytes)?.let { SharedText(it, name(uri), type ?: context.contentResolver.getType(uri)) }
        }.getOrNull()
    }

    private fun name(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0)?.take(200) else null }
    }.getOrNull()
}
