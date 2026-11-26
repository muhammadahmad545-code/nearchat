package dev.basalt.nearchat.core

import dev.basalt.nearchat.mesh.Crypto
import dev.basalt.nearchat.mesh.Identity
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ProtocolTest {
    @Test fun qrCardRoundTripAndTamperCheck() {
        val id = Identity.generate()
        val card = QrCard("Ava", id.xPub, id.edPub, Crypto.fingerprint(id.xPub, id.edPub))
        val back = QrCard.decode(card.encode())
        assertNotNull(back)
        assertEquals("Ava", back!!.name)
        assertEquals(id.hash, back.hash)
        // A code whose keys do not match its fingerprint is rejected.
        val other = Identity.generate()
        val forged = QrCard("Ava", other.xPub, other.edPub, card.fingerprint).encode()
        assertNull(QrCard.decode(forged))
        assertNull(QrCard.decode("https://example.com"))
        assertNull(QrCard.decode("{\"app\":\"other\"}"))
    }

    @Test fun chunksReassembleInAnyOrder() {
        val data = Crypto.random(Protocol.CHUNK_SIZE * 3 + 100)
        val parts = data.toList().chunked(Protocol.CHUNK_SIZE).map { it.toByteArray() }
        val a = ChunkAssembler()
        assertNull(a.add("f", 2, 4, parts[2]))
        assertNull(a.add("f", 0, 4, parts[0]))
        assertNull(a.add("f", 0, 4, parts[0])) // duplicate ignored
        assertNull(a.add("f", 3, 4, parts[3]))
        assertEquals(0.75f, a.progress("f"))
        assertArrayEquals(data, a.add("f", 1, 4, parts[1]))
        assertEquals(0f, a.progress("f"))
    }

    @Test fun chunksRespectTheSizeCap() {
        val a = ChunkAssembler(maxBytes = 20_000)
        assertNull(a.add("big", 0, 1000, ByteArray(10)))
        assertNull(a.add("f", 0, 2, ByteArray(Protocol.CHUNK_SIZE)))
        assertNull(a.add("f", 1, 2, ByteArray(Protocol.CHUNK_SIZE)))
        assertEquals(0f, a.progress("f"))
    }

    @Test fun payloadJson() {
        val bytes = Protocol.obj(Protocol.TEXT, "b" to "hi", "skip" to null)
        val o = Protocol.parse(bytes)!!
        assertEquals("text", o.getString("t"))
        assertEquals("hi", o.getString("b"))
        assertEquals(false, o.has("skip"))
    }
}
