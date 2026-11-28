package dev.basalt.nearchat.core

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import dev.basalt.nearchat.data.AppDb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File

/** Saving and restoring a Nearchat backup file through Android's document screens. */
object Backup {
    data class Saved(val chats: Int, val messages: Int, val contacts: Int, val media: Int)

    data class Restored(
        val messages: Int,
        val skipped: Int,
        val contacts: Int,
        val chats: Int,
        val media: Int,
        val identityRestored: Boolean,
        /** Applied by [finish] once the person has read the result (it moves a fresh phone past setup). */
        val profile: Profile?,
    )

    class Inspected(val data: BackupData, val takesIdentity: Boolean, val newMessages: Int)

    private fun mediaDir(ctx: Context) = File(ctx.filesDir, "media").apply { mkdirs() }

    suspend fun save(ctx: Context, uri: Uri, password: String): Saved = withContext(Dispatchers.IO) {
        val db = AppDb.get(ctx)
        val id = KeyVault.load()
        val chats = db.chats().allChats()
        val contacts = db.contacts().all()
        val files = HashMap<String, File>()
        val messages = db.chats().everyMessage().map { m ->
            val f = m.filePath?.let(::File)?.takeIf { it.isFile && it.length() <= 64L * 1024 * 1024 }
            val name = f?.name?.let(BackupFormat::safeMediaName)
            if (f != null && name != null) {
                files[name] = f
                m.copy(filePath = BackupFormat.MEDIA + name)
            } else m.copy(filePath = null)
        }
        val data = BackupData(
            exportedAt = System.currentTimeMillis(),
            appVersion = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" }.getOrDefault(""),
            identity = id?.let { it.xPriv + it.edSeed },
            profile = Prefs.profile.value,
            readReceipts = Prefs.readReceipts.value,
            batterySaver = Prefs.batterySaver.value,
            stayReachable = Prefs.stayReachable.value,
            theme = Prefs.theme.value,
            contacts = contacts,
            chats = chats,
            messages = messages,
        )
        val resolver = ctx.contentResolver
        val out = runCatching { resolver.openOutputStream(uri, "wt") }.getOrNull()
            ?: resolver.openOutputStream(uri, "w")
            ?: throw IllegalStateException("Could not write to that place.")
        val media = BufferedOutputStream(out, 256 * 1024).use { stream ->
            BackupFormat.write(stream, password, data, files.entries.asSequence().mapNotNull { (n, f) -> runCatching { n to f.readBytes() }.getOrNull() })
        }
        Saved(chats.count { it.type != 2 }, messages.size, contacts.size, media)
    }

    private suspend fun phoneHasOwnChats(db: AppDb) = db.contacts().all().isNotEmpty() || db.chats().privateChatCount() > 0

    /** Checks the password and describes what a restore would do, without changing anything. */
    suspend fun inspect(ctx: Context, uri: Uri, password: String): Inspected = withContext(Dispatchers.IO) {
        val db = AppDb.get(ctx)
        val data = open(ctx, uri).use { BackupFormat.read(it, password) }
        val plan = BackupFormat.plan(
            data, db.contacts().all().map { it.hash }.toSet(), db.chats().allChats().map { it.id }.toSet(),
            db.chats().messageIds().toSet(), phoneHasOwnChats(db), System.currentTimeMillis(),
        )
        Inspected(data, plan.takeIdentity, plan.messages.size)
    }

    private fun open(ctx: Context, uri: Uri) =
        BufferedInputStream(ctx.contentResolver.openInputStream(uri) ?: throw IllegalStateException("Could not open that file."), 256 * 1024)

    /**
     * Adds the backup to this phone: media files first, then contacts, chats and messages in one
     * database transaction, so the store is never left half-imported. On a phone with no chats of its
     * own, the backed-up identity and settings are taken over too.
     */
    suspend fun restore(ctx: Context, uri: Uri, password: String): Restored = withContext(Dispatchers.IO) {
        val db = AppDb.get(ctx)
        val data = open(ctx, uri).use { BackupFormat.read(it, password) }
        val plan = BackupFormat.plan(
            data, db.contacts().all().map { it.hash }.toSet(), db.chats().allChats().map { it.id }.toSet(),
            db.chats().messageIds().toSet(), phoneHasOwnChats(db), System.currentTimeMillis(),
        )
        val wanted = plan.messages.mapNotNull { it.filePath?.removePrefix(BackupFormat.MEDIA) }.toSet()
        val dir = mediaDir(ctx)
        var media = 0
        if (wanted.isNotEmpty()) {
            open(ctx, uri).use {
                BackupFormat.read(it, password) { name, bytes ->
                    if (name in wanted) {
                        val target = File(dir, name)
                        if (!target.exists()) {
                            val tmp = File(dir, "$name.tmp")
                            tmp.writeBytes(bytes)
                            if (!tmp.renameTo(target)) tmp.delete()
                        }
                        if (target.exists()) media++
                    }
                }
            }
        }
        val messages = plan.messages.map { m ->
            val name = m.filePath?.removePrefix(BackupFormat.MEDIA)
            val file = name?.let { File(dir, it) }?.takeIf { it.exists() }
            m.copy(filePath = file?.absolutePath)
        }
        db.withTransaction {
            plan.contacts.forEach { db.contacts().upsert(it) }
            plan.chats.forEach { db.chats().insertChat(it) }
            messages.forEach { db.chats().insert(it) }
            // Chats that gained newer messages show the newest one in the chat list.
            messages.groupBy { it.chatId }.forEach { (chatId, list) ->
                val chat = db.chats().chat(chatId) ?: return@forEach
                val newest = db.chats().lastMessage(chatId) ?: return@forEach
                if (newest.createdAt > chat.lastAt || list.any { it.id == newest.id }) {
                    db.chats().upsert(chat.copy(lastAt = maxOf(chat.lastAt, newest.createdAt), lastPreview = Mesh.preview(newest)))
                }
            }
        }
        var identityRestored = false
        if (plan.takeIdentity) {
            val raw = data.identity!!
            val current = KeyVault.load()
            if (current == null || !(current.xPriv + current.edSeed).contentEquals(raw)) {
                KeyVault.replace(raw.copyOfRange(0, 32), raw.copyOfRange(32, 64))
            }
            identityRestored = true
            Prefs.setReadReceipts(data.readReceipts)
            Prefs.setBatterySaver(data.batterySaver)
            Prefs.setStayReachable(data.stayReachable)
            Prefs.setTheme(data.theme)
        }
        Restored(
            messages = messages.size,
            skipped = plan.skippedMessages,
            contacts = plan.contacts.size,
            chats = plan.chats.count { it.type != 2 },
            media = media,
            identityRestored = identityRestored,
            profile = if (identityRestored) data.profile else null,
        )
    }

    /** Called after the person closed the result: profile last, then the mesh restarts as this identity. */
    fun finish(ctx: Context, r: Restored) {
        if (r.identityRestored) {
            val profile = r.profile ?: Prefs.profile.value ?: Profile("Me", 0, "")
            Prefs.setProfile(profile)
            MeshService.sync(ctx)
        }
        Mesh.afterRestore()
    }
}
