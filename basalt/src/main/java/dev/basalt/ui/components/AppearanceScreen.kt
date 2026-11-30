package dev.basalt.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import dev.basalt.ui.theme.AccentPresets
import dev.basalt.ui.theme.Appearance
import dev.basalt.ui.theme.Basalt
import dev.basalt.ui.theme.BasaltLook
import dev.basalt.ui.theme.BasaltPalette
import dev.basalt.ui.theme.BasaltTheme
import dev.basalt.ui.theme.BasaltType
import dev.basalt.ui.theme.ColorMath
import dev.basalt.ui.theme.Corners
import dev.basalt.ui.theme.Density
import dev.basalt.ui.theme.Depth
import dev.basalt.ui.theme.FontChoice
import dev.basalt.ui.theme.Gap
import dev.basalt.ui.theme.LocalAppAccent
import dev.basalt.ui.theme.MotionPref
import dev.basalt.ui.theme.NavStyle
import dev.basalt.ui.theme.Radii
import dev.basalt.ui.theme.SurfaceTone
import dev.basalt.ui.theme.TextScales
import dev.basalt.ui.theme.ThemeMode
import dev.basalt.ui.theme.fontFamilyOf
import kotlin.math.roundToInt

/**
 * Settings → Appearance. Choices are shown straight away (the whole app draws the draft while this
 * screen is open) and are saved only with Apply. Leaving without applying puts everything back.
 *
 * [backHandler] lets the app hook the system Back button (androidx.activity's BackHandler).
 */
@Composable
fun AppearanceScreen(
    appName: String,
    themeMode: ThemeMode,
    onThemeMode: (ThemeMode) -> Unit,
    onBack: () -> Unit,
    backHandler: @Composable (enabled: Boolean, onBack: () -> Unit) -> Unit = { _, _ -> },
) {
    val saved = BasaltLook.appearance
    var draft by remember { mutableStateOf(saved) }
    var mode by remember { mutableStateOf(themeMode) }
    var confirmLeave by remember { mutableStateOf(false) }
    val dirty = draft != BasaltLook.appearance || mode != themeMode

    // The draft is drawn app-wide while this screen is open, and dropped when it closes.
    LaunchedEffect(draft) { BasaltLook.preview = draft }
    DisposableEffect(Unit) { onDispose { BasaltLook.preview = null } }

    val leave: () -> Unit = {
        if (dirty) {
            confirmLeave = true
        } else {
            onBack()
        }
    }
    backHandler(true, leave)

    BasaltTheme(accent = LocalAppAccent.current, mode = mode, appearance = draft) {
        val p = Basalt.colors
        Column(Modifier.fillMaxSize().background(p.bg)) {
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .statusBarsPadding()
                    .padding(horizontal = Gap.lg),
                verticalArrangement = Arrangement.spacedBy(Gap.md),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = leave) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = p.text) }
                }
                Text("Appearance", style = BasaltType.display, color = p.text)
                Text("Make $appName yours. Changes show here first; Apply uses them everywhere.", style = BasaltType.label, color = p.textMuted)
                Preview(appName, draft)

                Section("Theme")
                Segments(listOf(ThemeMode.System to "System", ThemeMode.Light to "Light", ThemeMode.Dark to "Dark"), mode) { mode = it }

                Section("Accent colour")
                BCard { Accents(appName, draft) { draft = draft.copy(accent = it) } }

                Section("Background")
                Tones(draft) { draft = draft.copy(tone = it) }

                Section("Font")
                BCard(padding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                    FontChoice.entries.forEachIndexed { i, f ->
                        if (i > 0) BDivider()
                        val selected = draft.font == f
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .choice("${f.label} font", selected) { draft = draft.copy(font = f) }
                                .padding(horizontal = Gap.lg, vertical = Gap.md),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Aa", fontFamily = fontFamilyOf(f), fontSize = 22.sp, color = if (selected) p.accent else p.text, modifier = Modifier.width(44.dp))
                            Column(Modifier.weight(1f)) {
                                Text(f.label, fontFamily = fontFamilyOf(f), fontSize = 15.sp, color = p.text)
                                Text(f.detail, style = BasaltType.caption, color = p.textMuted)
                            }
                            if (selected) Icon(Icons.Rounded.Check, null, tint = p.accent) else Spacer(Modifier.width(24.dp))
                        }
                    }
                }

                Section("Text size")
                BCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                        TextScales.forEach { k ->
                            val selected = draft.textScale == k
                            Column(
                                Modifier
                                    .width(52.dp)
                                    .height(64.dp)
                                    .clip(RoundedCornerShape(Radii.md))
                                    .background(if (selected) p.accentSoft else Color.Transparent)
                                    .choice("Text size ${(k * 100).roundToInt()} percent", selected) { draft = draft.copy(textScale = k) }
                                    .padding(bottom = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Bottom,
                            ) {
                                Text("A", fontSize = (13f * k + (k - 0.9f) * 18f).sp, color = if (selected) p.accent else p.text, fontFamily = fontFamilyOf(draft.font))
                                Text("${(k * 100).roundToInt()}%", fontSize = 10.sp, color = if (selected) p.accent else p.textFaint)
                            }
                        }
                    }
                    Spacer(Modifier.height(Gap.sm))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Bold text", style = BasaltType.bodyStrong, color = p.text)
                            Text("Every weight one step heavier, for easier reading.", style = BasaltType.caption, color = p.textMuted)
                        }
                        Switch(
                            checked = draft.boldText,
                            onCheckedChange = { draft = draft.copy(boldText = it) },
                            modifier = Modifier.semantics { contentDescription = "Bold text" },
                            colors = SwitchDefaults.colors(checkedTrackColor = p.accent, checkedThumbColor = p.onAccent),
                        )
                    }
                }

                Section("Layout and shape")
                BCard {
                    Choice("Density", "How much room there is around things.", Density.entries.map { it to it.label }, draft.density) { draft = draft.copy(density = it) }
                    Choice("Corners", null, Corners.entries.map { it to it.label }, draft.corners) { draft = draft.copy(corners = it) }
                    Choice("Depth", "Flat uses lines only; Soft adds gentle shadows; Glass makes cards see-through.", Depth.entries.map { it to it.label }, draft.depth) { draft = draft.copy(depth = it) }
                    Choice("Navigation bar", null, NavStyle.entries.map { it to it.label }, draft.nav) { draft = draft.copy(nav = it) }
                }

                Section("Motion")
                BCard {
                    Choice("Animations", "Reduced keeps everything still. System follows your phone’s Remove animations setting.", MotionPref.entries.map { it to it.label }, draft.motion) { draft = draft.copy(motion = it) }
                }

                val isDefault = mode == ThemeMode.System && draft == Appearance.Default
                BButton(
                    "Reset to default",
                    onClick = { draft = Appearance.Default; mode = ThemeMode.System },
                    icon = Icons.Rounded.Refresh,
                    variant = BButtonVariant.Ghost,
                    enabled = !isDefault,
                    expand = true,
                )
                Text(
                    "Saved on this phone. A backup restores your theme; the rest starts at the default look on a new phone.",
                    style = BasaltType.caption,
                    color = p.textFaint,
                    modifier = Modifier.fillMaxWidth().padding(bottom = Gap.xl),
                )
            }
            if (dirty) {
                Column {
                    BDivider()
                    Row(
                        Modifier.fillMaxWidth().background(p.surface).navigationBarsPadding().padding(horizontal = Gap.lg, vertical = Gap.md),
                        horizontalArrangement = Arrangement.spacedBy(Gap.sm),
                    ) {
                        BButton("Discard", onClick = { draft = BasaltLook.appearance; mode = themeMode }, variant = BButtonVariant.Secondary, modifier = Modifier.weight(1f))
                        BButton("Apply", onClick = { BasaltLook.set(draft); onThemeMode(mode) }, icon = Icons.Rounded.Check, modifier = Modifier.weight(2f))
                    }
                }
            }
        }
        if (confirmLeave) {
            AlertDialog(
                onDismissRequest = { confirmLeave = false },
                title = { Text("Discard changes?") },
                text = { Text("Your new appearance has not been applied yet.") },
                confirmButton = { TextButton(onClick = { confirmLeave = false; onBack() }) { Text("Discard") } },
                dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Keep editing") } },
            )
        }
    }
}

/**
 * One tappable option with a single accessibility node: its label, whether it is selected, and a
 * click action, so TalkBack reads "Violet accent, selected" and the state is never on another node.
 */
private fun Modifier.choice(label: String, selected: Boolean, onSelect: () -> Unit): Modifier =
    this
        .pointerInput(onSelect) { detectTapGestures { onSelect() } }
        .clearAndSetSemantics {
            contentDescription = label
            this.selected = selected
            role = Role.RadioButton
            onClick(label = label) { onSelect(); true }
        }

@Composable
private fun Section(title: String) {
    Text(title.uppercase(), style = BasaltType.overline, color = Basalt.colors.textFaint, modifier = Modifier.padding(top = Gap.md, start = Gap.xs))
}

/** A row of options with one selected, used for every small choice on this screen. */
@Composable
private fun <T> Segments(options: List<Pair<T, String>>, value: T, onChange: (T) -> Unit) {
    val p = Basalt.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Radii.md)).background(p.fill).padding(3.dp),
    ) {
        options.forEach { (v, label) ->
            val selected = v == value
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape((Radii.md.value - 3f).coerceAtLeast(4f).dp))
                    .background(if (selected) (if (p.isDark) p.surfaceRaised else p.surface) else Color.Transparent)
                    .choice(label, selected) { onChange(v) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = BasaltType.label, color = if (selected) p.text else p.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun <T> Choice(title: String, detail: String?, options: List<Pair<T, String>>, value: T, onChange: (T) -> Unit) {
    val p = Basalt.colors
    Column(Modifier.padding(bottom = Gap.md)) {
        Text(title, style = BasaltType.bodyStrong, color = p.text)
        if (detail != null) Text(detail, style = BasaltType.caption, color = p.textMuted)
        Spacer(Modifier.height(Gap.sm))
        Segments(options, value, onChange)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Accents(appName: String, draft: Appearance, onPick: (String) -> Unit) {
    val p = Basalt.colors
    val app = LocalAppAccent.current
    var picker by remember { mutableStateOf(false) }
    val custom = ColorMath.parseHex(draft.accent)
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(Gap.md)) {
        Swatch("app", if (p.isDark) app.dark else app.light, appName, draft.accent == "app", onPick)
        AccentPresets.forEach { Swatch(it.id, if (p.isDark) it.accent.dark else it.accent.light, it.label, draft.accent == it.id, onPick) }
        Column(
            Modifier
                .width(56.dp)
                .choice("Custom accent colour", custom != null) { picker = true },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(44.dp).border(2.dp, if (custom != null) p.accent else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.size(34.dp).clip(CircleShape).background(if (custom != null) p.accent else p.fill).border(1.dp, if (custom != null) Color.Transparent else p.border, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Colorize, null, Modifier.size(16.dp), tint = if (custom != null) p.onAccent else p.textMuted) }
            }
            Spacer(Modifier.height(4.dp))
            Text("Custom", fontSize = 12.sp, color = if (custom != null) p.text else p.textMuted)
        }
    }
    if (picker) {
        ColorPickerDialog(initial = custom ?: p.accent, onDismiss = { picker = false }) {
            picker = false
            onPick(ColorMath.toHex(it))
        }
    }
}

@Composable
private fun Swatch(id: String, color: Color, label: String, selected: Boolean, onPick: (String) -> Unit) {
    val p = Basalt.colors
    Column(
        Modifier
            .width(56.dp)
            .choice("$label accent", selected) { onPick(id) },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(44.dp).border(2.dp, if (selected) color else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
                if (selected) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = ColorMath.onColor(color))
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(label, fontSize = 12.sp, color = if (selected) p.text else p.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Tones(draft: Appearance, onPick: (SurfaceTone) -> Unit) {
    val p = Basalt.colors
    val accent = draft.resolveAccent(LocalAppAccent.current)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        SurfaceTone.entries.forEach { t ->
            val pal = BasaltPalette.build(p.isDark, accent, t)
            val selected = draft.tone == t
            Column(
                Modifier
                    .weight(1f)
                    .choice("${t.label} background", selected) { onPick(t) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.8f)
                        .clip(RoundedCornerShape(Radii.md))
                        .background(pal.bg)
                        .border(2.dp, if (selected) p.accent else p.border, RoundedCornerShape(Radii.md))
                        .padding(5.dp),
                ) {
                    Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(5.dp)).background(pal.surface).border(1.dp, pal.border, RoundedCornerShape(5.dp)))
                    Spacer(Modifier.height(4.dp))
                    Box(Modifier.fillMaxWidth(0.6f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(pal.accent))
                }
                Spacer(Modifier.height(6.dp))
                Text(t.label, fontSize = 12.sp, color = if (selected) p.text else p.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** A miniature screen built from the real components, so it shows exactly what Apply will do. */
@Composable
private fun Preview(appName: String, draft: Appearance) {
    val p = Basalt.colors
    var on by remember { mutableStateOf(true) }
    var chip by remember { mutableStateOf(0) }
    val shape = RoundedCornerShape(Radii.xl + 4.dp)
    val glow = if (draft.depth == Depth.Glass) Brush.radialGradient(listOf(p.accent.copy(alpha = if (p.isDark) 0.32f else 0.22f), p.bg), center = Offset(80f, -40f), radius = 900f) else null
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, p.border, shape)
            .background(p.bg)
            .then(if (glow != null) Modifier.background(glow) else Modifier)
            .semantics { contentDescription = "Preview" },
    ) {
        Column(Modifier.padding(Gap.lg), verticalArrangement = Arrangement.spacedBy(Gap.md)) {
            Text("PREVIEW", style = BasaltType.overline, color = p.accent)
            Text("$appName, your way", style = BasaltType.title, color = p.text)
            BCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BIconTile(Icons.Rounded.AutoAwesome)
                    Spacer(Modifier.width(Gap.md))
                    Column(Modifier.weight(1f)) {
                        Text("Smart reminders", style = BasaltType.bodyStrong, color = p.text)
                        Text("Body text, captions and controls", style = BasaltType.caption, color = p.textMuted)
                    }
                    Switch(checked = on, onCheckedChange = { on = it }, colors = SwitchDefaults.colors(checkedTrackColor = p.accent, checkedThumbColor = p.onAccent))
                }
                Spacer(Modifier.height(Gap.md))
                Row(horizontalArrangement = Arrangement.spacedBy(Gap.sm)) {
                    listOf("Today", "This week", "All").forEachIndexed { i, l -> BChip(l, chip == i, { chip = i }) }
                }
                Spacer(Modifier.height(Gap.md))
                BButton("Primary action", onClick = {}, expand = true)
            }
        }
        MiniNav(draft.nav)
    }
}

@Composable
private fun MiniNav(style: NavStyle) {
    val p = Basalt.colors
    val labels = style != NavStyle.Icons
    val row: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().padding(vertical = Gap.sm)) {
            listOf(Icons.Rounded.Home to "Home", Icons.Rounded.Notifications to "Alerts", Icons.Rounded.Settings to "Settings").forEachIndexed { i, (icon, label) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.width(if (labels) 52.dp else 60.dp).height(28.dp).clip(RoundedCornerShape(14.dp)).background(if (i == 0) p.accentSoft else Color.Transparent),
                        contentAlignment = Alignment.Center,
                    ) { Icon(icon, null, Modifier.size(19.dp), tint = if (i == 0) p.accent else p.textFaint) }
                    if (labels) Text(label, fontSize = 10.5.sp, color = if (i == 0) p.text else p.textFaint)
                }
            }
        }
    }
    if (style == NavStyle.Floating) {
        val shape = RoundedCornerShape(BasaltLook.radius(26f).dp)
        Box(Modifier.padding(start = Gap.md, end = Gap.md, bottom = Gap.md).clip(shape).background(p.surfaceRaised).border(1.dp, p.text.copy(alpha = 0.06f), shape)) { row() }
    } else {
        Column(Modifier.background(p.surface)) {
            BDivider()
            row()
        }
    }
}

/** Saturation/brightness square, hue strip and a hex field, with dark and light samples. */
@Composable
private fun ColorPickerDialog(initial: Color, onDismiss: () -> Unit, onPick: (Color) -> Unit) {
    val p = Basalt.colors
    val hsv0 = remember(initial) { FloatArray(3).also { android.graphics.Color.colorToHSV(android.graphics.Color.rgb((initial.red * 255).roundToInt(), (initial.green * 255).roundToInt(), (initial.blue * 255).roundToInt()), it) } }
    var hue by remember { mutableFloatStateOf(hsv0[0]) }
    var sat by remember { mutableFloatStateOf(hsv0[1]) }
    var value by remember { mutableFloatStateOf(hsv0[2]) }
    val color = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, value)))
    var hex by remember { mutableStateOf(ColorMath.toHex(initial)) }
    val pure = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 1f, 1f)))
    val pair = ColorMath.accentFrom(color)
    var pad by remember { mutableStateOf(IntSize(1, 1)) }
    var strip by remember { mutableStateOf(IntSize(1, 1)) }
    fun sync() { hex = ColorMath.toHex(Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, value)))) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.clip(RoundedCornerShape(Radii.xl + 4.dp)).background(p.surfaceRaised).padding(Gap.lg),
            verticalArrangement = Arrangement.spacedBy(Gap.md),
        ) {
            Text("Pick your colour", style = BasaltType.title, color = p.text)
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .clip(RoundedCornerShape(Radii.lg))
                    .onSizeChanged { pad = it }
                    .semantics { contentDescription = "Saturation and brightness" }
                    .pointerInput(Unit) {
                        fun at(o: Offset) {
                            sat = (o.x / pad.width).coerceIn(0f, 1f)
                            value = 1f - (o.y / pad.height).coerceIn(0f, 1f)
                            sync()
                        }
                        detectTapGestures { at(it) }
                    }
                    .pointerInput(Unit) {
                        detectDragGestures { change, _ ->
                            sat = (change.position.x / pad.width).coerceIn(0f, 1f)
                            value = 1f - (change.position.y / pad.height).coerceIn(0f, 1f)
                            sync()
                        }
                    },
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    drawRect(pure)
                    drawRect(Brush.horizontalGradient(listOf(Color.White, Color.White.copy(alpha = 0f))))
                    drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0f), Color.Black)))
                }
                Box(
                    Modifier
                        .offset { IntOffset((sat * pad.width).roundToInt() - 13.dp.roundToPx(), ((1 - value) * pad.height).roundToInt() - 13.dp.roundToPx()) }
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(color)
                        .border(3.dp, Color.White, CircleShape),
                )
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .onSizeChanged { strip = it }
                    .semantics { contentDescription = "Hue" }
                    .pointerInput(Unit) { detectTapGestures { hue = (it.x / strip.width).coerceIn(0f, 0.9999f) * 360f; sync() } }
                    .pointerInput(Unit) { detectDragGestures { change, _ -> hue = (change.position.x / strip.width).coerceIn(0f, 0.9999f) * 360f; sync() } },
            ) {
                Canvas(Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp))) {
                    drawRect(Brush.horizontalGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)))
                }
                Box(
                    Modifier
                        .offset { IntOffset((hue / 360f * strip.width).roundToInt() - 14.dp.roundToPx(), 0) }
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(pure)
                        .border(3.dp, Color.White, CircleShape),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextField(
                    value = hex,
                    onValueChange = { v ->
                        hex = v.take(7).uppercase()
                        ColorMath.parseHex(v)?.takeIf { v.removePrefix("#").length == 6 }?.let { c ->
                            val out = FloatArray(3)
                            android.graphics.Color.colorToHSV(android.graphics.Color.rgb((c.red * 255).roundToInt(), (c.green * 255).roundToInt(), (c.blue * 255).roundToInt()), out)
                            hue = out[0]; sat = out[1]; value = out[2]
                        }
                    },
                    label = { Text("Hex") },
                    singleLine = true,
                    colors = basaltFieldColors(),
                    modifier = Modifier.weight(1f),
                )
                Sample(Color(0xFF15171B), pair.dark, p.border)
                Sample(Color.White, pair.light, p.border)
            }
            Text(
                if (pair.dark != color || pair.light != color) "Shown as it will look: the shade is adjusted a little in light or dark mode so text in this colour stays readable."
                else "Readable as it is in both light and dark mode.",
                style = BasaltType.caption,
                color = p.textMuted,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(Gap.sm)) {
                BButton("Cancel", onClick = onDismiss, variant = BButtonVariant.Secondary, modifier = Modifier.weight(1f))
                BButton("Use this colour", onClick = { onPick(color) }, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Sample(bg: Color, fg: Color, border: Color) {
    Box(Modifier.size(40.dp).clip(RoundedCornerShape(Radii.md)).background(bg).border(1.dp, border, RoundedCornerShape(Radii.md)), contentAlignment = Alignment.Center) {
        Box(Modifier.size(22.dp).clip(CircleShape).background(fg))
    }
}
