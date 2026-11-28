package dev.basalt.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.basalt.ui.theme.Basalt
import dev.basalt.ui.theme.BasaltLook
import dev.basalt.ui.theme.Depth
import dev.basalt.ui.theme.NavStyle
import dev.basalt.ui.theme.BasaltType
import dev.basalt.ui.theme.Gap
import dev.basalt.ui.theme.Radii

/** Card that follows the Depth setting: flat (border only), soft (gentle shadow) or glass (see-through). */
@Composable
fun BCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(Gap.lg),
    color: Color? = null,
    borderColor: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = Basalt.colors
    val depth = BasaltLook.effective.depth
    val shape = RoundedCornerShape(Radii.lg)
    val fill = color ?: p.surface
    val glass = depth == Depth.Glass
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (depth == Depth.Flat) Modifier else Modifier.shadow(if (glass) 2.dp else 3.dp, shape, ambientColor = Color.Black.copy(alpha = 0.2f), spotColor = Color.Black.copy(alpha = if (p.isDark) 0.5f else 0.12f))),
        shape = shape,
        color = if (glass) fill.copy(alpha = if (p.isDark) 0.72f else 0.8f) else fill,
        border = BorderStroke(1.dp, borderColor ?: if (glass) Color.White.copy(alpha = if (p.isDark) 0.09f else 0.7f) else p.border),
    ) {
        Column(
            Modifier
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(padding),
            content = content,
        )
    }
}

@Composable
fun BIconTile(icon: ImageVector, color: Color? = null, size: Dp = 38.dp) {
    val p = Basalt.colors
    val c = color ?: p.accent
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(Radii.md))
            .background(p.soft(c)),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = c, modifier = Modifier.size(size * 0.5f)) }
}

/** Settings-style row: icon tile, title, subtitle, trailing content or chevron. */
@Composable
fun BListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconColor: Color? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    chevron: Boolean = false,
    danger: Boolean = false,
    maxSubtitleLines: Int = 2,
    onLongClick: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val p = Basalt.colors
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = Gap.lg, vertical = Gap.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            leading != null -> { leading(); Spacer(Modifier.width(Gap.md)) }
            icon != null -> { BIconTile(icon, if (danger) p.danger else iconColor); Spacer(Modifier.width(Gap.md)) }
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = BasaltType.bodyStrong, color = if (danger) p.danger else p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(subtitle, style = BasaltType.caption, color = p.textMuted, maxLines = maxSubtitleLines, overflow = TextOverflow.Ellipsis)
            }
        }
        if (trailing != null) { Spacer(Modifier.width(Gap.sm)); trailing() }
        if (chevron) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = p.textFaint)
    }
}

/** Grouped rows in one card with hairline separators, with an optional section title. */
@Composable
fun BGroup(title: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val p = Basalt.colors
    Column(modifier) {
        if (title != null) BSectionTitle(title)
        Surface(shape = RoundedCornerShape(Radii.lg), color = p.surface, border = BorderStroke(1.dp, p.border), modifier = Modifier.fillMaxWidth()) {
            Column(content = content)
        }
    }
}

@Composable
fun BDivider() = HorizontalDivider(color = Basalt.colors.border, thickness = 1.dp)

@Composable
fun BSectionTitle(text: String, action: String? = null, onAction: (() -> Unit)? = null) {
    val p = Basalt.colors
    Row(Modifier.fillMaxWidth().padding(start = Gap.xs, end = Gap.xs, top = Gap.lg, bottom = Gap.sm), verticalAlignment = Alignment.CenterVertically) {
        Text(text.uppercase(), style = BasaltType.overline, color = p.textFaint, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) {
            Text(action, style = BasaltType.label, color = p.accent, modifier = Modifier.clickable(onClick = onAction))
        }
    }
}

/** Large page header. */
@Composable
fun BHeader(title: String, subtitle: String? = null, actions: @Composable RowScope.() -> Unit = {}) {
    val p = Basalt.colors
    Row(Modifier.fillMaxWidth().padding(start = Gap.xs, top = Gap.lg, bottom = Gap.md), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            if (subtitle != null) Text(subtitle, style = BasaltType.label, color = p.textMuted)
            Text(title, style = BasaltType.display, color = p.text)
        }
        actions()
    }
}

enum class BButtonVariant { Primary, Secondary, Ghost, Danger }

@Composable
fun BButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    variant: BButtonVariant = BButtonVariant.Primary,
    busy: Boolean = false,
    enabled: Boolean = true,
    expand: Boolean = false,
) {
    val p = Basalt.colors
    val m = (if (expand) modifier.fillMaxWidth() else modifier).heightIn(min = 46.dp)
    val shape = RoundedCornerShape(Radii.md)
    val content: @Composable RowScope.() -> Unit = {
        if (busy) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = if (variant == BButtonVariant.Primary) p.onAccent else p.accent)
            Spacer(Modifier.width(Gap.sm))
        } else if (icon != null) {
            Icon(icon, null, Modifier.size(18.dp))
            Spacer(Modifier.width(Gap.sm))
        }
        Text(label, style = BasaltType.bodyStrong.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold))
    }
    val on = enabled && !busy
    when (variant) {
        BButtonVariant.Primary, BButtonVariant.Danger -> Button(
            onClick = onClick, enabled = on, modifier = m, shape = shape,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (variant == BButtonVariant.Danger) p.danger else p.accent,
                contentColor = if (variant == BButtonVariant.Danger) Color.White else p.onAccent,
                disabledContainerColor = p.fill, disabledContentColor = p.textFaint,
            ),
            elevation = null, contentPadding = PaddingValues(horizontal = Gap.lg, vertical = 12.dp), content = content,
        )
        BButtonVariant.Secondary -> OutlinedButton(
            onClick = onClick, enabled = on, modifier = m, shape = shape,
            border = BorderStroke(1.dp, p.border),
            colors = ButtonDefaults.outlinedButtonColors(containerColor = p.surface, contentColor = p.text, disabledContentColor = p.textFaint),
            contentPadding = PaddingValues(horizontal = Gap.lg, vertical = 12.dp), content = content,
        )
        BButtonVariant.Ghost -> TextButton(
            onClick = onClick, enabled = on, modifier = m, shape = shape,
            colors = ButtonDefaults.textButtonColors(contentColor = p.accent), content = content,
        )
    }
}

@Composable
fun BChip(label: String, selected: Boolean, onClick: () -> Unit, icon: ImageVector? = null, color: Color? = null) {
    val p = Basalt.colors
    val tone = color ?: p.accent
    Row(
        Modifier
            .clip(RoundedCornerShape(Radii.pill))
            .background(if (selected) p.soft(tone) else p.surface)
            .border(1.dp, if (selected) tone.copy(alpha = 0.5f) else p.border, RoundedCornerShape(Radii.pill))
            .clickable(onClick = onClick)
            .padding(horizontal = Gap.md, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = if (selected) tone else p.textMuted, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)) }
        Text(label, style = BasaltType.label, color = if (selected) tone else p.text)
    }
}

@Composable
fun BBadge(label: String, color: Color? = null) {
    val p = Basalt.colors
    val c = color ?: p.accent
    Text(
        label,
        style = BasaltType.caption.copy(fontSize = 11.5.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
        color = c,
        modifier = Modifier.clip(RoundedCornerShape(Radii.pill)).background(p.soft(c)).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
fun BStatTile(label: String, value: String, modifier: Modifier = Modifier, icon: ImageVector? = null, color: Color? = null, hint: String? = null) {
    val p = Basalt.colors
    BCard(modifier = modifier, padding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) { Icon(icon, null, tint = color ?: p.accent, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)) }
            Text(label, style = BasaltType.label, color = p.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(6.dp))
        Text(value, style = BasaltType.title.copy(fontSize = 22.sp), color = p.text, maxLines = 1)
        if (hint != null) Text(hint, style = BasaltType.caption, color = p.textFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun BEmptyState(icon: ImageVector, title: String, message: String? = null, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    val p = Basalt.colors
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Gap.xxl, vertical = Gap.xxxl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(56.dp).clip(CircleShape).background(p.fill), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = p.textMuted, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(Gap.lg))
        Text(title, style = BasaltType.heading, color = p.text, textAlign = TextAlign.Center)
        if (message != null) {
            Spacer(Modifier.height(6.dp))
            Text(message, style = BasaltType.body.copy(fontSize = 14.sp), color = p.textMuted, textAlign = TextAlign.Center)
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(Gap.lg))
            BButton(actionLabel, onAction)
        }
    }
}

@Composable
fun BProgressBar(value: Float, color: Color? = null, height: Dp = 6.dp) {
    val p = Basalt.colors
    Box(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(height)).background(p.fill)) {
        Box(Modifier.fillMaxWidth(value.coerceIn(0f, 1f)).height(height).background(color ?: p.accent))
    }
}

@Composable
fun BSearchField(value: String, onChange: (String) -> Unit, hint: String = "Search", modifier: Modifier = Modifier) {
    val p = Basalt.colors
    TextField(
        value = value,
        onValueChange = onChange,
        placeholder = { Text(hint, style = BasaltType.body, color = p.textFaint) },
        leadingIcon = { Icon(Icons.Rounded.Search, null, tint = p.textMuted) },
        singleLine = true,
        textStyle = BasaltType.body,
        shape = RoundedCornerShape(Radii.md),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(),
        colors = basaltFieldColors(),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
fun basaltFieldColors() = Basalt.colors.let { p ->
    TextFieldDefaults.colors(
        focusedContainerColor = p.fill,
        unfocusedContainerColor = p.fill,
        disabledContainerColor = p.fill,
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
        disabledIndicatorColor = Color.Transparent,
        cursorColor = p.accent,
        focusedTextColor = p.text,
        unfocusedTextColor = p.text,
        focusedLabelColor = p.accent,
        unfocusedLabelColor = p.textMuted,
    )
}

data class BNavItem(val label: String, val icon: ImageVector, val selectedIcon: ImageVector = icon, val badge: Int = 0)

/**
 * Bottom navigation in the style chosen under Appearance → Navigation bar: labels (docked),
 * icons only (docked) or floating (a rounded bar lifted off the bottom edge).
 */
@Composable
fun BNavBar(items: List<BNavItem>, index: Int, onSelect: (Int) -> Unit) {
    val p = Basalt.colors
    val style = BasaltLook.effective.nav
    val floating = style == NavStyle.Floating
    val bar: @Composable () -> Unit = {
        NavigationBar(
            containerColor = if (floating) p.surfaceRaised else p.surface,
            tonalElevation = 0.dp,
            windowInsets = if (floating) WindowInsets(0, 0, 0, 0) else NavigationBarDefaults.windowInsets,
        ) {
            items.forEachIndexed { i, item ->
                NavigationBarItem(
                    selected = i == index,
                    onClick = { onSelect(i) },
                    icon = {
                        Box {
                            Icon(if (i == index) item.selectedIcon else item.icon, contentDescription = if (style == NavStyle.Icons) item.label else null)
                            if (item.badge > 0) {
                                Box(Modifier.align(Alignment.TopEnd).size(8.dp).clip(CircleShape).background(p.accent))
                            }
                        }
                    },
                    label = if (style == NavStyle.Icons) null else ({ Text(item.label, style = BasaltType.label.copy(fontSize = 12.sp)) }),
                    alwaysShowLabel = style != NavStyle.Icons,
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = p.accent,
                        selectedTextColor = p.text,
                        indicatorColor = p.accentSoft,
                        unselectedIconColor = p.textMuted,
                        unselectedTextColor = p.textMuted,
                    ),
                )
            }
        }
    }
    if (!floating) {
        Column {
            BDivider()
            bar()
        }
        return
    }
    val shape = RoundedCornerShape(BasaltLook.radius(26f).dp)
    Box(
        Modifier
            .fillMaxWidth()
            .background(p.bg)
            .navigationBarsPadding()
            .padding(start = Gap.lg, end = Gap.lg, top = Gap.xs, bottom = Gap.sm),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .shadow(12.dp, shape, ambientColor = Color.Black.copy(alpha = 0.3f), spotColor = Color.Black.copy(alpha = if (p.isDark) 0.6f else 0.2f))
                .clip(shape)
                .border(1.dp, p.text.copy(alpha = 0.06f), shape),
        ) { bar() }
    }
}

data class BOnboardingPage(val icon: ImageVector, val title: String, val body: String)

/** Short first-run introduction with Skip and a final Get started. */
@Composable
fun BOnboarding(pages: List<BOnboardingPage>, onDone: () -> Unit, hero: (@Composable (Int) -> Unit)? = null) {
    val p = Basalt.colors
    var index by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    val page = pages[index]
    val last = index == pages.lastIndex
    Column(Modifier.fillMaxSize().background(p.bg).padding(horizontal = Gap.xl, vertical = Gap.lg)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (!last) TextButton(onClick = onDone) { Text("Skip", style = BasaltType.bodyStrong, color = p.textMuted) }
            else Spacer(Modifier.height(48.dp))
        }
        Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            if (hero != null) hero(index) else {
                Box(Modifier.size(88.dp).clip(RoundedCornerShape(24.dp)).background(p.accentSoft), contentAlignment = Alignment.Center) {
                    Icon(page.icon, null, tint = p.accent, modifier = Modifier.size(42.dp))
                }
            }
            Spacer(Modifier.height(Gap.xxl))
            Text(page.title, style = BasaltType.display, color = p.text, textAlign = TextAlign.Center)
            Spacer(Modifier.height(Gap.md))
            Text(page.body, style = BasaltType.body, color = p.textMuted, textAlign = TextAlign.Center)
        }
        Row(Modifier.fillMaxWidth().padding(bottom = Gap.lg), horizontalArrangement = Arrangement.Center) {
            pages.indices.forEach { i ->
                Box(
                    Modifier.padding(3.dp).height(6.dp).width(if (i == index) 18.dp else 6.dp)
                        .clip(RoundedCornerShape(3.dp)).background(if (i == index) p.accent else p.border),
                )
            }
        }
        BButton(
            label = if (last) "Get started" else "Next",
            onClick = { if (last) onDone() else index++ },
            expand = true,
        )
        Spacer(Modifier.height(Gap.sm))
    }
}

