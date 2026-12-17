package dev.basalt.ui.theme

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.basalt.ui.R
import android.graphics.Color as AndroidColor

/** One accent per app; everything else is the shared calm neutrals of the Basalt suite. */
@Immutable
data class BasaltAccent(val dark: Color, val light: Color, val onAccentDark: Color = Color(0xFF0C0D10)) {
    companion object {
        val Teal = BasaltAccent(Color(0xFF2DD4BF), Color(0xFF0F766E))
        val Indigo = BasaltAccent(Color(0xFF818CF8), Color(0xFF4F46E5))
        val Emerald = BasaltAccent(Color(0xFF34D399), Color(0xFF047857))
        val Amber = BasaltAccent(Color(0xFFFBBF24), Color(0xFFB45309))
        val Rose = BasaltAccent(Color(0xFFFB7185), Color(0xFFE11D48))
        val Sky = BasaltAccent(Color(0xFF38BDF8), Color(0xFF0369A1))
    }
}

/** Resolved colours for one brightness. Read it with `Basalt.colors`. */
@Immutable
data class BasaltPalette(
    val isDark: Boolean,
    val bg: Color,
    val surface: Color,
    val surfaceRaised: Color,
    val fill: Color,
    val border: Color,
    val text: Color,
    val textMuted: Color,
    val textFaint: Color,
    val accent: Color,
    val accentSoft: Color,
    val onAccent: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val dangerSoft: Color,
    val overlay: Color,
) {
    /** A soft tint of any colour, for icon tiles and badges. */
    fun soft(c: Color): Color = c.copy(alpha = if (isDark) 0.14f else 0.10f)

    companion object {
        private fun c(vararg v: Long) = v.map { Color(it) }

        /** bg, surface, surfaceRaised, fill, border for a background tone. */
        private fun surfaces(dark: Boolean, tone: SurfaceTone, accent: Color): List<Color> {
            val neutral = if (dark) c(0xFF0C0D10, 0xFF15171B, 0xFF1B1E23, 0xFF1F2228, 0xFF262A31) else c(0xFFF6F7F9, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFF0F1F4, 0xFFE3E5E9)
            return when (tone) {
                SurfaceTone.Neutral -> neutral
                SurfaceTone.Warm -> if (dark) c(0xFF100E0C, 0xFF1A1714, 0xFF201C18, 0xFF25201B, 0xFF2E2822) else c(0xFFF8F6F2, 0xFFFFFEFB, 0xFFFFFFFF, 0xFFF2EEE7, 0xFFE6E0D6)
                SurfaceTone.Cool -> if (dark) c(0xFF0A0E14, 0xFF121821, 0xFF172029, 0xFF1B2430, 0xFF233040) else c(0xFFF3F6FA, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFECF1F7, 0xFFDCE4EE)
                SurfaceTone.Midnight -> if (dark) c(0xFF000000, 0xFF0E0F11, 0xFF141518, 0xFF18191C, 0xFF222428) else neutral
                SurfaceTone.Tinted -> {
                    val t = if (dark) 0.06f else 0.035f
                    val k = listOf(t, t * 0.8f, t, t * 1.4f, t * 2f)
                    neutral.mapIndexed { i, col -> androidx.compose.ui.graphics.lerp(col, accent, k[i]) }
                }
            }
        }

        fun build(dark: Boolean, accent: BasaltAccent, tone: SurfaceTone = SurfaceTone.Neutral): BasaltPalette {
            val raw = if (dark) accent.dark else accent.light
            val s = surfaces(dark, tone, raw)
            // Hand-picked accents are already tuned; this only nudges a custom colour that would be hard to read.
            val a = ColorMath.ensureContrast(raw, s[1], 3.0)
            return if (dark) {
                BasaltPalette(
                    isDark = true,
                    bg = s[0], surface = s[1], surfaceRaised = s[2], fill = s[3], border = s[4],
                    text = Color(0xFFECEDEF),
                    textMuted = Color(0xFF9EA4AE),
                    textFaint = Color(0xFF6A707B),
                    accent = a,
                    accentSoft = a.copy(alpha = 0.13f),
                    onAccent = if (ColorMath.contrast(accent.onAccentDark, a) >= 4.5) accent.onAccentDark else ColorMath.onColor(a),
                    success = Color(0xFF4ADE80),
                    warning = Color(0xFFFBBF24),
                    danger = Color(0xFFF87171),
                    dangerSoft = Color(0xFFF87171).copy(alpha = 0.13f),
                    overlay = Color.Black.copy(alpha = 0.6f),
                )
            } else {
                BasaltPalette(
                    isDark = false,
                    bg = s[0], surface = s[1], surfaceRaised = s[2], fill = s[3], border = s[4],
                    text = Color(0xFF111318),
                    textMuted = Color(0xFF5A606C),
                    textFaint = Color(0xFF7D838E),
                    accent = a,
                    accentSoft = a.copy(alpha = 0.09f),
                    onAccent = ColorMath.onColor(a),
                    success = Color(0xFF15803D),
                    warning = Color(0xFFB45309),
                    danger = Color(0xFFDC2626),
                    dangerSoft = Color(0xFFDC2626).copy(alpha = 0.08f),
                    overlay = Color(0xFF111318).copy(alpha = 0.45f),
                )
            }
        }
    }
}

/** Spacing scale shared with the other Basalt apps, times the Density setting. */
object Gap {
    val xs get() = BasaltLook.gap(4f).dp
    val sm get() = BasaltLook.gap(8f).dp
    val md get() = BasaltLook.gap(12f).dp
    val lg get() = BasaltLook.gap(16f).dp
    val xl get() = BasaltLook.gap(24f).dp
    val xxl get() = BasaltLook.gap(32f).dp
    val xxxl get() = BasaltLook.gap(48f).dp
}

/** Corner radii, times the Corners setting. */
object Radii {
    val sm get() = BasaltLook.radius(8f).dp
    val md get() = BasaltLook.radius(10f).dp
    val lg get() = BasaltLook.radius(14f).dp
    val xl get() = BasaltLook.radius(16f).dp
    val pill = 999.dp
}

val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)
val Manrope = FontFamily(
    Font(R.font.manrope_regular, FontWeight.Normal),
    Font(R.font.manrope_medium, FontWeight.Medium),
    Font(R.font.manrope_semibold, FontWeight.SemiBold),
    Font(R.font.manrope_bold, FontWeight.Bold),
)
val SpaceGrotesk = FontFamily(
    Font(R.font.space_grotesk_regular, FontWeight.Normal),
    Font(R.font.space_grotesk_medium, FontWeight.Medium),
    Font(R.font.space_grotesk_semibold, FontWeight.SemiBold),
    Font(R.font.space_grotesk_bold, FontWeight.Bold),
)
val Lora = FontFamily(
    Font(R.font.lora_regular, FontWeight.Normal),
    Font(R.font.lora_medium, FontWeight.Medium),
    Font(R.font.lora_semibold, FontWeight.SemiBold),
    Font(R.font.lora_bold, FontWeight.Bold),
)

fun fontFamilyOf(choice: FontChoice): FontFamily = when (choice) {
    FontChoice.Inter -> Inter
    FontChoice.Manrope -> Manrope
    FontChoice.Grotesk -> SpaceGrotesk
    FontChoice.Serif -> Lora
    FontChoice.System -> FontFamily.SansSerif
}

/**
 * Type scale in the chosen font (all bundled, nothing is fetched at runtime). Styles carry no colour.
 * Bold text moves each weight one step heavier. Text size is applied through the font scale.
 */
object BasaltType {
    private fun heavier(w: FontWeight) = if (!BasaltLook.effective.boldText) w else when (w) {
        FontWeight.Normal -> FontWeight.Medium
        FontWeight.Medium -> FontWeight.SemiBold
        else -> FontWeight.Bold
    }

    private fun s(size: Float, line: Float, weight: FontWeight, spacing: Float = 0f) = TextStyle(
        fontFamily = fontFamilyOf(BasaltLook.effective.font),
        fontSize = size.sp,
        lineHeight = line.sp,
        fontWeight = heavier(weight),
        letterSpacing = if (spacing == 0f) 0.sp else (spacing / size).em,
    )

    val hero get() = s(30f, 36f, FontWeight.Bold, -0.6f)
    val display get() = s(26f, 32f, FontWeight.Bold, -0.5f)
    val title get() = s(20f, 26f, FontWeight.SemiBold, -0.3f)
    val heading get() = s(16f, 22f, FontWeight.SemiBold, -0.1f)
    val body get() = s(15f, 22f, FontWeight.Normal)
    val bodyStrong get() = s(15f, 22f, FontWeight.Medium)
    val label get() = s(13f, 18f, FontWeight.Medium)
    val caption get() = s(12.5f, 17f, FontWeight.Normal)
    val overline get() = s(11f, 14f, FontWeight.SemiBold, 0.8f)
}

val LocalBasalt = staticCompositionLocalOf { BasaltPalette.build(true, BasaltAccent.Emerald) }

object Basalt {
    val colors: BasaltPalette
        @Composable @ReadOnlyComposable get() = LocalBasalt.current
}

enum class ThemeMode { System, Light, Dark }

private fun scheme(p: BasaltPalette): ColorScheme {
    val base = if (p.isDark) androidx.compose.material3.darkColorScheme() else androidx.compose.material3.lightColorScheme()
    return base.copy(
        primary = p.accent,
        onPrimary = p.onAccent,
        primaryContainer = p.accentSoft,
        onPrimaryContainer = p.accent,
        secondary = p.accent,
        onSecondary = p.onAccent,
        secondaryContainer = p.accentSoft,
        onSecondaryContainer = p.text,
        tertiary = p.warning,
        background = p.bg,
        onBackground = p.text,
        surface = p.surface,
        onSurface = p.text,
        surfaceVariant = p.fill,
        onSurfaceVariant = p.textMuted,
        surfaceTint = Color.Transparent,
        surfaceContainerLowest = p.bg,
        surfaceContainerLow = p.surface,
        surfaceContainer = p.surface,
        surfaceContainerHigh = p.surfaceRaised,
        surfaceContainerHighest = p.fill,
        outline = p.border,
        outlineVariant = p.border,
        error = p.danger,
        onError = Color.White,
        errorContainer = p.dangerSoft,
        onErrorContainer = p.danger,
        scrim = p.overlay,
        inverseSurface = p.text,
        inverseOnSurface = p.bg,
    )
}

private fun typography(): Typography = Typography(
    displayLarge = BasaltType.hero,
    displayMedium = BasaltType.hero,
    displaySmall = BasaltType.display,
    headlineLarge = BasaltType.display,
    headlineMedium = BasaltType.display,
    headlineSmall = BasaltType.title,
    titleLarge = BasaltType.title,
    titleMedium = BasaltType.heading,
    titleSmall = BasaltType.bodyStrong,
    bodyLarge = BasaltType.body,
    bodyMedium = BasaltType.body,
    bodySmall = BasaltType.caption,
    labelLarge = BasaltType.bodyStrong.copy(fontWeight = FontWeight.SemiBold),
    labelMedium = BasaltType.label,
    labelSmall = BasaltType.overline,
)

/**
 * Material 3 theme in the Basalt style. Follows Settings → Appearance ([BasaltLook]): accent,
 * background tone, font, text size, bold text, density, corners. Call [BasaltLook.load] at start-up.
 */
@Composable
fun BasaltTheme(accent: BasaltAccent, mode: ThemeMode = ThemeMode.System, appearance: Appearance = BasaltLook.effective, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val palette = BasaltPalette.build(dark, appearance.resolveAccent(accent), appearance.tone)
    SystemBarIcons(dark)
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalBasalt provides palette,
        LocalAppAccent provides accent,
        LocalThemeDark provides dark,
        LocalDensity provides Density(density.density, density.fontScale * appearance.textScale),
    ) {
        MaterialTheme(
            colorScheme = scheme(palette),
            typography = typography(),
            shapes = Shapes(
                extraSmall = RoundedCornerShape(Radii.sm),
                small = RoundedCornerShape(Radii.md),
                medium = RoundedCornerShape(Radii.lg),
                large = RoundedCornerShape(Radii.xl),
                extraLarge = RoundedCornerShape(BasaltLook.radius(20f).dp),
            ),
            content = content,
        )
    }
}

/** The brightness of the enclosing [BasaltTheme], or null at the root. */
private val LocalThemeDark = staticCompositionLocalOf<Boolean?> { null }

/**
 * Keeps the clock, battery and navigation buttons readable: they follow the theme being drawn, which
 * may differ from the phone's own theme. A nested theme (the Appearance preview) puts the outer
 * theme's icons back when it leaves.
 */
@Composable
private fun SystemBarIcons(dark: Boolean) {
    val activity = LocalContext.current.findActivity() ?: return
    val outer = LocalThemeDark.current
    DisposableEffect(activity, dark, outer) {
        activity.drawBehindSystemBars(dark)
        onDispose { if (outer != null) activity.drawBehindSystemBars(outer) }
    }
}

private fun ComponentActivity.drawBehindSystemBars(dark: Boolean) = enableEdgeToEdge(
    statusBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT) { dark },
    navigationBarStyle = SystemBarStyle.auto(NAV_SCRIM_LIGHT, NAV_SCRIM_DARK) { dark },
)

private tailrec fun Context.findActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

// The same scrims enableEdgeToEdge() uses by default behind three-button navigation.
private val NAV_SCRIM_LIGHT = AndroidColor.argb(0xe6, 0xFF, 0xFF, 0xFF)
private val NAV_SCRIM_DARK = AndroidColor.argb(0x80, 0x1b, 0x1b, 0x1b)

/** The app's own accent, so the Appearance screen can offer it. */
val LocalAppAccent = staticCompositionLocalOf { BasaltAccent.Emerald }
