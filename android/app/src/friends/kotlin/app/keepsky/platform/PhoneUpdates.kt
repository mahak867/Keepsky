package app.keepsky.platform

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.IntentCompat
import androidx.core.content.edit
import androidx.core.content.pm.PackageInfoCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.keepsky.BuildConfig
import app.keepsky.MainActivity
import app.keepsky.R
import app.keepsky.core.i18n.tr
import app.keepsky.core.update.AppUpdate
import app.keepsky.core.update.AppUpdates
import app.keepsky.graph
import app.keepsky.ui.update.UpdateCenter
import app.keepsky.ui.update.UpdateState
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

fun updates(context: Context, scope: CoroutineScope, http: OkHttpClient, isVisible: () -> Boolean): UpdateCenter = PhoneUpdates(context, scope, http, isVisible)

/**
 * Keeps the testers' build up to date. Android itself refuses an update that isn't signed with the key of the app it
 * replaces; the same is checked here first, so that a wrong file is never even offered to it.
 */
class PhoneUpdates(private val context: Context, private val scope: CoroutineScope, private val http: OkHttpClient, private val isVisible: () -> Boolean) : UpdateCenter {
    private val saved = context.getSharedPreferences("keepsky.updates", Context.MODE_PRIVATE)
    private val now = mutableStateOf<UpdateState>(UpdateState.Resting())
    private val byItself = mutableStateOf(saved.getBoolean(AUTOMATIC, true))
    override val state get() = now
    override val automatic get() = byItself
    private val work = Mutex()
    private var offered: AppUpdate? = null
    private var looked = false

    init { schedule() }

    override fun setAutomatic(on: Boolean) {
        byItself.value = on
        saved.edit { putBoolean(AUTOMATIC, on) }
        schedule()
    }

    override fun check() { scope.launch { look(asked = true) } }

    /** When the app comes on screen: each time it is started, and after that not more than once an hour. */
    override fun returned() {
        // Back from the phone's own page. Most phones close an app the moment it is allowed there, so this may be a new start.
        if (System.currentTimeMillis() - saved.getLong(WANTED, 0) in 0..600_000 && mayInstall) {
            looked = true
            install()
            return
        }
        if (now.value is UpdateState.Installing) say(offered?.let { UpdateState.Ready(it.versionName) } ?: UpdateState.Resting())
        val last = saved.getLong(LOOKED, 0)
        val age = System.currentTimeMillis() - last
        val first = !looked
        looked = true
        if (offered == null && (first || age !in 0..3_600_000)) scope.launch { look(asked = false) }
    }

    override fun install() {
        if (mayInstall) {
            saved.edit { remove(WANTED) }
            scope.launch { bring(quietly = false) }
            return
        }
        // Asked once, before anything is fetched, so that the phone doesn't stop in the middle of an update for it.
        saved.edit(commit = true) { putLong(WANTED, System.currentTimeMillis()) }
        offered?.let { say(UpdateState.Ready(it.versionName, tr("Switch on \u201cAllow from this source\u201d, then come back. Your phone asks this only once."))) }
        val page = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { context.startActivity(page) } catch (_: ActivityNotFoundException) { scope.launch { bring(quietly = false) } }
    }

    private val mayInstall: Boolean get() = context.packageManager.canRequestPackageInstalls()

    private fun say(s: UpdateState) = Snapshot.withMutableSnapshot { now.value = s }

    /** Whether there is something newer. Says so on screen, and only what was [asked] for may also say that it failed. */
    suspend fun look(asked: Boolean): AppUpdate? = work.withLock {
        if (asked) say(UpdateState.Looking)
        try {
            val text = withContext(Dispatchers.IO) {
                http.newCall(Request.Builder().url(BuildConfig.UPDATE_URL).header("Cache-Control", "no-cache").build()).execute().use { r ->
                    if (!r.isSuccessful) throw IOException("${r.code}")
                    r.peekBody(20_000).string()
                }
            }
            val update = AppUpdates.read(text, BuildConfig.VERSION_CODE.toLong())
            saved.edit { putLong(LOOKED, System.currentTimeMillis()) }
            offered = update
            say(if (update == null) UpdateState.Resting(if (asked) tr("You have the newest version.") else null) else UpdateState.Ready(update.versionName))
            update
        } catch (_: IOException) {
            if (asked) say(UpdateState.Resting(tr("That didn't work. Check your connection and try again.")))
            null
        } catch (_: IllegalArgumentException) {
            if (asked) say(UpdateState.Resting(tr("That didn't work. Check your connection and try again.")))
            null
        }
    }

    /** [quietly] is without anyone there: then it only goes on while the app is off the screen. */
    suspend fun bring(quietly: Boolean) {
        val update = offered ?: look(asked = !quietly) ?: return
        work.withLock {
            try {
                val file = fetch(update)
                problem(file, update)?.let { file.delete(); return@withLock say(UpdateState.Ready(update.versionName, it)) }
                if (quietly && isVisible()) return@withLock say(UpdateState.Ready(update.versionName))
                say(UpdateState.Installing(update.versionName))
                saved.edit(commit = true) { putBoolean(ASKED, !quietly) }
                withContext(Dispatchers.IO) { hand(file) }
            } catch (_: IOException) {
                say(UpdateState.Ready(update.versionName, tr("That didn't work. Check your connection and try again.")))
            }
        }
    }

    private suspend fun fetch(update: AppUpdate): File = withContext(Dispatchers.IO) {
        val folder = File(context.cacheDir, "updates").apply { mkdirs() }
        val file = File(folder, update.apk)
        folder.listFiles()?.filter { it != file }?.forEach { it.delete() }
        if (file.length() == update.size && hash(file) == update.sha256) return@withContext file
        say(UpdateState.Fetching(update.versionName, 0f))
        val calm = http.newBuilder().readTimeout(60, TimeUnit.SECONDS).build()
        calm.newCall(Request.Builder().url(update.address(BuildConfig.UPDATE_URL)).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("${r.code}")
            val body = r.body ?: throw IOException("Nothing came")
            file.outputStream().use { out ->
                val part = ByteArray(1 shl 16)
                var got = 0L; var told = 0
                body.byteStream().use { from ->
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = from.read(part)
                        if (n < 0) break
                        got += n
                        if (got > update.size) throw IOException("Too long")
                        out.write(part, 0, n)
                        val percent = (got * 100 / update.size).toInt()
                        if (percent != told) { told = percent; say(UpdateState.Fetching(update.versionName, percent / 100f)) }
                    }
                }
            }
        }
        file
    }

    private fun hash(file: File): String {
        val sum = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { from ->
            val part = ByteArray(1 shl 16)
            while (true) { val n = from.read(part); if (n < 0) break; sum.update(part, 0, n) }
        }
        return sum.digest().joinToString("") { "%02x".format(it) }
    }

    /** Why [file] must not be installed, or null when it is whole, newer, and signed by whoever signed this app. */
    @Suppress("DEPRECATION", "InlinedApi")
    private suspend fun problem(file: File, update: AppUpdate): String? = withContext(Dispatchers.IO) {
        if (file.length() != update.size || hash(file) != update.sha256) return@withContext tr("The download was damaged. Try again.")
        val packages = context.packageManager
        // Some versions of Android leave the newer list of signers empty for a file, and only fill the older one.
        val sameSigner = listOf(PackageManager.GET_SIGNING_CERTIFICATES, PackageManager.GET_SIGNATURES).any { which ->
            val ours = signers(packages.getPackageInfo(context.packageName, which))
            ours.isNotEmpty() && packages.getPackageArchiveInfo(file.path, which)?.let(::signers) == ours
        }
        val found = packages.getPackageArchiveInfo(file.path, 0)
        val fits = sameSigner && found != null && found.packageName == context.packageName && PackageInfoCompat.getLongVersionCode(found) == update.versionCode
        if (fits) null else tr("This update doesn't come from Keepsky, so it wasn't installed.")
    }

    @Suppress("DEPRECATION")
    private fun signers(p: PackageInfo): Set<String> =
        (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) p.signingInfo?.apkContentsSigners ?: p.signatures else p.signatures).orEmpty().map { it.toCharsString() }.toSet()

    private fun hand(file: File) {
        val installer = context.packageManager.packageInstaller
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(file.length())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("keepsky", 0, file.length()).use { out -> file.inputStream().use { it.copyTo(out) }; session.fsync(out) }
            session.commit(answer(id).intentSender)
        }
    }

    /** The phone writes its answer into this one, so it has to be changeable; it can only go to our own receiver. */
    private fun answer(id: Int): PendingIntent = PendingIntent.getBroadcast(
        context, id, Intent(context, UpdateReceiver::class.java).setAction(ANSWER),
        PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0,
    )

    /** What the phone made of it. Success never gets here: by then this process is gone. */
    fun answered(intent: Intent) {
        val version = offered?.versionName.orEmpty()
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val ask = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) ?: return
                if (isVisible()) context.startActivity(ask)
                else tell(tr("A new version is ready"), tr("Tap to install it. Your flights and settings stay as they are."), PendingIntent.getActivity(context, 1, ask, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            }
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_FAILURE_ABORTED -> say(UpdateState.Ready(version))
            PackageInstaller.STATUS_FAILURE_STORAGE -> say(UpdateState.Ready(version, tr("There isn't enough room on this phone for the update.")))
            else -> say(UpdateState.Ready(version, tr("Your phone didn't install it. Try again, or download Keepsky again from the page you had it from.")))
        }
    }

    /** After an update somebody waited for, which closed the app. */
    fun replaced() {
        File(context.cacheDir, "updates").deleteRecursively()
        if (!saved.getBoolean(ASKED, false)) return
        saved.edit { putBoolean(ASKED, false) }
        tell(tr("Keepsky is up to date"), tr("You have %@", BuildConfig.VERSION_NAME) + ". " + tr("Tap to open it."), PendingIntent.getActivity(
            context, 2, Intent(context, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE,
        ))
    }

    @SuppressLint("MissingPermission")
    private fun tell(title: String, text: String, tap: PendingIntent) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, tr("New versions"), NotificationManager.IMPORTANCE_DEFAULT))
        val note: Notification = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.plane_black).setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(tap).setAutoCancel(true).setOnlyAlertOnce(true).build()
        manager.notify(CHANNEL, 1, note)
    }

    private fun schedule() {
        val manager = WorkManager.getInstance(context)
        if (!byItself.value) { manager.cancelUniqueWork(NAME); return }
        val calm = Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).setRequiresBatteryNotLow(true).setRequiresStorageNotLow(true).build()
        manager.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<UpdateWorker>(6, TimeUnit.HOURS).setConstraints(calm).build())
    }

    companion object {
        const val ANSWER = "app.keepsky.UPDATE_ANSWER"
        private const val CHANNEL = "updates"
        private const val NAME = "updates"
        private const val AUTOMATIC = "automatic"
        private const val LOOKED = "looked"
        private const val ASKED = "asked"
        private const val WANTED = "wanted"
    }
}

/** A few times a day on Wi-Fi, while the app is closed. */
class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val graph = applicationContext.graph
        val updates = graph.updates as? PhoneUpdates ?: return Result.success()
        if (!graph.visible && updates.look(asked = false) != null) updates.bring(quietly = true)
        return Result.success()
    }
}

class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val updates = context.graph.updates as? PhoneUpdates ?: return
        when (intent.action) {
            PhoneUpdates.ANSWER -> updates.answered(intent)
            Intent.ACTION_MY_PACKAGE_REPLACED -> updates.replaced()
        }
    }
}
