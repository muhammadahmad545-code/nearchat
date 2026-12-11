package dev.basalt.nearchat.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class DatesTest {
    private fun at(y: Int, m: Int, d: Int, h: Int = 12) = Calendar.getInstance().apply { set(y, m - 1, d, h, 0, 0) }.timeInMillis

    @Test fun dayDividers() {
        val now = at(2026, 12, 11, 10)
        assertEquals("Today", Dates.dayLabel(at(2026, 12, 11, 1), now))
        assertEquals("Yesterday", Dates.dayLabel(at(2026, 12, 10, 23), now))
        assertEquals("Monday, 7 December", Dates.dayLabel(at(2026, 12, 7), now))
        assertEquals("2 November", Dates.dayLabel(at(2026, 11, 2), now))
        assertEquals("30 December 2025", Dates.dayLabel(at(2025, 12, 30), now))
        // Just after midnight, a message from 23:59 is yesterday, not today.
        assertEquals("Yesterday", Dates.dayLabel(at(2026, 12, 10, 23), at(2026, 12, 11, 0)))
    }

    @Test fun urduWithAnEnglishNameReadsRightToLeft() {
        assertTrue(Dates.isMostlyRtl("Ahmad آپ کل جم آئیں گے؟"))
        assertTrue(Dates.isMostlyRtl("السلام علیکم"))
        assertFalse(Dates.isMostlyRtl("Hello, are you coming? آپ"))
        assertFalse(Dates.isMostlyRtl("12:30"))
    }
}
