package dev.basalt.nearchat.core

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.content.ContextCompat
import dev.basalt.nearchat.mesh.Crypto
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Who is talking in which chat right now. */
data class TalkState(val chatId: String = "", val speaker: String = "", val mine: Boolean = false)

/**
 * Walkie-talkie: hold to talk to chat members in direct range. One way, half duplex, at most
 * [MAX_MS]. Uses the same audio path as calls: 16 kHz PCM over a Nearby stream, AES-CTR with a
 * key sent inside the encrypted "start" signal.
 */
object Talkie {
    private const val TAG = "NearchatTalkie"
    private const val RATE = 16_000
    const val MAX_MS = 60_000L

    val state = MutableStateFlow(TalkState())

    private class Incoming(val chatId: String, val name: String, val key: ByteArray, val sid: String)

    private val expected = ConcurrentHashMap<String, Incoming>() // endpoint -> session
    private val waitingStreams = ConcurrentHashMap<String, InputStream>()
    @Volatile private var talking = false
    private var sender: Thread? = null

    private fun iv(sid: String) = Crypto.sha256(("ptt" + sid).toByteArray()).copyOfRange(0, 16)

    private fun cipher(mode: Int, key: ByteArray, sid: String) = Cipher.getInstance("AES/CTR/NoPadding").apply {
        init(mode, SecretKeySpec(key, "AES"), IvParameterSpec(iv(sid)))
    }

    /** Start talking. Returns an error to show, or null. */
    @SuppressLint("MissingPermission")
    fun press(chatId: String, memberHashes: List<String>): String? {
        if (talking) return null
        if (Calls.state.value.phase == CallPhase.Connected) return "You are in a call."
        if (ContextCompat.checkSelfPermission(Mesh.ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return "Allow the microphone to use push-to-talk."
        }
        val endpoints = memberHashes.mapNotNull { Mesh.endpointFor(it) }
        if (endpoints.isEmpty()) return "Nobody in this chat is in direct range. Push-to-talk only reaches phones close by."
        val key = Crypto.random(32)
        val sid = Crypto.randomId()
        talking = true
        state.value = TalkState(chatId, "You", mine = true)
        Mesh.scope.launch { Mesh.sendPtt(chatId, JSONObject().put("op", "start").put("k", Protocol.b64(key)).put("sid", sid)) }
        val outs = mutableListOf<OutputStream>()
        for (ep in endpoints) {
            val pipe = ParcelFileDescriptor.createPipe()
            Mesh.sendStream(ep, pipe[0])
            outs += CipherOutputStream(ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]), cipher(Cipher.ENCRYPT_MODE, key, sid))
        }
        val started = System.currentTimeMillis()
        sender = Thread({
            val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val rec = try {
                AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 3200))
            } catch (e: Exception) {
                Log.w(TAG, "mic unavailable", e)
                null
            }
            val frame = ByteArray(640)
            try {
                rec?.startRecording()
                while (talking && System.currentTimeMillis() - started < MAX_MS) {
                    val n = rec?.read(frame, 0, frame.size) ?: break
                    if (n <= 0) continue
                    for (o in outs.toList()) {
                        try { o.write(frame, 0, n); o.flush() } catch (_: Exception) { outs.remove(o) }
                    }
                    if (outs.isEmpty()) break
                }
            } catch (e: Exception) {
                Log.d(TAG, "talk stopped: ${e.message}")
            } finally {
                try { rec?.stop() } catch (_: Exception) {}
                rec?.release()
                outs.forEach { try { it.close() } catch (_: Exception) {} }
                if (talking) release(chatId)
            }
        }, "ptt-send").also { it.start() }
        return null
    }

    fun release(chatId: String) {
        if (!talking) return
        talking = false
        sender = null
        if (state.value.mine) state.value = TalkState()
        Mesh.scope.launch { Mesh.sendPtt(chatId, JSONObject().put("op", "stop")) }
    }

    /** A "start"/"stop" signal arrived from [senderHash] in [chatId]. */
    fun onSignal(chatId: String, senderHash: String, name: String, o: JSONObject) {
        val ep = Mesh.endpointFor(senderHash) ?: return
        when (o.optString("op")) {
            "start" -> {
                val key = try { Protocol.unb64(o.getString("k")) } catch (_: Exception) { return }
                if (key.size != 32) return
                expected[ep] = Incoming(chatId, name, key, o.optString("sid"))
                waitingStreams.remove(ep)?.let { play(ep, it) }
                // Forget a session whose audio never came.
                Mesh.scope.launch {
                    delay(MAX_MS + 5_000)
                    expected.remove(ep)
                    if (state.value.speaker == name && !state.value.mine) state.value = TalkState()
                }
            }
            "stop" -> {
                expected.remove(ep)
                if (!state.value.mine && state.value.chatId == chatId) state.value = TalkState()
            }
        }
    }

    /** True when this stream is walkie-talkie audio (or may be, arriving before its signal). */
    fun onStream(endpoint: String, input: InputStream) {
        if (expected.containsKey(endpoint)) play(endpoint, input)
        else {
            waitingStreams[endpoint] = input
            Mesh.scope.launch {
                delay(5_000)
                waitingStreams.remove(endpoint)?.let { try { it.close() } catch (_: Exception) {} }
            }
        }
    }

    private fun play(endpoint: String, input: InputStream) {
        val s = expected[endpoint] ?: return
        if (state.value.mine) { try { input.close() } catch (_: Exception) {}; return }
        state.value = TalkState(s.chatId, s.name, mine = false)
        Thread({
            val min = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val track = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setBufferSizeInBytes(maxOf(min, 6400))
                .build()
            val inp = CipherInputStream(input, cipher(Cipher.DECRYPT_MODE, s.key, s.sid))
            val buf = ByteArray(640)
            try {
                track.play()
                while (true) {
                    val n = inp.read(buf)
                    if (n < 0) break
                    if (n > 0) track.write(buf, 0, n)
                }
            } catch (e: Exception) {
                Log.d(TAG, "playback stopped: ${e.message}")
            } finally {
                try { track.stop() } catch (_: Exception) {}
                track.release()
                try { inp.close() } catch (_: Exception) {}
                if (!state.value.mine && state.value.speaker == s.name) state.value = TalkState()
            }
        }, "ptt-play").start()
    }
}
