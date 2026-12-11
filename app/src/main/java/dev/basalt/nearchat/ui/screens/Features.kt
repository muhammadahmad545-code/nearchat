package dev.basalt.nearchat.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.ShareLocation
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import dev.basalt.nearchat.core.Compass
import dev.basalt.nearchat.core.Fix
import dev.basalt.nearchat.core.Geo
import dev.basalt.nearchat.core.LiveShare
import dev.basalt.nearchat.core.Locator
import dev.basalt.nearchat.core.Mesh
import dev.basalt.nearchat.core.MessageOps
import dev.basalt.nearchat.core.NearbyTransport
import dev.basalt.nearchat.core.Prefs
import dev.basalt.nearchat.core.Reactions
import dev.basalt.nearchat.data.Message
import dev.basalt.nearchat.data.MsgKind
import dev.basalt.nearchat.data.MsgStatus
import dev.basalt.nearchat.ui.BackBar
import dev.basalt.ui.components.BButton
import dev.basalt.ui.components.BButtonVariant
import dev.basalt.ui.components.BCard
import dev.basalt.ui.components.BDivider
import dev.basalt.ui.components.BGroup
import dev.basalt.ui.components.BListRow
import dev.basalt.ui.components.BSectionTitle
import dev.basalt.ui.components.BStatTile
import dev.basalt.ui.components.basaltFieldColors
import dev.basalt.ui.theme.Basalt
import dev.basalt.ui.theme.BasaltType
import dev.basalt.ui.theme.Gap
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val SeenBlue = Color(0xFF3B82F6)

private fun timeOf(ms: Long?) = if (ms == null || ms <= 0) null else SimpleDateFormat("d MMM, HH:mm:ss", Locale.getDefault()).format(Date(ms))

fun openInMaps(ctx: Context, lat: Double, lon: Double, label: String) {
    val uri = Uri.parse("geo:$lat,$lon?q=$lat,$lon(${Uri.encode(label)})")
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        android.widget.Toast.makeText(ctx, "No maps app is installed. Coordinates: $lat, $lon", android.widget.Toast.LENGTH_LONG).show()
    }
}

/** Distance and an arrow towards a point, from this phone's own GPS and compass. */
@Composable
fun DirectionWidget(lat: Double, lon: Double, large: Boolean = false) {
    val p = Basalt.colors
    val ctx = LocalContext.current
    if (!Locator.hasPermission(ctx)) {
        Text("Allow location to see the direction and distance.", style = BasaltType.caption, color = p.textMuted)
        return
    }
    val fixFlow = remember { Locator.updates() }
    val fix by fixFlow.collectAsState(initial = null as Fix?)
    val hasCompass = remember { Compass.available(ctx) }
    val headingFlow = remember { Compass.headings(ctx) }
    val heading by headingFlow.collectAsState(initial = null as Float?)
    val me = fix
    if (me == null) {
        Text(
            if (Locator.gpsEnabled()) "Waiting for your GPS… (works best outdoors)" else "Turn on location (GPS) to see the direction.",
            style = BasaltType.caption, color = p.textMuted,
        )
        return
    }
    val dist = Geo.distance(me.lat, me.lon, lat, lon)
    val bearing = Geo.bearing(me.lat, me.lon, lat, lon)
    val trueHeading = heading?.let { (it + Locator.declination(me) + 360) % 360 }
    val arrow = if (trueHeading != null) Geo.relative(bearing, trueHeading.toDouble()) else bearing
    val size = if (large) 200.dp else 44.dp
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics { contentDescription = "Direction ${Geo.compass(bearing)}, ${Geo.distanceLabel(dist)}" }) {
        Box(Modifier.size(size).clip(CircleShape).background(p.accentSoft), contentAlignment = Alignment.Center) {
            if (large) {
                Canvas(Modifier.fillMaxSize().padding(8.dp)) {
                    drawArc(p.accent.copy(alpha = 0.35f), 0f, 360f, false, style = Stroke(3.dp.toPx()), topLeft = Offset.Zero, size = Size(this.size.width, this.size.height))
                }
            }
            Icon(Icons.Rounded.Navigation, null, tint = p.accent, modifier = Modifier.size(size * 0.55f).rotate(arrow.toFloat()))
        }
        if (!large) {
            Spacer(Modifier.width(Gap.md))
            Column {
                Text(Geo.distanceLabel(dist), style = BasaltType.heading, color = p.text)
                Text(
                    "${Geo.compass(bearing)} · ±${me.accuracy.toInt()} m" + if (!hasCompass) " · no compass" else "",
                    style = BasaltType.caption, color = p.textMuted,
                )
            }
        }
    }
    if (large) {
        Spacer(Modifier.height(Gap.xl))
        Text(Geo.distanceLabel(dist), style = BasaltType.hero, color = p.text)
        Text(
            "${Geo.compass(bearing)} (${bearing.toInt()}°) · your GPS ±${me.accuracy.toInt()} m",
            style = BasaltType.body, color = p.textMuted,
        )
        if (!hasCompass || heading == null) {
            Spacer(Modifier.height(Gap.sm))
            Text("No compass reading: the arrow points as if the top of the phone faces north.", style = BasaltType.caption, color = p.warning, textAlign = TextAlign.Center)
        }
    }
}

/** Find a contact by their shared (or SOS) location. */
@Composable
fun FindScreen(nav: NavHostController, hash: String) {
    val p = Basalt.colors
    val ctx = LocalContext.current
    val loc by Mesh.db.chats().sharedLocation(hash).collectAsState(initial = null)
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    val l = loc
    Scaffold(containerColor = p.bg, topBar = { BackBar("Find ${l?.name ?: ""}".trim(), { nav.popBackStack() }) }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(Gap.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (l == null) {
                Text("No location from this person yet.", style = BasaltType.body, color = p.textMuted)
                return@Column
            }
            val live = l.until > now
            Text(
                (if (live) "Live · " else "Last shared · ") + "updated ${Geo.ageLabel(now - l.at)}",
                style = BasaltType.bodyStrong, color = if (live) p.accent else p.textMuted,
            )
            Spacer(Modifier.height(Gap.xl))
            DirectionWidget(l.lat, l.lon, large = true)
            Spacer(Modifier.height(Gap.lg))
            Text(
                "Their GPS was accurate to about ${l.accuracy.toInt()} m. Hold the phone flat and away from metal; " +
                    "if the arrow drifts, calibrate by moving the phone in a figure 8.",
                style = BasaltType.caption, color = p.textFaint, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(Gap.xl))
            BButton("Open in maps app", { openInMaps(ctx, l.lat, l.lon, l.name) }, icon = Icons.AutoMirrored.Rounded.OpenInNew, variant = BButtonVariant.Secondary)
            Spacer(Modifier.height(Gap.sm))
            Text(String.format(Locale.US, "%.5f, %.5f", l.lat, l.lon), style = BasaltType.caption, color = p.textMuted)
        }
    }
}

/** SOS: a 3-second hold avoids sending by accident. */
@Composable
fun SosScreen(nav: NavHostController) {
    val p = Basalt.colors
    val scope = rememberCoroutineScope()
    var note by rememberSaveable { mutableStateOf("") }
    var phase by remember { mutableIntStateOf(0) } // 0 idle, 1 locating, 2 done
    var result by remember { mutableStateOf<String?>(null) }
    val progress = remember { Animatable(0f) }
    Scaffold(containerColor = p.bg, topBar = { BackBar("SOS", { nav.popBackStack() }) }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = Gap.xl, vertical = Gap.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Emergency alert", style = BasaltType.display, color = p.text)
            Spacer(Modifier.height(Gap.sm))
            Text(
                "Sends your name, a short note and your GPS location to all your contacts (up to 10 hops through the mesh) " +
                    "and to everyone in the Nearby room. It only reaches people nearby or connected through other Nearchat phones. " +
                    "If you can, also call emergency services.",
                style = BasaltType.body, color = p.textMuted, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(Gap.lg))
            TextField(
                value = note, onValueChange = { note = it.take(140) },
                label = { Text("Short note (optional)") },
                placeholder = { Text("e.g. Twisted ankle by the north gate") },
                colors = basaltFieldColors(), textStyle = BasaltType.body, enabled = phase == 0,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(Gap.xl))
            val pressable = phase == 0
            Box(
                Modifier.size(200.dp).semantics { contentDescription = "Hold for 3 seconds to send SOS" }
                    .pointerInput(pressable) {
                        if (!pressable) return@pointerInput
                        detectTapGestures(onPress = {
                            val job = scope.launch {
                                progress.snapTo(0f)
                                progress.animateTo(1f, tween(3000, easing = LinearEasing))
                                phase = 1
                                val fix = Locator.currentFix()
                                result = Mesh.sendSos(note, fix)
                                phase = 2
                            }
                            tryAwaitRelease()
                            if (progress.value < 1f) {
                                job.cancel()
                                scope.launch { progress.snapTo(0f) }
                            }
                        })
                    },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    drawCircle(p.danger.copy(alpha = 0.12f))
                    drawArc(p.danger, -90f, 360f * progress.value, false, style = Stroke(10.dp.toPx()))
                }
                Box(Modifier.size(150.dp).clip(CircleShape).background(p.danger), contentAlignment = Alignment.Center) {
                    Text("SOS", style = BasaltType.hero.copy(fontSize = 40.sp, fontWeight = FontWeight.Bold), color = Color.White)
                }
            }
            Spacer(Modifier.height(Gap.lg))
            Text(
                when (phase) {
                    1 -> "Getting your GPS location (up to 20 s)…"
                    2 -> result ?: ""
                    else -> if (progress.value > 0f) "Keep holding…" else "Hold for 3 seconds to send"
                },
                style = BasaltType.bodyStrong, color = if (phase == 2) p.text else p.danger, textAlign = TextAlign.Center,
            )
            if (phase == 0 && Mesh.sosWaitSeconds() > 0) {
                Text("You sent an SOS recently. You can send another in ${Mesh.sosWaitSeconds()} s.", style = BasaltType.caption, color = p.textMuted)
            }
            Spacer(Modifier.height(Gap.xl))
            BButton(if (phase == 2) "Done" else "Cancel", { nav.popBackStack() }, variant = BButtonVariant.Secondary, expand = true)
            if (phase == 2) {
                Spacer(Modifier.height(Gap.sm))
                BButton("Open the Nearby room", { nav.popBackStack(); nav.navigate("chat/${Mesh.PUBLIC_CHAT}") }, variant = BButtonVariant.Ghost)
            }
        }
    }
}

/** Mesh status: what this phone sees and carries. */
@Composable
fun NetworkScreen(nav: NavHostController) {
    val p = Basalt.colors
    val count by Mesh.connectedCount.collectAsState()
    val today by Prefs.relayedToday.collectAsState()
    val total by Prefs.relayedTotal.collectAsState()
    val saver by Prefs.batterySaver.collectAsState()
    val avgHops by Mesh.db.chats().averageHops().collectAsState(initial = null)
    val delivered by Mesh.db.chats().deliveredCount().collectAsState(initial = 0)
    var waiting by remember { mutableIntStateOf(0) }
    var queued by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            waiting = Mesh.waitingCount()
            queued = Mesh.carriedCount()
            delay(2000)
        }
    }
    Scaffold(containerColor = p.bg, topBar = { BackBar("Network", { nav.popBackStack() }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = Gap.lg)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Gap.sm)) {
                BStatTile("In direct range", count.toString(), Modifier.weight(1f), hint = "Nearchat phones")
                BStatTile("Waiting for a path", waiting.toString(), Modifier.weight(1f), hint = "your 1:1 messages")
            }
            Spacer(Modifier.height(Gap.sm))
            Row(horizontalArrangement = Arrangement.spacedBy(Gap.sm)) {
                BStatTile("Relayed today", today.toString(), Modifier.weight(1f), hint = "for other people")
                BStatTile("Relayed in total", total.toString(), Modifier.weight(1f), hint = "since install")
            }
            Spacer(Modifier.height(Gap.sm))
            Row(horizontalArrangement = Arrangement.spacedBy(Gap.sm)) {
                BStatTile("Carried for others", queued.toString(), Modifier.weight(1f), hint = "kept up to 48 h")
                BStatTile(
                    "Average hops", avgHops?.let { String.format(Locale.US, "%.1f", it) } ?: "0", Modifier.weight(1f),
                    hint = "$delivered delivered",
                )
            }
            BSectionTitle("Power")
            BGroup {
                BListRow(
                    "Battery saver",
                    subtitle = if (saver) "On · searching 20 s every 2 min" else "Off · searching all the time",
                    icon = Icons.Rounded.BatterySaver,
                    trailing = { Switch(saver, null, colors = switchColors()) },
                    onClick = { Mesh.setBatterySaver(!saver) },
                )
            }
            Spacer(Modifier.height(Gap.sm))
            Text(
                "Estimate: battery saver cuts the radio's search time by about 80% (" +
                    "${NearbyTransport.SAVER_SCAN_MS / 1000} s of every ${(NearbyTransport.SAVER_SCAN_MS + NearbyTransport.SAVER_PAUSE_MS) / 60000} min), " +
                    "so new phones can take up to 2 minutes to appear. Phones already connected stay connected and messages still relay at full speed.",
                style = BasaltType.caption, color = p.textMuted, modifier = Modifier.padding(horizontal = Gap.xs),
            )
            BSectionTitle("How to read this")
            Text(
                "Hops is how many phones a message crossed: 1 means direct. \"Waiting for a path\" are your messages the mesh still carries " +
                    "until the recipient's phone confirms them or they expire after 48 hours.",
                style = BasaltType.caption, color = p.textMuted, modifier = Modifier.padding(horizontal = Gap.xs, vertical = Gap.sm),
            )
        }
    }
}

/** Long-press menu for a message. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessageActionsSheet(
    m: Message,
    me: String,
    onDismiss: () -> Unit,
    onReply: () -> Unit,
    onReact: (String) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onInfo: () -> Unit,
    onCopy: () -> Unit,
    onRetry: () -> Unit = {},
) {
    val p = Basalt.colors
    val canChange = m.outgoing && !m.deleted && MessageOps.canEditOwn(m.createdAt, System.currentTimeMillis())
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = p.surfaceRaised) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Gap.lg), horizontalArrangement = Arrangement.SpaceBetween) {
            val mine = Reactions.mine(m.reactions, me)
            Reactions.EMOJIS.forEach { e ->
                Box(
                    Modifier.size(48.dp).clip(CircleShape).background(if (e == mine) p.accentSoft else p.fill)
                        .clickable { onReact(e) }.semantics { contentDescription = "React $e" },
                    contentAlignment = Alignment.Center,
                ) { Text(e, fontSize = 22.sp) }
            }
        }
        Spacer(Modifier.height(Gap.md))
        if (m.outgoing && m.status == MsgStatus.FAILED && m.kind == MsgKind.TEXT) {
            BListRow("Send again", subtitle = "This message did not go out", icon = Icons.Rounded.Refresh, onClick = onRetry)
        }
        if (!m.deleted) BListRow("Reply", icon = Icons.AutoMirrored.Rounded.Reply, onClick = onReply)
        if (m.kind == MsgKind.TEXT && !m.deleted) BListRow("Copy text", icon = Icons.Rounded.ContentCopy, onClick = onCopy)
        if (canChange && m.kind == MsgKind.TEXT) BListRow("Edit", subtitle = "For 15 minutes after sending", icon = Icons.Rounded.Edit, onClick = onEdit)
        if (canChange) BListRow("Delete for everyone", icon = Icons.Rounded.Delete, danger = true, onClick = onDelete)
        BListRow("Info", subtitle = "Sent, delivered, seen and hops", icon = Icons.Rounded.Info, onClick = onInfo)
        Spacer(Modifier.height(Gap.xl))
    }
}

@Composable
fun MessageInfoDialog(m: Message, onDismiss: () -> Unit) {
    val p = Basalt.colors
    val receipts by Prefs.readReceipts.collectAsState()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Message info") },
        text = {
            Column {
                @Composable
                fun line(label: String, value: String) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text(label, style = BasaltType.label, color = p.textMuted, modifier = Modifier.width(96.dp))
                        Text(value, style = BasaltType.body, color = p.text)
                    }
                }
                if (m.outgoing) {
                    line("Sent", timeOf(m.createdAt) ?: "")
                    line(
                        "In the mesh",
                        if (m.status == MsgStatus.SENDING) "Not yet: no phone in range" else if (m.status == MsgStatus.FAILED) "Failed" else "Yes",
                    )
                    line("Delivered", timeOf(m.deliveredAt) ?: if (m.chatId == Mesh.PUBLIC_CHAT) "Public: no receipts" else "Not yet")
                    line("Seen", timeOf(m.seenAt) ?: if (!receipts) "Read receipts are off" else "Not yet")
                    line("Hops", m.hops?.let { "via $it hop${if (it == 1) "" else "s"} (from the ack)" } ?: "Unknown until delivered")
                } else {
                    line("From", m.senderName)
                    line("Sent", timeOf(m.createdAt) ?: "")
                    line("Hops", m.hops?.let { "via $it hop${if (it == 1) "" else "s"}" } ?: "Unknown")
                }
                if (m.edited) line("Edited", "Yes")
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
    )
}

/** Share your location once or live. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocationShareSheet(chatId: String, isPublic: Boolean, onDismiss: () -> Unit, report: (String?) -> Unit) {
    val p = Basalt.colors
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = p.surfaceRaised) {
        Column(Modifier.padding(horizontal = Gap.lg)) {
            Text("Share location", style = BasaltType.title, color = p.text)
            Spacer(Modifier.height(Gap.xs))
            Text(
                (if (isPublic) "This room is public: everyone in range will see where you are. " else "Sent end-to-end encrypted through the mesh. ") +
                    "Uses GPS, which works offline but may need a minute outdoors.",
                style = BasaltType.caption, color = if (isPublic) p.warning else p.textMuted,
            )
            Spacer(Modifier.height(Gap.md))
        }
        if (!Locator.hasPermission(ctx)) {
            Text("Allow location in Settings → Permissions first.", style = BasaltType.body, color = p.danger, modifier = Modifier.padding(Gap.lg))
        }
        BGroup(modifier = Modifier.padding(horizontal = Gap.lg)) {
            BListRow("Send current location", subtitle = if (busy) "Getting a GPS fix…" else "One position, now", icon = Icons.Rounded.MyLocation, onClick = {
                if (busy) return@BListRow
                busy = true
                scope.launch {
                    val fix = Locator.currentFix()
                    if (fix == null) report("No GPS fix. Go outdoors or turn on location, then try again.")
                    else report(Mesh.sendLocation(chatId, fix))
                    busy = false
                    onDismiss()
                }
            })
            BDivider()
            BListRow("Share live for 15 min", subtitle = "Updates at most every 30 s", icon = Icons.Rounded.ShareLocation, onClick = {
                LiveShare.start(chatId, 15); onDismiss()
            })
            BDivider()
            BListRow("Share live for 1 hour", subtitle = "Stop any time from the chat", icon = Icons.Rounded.Timer, onClick = {
                LiveShare.start(chatId, 60); onDismiss()
            })
        }
        Spacer(Modifier.height(Gap.md))
        BButton("Cancel", onDismiss, variant = BButtonVariant.Ghost, expand = true, modifier = Modifier.padding(horizontal = Gap.lg))
        Spacer(Modifier.height(Gap.xl))
    }
}

/** Card inside a chat for a shared location or an SOS. */
@Composable
fun LocationCard(m: Message, nav: NavHostController, sos: Boolean) {
    val p = Basalt.colors
    val ctx = LocalContext.current
    val live by LiveShare.active.collectAsState()
    val until = try { org.json.JSONObject(m.extra ?: "{}").optLong("until", 0) } catch (_: Exception) { 0L }
    val acc = try { org.json.JSONObject(m.extra ?: "{}").optDouble("acc", 0.0) } catch (_: Exception) { 0.0 }
    val now = System.currentTimeMillis()
    val tone = if (sos) p.danger else p.accent
    Column(Modifier.width(260.dp)) {
        Text(
            when {
                sos && m.outgoing -> "Your SOS"
                sos -> "SOS from ${m.senderName}"
                until > now -> "Live location · until ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(until))}"
                until != 0L -> "Live location ended"
                else -> "Location"
            },
            style = BasaltType.bodyStrong, color = tone,
        )
        if (sos && m.body.isNotEmpty()) Text(m.body, style = BasaltType.body, color = p.text)
        Spacer(Modifier.height(Gap.xs))
        if (m.lat == null || m.lon == null) {
            Text(if (sos) "No location included (no GPS fix)." else "No position.", style = BasaltType.caption, color = p.textMuted)
            return@Column
        }
        if (acc > 0) Text("Accurate to about ${acc.toInt()} m", style = BasaltType.caption, color = p.textMuted)
        if (!m.outgoing) {
            Spacer(Modifier.height(Gap.sm))
            DirectionWidget(m.lat, m.lon)
        }
        Spacer(Modifier.height(Gap.sm))
        Row(horizontalArrangement = Arrangement.spacedBy(Gap.sm)) {
            if (!m.outgoing) BButton("Find", { nav.navigate("find/${m.senderHash}") }, variant = BButtonVariant.Secondary)
            BButton("Maps", { openInMaps(ctx, m.lat, m.lon, m.senderName) }, variant = BButtonVariant.Ghost)
            if (m.outgoing && !sos && (live[m.chatId] ?: 0) > now && until > now) {
                BButton("Stop", { LiveShare.stop(m.chatId) }, variant = BButtonVariant.Ghost)
            }
        }
    }
}

@Suppress("unused")
private val keepCard: @Composable () -> Unit = { BCard { } }
