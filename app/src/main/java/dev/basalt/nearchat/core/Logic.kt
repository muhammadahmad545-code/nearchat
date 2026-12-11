package dev.basalt.nearchat.core

import org.json.JSONObject
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Pure helpers for the 1.1 features, kept free of Android so they are unit tested. */
object Geo {
    private const val R = 6_371_000.0

    /** Great-circle distance in metres (haversine). */
    fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dp = Math.toRadians(lat2 - lat1)
        val dl = Math.toRadians(lon2 - lon1)
        val a = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
        return 2 * R * atan2(sqrt(a), sqrt(1 - a))
    }

    /** Initial bearing from point 1 to point 2, degrees clockwise from true north (0..360). */
    fun bearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dl = Math.toRadians(lon2 - lon1)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return (Math.toDegrees(atan2(y, x)) + 360) % 360
    }

    /** Arrow rotation on screen: target bearing minus where the phone points. */
    fun relative(bearing: Double, heading: Double): Double = ((bearing - heading) % 360 + 360) % 360

    fun distanceLabel(m: Double): String = when {
        m < 1000 -> "${(m / 5).roundToInt() * 5} m"
        m < 10_000 -> String.format(java.util.Locale.US, "%.1f km", m / 1000)
        else -> "${(m / 1000).roundToInt()} km"
    }

    fun compass(bearing: Double): String = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")[(((bearing + 22.5) % 360) / 45).toInt()]

    fun ageLabel(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return when {
            s < 60 -> "${s}s ago"
            s < 3600 -> "${s / 60} min ago"
            else -> "${s / 3600} h ago"
        }
    }
}

/** Allows one action per [intervalMs]. */
class RateLimiter(private val intervalMs: Long) {
    private var last = Long.MIN_VALUE / 2

    @Synchronized
    fun tryAcquire(now: Long): Boolean {
        if (now - last < intervalMs) return false
        last = now
        return true
    }

    @Synchronized
    fun waitMs(now: Long): Long = (last + intervalMs - now).coerceAtLeast(0)
}

object Sos {
    /** SOS travels further than chat: up to 10 hops. */
    const val TTL = 10
    const val MIN_INTERVAL_MS = 60_000L
    const val GPS_TIMEOUT_MS = 20_000L
}

/** Rules for editing and deleting a message after it was sent. */
object MessageOps {
    const val EDIT_WINDOW_MS = 15 * 60_000L

    /** Clock skew tolerated between phones. */
    private const val SKEW_MS = 2 * 60_000L

    /** May the author still change it from their own phone? */
    fun canEditOwn(createdAt: Long, now: Long) = now - createdAt <= EDIT_WINDOW_MS

    /**
     * Apply an incoming edit/delete only when it is signed by the same sender as the original and
     * was made within the edit window (by the editor's own clock, with some skew allowed).
     */
    fun acceptChange(originalSender: String, originalCreatedAt: Long, changeSender: String, changeCreatedAt: Long): Boolean =
        originalSender.isNotEmpty() && originalSender == changeSender &&
            changeCreatedAt - originalCreatedAt in -SKEW_MS..(EDIT_WINDOW_MS + SKEW_MS)

    const val DELETED_TEXT = "Message deleted"
}

/** Reactions stored as a JSON object: sender key hash -> emoji. */
object Reactions {
    val EMOJIS = listOf("👍", "❤️", "😂", "😮", "😢", "🙏")

    fun apply(json: String?, sender: String, emoji: String): String {
        val o = try { JSONObject(json ?: "{}") } catch (_: Exception) { JSONObject() }
        if (emoji.isEmpty() || emoji !in EMOJIS) o.remove(sender) else o.put(sender, emoji)
        return o.toString()
    }

    fun mine(json: String?, me: String): String? = try {
        JSONObject(json ?: "{}").optString(me).ifEmpty { null }
    } catch (_: Exception) {
        null
    }

    /** Emoji with counts, in the fixed picker order. */
    fun summary(json: String?): List<Pair<String, Int>> {
        val o = try { JSONObject(json ?: "{}") } catch (_: Exception) { return emptyList() }
        val counts = HashMap<String, Int>()
        o.keys().forEach { k -> o.optString(k).takeIf { it in EMOJIS }?.let { counts[it] = (counts[it] ?: 0) + 1 } }
        return EMOJIS.mapNotNull { e -> counts[e]?.let { e to it } }
    }
}

/** Read receipts are mutual: with them off you neither send nor see "Seen". */
object Receipts {
    fun shouldSend(enabled: Boolean, isDirectChat: Boolean, unreported: List<String>): List<String> =
        if (enabled && isDirectChat) unreported else emptyList()

    fun shouldApply(enabled: Boolean, isDirectChat: Boolean): Boolean = enabled && isDirectChat
}

/** Hops a message took: the sender's starting ttl minus what was left, plus one. */
fun hopsFor(startTtl: Int, ttlLeft: Int): Int = (startTtl - ttlLeft + 1).coerceAtLeast(1)

/** Dates and text direction for chats. Pure, so they are unit tested. */
object Dates {
    fun dayKey(ms: Long): Int {
        val c = java.util.Calendar.getInstance().apply { timeInMillis = ms }
        return c.get(java.util.Calendar.YEAR) * 1000 + c.get(java.util.Calendar.DAY_OF_YEAR)
    }

    /** "Today", "Yesterday", "Monday, 8 December", "8 December" or "8 December 2025". */
    fun dayLabel(ms: Long, now: Long = System.currentTimeMillis()): String {
        val yesterday = java.util.Calendar.getInstance().apply { timeInMillis = now; add(java.util.Calendar.DAY_OF_YEAR, -1) }.timeInMillis
        return when (dayKey(ms)) {
            dayKey(now) -> "Today"
            dayKey(yesterday) -> "Yesterday"
            else -> {
                val c = java.util.Calendar.getInstance().apply { timeInMillis = ms }
                val n = java.util.Calendar.getInstance().apply { timeInMillis = now }
                val pattern = when {
                    now - ms < 6L * 86_400_000 -> "EEEE, d MMMM"
                    c.get(java.util.Calendar.YEAR) == n.get(java.util.Calendar.YEAR) -> "d MMMM"
                    else -> "d MMMM yyyy"
                }
                java.text.SimpleDateFormat(pattern, java.util.Locale.ENGLISH).format(java.util.Date(ms))
            }
        }
    }

    /** True when most letters are Urdu or Arabic, so the message reads right to left even if it starts with an English name. */
    fun isMostlyRtl(text: String): Boolean {
        var rtl = 0
        var ltr = 0
        for (ch in text) {
            when (Character.getDirectionality(ch)) {
                Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> rtl++
                Character.DIRECTIONALITY_LEFT_TO_RIGHT -> ltr++
            }
        }
        return rtl > ltr
    }
}
