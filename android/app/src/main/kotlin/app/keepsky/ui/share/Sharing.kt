package app.keepsky.ui.share

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.FlightNumber
import app.keepsky.core.friends.FollowLink
import app.keepsky.core.friends.InviteQr
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Flight
import app.keepsky.core.server.DeviceSyncModel
import app.keepsky.core.server.DeviceSyncState
import app.keepsky.core.server.LivePage
import app.keepsky.core.server.LivePagesModel
import app.keepsky.core.server.LivePagesState
import app.keepsky.ui.kit.shareText
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.Instant
import kotlin.math.floor

/** What goes through a Keepsky server for you alone: live pages and the flights on your own devices. */
class Sharing(val pages: LivePagesModel, val sync: DeviceSyncModel)

/** Without an app around it, as in a preview, there is no server. */
val LocalSharing = staticCompositionLocalOf { Sharing(NoPages, NoSync) }

private object NoPages : LivePagesModel {
    override val state = MutableStateFlow(LivePagesState())
    override suspend fun start(f: Flight): String? = null
    override suspend fun send(f: Flight): String? = null
    override suspend fun stop(flightId: String): String? = null
}

private object NoSync : DeviceSyncModel {
    override val state = MutableStateFlow(DeviceSyncState(loaded = true))
    override suspend fun createKey() = Unit
    override suspend fun join(text: String) = false
    override suspend fun syncNow() = Unit
    override suspend fun leave() = Unit
    override suspend fun deleteFromServer() = false
}

/** What "Share flight" sends: the status in words, then the live page while one is on, or else the link that follows the flight in Keepsky. */
fun shareMessage(f: Flight, now: Instant, page: LivePage?, name: String): String {
    val text = shareText(f, now)
    return when {
        page != null -> text + "\n\n" + tr("Follow it live: ") + page.link
        // Nobody can follow a made-up flight, or one without a number.
        f.isSample || FlightNumber.parse(f.number) == null -> text
        else -> text + "\n\n" + tr("Track it in Keepsky: ") + FollowLink.make(f, name)
    }
}

/** Dark on white in both looks, with the empty edge that cameras need, and every square a whole number of pixels. */
@Composable
fun QrPattern(qr: InviteQr, description: String, modifier: Modifier = Modifier, size: Dp = 184.dp) = Canvas(modifier.size(size).semantics { contentDescription = description }) {
    drawRoundRect(Color.White, cornerRadius = CornerRadius(14.dp.toPx()))
    val module = floor(this.size.width / (qr.size + 8))
    val edge = floor((this.size.width - module * qr.size) / 2)
    for (y in 0 until qr.size) {
        var x = 0
        while (x < qr.size) {
            val from = x
            while (x < qr.size && qr.isDark(x, y)) x++
            if (x > from) drawRect(Color.Black, Offset(edge + from * module, edge + y * module), Size((x - from) * module, module)) else x++
        }
    }
}
