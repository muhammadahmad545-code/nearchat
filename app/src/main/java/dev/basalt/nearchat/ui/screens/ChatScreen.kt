package dev.basalt.nearchat.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.navigation.NavHostController
import dev.basalt.nearchat.MainActivity
import dev.basalt.nearchat.core.CallPhase
import dev.basalt.nearchat.core.Calls
import dev.basalt.nearchat.core.Mesh
import dev.basalt.nearchat.data.ChatType
import dev.basalt.nearchat.data.Message
import dev.basalt.nearchat.data.MsgKind
import dev.basalt.nearchat.data.MsgStatus
import dev.basalt.nearchat.ui.Avatar
import dev.basalt.nearchat.ui.BackBar
import dev.basalt.nearchat.ui.clockLabel
import dev.basalt.nearchat.ui.sizeLabel
import dev.basalt.nearchat.ui.thumbnail
import dev.basalt.ui.components.basaltFieldColors
import dev.basalt.ui.theme.Basalt
import dev.basalt.ui.theme.BasaltType
import dev.basalt.ui.theme.Gap
import dev.basalt.ui.theme.Radii
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File

private val DISAPPEAR_OPTIONS = listOf(0L, 3600L, 86_400L, 604_800L)

@Composable
fun ChatScreen(nav: NavHostController, chatId: String, @Suppress("UNUSED_PARAMETER") activity: MainActivity) {
    val p = Basalt.colors
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    val chat by Mesh.db.chats().chatFlow(chatId).collectAsState(initial = null)
    val messages by Mesh.db.chats().messages(chatId).collectAsState(initial = emptyList())
    val peers by Mesh.peers.collectAsState()
    val count by Mesh.connectedCount.collectAsState()
    val contacts by Mesh.db.contacts().contacts().collectAsState(initial = emptyList())
    var text by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var attach by remember { mutableStateOf(false) }
    var disappearDialog by remember { mutableStateOf(false) }
    var deleteDialog by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf(false) }
    val player = remember { VoicePlayer() }
    val isPublic = chatId == Mesh.PUBLIC_CHAT
    val contact = contacts.firstOrNull { it.hash == chatId }
    val inRange = peers.any { it.hash == chatId }

    DisposableEffect(chatId) {
        Mesh.openChat = chatId
        onDispose {
            Mesh.openChat = null
            player.stop()
        }
    }
    LaunchedEffect(chatId, messages.size) { Mesh.markRead(chatId) }

    fun report(err: String?) {
        if (err != null) scope.launch { snack.showSnackbar(err) }
    }

    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { report(Mesh.sendFile(chatId, uri)) }
    }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { report(Mesh.sendFile(chatId, uri)) }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) scope.launch {
            val body = Mesh.exportText(chatId)
            val ok = withContext(Dispatchers.IO) {
                try {
                    ctx.contentResolver.openOutputStream(uri)?.use { it.write(body.toByteArray()) }
                    true
                } catch (_: Exception) {
                    false
                }
            }
            snack.showSnackbar(if (ok) "Chat exported" else "Could not export the chat")
        }
    }

    val c = chat
    val title = c?.title ?: if (isPublic) "Nearby room" else ""
    val subtitle = when {
        isPublic -> "Public · ${dev.basalt.nearchat.ui.screens.inRangeLabel(count).lowercase()}"
        c?.type == ChatType.GROUP -> "Group · ${membersOf(c.members).size} members · encrypted"
        contact != null -> (if (contact.verified) "Verified" else "Unverified") + if (inRange) " · in direct range" else " · via the mesh"
        else -> null
    }

    Scaffold(
        containerColor = p.bg,
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            BackBar(title, onBack = { nav.popBackStack() }, subtitle = subtitle) {
                if (c?.type == ChatType.DIRECT) {
                    IconButton(onClick = {
                        report(Calls.start(chatId, title))
                        if (Calls.state.value.phase == CallPhase.Calling) nav.navigate("call")
                    }) { Icon(Icons.Rounded.Call, contentDescription = "Voice call", tint = p.text) }
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "More options", tint = p.text) }
                    DropdownMenu(menu, { menu = false }) {
                        if (!isPublic) {
                            DropdownMenuItem(
                                text = { Text("Disappearing messages") },
                                onClick = { menu = false; disappearDialog = true },
                            )
                        }
                        DropdownMenuItem(text = { Text("Export chat") }, onClick = {
                            menu = false
                            export.launch("nearchat-${title.replace(Regex("[^A-Za-z0-9]+"), "-").lowercase()}.txt")
                        })
                        DropdownMenuItem(text = { Text(if (isPublic) "Clear room history" else "Delete chat", color = p.danger) }, onClick = {
                            menu = false
                            deleteDialog = true
                        })
                    }
                }
            }
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).imePadding()) {
            if (isPublic) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Gap.lg, vertical = Gap.sm)
                        .clip(RoundedCornerShape(Radii.md)).background(p.soft(p.warning)).padding(Gap.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Campaign, null, tint = p.warning, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(Gap.sm))
                    Text(
                        "Public room: everyone in range can read this. Not encrypted. For events and emergencies.",
                        style = BasaltType.caption, color = p.text,
                    )
                }
            }
            if ((c?.disappearSeconds ?: 0) > 0) {
                Row(Modifier.fillMaxWidth().padding(top = Gap.xs), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Timer, null, tint = p.textMuted, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Messages disappear after ${Mesh.disappearLabel(c!!.disappearSeconds).lowercase()}", style = BasaltType.caption, color = p.textMuted)
                }
            }
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                reverseLayout = true,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = Gap.md, vertical = Gap.sm),
            ) {
                if (messages.isEmpty()) item {
                    Text(
                        if (isPublic) "No messages in the room yet. Say hi to everyone nearby."
                        else "No messages yet. Messages are end-to-end encrypted and reach them directly or through other Nearchat phones.",
                        style = BasaltType.body.copy(fontSize = 14.sp), color = p.textMuted, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(Gap.xl),
                    )
                }
                items(messages, key = { it.id }) { m ->
                    Bubble(m, showSender = c?.type != ChatType.DIRECT, player = player, ctx = ctx)
                }
            }
            // Composer
            Row(
                Modifier.fillMaxWidth().background(p.surface).padding(horizontal = Gap.sm, vertical = Gap.sm),
                verticalAlignment = Alignment.Bottom,
            ) {
                if (!isPublic) {
                    Box {
                        IconButton(onClick = { attach = true }) { Icon(Icons.Rounded.Add, contentDescription = "Attach", tint = p.textMuted) }
                        DropdownMenu(attach, { attach = false }) {
                            DropdownMenuItem(
                                text = { Text("Photo") }, leadingIcon = { Icon(Icons.Rounded.Image, null) },
                                onClick = { attach = false; pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            )
                            DropdownMenuItem(
                                text = { Text("File") }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.InsertDriveFile, null) },
                                onClick = { attach = false; pickFile.launch(arrayOf("*/*")) },
                            )
                        }
                    }
                }
                TextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text(if (recording) "Recording… release to send" else if (isPublic) "Message everyone nearby" else "Message", color = p.textFaint) },
                    textStyle = BasaltType.body,
                    colors = basaltFieldColors(),
                    shape = RoundedCornerShape(22.dp),
                    maxLines = 5,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = {
                        val t = text
                        text = ""
                        scope.launch { report(Mesh.sendText(chatId, t)) }
                    }),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics { contentDescription = "Message input" },
                )
                Spacer(Modifier.width(Gap.xs))
                if (text.isNotBlank() || isPublic) {
                    IconButton(onClick = {
                        val t = text
                        text = ""
                        scope.launch { report(Mesh.sendText(chatId, t)) }
                    }) { Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send", tint = p.accent) }
                } else {
                    VoiceButton(recording, onRecording = { recording = it }, ctx = ctx) { file, err ->
                        report(err)
                        if (file != null) scope.launch { report(Mesh.sendFile(chatId, Uri.fromFile(file), MsgKind.VOICE)); file.delete() }
                    }
                }
            }
        }
    }

    if (disappearDialog) {
        AlertDialog(
            onDismissRequest = { disappearDialog = false },
            title = { Text("Disappearing messages") },
            text = {
                Column {
                    Text("New messages in this chat are deleted from this phone after:", style = BasaltType.body, color = p.textMuted)
                    Spacer(Modifier.height(Gap.sm))
                    DISAPPEAR_OPTIONS.forEach { s ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                disappearDialog = false
                                scope.launch { Mesh.setDisappearing(chatId, s) }
                            }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = (c?.disappearSeconds ?: 0) == s, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = p.accent))
                            Spacer(Modifier.width(Gap.sm))
                            Text(Mesh.disappearLabel(s), style = BasaltType.body, color = p.text)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { disappearDialog = false }) { Text("Close") } },
        )
    }
    if (deleteDialog) {
        AlertDialog(
            onDismissRequest = { deleteDialog = false },
            title = { Text(if (isPublic) "Clear room history?" else "Delete this chat?") },
            text = { Text("Messages and files are removed from this phone. Copies on other phones are not affected.") },
            confirmButton = {
                TextButton(onClick = {
                    deleteDialog = false
                    scope.launch {
                        Mesh.deleteChat(chatId)
                        nav.popBackStack()
                    }
                }) { Text("Delete", color = p.danger) }
            },
            dismissButton = { TextButton(onClick = { deleteDialog = false }) { Text("Cancel") } },
        )
    }
}

fun membersOf(json: String?): List<String> = try {
    val a = JSONArray(json ?: "[]")
    (0 until a.length()).map { a.getJSONObject(it).optString("n") }
} catch (_: Exception) {
    emptyList()
}

@Composable
private fun Bubble(m: Message, showSender: Boolean, player: VoicePlayer, ctx: Context) {
    val p = Basalt.colors
    if (m.kind == MsgKind.SYSTEM) {
        Text(
            m.body, style = BasaltType.caption, color = p.textMuted, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = Gap.xl, vertical = Gap.sm),
        )
        return
    }
    val mine = m.outgoing
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start, verticalAlignment = Alignment.Bottom) {
        if (!mine && showSender) {
            Avatar(m.senderName, m.senderHash, size = 28.dp)
            Spacer(Modifier.width(6.dp))
        }
        Column(
            Modifier.widthIn(max = 300.dp)
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = if (mine) 16.dp else 4.dp, bottomEnd = if (mine) 4.dp else 16.dp))
                .background(if (mine) p.accentSoft else p.surface)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            if (!mine && showSender) Text(m.senderName, style = BasaltType.label, color = p.accent)
            when (m.kind) {
                MsgKind.IMAGE -> {
                    val bmp = remember(m.filePath) { m.filePath?.let { thumbnail(it) } }
                    if (bmp != null) {
                        Image(
                            bmp.asImageBitmap(), contentDescription = "Photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(220.dp, 220.dp * bmp.height / maxOf(1, bmp.width)).clip(RoundedCornerShape(10.dp)).clickable { openFile(ctx, m) },
                        )
                    } else Text("Photo", style = BasaltType.body, color = p.text)
                }
                MsgKind.VOICE -> {
                    val playing by player.playing.collectAsState()
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { player.toggle(m) }) {
                        Box(Modifier.size(34.dp).clip(CircleShape).background(p.accent), contentAlignment = Alignment.Center) {
                            Icon(if (playing == m.id) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = "Play voice note", tint = p.onAccent)
                        }
                        Spacer(Modifier.width(Gap.sm))
                        Text("Voice note · ${sizeLabel(m.fileSize)}", style = BasaltType.body, color = p.text)
                    }
                }
                MsgKind.FILE -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { openFile(ctx, m) }) {
                    Icon(Icons.AutoMirrored.Rounded.InsertDriveFile, null, tint = p.accent)
                    Spacer(Modifier.width(Gap.sm))
                    Column {
                        Text(m.fileName ?: "File", style = BasaltType.bodyStrong, color = p.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(sizeLabel(m.fileSize), style = BasaltType.caption, color = p.textMuted)
                    }
                }
                else -> Text(m.body, style = BasaltType.body, color = p.text)
            }
            Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                if (m.expiresAt != null) {
                    Icon(Icons.Rounded.Timer, null, tint = p.textFaint, modifier = Modifier.size(11.dp))
                    Spacer(Modifier.width(3.dp))
                }
                Text(clockLabel(m.createdAt), style = BasaltType.caption.copy(fontSize = 11.sp), color = p.textFaint)
                if (mine) {
                    Spacer(Modifier.width(4.dp))
                    val (icon, label) = when (m.status) {
                        MsgStatus.SENDING -> Icons.Rounded.Schedule to "Sending"
                        MsgStatus.SENT -> Icons.Rounded.Done to "Sent"
                        MsgStatus.DELIVERED -> Icons.Rounded.DoneAll to "Delivered"
                        else -> Icons.Rounded.ErrorOutline to "Failed"
                    }
                    Icon(
                        icon, contentDescription = label,
                        tint = when (m.status) {
                            MsgStatus.DELIVERED -> p.accent
                            MsgStatus.FAILED -> p.danger
                            else -> p.textFaint
                        },
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

private fun openFile(ctx: Context, m: Message) {
    val path = m.filePath ?: return
    try {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", File(path))
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, m.mime ?: "*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } catch (_: Exception) {
    }
}

class VoicePlayer {
    val playing = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    private var mp: MediaPlayer? = null

    fun toggle(m: Message) {
        if (playing.value == m.id) {
            stop()
            return
        }
        stop()
        val path = m.filePath ?: return
        try {
            mp = MediaPlayer().apply {
                setDataSource(path)
                setOnCompletionListener { stop() }
                prepare()
                start()
            }
            playing.value = m.id
        } catch (_: Exception) {
            stop()
        }
    }

    fun stop() {
        try { mp?.release() } catch (_: Exception) {}
        mp = null
        playing.value = null
    }
}

/** Hold to record a voice note; release to send. */
@Composable
private fun VoiceButton(recording: Boolean, onRecording: (Boolean) -> Unit, ctx: Context, onDone: (File?, String?) -> Unit) {
    val p = Basalt.colors
    Box(
        Modifier.size(48.dp).clip(CircleShape).background(if (recording) p.danger else p.accent)
            .semantics { contentDescription = "Hold to record a voice note" }
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                        onDone(null, "Allow the microphone in Settings → Permissions to record voice notes.")
                        return@detectTapGestures
                    }
                    val file = File(ctx.cacheDir, "voice-${System.currentTimeMillis()}.m4a")
                    val rec = try {
                        @Suppress("DEPRECATION")
                        (if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else MediaRecorder()).apply {
                            setAudioSource(MediaRecorder.AudioSource.MIC)
                            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                            setAudioSamplingRate(16_000)
                            setAudioEncodingBitRate(24_000)
                            setOutputFile(file.absolutePath)
                            prepare()
                            start()
                        }
                    } catch (e: Exception) {
                        onDone(null, "Could not start recording.")
                        return@detectTapGestures
                    }
                    val started = System.currentTimeMillis()
                    onRecording(true)
                    tryAwaitRelease()
                    onRecording(false)
                    val ok = try {
                        rec.stop()
                        true
                    } catch (_: Exception) {
                        false
                    } finally {
                        rec.release()
                    }
                    if (ok && System.currentTimeMillis() - started >= 700) onDone(file, null)
                    else {
                        file.delete()
                        onDone(null, "Hold the mic button to record a voice note.")
                    }
                })
            },
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Rounded.Mic, null, tint = if (recording) androidx.compose.ui.graphics.Color.White else p.onAccent) }
}

