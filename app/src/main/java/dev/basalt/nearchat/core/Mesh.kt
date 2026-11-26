package dev.basalt.nearchat.core

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Log
import androidx.core.content.ContextCompat
import dev.basalt.nearchat.data.AppDb
import dev.basalt.nearchat.data.Chat
import dev.basalt.nearchat.data.ChatType
import dev.basalt.nearchat.data.Contact
import dev.basalt.nearchat.data.ContactRequest
import dev.basalt.nearchat.data.Message
import dev.basalt.nearchat.data.MsgKind
import dev.basalt.nearchat.data.MsgStatus
import dev.basalt.nearchat.mesh.Crypto
import dev.basalt.nearchat.mesh.Envelope
import dev.basalt.nearchat.mesh.Incoming
import dev.basalt.nearchat.mesh.MeshNode
import dev.basalt.nearchat.mesh.NodeListener
import dev.basalt.nearchat.mesh.Scope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/** A Nearchat phone in direct radio range that introduced itself. */
data class Peer(
    val endpoint: String,
    val hash: String,
    val name: String,
    val xPub: ByteArray,
    val edPub: ByteArray,
    val color: Int,
    val emoji: String,
) {
    val fingerprint: String get() = Crypto.fingerprint(xPub, edPub)
}

/**
 * The mesh engine for this process: identity, radio transport, router and the messenger logic
 * that turns envelopes into chats. Runs while the app is open or while the foreground service
 * keeps the phone reachable.
 */
@OptIn(ExperimentalCoroutinesApi::class)
object Mesh : TransportListener, NodeListener {
    private const val TAG = "NearchatMesh"
    const val PUBLIC_CHAT = "public"

    lateinit var ctx: Context
        private set
    lateinit var db: AppDb
        private set

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Ordered processing of incoming payloads and database writes. */
    private val serial = Dispatchers.IO.limitedParallelism(1)
    private val radio = Executors.newSingleThreadExecutor()

    val peers = MutableStateFlow<List<Peer>>(emptyList())
    val connectedCount = MutableStateFlow(0)
    val running = MutableStateFlow(false)
    val status = MutableStateFlow("")

    /** The chat currently on screen, so it gets no notification and no unread count. */
    @Volatile var openChat: String? = null

    private var transport: NearbyTransport? = null
    private var node: MeshNode? = null
    private val groupKeys = ConcurrentHashMap<String, ByteArray>()
    private val holders = HashSet<String>()
    private val assembler = ChunkAssembler()
    private val chunkOwner = ConcurrentHashMap<String, String>()
    private val offers = ConcurrentHashMap<Long, Pair<String, JSONObject>>()
    private val arrivedFiles = ConcurrentHashMap<Long, File>()
    private val peerByEndpoint = ConcurrentHashMap<String, Peer>()
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        ctx = context.applicationContext
        Prefs.init(ctx)
        db = AppDb.get(ctx)
        Notifier.init(ctx)
        scope.launch(serial) {
            db.chats().groups().forEach { g -> g.groupKey?.let { groupKeys[g.id] = Protocol.unb64(it) } }
            ensurePublicChat()
        }
        scope.launch {
            while (true) {
                delay(30_000)
                housekeeping()
            }
        }
    }

    // ---- lifecycle -------------------------------------------------------------------------

    fun requiredPermissions(): List<String> = buildList {
        if (Build.VERSION.SDK_INT >= 31) {
            add(Manifest.permission.BLUETOOTH_SCAN)
            add(Manifest.permission.BLUETOOTH_ADVERTISE)
            add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.NEARBY_WIFI_DEVICES)
        // Nearby Connections refuses to discover without location access, even on Android 12+.
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        add(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    fun hasRadioPermissions(): Boolean =
        requiredPermissions().all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }

    /** Keep the mesh running while at least one holder (the open app, the service) wants it. */
    @Synchronized
    fun acquire(tag: String) {
        holders += tag
        startIfPossible()
    }

    @Synchronized
    fun release(tag: String) {
        holders -= tag
        if (holders.isEmpty()) stopEngine()
    }

    @Synchronized
    fun startIfPossible() {
        if (holders.isEmpty() || running.value) return
        KeyVault.load() ?: return
        if (Prefs.profile.value == null) return
        if (!hasRadioPermissions()) {
            status.value = "Nearby permissions are off. Allow them in Settings to reach people."
            return
        }
        val n = requireNode()
        n.router.prune()
        val t = transport ?: NearbyTransport(ctx, this).also { transport = it }
        try {
            t.start(n.identity.hash)
            running.value = true
            status.value = ""
        } catch (e: Exception) {
            Log.w(TAG, "start failed", e)
            status.value = "Could not start Bluetooth/Wi-Fi Direct: ${e.message}"
        }
    }

    @Synchronized
    private fun stopEngine() {
        if (!running.value) return
        transport?.stop()
        running.value = false
        node?.let { saveQueue(it) }
    }

    // ---- transport callbacks ---------------------------------------------------------------

    override fun onConnected(endpoint: String) {
        connectedCount.value = transport?.connectedEndpoints()?.size ?: 0
        radio.execute {
            sendHello(endpoint)
            node?.router?.peerConnected(endpoint)
        }
    }

    override fun onDisconnected(endpoint: String) {
        connectedCount.value = transport?.connectedEndpoints()?.size ?: 0
        peerByEndpoint.remove(endpoint)
        peers.value = peerByEndpoint.values.sortedBy { it.name.lowercase() }
        radio.execute { node?.router?.peerDisconnected(endpoint) }
        Calls.onEndpointLost(endpoint)
    }

    override fun onFrame(endpoint: String, type: Int, data: ByteArray) {
        radio.execute {
            when (type) {
                NearbyTransport.FRAME_ENVELOPE -> node?.receive(endpoint, data)
                NearbyTransport.FRAME_HELLO -> onHello(endpoint, data)
            }
        }
    }

    override fun onStatus(text: String) {
        status.value = text
    }

    override fun onStream(endpoint: String, input: InputStream) = Calls.onStream(endpoint, input)

    override fun onFileReceived(endpoint: String, payloadId: Long, file: ParcelFileDescriptor) {
        scope.launch(serial) {
            val tmp = File(ctx.cacheDir, "in-$payloadId.bin")
            try {
                ParcelFileDescriptor.AutoCloseInputStream(file).use { input -> tmp.outputStream().use { input.copyTo(it) } }
                arrivedFiles[payloadId] = tmp
                tryFinishDirectFile(payloadId)
            } catch (e: Exception) {
                Log.w(TAG, "file copy failed", e)
                tmp.delete()
            }
        }
    }

    private fun sendHello(endpoint: String) {
        val id = KeyVault.load() ?: return
        val p = Prefs.profile.value ?: return
        val hello = JSONObject()
            .put("h", id.hash).put("n", p.name).put("c", p.color).put("em", p.emoji)
            .put("x", Protocol.b64(id.xPub)).put("e", Protocol.b64(id.edPub))
        try {
            transport?.sendFrame(endpoint, NearbyTransport.FRAME_HELLO, hello.toString().toByteArray())
        } catch (_: Exception) {
        }
    }

    private fun onHello(endpoint: String, data: ByteArray) {
        val o = Protocol.parse(data) ?: return
        try {
            val x = Protocol.unb64(o.getString("x"))
            val e = Protocol.unb64(o.getString("e"))
            val h = Crypto.keyHash(x, e)
            if (h != o.getString("h")) return
            peerByEndpoint[endpoint] = Peer(endpoint, h, o.optString("n", "Someone").take(40), x, e, o.optInt("c"), o.optString("em").take(4))
            peers.value = peerByEndpoint.values.sortedBy { it.name.lowercase() }
        } catch (_: Exception) {
        }
    }

    fun endpointFor(hash: String): String? = peerByEndpoint.values.firstOrNull { it.hash == hash }?.endpoint
    fun peerAt(endpoint: String): Peer? = peerByEndpoint[endpoint]

    // ---- node callbacks --------------------------------------------------------------------

    override fun onHandedOff(id: String) {
        val msg = chunkOwner[id] ?: id
        scope.launch(serial) { db.chats().raiseStatus(msg, MsgStatus.SENT) }
    }

    override fun onDelivered(id: String) {
        scope.launch(serial) { db.chats().raiseStatus(id, MsgStatus.DELIVERED) }
    }

    override fun onMessage(m: Incoming): Boolean {
        val o = Protocol.parse(m.app) ?: return false
        val type = o.optString("t")
        if (type == Protocol.CALL) {
            Calls.onSignal(m.senderHash, o)
            return false
        }
        scope.launch(serial) {
            try {
                handle(m, type, o)
            } catch (e: Exception) {
                Log.w(TAG, "could not handle $type", e)
            }
        }
        // Chunks and file offers are acknowledged once the whole file is here.
        return m.scope == Scope.Direct && type != Protocol.CHUNK && type != Protocol.FILE_OFFER
    }

    private suspend fun handle(m: Incoming, type: String, o: JSONObject) {
        val name = o.optString("n", "Someone").take(40)
        when (type) {
            Protocol.TEXT -> {
                val chatId = chatFor(m, name) ?: return
                if (m.scope == Scope.Direct && o.has("d")) syncDisappear(chatId, o.optLong("d"), name)
                receiveMessage(chatId, m, name, MsgKind.TEXT, o.optString("b").take(10_000))
            }
            Protocol.PUBLIC -> {
                ensurePublicChat()
                receiveMessage(PUBLIC_CHAT, m, name, MsgKind.TEXT, o.optString("b").take(2_000))
            }
            Protocol.REQUEST -> {
                val existing = db.contacts().contact(m.senderHash)
                if (existing != null) {
                    sendDirectPayload(existing, Protocol.obj(Protocol.ACCEPT, "n" to myName()))
                } else {
                    db.contacts().upsertRequest(
                        ContactRequest(m.senderHash, name, Protocol.b64(m.senderXPub), Protocol.b64(m.senderEdPub), incoming = true),
                    )
                    Notifier.request(name)
                }
            }
            Protocol.ACCEPT -> {
                val existing = db.contacts().contact(m.senderHash)
                db.contacts().upsert(
                    existing?.copy(name = name) ?: Contact(
                        m.senderHash, name, Protocol.b64(m.senderXPub), Protocol.b64(m.senderEdPub), verified = false,
                        color = o.optInt("c"), emoji = o.optString("em"),
                    ),
                )
                db.contacts().deleteRequest(m.senderHash)
                if (existing == null) {
                    ensureDirectChat(m.senderHash, name)
                    systemMessage(m.senderHash, "$name added you. Scan each other's QR codes to verify.")
                }
            }
            Protocol.GROUP_INVITE -> {
                val gid = o.getString("g")
                val key = Protocol.unb64(o.getString("k"))
                if (key.size != 32 || gid.length != 32) return
                val chat = db.chats().chat(gid)
                groupKeys[gid] = key
                db.chats().upsert(
                    (chat ?: Chat(gid, ChatType.GROUP, o.optString("title", "Group").take(60)))
                        .copy(groupKey = Protocol.b64(key), members = o.optJSONArray("m")?.toString()),
                )
                if (chat == null) systemMessage(gid, "$name added you to this group.")
            }
            Protocol.FILE_OFFER -> {
                val pid = o.getLong("pid")
                offers[pid] = m.senderHash to o.put("_id", m.id).put("_from", name).put("_chat", chatFor(m, name) ?: "")
                    .put("_at", m.createdAt).put("_scope", m.scope.name)
                tryFinishDirectFile(pid)
            }
            Protocol.CHUNK -> {
                val fid = o.getString("fid")
                val data = Protocol.unb64(o.getString("data"))
                val whole = assembler.add(fid, o.getInt("i"), o.getInt("c"), data) ?: return
                val chatId = chatFor(m, name) ?: return
                val file = saveIncomingFile(fid, o.optString("name", "file"), whole)
                receiveMessage(
                    chatId, m, name, o.optInt("kind", MsgKind.FILE), "", id = fid, file = file,
                    fileName = o.optString("name", "file"), mime = o.optString("mime", "application/octet-stream"),
                )
                if (m.scope == Scope.Direct) node?.sendAck(m.senderHash, fid)
            }
        }
    }

    private suspend fun tryFinishDirectFile(pid: Long) {
        val tmp = arrivedFiles[pid] ?: return
        val (sender, o) = offers[pid] ?: return
        arrivedFiles.remove(pid)
        offers.remove(pid)
        try {
            val plain = Crypto.aesOpen(Protocol.unb64(o.getString("key")), tmp.readBytes(), byteArrayOf())
                ?: throw IllegalStateException("file failed its integrity check")
            val id = o.getString("_id")
            val file = saveIncomingFile(id, o.optString("name", "file"), plain)
            val chatId = o.getString("_chat").ifEmpty { return }
            val msg = Message(
                id = id, chatId = chatId, senderHash = sender, senderName = o.getString("_from"), outgoing = false,
                kind = o.optInt("kind", MsgKind.FILE), body = "", createdAt = o.getLong("_at"), status = MsgStatus.RECEIVED,
                filePath = file.absolutePath, fileName = o.optString("name", "file"), fileSize = plain.size.toLong(),
                mime = o.optString("mime"), expiresAt = expiryFor(chatId),
            )
            storeIncoming(msg)
            node?.sendAck(sender, id)
        } catch (e: Exception) {
            Log.w(TAG, "direct file failed", e)
        } finally {
            tmp.delete()
        }
    }

    private fun mediaDir() = File(ctx.filesDir, "media").apply { mkdirs() }

    private fun safeName(name: String) = name.replace(Regex("[^A-Za-z0-9._-]"), "_").takeLast(60).ifEmpty { "file" }

    private fun saveIncomingFile(id: String, name: String, bytes: ByteArray): File =
        File(mediaDir(), "${id.take(12)}-${safeName(name)}").also { it.writeBytes(bytes) }

    private suspend fun chatFor(m: Incoming, name: String): String? = when (m.scope) {
        Scope.Public -> PUBLIC_CHAT
        Scope.Group -> m.to.takeIf { db.chats().chat(it) != null }
        Scope.Direct -> {
            val c = db.contacts().contact(m.senderHash)
            if (c == null) {
                // Someone who scanned our code (or found us) wrote first: keep them as an unverified contact.
                db.contacts().upsert(Contact(m.senderHash, name, Protocol.b64(m.senderXPub), Protocol.b64(m.senderEdPub), verified = false))
            }
            ensureDirectChat(m.senderHash, c?.name ?: name)
            m.senderHash
        }
    }

    private suspend fun receiveMessage(
        chatId: String, m: Incoming, name: String, kind: Int, body: String, id: String = m.id,
        file: File? = null, fileName: String? = null, mime: String? = null,
    ) {
        storeIncoming(
            Message(
                id = id, chatId = chatId, senderHash = m.senderHash, senderName = name, outgoing = false, kind = kind,
                body = body, createdAt = m.createdAt, status = MsgStatus.RECEIVED, filePath = file?.absolutePath,
                fileName = fileName, fileSize = file?.length() ?: 0, mime = mime, expiresAt = expiryFor(chatId),
            ),
        )
    }

    private suspend fun storeIncoming(msg: Message) {
        if (db.chats().insert(msg) == -1L) return
        val viewing = openChat == msg.chatId
        db.chats().touch(msg.chatId, maxOf(msg.createdAt, System.currentTimeMillis()), preview(msg), if (viewing || msg.chatId == PUBLIC_CHAT) 0 else 1)
        if (!viewing && msg.chatId != PUBLIC_CHAT) {
            val chat = db.chats().chat(msg.chatId)
            val title = if (chat?.type == ChatType.GROUP) "${msg.senderName} · ${chat.title}" else (chat?.title ?: msg.senderName)
            Notifier.message(msg.chatId, title, preview(msg))
        }
    }

    fun preview(m: Message): String = when (m.kind) {
        MsgKind.IMAGE -> "Photo"
        MsgKind.VOICE -> "Voice note"
        MsgKind.FILE -> "File: ${m.fileName ?: "file"}"
        else -> m.body.take(120)
    }

    private suspend fun expiryFor(chatId: String): Long? {
        val s = db.chats().chat(chatId)?.disappearSeconds ?: 0
        return if (s > 0) System.currentTimeMillis() + s * 1000 else null
    }

    private suspend fun syncDisappear(chatId: String, seconds: Long, name: String) {
        val chat = db.chats().chat(chatId) ?: return
        if (chat.disappearSeconds == seconds) return
        db.chats().setDisappear(chatId, seconds)
        systemMessage(chatId, "$name set disappearing messages to ${disappearLabel(seconds).lowercase()}.")
    }

    fun disappearLabel(seconds: Long) = when (seconds) {
        0L -> "Off"
        3600L -> "1 hour"
        86_400L -> "1 day"
        604_800L -> "1 week"
        else -> "${seconds / 60} minutes"
    }

    private suspend fun ensureDirectChat(hash: String, title: String) {
        if (db.chats().chat(hash) == null) db.chats().upsert(Chat(hash, ChatType.DIRECT, title, lastAt = System.currentTimeMillis()))
    }

    private suspend fun ensurePublicChat() {
        if (db.chats().chat(PUBLIC_CHAT) == null) db.chats().upsert(Chat(PUBLIC_CHAT, ChatType.PUBLIC, "Nearby room"))
    }

    private suspend fun systemMessage(chatId: String, text: String) {
        val now = System.currentTimeMillis()
        db.chats().insert(Message(Crypto.randomId(), chatId, "", "", false, MsgKind.SYSTEM, text, now, MsgStatus.RECEIVED, expiresAt = null))
        db.chats().touch(chatId, now, text, 0)
    }

    fun myName(): String = Prefs.profile.value?.name ?: "Someone"

    // ---- sending ---------------------------------------------------------------------------

    private fun requireNode(): MeshNode {
        node?.let { return it }
        val identity = KeyVault.load() ?: throw IllegalStateException("No profile yet")
        return MeshNode(identity, link = { peer, bytes ->
            (transport ?: throw IllegalStateException("radio off")).sendFrame(peer, NearbyTransport.FRAME_ENVELOPE, bytes)
        }, groupKey = { groupKeys[it] }).also {
            it.listener = this
            restoreQueue(it)
            node = it
        }
    }

    private fun sendDirectPayload(c: Contact, payload: ByteArray, id: String = Crypto.randomId()): String =
        requireNode().sendDirect(Protocol.unb64(c.xPub), Protocol.unb64(c.edPub), payload, id)

    /** Send a text to a chat. Returns an error to show, or null. */
    suspend fun sendText(chatId: String, text: String): String? = withContext(serial) {
        val body = text.trim()
        if (body.isEmpty()) return@withContext null
        val chat = db.chats().chat(chatId) ?: return@withContext "This chat no longer exists."
        val id = Crypto.randomId()
        val now = System.currentTimeMillis()
        val payload = when (chat.type) {
            ChatType.PUBLIC -> Protocol.obj(Protocol.PUBLIC, "n" to myName(), "b" to body.take(2_000))
            ChatType.DIRECT -> Protocol.obj(Protocol.TEXT, "n" to myName(), "b" to body, "d" to chat.disappearSeconds)
            else -> Protocol.obj(Protocol.TEXT, "n" to myName(), "b" to body)
        }
        val me = KeyVault.load()?.hash ?: ""
        db.chats().insert(Message(id, chatId, me, myName(), true, MsgKind.TEXT, body, now, MsgStatus.SENDING, expiresAt = expiryFor(chatId)))
        db.chats().touch(chatId, now, body.take(120), 0)
        try {
            when (chat.type) {
                ChatType.PUBLIC -> requireNode().sendPublic(payload, id)
                ChatType.GROUP -> requireNode().sendGroup(chatId, payload, id)
                else -> {
                    val c = db.contacts().contact(chatId) ?: return@withContext "This contact was removed."
                    sendDirectPayload(c, payload, id)
                }
            }
            null
        } catch (e: Exception) {
            db.chats().raiseStatus(id, MsgStatus.FAILED)
            e.message ?: "Could not send"
        }
    }

    /** Share a photo, file or voice note. Returns an error to show, or null. */
    suspend fun sendFile(chatId: String, uri: Uri, forceKind: Int? = null): String? = withContext(serial) {
        val chat = db.chats().chat(chatId) ?: return@withContext "This chat no longer exists."
        if (chat.type == ChatType.PUBLIC) return@withContext "The Nearby room is text only."
        val cr = ctx.contentResolver
        var name = uri.lastPathSegment ?: "file"
        var size = -1L
        try {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getString(0)?.let { name = it }
                    if (!c.isNull(1)) size = c.getLong(1)
                }
            }
        } catch (_: Exception) {
        }
        val mime = cr.getType(uri) ?: if (uri.scheme == "file") "audio/mp4" else "application/octet-stream"
        val kind = forceKind ?: if (mime.startsWith("image/")) MsgKind.IMAGE else MsgKind.FILE
        val endpoint = if (chat.type == ChatType.DIRECT) endpointFor(chatId) else null
        val limit = if (endpoint != null) Protocol.MAX_DIRECT_FILE else Protocol.MAX_MESH_FILE
        if (size > limit) return@withContext tooBig(endpoint != null)
        val bytes = try {
            (cr.openInputStream(uri) ?: return@withContext "Could not open the file.").use { it.readBytesCapped(limit) }
                ?: return@withContext tooBig(endpoint != null)
        } catch (e: Exception) {
            return@withContext "Could not read the file: ${e.message}"
        }
        val id = Crypto.randomId()
        val local = File(mediaDir(), "${id.take(12)}-${safeName(name)}").also { it.writeBytes(bytes) }
        val me = KeyVault.load()?.hash ?: ""
        val now = System.currentTimeMillis()
        val msg = Message(
            id, chatId, me, myName(), true, kind, "", now, MsgStatus.SENDING, local.absolutePath, name, bytes.size.toLong(), mime,
            expiresAt = expiryFor(chatId),
        )
        db.chats().insert(msg)
        db.chats().touch(chatId, now, preview(msg), 0)
        try {
            if (endpoint != null) {
                // Direct range: one encrypted FILE payload, the key travels in an encrypted offer.
                val key = Crypto.random(32)
                val enc = File(ctx.cacheDir, "out-$id.bin").also { it.writeBytes(Crypto.aesSeal(key, bytes, byteArrayOf())) }
                val t = transport ?: throw IllegalStateException("radio off")
                val payload = t.prepareFile(enc)
                val contact = db.contacts().contact(chatId) ?: return@withContext "This contact was removed."
                sendDirectPayload(
                    contact,
                    Protocol.obj(
                        Protocol.FILE_OFFER, "n" to myName(), "pid" to payload.id, "key" to Protocol.b64(key), "name" to name,
                        "mime" to mime, "size" to bytes.size, "kind" to kind,
                    ),
                    id,
                )
                t.sendPayload(endpoint, payload)
                scope.launch { delay(10 * 60_000); enc.delete() }
            } else {
                // Through the mesh: chunks small enough for one radio frame each.
                val chunks = bytes.toList().chunked(Protocol.CHUNK_SIZE)
                val n = requireNode()
                val contact = if (chat.type == ChatType.DIRECT) db.contacts().contact(chatId) ?: return@withContext "This contact was removed." else null
                chunks.forEachIndexed { i, part ->
                    val p = Protocol.obj(
                        Protocol.CHUNK, "n" to myName(), "fid" to id, "i" to i, "c" to chunks.size, "name" to name, "mime" to mime,
                        "kind" to kind, "data" to Protocol.b64(part.toByteArray()),
                    )
                    val envId = Crypto.randomId()
                    chunkOwner[envId] = id
                    if (contact != null) sendDirectPayload(contact, p, envId) else n.sendGroup(chatId, p, envId)
                }
            }
            null
        } catch (e: Exception) {
            Log.w(TAG, "send file failed", e)
            db.chats().raiseStatus(id, MsgStatus.FAILED)
            e.message ?: "Could not send the file"
        }
    }

    private fun tooBig(direct: Boolean) =
        if (direct) "Files up to 25 MB can be sent to someone in direct range."
        else "Through the mesh, files are limited to 5 MB. Get within direct range to send bigger files."

    private fun InputStream.readBytesCapped(limit: Long): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = read(buf)
            if (n < 0) break
            total += n
            if (total > limit) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    /** Send a call control message to a contact. */
    fun sendCallSignal(hash: String, payload: ByteArray) {
        scope.launch(serial) {
            val c = db.contacts().contact(hash) ?: return@launch
            try {
                sendDirectPayload(c, payload)
            } catch (e: Exception) {
                Log.w(TAG, "call signal failed", e)
            }
        }
    }

    fun sendStream(endpoint: String, pfd: ParcelFileDescriptor) {
        transport?.sendStream(endpoint, pfd)
    }

    // ---- contacts and groups ---------------------------------------------------------------

    /** Add a contact from a scanned QR code: verified, because the keys came straight from their screen. */
    suspend fun addFromQr(card: QrCard): String? = withContext(serial) {
        val me = KeyVault.load() ?: return@withContext "Create your profile first."
        if (card.hash == me.hash) return@withContext "That is your own code."
        val existing = db.contacts().contact(card.hash)
        val contact = existing?.copy(verified = true, name = existing.name.ifEmpty { card.name })
            ?: Contact(card.hash, card.name, Protocol.b64(card.xPub), Protocol.b64(card.edPub), verified = true)
        db.contacts().upsert(contact)
        db.contacts().deleteRequest(card.hash)
        ensureDirectChat(card.hash, contact.name)
        if (existing == null) systemMessage(card.hash, "Verified by QR code. Messages are end-to-end encrypted.")
        try {
            val p = Prefs.profile.value
            sendDirectPayload(contact, Protocol.obj(Protocol.ACCEPT, "n" to myName(), "c" to (p?.color ?: 0), "em" to (p?.emoji ?: "")))
        } catch (_: Exception) {
        }
        null
    }

    suspend fun requestContact(peer: Peer) = withContext(serial) {
        val p = Prefs.profile.value
        db.contacts().upsertRequest(ContactRequest(peer.hash, peer.name, Protocol.b64(peer.xPub), Protocol.b64(peer.edPub), incoming = false))
        requireNode().sendDirect(peer.xPub, peer.edPub, Protocol.obj(Protocol.REQUEST, "n" to myName(), "c" to (p?.color ?: 0), "em" to (p?.emoji ?: "")))
    }

    suspend fun acceptRequest(hash: String) = withContext(serial) {
        val r = db.contacts().request(hash) ?: return@withContext
        val c = Contact(r.hash, r.name, r.xPub, r.edPub, verified = false)
        db.contacts().upsert(c)
        db.contacts().deleteRequest(hash)
        ensureDirectChat(hash, r.name)
        systemMessage(hash, "You accepted ${r.name}. Scan each other's QR codes to verify.")
        val p = Prefs.profile.value
        try {
            sendDirectPayload(c, Protocol.obj(Protocol.ACCEPT, "n" to myName(), "c" to (p?.color ?: 0), "em" to (p?.emoji ?: "")))
        } catch (_: Exception) {
        }
    }

    suspend fun declineRequest(hash: String) = withContext(serial) { db.contacts().deleteRequest(hash) }

    suspend fun deleteContact(hash: String) = withContext(serial) {
        db.contacts().delete(hash)
        deleteChatNow(hash)
    }

    /** Create a group and send its key to every member, encrypted to each member's public key. */
    suspend fun createGroup(title: String, memberHashes: List<String>): String = withContext(serial) {
        val me = KeyVault.load() ?: throw IllegalStateException("No profile")
        val gid = Crypto.randomId()
        val key = Crypto.random(32)
        val contacts = memberHashes.mapNotNull { db.contacts().contact(it) }
        val members = JSONArray().put(
            JSONObject().put("h", me.hash).put("n", myName()).put("x", Protocol.b64(me.xPub)).put("e", Protocol.b64(me.edPub)),
        )
        contacts.forEach { members.put(JSONObject().put("h", it.hash).put("n", it.name).put("x", it.xPub).put("e", it.edPub)) }
        groupKeys[gid] = key
        db.chats().upsert(Chat(gid, ChatType.GROUP, title, Protocol.b64(key), members.toString(), lastAt = System.currentTimeMillis()))
        systemMessage(gid, "You created \"$title\" with ${contacts.joinToString { it.name }}.")
        val invite = Protocol.obj(Protocol.GROUP_INVITE, "n" to myName(), "g" to gid, "k" to Protocol.b64(key), "title" to title, "m" to members)
        contacts.forEach {
            try {
                sendDirectPayload(it, invite)
            } catch (_: Exception) {
            }
        }
        gid
    }

    suspend fun markRead(chatId: String) = withContext(serial) {
        db.chats().markRead(chatId)
        Notifier.cancel(chatId)
    }

    suspend fun setDisappearing(chatId: String, seconds: Long) = withContext(serial) {
        db.chats().setDisappear(chatId, seconds)
        systemMessage(chatId, "Disappearing messages: ${disappearLabel(seconds).lowercase()}.")
    }

    suspend fun deleteChat(chatId: String) = withContext(serial) { deleteChatNow(chatId) }

    private suspend fun deleteChatNow(chatId: String) {
        db.chats().allMessages(chatId).forEach { m -> m.filePath?.let { File(it).delete() } }
        db.chats().deleteMessages(chatId)
        if (chatId == PUBLIC_CHAT) {
            db.chats().touch(chatId, 0, "", 0)
        } else {
            db.chats().delete(chatId)
            groupKeys.remove(chatId)
        }
        Notifier.cancel(chatId)
    }

    suspend fun exportText(chatId: String): String = withContext(serial) {
        val chat = db.chats().chat(chatId)
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
        buildString {
            appendLine("Nearchat export: ${chat?.title ?: chatId}")
            appendLine("Exported ${fmt.format(java.util.Date())}")
            appendLine()
            for (m in db.chats().allMessages(chatId)) {
                val who = when {
                    m.kind == MsgKind.SYSTEM -> "·"
                    m.outgoing -> "You"
                    else -> m.senderName
                }
                appendLine("[${fmt.format(java.util.Date(m.createdAt))}] $who: ${if (m.kind == MsgKind.TEXT || m.kind == MsgKind.SYSTEM) m.body else preview(m)}")
            }
        }
    }

    // ---- housekeeping ----------------------------------------------------------------------

    suspend fun housekeeping() = withContext(serial) {
        val now = System.currentTimeMillis()
        val expired = db.chats().expired(now)
        if (expired.isNotEmpty()) {
            expired.forEach { m -> m.filePath?.let { File(it).delete() } }
            db.chats().deleteExpired(now)
            expired.map { it.chatId }.distinct().forEach { chatId ->
                val last = db.chats().lastMessage(chatId)
                db.chats().touch(chatId, last?.createdAt ?: 0, last?.let { preview(it) } ?: "", 0)
            }
        }
        assembler.prune(now)
        node?.let {
            it.router.prune()
            if (it.router.dirty) saveQueue(it)
        }
    }

    private fun queueFile() = File(ctx.filesDir, "mesh-queue.bin")

    private fun saveQueue(n: MeshNode) {
        try {
            val items = n.router.snapshot()
            val tmp = File(ctx.filesDir, "mesh-queue.tmp")
            DataOutputStream(tmp.outputStream().buffered()).use { out ->
                out.writeInt(items.size)
                for ((env, own) in items) {
                    val b = env.encode()
                    out.writeBoolean(own)
                    out.writeInt(b.size)
                    out.write(b)
                }
            }
            tmp.renameTo(queueFile())
        } catch (e: Exception) {
            Log.w(TAG, "queue save failed", e)
        }
    }

    private fun restoreQueue(n: MeshNode) {
        val f = queueFile()
        if (!f.exists()) return
        try {
            val items = mutableListOf<Pair<Envelope, Boolean>>()
            DataInputStream(FileInputStream(f).buffered()).use { input ->
                repeat(input.readInt()) {
                    val own = input.readBoolean()
                    val b = ByteArray(input.readInt()).also { input.readFully(it) }
                    Envelope.decode(b)?.let { items += it to own }
                }
            }
            n.router.restore(items)
        } catch (e: Exception) {
            Log.w(TAG, "queue restore failed", e)
        }
    }

    /** Persist the queue right away (when the service stops). */
    fun flush() {
        node?.let { saveQueue(it) }
    }
}
