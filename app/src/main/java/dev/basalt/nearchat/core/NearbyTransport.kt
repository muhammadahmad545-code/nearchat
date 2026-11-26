package dev.basalt.nearchat.core

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.util.Log
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import java.io.File
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap

interface TransportListener {
    fun onConnected(endpoint: String)
    fun onDisconnected(endpoint: String)
    fun onFrame(endpoint: String, type: Int, data: ByteArray)
    fun onFileReceived(endpoint: String, payloadId: Long, file: ParcelFileDescriptor)
    fun onStream(endpoint: String, input: InputStream)
    fun onStatus(text: String)
}

/**
 * Google Nearby Connections with the P2P_CLUSTER strategy: every phone advertises and discovers
 * at once and can hold several connections. Nearby picks Bluetooth, BLE or Wi-Fi Direct/hotspot
 * by itself and works with no internet. All mesh security is end to end, on top of this.
 */
class NearbyTransport(context: Context, private val listener: TransportListener) {
    companion object {
        const val SERVICE_ID = "dev.basalt.nearchat"
        const val FRAME_ENVELOPE = 1
        const val FRAME_HELLO = 2
        private const val TAG = "NearchatTransport"
        const val SAVER_SCAN_MS = 20_000L
        const val SAVER_PAUSE_MS = 100_000L
    }

    private val client: ConnectionsClient = Nearby.getConnectionsClient(context)
    private val main = Handler(Looper.getMainLooper())
    private val connected = ConcurrentHashMap.newKeySet<String>()
    private val pending = ConcurrentHashMap.newKeySet<String>()
    private val incomingFiles = ConcurrentHashMap<Long, Pair<String, Payload>>()
    private var myName = ""
    @Volatile var running = false
        private set

    fun connectedEndpoints(): Set<String> = connected.toSet()

    @Volatile private var discovering = false
    @Volatile private var saver = false

    /** Battery saver: search for new phones 20 s out of every 2 min; links and relaying stay up. */
    private val cycle = object : Runnable {
        override fun run() {
            if (!running || !saver) return
            if (discovering) {
                try { client.stopDiscovery() } catch (_: Exception) {}
                discovering = false
                main.postDelayed(this, SAVER_PAUSE_MS)
            } else {
                discover()
                main.postDelayed(this, SAVER_SCAN_MS)
            }
        }
    }

    fun start(endpointName: String, batterySaver: Boolean = false) {
        if (running) return
        running = true
        myName = endpointName
        client.startAdvertising(endpointName, SERVICE_ID, lifecycle, AdvertisingOptions.Builder().setStrategy(Strategy.P2P_CLUSTER).build())
            .addOnFailureListener { e -> Log.w(TAG, "advertising failed", e); listener.onStatus("Could not advertise: ${e.message}") }
        discover()
        setBatterySaver(batterySaver)
    }

    fun setBatterySaver(on: Boolean) {
        saver = on
        main.removeCallbacks(cycle)
        if (!running) return
        if (!discovering) discover()
        if (on) main.postDelayed(cycle, SAVER_SCAN_MS)
    }

    private fun discover() {
        discovering = true
        client.startDiscovery(SERVICE_ID, discovery, DiscoveryOptions.Builder().setStrategy(Strategy.P2P_CLUSTER).build())
            .addOnSuccessListener { listener.onStatus("") }
            .addOnFailureListener { e ->
                discovering = false
                Log.w(TAG, "discovery failed", e)
                listener.onStatus("Could not search for phones: ${e.message}")
            }
    }

    fun stop() {
        if (!running) return
        running = false
        main.removeCallbacks(cycle)
        discovering = false
        try {
            client.stopAdvertising()
            client.stopDiscovery()
            client.stopAllEndpoints()
        } catch (e: Exception) {
            Log.w(TAG, "stop failed", e)
        }
        val gone = connected.toList()
        connected.clear()
        pending.clear()
        gone.forEach { listener.onDisconnected(it) }
    }

    fun sendFrame(endpoint: String, type: Int, data: ByteArray) {
        if (endpoint !in connected) throw IllegalStateException("not connected")
        client.sendPayload(endpoint, Payload.fromBytes(byteArrayOf(type.toByte()) + data))
    }

    /** Returns the payload id so the receiver can match the file to its encrypted offer. */
    fun prepareFile(file: File): Payload = Payload.fromFile(file)

    fun sendPayload(endpoint: String, payload: Payload) {
        client.sendPayload(endpoint, payload)
    }

    fun sendStream(endpoint: String, input: ParcelFileDescriptor): Long {
        val p = Payload.fromStream(input)
        client.sendPayload(endpoint, p)
        return p.id
    }

    private fun request(endpoint: String) {
        if (!running || endpoint in connected || !pending.add(endpoint)) return
        client.requestConnection(myName, endpoint, lifecycle)
            .addOnFailureListener { e ->
                Log.d(TAG, "request to $endpoint failed: ${e.message}")
                pending.remove(endpoint)
            }
    }

    private val discovery = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            if (info.serviceId != SERVICE_ID) return
            // Only one side asks, to avoid both phones dialling each other at once. If the other
            // side never does (it may not see us), ask anyway after a few seconds.
            if (myName < info.endpointName) request(endpointId)
            else main.postDelayed({ if (endpointId !in connected) request(endpointId) }, 6_000)
        }

        override fun onEndpointLost(endpointId: String) {}
    }

    private val lifecycle = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            // Accept every Nearchat phone: relays are untrusted by design, envelopes are end-to-end encrypted.
            client.acceptConnection(endpointId, payloads)
                .addOnFailureListener { pending.remove(endpointId) }
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            pending.remove(endpointId)
            if (result.status.isSuccess) {
                connected.add(endpointId)
                listener.onConnected(endpointId)
            }
        }

        override fun onDisconnected(endpointId: String) {
            connected.remove(endpointId)
            pending.remove(endpointId)
            listener.onDisconnected(endpointId)
        }
    }

    private val payloads = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            when (payload.type) {
                Payload.Type.BYTES -> {
                    val b = payload.asBytes() ?: return
                    if (b.isEmpty()) return
                    listener.onFrame(endpointId, b[0].toInt(), b.copyOfRange(1, b.size))
                }
                Payload.Type.FILE -> incomingFiles[payload.id] = endpointId to payload
                Payload.Type.STREAM -> payload.asStream()?.asInputStream()?.let { listener.onStream(endpointId, it) }
                else -> {}
            }
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {
            when (update.status) {
                PayloadTransferUpdate.Status.SUCCESS -> {
                    val (ep, payload) = incomingFiles.remove(update.payloadId) ?: return
                    val pfd = payload.asFile()?.asParcelFileDescriptor() ?: return
                    listener.onFileReceived(ep, update.payloadId, pfd)
                }
                PayloadTransferUpdate.Status.FAILURE, PayloadTransferUpdate.Status.CANCELED -> {
                    incomingFiles.remove(update.payloadId)
                }
                else -> {}
            }
        }
    }
}
