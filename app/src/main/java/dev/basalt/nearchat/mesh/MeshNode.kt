package dev.basalt.nearchat.mesh

enum class Scope { Direct, Group, Public }

/** A verified message for this phone. [app] is the application payload (JSON text in the app). */
class Incoming(
    val id: String,
    val scope: Scope,
    val to: String,
    val senderHash: String,
    val senderXPub: ByteArray,
    val senderEdPub: ByteArray,
    val createdAt: Long,
    val app: ByteArray,
    val viaPeer: String,
    /** Hops left when it arrived; with the sender's starting ttl this gives the hop count. */
    val ttl: Int = Envelope.DEFAULT_TTL,
)

interface NodeListener {
    /** Return true to send a delivery ack (direct messages only). */
    fun onMessage(m: Incoming): Boolean

    /** [hops] is how many phones the ack crossed on its way back (1 = direct). */
    fun onDelivered(id: String, hops: Int) {}
    fun onHandedOff(id: String) {}
    fun onRelayed() {}
}

/**
 * One phone in the mesh: seals, signs, routes and opens envelopes. Pure Kotlin.
 *
 * Plaintext layout inside every envelope: senderXPub(32) | senderEdPub(32) | app payload.
 * Ack body (not secret): ackedId(16) | ackerXPub(32) | ackerEdPub(32).
 */
class MeshNode(
    val identity: Identity,
    link: MeshLink,
    private val groupKey: (groupId: String) -> ByteArray?,
    private val clock: () -> Long = System::currentTimeMillis,
    maxQueueBytes: Long = 24L * 1024 * 1024,
) {
    var listener: NodeListener? = null

    val router = MeshRouter(
        link = link,
        isForMe = { it == identity.hash || it == Envelope.PUBLIC_TO || groupKey(it) != null },
        isOnlyForMe = { it == identity.hash },
        clock = clock,
        maxQueueBytes = maxQueueBytes,
    )

    init {
        router.listener = object : RouterListener {
            override fun onEnvelope(env: Envelope, viaPeer: String) = handle(env, viaPeer)
            override fun onHandedOff(id: String) {
                listener?.onHandedOff(id)
            }

            override fun onRelayed() {
                listener?.onRelayed()
            }
        }
    }

    private fun senderBlock() = identity.xPub + identity.edPub

    private fun build(kind: Int, to: String, ttl: Int, id: String, seal: (aad: ByteArray) -> ByteArray): Envelope {
        val draft = Envelope(id, kind, identity.hash, to, ttl, clock(), ByteArray(0))
        val body = seal(draft.header())
        val env = Envelope(id, kind, identity.hash, to, ttl, draft.createdAt, body)
        return env.withSig(identity.sign(env.signedBytes()))
    }

    /** End-to-end encrypted message to one person. Returns the envelope id. */
    fun sendDirect(recipientXPub: ByteArray, recipientEdPub: ByteArray, app: ByteArray, id: String = Crypto.randomId(), ttl: Int = Envelope.DEFAULT_TTL): String {
        val to = Crypto.keyHash(recipientXPub, recipientEdPub)
        val env = build(Envelope.KIND_DIRECT, to, ttl, id) { aad -> Crypto.sealDirect(recipientXPub, senderBlock() + app, aad) }
        router.originate(env)
        return env.id
    }

    /** Message to a group, encrypted with the group key every member holds. */
    fun sendGroup(groupId: String, app: ByteArray, id: String = Crypto.randomId(), ttl: Int = Envelope.DEFAULT_TTL): String {
        val key = requireNotNull(groupKey(groupId)) { "Not a member of $groupId" }
        val env = build(Envelope.KIND_GROUP, groupId, ttl, id) { aad -> Crypto.aesSeal(key, senderBlock() + app, aad) }
        router.originate(env)
        return env.id
    }

    /** Public, signed but unencrypted broadcast for everyone around (the Nearby room). */
    fun sendPublic(app: ByteArray, id: String = Crypto.randomId(), ttl: Int = Envelope.DEFAULT_TTL): String {
        val env = build(Envelope.KIND_PUBLIC, Envelope.PUBLIC_TO, ttl, id) { senderBlock() + app }
        router.originate(env)
        return env.id
    }

    /** Tell [toHash] that [ackedId] arrived. Travels back through the mesh like any envelope. */
    fun sendAck(toHash: String, ackedId: String) {
        val body = Hex.decode(ackedId) + identity.xPub + identity.edPub
        val env = build(Envelope.KIND_ACK, toHash, Envelope.DEFAULT_TTL, Crypto.randomId()) { body }
        router.originate(env)
    }

    fun receive(peer: String, bytes: ByteArray) = router.receive(peer, bytes)

    private fun handle(env: Envelope, viaPeer: String) {
        when (env.kind) {
            Envelope.KIND_ACK -> {
                if (env.to != identity.hash || env.body.size < 80) return
                val x = env.body.copyOfRange(16, 48)
                val ed = env.body.copyOfRange(48, 80)
                if (Crypto.keyHash(x, ed) != env.from || !Crypto.verify(ed, env.sig, env.signedBytes())) return
                listener?.onDelivered(Hex.encode(env.body.copyOfRange(0, 16)), (Envelope.DEFAULT_TTL - env.ttl + 1).coerceAtLeast(1))
            }
            Envelope.KIND_DIRECT -> {
                if (env.to != identity.hash) return
                val plain = Crypto.openDirect(identity.xPriv, env.body, env.header()) ?: return
                val m = verified(env, plain, Scope.Direct, viaPeer) ?: return
                if (listener?.onMessage(m) == true) sendAck(m.senderHash, env.id)
            }
            Envelope.KIND_GROUP -> {
                val key = groupKey(env.to) ?: return
                val plain = Crypto.aesOpen(key, env.body, env.header()) ?: return
                val m = verified(env, plain, Scope.Group, viaPeer) ?: return
                if (m.senderHash == identity.hash) return
                listener?.onMessage(m)
            }
            Envelope.KIND_PUBLIC -> {
                val m = verified(env, env.body, Scope.Public, viaPeer) ?: return
                if (m.senderHash == identity.hash) return
                listener?.onMessage(m)
            }
        }
    }

    private fun verified(env: Envelope, plain: ByteArray, scope: Scope, viaPeer: String): Incoming? {
        if (plain.size < 64) return null
        val x = plain.copyOfRange(0, 32)
        val ed = plain.copyOfRange(32, 64)
        if (Crypto.keyHash(x, ed) != env.from) return null
        if (!Crypto.verify(ed, env.sig, env.signedBytes())) return null
        return Incoming(env.id, scope, env.to, env.from, x, ed, env.createdAt, plain.copyOfRange(64, plain.size), viaPeer, env.ttl)
    }
}
