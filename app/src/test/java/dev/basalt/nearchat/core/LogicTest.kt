package dev.basalt.nearchat.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {
    @Test fun haversineDistance() {
        // London -> Paris and Karachi -> Lahore, reference values from the haversine formula (R = 6371 km).
        assertEquals(343_556.0, Geo.distance(51.5074, -0.1278, 48.8566, 2.3522), 5.0)
        assertEquals(1_032_999.0, Geo.distance(24.8607, 67.0011, 31.5204, 74.3587), 10.0)
        // One degree of longitude on the equator.
        assertEquals(111_195.0, Geo.distance(0.0, 0.0, 0.0, 1.0), 1.0)
        assertEquals(0.0, Geo.distance(10.0, 10.0, 10.0, 10.0), 0.001)
    }

    @Test fun initialBearing() {
        assertEquals(148.12, Geo.bearing(51.5074, -0.1278, 48.8566, 2.3522), 0.05)
        assertEquals(42.55, Geo.bearing(24.8607, 67.0011, 31.5204, 74.3587), 0.05)
        assertEquals(90.0, Geo.bearing(0.0, 0.0, 0.0, 1.0), 0.001)
        assertEquals(0.0, Geo.bearing(0.0, 0.0, 1.0, 0.0), 0.001)
        assertEquals(180.0, Geo.bearing(1.0, 0.0, 0.0, 0.0), 0.001)
        assertEquals(270.0, Geo.bearing(0.0, 1.0, 0.0, 0.0), 0.001)
    }

    @Test fun arrowAndLabels() {
        assertEquals(350.0, Geo.relative(10.0, 20.0), 0.001)
        assertEquals(90.0, Geo.relative(180.0, 90.0), 0.001)
        assertEquals("SE", Geo.compass(148.1))
        assertEquals("N", Geo.compass(359.0))
        assertEquals("45 m", Geo.distanceLabel(44.0))
        assertEquals("3.4 km", Geo.distanceLabel(3_440.0))
        assertEquals("344 km", Geo.distanceLabel(343_556.0))
        assertEquals("2 min ago", Geo.ageLabel(125_000))
    }

    @Test fun sosIsRateLimitedToOnePerMinute() {
        val limit = RateLimiter(Sos.MIN_INTERVAL_MS)
        assertTrue(limit.tryAcquire(1_000))
        assertFalse(limit.tryAcquire(30_000))
        assertEquals(31_000L, limit.waitMs(30_000))
        assertFalse(limit.tryAcquire(60_999))
        assertTrue(limit.tryAcquire(61_000))
        assertEquals(10, Sos.TTL)
    }

    @Test fun editsOnlyFromTheSameSenderWithinFifteenMinutes() {
        val t = 1_000_000L
        assertTrue(MessageOps.acceptChange("alice", t, "alice", t + 5 * 60_000))
        assertFalse("another sender", MessageOps.acceptChange("alice", t, "mallory", t + 60_000))
        assertFalse("too late", MessageOps.acceptChange("alice", t, "alice", t + 20 * 60_000))
        assertFalse("no original sender", MessageOps.acceptChange("", t, "", t))
        assertTrue(MessageOps.canEditOwn(t, t + 14 * 60_000))
        assertFalse(MessageOps.canEditOwn(t, t + 16 * 60_000))
    }

    @Test fun reactions() {
        var r = Reactions.apply(null, "a", "👍")
        r = Reactions.apply(r, "b", "👍")
        r = Reactions.apply(r, "c", "❤️")
        assertEquals(listOf("👍" to 2, "❤️" to 1), Reactions.summary(r))
        r = Reactions.apply(r, "a", "❤️") // change
        assertEquals(listOf("👍" to 1, "❤️" to 2), Reactions.summary(r))
        r = Reactions.apply(r, "b", "") // remove
        assertEquals(listOf("❤️" to 2), Reactions.summary(r))
        assertEquals("❤️", Reactions.mine(r, "a"))
        assertNull(Reactions.mine(r, "b"))
        assertEquals(Reactions.summary(r), Reactions.summary(Reactions.apply(r, "x", "🍕"))) // not in the picker
    }

    @Test fun receiptsOffMeansNeitherSendNorSee() {
        val ids = listOf("m1", "m2")
        assertEquals(ids, Receipts.shouldSend(true, true, ids))
        assertTrue(Receipts.shouldSend(false, true, ids).isEmpty())
        assertTrue(Receipts.shouldSend(true, false, ids).isEmpty())
        assertTrue(Receipts.shouldApply(true, true))
        assertFalse(Receipts.shouldApply(false, true))
        assertFalse(Receipts.shouldApply(true, false))
    }

    @Test fun hopCount() {
        assertEquals(1, hopsFor(6, 6))
        assertEquals(3, hopsFor(6, 4))
        assertEquals(1, hopsFor(6, 9))
    }
}
