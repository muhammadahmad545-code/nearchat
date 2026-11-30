package dev.basalt.nearchat

import android.app.Application
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import dev.basalt.nearchat.core.Mesh
import dev.basalt.nearchat.core.MeshService
import dev.basalt.nearchat.core.Prefs
import dev.basalt.nearchat.ui.NearchatApp
import dev.basalt.ui.updater.BasaltUpdater
import kotlinx.coroutines.flow.MutableStateFlow

class NearchatApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        dev.basalt.ui.theme.BasaltLook.load(this)
        Mesh.init(this)
    }
}

class MainActivity : FragmentActivity() {
    companion object {
        /** A route requested by a shortcut, notification or tile (nearchat://...). */
        val pendingLink = MutableStateFlow<String?>(null)
        val locked = MutableStateFlow(false)
    }

    private var backgroundAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Mesh.init(this)
        if (savedInstanceState == null) locked.value = Prefs.appLock.value
        BasaltUpdater.start(this, owner = "muhammadahmad545-code", repo = "nearchat")
        handle(intent)
        setContent { NearchatApp(activity = this) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        // CI only: `adb shell am start ... --es basalt.update_test 1` lets the emulator test a real background update.
        if (intent?.getStringExtra("basalt.update_test") == "1") BasaltUpdater.enableTestMode()
        intent?.data?.let { uri -> if (uri.scheme == "nearchat") pendingLink.value = (uri.host ?: "") + (uri.path ?: "") }
    }

    override fun onStart() {
        super.onStart()
        Mesh.acquire("ui")
        if (Prefs.stayReachable.value && Prefs.profile.value != null) MeshService.start(this)
        // Lock again after the app was in the background for more than 30 seconds.
        if (Prefs.appLock.value && backgroundAt > 0 && System.currentTimeMillis() - backgroundAt > 30_000) locked.value = true
    }

    override fun onResume() {
        super.onResume()
        BasaltUpdater.onResume()
        Mesh.startIfPossible()
    }

    override fun onStop() {
        backgroundAt = System.currentTimeMillis()
        Mesh.release("ui")
        super.onStop()
    }

    fun canUseLock(): Boolean =
        BiometricManager.from(this).canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS

    fun unlock(onResult: (Boolean, String?) -> Unit) {
        val prompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    locked.value = false
                    onResult(true, null)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onResult(false, errString.toString())
                }
            },
        )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock Nearchat")
                .setSubtitle("Use your fingerprint, face or screen lock")
                .setAllowedAuthenticators(AUTHENTICATORS)
                .build(),
        )
    }
}

private const val AUTHENTICATORS = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
