package dev.basalt.nearchat.core

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dev.basalt.nearchat.mesh.Identity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class Profile(val name: String, val color: Int, val emoji: String)

/** Small app settings in SharedPreferences, exposed as flows for Compose. */
object Prefs {
    private lateinit var sp: SharedPreferences

    val profile = MutableStateFlow<Profile?>(null)
    val stayReachable = MutableStateFlow(true)
    val appLock = MutableStateFlow(false)
    val theme = MutableStateFlow(0) // 0 system, 1 light, 2 dark
    val introDone = MutableStateFlow(false)
    val permissionsAsked = MutableStateFlow(false)
    val readReceipts = MutableStateFlow(true)
    val batterySaver = MutableStateFlow(false)
    val relayedTotal = MutableStateFlow(0L)
    val relayedToday = MutableStateFlow(0L)

    fun init(context: Context) {
        if (::sp.isInitialized) return
        sp = context.getSharedPreferences("nearchat", Context.MODE_PRIVATE)
        val name = sp.getString("name", null)
        profile.value = name?.let { Profile(it, sp.getInt("color", 0), sp.getString("emoji", "") ?: "") }
        stayReachable.value = sp.getBoolean("stayReachable", true)
        appLock.value = sp.getBoolean("appLock", false)
        theme.value = sp.getInt("theme", 0)
        introDone.value = sp.getBoolean("introDone", false)
        permissionsAsked.value = sp.getBoolean("permissionsAsked", false)
        readReceipts.value = sp.getBoolean("readReceipts", true)
        batterySaver.value = sp.getBoolean("batterySaver", false)
        relayedTotal.value = sp.getLong("relayedTotal", 0)
        relayedToday.value = if (sp.getLong("relayedDay", 0) == today()) sp.getLong("relayedToday", 0) else 0
    }

    private fun today(): Long = System.currentTimeMillis() / 86_400_000L

    /** Count one envelope carried for someone else (today and in total). */
    @Synchronized
    fun countRelay() {
        val day = today()
        val todayCount = if (sp.getLong("relayedDay", 0) == day) sp.getLong("relayedToday", 0) + 1 else 1
        val total = sp.getLong("relayedTotal", 0) + 1
        sp.edit().putLong("relayedDay", day).putLong("relayedToday", todayCount).putLong("relayedTotal", total).apply()
        relayedToday.value = todayCount
        relayedTotal.value = total
    }

    fun setReadReceipts(v: Boolean) { sp.edit().putBoolean("readReceipts", v).apply(); readReceipts.value = v }
    fun setBatterySaver(v: Boolean) { sp.edit().putBoolean("batterySaver", v).apply(); batterySaver.value = v }

    fun setProfile(p: Profile) {
        sp.edit().putString("name", p.name).putInt("color", p.color).putString("emoji", p.emoji).apply()
        profile.value = p
    }

    fun setStayReachable(v: Boolean) { sp.edit().putBoolean("stayReachable", v).apply(); stayReachable.value = v }
    fun setAppLock(v: Boolean) { sp.edit().putBoolean("appLock", v).apply(); appLock.value = v }
    fun setTheme(v: Int) { sp.edit().putInt("theme", v).apply(); theme.value = v }
    fun setIntroDone() { sp.edit().putBoolean("introDone", true).apply(); introDone.value = true }
    fun setPermissionsAsked() { sp.edit().putBoolean("permissionsAsked", true).apply(); permissionsAsked.value = true }

    fun raw(): SharedPreferences = sp
}

/**
 * Keeps the identity private keys encrypted at rest with an AES key that lives in the
 * Android Keystore (it never leaves secure hardware where the phone has it).
 */
object KeyVault {
    private const val ALIAS = "nearchat.identity.wrap"
    private const val PREF = "identity.wrapped"
    @Volatile private var cached: Identity? = null

    val identity: StateFlow<Identity?> get() = _identity
    private val _identity = MutableStateFlow<Identity?>(null)

    private fun wrapKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    /** Load the saved identity, if a profile was created. */
    @Synchronized
    fun load(): Identity? {
        cached?.let { return it }
        val stored = Prefs.raw().getString(PREF, null) ?: return null
        return try {
            val blob = Base64.decode(stored, Base64.NO_WRAP)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, wrapKey(), GCMParameterSpec(128, blob, 0, 12))
            val raw = c.doFinal(blob, 12, blob.size - 12)
            Identity(raw.copyOfRange(0, 32), raw.copyOfRange(32, 64)).also { cached = it; _identity.value = it }
        } catch (_: Exception) {
            null
        }
    }

    /** Create and store a new identity (first run). */
    @Synchronized
    fun create(): Identity {
        load()?.let { return it }
        return store(Identity.generate())
    }

    /** Take over an identity restored from a backup (a new phone continuing as the same person). */
    @Synchronized
    fun replace(xPriv: ByteArray, edSeed: ByteArray): Identity = store(Identity(xPriv.copyOf(), edSeed.copyOf()))

    private fun store(id: Identity): Identity {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, wrapKey())
        val ct = c.doFinal(id.xPriv + id.edSeed)
        val blob = c.iv + ct
        if (!Prefs.raw().edit().putString(PREF, Base64.encodeToString(blob, Base64.NO_WRAP)).commit()) throw IllegalStateException("Could not save your keys.")
        cached = id
        _identity.value = id
        return id
    }
}
