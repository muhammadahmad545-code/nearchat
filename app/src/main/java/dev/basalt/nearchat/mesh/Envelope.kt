package dev.basalt.nearchat.mesh

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

/**
 * The unit that travels through the mesh. Relays can read the header (id, kind, from/to key
 * hashes, ttl, createdAt, size) but not [body], which is end-to-end encrypted for direct and
 * group messages. The sender signs everything except [ttl], which relays decrement.
 *
 * Wire format (version 1): version, kind, id(16), from(16), to(16), ttl, createdAt(8),
 * bodyLen(4) + body, sig(64).
 */
class Envelope(
    val id: String,
    val kind: Int,
    val from: String,
    val to: String,
    val ttl: Int,
    val createdAt: Long,
    val body: ByteArray,
    val sig: ByteArray = ByteArray(0),
) {
    /** The authenticated part: everything except ttl and the signature. Also used as AEAD associated data (without the body). */
    fun header(): ByteArray = ByteArrayOutputStream().also { bos ->
        DataOutputStream(bos).apply {
            writeByte(VERSION)
            writeByte(kind)
            write(Hex.decode(id))
            write(Hex.decode(from))
            write(Hex.decode(to))
            writeLong(createdAt)
        }
    }.toByteArray()

    fun signedBytes(): ByteArray = header() + body

    fun withTtl(t: Int) = Envelope(id, kind, from, to, t, createdAt, body, sig)
    fun withSig(s: ByteArray) = Envelope(id, kind, from, to, ttl, createdAt, body, s)

    fun encode(): ByteArray = ByteArrayOutputStream(body.size + 140).also { bos ->
        DataOutputStream(bos).apply {
            writeByte(VERSION)
            writeByte(kind)
            write(Hex.decode(id))
            write(Hex.decode(from))
            write(Hex.decode(to))
            writeByte(ttl)
            writeLong(createdAt)
            writeInt(body.size)
            write(body)
            writeByte(sig.size)
            write(sig)
        }
    }.toByteArray()

    val size: Int get() = body.size + 128

    companion object {
        const val VERSION = 1
        const val KIND_DIRECT = 0
        const val KIND_ACK = 1
        const val KIND_PUBLIC = 2
        const val KIND_GROUP = 3
        const val DEFAULT_TTL = 6
        const val MAX_BODY = 30 * 1024
        val PUBLIC_TO: String = "0".repeat(32)

        fun decode(bytes: ByteArray): Envelope? = try {
            DataInputStream(ByteArrayInputStream(bytes)).run {
                if (readUnsignedByte() != VERSION) return null
                val kind = readUnsignedByte()
                val id = ByteArray(16).also { readFully(it) }
                val from = ByteArray(16).also { readFully(it) }
                val to = ByteArray(16).also { readFully(it) }
                val ttl = readUnsignedByte()
                val createdAt = readLong()
                val len = readInt()
                if (len < 0 || len > MAX_BODY) return null
                val body = ByteArray(len).also { readFully(it) }
                val sigLen = readUnsignedByte()
                val sig = ByteArray(sigLen).also { readFully(it) }
                Envelope(Hex.encode(id), kind, Hex.encode(from), Hex.encode(to), ttl, createdAt, body, sig)
            }
        } catch (_: Exception) {
            null
        }
    }
}

object Hex {
    private val digits = "0123456789abcdef".toCharArray()

    fun encode(b: ByteArray): String {
        val out = CharArray(b.size * 2)
        b.forEachIndexed { i, v ->
            out[i * 2] = digits[(v.toInt() shr 4) and 0xF]
            out[i * 2 + 1] = digits[v.toInt() and 0xF]
        }
        return String(out)
    }

    fun decode(s: String): ByteArray {
        require(s.length % 2 == 0) { "odd hex length" }
        return ByteArray(s.length / 2) { i -> ((Character.digit(s[i * 2], 16) shl 4) or Character.digit(s[i * 2 + 1], 16)).toByte() }
    }
}
