package dev.basalt.nearchat.core

import dev.basalt.nearchat.data.Chat
import dev.basalt.nearchat.data.Contact
import dev.basalt.nearchat.data.Message
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Everything a Nearchat backup carries. */
data class BackupData(
    val exportedAt: Long,
    val appVersion: String,
    /** X25519 private key followed by the Ed25519 seed (64 bytes), or null if there was no identity. */
    val identity: ByteArray?,
    val profile: Profile?,
    val readReceipts: Boolean,
    val batterySaver: Boolean,
    val stayReachable: Boolean,
    val theme: Int,
    val contacts: List<Contact>,
    val chats: List<Chat>,
    /** Messages; `filePath` holds the media entry name ("media/<name>") instead of a phone path. */
    val messages: List<Message>,
)

/**
 * The Nearchat backup file. A zip that streams, so a long history never has to fit in memory:
 *
 *   backup.json       plain header: format, version, KDF salt and iterations
 *   data.enc          the chats, contacts, messages, profile and identity keys
 *   media/<name>.enc  photos, files and voice notes
 *
 * A password is required because the file holds private keys and private chats. Each entry is sealed
 * with AES-256-GCM (random IV) under a PBKDF2-SHA256 key, so a wrong password or a damaged file fails
 * on data.enc before anything on the phone changes.
 */
object BackupFormat {
    const val FORMAT = "nearchat-backup"
    const val VERSION = 1
    const val MIN_PASSWORD = 8
    private const val ITERATIONS = 210_000
    private const val HEADER = "backup.json"
    private const val DATA = "data.enc"
    const val MEDIA = "media/"
    private const val MAX_ENTRY = 64L * 1024 * 1024
    private val CHECK = "nearchat-backup-password-check".toByteArray()
    private val SAFE_MEDIA = Regex("^[A-Za-z0-9._-]{1,120}$")

    class WrongPassword : Exception("That password is not right for this backup.")
    class Invalid(message: String) : Exception(message)

    private fun b64(b: ByteArray) = Base64.getEncoder().encodeToString(b)
    private fun unb64(s: String) = Base64.getDecoder().decode(s)

    private fun key(password: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        try {
            return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    private class Sealer(private val key: SecretKeySpec) {
        private val random = SecureRandom()
        fun seal(plain: ByteArray): ByteArray {
            val iv = ByteArray(12).also(random::nextBytes)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            return iv + c.doFinal(plain)
        }
        fun open(sealed: ByteArray): ByteArray {
            if (sealed.size < 28) throw Invalid("This backup file is damaged.")
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, sealed, 0, 12))
            return c.doFinal(sealed, 12, sealed.size - 12)
        }
    }

    /** A media file name that is safe to create inside the app's media folder. */
    fun safeMediaName(name: String): String? = name.takeIf { SAFE_MEDIA.matches(it) && it != "." && it != ".." }

    /**
     * Writes the backup. `media` yields (entry name, bytes) lazily, one file at a time.
     * Returns how many media files were written.
     */
    fun write(out: OutputStream, password: String, data: BackupData, media: Sequence<Pair<String, ByteArray>>, iterations: Int = ITERATIONS): Int {
        require(password.length >= MIN_PASSWORD) { "Use a password of at least $MIN_PASSWORD characters." }
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        val sealer = Sealer(key(password, salt, iterations))
        val header = JSONObject().put("format", FORMAT).put("version", VERSION).put("encrypted", true)
            .put("kdf", "PBKDF2WithHmacSHA256").put("iterations", iterations).put("salt", b64(salt))
            // Lets a reader tell a wrong password apart from a damaged file.
            .put("check", b64(sealer.seal(CHECK)))
        var count = 0
        ZipOutputStream(out).use { zip ->
            fun put(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            put(HEADER, header.toString().toByteArray())
            put(DATA, sealer.seal(toJson(data).toString().toByteArray()))
            for ((name, bytes) in media) {
                val safe = safeMediaName(name) ?: continue
                put("$MEDIA$safe.enc", sealer.seal(bytes))
                count++
            }
        }
        return count
    }

    private fun readEntry(zip: ZipInputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = zip.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > MAX_ENTRY) throw Invalid("This backup file is damaged.")
        }
        return out.toByteArray()
    }

    /**
     * Reads a backup. `onMedia` is called for each media file after the data checked out; pass null
     * to only inspect. Throws WrongPassword or Invalid before calling onMedia.
     */
    fun read(input: InputStream, password: String, onMedia: ((String, ByteArray) -> Unit)? = null): BackupData = try {
        readZip(input, password, onMedia)
    } catch (e: java.io.IOException) {
        throw Invalid("This backup file is damaged or incomplete.")
    }

    private fun readZip(input: InputStream, password: String, onMedia: ((String, ByteArray) -> Unit)?): BackupData {
        ZipInputStream(input).use { zip ->
            val first = try { zip.nextEntry } catch (_: Exception) { null }
            if (first == null || first.name != HEADER) throw Invalid("This is not a Nearchat backup file.")
            val header = try { JSONObject(String(readEntry(zip))) } catch (_: Exception) { throw Invalid("This is not a Nearchat backup file.") }
            if (header.optString("format") != FORMAT) throw Invalid("This is not a Nearchat backup file.")
            if (header.optInt("version", 0) > VERSION) throw Invalid("This backup was made by a newer Nearchat. Update the app, then try again.")
            val salt = try { unb64(header.getString("salt")) } catch (_: Exception) { throw Invalid("This backup file is damaged.") }
            val sealer = Sealer(key(password, salt, header.optInt("iterations", ITERATIONS)))
            header.optString("check").takeIf { it.isNotEmpty() }?.let { check ->
                val opened = try { sealer.open(unb64(check)) } catch (_: AEADBadTagException) { throw WrongPassword() } catch (_: IllegalArgumentException) { throw Invalid("This backup file is damaged.") }
                if (!opened.contentEquals(CHECK)) throw WrongPassword()
            }
            val second = try { zip.nextEntry } catch (_: Exception) { null }
            if (second == null || second.name != DATA) throw Invalid("This backup file is damaged.")
            val plain = try {
                sealer.open(readEntry(zip))
            } catch (_: AEADBadTagException) {
                // The password was checked above, so a failing seal here means the file was changed.
                throw Invalid("This backup file is damaged.")
            }
            val data = try { fromJson(JSONObject(String(plain))) } catch (e: Invalid) { throw e } catch (_: Exception) { throw Invalid("This backup file is damaged.") }
            if (onMedia == null) return data
            while (true) {
                val e = try { zip.nextEntry } catch (_: Exception) { throw Invalid("This backup file is damaged.") } ?: break
                if (e.isDirectory || !e.name.startsWith(MEDIA) || !e.name.endsWith(".enc")) continue
                val name = safeMediaName(e.name.removePrefix(MEDIA).removeSuffix(".enc")) ?: continue
                val bytes = try { sealer.open(readEntry(zip)) } catch (_: AEADBadTagException) { throw Invalid("This backup file is damaged.") }
                onMedia(name, bytes)
            }
            return data
        }
    }

    // ---- JSON --------------------------------------------------------------------------------

    private fun JSONObject.str(k: String): String? = if (has(k) && !isNull(k)) optString(k) else null
    private fun JSONObject.lng(k: String): Long? = if (has(k) && !isNull(k)) optLong(k) else null
    private fun JSONObject.int(k: String): Int? = if (has(k) && !isNull(k)) optInt(k) else null
    private fun JSONObject.dbl(k: String): Double? = if (has(k) && !isNull(k)) optDouble(k).takeIf { !it.isNaN() } else null

    fun toJson(d: BackupData): JSONObject {
        val o = JSONObject().put("format", FORMAT).put("version", VERSION).put("exportedAt", d.exportedAt).put("appVersion", d.appVersion)
        d.identity?.let { o.put("identity", b64(it)) }
        d.profile?.let { o.put("profile", JSONObject().put("name", it.name).put("color", it.color).put("emoji", it.emoji)) }
        o.put("settings", JSONObject().put("readReceipts", d.readReceipts).put("batterySaver", d.batterySaver).put("stayReachable", d.stayReachable).put("theme", d.theme))
        o.put("contacts", JSONArray().apply {
            d.contacts.forEach { c ->
                put(JSONObject().put("hash", c.hash).put("name", c.name).put("xPub", c.xPub).put("edPub", c.edPub).put("verified", c.verified)
                    .put("color", c.color).put("emoji", c.emoji).put("addedAt", c.addedAt)
                    .put("blocked", c.blocked).put("nickname", c.nickname ?: JSONObject.NULL))
            }
        })
        o.put("chats", JSONArray().apply {
            d.chats.forEach { c ->
                put(JSONObject().put("id", c.id).put("type", c.type).put("title", c.title).put("groupKey", c.groupKey ?: JSONObject.NULL)
                    .put("members", c.members ?: JSONObject.NULL).put("disappearSeconds", c.disappearSeconds).put("lastAt", c.lastAt).put("lastPreview", c.lastPreview)
                    .put("pinned", c.pinned).put("muted", c.muted))
            }
        })
        o.put("messages", JSONArray().apply {
            d.messages.forEach { m ->
                put(JSONObject().put("id", m.id).put("chatId", m.chatId).put("senderHash", m.senderHash).put("senderName", m.senderName)
                    .put("outgoing", m.outgoing).put("kind", m.kind).put("body", m.body).put("createdAt", m.createdAt).put("status", m.status)
                    .put("media", m.filePath ?: JSONObject.NULL).put("fileName", m.fileName ?: JSONObject.NULL).put("fileSize", m.fileSize)
                    .put("mime", m.mime ?: JSONObject.NULL).put("expiresAt", m.expiresAt ?: JSONObject.NULL).put("replyTo", m.replyTo ?: JSONObject.NULL)
                    .put("replyPreview", m.replyPreview ?: JSONObject.NULL).put("reactions", m.reactions ?: JSONObject.NULL).put("edited", m.edited)
                    .put("deleted", m.deleted).put("deliveredAt", m.deliveredAt ?: JSONObject.NULL).put("seenAt", m.seenAt ?: JSONObject.NULL)
                    .put("hops", m.hops ?: JSONObject.NULL).put("lat", m.lat ?: JSONObject.NULL).put("lon", m.lon ?: JSONObject.NULL)
                    .put("extra", m.extra ?: JSONObject.NULL).put("reported", m.reported))
            }
        })
        return o
    }

    /** Parses backup data, dropping malformed rows rather than failing the whole restore. */
    fun fromJson(o: JSONObject): BackupData {
        if (o.optString("format") != FORMAT) throw Invalid("This is not a Nearchat backup file.")
        val identity = o.str("identity")?.let { runCatching { unb64(it) }.getOrNull() }?.takeIf { it.size == 64 }
        val profile = o.optJSONObject("profile")?.let { p ->
            p.str("name")?.trim()?.takeIf { it.isNotEmpty() }?.let { Profile(it.take(40), p.optInt("color", 0).coerceIn(0, 31), p.optString("emoji", "")) }
        }
        val s = o.optJSONObject("settings") ?: JSONObject()
        val contacts = (o.optJSONArray("contacts") ?: JSONArray()).let { a ->
            (0 until a.length()).mapNotNull { i ->
                val c = a.optJSONObject(i) ?: return@mapNotNull null
                val hash = c.str("hash")?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val x = c.str("xPub") ?: return@mapNotNull null
                val e = c.str("edPub") ?: return@mapNotNull null
                Contact(
                    hash, c.optString("name", "").ifEmpty { "Contact" }, x, e, c.optBoolean("verified", false), c.optInt("color", 0), c.optString("emoji", ""), c.optLong("addedAt", 0),
                    blocked = c.optBoolean("blocked", false), nickname = c.str("nickname")?.trim()?.take(40)?.ifEmpty { null },
                )
            }.distinctBy { it.hash }
        }
        val chats = (o.optJSONArray("chats") ?: JSONArray()).let { a ->
            (0 until a.length()).mapNotNull { i ->
                val c = a.optJSONObject(i) ?: return@mapNotNull null
                val id = c.str("id")?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val type = c.optInt("type", -1).takeIf { it in 0..2 } ?: return@mapNotNull null
                Chat(
                    id, type, c.optString("title", ""), c.str("groupKey"), c.str("members"), c.optLong("disappearSeconds", 0), c.optLong("lastAt", 0), c.optString("lastPreview", ""), 0,
                    pinned = c.optBoolean("pinned", false), muted = c.optBoolean("muted", false),
                )
            }.distinctBy { it.id }
        }
        val chatIds = chats.map { it.id }.toSet()
        val messages = (o.optJSONArray("messages") ?: JSONArray()).let { a ->
            (0 until a.length()).mapNotNull { i ->
                val m = a.optJSONObject(i) ?: return@mapNotNull null
                val id = m.str("id")?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val chatId = m.str("chatId")?.takeIf { it in chatIds } ?: return@mapNotNull null
                val createdAt = m.lng("createdAt")?.takeIf { it > 0 } ?: return@mapNotNull null
                Message(
                    id = id, chatId = chatId, senderHash = m.optString("senderHash", ""), senderName = m.optString("senderName", ""),
                    outgoing = m.optBoolean("outgoing", false), kind = m.optInt("kind", 0), body = m.optString("body", ""),
                    createdAt = createdAt, status = m.optInt("status", 0),
                    filePath = m.str("media")?.takeIf { it.startsWith(MEDIA) && safeMediaName(it.removePrefix(MEDIA)) != null },
                    fileName = m.str("fileName"), fileSize = m.optLong("fileSize", 0), mime = m.str("mime"), expiresAt = m.lng("expiresAt"),
                    replyTo = m.str("replyTo"), replyPreview = m.str("replyPreview"), reactions = m.str("reactions"),
                    edited = m.optBoolean("edited", false), deleted = m.optBoolean("deleted", false), deliveredAt = m.lng("deliveredAt"),
                    seenAt = m.lng("seenAt"), hops = m.int("hops"), lat = m.dbl("lat"), lon = m.dbl("lon"), extra = m.str("extra"),
                    reported = m.optBoolean("reported", true),
                )
            }.distinctBy { it.id }
        }
        return BackupData(
            exportedAt = o.optLong("exportedAt", 0), appVersion = o.optString("appVersion", ""), identity = identity, profile = profile,
            readReceipts = s.optBoolean("readReceipts", true), batterySaver = s.optBoolean("batterySaver", false),
            stayReachable = s.optBoolean("stayReachable", true), theme = s.optInt("theme", 0).coerceIn(0, 2),
            contacts = contacts, chats = chats, messages = messages,
        )
    }

    // ---- merge -------------------------------------------------------------------------------

    data class Plan(
        val contacts: List<Contact>,
        val chats: List<Chat>,
        val messages: List<Message>,
        val skippedMessages: Int,
        /** True when this phone takes over the backed-up identity (it has no chats or contacts of its own). */
        val takeIdentity: Boolean,
    )

    /**
     * What a restore adds. Contacts, chats and messages already on this phone (same key) are kept as
     * they are, so restoring twice adds nothing. Messages that already expired are left out. The
     * backed-up identity is taken only by a phone that has no contacts or private chats yet.
     */
    fun plan(d: BackupData, contactHashes: Set<String>, chatIds: Set<String>, messageIds: Set<String>, phoneHasOwnChats: Boolean, now: Long): Plan {
        val messages = d.messages.filter { it.id !in messageIds && (it.expiresAt == null || it.expiresAt > now) }
        return Plan(
            contacts = d.contacts.filter { it.hash !in contactHashes },
            chats = d.chats.filter { it.id !in chatIds },
            messages = messages,
            skippedMessages = d.messages.size - messages.size,
            takeIdentity = d.identity != null && !phoneHasOwnChats,
        )
    }

    fun fileName(now: java.util.Calendar = java.util.Calendar.getInstance()): String =
        "nearchat-backup-%04d-%02d-%02d.zip".format(now.get(java.util.Calendar.YEAR), now.get(java.util.Calendar.MONTH) + 1, now.get(java.util.Calendar.DAY_OF_MONTH))
}
