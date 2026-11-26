package dev.basalt.nearchat.mesh

/** Sends raw envelope bytes to one directly connected peer. Implemented by Nearby Connections (or a fake in tests). */
fun interface MeshLink {
    fun send(peer: String, bytes: ByteArray)
}

interface RouterListener {
    /** An envelope addressed to this phone (its key hash, a group it belongs to, or the public room). */
    fun onEnvelope(env: Envelope, viaPeer: String)

    /** One of our own envelopes was handed to at least one neighbour for the first time. */
    fun onHandedOff(id: String) {}

    /** An envelope for someone else was taken on to pass along. */
    fun onRelayed() {}
}

/**
 * Store-and-forward flooding router.
 *
 * - Every envelope id is processed once (dedupe), for 48 hours.
 * - Envelopes not exclusively for this phone are forwarded to every other neighbour with ttl - 1,
 *   until ttl reaches 1.
 * - Envelopes are queued (size-capped, 48 h) and offered to every neighbour that connects later,
 *   so a message can travel with people who walk between groups.
 * - A delivery ack (kind ACK, body starts with the acked id) removes the acked envelope from
 *   every queue it passes through.
 *
 * Pure Kotlin and thread-safe, so it can be tested without Android.
 */
class MeshRouter(
    private val link: MeshLink,
    private val isForMe: (to: String) -> Boolean,
    private val isOnlyForMe: (to: String) -> Boolean,
    private val clock: () -> Long = System::currentTimeMillis,
    val maxQueueBytes: Long = 24L * 1024 * 1024,
    val maxAgeMs: Long = 48L * 60 * 60 * 1000,
    private val maxSeen: Int = 50_000,
) {
    var listener: RouterListener? = null

    private class Entry(val env: Envelope, val own: Boolean, val sentTo: MutableSet<String>, var handedOff: Boolean = false)

    private val peers = LinkedHashSet<String>()
    private val seen = LinkedHashMap<String, Long>()
    private val queue = LinkedHashMap<String, Entry>()
    private var queueBytes = 0L

    /** True when the queue changed since the last [snapshot]. */
    @Volatile var dirty = false
        private set

    @Synchronized fun peers(): List<String> = peers.toList()

    @Synchronized fun queuedIds(): List<String> = queue.keys.toList()

    /** Our own direct messages still waiting for a delivery ack (group and public ones are never acked). */
    @Synchronized fun ownWaiting(): Int = queue.values.count { it.own && it.env.kind == Envelope.KIND_DIRECT }

    /** Envelopes held for other people. */
    @Synchronized fun carriedForOthers(): Int = queue.values.count { !it.own }

    /** Envelopes for other people this phone took on since it started. */
    @Volatile var relayed = 0L
        private set

    @Synchronized fun queueBytes(): Long = queueBytes

    @Synchronized fun hasSeen(id: String) = seen.containsKey(id)

    @Synchronized
    fun peerConnected(peer: String) {
        peers += peer
        prune()
        // Offer everything queued that this neighbour has not had from us yet.
        for (e in queue.values.toList()) sendTo(peer, e)
    }

    @Synchronized
    fun peerDisconnected(peer: String) {
        peers -= peer
    }

    /** Send an envelope this phone created. It is queued until delivered (ack) or expired. */
    @Synchronized
    fun originate(env: Envelope) {
        prune()
        markSeen(env.id)
        if (env.kind == Envelope.KIND_ACK) dropAcked(env)
        val e = enqueue(env, own = true, from = null) ?: return
        for (p in peers.toList()) sendTo(p, e)
    }

    /** Bytes arrived from a neighbour. */
    @Synchronized
    fun receive(fromPeer: String, bytes: ByteArray) {
        val env = Envelope.decode(bytes) ?: return
        val now = clock()
        if (env.createdAt + maxAgeMs < now || env.createdAt > now + maxAgeMs) return
        if (seen.containsKey(env.id)) {
            // The neighbour already has it; never send it back to them.
            queue[env.id]?.sentTo?.add(fromPeer)
            return
        }
        markSeen(env.id)
        if (env.kind == Envelope.KIND_ACK) dropAcked(env)
        if (isForMe(env.to)) listener?.onEnvelope(env, fromPeer)
        if (isOnlyForMe(env.to) || env.ttl <= 1) return
        val fwd = env.withTtl(env.ttl - 1)
        val e = enqueue(fwd, own = false, from = fromPeer) ?: return
        if (!isForMe(env.to)) {
            relayed++
            listener?.onRelayed()
        }
        for (p in peers.toList()) sendTo(p, e)
    }

    /** Drop expired envelopes and seen ids. */
    @Synchronized
    fun prune() {
        val cutoff = clock() - maxAgeMs
        val it = queue.entries.iterator()
        while (it.hasNext()) {
            val e = it.next().value
            if (e.env.createdAt < cutoff) {
                queueBytes -= e.env.size
                it.remove()
                dirty = true
            }
        }
        val s = seen.entries.iterator()
        while (s.hasNext()) if (s.next().value < cutoff) s.remove()
    }

    /** Queue contents for persistence across restarts. */
    @Synchronized
    fun snapshot(): List<Pair<Envelope, Boolean>> {
        dirty = false
        return queue.values.map { it.env to it.own }
    }

    @Synchronized
    fun restore(items: List<Pair<Envelope, Boolean>>) {
        for ((env, own) in items) {
            if (seen.containsKey(env.id)) continue
            markSeen(env.id)
            enqueue(env, own, null)
        }
        prune()
        dirty = false
    }

    private fun markSeen(id: String) {
        seen[id] = clock()
        while (seen.size > maxSeen) seen.remove(seen.keys.first())
    }

    private fun dropAcked(ack: Envelope) {
        if (ack.body.size < 16) return
        val acked = Hex.encode(ack.body.copyOfRange(0, 16))
        queue.remove(acked)?.let { queueBytes -= it.env.size; dirty = true }
        // Remember it, so a late copy of the delivered envelope is not spread again.
        markSeen(acked)
    }

    private fun enqueue(env: Envelope, own: Boolean, from: String?): Entry? {
        if (env.size > maxQueueBytes) return null
        val e = Entry(env, own, if (from != null) mutableSetOf(from) else mutableSetOf())
        queue[env.id] = e
        queueBytes += env.size
        dirty = true
        // Size cap: evict the oldest relayed envelopes first, then our own.
        while (queueBytes > maxQueueBytes && queue.size > 1) {
            val victim = queue.entries.firstOrNull { !it.value.own && it.key != env.id }
                ?: queue.entries.first { it.key != env.id }
            queueBytes -= victim.value.env.size
            queue.remove(victim.key)
        }
        return e
    }

    private fun sendTo(peer: String, e: Entry) {
        if (peer in e.sentTo) return
        if (e.env.createdAt + maxAgeMs < clock()) return
        e.sentTo += peer
        try {
            link.send(peer, e.env.encode())
        } catch (_: Exception) {
            e.sentTo -= peer
            return
        }
        if (e.own && !e.handedOff) {
            e.handedOff = true
            listener?.onHandedOff(e.env.id)
        }
    }
}
