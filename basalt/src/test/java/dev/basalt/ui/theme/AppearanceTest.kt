package dev.basalt.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceTest {
    private val app = BasaltAccent(Color(0xFF34D399), Color(0xFF047857))

    @Test
    fun everyAccentOnEveryBackgroundIsReadable() {
        val accents = AccentPresets.map { it.accent } + app + listOf(Color(0xFFFFFF00), Color(0xFF0000FF), Color.White, Color.Black).map { ColorMath.accentFrom(it) }
        for (a in accents) for (tone in SurfaceTone.entries) for (dark in listOf(true, false)) {
            val p = BasaltPalette.build(dark, a, tone)
            val where = "$dark/$tone/${ColorMath.toHex(a.dark)}"
            assertTrue("text $where", ColorMath.contrast(p.text, p.surface) >= 7)
            assertTrue("muted $where", ColorMath.contrast(p.textMuted, p.surface) >= 4.5)
            assertTrue("accent $where", ColorMath.contrast(p.accent, p.surface) >= 3)
            assertTrue("on accent $where", ColorMath.contrast(p.onAccent, p.accent) >= 4.5)
        }
    }

    @Test
    fun appearanceRoundTripsAndFallsBack() {
        val a = Appearance(accent = "teal", font = FontChoice.Manrope, nav = NavStyle.Floating, textScale = 1.2f, depth = Depth.Glass, boldText = true)
        assertEquals(a, Appearance.fromJson(a.toJson()))
        assertEquals(Appearance.Default, Appearance.fromJson("""{"tone":"purple","textScale":7,"font":"Comic"}"""))
        assertEquals(Appearance.Default, Appearance.fromJson("not json"))
        assertEquals(app, Appearance(accent = "mystery").resolveAccent(app))
        assertNotEquals(app, Appearance(accent = "#123456").resolveAccent(app))
        assertEquals("#123456", ColorMath.toHex(ColorMath.parseHex("123456")!!))
    }
}
