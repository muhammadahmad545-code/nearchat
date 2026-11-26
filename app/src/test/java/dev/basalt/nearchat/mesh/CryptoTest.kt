package dev.basalt.nearchat.mesh

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CryptoTest {
    @Test fun directRoundTrip() {
        val bob = Identity.generate()
        val aad = "header".toByteArray()
        val sealed = Crypto.sealDirect(bob.xPub, "hi bob".toByteArray(), aad)
        assertArrayEquals("hi bob".toByteArray(), Crypto.openDirect(bob.xPriv, sealed, aad))
        // Fresh ephemeral key each time: the same text never looks the same twice.
        assertFalse(sealed.contentEquals(Crypto.sealDirect(bob.xPub, "hi bob".toByteArray(), aad)))
    }

    @Test fun wrongKeyOrHeaderFails() {
        val bob = Identity.generate()
        val eve = Identity.generate()
        val sealed = Crypto.sealDirect(bob.xPub, "hi".toByteArray(), byteArrayOf(1))
        assertNull(Crypto.openDirect(eve.xPriv, sealed, byteArrayOf(1)))
        assertNull(Crypto.openDirect(bob.xPriv, sealed, byteArrayOf(2)))
    }

    @Test fun groupKeyRoundTrip() {
        val key = Crypto.random(32)
        val sealed = Crypto.aesSeal(key, "team".toByteArray(), byteArrayOf())
        assertArrayEquals("team".toByteArray(), Crypto.aesOpen(key, sealed, byteArrayOf()))
        assertNull(Crypto.aesOpen(Crypto.random(32), sealed, byteArrayOf()))
    }

    @Test fun signatures() {
        val a = Identity.generate()
        val sig = a.sign("data".toByteArray())
        assertTrue(Crypto.verify(a.edPub, sig, "data".toByteArray()))
        assertFalse(Crypto.verify(a.edPub, sig, "date".toByteArray()))
        assertFalse(Crypto.verify(Identity.generate().edPub, sig, "data".toByteArray()))
    }

    @Test fun identityIsStableFromItsPrivateKeys() {
        val a = Identity.generate()
        val again = Identity(a.xPriv.copyOf(), a.edSeed.copyOf())
        assertEquals(a.hash, again.hash)
        assertArrayEquals(a.edPub, again.edPub)
        assertEquals(32, a.hash.length)
        val fp = Crypto.fingerprint(a.xPub, a.edPub)
        assertTrue(fp, Regex("^[0-9A-F]{4}( [0-9A-F]{4}){4}$").matches(fp))
    }

    @Test fun hexRoundTrip() {
        val b = Crypto.random(20)
        assertArrayEquals(b, Hex.decode(Hex.encode(b)))
    }
}
