package dev.basalt.nearchat.mesh

import com.google.crypto.tink.subtle.Ed25519Sign
import com.google.crypto.tink.subtle.Ed25519Verify
import com.google.crypto.tink.subtle.Hkdf
import com.google.crypto.tink.subtle.X25519
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** A person's long-term identity: X25519 for key agreement, Ed25519 for signatures. */
class Identity(val xPriv: ByteArray, val edSeed: ByteArray) {
    val xPub: ByteArray = X25519.publicFromPrivate(xPriv)
    val edPub: ByteArray = Ed25519Sign.KeyPair.newKeyPairFromSeed(edSeed).publicKey
    val hash: String = Crypto.keyHash(xPub, edPub)
    private val signer = Ed25519Sign(edSeed)

    fun sign(data: ByteArray): ByteArray = signer.sign(data)

    companion object {
        fun generate(): Identity = Identity(X25519.generatePrivateKey(), Crypto.random(32))
    }
}

/**
 * Envelope cryptography. Direct messages use a fresh ephemeral X25519 key per message
 * (ECIES): HKDF-SHA256 over the shared secret gives an AES-256-GCM key, with the envelope
 * header as associated data. Group messages use the group's shared AES key. The sender signs
 * the header and body with Ed25519.
 */
object Crypto {
    private val rng = SecureRandom()
    private val INFO_DIRECT = "nearchat/v1/direct".toByteArray()

    fun random(n: Int): ByteArray = ByteArray(n).also { rng.nextBytes(it) }
    fun randomId(): String = Hex.encode(random(16))

    fun sha256(b: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(b)

    /** 16-byte identifier of a person, used as the mesh address. */
    fun keyHash(xPub: ByteArray, edPub: ByteArray): String = Hex.encode(sha256(xPub + edPub).copyOfRange(0, 16))

    /** Human-comparable fingerprint, e.g. "3F2A 91C0 7B44 0E19 A2D5". */
    fun fingerprint(xPub: ByteArray, edPub: ByteArray): String =
        Hex.encode(sha256(xPub + edPub).copyOfRange(0, 10)).uppercase().chunked(4).joinToString(" ")

    fun sealDirect(recipientXPub: ByteArray, plaintext: ByteArray, aad: ByteArray): ByteArray {
        val eph = X25519.generatePrivateKey()
        val ephPub = X25519.publicFromPrivate(eph)
        val shared = X25519.computeSharedSecret(eph, recipientXPub)
        val key = Hkdf.computeHkdf("HMACSHA256", shared, ephPub + recipientXPub, INFO_DIRECT, 32)
        return ephPub + aesSeal(key, plaintext, aad)
    }

    fun openDirect(myXPriv: ByteArray, sealed: ByteArray, aad: ByteArray): ByteArray? = try {
        val ephPub = sealed.copyOfRange(0, 32)
        val myPub = X25519.publicFromPrivate(myXPriv)
        val shared = X25519.computeSharedSecret(myXPriv, ephPub)
        val key = Hkdf.computeHkdf("HMACSHA256", shared, ephPub + myPub, INFO_DIRECT, 32)
        aesOpen(key, sealed.copyOfRange(32, sealed.size), aad)
    } catch (_: Exception) {
        null
    }

    fun aesSeal(key: ByteArray, plaintext: ByteArray, aad: ByteArray): ByteArray {
        val nonce = random(12)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        c.updateAAD(aad)
        return nonce + c.doFinal(plaintext)
    }

    fun aesOpen(key: ByteArray, sealed: ByteArray, aad: ByteArray): ByteArray? = try {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, sealed, 0, 12))
        c.updateAAD(aad)
        c.doFinal(sealed, 12, sealed.size - 12)
    } catch (_: Exception) {
        null
    }

    fun verify(edPub: ByteArray, sig: ByteArray, data: ByteArray): Boolean = try {
        Ed25519Verify(edPub).verify(sig, data)
        true
    } catch (_: Exception) {
        false
    }
}
