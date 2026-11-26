package dev.basalt.ui.updater

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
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
 * Checks GitHub releases for a newer APK, downloads and verifies it (size and SHA-256),
 * and hands it to Android's installer. Checks every time the app starts, and again on resume
 * after [RESUME_RECHECK_MS]. Settings can call [check] at any time.
 */
@SuppressLint("StaticFieldLeak")
object BasaltUpdater {
    const val RESUME_RECHECK_MS = 15 * 60 * 1000L
    private const val PREFS = "basalt.updater"
    private const val K_LAST = "lastCheckAt"
    private const val K_SKIPPED = "skipped"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(UpdateState())
    val state: StateFlow<UpdateState> = _state

    private var owner = ""
    private var repo = ""
    private var app: Context? = null
    private var downloadJob: Job? = null
    @Volatile private var cancelled = false

    var currentVersion: String = ""
        private set
    val releasesUrl get() = "https://github.com/$owner/$repo/releases"

    private val abis: List<String> get() = Build.SUPPORTED_ABIS.toList()
    private fun prefs() = app!!.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun updatesDir() = File(app!!.cacheDir, "basalt-updates").apply { mkdirs() }

    /** Call once from Application/Activity onCreate. Checks right away (silently). */
    fun start(context: Context, owner: String, repo: String) {
        this.owner = owner
        this.repo = repo
        if (app != null) return
        app = context.applicationContext
        currentVersion = try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.0.0"
        } catch (_: Exception) {
            "0.0.0"
        }
        scope.launch { updatesDir().listFiles()?.forEach { it.delete() } }
        check(silent = true)
    }

    /** Call from the activity's onResume; re-checks after 15 minutes in the background. */
    fun onResume() {
        val ctx = app ?: return
        val last = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(K_LAST, 0)
        if (System.currentTimeMillis() - last > RESUME_RECHECK_MS) check(silent = true)
    }

    private val busy get() = _state.value.phase == UpdatePhase.Checking || _state.value.phase == UpdatePhase.Downloading

    fun check(silent: Boolean = false) {
        if (busy || _state.value.phase == UpdatePhase.Ready || app == null || owner.isEmpty()) return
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
        Reason.Offline -> "Couldn't reach GitHub. Updates need an internet connection; chatting never does."
        Reason.RateLimited -> "GitHub is limiting requests right now. Try again in a few minutes."
        Reason.NoRelease -> "No release has been published yet."
        Reason.NoApk -> "The latest release has no APK for this phone."
        Reason.ServerError -> "GitHub returned an unexpected response. Try again later."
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
        return GitHub.evaluate(release, currentVersion, sidecar, abis)
    }

    /** Download the APK, verify size and SHA-256, then move to the ready state. */
    fun download() {
        val update = _state.value.update ?: return
        if (busy) return
        val ctx = app ?: return
        val free = try { StatFs(ctx.cacheDir.absolutePath).availableBytes } catch (_: Exception) { 0L }
        if (free in 1 until update.sizeBytes * 2) {
            _state.value = UpdateState(UpdatePhase.Error, update, message = "Not enough free storage to download the update.")
            return
        }
        cancelled = false
        _state.value = UpdateState(UpdatePhase.Downloading, update)
        downloadJob = scope.launch {
            val out = File(updatesDir(), "update-${update.version}.apk")
            try {
                out.delete()
                val c = URL(update.apkUrl).openConnection() as HttpURLConnection
                c.connectTimeout = 30_000
                c.readTimeout = 30_000
                if (c.responseCode != 200) throw Failure("Could not download the update. Check your connection and try again.")
                val total = c.contentLengthLong.takeIf { it > 0 } ?: update.sizeBytes
                val md = MessageDigest.getInstance("SHA-256")
                var received = 0L
                var lastTick = 0f
                c.inputStream.use { input ->
                    out.outputStream().use { o ->
                        val buf = ByteArray(64 * 1024)
                        while (isActive) {
                            if (cancelled) throw Cancelled()
                            val n = input.read(buf)
                            if (n < 0) break
                            o.write(buf, 0, n)
                            md.update(buf, 0, n)
                            received += n
                            val progress = if (total > 0) (received.toFloat() / total).coerceIn(0f, 1f) else 0f
                            if (progress - lastTick >= 0.01f || progress >= 1f) {
                                lastTick = progress
                                _state.value = UpdateState(UpdatePhase.Downloading, update, progress)
                            }
                        }
                    }
                }
                c.disconnect()
                if (update.sizeBytes > 0 && received != update.sizeBytes) throw Failure("The download was incomplete. Please try again.")
                val hex = md.digest().joinToString("") { "%02x".format(it) }
                if (update.sha256 != null && hex != update.sha256) {
                    throw Failure("The downloaded update failed its integrity check and was discarded.")
                }
                _state.value = UpdateState(UpdatePhase.Ready, update, 1f, file = out)
            } catch (_: Cancelled) {
                out.delete()
                _state.value = UpdateState(UpdatePhase.Available, update)
            } catch (e: Failure) {
                out.delete()
                _state.value = UpdateState(UpdatePhase.Error, update, message = e.message)
            } catch (_: Exception) {
                out.delete()
                _state.value = if (cancelled) UpdateState(UpdatePhase.Available, update)
                else UpdateState(UpdatePhase.Error, update, message = "Could not download the update. Check your connection and try again.")
            }
        }
    }

    fun cancel() {
        cancelled = true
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

    fun openReleases(context: Context) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(releasesUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }

    private class Cancelled : Exception()
    private class Failure(message: String) : Exception(message)
}
