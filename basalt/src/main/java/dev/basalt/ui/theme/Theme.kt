package dev.basalt.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.basalt.ui.R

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
        fun build(dark: Boolean, accent: BasaltAccent): BasaltPalette = if (dark) {
            BasaltPalette(
                isDark = true,
                bg = Color(0xFF0C0D10),
                surface = Color(0xFF15171B),
                surfaceRaised = Color(0xFF1B1E23),
                fill = Color(0xFF1F2228),
                border = Color(0xFF262A31),
                text = Color(0xFFECEDEF),
                textMuted = Color(0xFF9EA4AE),
                textFaint = Color(0xFF6A707B),
                accent = accent.dark,
                accentSoft = accent.dark.copy(alpha = 0.13f),
                onAccent = accent.onAccentDark,
                success = Color(0xFF4ADE80),
                warning = Color(0xFFFBBF24),
                danger = Color(0xFFF87171),
                dangerSoft = Color(0xFFF87171).copy(alpha = 0.13f),
                overlay = Color.Black.copy(alpha = 0.6f),
            )
        } else {
            BasaltPalette(
                isDark = false,
                bg = Color(0xFFF6F7F9),
                surface = Color(0xFFFFFFFF),
                surfaceRaised = Color(0xFFFFFFFF),
                fill = Color(0xFFF0F1F4),
                border = Color(0xFFE3E5E9),
                text = Color(0xFF111318),
                textMuted = Color(0xFF5A606C),
                textFaint = Color(0xFF8B919C),
                accent = accent.light,
                accentSoft = accent.light.copy(alpha = 0.09f),
                onAccent = Color.White,
                success = Color(0xFF15803D),
                warning = Color(0xFFB45309),
                danger = Color(0xFFDC2626),
                dangerSoft = Color(0xFFDC2626).copy(alpha = 0.08f),
                overlay = Color(0xFF111318).copy(alpha = 0.45f),
            )
        }
    }
}

/** Spacing scale shared with the other Basalt apps. */
object Gap {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    val xxxl = 48.dp
}

object Radii {
    val sm = 8.dp
    val md = 10.dp
    val lg = 14.dp
    val xl = 16.dp
    val pill = 999.dp
}

val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

/** Type scale (Inter is bundled, nothing is fetched at runtime). Styles carry no colour. */
object BasaltType {
    private fun s(size: Float, line: Float, weight: FontWeight, spacing: Float = 0f) = TextStyle(
        fontFamily = Inter,
        fontSize = size.sp,
        lineHeight = line.sp,
        fontWeight = weight,
        letterSpacing = if (spacing == 0f) 0.sp else (spacing / size).em,
    )

    val hero = s(30f, 36f, FontWeight.Bold, -0.6f)
    val display = s(26f, 32f, FontWeight.Bold, -0.5f)
    val title = s(20f, 26f, FontWeight.SemiBold, -0.3f)
    val heading = s(16f, 22f, FontWeight.SemiBold, -0.1f)
    val body = s(15f, 22f, FontWeight.Normal)
    val bodyStrong = s(15f, 22f, FontWeight.Medium)
    val label = s(13f, 18f, FontWeight.Medium)
    val caption = s(12.5f, 17f, FontWeight.Normal)
    val overline = s(11f, 14f, FontWeight.SemiBold, 0.8f)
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

/** Material 3 theme in the Basalt style. */
@Composable
fun BasaltTheme(accent: BasaltAccent, mode: ThemeMode = ThemeMode.System, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val palette = BasaltPalette.build(dark, accent)
    CompositionLocalProvider(LocalBasalt provides palette) {
        MaterialTheme(
            colorScheme = scheme(palette),
            typography = typography(),
            shapes = Shapes(
                extraSmall = RoundedCornerShape(Radii.sm),
                small = RoundedCornerShape(Radii.md),
                medium = RoundedCornerShape(Radii.lg),
                large = RoundedCornerShape(Radii.xl),
                extraLarge = RoundedCornerShape(20.dp),
            ),
            content = content,
        )
    }
}
