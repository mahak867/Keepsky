package app.keepsky.platform

import android.Manifest
import android.content.ComponentName
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.accessibility.AccessibilityManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Coord
import app.keepsky.core.plane.Paint
import app.keepsky.core.travel.CalendarEvent
import app.keepsky.core.travel.SharedText
import app.keepsky.ui.settings.AppIcon
import app.keepsky.ui.kit.AlertsAnswer
import app.keepsky.ui.kit.CalendarAnswer
import app.keepsky.ui.kit.Device
import app.keepsky.ui.kit.PickedPhoto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalTime
import java.util.Locale

/** What the screens ask of the phone. Make it in onCreate: Android takes the picker and the permission question only then. */
class AndroidDevice(private val activity: ComponentActivity, private val alerts: Alerts) : Device {
    private val photos = PhotoPrep(activity.contentResolver)
    private var onPhoto: ((PickedPhoto) -> Unit)? = null
    private var square = false
    private var onAlerts: ((AlertsAnswer) -> Unit)? = null
    private var askedAt = 0L
    private var couldExplain = false

    private val picker = activity.registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> picked(uri) }
    private val saver = activity.registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri -> save(uri) }
    private val opener = activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> opened(uri) }
    private var onText: ((SharedText?) -> Unit)? = null
    private val camera = activity.registerForActivityResult(ActivityResultContracts.TakePicture()) { taken -> photographed(taken) }
    private var onPass: ((SharedText?) -> Unit)? = null
    private var anyCode = false
    private val passPhoto get() = File(activity.cacheDir, "shared/pass.jpg")
    private val calendarPermission = activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { calendarAnswered(it) }
    private var onCalendar: ((CalendarAnswer) -> Unit)? = null
    private var toSave: Pair<String, (Boolean) -> Unit>? = null
    private val permission = activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { answered() }

    private val allowed = mutableStateOf(alerts.allowed)
    override val alertsAllowed: State<Boolean> get() = allowed
    private val lockScreen = LockScreen(activity)
    private val countdown = mutableStateOf(lockScreen.allowed)
    override val countdownAllowed: State<Boolean> get() = countdown

    private val wakes = Wakes(activity)
    private val ringing = mutableStateOf(wakes.allowed)
    override val ringingAllowed: State<Boolean> get() = ringing

    /** Notifications can be switched on or off in the phone's settings while the app is away. */
    fun returned() {
        allowed.value = alerts.allowed
        countdown.value = lockScreen.allowed
        ringing.value = wakes.allowed
    }

    private fun wayIn(icon: AppIcon) = ComponentName(activity.packageName, "app.keepsky.Icon${icon.name}")

    override var appIcon: AppIcon?
        get() = AppIcon.entries.firstOrNull { activity.packageManager.getComponentEnabledSetting(wayIn(it)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED } ?: AppIcon.Day
        set(icon) {
            if (icon == null) return
            // The new one first, so that there is never a moment without a way in.
            val order = listOf(icon) + (AppIcon.entries - icon)
            for (one in order) activity.packageManager.setComponentEnabledSetting(
                wayIn(one), if (one == icon) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP,
            )
        }

    override fun shareText(text: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        open(Intent.createChooser(send, null))
    }

    override fun shareImage(image: ImageBitmap, name: String, text: String, onDone: (Boolean) -> Unit) {
        activity.lifecycleScope.launch {
            val file = withContext(Dispatchers.IO) {
                runCatching {
                    val folder = File(activity.cacheDir, "shared").apply { mkdirs() }
                    // Only the newest is kept: the app it went to has made its own copy by the next time.
                    folder.listFiles()?.forEach { it.delete() }
                    File(folder, "$name.png").also { f -> f.outputStream().use { image.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) } }
                }.getOrNull()
            } ?: return@launch onDone(false)
            val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.shared", file)
            val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri(null, uri) }
            if (text.isNotEmpty()) send.putExtra(Intent.EXTRA_TEXT, text)
            open(Intent.createChooser(send, null))
            onDone(true)
        }
    }

    /** Before Android 10 this would need permission to change every file on the phone. */
    override val canSaveImages: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    override fun saveImage(image: ImageBitmap, name: String, onDone: (Boolean) -> Unit) {
        activity.lifecycleScope.launch { onDone(withContext(Dispatchers.IO) { runCatching { keep(image, name) }.getOrDefault(false) }) }
    }

    private fun keep(image: ImageBitmap, name: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val photos = activity.contentResolver
        val about = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$name.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Keepsky")
            // Other apps see it only once it is whole.
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val place = photos.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), about) ?: return false
        val written = runCatching { photos.openOutputStream(place)?.use { image.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) } == true }.getOrDefault(false)
        if (written) photos.update(place, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null) else photos.delete(place, null, null)
        return written
    }

    override val screenReaderOn: Boolean
        get() = activity.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true

    override fun openUrl(url: String) {
        val page = Uri.parse(url)
        if (page.scheme != "https") return
        open(Intent(Intent.ACTION_VIEW, page).addCategory(Intent.CATEGORY_BROWSABLE))
    }

    override fun writeMail(to: String, subject: String) =
        open(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(to) + "?subject=" + Uri.encode(subject))))

    override fun openMap(at: Coord, name: String) {
        // Always with a dot, whatever the phone's language.
        val spot = String.format(Locale.US, "%.5f,%.5f", at.lat, at.lon)
        open(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$spot?q=$spot(${Uri.encode(name)})")))
    }

    override fun copy(text: String) {
        activity.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Keepsky", text))
    }

    override fun saveCsv(name: String, text: String, onResult: (Boolean) -> Unit) {
        toSave = text to onResult
        try {
            saver.launch(name)
        } catch (_: ActivityNotFoundException) {
            toSave = null
            onResult(false)
        }
    }

    /** Only what is surely empty: the person may have picked an older file to write over. */
    private fun isEmpty(uri: Uri): Boolean = runCatching { activity.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize == 0L } }.getOrNull() == true

    private fun save(uri: Uri?) {
        val wanted = toSave
        toSave = null
        if (uri == null) return
        activity.lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) {
                // Gone when the system closed the app meanwhile. The empty file it made then is of no use to anyone.
                if (wanted == null) false.also { if (isEmpty(uri)) runCatching { DocumentsContract.deleteDocument(activity.contentResolver, uri) } }
                else runCatching { checkNotNull(activity.contentResolver.openOutputStream(uri, "wt")).use { it.write(wanted.first.toByteArray()) } }.isSuccess
            }
            wanted?.second?.invoke(saved)
        }
    }

    override fun openText(onResult: (SharedText?) -> Unit) {
        onText = onResult
        try {
            opener.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "application/ics", "application/octet-stream", "application/pdf", "image/*"))
        } catch (_: ActivityNotFoundException) {
            onText = null
            onResult(null)
        }
    }

    override fun photographPass(onResult: (SharedText?) -> Unit) = photograph(codes = false, onResult)

    override fun photographCode(onResult: (List<String>?) -> Unit) = photograph(codes = true) { onResult(it?.passes) }

    private fun photograph(codes: Boolean, onResult: (SharedText?) -> Unit) {
        anyCode = codes
        try {
            val photo = passPhoto.apply { parentFile?.mkdirs(); delete() }
            onPass = onResult
            camera.launch(FileProvider.getUriForFile(activity, "${activity.packageName}.shared", photo))
        } catch (_: ActivityNotFoundException) {
            onPass = null
            onResult(null)
        } catch (_: SecurityException) {
            onPass = null
            onResult(null)
        }
    }

    private fun photographed(taken: Boolean) {
        val tell = onPass
        onPass = null
        activity.lifecycleScope.launch {
            val read = withContext(Dispatchers.IO) {
                // It may show a name and a booking, so it goes as soon as it is read.
                try { if (taken && tell != null) runCatching { PassFiles(activity.applicationContext).picture(passPhoto.readBytes(), null, codes = anyCode) }.getOrNull() else null } finally { passPhoto.delete() }
            }
            if (taken) tell?.invoke(read)
        }
    }

    override fun readCalendar(onResult: (CalendarAnswer) -> Unit) {
        onCalendar = onResult
        if (ContextCompat.checkSelfPermission(activity, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED) calendarAnswered(true) else calendarPermission.launch(Manifest.permission.READ_CALENDAR)
    }

    private fun calendarAnswered(allowed: Boolean) {
        val tell = onCalendar ?: return
        onCalendar = null
        if (!allowed) return tell(CalendarAnswer.Refused)
        activity.lifecycleScope.launch { tell(PhoneCalendar(activity.applicationContext).read(Instant.now())?.let(CalendarAnswer::Read) ?: CalendarAnswer.Unreadable) }
    }

    private fun opened(uri: Uri?) {
        val tell = onText
        onText = null
        if (uri == null || tell == null) return
        activity.lifecycleScope.launch { tell(SharedTextReader(activity.applicationContext).read(uri)) }
    }

    override fun addToCalendar(event: CalendarEvent) = open(
        Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, event.start.toEpochMilli())
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, event.end.toEpochMilli())
            .putExtra(CalendarContract.Events.TITLE, event.title)
            .putExtra(CalendarContract.Events.EVENT_LOCATION, event.place)
            .putExtra(CalendarContract.Events.DESCRIPTION, event.notes)
            .putExtra(CalendarContract.Events.EVENT_TIMEZONE, event.zone.id),
    )

    override fun pickPhoto(square: Boolean, onResult: (PickedPhoto) -> Unit) {
        this.square = square
        onPhoto = onResult
        try {
            picker.launch(PickVisualMediaRequest.Builder().setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly).build())
        } catch (_: ActivityNotFoundException) {
            picked(null)
        }
    }

    private fun picked(uri: Uri?) {
        // Gone when the system closed the app while the picker was open. The screen starts again then, and so does its question.
        val tell = onPhoto ?: return
        onPhoto = null
        if (uri == null) return tell(PickedPhoto.Cancelled)
        activity.lifecycleScope.launch { tell(photos.prepare(uri, square)?.let(PickedPhoto::Ready) ?: PickedPhoto.Unreadable) }
    }

    override fun requestAlerts(onResult: (AlertsAnswer) -> Unit) {
        returned()
        // Before Android 13 there is no question to ask: notifications are on until someone turns them off.
        // A second tap while the question is up.
        if (onAlerts != null) return
        if (allowed.value) return onResult(AlertsAnswer.Allowed)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return onResult(AlertsAnswer.NotAsked)
        onAlerts = onResult
        askedAt = SystemClock.elapsedRealtime()
        couldExplain = explains()
        permission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun answered() {
        returned()
        // Android doesn't say whether it showed its question. After a second no it answers for the person, at once.
        val shown = couldExplain || explains() || SystemClock.elapsedRealtime() - askedAt > NO_ONE_THAT_FAST
        val tell = onAlerts
        onAlerts = null
        tell?.invoke(if (allowed.value) AlertsAnswer.Allowed else if (shown) AlertsAnswer.Refused else AlertsAnswer.NotAsked)
    }

    private fun explains() = ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)

    override fun openAlertSettings() =
        open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName))

    override fun testAlert() = alerts.test()

    override fun allowRinging() {
        val page = wakes.page()
        if (page == null) openAlertSettings() else open(page)
    }

    /** The model. The name someone gave their phone often holds their own name, which has no need to travel. */
    override val deviceName: String
        get() {
            val maker = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() }
            val model = Build.MODEL.orEmpty()
            return (if (model.startsWith(maker, ignoreCase = true)) model else "$maker $model").trim().ifEmpty { "Android" }.take(40)
        }

    override fun setAlarm(at: LocalTime, label: String) {
        val clock = Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, at.hour).putExtra(AlarmClock.EXTRA_MINUTES, at.minute).putExtra(AlarmClock.EXTRA_MESSAGE, label)
        try {
            activity.startActivity(clock)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(activity, tr("This phone has no clock app to set an alarm with."), Toast.LENGTH_LONG).show()
        } catch (_: SecurityException) {
            Toast.makeText(activity, tr("This phone has no clock app to set an alarm with."), Toast.LENGTH_LONG).show()
        }
    }

    override fun paint(bytes: ByteArray): Paint? = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let { b ->
        Paint(b.width, b.height, IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }).also { b.recycle() }
    }

    override fun picture(pixels: IntArray, width: Int, height: Int): ImageBitmap =
        Bitmap.createBitmap(pixels, 0, width, width, height, Bitmap.Config.ARGB_8888).asImageBitmap()

    override fun tap(kind: Device.Tap) {
        val new = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        val feel = when (kind) {
            Device.Tap.Light -> HapticFeedbackConstants.CONTEXT_CLICK
            Device.Tap.Success -> if (new) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CONTEXT_CLICK
            Device.Tap.Warning -> if (new) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
        }
        // Follows the phone's own touch feedback setting, and needs no permission to vibrate.
        activity.window.decorView.performHapticFeedback(feel)
    }

    private fun open(intent: Intent) {
        try {
            activity.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            // Nothing on this phone can do it.
        }
    }

    private companion object {
        /** Quicker than anyone reads and answers a question, in milliseconds. */
        const val NO_ONE_THAT_FAST = 1000L
    }
}
