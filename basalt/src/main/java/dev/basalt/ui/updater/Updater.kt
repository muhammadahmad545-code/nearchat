package dev.basalt.ui.updater

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.delay
import org.json.JSONObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** A FileProvider subclass so this provider never clashes with one the app declares. */
class UpdateFileProvider : FileProvider()

enum class UpdatePhase { Idle, Checking, UpToDate, Available, Downloading, Ready, Error }

data class UpdateState(
    val phase: UpdatePhase = UpdatePhase.Idle,
    val update: UpdateInfo? = null,
    val progress: Float = 0f,
    val message: String? = null,
    val file: File? = null,
    /** Android has not yet allowed this app to install updates; Settings was opened. */
    val needsPermission: Boolean = false,
)

/**
 * Checks GitHub releases for a newer APK, downloads it with Android's DownloadManager (so the
 * download keeps going when the person leaves the app or the phone sleeps), verifies it (size and
 * SHA-256) and hands it to Android's installer. Checks every time the app starts, and again on
 * resume after [RESUME_RECHECK_MS]. Settings can call [check] at any time.
 */
@SuppressLint("StaticFieldLeak")
object BasaltUpdater {
    const val RESUME_RECHECK_MS = 15 * 60 * 1000L
    private const val PREFS = "basalt.updater"
    private const val K_LAST = "lastCheckAt"
    private const val K_SKIPPED = "skipped"
    private const val K_DL_ID = "downloadId"
    private const val K_DL_UPDATE = "downloadUpdate"
    private const val K_TEST = "testMode"
    private const val CHANNEL = "basalt_updates"
    private const val READY_NOTIFICATION = 7301

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(UpdateState())
    val state: StateFlow<UpdateState> = _state

    private var owner = ""
    private var repo = ""
    private var app: Context? = null
    private var pollJob: Job? = null

    /** Set from an adb-only intent extra in CI: treat the latest release as new so a real download can be tested. */
    @Volatile var testMode = false
        private set
    private var started = false

    /** CI only (adb intent extra): the next checks treat the latest release as an update. Stays on for this install. */
    fun enableTestMode() {
        testMode = true
        app?.let { prefs().edit().putBoolean(K_TEST, true).apply() }
        check()
    }

    var currentVersion: String = ""
        private set

    private val abis: List<String> get() = Build.SUPPORTED_ABIS.toList()
    private fun prefs() = app!!.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    /** The app's own external files folder: DownloadManager can write here without any permission. */
    private fun updatesDir(): File = (app!!.getExternalFilesDir("updates") ?: File(app!!.filesDir, "updates")).apply { mkdirs() }
    private fun dm() = app!!.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    /** Size of the installed app (its APK), for the Settings row. */
    val installedSize: Long
        get() = try { File(app!!.applicationInfo.sourceDir).length() } catch (_: Exception) { 0L }

    /** Call once from Application/Activity onCreate. Checks right away (silently). */
    fun start(context: Context, owner: String, repo: String) {
        this.owner = owner
        this.repo = repo
        if (started) return
        started = true
        app = context.applicationContext
        testMode = testMode || prefs().getBoolean(K_TEST, false)
        currentVersion = try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.0.0"
        } catch (_: Exception) {
            "0.0.0"
        }
        ensureChannel()
        scope.launch {
            cleanUp()
            restore()
            check(silent = true)
        }
    }

    /** Drops a finished or stale download once the app is already on that version (after an install). */
    private fun cleanUp() {
        val pending = pendingUpdate()
        if (pending != null && !GitHub.isNewer(pending.version, currentVersion) && !testMode) forget(deleteFile = true)
        val keep = pending?.let { fileFor(it).name }
        updatesDir().listFiles()?.forEach { if (it.name != keep) it.delete() }
        File(app!!.cacheDir, "basalt-updates").deleteRecursively()
    }

    /** Call from the activity's onResume; re-checks after 15 minutes in the background. */
    fun onResume() {
        val ctx = app ?: return
        scope.launch { restore() }
        val last = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(K_LAST, 0)
        if (System.currentTimeMillis() - last > RESUME_RECHECK_MS) check(silent = true)
    }

    private val busy get() = _state.value.phase == UpdatePhase.Checking || _state.value.phase == UpdatePhase.Downloading

    fun check(silent: Boolean = false) {
        if (busy || _state.value.phase == UpdatePhase.Ready || app == null || owner.isEmpty()) return
        if (app != null && prefs().getLong(K_DL_ID, -1) >= 0) return
        val before = _state.value
        if (!silent) _state.value = UpdateState(UpdatePhase.Checking)
        scope.launch {
            val result = fetch()
            prefs().edit().putLong(K_LAST, System.currentTimeMillis()).apply()
            _state.value = when (result) {
                is CheckResult.Available ->
                    if (silent && prefs().getString(K_SKIPPED, null) == result.update.version) {
                        if (before.phase == UpdatePhase.Checking) UpdateState() else before
                    } else UpdateState(UpdatePhase.Available, update = result.update)
                CheckResult.UpToDate ->
                    if (silent) (if (before.phase == UpdatePhase.Available) before else UpdateState()) else UpdateState(UpdatePhase.UpToDate)
                is CheckResult.Unavailable ->
                    if (silent) (if (_state.value.phase == UpdatePhase.Checking) UpdateState() else _state.value)
                    else UpdateState(UpdatePhase.Error, message = reasonText(result.reason))
            }
        }
    }

    fun reasonText(r: Reason) = when (r) {
        Reason.Offline -> "Couldn't check for updates. Updates need an internet connection; chatting never does."
        Reason.RateLimited -> "Too many update checks right now. Try again in a few minutes."
        Reason.NoRelease -> "No update has been published yet."
        Reason.NoApk -> "The latest version isn't available for this phone yet."
        Reason.ServerError -> "The update server didn't answer properly. Try again later."
    }

    private fun get(url: String, accept: String? = null): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 10_000
        if (accept != null) c.setRequestProperty("Accept", accept)
        return try {
            val code = c.responseCode
            code to (if (code == 200) c.inputStream.bufferedReader().use { it.readText() } else "")
        } finally {
            c.disconnect()
        }
    }

    private fun fetch(): CheckResult {
        val (code, body) = try {
            get("https://api.github.com/repos/$owner/$repo/releases/latest", "application/vnd.github+json")
        } catch (_: Exception) {
            return CheckResult.Unavailable(Reason.Offline)
        }
        if (code == 404) return CheckResult.Unavailable(Reason.NoRelease)
        if (code == 403 || code == 429) return CheckResult.Unavailable(Reason.RateLimited)
        if (code != 200) return CheckResult.Unavailable(Reason.ServerError)
        val release = GitHub.parseRelease(body) ?: return CheckResult.Unavailable(Reason.ServerError)
        var sidecar: String? = null
        val apk = GitHub.pickApk(release.assets, abis)
        if (apk != null && apk.digest == null) {
            release.assets.firstOrNull { it.name == "${apk.name}.sha256" }?.let { sums ->
                sidecar = try {
                    get(sums.url).takeIf { it.first == 200 }?.second
                } catch (_: Exception) {
                    null
                }
            }
        }
        return GitHub.evaluate(release, if (testMode) "0.0.0" else currentVersion, sidecar, abis)
    }

    private fun fileFor(u: UpdateInfo) = File(updatesDir(), "update-${u.version}.apk")

    private fun saveUpdate(u: UpdateInfo) = JSONObject()
        .put("version", u.version).put("notes", u.notes).put("pageUrl", u.pageUrl).put("apkUrl", u.apkUrl)
        .put("apkName", u.apkName).put("sizeBytes", u.sizeBytes).put("sha256", u.sha256 ?: "")
        .toString()

    private fun pendingUpdate(): UpdateInfo? = try {
        prefs().getString(K_DL_UPDATE, null)?.let { raw ->
            val j = JSONObject(raw)
            UpdateInfo(
                version = j.getString("version"), notes = j.optString("notes"), pageUrl = j.optString("pageUrl"),
                apkUrl = j.getString("apkUrl"), apkName = j.optString("apkName"), sizeBytes = j.optLong("sizeBytes"),
                sha256 = j.optString("sha256").ifEmpty { null },
            )
        }
    } catch (_: Exception) {
        null
    }

    private fun forget(deleteFile: Boolean) {
        val id = prefs().getLong(K_DL_ID, -1)
        val u = pendingUpdate()
        if (id >= 0) runCatching { dm().remove(id) }
        if (deleteFile && u != null) fileFor(u).delete()
        prefs().edit().remove(K_DL_ID).remove(K_DL_UPDATE).apply()
    }

    private fun query(id: Long): DownloadView {
        val u = pendingUpdate()
        return try {
            dm().query(DownloadManager.Query().setFilterById(id)).use { c ->
                if (!c.moveToFirst()) return DownloadView.Missing
                DownloadStatus.map(
                    c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                    c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                    c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
                    u?.sizeBytes ?: 0,
                )
            }
        } catch (_: Exception) {
            DownloadView.Missing
        }
    }

    /** Rebuild the state from DownloadManager: after the app was closed, the phone slept, or on every resume. */
    private fun restore() {
        val id = prefs().getLong(K_DL_ID, -1)
        val u = pendingUpdate() ?: return
        if (id < 0) return
        when (val v = query(id)) {
            is DownloadView.Running -> {
                _state.value = UpdateState(UpdatePhase.Downloading, u, v.progress)
                poll()
            }
            DownloadView.Done -> finish(u)
            DownloadView.Failed -> {
                forget(deleteFile = true)
                _state.value = UpdateState(UpdatePhase.Error, u, message = "The download stopped before it finished. Tap Retry to try again.")
            }
            DownloadView.Missing -> {
                // A Ready file whose job was cleared still counts if it verifies.
                if (fileFor(u).exists()) finish(u) else forget(deleteFile = false)
            }
        }
    }

    /** Verify the finished file (size and SHA-256) and offer Install. */
    private fun finish(u: UpdateInfo) {
        val file = fileFor(u)
        val problem = when {
            !file.exists() -> "The downloaded update could not be found. Tap Retry to download it again."
            u.sizeBytes > 0 && file.length() != u.sizeBytes -> "The download was incomplete. Tap Retry to try again."
            u.sha256 != null && sha256(file) != u.sha256 -> "The downloaded update failed its integrity check and was discarded."
            else -> null
        }
        if (problem != null) {
            forget(deleteFile = true)
            _state.value = UpdateState(UpdatePhase.Error, u, message = problem)
        } else {
            _state.value = UpdateState(UpdatePhase.Ready, u, 1f, file = file, needsPermission = _state.value.needsPermission && _state.value.phase == UpdatePhase.Ready)
        }
    }

    private fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** Progress updates while the app is open. The download itself never depends on this loop. */
    private fun poll() {
        if (pollJob?.isActive == true) return
        pollJob = scope.launch {
            while (true) {
                val id = prefs().getLong(K_DL_ID, -1)
                val u = pendingUpdate() ?: break
                if (id < 0) break
                when (val v = query(id)) {
                    is DownloadView.Running -> _state.value = UpdateState(UpdatePhase.Downloading, u, v.progress)
                    else -> {
                        restore()
                        break
                    }
                }
                delay(500)
            }
        }
    }

    /** Start the download with DownloadManager; it carries on in the background until it finishes. */
    fun download() {
        val update = _state.value.update ?: return
        if (busy) return
        val ctx = app ?: return
        scope.launch {
            val dir = updatesDir()
            val free = try { StatFs(dir.absolutePath).availableBytes } catch (_: Exception) { 0L }
            if (free in 1 until update.sizeBytes * 2) {
                _state.value = UpdateState(UpdatePhase.Error, update, message = "Not enough free storage to download the update.")
                return@launch
            }
            forget(deleteFile = true)
            fileFor(update).delete()
            val label = ctx.applicationInfo.loadLabel(ctx.packageManager).toString()
            val id = try {
                dm().enqueue(
                    DownloadManager.Request(Uri.parse(update.apkUrl))
                        .setTitle("Updating $label")
                        .setDescription("Version ${update.version}")
                        .setMimeType("application/vnd.android.package-archive")
                        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                        .setAllowedOverMetered(true)
                        .setAllowedOverRoaming(true)
                        .setDestinationInExternalFilesDir(ctx, "updates", fileFor(update).name),
                )
            } catch (e: Exception) {
                _state.value = UpdateState(UpdatePhase.Error, update, message = "Could not start the download. Try again in a moment.")
                return@launch
            }
            prefs().edit().putLong(K_DL_ID, id).putString(K_DL_UPDATE, saveUpdate(update)).apply()
            _state.value = UpdateState(UpdatePhase.Downloading, update, 0f)
            poll()
        }
    }

    fun cancel() {
        val update = _state.value.update
        pollJob?.cancel()
        scope.launch {
            forget(deleteFile = true)
            _state.value = if (update != null) UpdateState(UpdatePhase.Available, update) else UpdateState()
        }
    }

    private fun ensureChannel() {
        val ctx = app ?: return
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, "App updates", NotificationManager.IMPORTANCE_DEFAULT))
            }
        }
    }

    /** Called by [UpdateDownloadReceiver] when DownloadManager finishes, even if the app is closed. */
    internal fun onDownloadComplete(context: Context, id: Long) {
        val ctx = context.applicationContext
        if (app == null) app = ctx
        if (prefs().getLong(K_DL_ID, -1) != id) return
        val u = pendingUpdate() ?: return
        if (query(id) != DownloadView.Done) return
        scope.launch { restore() }
        try {
            ensureChannel()
            if (!NotificationManagerCompat.from(ctx).areNotificationsEnabled()) return
            if (Build.VERSION.SDK_INT >= 33 &&
                ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) return
            val launch = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP) ?: return
            val tap = PendingIntent.getActivity(ctx, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val label = ctx.applicationInfo.loadLabel(ctx.packageManager).toString()
            val n = NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("Update ready — tap to install")
                .setContentText("$label ${u.version} has downloaded.")
                .setContentIntent(tap)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(ctx).notify(READY_NOTIFICATION, n)
        } catch (_: SecurityException) {
            // Notifications not allowed: the app shows Install next time it opens.
        }
    }

    fun canInstall(): Boolean = app?.packageManager?.canRequestPackageInstalls() ?: false

    /** Open Android's installer for the verified APK, asking for the install permission first if needed. */
    fun install(context: Context) {
        val s = _state.value
        val file = s.file ?: return
        val update = s.update ?: return
        try {
            if (!context.packageManager.canRequestPackageInstalls()) {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
                _state.value = s.copy(needsPermission = true)
                return
            }
            require(file.canonicalPath.startsWith(updatesDir().canonicalPath)) { "Refusing to install a file outside the updates folder" }
            NotificationManagerCompat.from(context).cancel(READY_NOTIFICATION)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.basalt.updates", file)
            context.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            _state.value = s.copy(needsPermission = false)
        } catch (e: Exception) {
            _state.value = UpdateState(UpdatePhase.Error, update, message = "Could not open the installer: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /** Hide this version until a newer one appears. */
    fun skip() {
        _state.value.update?.version?.let { v -> app?.let { prefs().edit().putString(K_SKIPPED, v).apply() } }
        _state.value = UpdateState()
    }

    fun dismiss() {
        _state.value = UpdateState()
    }

}

/** DownloadManager tells us here when the update finished, even while the app is closed. */
class UpdateDownloadReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
        val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1)
        if (id >= 0) BasaltUpdater.onDownloadComplete(context, id)
    }
}
