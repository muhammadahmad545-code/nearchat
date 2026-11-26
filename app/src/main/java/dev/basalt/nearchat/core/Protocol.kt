package dev.basalt.nearchat.core

import dev.basalt.nearchat.mesh.Crypto
import org.json.JSONObject
import java.util.Base64

/** Application payloads carried inside envelopes (JSON). Field names are short to save airtime. */
object Protocol {
    const val TEXT = "text"
    const val FILE_OFFER = "offer"
    const val CHUNK = "chunk"
    const val REQUEST = "req"
    const val ACCEPT = "acc"
    const val GROUP_INVITE = "ginv"
    const val CALL = "call"
    const val PUBLIC = "pub"
    const val REACT = "react"
    const val EDIT = "edit"
    const val DELETE = "del"
    const val SEEN = "seen"
    const val LOCATION = "loc"
    const val SOS = "sos"
    const val PTT = "ptt"

    /** Mesh file transfers are split into chunks that fit one radio frame. */
    const val CHUNK_SIZE = 16 * 1024
    const val MAX_MESH_FILE = 5L * 1024 * 1024
    const val MAX_DIRECT_FILE = 25L * 1024 * 1024

    private val b64e = Base64.getEncoder()
    private val b64d = Base64.getDecoder()
    fun b64(b: ByteArray): String = b64e.encodeToString(b)
    fun unb64(s: String): ByteArray = b64d.decode(s)

    fun obj(type: String, vararg pairs: Pair<String, Any?>): ByteArray {
        val o = JSONObject().put("t", type)
        for ((k, v) in pairs) if (v != null) o.put(k, v)
        return o.toString().toByteArray()
    }

    fun parse(bytes: ByteArray): JSONObject? = try {
        JSONObject(String(bytes))
    } catch (_: Exception) {
        null
    }
}

/** What a QR code carries: name, both public keys and a short fingerprint to cross-check. */
data class QrCard(val name: String, val xPub: ByteArray, val edPub: ByteArray, val fingerprint: String) {
    val hash: String get() = Crypto.keyHash(xPub, edPub)

    fun encode(): String = JSONObject()
        .put("app", "nearchat")
        .put("v", 1)
        .put("n", name)
        .put("x", Protocol.b64(xPub))
        .put("e", Protocol.b64(edPub))
        .put("f", fingerprint)
        .toString()

    companion object {
        /** Parse and check a scanned code. Returns null if it is not a valid Nearchat card. */
        fun decode(text: String): QrCard? = try {
            val o = JSONObject(text)
            if (o.optString("app") != "nearchat") null else {
                val x = Protocol.unb64(o.getString("x"))
                val e = Protocol.unb64(o.getString("e"))
                val f = o.getString("f")
                val name = o.getString("n").trim().take(40)
                if (x.size != 32 || e.size != 32 || name.isEmpty() || Crypto.fingerprint(x, e) != f) null
                else QrCard(name, x, e, f)
            }
        } catch (_: Exception) {
            null
        }
    }
}

/** Collects the chunks of one file sent through the mesh. Pure, so it is unit tested. */
class ChunkAssembler(private val maxBytes: Long = Protocol.MAX_MESH_FILE) {
    private class Partial(val count: Int, val parts: Array<ByteArray?>, var have: Int = 0, var bytes: Long = 0, val startedAt: Long)

    private val files = HashMap<String, Partial>()

    /** Add one chunk. Returns the whole file when the last missing chunk arrives. */
    @Synchronized
    fun add(fileId: String, index: Int, count: Int, data: ByteArray, now: Long = System.currentTimeMillis()): ByteArray? {
        if (count <= 0 || index !in 0 until count || count > maxBytes / Protocol.CHUNK_SIZE + 1) return null
        val p = files.getOrPut(fileId) { Partial(count, arrayOfNulls(count), startedAt = now) }
        if (p.count != count || p.parts[index] != null) return null
        if (p.bytes + data.size > maxBytes) {
            files.remove(fileId)
            return null
        }
        p.parts[index] = data
        p.have++
        p.bytes += data.size
        if (p.have < count) return null
        files.remove(fileId)
        val out = ByteArray(p.bytes.toInt())
        var pos = 0
        for (part in p.parts) {
            part!!.copyInto(out, pos)
            pos += part.size
        }
        return out
    }

    @Synchronized
    fun progress(fileId: String): Float = files[fileId]?.let { it.have.toFloat() / it.count } ?: 0f

    /** Forget transfers that stalled (their chunks expired from the mesh). */
    @Synchronized
    fun prune(now: Long, maxAgeMs: Long = 48L * 3600_000) {
        files.entries.removeAll { it.value.startedAt + maxAgeMs < now }
    }
}
