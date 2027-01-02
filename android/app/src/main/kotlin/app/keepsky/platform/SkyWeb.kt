package app.keepsky.platform

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.keepsky.BuildConfig
import app.keepsky.ui.kit.Device
import app.keepsky.ui.sky.SkyRoom
import app.keepsky.ui.sky.SkySource
import app.keepsky.ui.sky.SkyState
import kotlin.math.roundToInt

/**
 * The sky page of Keepsky's website in a web view: the same 3D sky as on the web, and as new, without an update of the
 * app. The page knows it is inside the app (web/src/app/inApp.ts) and leaves its own bars out. Only that one page opens
 * here; any other address goes to the browser.
 */
class SkyWeb(private val activity: ComponentActivity, private val device: Device) : SkySource {
    @Composable
    override fun Sky(room: SkyRoom, state: SkyState, modifier: Modifier) {
        // A phone without a working web view, or one that is just being updated, has none to give.
        val web = remember(state) { runCatching { page(state) }.getOrNull() }
        if (web == null) {
            LaunchedEffect(state) { state.phase = SkyState.Phase.Failed }
            return
        }
        val first = remember(state) { room }
        LaunchedEffect(web) { web.loadUrl(address(first)) }
        // The dock is measured a moment later than the page starts.
        LaunchedEffect(web, room, state.phase) {
            if (state.phase == SkyState.Phase.Shown) web.evaluateJavascript(fit(room), null)
        }
        val scale = LocalConfiguration.current.fontScale
        LaunchedEffect(web, scale) { web.settings.textZoom = (100 * scale).roundToInt().coerceIn(85, 160) }
        DisposableEffect(web) {
            val watch = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_PAUSE) web.onPause() else if (event == Lifecycle.Event.ON_RESUME) web.onResume()
            }
            state.uncover = { web.evaluateJavascript("window.keepskyBack&&window.keepskyBack()", null) }
            activity.lifecycle.addObserver(watch)
            onDispose {
                activity.lifecycle.removeObserver(watch)
                state.uncover = {}
            }
        }
        // Once Compose has taken it off the screen, or the 3D sky would go on holding its memory.
        AndroidView({ web }, modifier, onRelease = { it.stopLoading(); it.destroy() })
    }

    private fun address(room: SkyRoom): String = Uri.parse(home).buildUpon()
        .appendQueryParameter("in", "app")
        .appendQueryParameter("top", room.top.value.roundToInt().toString())
        .appendQueryParameter("bottom", room.bottom.value.roundToInt().toString())
        .apply { room.airport?.let { appendQueryParameter("at", it) } }
        .apply { if (room.miles) appendQueryParameter("miles", "1") }
        .build().toString()

    private fun fit(room: SkyRoom): String =
        "(s=>{s.setProperty('--in-top','${room.top.value.roundToInt()}px');s.setProperty('--in-bottom','${room.bottom.value.roundToInt()}px')})(document.documentElement.style)"

    // The page is Keepsky's own, and nothing else can open here. All it can call is Bridge.
    @SuppressLint("SetJavaScriptEnabled")
    private fun page(state: SkyState): WebView = WebView(activity as Context).apply {
        // Without a size of its own, a page's "as high as the window" counts as nothing, and the sky would be 0 high.
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        setBackgroundColor(DUSK)
        overScrollMode = WebView.OVER_SCROLL_NEVER
        isVerticalScrollBarEnabled = false
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            setGeolocationEnabled(false)
        }
        addJavascriptInterface(Bridge(state), "KeepskyApp")
        webViewClient = Client(state)
    }

    private inner class Client(private val state: SkyState) : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val to = request.url
            if (isSky(to)) return false
            if (request.isForMainFrame && request.hasGesture() && to.scheme == "https") device.openUrl(to.toString())
            return true
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) = gone(request)

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) = gone(request)

        private fun gone(request: WebResourceRequest) {
            if (!request.isForMainFrame) return
            state.phase = SkyState.Phase.Failed
        }

        /** The 3D drawing ran out of memory. Without this the whole app would close with it. */
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            state.cutShort = !detail.didCrash()
            state.phase = SkyState.Phase.Failed
            return true
        }
    }

    private class Bridge(private val state: SkyState) {
        private val main = Handler(Looper.getMainLooper())

        /** Called by the page, on a thread of its own: for the first time when it has started, then whenever something opens or closes. */
        @JavascriptInterface
        fun covers(something: Boolean) {
            main.post {
                state.covered = something
                if (state.phase == SkyState.Phase.Loading) state.phase = SkyState.Phase.Shown
            }
        }
    }

    companion object {
        /** Where the page is. The test on the emulator puts the computer it runs on here. */
        @Volatile var home: String = BuildConfig.SKY_URL
        private const val DUSK = 0xFF33475F.toInt()

        private fun isSky(to: Uri): Boolean {
            val own = Uri.parse(home)
            return to.scheme == own.scheme && to.authority == own.authority && to.path == own.path
        }
    }
}
