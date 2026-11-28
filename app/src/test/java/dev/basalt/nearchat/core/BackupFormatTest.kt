package dev.basalt.nearchat.core

import dev.basalt.nearchat.data.Chat
import dev.basalt.nearchat.data.Contact
import dev.basalt.nearchat.data.Message
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

class BackupFormatTest {
    private val now = 1_800_000_000_000L
    private val identity = ByteArray(64) { it.toByte() }

    private fun msg(id: String, chat: String, at: Long = now - 1000, media: String? = null, expires: Long? = null) =
        Message(id, chat, "h1", "Sara", false, 0, "hello $id", at, 3, filePath = media, fileName = media?.let { "photo.jpg" }, expiresAt = expires,
            replyTo = "x", reactions = "{\"h1\":\"👍\"}", hops = 2, lat = 24.8, lon = 67.0, extra = "{\"a\":1}")

    private fun data(messages: List<Message> = listOf(msg("m1", "h1"), msg("m2", "g1", media = "media/abc-photo.jpg"))) = BackupData(
        exportedAt = now, appVersion = "1.2.0", identity = identity, profile = Profile("Ava", 3, "🌿"),
        readReceipts = false, batterySaver = true, stayReachable = true, theme = 2,
        contacts = listOf(Contact("h1", "Sara", "eHB1Yg==", "ZWRwdWI=", verified = true, color = 1, emoji = "", addedAt = 5)),
        chats = listOf(Chat("h1", 0, "Sara"), Chat("g1", 1, "Trip", groupKey = "a2V5", members = "[]"), Chat("public", 2, "Nearby room")),
        messages = messages,
    )

    private fun pack(d: BackupData = data(), password: String = "correct horse", media: List<Pair<String, ByteArray>> = listOf("abc-photo.jpg" to byteArrayOf(1, 2, 3))): ByteArray {
        val out = ByteArrayOutputStream()
        BackupFormat.write(out, password, d, media.asSequence(), iterations = 1000)
        return out.toByteArray()
    }

    @Test fun roundTripKeepsEverything() {
        val bytes = pack()
        val got = mutableMapOf<String, ByteArray>()
        val d = BackupFormat.read(ByteArrayInputStream(bytes), "correct horse") { n, b -> got[n] = b }
        val original = data()
        assertArrayEquals(identity, d.identity)
        assertEquals(original.profile, d.profile)
        assertEquals(original.contacts, d.contacts)
        assertEquals(original.chats, d.chats)
        assertEquals(original.messages, d.messages)
        assertFalse(d.readReceipts)
        assertTrue(d.batterySaver)
        assertEquals(2, d.theme)
        assertArrayEquals(byteArrayOf(1, 2, 3), got["abc-photo.jpg"])
    }

    @Test fun nothingReadableWithoutThePassword() {
        val bytes = pack()
        val names = ZipInputStream(ByteArrayInputStream(bytes)).use { z -> generateSequence { z.nextEntry?.name }.toList() }
        assertEquals(listOf("backup.json", "data.enc", "media/abc-photo.jpg.enc"), names)
        val text = String(bytes, Charsets.ISO_8859_1)
        assertFalse(text.contains("hello m1"))
        assertFalse(text.contains("Sara"))
    }

    @Test fun wrongPasswordIsRefusedBeforeAnyMedia() {
        var called = false
        try {
            BackupFormat.read(ByteArrayInputStream(pack()), "wrong password") { _, _ -> called = true }
            fail("expected WrongPassword")
        } catch (_: BackupFormat.WrongPassword) {
        }
        assertFalse(called)
    }

    @Test fun shortPasswordsAreRefused() {
        try {
            pack(password = "short")
            fail("expected a refusal")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test fun damagedAndForeignFilesAreRefused() {
        val bytes = pack()
        val flipped = bytes.copyOf().also { b -> val i = String(b, Charsets.ISO_8859_1).indexOf("data.enc") + 60; b[i] = (b[i].toInt() xor 0x55).toByte() }
        for (bad in listOf("not a zip".toByteArray(), bytes.copyOf(bytes.size / 3), flipped)) {
            try {
                BackupFormat.read(ByteArrayInputStream(bad), "correct horse")
                fail("expected a refusal")
            } catch (_: BackupFormat.Invalid) {
            } catch (_: BackupFormat.WrongPassword) {
                fail("a damaged file must not look like a wrong password")
            }
        }
    }

    @Test fun malformedRowsAreDropped() {
        val o = BackupFormat.toJson(data())
        o.getJSONArray("messages").put(JSONObject().put("id", "orphan").put("chatId", "nowhere").put("createdAt", 5))
        o.getJSONArray("messages").put(JSONObject().put("id", "nodate").put("chatId", "h1"))
        o.getJSONArray("messages").put(JSONObject(o.getJSONArray("messages").getJSONObject(0).toString()).put("id", "m3").put("media", "media/../../shared_prefs/x"))
        o.getJSONArray("contacts").put(JSONObject().put("name", "no keys"))
        o.getJSONArray("chats").put(JSONObject().put("id", "weird").put("type", 9))
        o.put("identity", "dG9vIHNob3J0")
        val d = BackupFormat.fromJson(o)
        assertEquals(listOf("m1", "m2", "m3"), d.messages.map { it.id })
        assertNull("a media path that escapes the folder is dropped", d.messages[2].filePath)
        assertEquals(1, d.contacts.size)
        assertEquals(3, d.chats.size)
        assertNull(d.identity)
        assertNull(BackupFormat.safeMediaName("../x"))
        try {
            BackupFormat.fromJson(JSONObject().put("format", "notivault-backup"))
            fail("expected a refusal")
        } catch (_: BackupFormat.Invalid) {
        }
    }

    @Test fun restoringTwiceAddsNothing() {
        val d = data(listOf(msg("m1", "h1"), msg("m2", "g1"), msg("old", "h1", expires = now - 1)))
        val first = BackupFormat.plan(d, emptySet(), setOf("public"), emptySet(), phoneHasOwnChats = false, now = now)
        assertEquals(listOf("m1", "m2"), first.messages.map { it.id })
        assertEquals(listOf("h1", "g1"), first.chats.map { it.id })
        assertEquals(1, first.contacts.size)
        assertTrue(first.takeIdentity)
        val second = BackupFormat.plan(d, setOf("h1"), setOf("h1", "g1", "public"), setOf("m1", "m2"), phoneHasOwnChats = true, now = now)
        assertTrue(second.messages.isEmpty())
        assertTrue(second.chats.isEmpty())
        assertTrue(second.contacts.isEmpty())
        assertFalse("a phone with its own chats keeps its own identity", second.takeIdentity)
    }

    @Test fun fileNameCarriesTheDate() {
        val c = java.util.Calendar.getInstance().apply { set(2026, 10, 5) }
        assertEquals("nearchat-backup-2026-11-05.zip", BackupFormat.fileName(c))
    }
}
