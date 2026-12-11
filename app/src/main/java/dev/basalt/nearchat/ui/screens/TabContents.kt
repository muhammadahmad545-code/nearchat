package dev.basalt.nearchat.ui.screens

import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PushPin
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.ShareLocation
import androidx.compose.material.icons.rounded.Sos
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.navigation.NavHostController
import dev.basalt.nearchat.MainActivity
import dev.basalt.nearchat.core.KeyVault
import dev.basalt.nearchat.core.Mesh
import dev.basalt.nearchat.core.MeshService
import dev.basalt.nearchat.core.Peer
import dev.basalt.nearchat.core.Prefs
import dev.basalt.nearchat.data.Chat
import dev.basalt.nearchat.data.ChatType
import dev.basalt.nearchat.data.Contact
import dev.basalt.nearchat.mesh.Crypto
import dev.basalt.nearchat.ui.Avatar
import dev.basalt.nearchat.ui.openChat
import dev.basalt.nearchat.ui.timeLabel
import dev.basalt.ui.components.BBadge
import dev.basalt.ui.components.BButton
import dev.basalt.ui.components.BButtonVariant
import dev.basalt.ui.components.BCard
import dev.basalt.ui.components.BChip
import dev.basalt.ui.components.BDivider
import dev.basalt.ui.components.BEmptyState
import dev.basalt.ui.components.BGroup
import dev.basalt.ui.components.BListRow
import dev.basalt.ui.components.BSearchField
import dev.basalt.ui.components.BSectionTitle
import dev.basalt.ui.theme.Basalt
import dev.basalt.ui.theme.BasaltType
import dev.basalt.ui.theme.Gap
import dev.basalt.ui.updater.UpdateCard
import dev.basalt.ui.updater.UpdatesSection
import kotlinx.coroutines.launch

fun inRangeLabel(n: Int) = when (n) {
    0 -> "No phones in range yet"
    1 -> "1 Nearchat phone in range"
    else -> "$n Nearchat phones in range"
}

// ---- Chats --------------------------------------------------------------------------------

@Composable
fun ChatsTab(nav: NavHostController) {
    val p = Basalt.colors
    val chats by Mesh.db.chats().chats().collectAsState(initial = null)
    val count by Mesh.connectedCount.collectAsState()
    var q by rememberSaveable { mutableStateOf("") }
    var matches by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(q) { matches = if (q.isBlank()) emptySet() else Mesh.db.chats().chatsMatching(q.trim()).toSet() }
    val all = chats ?: emptyList()
    val shown = if (q.isBlank()) all else all.filter { it.title.contains(q.trim(), ignoreCase = true) || it.id in matches }
    var options by remember { mutableStateOf<Chat?>(null) }
    var confirmDelete by remember { mutableStateOf<Chat?>(null) }
    val scope = rememberCoroutineScope()
    options?.let { c ->
        ChatOptionsSheet(
            c,
            onDismiss = { options = null },
            onPin = { options = null; scope.launch { Mesh.setPinned(c.id, !c.pinned) } },
            onMute = { options = null; scope.launch { Mesh.setMuted(c.id, !c.muted) } },
            onDelete = { options = null; confirmDelete = c },
        )
    }
    confirmDelete?.let { c ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete this chat?") },
            text = { Text("All messages with ${c.title} are deleted from this phone. ${if (c.type == ChatType.GROUP) "You stay in the group." else "The contact stays."}") },
            confirmButton = { TextButton(onClick = { scope.launch { Mesh.deleteChat(c.id) }; confirmDelete = null }) { Text("Delete", color = p.danger) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }
    TabPage("Chats", subtitle = inRangeLabel(count), actions = { SosButton(nav) }) {
        item { UpdateCard() }
        if (all.isNotEmpty()) item {
            BSearchField(q, { q = it }, hint = "Search chats and messages")
            Spacer(Modifier.height(Gap.md))
        }
        when {
            chats == null -> {}
            all.isEmpty() -> item {
                BEmptyState(
                    Icons.Outlined.ChatBubbleOutline,
                    "No chats yet",
                    "Add someone by scanning their QR code, or find people in the Nearby tab. Chats reach people nearby, directly or through other Nearchat phones.",
                    actionLabel = "Scan a QR code",
                    onAction = { nav.navigate("scan") },
                )
            }
            shown.isEmpty() -> item { Text("No chats match \"$q\".", style = BasaltType.body, color = p.textMuted, modifier = Modifier.padding(Gap.lg)) }
            else -> item {
                // Two chats with the same name get a short id, so they can be told apart.
                val dupes = all.groupBy { it.title.trim().lowercase() }.filterValues { it.size > 1 }.keys
                BGroup {
                    shown.forEachIndexed { i, c ->
                        if (i > 0) BDivider()
                        ChatRow(c, showId = c.title.trim().lowercase() in dupes, onLongClick = { options = c }) { nav.openChat(c.id) }
                    }
                }
                Text(
                    "Long-press a chat to pin it, mute it or delete it.",
                    style = BasaltType.caption, color = p.textFaint, modifier = Modifier.padding(Gap.sm),
                )
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ChatOptionsSheet(c: Chat, onDismiss: () -> Unit, onPin: () -> Unit, onMute: () -> Unit, onDelete: () -> Unit) {
    val p = Basalt.colors
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss, containerColor = p.surfaceRaised) {
        Text(c.title, style = BasaltType.heading, color = p.text, modifier = Modifier.padding(horizontal = Gap.lg, vertical = Gap.sm))
        BListRow(if (c.pinned) "Unpin" else "Pin to top", icon = Icons.Rounded.PushPin, onClick = onPin)
        BListRow(
            if (c.muted) "Turn notifications back on" else "Mute notifications",
            subtitle = if (c.muted) null else "Messages still arrive and show as unread",
            icon = if (c.muted) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsOff,
            onClick = onMute,
        )
        BListRow("Delete chat", icon = Icons.Rounded.DeleteOutline, danger = true, onClick = onDelete)
        Spacer(Modifier.height(Gap.xl))
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ContactOptionsSheet(c: Contact, onDismiss: () -> Unit, onRename: () -> Unit, onBlock: () -> Unit, onRemove: () -> Unit) {
    val p = Basalt.colors
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss, containerColor = p.surfaceRaised) {
        Text(c.displayName, style = BasaltType.heading, color = p.text, modifier = Modifier.padding(horizontal = Gap.lg, vertical = Gap.sm))
        BListRow("Rename", subtitle = "A name only you see", icon = Icons.Rounded.DriveFileRenameOutline, onClick = onRename)
        BListRow(
            if (c.blocked) "Unblock" else "Block",
            subtitle = if (c.blocked) "Their messages and calls reach you again" else "Ignore their messages, calls and requests. SOS alerts still get through.",
            icon = Icons.Rounded.Block,
            danger = !c.blocked,
            maxSubtitleLines = 3,
            onClick = onBlock,
        )
        BListRow("Remove contact", icon = Icons.Rounded.DeleteOutline, danger = true, onClick = onRemove)
        Spacer(Modifier.height(Gap.xl))
    }
}

/** Short id from a chat or contact key, e.g. "A1B2", shown when two names are the same. */
fun shortId(id: String): String = id.filter { it.isLetterOrDigit() }.take(4).uppercase()

@Composable
private fun ChatRow(c: Chat, showId: Boolean = false, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    val p = Basalt.colors
    BListRow(
        title = if (showId) "${c.title} · ${shortId(c.id)}" else c.title,
        subtitle = c.lastPreview.ifEmpty { if (c.type == ChatType.GROUP) "Group" else "Say hello" },
        leading = { Avatar(c.title, c.id, group = c.type == ChatType.GROUP) },
        trailing = {
            Column(horizontalAlignment = Alignment.End) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (c.muted) Icon(Icons.Rounded.NotificationsOff, contentDescription = "Muted", tint = p.textFaint, modifier = Modifier.size(14.dp))
                    if (c.pinned) Icon(Icons.Rounded.PushPin, contentDescription = "Pinned", tint = p.textFaint, modifier = Modifier.size(14.dp))
                    if (c.muted || c.pinned) Spacer(Modifier.width(4.dp))
                    Text(timeLabel(c.lastAt), style = BasaltType.caption, color = if (c.unread > 0 && !c.muted) p.accent else p.textFaint)
                }
                if (c.unread > 0) {
                    Spacer(Modifier.height(4.dp))
                    Box(Modifier.size(20.dp).clip(CircleShape).background(if (c.muted) p.textFaint else p.accent), contentAlignment = Alignment.Center) {
                        Text(if (c.unread > 9) "9+" else c.unread.toString(), style = BasaltType.caption.copy(fontSize = 10.5.sp), color = p.onAccent)
                    }
                }
            }
        },
        maxSubtitleLines = 1,
        onLongClick = onLongClick,
        onClick = onClick,
    )
}

// ---- Nearby -------------------------------------------------------------------------------

@Composable
fun NearbyTab(nav: NavHostController) {
    val p = Basalt.colors
    val scope = rememberCoroutineScope()
    val running by Mesh.running.collectAsState()
    val status by Mesh.status.collectAsState()
    val count by Mesh.connectedCount.collectAsState()
    val peers by Mesh.peers.collectAsState()
    val contacts by Mesh.db.contacts().contacts().collectAsState(initial = emptyList())
    val requests by Mesh.db.contacts().requests().collectAsState(initial = emptyList())
    val room by Mesh.db.chats().chatFlow(Mesh.PUBLIC_CHAT).collectAsState(initial = null)
    TabPage("Nearby", subtitle = "Bluetooth and Wi-Fi Direct, no internet", actions = { SosButton(nav) }) {
        item {
            BCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (running && count == 0) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = p.accent)
                    else Icon(Icons.Rounded.WifiTethering, null, tint = if (running) p.accent else p.textFaint, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(Gap.md))
                    Text(
                        when {
                            !running -> "Mesh is off"
                            count == 0 -> "Looking for people nearby…"
                            else -> inRangeLabel(count)
                        },
                        style = BasaltType.heading, color = p.text,
                    )
                }
                Spacer(Modifier.height(Gap.sm))
                Text(
                    status.ifEmpty {
                        if (running) "Phones running Nearchat within about 30 to 100 m connect by themselves. Messages hop through them to reach people further away."
                        else "Allow the nearby permissions so Nearchat can find phones around you."
                    },
                    style = BasaltType.caption, color = p.textMuted,
                )
                if (!running) {
                    Spacer(Modifier.height(Gap.md))
                    BButton("Allow permissions", { nav.navigate("permissions") }, variant = BButtonVariant.Secondary)
                }
            }
        }
        item {
            Spacer(Modifier.height(Gap.md))
            BGroup {
                BListRow(
                    "Network", subtitle = "Phones in range, messages relayed and waiting, hops, battery saver",
                    icon = Icons.Rounded.Hub, chevron = true, onClick = { nav.navigate("network") },
                )
            }
        }
        item {
            BSectionTitle("Nearby room")
            BCard(onClick = { nav.openChat(Mesh.PUBLIC_CHAT) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    dev.basalt.ui.components.BIconTile(Icons.Rounded.Campaign, p.warning)
                    Spacer(Modifier.width(Gap.md))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Nearby room", style = BasaltType.bodyStrong, color = p.text)
                            Spacer(Modifier.width(Gap.sm))
                            BBadge("Public", p.warning)
                        }
                        Text(
                            room?.lastPreview?.takeIf { it.isNotEmpty() } ?: "One open channel for everyone in range. For events and emergencies. Not encrypted.",
                            style = BasaltType.caption, color = p.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        val incoming = requests.filter { it.incoming }
        if (incoming.isNotEmpty()) item {
            BSectionTitle("Requests")
            BGroup {
                incoming.forEachIndexed { i, r ->
                    if (i > 0) BDivider()
                    BListRow(
                        title = r.name,
                        subtitle = "Wants to add you · unverified until you scan QR codes",
                        leading = { Avatar(r.name, r.hash) },
                    )
                    Row(Modifier.padding(start = Gap.lg, end = Gap.lg, bottom = Gap.md), horizontalArrangement = Arrangement.spacedBy(Gap.sm)) {
                        BButton("Accept", { scope.launch { Mesh.acceptRequest(r.hash) } }, Modifier.weight(1f))
                        BButton("Decline", { scope.launch { Mesh.declineRequest(r.hash) } }, Modifier.weight(1f), variant = BButtonVariant.Secondary)
                    }
                }
            }
        }
        item {
            BSectionTitle("People in range")
            if (peers.isEmpty()) {
                Text(
                    "Nobody yet. People appear here when their phone runs Nearchat close by.",
                    style = BasaltType.body.copy(fontSize = 14.sp), color = p.textMuted, modifier = Modifier.padding(horizontal = Gap.xs),
                )
            } else {
                BGroup {
                    peers.forEachIndexed { i, peer ->
                        if (i > 0) BDivider()
                        PeerRow(peer, contacts.firstOrNull { it.hash == peer.hash }?.verified, requests.any { !it.incoming && it.hash == peer.hash }, nav) {
                            scope.launch { Mesh.requestContact(peer) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PeerRow(peer: Peer, verified: Boolean?, requested: Boolean, nav: NavHostController, onAdd: () -> Unit) {
    val p = Basalt.colors
    BListRow(
        title = peer.name,
        subtitle = peer.fingerprint.take(14),
        leading = { Avatar(peer.name, peer.hash, colorIndex = peer.color, emoji = peer.emoji) },
        trailing = {
            when {
                verified == true -> BBadge("Verified", p.success)
                verified == false -> BBadge("Contact", p.textMuted)
                requested -> BBadge("Requested", p.textMuted)
                else -> BButton("Add", onAdd, variant = BButtonVariant.Secondary)
            }
        },
        onClick = if (verified != null) ({ nav.openChat(peer.hash) }) else null,
    )
}

// ---- Contacts -----------------------------------------------------------------------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ContactsTab(nav: NavHostController) {
    val p = Basalt.colors
    val scope = rememberCoroutineScope()
    val contacts by Mesh.db.contacts().contacts().collectAsState(initial = null)
    var confirm by remember { mutableStateOf<String?>(null) }
    var contactMenu by remember { mutableStateOf<Contact?>(null) }
    var renaming by remember { mutableStateOf<Contact?>(null) }
    TabPage("Contacts") {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(Gap.sm)) {
                BButton("My QR code", { nav.navigate("qr") }, Modifier.weight(1f), icon = Icons.Rounded.QrCode2)
                BButton("Scan QR", { nav.navigate("scan") }, Modifier.weight(1f), icon = Icons.Rounded.QrCodeScanner, variant = BButtonVariant.Secondary)
            }
            Spacer(Modifier.height(Gap.md))
            BGroup {
                BListRow("New group", subtitle = "The group key is sent to each member, encrypted to them", icon = Icons.Rounded.GroupAdd, chevron = true, onClick = { nav.navigate("newgroup") })
            }
        }
        val list = contacts ?: emptyList()
        if (contacts != null && list.isEmpty()) item {
            BEmptyState(
                Icons.Outlined.Contacts,
                "No contacts yet",
                "Meet up and scan each other's QR codes. Contacts added by QR are verified: you know their keys really belong to them.",
            )
        } else if (list.isNotEmpty()) item {
            BSectionTitle("${list.size} contact${if (list.size == 1) "" else "s"}")
            BGroup {
                list.forEachIndexed { i, c ->
                    if (i > 0) BDivider()
                    Box(Modifier.combinedClickable(onClick = { nav.openChat(c.hash) }, onLongClick = { contactMenu = c })) {
                        BListRow(
                            title = c.displayName,
                            subtitle = (if (c.nickname.isNullOrBlank()) "" else "Their name: ${c.name} · ") + Crypto.fingerprint(Protocol64.dec(c.xPub), Protocol64.dec(c.edPub)),
                            leading = { Avatar(c.displayName, c.hash, colorIndex = c.color.takeIf { it > 0 }, emoji = c.emoji) },
                            trailing = {
                                when {
                                    c.blocked -> BBadge("Blocked", p.danger)
                                    c.verified -> BBadge("Verified", p.success)
                                    else -> BBadge("Unverified", p.warning)
                                }
                            },
                        )
                    }
                }
            }
            Text(
                "Long-press a contact to rename, block or remove it.",
                style = BasaltType.caption, color = p.textFaint, modifier = Modifier.padding(Gap.sm),
            )
        }
    }
    contactMenu?.let { c ->
        ContactOptionsSheet(
            c,
            onDismiss = { contactMenu = null },
            onRename = { contactMenu = null; renaming = c },
            onBlock = { contactMenu = null; scope.launch { Mesh.setBlocked(c.hash, !c.blocked) } },
            onRemove = { contactMenu = null; confirm = c.hash },
        )
    }
    renaming?.let { c ->
        var value by remember(c.hash) { mutableStateOf(c.nickname ?: c.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename ${c.displayName}") },
            text = {
                Column {
                    Text("Only you see this name. Leave it empty to use the name they chose (${c.name}).", style = BasaltType.caption, color = p.textMuted)
                    Spacer(Modifier.height(Gap.sm))
                    androidx.compose.material3.OutlinedTextField(value, { value = it.take(40) }, singleLine = true, label = { Text("Name") })
                }
            },
            confirmButton = { TextButton(onClick = { scope.launch { Mesh.rename(c.hash, value) }; renaming = null }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } },
        )
    }
    confirm?.let { hash ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Remove contact?") },
            text = { Text("This deletes the contact and your chat with them from this phone.") },
            confirmButton = { TextButton(onClick = { scope.launch { Mesh.deleteContact(hash) }; confirm = null }) { Text("Remove", color = p.danger) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}

object Protocol64 {
    fun dec(s: String): ByteArray = try { dev.basalt.nearchat.core.Protocol.unb64(s) } catch (_: Exception) { ByteArray(32) }
}

// ---- Settings -----------------------------------------------------------------------------

@Composable
fun SettingsTab(nav: NavHostController, activity: MainActivity) {
    val p = Basalt.colors
    val ctx = LocalContext.current
    val profile by Prefs.profile.collectAsState()
    val reachable by Prefs.stayReachable.collectAsState()
    val lock by Prefs.appLock.collectAsState()
    val theme by Prefs.theme.collectAsState()
    val receipts by Prefs.readReceipts.collectAsState()
    val saver by Prefs.batterySaver.collectAsState()
    var info by remember { mutableStateOf<Pair<String, String>?>(null) }
    val me = KeyVault.load()
    TabPage("Settings") {
        item {
            BCard(onClick = { nav.navigate("profile") }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(profile?.name ?: "?", profile?.name ?: "", size = 52.dp, colorIndex = profile?.color, emoji = profile?.emoji ?: "")
                    Spacer(Modifier.width(Gap.md))
                    Column(Modifier.weight(1f)) {
                        Text(profile?.name ?: "", style = BasaltType.heading, color = p.text)
                        Text(
                            me?.let { "Fingerprint " + Crypto.fingerprint(it.xPub, it.edPub) } ?: "",
                            style = BasaltType.caption, color = p.textMuted,
                        )
                    }
                    Text("Edit", style = BasaltType.label, color = p.accent)
                }
            }
        }
        item {
            BGroup("Reachability") {
                BListRow(
                    "Stay reachable",
                    subtitle = "Keep the mesh running in the background so messages reach you and pass through you. Uses some battery.",
                    icon = Icons.Rounded.Hub,
                    maxSubtitleLines = 3,
                    trailing = { Switch(reachable, null, colors = switchColors()) },
                    onClick = {
                        Prefs.setStayReachable(!reachable)
                        MeshService.sync(ctx)
                    },
                )
                BDivider()
                BListRow(
                    "Battery saver",
                    subtitle = if (saver) "On · searching 20 s every 2 min" else "Off · searching all the time",
                    icon = Icons.Rounded.BatterySaver,
                    trailing = { Switch(saver, null, colors = switchColors()) },
                    onClick = { Mesh.setBatterySaver(!saver) },
                )
                BDivider()
                BListRow("Network", subtitle = "Phones in range, relayed and waiting messages", icon = Icons.Rounded.WifiTethering, chevron = true, onClick = { nav.navigate("network") })
                BDivider()
                BListRow("Permissions", subtitle = "Nearby devices, location, microphone, camera, notifications", icon = Icons.Rounded.Security, chevron = true, onClick = { nav.navigate("permissions") })
            }
        }
        item {
            BGroup("Privacy") {
                BListRow(
                    "App lock",
                    subtitle = "Ask for fingerprint, face or screen lock when opening Nearchat",
                    icon = Icons.Rounded.Lock,
                    trailing = { Switch(lock, null, colors = switchColors()) },
                    onClick = {
                        if (lock) Prefs.setAppLock(false)
                        else if (activity.canUseLock()) activity.unlock { ok, _ -> if (ok) Prefs.setAppLock(true) }
                        else info = "Set a screen lock first" to "App lock uses your phone's fingerprint, face or screen lock. Set one up in Android settings, then try again."
                    },
                )
                BDivider()
                BListRow(
                    "Read receipts",
                    subtitle = if (receipts) "On · you send and see Seen ticks" else "Off · you neither send nor see Seen ticks",
                    icon = Icons.Rounded.DoneAll,
                    trailing = { Switch(receipts, null, colors = switchColors()) },
                    onClick = { Prefs.setReadReceipts(!receipts) },
                )
                BDivider()
                BListRow(
                    "How your messages are protected", icon = Icons.Rounded.Fingerprint, chevron = true,
                    onClick = {
                        info = "End-to-end encryption" to "Each phone makes its own keys (X25519 and Ed25519); the private keys are sealed with the Android Keystore. " +
                            "Every message is encrypted for the recipient with a fresh key (AES-256-GCM) and signed by the sender. " +
                            "Phones that relay a message see only its id, hop count, size and the sender and recipient key hashes, never the content. " +
                            "Scanning a QR code proves the keys belong to that person; contacts added over the air stay \"Unverified\" until you do. " +
                            "The Nearby room is the exception: it is public and not encrypted."
                    },
                )
            }
        }
        item {
            BackupHost { save, restore, busy ->
                BGroup("Backup") {
                    BListRow(
                        "Back up to a file",
                        subtitle = if (busy == BackupBusy.Saving) "Saving…" else "Chats, contacts, photos, your profile and keys, protected by a password. For a new phone.",
                        icon = Icons.Rounded.SaveAlt,
                        maxSubtitleLines = 3,
                        chevron = true,
                        onClick = save,
                    )
                    BDivider()
                    BListRow(
                        "Restore from a backup",
                        subtitle = if (busy == BackupBusy.Restoring) "Restoring…" else "Bring chats back from a Nearchat backup file",
                        icon = Icons.Rounded.Restore,
                        chevron = true,
                        onClick = restore,
                    )
                }
            }
        }
        item {
            BGroup("Appearance") {
                BListRow(
                    "Appearance",
                    subtitle = "${listOf("System", "Light", "Dark")[theme.coerceIn(0, 2)]} theme · colour, font, text size, layout and motion",
                    icon = Icons.Rounded.Palette,
                    chevron = true,
                    onClick = { nav.navigate("appearance") { launchSingleTop = true } },
                )
            }
        }
        item {
            BGroup("Quick access") {
                BListRow("Quick Settings tile", subtitle = "Add \"Nearchat reachable\" to Quick Settings to switch the mesh on or off.", icon = Icons.Rounded.TouchApp, maxSubtitleLines = 3)
                BDivider()
                BListRow("Launcher shortcuts", subtitle = "Long-press the app icon for New chat, Scan QR and Nearby room.", icon = Icons.Rounded.Apps, maxSubtitleLines = 3)
                BDivider()
                BListRow("Notifications", subtitle = "Reply or mark as read straight from a message notification.", icon = Icons.Rounded.Dashboard, maxSubtitleLines = 3)
            }
        }
        item {
            BGroup("Safety and location") {
                BListRow(
                    "SOS alert", subtitle = "Hold the SOS button for 3 seconds: your name, a note and GPS location go to all contacts (10 hops) and the Nearby room. One per minute.",
                    icon = Icons.Rounded.Sos, maxSubtitleLines = 4, chevron = true, onClick = { nav.navigate("sos") },
                )
                BDivider()
                BListRow(
                    "Share location and Find", subtitle = "In a chat: + → Location. Once, or live for 15 min or 1 hour. Friends see a compass arrow and the distance, no internet needed.",
                    icon = Icons.Rounded.ShareLocation, maxSubtitleLines = 4,
                )
                BDivider()
                BListRow(
                    "Walkie-talkie", subtitle = "In a chat, hold \"Hold to talk\" to speak live to members in direct range.",
                    icon = Icons.Rounded.RecordVoiceOver, maxSubtitleLines = 3,
                )
            }
        }
        item {
            BGroup("Honest limits") {
                BListRow(
                    "Nearby only",
                    subtitle = "Reaches about 30 to 100 m directly, further only through other Nearchat phones in between. Nobody far away with no path can be reached.",
                    icon = Icons.Rounded.Info, maxSubtitleLines = 4,
                )
                BDivider()
                BListRow(
                    "Calls and big files need direct range",
                    subtitle = "Voice calls and files over 5 MB only work between two phones close to each other. Through the mesh, files are capped at 5 MB.",
                    icon = Icons.Rounded.Info, maxSubtitleLines = 4,
                )
                BDivider()
                BListRow(
                    "GPS and compass",
                    subtitle = "GPS needs open sky: indoors a fix can take minutes or fail. The compass is thrown off by metal and magnets; move the phone in a figure 8 to calibrate.",
                    icon = Icons.Rounded.Info, maxSubtitleLines = 4,
                )
                BDivider()
                BListRow(
                    "Messages wait up to 48 hours",
                    subtitle = "If nobody can carry a message within 48 hours it expires. \"Sent\" means it left your phone; \"Delivered\" means their phone confirmed it.",
                    icon = Icons.Rounded.Info, maxSubtitleLines = 4,
                )
            }
        }
        item {
            Spacer(Modifier.height(Gap.sm))
            UpdatesSection()
        }
        item {
            BGroup("About") {
                BListRow(
                    "Nearchat on GitHub", subtitle = "Open source, part of the Basalt suite", icon = Icons.AutoMirrored.Rounded.OpenInNew, chevron = true,
                    onClick = {
                        try {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/muhammadahmad545-code/nearchat")))
                        } catch (_: Exception) {
                        }
                    },
                )
                BDivider()
                BListRow("Your identity", subtitle = me?.hash?.chunked(8)?.joinToString(" ") ?: "", icon = Icons.Rounded.PersonOutline, maxSubtitleLines = 2)
            }
        }
    }
    info?.let { (title, body) ->
        AlertDialog(
            onDismissRequest = { info = null },
            title = { Text(title) },
            text = { Text(body) },
            confirmButton = { TextButton(onClick = { info = null }) { Text("OK") } },
        )
    }
}

@Composable
fun switchColors() = Basalt.colors.let { p ->
    SwitchDefaults.colors(
        checkedThumbColor = p.onAccent, checkedTrackColor = p.accent, checkedBorderColor = p.accent,
        uncheckedThumbColor = p.textMuted, uncheckedTrackColor = p.fill, uncheckedBorderColor = p.border,
    )
}

@Suppress("unused")
private fun unusedFill() = Modifier.fillMaxWidth()

/** Red SOS entry point in the tab headers. */
@Composable
fun SosButton(nav: NavHostController) {
    val p = Basalt.colors
    Box(
        Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp)).background(p.danger)
            .clickable { nav.navigate("sos") }
            .semantics { contentDescription = "SOS" }
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text("SOS", style = BasaltType.label.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = androidx.compose.ui.graphics.Color.White)
    }
}
