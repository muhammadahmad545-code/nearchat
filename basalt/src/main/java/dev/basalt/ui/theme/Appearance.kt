package dev.basalt.ui.theme

import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------------------------
// Colour helpers: the same rules as @basalt/core and basalt-flutter, so every app picks the same
// shades for the same choice.
// ---------------------------------------------------------------------------------------------

object ColorMath {
    private fun channel(c: Float): Double = if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

    fun luminance(c: Color): Double = 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)

    /** WCAG 2 contrast ratio between two opaque colours, 1 to 21. */
    fun contrast(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    fun toHsl(c: Color): FloatArray {
        val r = c.red; val g = c.green; val b = c.blue
        val mx = maxOf(r, g, b); val mn = minOf(r, g, b)
        val l = (mx + mn) / 2f
        if (mx == mn) return floatArrayOf(0f, 0f, l)
        val d = mx - mn
        val s = if (l > 0.5f) d / (2f - mx - mn) else d / (mx + mn)
        var h = when (mx) {
            r -> (g - b) / d + (if (g < b) 6f else 0f)
            g -> (b - r) / d + 2f
            else -> (r - g) / d + 4f
        }
        h *= 60f
        return floatArrayOf(h, s, l)
    }

    fun fromHsl(h: Float, s: Float, l: Float): Color {
        if (s == 0f) return Color(l, l, l)
        val q = if (l < 0.5f) l * (1 + s) else l + s - l * s
        val p = 2 * l - q
        fun ch(t0: Float): Float {
            var t = t0
            if (t < 0) t += 1
            if (t > 1) t -= 1
            return when {
                t < 1f / 6 -> p + (q - p) * 6 * t
                t < 1f / 2 -> q
                t < 2f / 3 -> p + (q - p) * (2f / 3 - t) * 6
                else -> p
            }
        }
        val hue = (((h % 360) + 360) % 360) / 360f
        return Color(ch(hue + 1f / 3).coerceIn(0f, 1f), ch(hue).coerceIn(0f, 1f), ch(hue - 1f / 3).coerceIn(0f, 1f))
    }

    /** Moves a colour's lightness (keeping its hue) until it reaches [ratio] against [background]. */
    fun ensureContrast(color: Color, background: Color, ratio: Double): Color {
        if (contrast(color, background) >= ratio) return color
        val (h, s, l) = toHsl(color).let { Triple(it[0], it[1], it[2]) }
        val darkBg = luminance(background) < 0.2
        var best = color
        for (i in 1..50) {
            val nl = if (darkBg) l + (1 - l) * i / 50f else l - l * i / 50f
            best = fromHsl(h, s, nl.coerceIn(0f, 1f))
            if (contrast(best, background) >= ratio) return best
        }
        return best
    }

    /** The more legible of near-black and white on top of [fill]. */
    fun onColor(fill: Color): Color {
        val dark = Color(0xFF0C0D10)
        return if (contrast(fill, dark) >= contrast(fill, Color.White)) dark else Color.White
    }

    fun toHex(c: Color): String = String.format("#%06X", c.toArgb() and 0xFFFFFF)

    fun parseHex(input: String): Color? {
        var s = input.trim().removePrefix("#")
        if (s.length == 3 && s.all { it.isLetterOrDigit() }) s = s.map { "$it$it" }.joinToString("")
        if (s.length != 6) return null
        val v = s.toLongOrNull(16) ?: return null
        return Color(0xFF000000 or v)
    }

    fun accentFrom(c: Color) = BasaltAccent(
        dark = ensureContrast(c, Color(0xFF15171B), 4.5),
        light = ensureContrast(c, Color.White, 4.5),
    )
}

// ---------------------------------------------------------------------------------------------
// The appearance model
// ---------------------------------------------------------------------------------------------

enum class SurfaceTone(val label: String) { Neutral("Neutral"), Warm("Warm"), Cool("Cool"), Tinted("Tinted"), Midnight("Pure black") }
enum class FontChoice(val label: String, val detail: String) {
    Inter("Inter", "Neutral and very readable. The default."),
    Manrope("Manrope", "Rounded and friendly, modern geometric shapes."),
    Grotesk("Space Grotesk", "Technical character with distinctive letters."),
    Serif("Lora", "A calm serif for a softer, editorial feel."),
    System("System", "Your phone’s own font."),
}
enum class Density(val label: String, val scale: Float) { Compact("Compact", 0.8f), Comfortable("Comfortable", 1f), Spacious("Spacious", 1.2f) }
enum class Corners(val label: String, val scale: Float) { Sharp("Sharp", 0.4f), Soft("Soft", 1f), Round("Round", 1.6f) }
enum class NavStyle(val label: String) { Labels("Labels"), Icons("Icons only"), Floating("Floating") }
enum class MotionPref(val label: String) { System("System"), Full("Full"), Reduced("Reduced") }
enum class Depth(val label: String) { Flat("Flat"), Soft("Soft"), Glass("Glass") }

data class AccentPreset(val id: String, val label: String, val accent: BasaltAccent)

val AccentPresets = listOf(
    AccentPreset("indigo", "Indigo", BasaltAccent(Color(0xFF818CF8), Color(0xFF4F46E5))),
    AccentPreset("blue", "Blue", BasaltAccent(Color(0xFF60A5FA), Color(0xFF1D4ED8))),
    AccentPreset("sky", "Sky", BasaltAccent(Color(0xFF38BDF8), Color(0xFF0369A1))),
    AccentPreset("teal", "Teal", BasaltAccent(Color(0xFF2DD4BF), Color(0xFF0F766E))),
    AccentPreset("emerald", "Emerald", BasaltAccent(Color(0xFF34D399), Color(0xFF047857))),
    AccentPreset("lime", "Lime", BasaltAccent(Color(0xFFA3E635), Color(0xFF4D7C0F))),
    AccentPreset("amber", "Amber", BasaltAccent(Color(0xFFFBBF24), Color(0xFFB45309))),
    AccentPreset("orange", "Orange", BasaltAccent(Color(0xFFFB923C), Color(0xFFC2410C))),
    AccentPreset("rose", "Rose", BasaltAccent(Color(0xFFFB7185), Color(0xFFBE123C))),
    AccentPreset("pink", "Pink", BasaltAccent(Color(0xFFF472B6), Color(0xFFBE185D))),
    AccentPreset("violet", "Violet", BasaltAccent(Color(0xFFA78BFA), Color(0xFF6D28D9))),
    AccentPreset("graphite", "Graphite", BasaltAccent(Color(0xFFCBD5E1), Color(0xFF334155))),
)

val TextScales = listOf(0.9f, 1f, 1.1f, 1.2f, 1.3f)

data class Appearance(
    /** "app", a preset id, or "#RRGGBB". */
    val accent: String = "app",
    val tone: SurfaceTone = SurfaceTone.Neutral,
    val font: FontChoice = FontChoice.Inter,
    val textScale: Float = 1f,
    val boldText: Boolean = false,
    val density: Density = Density.Comfortable,
    val corners: Corners = Corners.Soft,
    val nav: NavStyle = NavStyle.Labels,
    val motion: MotionPref = MotionPref.System,
    val depth: Depth = Depth.Soft,
) {
    fun resolveAccent(app: BasaltAccent): BasaltAccent {
        if (accent == "app") return app
        AccentPresets.firstOrNull { it.id == accent }?.let { return it.accent }
        return ColorMath.parseHex(accent)?.let { ColorMath.accentFrom(it) } ?: app
    }

    fun toJson(): String = JSONObject()
        .put("accent", accent).put("tone", tone.name).put("font", font.name).put("textScale", textScale.toDouble())
        .put("boldText", boldText).put("density", density.name).put("corners", corners.name)
        .put("nav", nav.name).put("motion", motion.name).put("depth", depth.name)
        .toString()

    companion object {
        val Default = Appearance()

        private inline fun <reified T : Enum<T>> pick(name: String?, fallback: T): T =
            enumValues<T>().firstOrNull { it.name == name } ?: fallback

        fun fromJson(raw: String?): Appearance = try {
            if (raw == null) Default else JSONObject(raw).let { j ->
                val scale = j.optDouble("textScale", 1.0).toFloat()
                Appearance(
                    accent = j.optString("accent", "app").ifBlank { "app" },
                    tone = pick(j.optString("tone"), SurfaceTone.Neutral),
                    font = pick(j.optString("font"), FontChoice.Inter),
                    textScale = TextScales.firstOrNull { kotlin.math.abs(it - scale) < 0.01f } ?: 1f,
                    boldText = j.optBoolean("boldText", false),
                    density = pick(j.optString("density"), Density.Comfortable),
                    corners = pick(j.optString("corners"), Corners.Soft),
                    nav = pick(j.optString("nav"), NavStyle.Labels),
                    motion = pick(j.optString("motion"), MotionPref.System),
                    depth = pick(j.optString("depth"), Depth.Soft),
                )
            }
        } catch (e: Exception) {
            Default
        }
    }
}

/**
 * The current appearance, held in Compose state so every screen that reads a token (colours,
 * Gap, Radii, BasaltType) redraws as soon as it changes. Saved per device in SharedPreferences.
 */
object BasaltLook {
    private const val PREFS = "basalt_appearance"
    private const val KEY = "appearance"

    var appearance by mutableStateOf(Appearance.Default)
        private set

    /** A draft shown app-wide while the Appearance screen is open; null otherwise. */
    var preview by mutableStateOf<Appearance?>(null)

    /** What the app draws with right now: the draft while previewing, else the saved appearance. */
    val effective: Appearance
        get() = preview ?: appearance

    /** Android's "Remove animations" setting, read at load. */
    var systemReduceMotion by mutableStateOf(false)
        private set

    val reduceMotion: Boolean
        get() = when (effective.motion) {
            MotionPref.Reduced -> true
            MotionPref.Full -> false
            MotionPref.System -> systemReduceMotion
        }

    private var context: Context? = null

    fun load(context: Context) {
        this.context = context.applicationContext
        appearance = Appearance.fromJson(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))
        systemReduceMotion = try {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        } catch (e: Exception) {
            false
        }
    }

    fun set(value: Appearance) {
        appearance = value
        context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putString(KEY, value.toJson())?.apply()
    }

    fun gap(base: Float): Float = (base * effective.density.scale).roundToInt().toFloat()
    fun radius(base: Float): Float = if (base >= 999f) base else (base * effective.corners.scale).roundToInt().toFloat()
}
