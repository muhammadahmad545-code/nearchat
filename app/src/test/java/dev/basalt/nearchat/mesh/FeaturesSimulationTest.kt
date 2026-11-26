package dev.basalt.nearchat.mesh

import dev.basalt.nearchat.core.MessageOps
import dev.basalt.nearchat.core.Protocol
import dev.basalt.nearchat.core.Reactions
import dev.basalt.nearchat.core.Sos
import dev.basalt.nearchat.core.hopsFor
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The 1.1 message operations (reply, react, edit, delete, seen) carried as envelopes through
 * A - B - C, applied on C with the same rules the app uses.
 */
class FeaturesSimulationTest {
    data class Msg(val id: String, val sender: String, var body: String, val createdAt: Long, val replyTo: String? = null,
                   var edited: Boolean = false, var deleted: Boolean = false, var reactions: String? = null)

    /** Minimal in-memory chat store using MessageOps / Reactions, like Mesh does with Room. */
    class Store {
        val msgs = LinkedHashMap<String, Msg>()
        val seen = mutableSetOf<String>()

        fun apply(m: Incoming) {
            val o = Protocol.parse(m.app) ?: return
            when (o.getString("t")) {
                Protocol.TEXT -> msgs[m.id] = Msg(m.id, m.senderHash, o.getString("b"), m.createdAt, o.optString("r").ifEmpty { null })
                Protocol.REACT -> msgs[o.getString("m")]?.let { it.reactions = Reactions.apply(it.reactions, m.senderHash, o.optString("e")) }
                Protocol.EDIT -> msgs[o.getString("m")]?.let {
                    if (MessageOps.acceptChange(it.sender, it.createdAt, m.senderHash, m.createdAt)) { it.body = o.getString("b"); it.edited = true }
                }
                Protocol.DELETE -> msgs[o.getString("m")]?.let {
                    if (MessageOps.acceptChange(it.sender, it.createdAt, m.senderHash, m.createdAt)) { it.body = ""; it.deleted = true }
                }
                Protocol.SEEN -> { val a = o.getJSONArray("ids"); for (i in 0 until a.length()) seen += a.getString(i) }
            }
        }
    }

    private fun setup(): Triple<FakeNetwork, Map<String, FakeNetwork.Phone>, Map<String, Store>> {
        val net = FakeNetwork()
        val names = listOf("A", "B", "C")
        names.forEach { net.phone(it) }
        net.connect("A", "B"); net.connect("B", "C"); net.run()
        val stores = names.associateWith { Store() }
        names.forEach { n ->
            val phone = net.phones.getValue(n)
            phone.node.listener = object : NodeListener {
                override fun onMessage(m: Incoming): Boolean { phone.inbox += m; stores.getValue(n).apply(m); return true }
                override fun onDelivered(id: String, hops: Int) { phone.delivered += id; phone.hops += hops }
            }
        }
        return Triple(net, net.phones, stores)
    }

    private fun FakeNetwork.Phone.send(to: FakeNetwork.Phone, type: String, vararg pairs: Pair<String, Any?>) =
        node.sendDirect(to.identity.xPub, to.identity.edPub, Protocol.obj(type, *pairs))

    @Test fun replyReactEditDeleteAndSeenCrossTheMesh() {
        val (net, p, s) = setup()
        val a = p.getValue("A"); val c = p.getValue("C"); val store = s.getValue("C")
        val first = a.send(c, Protocol.TEXT, "b" to "Lunch at 1?")
        net.run()
        // C replies to A, then A's reply chain and reactions.
        val reply = c.send(a, Protocol.TEXT, "b" to "Yes!", "r" to first, "rp" to "Lunch at 1?")
        net.run()
        assertEquals(first, s.getValue("A").msgs.getValue(reply).replyTo)

        a.send(c, Protocol.REACT, "m" to first, "e" to "👍") // reacting to own message is allowed
        c.send(a, Protocol.REACT, "m" to first, "e" to "❤️")
        net.run()
        assertEquals(listOf("👍" to 1), Reactions.summary(store.msgs.getValue(first).reactions))

        net.now += 5 * 60_000
        a.send(c, Protocol.EDIT, "m" to first, "b" to "Lunch at 2?")
        net.run()
        assertEquals("Lunch at 2?", store.msgs.getValue(first).body)
        assertTrue(store.msgs.getValue(first).edited)

        c.send(a, Protocol.SEEN, "ids" to org.json.JSONArray(listOf(first)))
        net.run()
        assertTrue(first in s.getValue("A").seen)

        a.send(c, Protocol.DELETE, "m" to first)
        net.run()
        assertTrue(store.msgs.getValue(first).deleted)
        assertEquals("", store.msgs.getValue(first).body)
        assertEquals(2, a.hops.last()) // the ack came back over B
    }

    @Test fun changesFromAnotherSenderOrTooLateAreIgnored() {
        val (net, p, s) = setup()
        val a = p.getValue("A"); val b = p.getValue("B"); val c = p.getValue("C"); val store = s.getValue("C")
        val id = a.send(c, Protocol.TEXT, "b" to "original")
        net.run()
        b.send(c, Protocol.EDIT, "m" to id, "b" to "forged by B")
        b.send(c, Protocol.DELETE, "m" to id)
        net.run()
        assertEquals("original", store.msgs.getValue(id).body)
        assertFalse(store.msgs.getValue(id).deleted)
        net.now += 16 * 60_000 + 3 * 60_000
        a.send(c, Protocol.EDIT, "m" to id, "b" to "too late")
        net.run()
        assertEquals("original", store.msgs.getValue(id).body)
    }

    @Test fun sosTravelsTenHopsWhereChatStopsAtSix() {
        val net = FakeNetwork()
        val names = (0..10).map { "P$it" }
        names.forEach { net.phone(it) }
        names.zipWithNext().forEach { (x, y) -> net.connect(x, y) }
        net.run()
        val first = net.phones.getValue("P0")
        val far = net.phones.getValue("P9") // 9 hops away
        first.node.sendDirect(far.identity.xPub, far.identity.edPub, Protocol.obj(Protocol.TEXT, "b" to "chat"))
        first.node.sendDirect(far.identity.xPub, far.identity.edPub, Protocol.obj(Protocol.SOS, "n" to "P0", "h0" to Sos.TTL), ttl = Sos.TTL)
        first.node.sendPublic(Protocol.obj(Protocol.SOS, "n" to "P0", "h0" to Sos.TTL), ttl = Sos.TTL)
        net.run()
        val got = far.inbox.map { JSONObject(String(it.app)).getString("t") }
        assertEquals(listOf(Protocol.SOS, Protocol.SOS), got)
        val direct = far.inbox.first { it.scope == Scope.Direct }
        assertEquals(9, hopsFor(Sos.TTL, direct.ttl))
        // The public SOS reached everyone within 10 hops.
        assertTrue(net.phones.getValue("P10").inbox.any { it.scope == Scope.Public })
    }
}
