package dev.basalt.nearchat.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.SignalCellularConnectedNoInternet0Bar
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import dev.basalt.nearchat.MainActivity
import dev.basalt.nearchat.core.KeyVault
import dev.basalt.nearchat.core.Mesh
import dev.basalt.nearchat.core.MeshService
import dev.basalt.nearchat.core.Prefs
import dev.basalt.nearchat.core.Profile
import dev.basalt.nearchat.ui.Avatar
import dev.basalt.nearchat.ui.AvatarColors
import dev.basalt.nearchat.ui.AvatarEmojis
import dev.basalt.ui.components.BButton
import dev.basalt.ui.components.BButtonVariant
import dev.basalt.ui.components.BDivider
import dev.basalt.ui.components.BGroup
import dev.basalt.ui.components.BListRow
import dev.basalt.ui.components.BOnboarding
import dev.basalt.ui.components.BOnboardingPage
import dev.basalt.ui.components.basaltFieldColors
import dev.basalt.ui.theme.Basalt
import dev.basalt.ui.theme.BasaltType
import dev.basalt.ui.theme.Gap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun IntroScreen(onDone: () -> Unit) {
    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
        BOnboarding(
            pages = listOf(
                BOnboardingPage(
                    Icons.Rounded.SignalCellularConnectedNoInternet0Bar,
                    "Chat with no signal",
                    "Nearchat sends messages, photos, voice notes and calls phone to phone over Bluetooth and Wi-Fi Direct. No internet, no SIM balance, no Wi-Fi router.",
                ),
                BOnboardingPage(
                    Icons.Rounded.Hub,
                    "Nearby only, honestly",
                    "It reaches people about 30 to 100 m away directly, or further when other Nearchat phones sit in between and relay. It cannot reach someone far away with no path.",
                ),
                BOnboardingPage(
                    Icons.Rounded.VerifiedUser,
                    "Private by design",
                    "Chats are end-to-end encrypted and signed. Phones that relay them only see a sealed envelope. Scan each other's QR codes to verify.",
                ),
            ),
            onDone = onDone,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileSetupScreen(onDone: () -> Unit, existing: Profile? = null) {
    val p = Basalt.colors
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var color by rememberSaveable { mutableIntStateOf(existing?.color ?: 0) }
    var emoji by rememberSaveable { mutableStateOf(existing?.emoji ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun save() {
        val n = name.trim()
        if (n.isEmpty()) {
            error = "Enter a name so people nearby know who you are."
            return
        }
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { KeyVault.create() }
                Prefs.setProfile(Profile(n.take(40), color, emoji))
                MeshService.sync(ctx)
                Mesh.startIfPossible()
                onDone()
            } catch (e: Exception) {
                error = "Could not create your keys: ${e.message}"
            } finally {
                busy = false
            }
        }
    }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = Gap.xl, vertical = Gap.lg),
    ) {
        Text(if (existing == null) "Your profile" else "Edit profile", style = BasaltType.display, color = p.text)
        Spacer(Modifier.height(Gap.sm))
        Text(
            "People nearby see this name. Your keys are created on this phone and never leave it.",
            style = BasaltType.body, color = p.textMuted,
        )
        Spacer(Modifier.height(Gap.xl))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Avatar(name.ifEmpty { "?" }, seed = name, size = 88.dp, colorIndex = color, emoji = emoji)
        }
        Spacer(Modifier.height(Gap.xl))
        TextField(
            value = name,
            onValueChange = { name = it.take(40); error = null },
            label = { Text("Display name") },
            singleLine = true,
            textStyle = BasaltType.body,
            colors = basaltFieldColors(),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { save() }),
            modifier = Modifier.fillMaxWidth(),
        )
        if (error != null) {
            Spacer(Modifier.height(Gap.sm))
            Text(error!!, style = BasaltType.caption, color = p.danger)
        }
        Spacer(Modifier.height(Gap.xl))
        Text("COLOUR", style = BasaltType.overline, color = p.textFaint)
        Spacer(Modifier.height(Gap.sm))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Gap.sm), verticalArrangement = Arrangement.spacedBy(Gap.sm)) {
            AvatarColors.forEachIndexed { i, c ->
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(c)
                        .border(3.dp, if (i == color) p.text else c, CircleShape)
                        .clickable { color = i },
                )
            }
        }
        Spacer(Modifier.height(Gap.lg))
        Text("EMOJI (OPTIONAL)", style = BasaltType.overline, color = p.textFaint)
        Spacer(Modifier.height(Gap.sm))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Gap.sm), verticalArrangement = Arrangement.spacedBy(Gap.sm)) {
            AvatarEmojis.forEach { e ->
                Box(
                    Modifier.size(42.dp).clip(CircleShape).background(if (e == emoji) p.accentSoft else p.fill)
                        .border(1.dp, if (e == emoji) p.accent else p.border, CircleShape)
                        .clickable { emoji = e },
                    contentAlignment = Alignment.Center,
                ) { if (e.isEmpty()) Text("Aa", style = BasaltType.label, color = p.textMuted) else Text(e, fontSize = 20.sp) }
            }
        }
        Spacer(Modifier.height(Gap.xxl))
        BButton("Continue", { save() }, expand = true, busy = busy)
        if (existing == null) {
            Spacer(Modifier.height(Gap.md))
            BackupHost { _, restore, restoring ->
                BButton(
                    "Restore from a backup",
                    restore,
                    expand = true,
                    variant = dev.basalt.ui.components.BButtonVariant.Ghost,
                    busy = restoring == BackupBusy.Restoring,
                )
            }
            Text(
                "Moving from another phone? Restore your Nearchat backup to keep your chats, contacts and identity.",
                style = BasaltType.caption, color = p.textFaint,
            )
        }
    }
}

fun allPermissionsGranted(context: Context): Boolean =
    wantedPermissions().all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

fun wantedPermissions(): List<String> = buildList {
    addAll(Mesh.requiredPermissions())
    add(Manifest.permission.RECORD_AUDIO)
    add(Manifest.permission.CAMERA)
    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
}

@Composable
fun PermissionsScreen(activity: MainActivity, onDone: () -> Unit, standalone: Boolean = false) {
    val p = Basalt.colors
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        Mesh.startIfPossible()
        MeshService.sync(activity)
        onDone()
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = Gap.xl, vertical = Gap.lg)) {
        Text("Permissions", style = BasaltType.display, color = p.text)
        Spacer(Modifier.height(Gap.sm))
        Text(
            "Nearchat talks to phones around you with no internet, so Android asks for radio access. Nothing is uploaded anywhere.",
            style = BasaltType.body, color = p.textMuted,
        )
        Spacer(Modifier.height(Gap.lg))
        BGroup {
            if (Build.VERSION.SDK_INT >= 31) {
                BListRow("Nearby devices (Bluetooth)", subtitle = "Find, connect to and be found by Nearchat phones around you.", icon = Icons.Rounded.Bluetooth, maxSubtitleLines = 3)
                BDivider()
            }
            if (Build.VERSION.SDK_INT >= 33) {
                BListRow("Nearby Wi-Fi devices", subtitle = "Faster Wi-Fi Direct links for photos and calls. No Wi-Fi network is joined.", icon = Icons.Rounded.Wifi, maxSubtitleLines = 3)
                BDivider()
            }
            BListRow("Location", subtitle = "Nearby Connections requires it to scan for phones. GPS is read only when you send an SOS or share your location.", icon = Icons.Rounded.Bluetooth, maxSubtitleLines = 3)
            BDivider()
            BListRow("Microphone", subtitle = "Voice notes and calls. Only while you record or are in a call.", icon = Icons.Rounded.Mic, maxSubtitleLines = 3)
            BDivider()
            BListRow("Camera", subtitle = "Scan a friend's QR code to add and verify them.", icon = Icons.Rounded.CameraAlt, maxSubtitleLines = 3)
            if (Build.VERSION.SDK_INT >= 33) {
                BDivider()
                BListRow("Notifications", subtitle = "New messages, requests and calls, plus a quiet note while you stay reachable.", icon = Icons.Rounded.Notifications, maxSubtitleLines = 3)
            }
        }
        Spacer(Modifier.height(Gap.xl))
        BButton("Allow", { launcher.launch(wantedPermissions().toTypedArray()) }, expand = true)
        Spacer(Modifier.height(Gap.sm))
        BButton(if (standalone) "Back" else "Not now", onDone, expand = true, variant = BButtonVariant.Ghost)
    }
}

@Composable
fun LockScreen(activity: MainActivity) {
    val p = Basalt.colors
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { activity.unlock { ok, err -> if (!ok) message = err } }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(Gap.xl),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(80.dp).clip(CircleShape).background(p.accentSoft), contentAlignment = Alignment.Center) {
            androidx.compose.material3.Icon(Icons.Rounded.Lock, null, tint = p.accent, modifier = Modifier.size(36.dp))
        }
        Spacer(Modifier.height(Gap.xl))
        Text("Nearchat is locked", style = BasaltType.title, color = p.text)
        Spacer(Modifier.height(Gap.sm))
        Text(
            message ?: "Unlock with your fingerprint, face or screen lock. You stay reachable while locked.",
            style = BasaltType.body, color = p.textMuted, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(Gap.xl))
        BButton("Unlock", { activity.unlock { ok, err -> if (!ok) message = err } })
    }
}
