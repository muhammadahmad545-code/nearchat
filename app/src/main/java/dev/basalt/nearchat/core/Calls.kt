package dev.basalt.nearchat.core

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.content.ContextCompat
import dev.basalt.nearchat.mesh.Crypto
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.InputStream
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

enum class CallPhase { Idle, Calling, Ringing, Connected, Ended }

data class CallState(
    val phase: CallPhase = CallPhase.Idle,
    val peerHash: String = "",
    val peerName: String = "",
    val callId: String = "",
    val muted: Boolean = false,
    val speaker: Boolean = false,
    val connectedAt: Long = 0,
    val note: String = "",
)

/**
 * Voice calls between two phones in direct range. Signalling (offer/accept/decline/end) travels
 * as encrypted envelopes; audio is 16 kHz mono PCM in a Nearby STREAM payload, encrypted with
 * AES-CTR under a per-call key from the encrypted offer.
 */
object Calls {
    private const val TAG = "NearchatCalls"
    private const val RATE = 16_000

    val state = MutableStateFlow(CallState())
    private var key: ByteArray = ByteArray(0)
    private var endpoint: String? = null
    @Volatile private var active = false
    private var sender: Thread? = null
    private var receiver: Thread? = null
    private var pendingInput: InputStream? = null
    private var ringtone: Ringtone? = null
    private var timeout: Job? = null

    private val ctx: Context get() = Mesh.ctx

    /** Start a call. Returns an error to show, or null. */
    fun start(hash: String, name: String): String? {
        if (state.value.phase == CallPhase.Calling || state.value.phase == CallPhase.Ringing || state.value.phase == CallPhase.Connected) {
            return "You are already in a call."
        }
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return "Allow the microphone to make calls."
        }
        val ep = Mesh.endpointFor(hash) ?: return "$name is not in direct range. Calls need the other phone close by (about 30 to 100 m); messages can still go through the mesh."
        endpoint = ep
        key = Crypto.random(32)
        val cid = Crypto.randomId()
        state.value = CallState(CallPhase.Calling, hash, name, cid)
        Mesh.sendCallSignal(hash, Protocol.obj(Protocol.CALL, "op" to "offer", "cid" to cid, "k" to Protocol.b64(key), "n" to Mesh.myName()))
        timeout?.cancel()
        timeout = Mesh.scope.launch {
            delay(45_000)
            if (state.value.phase == CallPhase.Calling && state.value.callId == cid) end("No answer", notify = true)
        }
        return null
    }

    fun accept() {
        val s = state.value
        if (s.phase != CallPhase.Ringing) return
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            state.value = s.copy(note = "Allow the microphone in Settings to answer calls.")
            return
        }
        stopRinging()
        Mesh.sendCallSignal(s.peerHash, Protocol.obj(Protocol.CALL, "op" to "accept", "cid" to s.callId))
        connect()
    }

    fun decline() {
        val s = state.value
        if (s.phase != CallPhase.Ringing) return
        Mesh.sendCallSignal(s.peerHash, Protocol.obj(Protocol.CALL, "op" to "decline", "cid" to s.callId))
        end("Declined", notify = false)
    }

    fun hangUp() {
        val s = state.value
        if (s.phase == CallPhase.Idle || s.phase == CallPhase.Ended) {
            state.value = CallState()
            return
        }
        Mesh.sendCallSignal(s.peerHash, Protocol.obj(Protocol.CALL, "op" to "end", "cid" to s.callId))
        end("Call ended", notify = false)
    }

    fun toggleMute() {
        state.value = state.value.copy(muted = !state.value.muted)
    }

    @Suppress("DEPRECATION")
    fun toggleSpeaker() {
        val on = !state.value.speaker
        state.value = state.value.copy(speaker = on)
        (ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager).isSpeakerphoneOn = on
    }

    fun dismissEnded() {
        if (state.value.phase == CallPhase.Ended) state.value = CallState()
    }

    fun onSignal(senderHash: String, o: JSONObject) {
        val op = o.optString("op")
        val cid = o.optString("cid")
        val s = state.value
        when (op) {
            "offer" -> {
                if (s.phase == CallPhase.Calling || s.phase == CallPhase.Ringing || s.phase == CallPhase.Connected) {
                    Mesh.sendCallSignal(senderHash, Protocol.obj(Protocol.CALL, "op" to "busy", "cid" to cid))
                    return
                }
                val ep = Mesh.endpointFor(senderHash) ?: return
                val k = try { Protocol.unb64(o.getString("k")) } catch (_: Exception) { return }
                if (k.size != 32) return
                key = k
                endpoint = ep
                val name = o.optString("n", "Someone").take(40)
                state.value = CallState(CallPhase.Ringing, senderHash, name, cid)
                startRinging()
                Notifier.incomingCall(name)
            }
            "accept" -> if (s.phase == CallPhase.Calling && s.callId == cid && s.peerHash == senderHash) connect()
            "decline" -> if (s.callId == cid) end("${s.peerName} declined", notify = false)
            "busy" -> if (s.callId == cid) end("${s.peerName} is in another call", notify = false)
            "end" -> if (s.callId == cid) end("Call ended", notify = false)
        }
    }

    /** Is this endpoint the other side of a call in progress? */
    fun owns(ep: String): Boolean = ep == endpoint && state.value.phase.let { it == CallPhase.Calling || it == CallPhase.Ringing || it == CallPhase.Connected }

    fun onStream(fromEndpoint: String, input: InputStream) {
        if (fromEndpoint != endpoint) {
            try { input.close() } catch (_: Exception) {}
            return
        }
        if (state.value.phase == CallPhase.Connected && receiver == null) startReceiver(input) else pendingInput = input
    }

    fun onEndpointLost(ep: String) {
        if (ep == endpoint && state.value.phase != CallPhase.Idle && state.value.phase != CallPhase.Ended) {
            end("The other phone went out of range", notify = false)
        }
    }

    private fun iv(hash: String) = Crypto.sha256((state.value.callId + hash).toByteArray()).copyOfRange(0, 16)

    private fun cipher(mode: Int, hash: String) = Cipher.getInstance("AES/CTR/NoPadding").apply {
        init(mode, SecretKeySpec(key, "AES"), IvParameterSpec(iv(hash)))
    }

    @SuppressLint("MissingPermission")
    private fun connect() {
        timeout?.cancel()
        val ep = endpoint ?: return end("The other phone went out of range", notify = false)
        val me = KeyVault.load()?.hash ?: return
        state.value = state.value.copy(phase = CallPhase.Connected, connectedAt = System.currentTimeMillis(), note = "")
        Notifier.cancelCall()
        active = true
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.mode = AudioManager.MODE_IN_COMMUNICATION
        val pipe = ParcelFileDescriptor.createPipe()
        Mesh.sendStream(ep, pipe[0])
        sender = Thread({
            val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val rec = try {
                AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 3200))
            } catch (e: Exception) {
                Log.w(TAG, "mic unavailable", e)
                null
            }
            val out = CipherOutputStream(ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]), cipher(Cipher.ENCRYPT_MODE, me))
            val frame = ByteArray(640) // 20 ms
            val silence = ByteArray(640)
            try {
                rec?.startRecording()
                while (active) {
                    val n = rec?.read(frame, 0, frame.size) ?: run { Thread.sleep(20); frame.size }
                    if (n <= 0) continue
                    out.write(if (state.value.muted || rec == null) silence else frame, 0, n)
                    out.flush()
                }
            } catch (e: Exception) {
                Log.d(TAG, "sender stopped: ${e.message}")
            } finally {
                try { rec?.stop() } catch (_: Exception) {}
                rec?.release()
                try { out.close() } catch (_: Exception) {}
            }
        }, "call-send").also { it.start() }
        pendingInput?.let { pendingInput = null; startReceiver(it) }
    }

    private fun startReceiver(input: InputStream) {
        val peer = state.value.peerHash
        receiver = Thread({
            val min = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val track = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setBufferSizeInBytes(maxOf(min, 6400))
                .build()
            val inp = CipherInputStream(input, cipher(Cipher.DECRYPT_MODE, peer))
            val buf = ByteArray(640)
            try {
                track.play()
                while (active) {
                    val n = inp.read(buf)
                    if (n < 0) break
                    if (n > 0) track.write(buf, 0, n)
                }
            } catch (e: Exception) {
                Log.d(TAG, "receiver stopped: ${e.message}")
            } finally {
                try { track.stop() } catch (_: Exception) {}
                track.release()
                try { inp.close() } catch (_: Exception) {}
            }
        }, "call-recv").also { it.start() }
    }

    private fun startRinging() {
        try {
            ringtone = RingtoneManager.getRingtone(ctx, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))?.also { it.play() }
        } catch (_: Exception) {
        }
    }

    private fun stopRinging() {
        try { ringtone?.stop() } catch (_: Exception) {}
        ringtone = null
    }

    @Suppress("DEPRECATION")
    private fun end(note: String, notify: Boolean) {
        timeout?.cancel()
        stopRinging()
        Notifier.cancelCall()
        active = false
        sender = null
        receiver = null
        try { pendingInput?.close() } catch (_: Exception) {}
        pendingInput = null
        endpoint = null
        try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.mode = AudioManager.MODE_NORMAL
            am.isSpeakerphoneOn = false
        } catch (_: Exception) {
        }
        val s = state.value
        state.value = s.copy(phase = CallPhase.Ended, note = note, muted = false, speaker = false)
        if (notify) Log.d(TAG, note)
    }
}
