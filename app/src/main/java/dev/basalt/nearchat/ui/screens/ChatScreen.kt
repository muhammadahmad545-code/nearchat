package dev.basalt.nearchat.ui.screens

import android.Manifest
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.ShareLocation
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.unit.IntOffset
import dev.basalt.nearchat.core.KeyVault
import dev.basalt.nearchat.core.LiveShare
import dev.basalt.nearchat.core.MessageOps
import dev.basalt.nearchat.core.Reactions
import dev.basalt.nearchat.core.Talkie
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
import androidx.compose.foundation.lazy.itemsIndexed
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
    var replyTo by remember { mutableStateOf<Message?>(null) }
    var editing by remember { mutableStateOf<Message?>(null) }
    var actionFor by remember { mutableStateOf<Message?>(null) }
    var infoFor by remember { mutableStateOf<Message?>(null) }
    var locationSheet by remember { mutableStateOf(false) }
    var members by remember { mutableStateOf<List<String>>(emptyList()) }
    val talk by Talkie.state.collectAsState()
    val live by LiveShare.active.collectAsState()
    val me = remember { KeyVault.load()?.hash ?: "" }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    LaunchedEffect(chatId) { members = Mesh.memberHashes(chatId) }
    val isPublic = chatId == Mesh.PUBLIC_CHAT
    var blockDialog by remember { mutableStateOf(false) }
    val contact = contacts.firstOrNull { it.hash == chatId }
    val inRange = peers.any { it.hash == chatId }

    DisposableEffect(chatId) {
        Mesh.openChat = chatId
        onDispose {
            Mesh.openChat = null
            player.stop()
        }
    }
    LaunchedEffect(chatId, messages.size) {
        Mesh.markRead(chatId)
        Mesh.sendSeen(chatId)
    }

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

    fun submit() {
        val t = text
        text = ""
        val e = editing
        val r = replyTo
        editing = null
        replyTo = null
        scope.launch { report(if (e != null) Mesh.editMessage(e, t) else Mesh.sendText(chatId, t, r)) }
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
                        if (!isPublic && c != null) {
                            DropdownMenuItem(text = { Text(if (c.pinned) "Unpin chat" else "Pin chat") }, onClick = {
                                menu = false; scope.launch { Mesh.setPinned(chatId, !c.pinned) }
                            })
                            DropdownMenuItem(text = { Text(if (c.muted) "Turn notifications on" else "Mute notifications") }, onClick = {
                                menu = false; scope.launch { Mesh.setMuted(chatId, !c.muted); snack.showSnackbar(if (c.muted) "Notifications on" else "Muted. Messages still arrive.") }
                            })
                        }
                        if (c?.type == ChatType.DIRECT) {
                            DropdownMenuItem(text = { Text("Block contact", color = p.danger) }, onClick = { menu = false; blockDialog = true })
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
            if (talk.chatId == chatId && talk.speaker.isNotEmpty()) {
                Banner(if (talk.mine) "You are talking · release to stop" else "${talk.speaker} is talking…", p.accent)
            }
            val myLiveUntil = live[chatId] ?: 0L
            if (myLiveUntil > System.currentTimeMillis()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Gap.lg, vertical = Gap.xs)
                        .clip(RoundedCornerShape(Radii.md)).background(p.accentSoft).padding(horizontal = Gap.md, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Sharing live location · ${((myLiveUntil - System.currentTimeMillis()) / 60_000) + 1} min left",
                        style = BasaltType.label, color = p.accent, modifier = Modifier.weight(1f),
                    )
                    Text("Stop", style = BasaltType.label, color = p.danger, modifier = Modifier.clickable { LiveShare.stop(chatId) }.padding(4.dp))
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
                // Newest first (the list is reversed): a day divider goes above the first message of each day.
                itemsIndexed(messages, key = { _, it -> it.id }) { i, m ->
                    Bubble(
                        m, showSender = c?.type != ChatType.DIRECT, player = player, ctx = ctx, nav = nav,
                        onLongPress = { actionFor = m }, onSwipeReply = { if (!m.deleted && m.kind != MsgKind.SYSTEM) replyTo = m },
                    )
                    val older = messages.getOrNull(i + 1)
                    if (older == null || dayKey(older.createdAt) != dayKey(m.createdAt)) {
                        Text(
                            dayLabel(m.createdAt),
                            style = BasaltType.caption, color = p.textMuted, textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = Gap.sm),
                        )
                    }
                }
            }
            // Reply / edit bar
            val bar = editing ?: replyTo
            if (bar != null) {
                Row(
                    Modifier.fillMaxWidth().background(p.surface).padding(start = Gap.lg, end = Gap.xs, top = Gap.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(3.dp).height(34.dp).background(p.accent))
                    Spacer(Modifier.width(Gap.sm))
                    Column(Modifier.weight(1f)) {
                        Text(if (editing != null) "Editing message" else "Replying to ${if (bar.outgoing) "yourself" else bar.senderName}", style = BasaltType.label, color = p.accent)
                        Text(Mesh.preview(bar), style = BasaltType.caption, color = p.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = { if (editing != null) text = ""; editing = null; replyTo = null }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cancel reply", tint = p.textMuted)
                    }
                }
            }
            // Push-to-talk for people in direct range
            if (!isPublic && c != null) {
                Row(
                    Modifier.fillMaxWidth().background(p.surface).padding(horizontal = Gap.md, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val reachable = members.count { h -> peers.any { it.hash == h } }
                    Box(
                        Modifier.clip(RoundedCornerShape(18.dp)).background(if (talk.mine) p.danger else p.fill)
                            .semantics { contentDescription = "Hold to talk" }
                            .pointerInput(members) {
                                detectTapGestures(onPress = {
                                    val err = Talkie.press(chatId, members)
                                    if (err != null) { report(err); return@detectTapGestures }
                                    tryAwaitRelease()
                                    Talkie.release(chatId)
                                })
                            }
                            .padding(horizontal = Gap.md, vertical = 6.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.RecordVoiceOver, null, tint = if (talk.mine) androidx.compose.ui.graphics.Color.White else p.text, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Hold to talk", style = BasaltType.label, color = if (talk.mine) androidx.compose.ui.graphics.Color.White else p.text)
                        }
                    }
                    Spacer(Modifier.width(Gap.sm))
                    Text(
                        if (reachable == 0) "Walkie-talkie: nobody in direct range" else "Walkie-talkie: $reachable in direct range",
                        style = BasaltType.caption, color = p.textFaint,
                    )
                }
            }
            // Composer
            Row(
                Modifier.fillMaxWidth().background(p.surface).padding(horizontal = Gap.sm, vertical = Gap.sm),
                verticalAlignment = Alignment.Bottom,
            ) {
                Box {
                    IconButton(onClick = { attach = true }) { Icon(Icons.Rounded.Add, contentDescription = "Attach", tint = p.textMuted) }
                    DropdownMenu(attach, { attach = false }) {
                        DropdownMenuItem(
                            text = { Text("Location") }, leadingIcon = { Icon(Icons.Rounded.ShareLocation, null) },
                            onClick = { attach = false; locationSheet = true },
                        )
                        if (!isPublic) {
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
                    keyboardActions = KeyboardActions(onSend = { submit() }),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics { contentDescription = "Message input" },
                )
                Spacer(Modifier.width(Gap.xs))
                if (text.isNotBlank() || isPublic) {
                    IconButton(onClick = { submit() }) { Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send", tint = p.accent) }
                } else {
                    VoiceButton(recording, onRecording = { recording = it }, ctx = ctx) { file, err ->
                        report(err)
                        if (file != null) scope.launch { report(Mesh.sendFile(chatId, Uri.fromFile(file), MsgKind.VOICE)); file.delete() }
                    }
                }
            }
        }
    }

    actionFor?.let { m ->
        MessageActionsSheet(
            m, me, onDismiss = { actionFor = null },
            onReply = { replyTo = m; editing = null; actionFor = null },
            onReact = { e -> actionFor = null; scope.launch { Mesh.react(m, e) } },
            onEdit = { editing = m; replyTo = null; text = m.body; actionFor = null },
            onDelete = { actionFor = null; scope.launch { report(Mesh.deleteForEveryone(m)) } },
            onInfo = { infoFor = m; actionFor = null },
            onCopy = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(m.body)); actionFor = null },
            onRetry = { actionFor = null; scope.launch { report(Mesh.retry(m)) } },
        )
    }
    infoFor?.let { m -> MessageInfoDialog(messages.firstOrNull { it.id == m.id } ?: m) { infoFor = null } }
    if (locationSheet) LocationShareSheet(chatId, isPublic, onDismiss = { locationSheet = false }, report = { report(it) })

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
    if (blockDialog) {
        AlertDialog(
            onDismissRequest = { blockDialog = false },
            title = { Text("Block $title?") },
            text = { Text("Their messages, calls and contact requests are ignored. SOS alerts still get through. You can unblock them from Contacts.") },
            confirmButton = {
                TextButton(onClick = {
                    blockDialog = false
                    scope.launch { Mesh.setBlocked(chatId, true); snack.showSnackbar("$title is blocked") }
                }) { Text("Block", color = p.danger) }
            },
            dismissButton = { TextButton(onClick = { blockDialog = false }) { Text("Cancel") } },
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
private fun Banner(text: String, tone: androidx.compose.ui.graphics.Color) {
    val p = Basalt.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Gap.lg, vertical = Gap.xs)
            .clip(RoundedCornerShape(Radii.md)).background(p.soft(tone)).padding(horizontal = Gap.md, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.RecordVoiceOver, null, tint = tone, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(Gap.sm))
        Text(text, style = BasaltType.label, color = tone)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Bubble(
    m: Message, showSender: Boolean, player: VoicePlayer, ctx: Context, nav: NavHostController,
    onLongPress: () -> Unit, onSwipeReply: () -> Unit,
) {
    val p = Basalt.colors
    if (m.kind == MsgKind.SYSTEM) {
        Text(
            m.body, style = BasaltType.caption, color = p.textMuted, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = Gap.xl, vertical = Gap.sm),
        )
        return
    }
    val mine = m.outgoing
    var dx by remember { mutableFloatStateOf(0f) }
    val sos = m.kind == MsgKind.SOS
    Column(
        Modifier.fillMaxWidth().padding(vertical = 3.dp)
            .pointerInput(m.id) {
                detectHorizontalDragGestures(
                    onDragEnd = { if (dx > 140f) onSwipeReply(); dx = 0f },
                    onDragCancel = { dx = 0f },
                ) { _, amount -> dx = (dx + amount).coerceIn(0f, 220f) }
            },
        horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
    ) {
        Row(
            Modifier.offset { IntOffset(dx.toInt(), 0) },
            verticalAlignment = Alignment.Bottom,
        ) {
            if (!mine && showSender) {
                Avatar(m.senderName, m.senderHash, size = 28.dp)
                Spacer(Modifier.width(6.dp))
            }
            Column(
                Modifier.widthIn(max = 300.dp)
                    .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = if (mine) 16.dp else 4.dp, bottomEnd = if (mine) 4.dp else 16.dp))
                    .background(if (sos) p.dangerSoft else if (mine) p.accentSoft else p.surface)
                    .combinedClickable(onClick = {}, onLongClick = onLongPress)
                    .semantics { contentDescription = "Message from ${if (mine) "you" else m.senderName}" }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                if (!mine && showSender && !sos) Text(m.senderName, style = BasaltType.label, color = p.accent)
                if (m.replyPreview != null && !m.deleted) {
                    Row(Modifier.padding(bottom = 6.dp).clip(RoundedCornerShape(8.dp)).background(p.fill).padding(horizontal = 8.dp, vertical = 4.dp)) {
                        Box(Modifier.width(2.dp).height(30.dp).background(p.accent))
                        Spacer(Modifier.width(6.dp))
                        Text(m.replyPreview, style = BasaltType.caption, color = p.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                when {
                    m.deleted -> Text(
                        MessageOps.DELETED_TEXT, style = BasaltType.body.copy(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic), color = p.textFaint,
                    )
                    m.kind == MsgKind.LOCATION || sos -> LocationCard(m, nav, sos)
                    m.kind == MsgKind.IMAGE -> {
                        val bmp = remember(m.filePath) { m.filePath?.let { thumbnail(it) } }
                        if (bmp != null) {
                            Image(
                                bmp.asImageBitmap(), contentDescription = "Photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(220.dp, 220.dp * bmp.height / maxOf(1, bmp.width)).clip(RoundedCornerShape(10.dp)).clickable { openFile(ctx, m) },
                            )
                        } else Text("Photo", style = BasaltType.body, color = p.text)
                    }
                    m.kind == MsgKind.VOICE -> {
                        val playing by player.playing.collectAsState()
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { player.toggle(m) }) {
                            Box(Modifier.size(34.dp).clip(CircleShape).background(p.accent), contentAlignment = Alignment.Center) {
                                Icon(if (playing == m.id) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = "Play voice note", tint = p.onAccent)
                            }
                            Spacer(Modifier.width(Gap.sm))
                            Text("Voice note · ${sizeLabel(m.fileSize)}", style = BasaltType.body, color = p.text)
                        }
                    }
                    m.kind == MsgKind.FILE -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { openFile(ctx, m) }) {
                        Icon(Icons.AutoMirrored.Rounded.InsertDriveFile, null, tint = p.accent)
                        Spacer(Modifier.width(Gap.sm))
                        Column {
                            Text(m.fileName ?: "File", style = BasaltType.bodyStrong, color = p.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(sizeLabel(m.fileSize), style = BasaltType.caption, color = p.textMuted)
                        }
                    }
                    // Urdu and English often mix in one message: follow the language most of it is in,
                    // so an Urdu sentence that starts with an English name still reads right to left.
                    else -> Text(m.body, style = BasaltType.body.copy(textDirection = bodyDirection(m.body)), color = p.text)
                }
                Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                    if (m.expiresAt != null) {
                        Icon(Icons.Rounded.Timer, null, tint = p.textFaint, modifier = Modifier.size(11.dp))
                        Spacer(Modifier.width(3.dp))
                    }
                    if (m.edited && !m.deleted) {
                        Text("(edited) ", style = BasaltType.caption.copy(fontSize = 11.sp), color = p.textFaint)
                    }
                    Text(clockLabel(m.createdAt), style = BasaltType.caption.copy(fontSize = 11.sp), color = p.textFaint)
                    if (mine) {
                        Spacer(Modifier.width(4.dp))
                        val (icon, label) = when (m.status) {
                            MsgStatus.SENDING -> Icons.Rounded.Schedule to "Sending"
                            MsgStatus.SENT -> Icons.Rounded.Done to "Sent"
                            MsgStatus.DELIVERED -> Icons.Rounded.DoneAll to "Delivered"
                            MsgStatus.SEEN -> Icons.Rounded.DoneAll to "Seen"
                            else -> Icons.Rounded.ErrorOutline to "Failed"
                        }
                        Icon(
                            icon, contentDescription = label,
                            tint = when (m.status) {
                                MsgStatus.SEEN -> SeenBlue
                                MsgStatus.DELIVERED -> p.textMuted
                                MsgStatus.FAILED -> p.danger
                                else -> p.textFaint
                            },
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }
        val reactions = Reactions.summary(m.reactions)
        if (reactions.isNotEmpty() && !m.deleted) {
            Row(Modifier.padding(top = 2.dp, start = if (!mine && showSender) 34.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                reactions.forEach { (e, n) ->
                    Text(
                        "$e $n", style = BasaltType.caption, color = p.text,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(p.surface)
                            .border(1.dp, p.border, RoundedCornerShape(10.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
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

/** Right to left when most of the letters are Urdu or Arabic, otherwise left to right. */
fun bodyDirection(text: String): androidx.compose.ui.text.style.TextDirection =
    if (dev.basalt.nearchat.core.Dates.isMostlyRtl(text)) androidx.compose.ui.text.style.TextDirection.Rtl else androidx.compose.ui.text.style.TextDirection.Ltr

private fun dayKey(ms: Long): Int = dev.basalt.nearchat.core.Dates.dayKey(ms)

fun dayLabel(ms: Long): String = dev.basalt.nearchat.core.Dates.dayLabel(ms)
