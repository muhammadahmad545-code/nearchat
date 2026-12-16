package dev.basalt.nearchat

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Base64
import android.util.Log
import dev.basalt.nearchat.core.KeyVault
import dev.basalt.nearchat.core.Mesh
import dev.basalt.nearchat.core.Prefs
import dev.basalt.nearchat.core.Profile
import dev.basalt.nearchat.data.Chat
import dev.basalt.nearchat.data.ChatType
import dev.basalt.nearchat.data.Contact
import dev.basalt.nearchat.data.Message
import dev.basalt.nearchat.data.MsgKind
import dev.basalt.nearchat.data.MsgStatus
import dev.basalt.nearchat.mesh.Crypto
import dev.basalt.nearchat.mesh.Identity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * Debug builds only. Fills an empty install with made-up people and chats so scripts/screenshots.sh can
 * photograph real screens, and logs the chat ids it needs to open them:
 * `adb shell am broadcast -n dev.basalt.nearchat/.DemoSeedReceiver`
 * With `--ei theme 1|2` it only switches to the light or dark theme.
 */
class DemoSeedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Mesh.init(context)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val theme = intent.getIntExtra("theme", -1)
                if (theme >= 0) Prefs.setTheme(theme) else seed()
            } catch (e: Exception) {
                Log.e(TAG, "seed failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun seed() {
        val identity = KeyVault.create()
        val me = identity.hash
        Prefs.setProfile(Profile("Ahmad", 0, "🏕️"))
        Prefs.setIntroDone()
        Prefs.setPermissionsAsked()
        Prefs.setTheme(1)

        val sana = person("Sana", 5, "🌙")
        val bilal = person("Bilal", 1, "🎧")
        val hamza = person("Hamza", 3, "⚡")
        val now = System.currentTimeMillis()
        fun ago(minutes: Int) = now - minutes * 60_000L

        chat(
            Chat(sana.hash, ChatType.DIRECT, "Sana", pinned = true),
            listOf(
                got(sana, "We just lost signal. Are you at base camp already?", ago(14)),
                sent(me, "Yes, by the red tent. No bars here either, but Nearchat works", ago(13), hops = 2),
                got(sana, "راستہ صاف ہے؟ ہم بیس منٹ میں پہنچ جائیں گے", ago(11)),
                sent(me, "Path is clear. Take the left fork at the stream.", ago(10), hops = 3)
                    .copy(reactions = JSONObject().put(sana.hash, "👍").toString()),
                got(sana, "Perfect. Keep some chai ready ☕", ago(8)),
                sent(me, "Already boiling", ago(7), hops = 2),
            ),
        )

        val groupId = Crypto.randomId()
        val members = JSONArray()
        members.put(JSONObject().put("h", me).put("n", "Ahmad").put("x", b64(identity.xPub)).put("e", b64(identity.edPub)))
        listOf(sana, bilal, hamza).forEach {
            members.put(JSONObject().put("h", it.hash).put("n", it.name).put("x", it.xPub).put("e", it.edPub))
        }
        chat(
            Chat(groupId, ChatType.GROUP, "Hunza trek", groupKey = b64(Crypto.random(32)), members = members.toString(), unread = 2),
            listOf(
                got(hamza, "Second group is crossing the bridge now", ago(31)),
                got(bilal, "Dropped the spare gas bottle at the first tent", ago(27)),
                sent(me, "Thanks! Dinner at 7, everyone bring a torch", ago(25), hops = 2),
                got(sana, "Can someone carry the first aid kit up?", ago(22)),
                got(bilal, "I have it", ago(21)),
            ),
        )
        chat(Chat(bilal.hash, ChatType.DIRECT, "Bilal"), listOf(sent(me, "Photos from the summit are ready, come closer and I'll send them", ago(46), hops = 1)))
        chat(Chat(hamza.hash, ChatType.DIRECT, "Hamza", unread = 1), listOf(got(hamza, "Batteries are at 60%, all good", ago(63))))
        chat(
            Chat(Mesh.PUBLIC_CHAT, ChatType.PUBLIC, "Nearby room"),
            listOf(got(hamza, "Hot water is available at the kitchen tent", ago(18))),
        )
        Log.i(TAG, "seeded direct=${sana.hash} group=$groupId")
    }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)

    private suspend fun person(name: String, color: Int, emoji: String): Contact {
        val id = Identity.generate()
        return Contact(id.hash, name, b64(id.xPub), b64(id.edPub), verified = true, color = color, emoji = emoji)
            .also { Mesh.db.contacts().upsert(it) }
    }

    private fun got(from: Contact, text: String, at: Long) = Message(
        Crypto.randomId(), "", from.hash, from.name, outgoing = false, kind = MsgKind.TEXT, body = text,
        createdAt = at, status = MsgStatus.RECEIVED, hops = 2, reported = true,
    )

    private fun sent(me: String, text: String, at: Long, hops: Int) = Message(
        Crypto.randomId(), "", me, "Ahmad", outgoing = true, kind = MsgKind.TEXT, body = text,
        createdAt = at, status = MsgStatus.SEEN, deliveredAt = at + 2_000, seenAt = at + 9_000, hops = hops,
    )

    private suspend fun chat(chat: Chat, messages: List<Message>) {
        val last = messages.last()
        val preview = if (last.outgoing) "You: ${last.body}" else last.body
        Mesh.db.chats().upsert(chat.copy(lastAt = last.createdAt, lastPreview = preview))
        messages.forEach { Mesh.db.chats().insert(it.copy(chatId = chat.id)) }
    }

    private companion object {
        const val TAG = "NearchatDemo"
    }
}
