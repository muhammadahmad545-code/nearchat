package dev.basalt.nearchat.mesh

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Simulates phones connected in a line (A - B - C ...) with an in-memory transport.
 * Frames are queued and delivered in order by [FakeNetwork.run], like radio callbacks would.
 */
class FakeNetwork {
    var now = 1_700_000_000_000L
    val phones = LinkedHashMap<String, Phone>()
    private val links = mutableSetOf<Pair<String, String>>()
    private val inFlight = ArrayDeque<Triple<String, String, ByteArray>>()
    var framesSent = 0

    inner class Phone(val name: String, val groups: MutableMap<String, ByteArray> = mutableMapOf()) : NodeListener {
        val identity = Identity.generate()
        val inbox = mutableListOf<Incoming>()
        val delivered = mutableListOf<String>()
        val handedOff = mutableListOf<String>()
        val node = MeshNode(
            identity,
            link = { peer, bytes ->
                require(linked(name, peer)) { "$name is not connected to $peer" }
                framesSent++
                inFlight.addLast(Triple(name, peer, bytes))
            },
            groupKey = { groups[it] },
            clock = { now },
        ).also { it.listener = this }

        override fun onMessage(m: Incoming): Boolean {
            inbox += m
            return true
        }

        val hops = mutableListOf<Int>()

        override fun onDelivered(id: String, hops: Int) {
            this.hops += hops
            delivered += id
        }

        override fun onHandedOff(id: String) {
            handedOff += id
        }

        fun text() = inbox.map { String(it.app) }
    }

    fun phone(name: String) = Phone(name).also { phones[name] = it }

    private fun linked(a: String, b: String) = (a to b) in links || (b to a) in links

    fun connect(a: String, b: String) {
        links += a to b
        phones.getValue(a).node.router.peerConnected(b)
        phones.getValue(b).node.router.peerConnected(a)
    }

    fun disconnect(a: String, b: String) {
        links -= a to b
        links -= b to a
        phones.getValue(a).node.router.peerDisconnected(b)
        phones.getValue(b).node.router.peerDisconnected(a)
    }

    /** Deliver frames until the network is quiet. Frames on links that went down are lost. */
    fun run(limit: Int = 100_000) {
        var n = 0
        while (inFlight.isNotEmpty()) {
            val (from, to, bytes) = inFlight.removeFirst()
            if (linked(from, to)) phones.getValue(to).node.receive(from, bytes)
            check(++n < limit) { "network did not settle" }
        }
    }
}

class MeshSimulationTest {
    private fun chain(vararg names: String): FakeNetwork {
        val net = FakeNetwork()
        names.forEach { net.phone(it) }
        names.toList().zipWithNext().forEach { (a, b) -> net.connect(a, b) }
        net.run()
        return net
    }

    private fun FakeNetwork.Phone.sendTo(other: FakeNetwork.Phone, text: String, ttl: Int = Envelope.DEFAULT_TTL) =
        node.sendDirect(other.identity.xPub, other.identity.edPub, text.toByteArray(), ttl = ttl)

    @Test fun messageCrossesARelayAndTheAckComesBack() {
        val net = chain("A", "B", "C")
        val (a, b, c) = listOf("A", "B", "C").map { net.phones.getValue(it) }
        val id = a.sendTo(c, "hello C")
        net.run()

        assertEquals(listOf("hello C"), c.text())
        assertEquals(a.identity.hash, c.inbox.single().senderHash)
        assertEquals(Scope.Direct, c.inbox.single().scope)
        assertTrue("relay must not be able to read it", b.inbox.isEmpty())
        assertEquals(listOf(id), a.handedOff)
        assertEquals(listOf(id), a.delivered)
        // The ack cleared the delivered message from the queues along the way.
        assertFalse(id in a.node.router.queuedIds())
        assertFalse(id in b.node.router.queuedIds())
    }

    @Test fun relaysOnlySeeTheHeaderNotTheText() {
        val net = chain("A", "B", "C")
        val (a, _, c) = listOf("A", "B", "C").map { net.phones.getValue(it) }
        val captured = mutableListOf<ByteArray>()
        val spy = MeshRouter(link = { _, _ -> }, isForMe = { false }, isOnlyForMe = { false }, clock = { net.now })
        a.sendTo(c, "secret plans")
        net.phones.getValue("A").node.router.snapshot().forEach { captured += it.first.encode() }
        captured.forEach { spy.receive("A", it) }
        val raw = captured.single()
        assertFalse(String(raw, Charsets.ISO_8859_1).contains("secret plans"))
        val env = Envelope.decode(raw)!!
        assertEquals(c.identity.hash, env.to)
        assertEquals(a.identity.hash, env.from)
    }

    @Test fun duplicatesAreDeliveredOnce() {
        // A triangle gives C two paths to the same envelope.
        val net = chain("A", "B", "C")
        net.connect("A", "C")
        net.run()
        val (a, _, c) = listOf("A", "B", "C").map { net.phones.getValue(it) }
        val id = a.sendTo(c, "once")
        net.run()
        assertEquals(1, c.inbox.size)
        assertEquals(listOf(id), a.delivered)

        // Replaying the exact same frame is ignored too.
        val frame = a.node.router.snapshot().firstOrNull()?.first?.encode()
        if (frame != null) c.node.receive("A", frame)
        assertEquals(1, c.inbox.size)
    }

    @Test fun ttlLimitsHops() {
        val net = chain("A", "B", "C", "D", "E")
        val p = net.phones
        p.getValue("A").sendTo(p.getValue("E"), "too far", ttl = 3) // A->B (3), B->C (2), C->D (1): D cannot forward
        p.getValue("A").sendTo(p.getValue("D"), "just right", ttl = 3)
        net.run()
        assertTrue(p.getValue("E").inbox.isEmpty())
        assertEquals(listOf("just right"), p.getValue("D").text())
    }

    @Test fun storeAndForwardWhenTheRecipientAppearsLater() {
        val net = chain("A", "B")
        net.phone("C")
        val (a, b, c) = listOf("A", "B", "C").map { net.phones.getValue(it) }
        val id = a.sendTo(c, "see you later")
        net.run()
        assertEquals(listOf(id), a.handedOff) // in the mesh: B holds it
        assertTrue(a.delivered.isEmpty())

        // A walks away; later C comes into range of B only.
        net.disconnect("A", "B")
        net.now += 60 * 60 * 1000
        net.connect("B", "C")
        net.run()
        assertEquals(listOf("see you later"), c.text())
        assertTrue(a.delivered.isEmpty()) // the ack is waiting at B

        // A comes back near B: the queued ack reaches A.
        net.connect("A", "B")
        net.run()
        assertEquals(listOf(id), a.delivered)
        assertFalse(id in b.node.router.queuedIds())
    }

    @Test fun queuedEnvelopesExpireAfter48Hours() {
        val net = chain("A", "B")
        net.phone("C")
        val (a, b, c) = listOf("A", "B", "C").map { net.phones.getValue(it) }
        val id = a.sendTo(c, "stale")
        net.run()
        assertTrue(id in b.node.router.queuedIds())
        net.now += 49L * 60 * 60 * 1000
        net.connect("B", "C")
        net.run()
        assertTrue(c.inbox.isEmpty())
        assertFalse(id in b.node.router.queuedIds())

        // An envelope already older than 48 hours is refused outright.
        val old = Envelope(Crypto.randomId(), Envelope.KIND_PUBLIC, a.identity.hash, Envelope.PUBLIC_TO, 6, net.now - 49L * 3600_000, ByteArray(70))
        c.node.receive("B", old.encode())
        assertFalse(c.node.router.hasSeen(old.id))
    }

    @Test fun queueIsSizeCapped() {
        val net = FakeNetwork()
        val a = net.phone("A")
        val small = MeshRouter(link = { _, _ -> }, isForMe = { false }, isOnlyForMe = { false }, clock = { net.now }, maxQueueBytes = 10_000)
        repeat(20) {
            val env = Envelope(Crypto.randomId(), Envelope.KIND_PUBLIC, a.identity.hash, Envelope.PUBLIC_TO, 6, net.now, ByteArray(1000))
            small.receive("X", env.encode())
        }
        assertTrue(small.queueBytes() <= 10_000)
        assertTrue(small.queuedIds().size in 5..9)
    }

    @Test fun tamperedEnvelopesAreDropped() {
        val net = chain("A", "B")
        val (a, b) = listOf("A", "B").map { net.phones.getValue(it) }
        val captured = mutableListOf<ByteArray>()
        val node = MeshNode(a.identity, link = { _, bytes -> captured += bytes }, groupKey = { null }, clock = { net.now })
        node.router.peerConnected("B")
        node.sendDirect(b.identity.xPub, b.identity.edPub, "pay 10".toByteArray())
        val env = Envelope.decode(captured.single())!!
        val body = env.body.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        b.node.receive("A", Envelope(env.id, env.kind, env.from, env.to, env.ttl, env.createdAt, body, env.sig).encode())
        assertTrue(b.inbox.isEmpty())
        // Forged sender: a valid envelope re-signed by someone else is rejected.
        val mallory = Identity.generate()
        val forged = env.withSig(mallory.sign(env.signedBytes()))
        b.node.receive("A", Envelope(Crypto.randomId(), forged.kind, forged.from, forged.to, forged.ttl, forged.createdAt, forged.body, forged.sig).encode())
        assertTrue(b.inbox.isEmpty())
    }

    @Test fun groupMessagesReachMembersOnly() {
        val net = chain("A", "B", "C")
        val (a, b, c) = listOf("A", "B", "C").map { net.phones.getValue(it) }
        val gid = Crypto.randomId()
        val key = Crypto.random(32)
        a.groups[gid] = key
        c.groups[gid] = key
        a.node.sendGroup(gid, "group hi".toByteArray())
        net.run()
        assertEquals(listOf("group hi"), c.text())
        assertEquals(Scope.Group, c.inbox.single().scope)
        assertTrue("B relays but is not a member", b.inbox.isEmpty())
        assertTrue(a.inbox.isEmpty())
    }

    @Test fun publicRoomReachesEveryone() {
        val net = chain("A", "B", "C", "D")
        val a = net.phones.getValue("A")
        a.node.sendPublic("anyone there?".toByteArray())
        net.run()
        for (n in listOf("B", "C", "D")) assertEquals(listOf("anyone there?"), net.phones.getValue(n).text())
        assertTrue(a.inbox.isEmpty())
    }

    @Test fun envelopeRoundTrips() {
        val e = Envelope(Crypto.randomId(), Envelope.KIND_DIRECT, Crypto.randomId(), Crypto.randomId(), 5, 123456789L, byteArrayOf(1, 2, 3), Crypto.random(64))
        val d = Envelope.decode(e.encode())
        assertNotNull(d)
        assertEquals(e.id, d!!.id)
        assertEquals(e.ttl, d.ttl)
        assertArrayEquals(e.body, d.body)
        assertArrayEquals(e.sig, d.sig)
        assertNull(Envelope.decode(byteArrayOf(9, 9, 9)))
    }
}
