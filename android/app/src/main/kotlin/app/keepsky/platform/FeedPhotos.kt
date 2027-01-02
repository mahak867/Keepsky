package app.keepsky.platform

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.Image as Picture
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import app.keepsky.R
import app.keepsky.core.feed.FeedStore
import app.keepsky.core.feed.PreparedPhoto
import app.keepsky.ui.kit.Photos
import app.keepsky.ui.kit.PickedPhotos
import app.keepsky.ui.theme.LocalReduceMotion
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.ImageRequest
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import java.nio.ByteBuffer

/** Photos for the feed: the server's, the ones still waiting on the phone, and the six in the sample feed. */
class FeedPhotos(private val feed: FeedStore, private val loader: ImageLoader) : Photos, PickedPhotos {
    @Composable
    override fun Photo(url: String, description: String?, scale: ContentScale, modifier: Modifier) {
        when {
            url.startsWith("sample:") -> {
                val which = SAMPLES.getOrNull(url.removePrefix("sample:").toIntOrNull() ?: 0) ?: return
                Picture(painterResource(which), description, modifier, contentScale = scale)
            }
            url.startsWith("pending:") || url.startsWith("local:") -> {
                val bytes by produceState<ByteArray?>(null, url) { value = feed.localPhoto(url) }
                Bytes(bytes, url, description, scale, modifier)
            }
            // An address the feed didn't give out is never asked for, whatever a post says.
            feed.canLoadPhoto(url) -> {
                // The signature at the end changes from hour to hour, the photo doesn't.
                val name = remember(url) { Uri.parse(url).buildUpon().clearQuery().build().toString() }
                Image(url, name, description, scale, modifier, onDisk = true)
            }
        }
    }

    @Composable
    override fun Photo(photo: PreparedPhoto, description: String?, scale: ContentScale, modifier: Modifier) =
        Bytes(photo.jpeg, null, description, scale, modifier)

    @Composable
    private fun Bytes(bytes: ByteArray?, name: String?, description: String?, scale: ContentScale, modifier: Modifier) {
        val data = remember(bytes) { bytes?.let { ByteBuffer.wrap(it) } }
        Image(data, name, description, scale, modifier, onDisk = false)
    }

    @Composable
    private fun Image(data: Any?, name: String?, description: String?, scale: ContentScale, modifier: Modifier, onDisk: Boolean) {
        val context = LocalContext.current
        val reduce = LocalReduceMotion.current
        val request = remember(data, name, reduce) {
            ImageRequest.Builder(context).data(data).memoryCacheKey(name).diskCacheKey(name.takeIf { onDisk }).crossfade(if (reduce) 0 else 180).build()
        }
        AsyncImage(
            model = request, contentDescription = description, imageLoader = loader, modifier = modifier,
            placeholder = null, contentScale = scale,
        )
    }

    companion object {
        private val SAMPLES = listOf(R.drawable.sample_0, R.drawable.sample_1, R.drawable.sample_2, R.drawable.sample_3, R.drawable.sample_4, R.drawable.sample_5)
        private const val DISK_BYTES = 100L * 1024 * 1024

        /** Loads photos and nothing else about you: no key, no cookies, and no following a server to another address. */
        fun loader(context: Context, http: OkHttpClient): ImageLoader {
            val client = http.newBuilder().cookieJar(CookieJar.NO_COOKIES).followRedirects(false).followSslRedirects(false).build()
            return ImageLoader.Builder(context)
                .okHttpClient(client)
                .memoryCache { MemoryCache.Builder(context).maxSizePercent(0.2).build() }
                .diskCache { DiskCache.Builder().directory(context.cacheDir.resolve("feed-photos")).maxSizeBytes(DISK_BYTES).build() }
                .build()
        }
    }
}
