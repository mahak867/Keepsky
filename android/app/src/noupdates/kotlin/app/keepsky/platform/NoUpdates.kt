package app.keepsky.platform

import android.content.Context
import app.keepsky.ui.update.UpdateCenter
import kotlinx.coroutines.CoroutineScope
import okhttp3.OkHttpClient

/** Google Play brings its own updates, and may not be gone round. Only the build for testers has them: see src/friends. */
@Suppress("UNUSED_PARAMETER")
fun updates(context: Context, scope: CoroutineScope, http: OkHttpClient, isVisible: () -> Boolean): UpdateCenter? = null
