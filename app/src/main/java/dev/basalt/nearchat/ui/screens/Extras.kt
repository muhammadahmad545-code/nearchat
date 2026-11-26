package dev.basalt.nearchat.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.navigation.NavHostController
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import dev.basalt.nearchat.core.CallPhase
import dev.basalt.nearchat.core.Calls
import dev.basalt.nearchat.core.KeyVault
import dev.basalt.nearchat.core.Mesh
import dev.basalt.nearchat.core.Prefs
import dev.basalt.nearchat.core.QrCard
import dev.basalt.nearchat.mesh.Crypto
import dev.basalt.nearchat.ui.Avatar
import dev.basalt.nearchat.ui.BackBar
import dev.basalt.nearchat.ui.openChat
import dev.basalt.nearchat.ui.qrBitmap
import dev.basalt.ui.components.BBadge
import dev.basalt.ui.components.BButton
import dev.basalt.ui.components.BButtonVariant
import dev.basalt.ui.components.BCard
import dev.basalt.ui.components.BDivider
import dev.basalt.ui.components.BEmptyState
import dev.basalt.ui.components.BGroup
import dev.basalt.ui.components.BListRow
import dev.basalt.ui.components.BSectionTitle
import dev.basalt.ui.components.basaltFieldColors
import dev.basalt.ui.theme.Basalt
import dev.basalt.ui.theme.BasaltType
import dev.basalt.ui.theme.Gap
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

@Composable
fun MyQrScreen(nav: NavHostController) {
    val p = Basalt.colors
    val profile by Prefs.profile.collectAsState()
    val id = KeyVault.load()
    Scaffold(containerColor = p.bg, topBar = { BackBar("Your QR code", { nav.popBackStack() }) }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(Gap.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (id == null || profile == null) return@Column
            val fp = Crypto.fingerprint(id.xPub, id.edPub)
            val bmp = remember(id.hash, profile?.name) { qrBitmap(QrCard(profile!!.name, id.xPub, id.edPub, fp).encode()) }
            Text("Your QR code", style = BasaltType.title, color = p.text)
            Spacer(Modifier.height(Gap.sm))
            Text(
                "Let a friend scan this with Nearchat, then scan theirs. You both become verified contacts.",
                style = BasaltType.body, color = p.textMuted, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(Gap.xl))
            Box(Modifier.fillMaxWidth(0.85f).aspectRatio(1f).clip(RoundedCornerShape(20.dp)).background(Color.White).padding(Gap.md)) {
                Image(bmp.asImageBitmap(), contentDescription = "QR code for ${profile!!.name}", modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.height(Gap.xl))
            Text(profile!!.name, style = BasaltType.heading, color = p.text)
            Spacer(Modifier.height(Gap.xs))
            Text("Fingerprint $fp", style = BasaltType.caption, color = p.textMuted)
            Spacer(Modifier.height(Gap.xl))
            BButton("Scan their code", { nav.navigate("scan") }, variant = BButtonVariant.Secondary)
        }
    }
}

@Composable
fun ScanScreen(nav: NavHostController) {
    val p = Basalt.colors
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var message by remember { mutableStateOf<String?>(null) }
    var handled by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) ask.launch(Manifest.permission.CAMERA) }

    fun onCode(text: String) {
        if (handled) return
        val card = QrCard.decode(text)
        if (card == null) {
            message = "That is not a Nearchat code."
            return
        }
        handled = true
        scope.launch {
            val err = Mesh.addFromQr(card)
            if (err != null) {
                message = err
                delay(1500)
                handled = false
            } else {
                nav.popBackStack()
                nav.openChat(card.hash)
            }
        }
    }

    Scaffold(containerColor = p.bg, topBar = { BackBar("Scan QR code", { nav.popBackStack() }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(Gap.lg), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "Point the camera at your friend's Nearchat QR code (Contacts → My QR code on their phone).",
                style = BasaltType.body, color = p.textMuted, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(Gap.lg))
            Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(20.dp)).background(p.fill), contentAlignment = Alignment.Center) {
                if (granted) CameraScanner(::onCode)
                else Text("Camera access is needed to scan codes.", style = BasaltType.body, color = p.textMuted, textAlign = TextAlign.Center, modifier = Modifier.padding(Gap.xl))
            }
            Spacer(Modifier.height(Gap.lg))
            message?.let { Text(it, style = BasaltType.bodyStrong, color = p.danger, textAlign = TextAlign.Center) }
            if (!granted) {
                Spacer(Modifier.height(Gap.md))
                BButton("Allow camera", { ask.launch(Manifest.permission.CAMERA) })
            }
        }
    }
}

@Composable
private fun CameraScanner(onCode: (String) -> Unit) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember {
        BarcodeScanning.getClient(BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build())
    }
    DisposableEffect(Unit) {
        onDispose {
            try { ProcessCameraProvider.getInstance(ctx).get().unbindAll() } catch (_: Exception) {}
            scanner.close()
            executor.shutdown()
        }
    }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { c ->
            val view = PreviewView(c)
            val future = ProcessCameraProvider.getInstance(c)
            future.addListener({
                try {
                    val provider = future.get()
                    val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
                    val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                    analysis.setAnalyzer(executor) { proxy ->
                        val media = mediaOf(proxy)
                        if (media == null) {
                            proxy.close()
                            return@setAnalyzer
                        }
                        scanner.process(InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees))
                            .addOnSuccessListener { codes -> codes.firstOrNull()?.rawValue?.let { v -> ContextCompat.getMainExecutor(c).execute { onCode(v) } } }
                            .addOnCompleteListener { proxy.close() }
                    }
                    provider.unbindAll()
                    provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                } catch (_: Exception) {
                }
            }, ContextCompat.getMainExecutor(c))
            view
        },
    )
}

@Composable
fun NewChatScreen(nav: NavHostController) {
    val p = Basalt.colors
    val contacts by Mesh.db.contacts().contacts().collectAsState(initial = null)
    Scaffold(containerColor = p.bg, topBar = { BackBar("New chat", { nav.popBackStack() }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = Gap.lg)) {
            BGroup {
                BListRow("New group", subtitle = "Chat with several contacts", icon = Icons.Outlined.Contacts, chevron = true, onClick = { nav.navigate("newgroup") })
                BDivider()
                BListRow("Nearby room", subtitle = "Public channel for everyone in range", icon = Icons.Rounded.Hearing, chevron = true, onClick = {
                    nav.popBackStack(); nav.openChat(Mesh.PUBLIC_CHAT)
                })
            }
            val list = contacts ?: emptyList()
            if (contacts != null && list.isEmpty()) {
                BEmptyState(Icons.Outlined.Contacts, "No contacts yet", "Scan a friend's QR code to add them.", "Scan QR code", { nav.navigate("scan") })
            } else if (list.isNotEmpty()) {
                BSectionTitle("Contacts")
                BGroup {
                    list.forEachIndexed { i, c ->
                        if (i > 0) BDivider()
                        BListRow(
                            c.name, subtitle = if (c.verified) "Verified" else "Unverified",
                            leading = { Avatar(c.name, c.hash, emoji = c.emoji) },
                            onClick = { nav.popBackStack(); nav.openChat(c.hash) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(Gap.xxl))
        }
    }
}

@Composable
fun NewGroupScreen(nav: NavHostController) {
    val p = Basalt.colors
    val scope = rememberCoroutineScope()
    val contacts by Mesh.db.contacts().contacts().collectAsState(initial = emptyList())
    var name by rememberSaveable { mutableStateOf("") }
    val selected = remember { mutableStateListOf<String>() }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    Scaffold(containerColor = p.bg, topBar = { BackBar("New group", { nav.popBackStack() }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = Gap.lg)) {
            TextField(
                value = name,
                onValueChange = { name = it.take(60); error = null },
                label = { Text("Group name") },
                singleLine = true,
                textStyle = BasaltType.body,
                colors = basaltFieldColors(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(Gap.sm))
            Text(
                "A new group key is made on this phone and sent to each member, encrypted to their own key. Relays can't read group messages.",
                style = BasaltType.caption, color = p.textMuted,
            )
            BSectionTitle("Members")
            if (contacts.isEmpty()) {
                Text("You have no contacts yet. Add people by QR code or from the Nearby tab first.", style = BasaltType.body, color = p.textMuted)
            } else {
                BGroup {
                    contacts.forEachIndexed { i, c ->
                        if (i > 0) BDivider()
                        val on = c.hash in selected
                        BListRow(
                            c.name, subtitle = if (c.verified) "Verified" else "Unverified",
                            leading = { Avatar(c.name, c.hash, emoji = c.emoji) },
                            trailing = { Checkbox(on, null, colors = CheckboxDefaults.colors(checkedColor = p.accent)) },
                            onClick = { if (on) selected.remove(c.hash) else selected.add(c.hash); error = null },
                        )
                    }
                }
            }
            if (error != null) {
                Spacer(Modifier.height(Gap.md))
                Text(error!!, style = BasaltType.bodyStrong, color = p.danger)
            }
            Spacer(Modifier.height(Gap.xl))
            BButton("Create group", {
                error = when {
                    name.isBlank() -> "Give the group a name."
                    selected.isEmpty() -> "Pick at least one contact for the group."
                    else -> null
                }
                if (error == null) {
                    busy = true
                    scope.launch {
                        val gid = Mesh.createGroup(name.trim(), selected.toList())
                        nav.popBackStack()
                        nav.openChat(gid)
                    }
                }
            }, expand = true, busy = busy)
            Spacer(Modifier.height(Gap.xxl))
        }
    }
}

@Composable
fun CallScreen(nav: NavHostController) {
    val p = Basalt.colors
    val s by Calls.state.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(s.phase) {
        while (s.phase == CallPhase.Connected) {
            now = System.currentTimeMillis()
            delay(1000)
        }
        if (s.phase == CallPhase.Ended) {
            delay(1500)
            Calls.dismissEnded()
            nav.popBackStack()
        }
        if (s.phase == CallPhase.Idle) nav.popBackStack()
    }
    Column(
        Modifier.fillMaxSize().background(p.bg).safeDrawingPadding().padding(Gap.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(Gap.xxxl))
        Avatar(s.peerName.ifEmpty { "?" }, s.peerHash, size = 112.dp)
        Spacer(Modifier.height(Gap.xl))
        Text(s.peerName, style = BasaltType.display, color = p.text)
        Spacer(Modifier.height(Gap.sm))
        val label = when (s.phase) {
            CallPhase.Calling -> "Calling…"
            CallPhase.Ringing -> "Incoming call"
            CallPhase.Connected -> {
                val sec = ((now - s.connectedAt) / 1000).coerceAtLeast(0)
                "Connected · %d:%02d".format(sec / 60, sec % 60)
            }
            CallPhase.Ended -> s.note.ifEmpty { "Call ended" }
            CallPhase.Idle -> ""
        }
        Text(label, style = BasaltType.bodyStrong, color = if (s.phase == CallPhase.Connected) p.accent else p.textMuted)
        Spacer(Modifier.height(Gap.md))
        BBadge("Direct range only · encrypted", p.textMuted)
        if (s.note.isNotEmpty() && s.phase != CallPhase.Ended) {
            Spacer(Modifier.height(Gap.md))
            Text(s.note, style = BasaltType.caption, color = p.warning, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.weight(1f))
        when (s.phase) {
            CallPhase.Ringing -> Row(horizontalArrangement = Arrangement.spacedBy(Gap.xxxl)) {
                RoundAction(Icons.Rounded.CallEnd, "Decline", p.danger) { Calls.decline() }
                RoundAction(Icons.Rounded.Call, "Answer", p.success) { Calls.accept() }
            }
            CallPhase.Calling, CallPhase.Connected -> Row(horizontalArrangement = Arrangement.spacedBy(Gap.xl), verticalAlignment = Alignment.CenterVertically) {
                RoundAction(if (s.muted) Icons.Rounded.MicOff else Icons.Rounded.Mic, if (s.muted) "Unmute" else "Mute", if (s.muted) p.warning else p.fill, dark = !s.muted) { Calls.toggleMute() }
                RoundAction(Icons.Rounded.CallEnd, "Hang up", p.danger) { Calls.hangUp() }
                RoundAction(Icons.AutoMirrored.Rounded.VolumeUp, if (s.speaker) "Speaker on" else "Speaker", if (s.speaker) p.accent else p.fill, dark = !s.speaker) { Calls.toggleSpeaker() }
            }
            else -> BButton("Close", { Calls.dismissEnded(); nav.popBackStack() }, variant = BButtonVariant.Secondary)
        }
        Spacer(Modifier.height(Gap.xxl))
        Text(
            "Calls work only when the other phone is in direct range (about 30 to 100 m). They are not relayed through the mesh.",
            style = BasaltType.caption, color = p.textFaint, textAlign = TextAlign.Center, modifier = Modifier.navigationBarsPadding(),
        )
    }
}

@Composable
private fun RoundAction(icon: ImageVector, label: String, bg: Color, dark: Boolean = false, onClick: () -> Unit) {
    val p = Basalt.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(68.dp).clip(CircleShape).background(bg).clickable(onClick = onClick).semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = if (dark) p.text else Color.White, modifier = Modifier.size(30.dp)) }
        Spacer(Modifier.height(Gap.xs))
        Text(label, style = BasaltType.caption, color = p.textMuted)
    }
}

@androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
private fun mediaOf(proxy: androidx.camera.core.ImageProxy) = proxy.image
