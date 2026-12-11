package dev.basalt.nearchat.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "contacts")
data class Contact(
    @PrimaryKey val hash: String,
    val name: String,
    val xPub: String,
    val edPub: String,
    val verified: Boolean,
    val color: Int = 0,
    val emoji: String = "",
    val addedAt: Long = System.currentTimeMillis(),
    /** Blocked: their messages, calls and requests are ignored (SOS alerts still get through). */
    @ColumnInfo(defaultValue = "0") val blocked: Boolean = false,
    /** A name you gave them on this phone; their own profile name is kept in [name]. */
    val nickname: String? = null,
) {
    val displayName: String get() = nickname?.takeIf { it.isNotBlank() } ?: name
}

object ChatType {
    const val DIRECT = 0
    const val GROUP = 1
    const val PUBLIC = 2
}

@Entity(tableName = "chats")
data class Chat(
    /** Contact key hash for 1:1 chats, group id for groups, "public" for the Nearby room. */
    @PrimaryKey val id: String,
    val type: Int,
    val title: String,
    /** Base64 AES key for groups. */
    val groupKey: String? = null,
    /** Group members as JSON [{h,n,x,e}]. */
    val members: String? = null,
    val disappearSeconds: Long = 0,
    val lastAt: Long = 0,
    val lastPreview: String = "",
    val unread: Int = 0,
    /** Kept at the top of the chat list. */
    @ColumnInfo(defaultValue = "0") val pinned: Boolean = false,
    /** No notifications; unread counts still show. */
    @ColumnInfo(defaultValue = "0") val muted: Boolean = false,
)

object MsgKind {
    const val TEXT = 0
    const val IMAGE = 1
    const val FILE = 2
    const val VOICE = 3
    const val SYSTEM = 4
    const val LOCATION = 5
    const val SOS = 6
}

object MsgStatus {
    const val SENDING = 0
    const val SENT = 1
    const val DELIVERED = 2
    const val RECEIVED = 3
    const val FAILED = 4
    const val SEEN = 5
}

@Entity(tableName = "messages", indices = [Index("chatId"), Index("expiresAt")])
data class Message(
    @PrimaryKey val id: String,
    val chatId: String,
    val senderHash: String,
    val senderName: String,
    val outgoing: Boolean,
    val kind: Int,
    val body: String,
    val createdAt: Long,
    val status: Int,
    val filePath: String? = null,
    val fileName: String? = null,
    val fileSize: Long = 0,
    val mime: String? = null,
    val expiresAt: Long? = null,
    // ---- added in database version 2 (Nearchat 1.1) ----
    val replyTo: String? = null,
    val replyPreview: String? = null,
    /** JSON object: sender key hash -> emoji. */
    val reactions: String? = null,
    @ColumnInfo(defaultValue = "0") val edited: Boolean = false,
    @ColumnInfo(defaultValue = "0") val deleted: Boolean = false,
    val deliveredAt: Long? = null,
    val seenAt: Long? = null,
    /** Phones crossed: on received messages from the envelope, on sent ones from the ack. */
    val hops: Int? = null,
    val lat: Double? = null,
    val lon: Double? = null,
    /** SOS note, location accuracy and similar small extras (JSON). */
    val extra: String? = null,
    /** Incoming: we already sent a "seen" receipt for it. */
    @ColumnInfo(defaultValue = "0") val reported: Boolean = false,
)

/** The latest live location a contact shares with us. */
@Entity(tableName = "shared_locations")
data class SharedLocation(
    @PrimaryKey val hash: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val accuracy: Double,
    val at: Long,
    /** Live sharing ends at this time; 0 for a one-off share. */
    val until: Long,
)

@Entity(tableName = "requests")
data class ContactRequest(
    @PrimaryKey val hash: String,
    val name: String,
    val xPub: String,
    val edPub: String,
    val incoming: Boolean,
    val createdAt: Long = System.currentTimeMillis(),
)

@Dao
interface ChatDao {
    @Query("SELECT * FROM chats WHERE type != 2 ORDER BY pinned DESC, lastAt DESC")
    fun chats(): Flow<List<Chat>>

    @Query("UPDATE chats SET pinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: String, pinned: Boolean)

    @Query("UPDATE chats SET muted = :muted WHERE id = :id")
    suspend fun setMuted(id: String, muted: Boolean)

    @Query("UPDATE chats SET title = :title WHERE id = :id")
    suspend fun setTitle(id: String, title: String)

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun deleteMessage(id: String)

    @Query("SELECT * FROM chats WHERE id = :id")
    fun chatFlow(id: String): Flow<Chat?>

    @Query("SELECT * FROM chats WHERE id = :id")
    suspend fun chat(id: String): Chat?

    @Query("SELECT * FROM chats WHERE type = 1")
    suspend fun groups(): List<Chat>

    // ---- backup and restore ----
    @Query("SELECT * FROM chats")
    suspend fun allChats(): List<Chat>

    @Query("SELECT * FROM messages ORDER BY createdAt ASC")
    suspend fun everyMessage(): List<Message>

    @Query("SELECT id FROM messages")
    suspend fun messageIds(): List<String>

    @Query("SELECT COUNT(*) FROM chats WHERE type != 2")
    suspend fun privateChatCount(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertChat(chat: Chat): Long

    @Upsert
    suspend fun upsert(chat: Chat)

    @Query("UPDATE chats SET lastAt = :at, lastPreview = :preview, unread = unread + :unread WHERE id = :id")
    suspend fun touch(id: String, at: Long, preview: String, unread: Int)

    @Query("UPDATE chats SET unread = 0 WHERE id = :id")
    suspend fun markRead(id: String)

    @Query("UPDATE chats SET disappearSeconds = :seconds WHERE id = :id")
    suspend fun setDisappear(id: String, seconds: Long)

    @Query("DELETE FROM chats WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT DISTINCT chatId FROM messages WHERE body LIKE '%' || :q || '%' OR fileName LIKE '%' || :q || '%'")
    suspend fun chatsMatching(q: String): List<String>

    @Query("SELECT * FROM messages WHERE chatId = :chatId ORDER BY createdAt DESC LIMIT 500")
    fun messages(chatId: String): Flow<List<Message>>

    @Query("SELECT * FROM messages WHERE chatId = :chatId ORDER BY createdAt ASC")
    suspend fun allMessages(chatId: String): List<Message>

    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun message(id: String): Message?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(m: Message): Long

    @Query("UPDATE messages SET status = :status WHERE id = :id AND status < :status")
    suspend fun raiseStatus(id: String, status: Int)

    @Query("DELETE FROM messages WHERE chatId = :chatId")
    suspend fun deleteMessages(chatId: String)

    @Query("SELECT * FROM messages WHERE expiresAt IS NOT NULL AND expiresAt < :now")
    suspend fun expired(now: Long): List<Message>

    @Query("DELETE FROM messages WHERE expiresAt IS NOT NULL AND expiresAt < :now")
    suspend fun deleteExpired(now: Long)

    @Query("SELECT * FROM messages WHERE chatId = :chatId ORDER BY createdAt DESC LIMIT 1")
    suspend fun lastMessage(chatId: String): Message?

    @Query("SELECT COALESCE(SUM(unread), 0) FROM chats")
    fun totalUnread(): Flow<Int>

    @Query("UPDATE messages SET reactions = :reactions WHERE id = :id")
    suspend fun setReactions(id: String, reactions: String)

    @Query("UPDATE messages SET body = :body, edited = 1 WHERE id = :id")
    suspend fun edit(id: String, body: String)

    @Query("UPDATE messages SET body = '', deleted = 1, filePath = NULL, reactions = NULL, lat = NULL, lon = NULL WHERE id = :id")
    suspend fun markDeleted(id: String)

    @Query("UPDATE messages SET status = 2, deliveredAt = :at, hops = :hops WHERE id = :id AND status < 2")
    suspend fun delivered(id: String, at: Long, hops: Int)

    @Query("UPDATE messages SET status = 5, seenAt = :at WHERE id IN (:ids) AND chatId = :chatId AND outgoing = 1")
    suspend fun seen(chatId: String, ids: List<String>, at: Long)

    @Query("SELECT id FROM messages WHERE chatId = :chatId AND outgoing = 0 AND reported = 0 AND kind != 4")
    suspend fun unreported(chatId: String): List<String>

    @Query("UPDATE messages SET reported = 1 WHERE id IN (:ids)")
    suspend fun markReported(ids: List<String>)

    @Query("SELECT AVG(hops) FROM messages WHERE outgoing = 1 AND hops IS NOT NULL")
    fun averageHops(): Flow<Double?>

    @Query("SELECT COUNT(*) FROM messages WHERE outgoing = 1 AND status IN (2, 5)")
    fun deliveredCount(): Flow<Int>

    @Query("SELECT * FROM shared_locations WHERE hash = :hash")
    fun sharedLocation(hash: String): Flow<SharedLocation?>

    @Upsert
    suspend fun upsertLocation(l: SharedLocation)

    @Query("UPDATE shared_locations SET until = 0 WHERE hash = :hash")
    suspend fun stopLocation(hash: String)

    @Query("UPDATE messages SET lat = COALESCE(:lat, lat), lon = COALESCE(:lon, lon), extra = :extra WHERE id = :id")
    suspend fun moveLocation(id: String, lat: Double?, lon: Double?, extra: String?)

    @Query("UPDATE messages SET extra = '{\"until\":-1}' WHERE chatId = :chatId AND senderHash = :sender AND kind = 5 AND body = 'Live location'")
    suspend fun endLive(chatId: String, sender: String)
}

@Dao
interface ContactDao {
    @Query("SELECT * FROM contacts ORDER BY name COLLATE NOCASE")
    fun contacts(): Flow<List<Contact>>

    @Query("SELECT * FROM contacts WHERE hash = :hash")
    suspend fun contact(hash: String): Contact?

    @Query("SELECT * FROM contacts")
    suspend fun all(): List<Contact>

    @Upsert
    suspend fun upsert(c: Contact)

    @Query("DELETE FROM contacts WHERE hash = :hash")
    suspend fun delete(hash: String)

    @Query("UPDATE contacts SET blocked = :blocked WHERE hash = :hash")
    suspend fun setBlocked(hash: String, blocked: Boolean)

    @Query("UPDATE contacts SET nickname = :nickname WHERE hash = :hash")
    suspend fun setNickname(hash: String, nickname: String?)

    @Query("SELECT blocked FROM contacts WHERE hash = :hash")
    suspend fun isBlocked(hash: String): Boolean?

    @Query("SELECT * FROM requests ORDER BY createdAt DESC")
    fun requests(): Flow<List<ContactRequest>>

    @Query("SELECT * FROM requests WHERE hash = :hash")
    suspend fun request(hash: String): ContactRequest?

    @Upsert
    suspend fun upsertRequest(r: ContactRequest)

    @Query("DELETE FROM requests WHERE hash = :hash")
    suspend fun deleteRequest(hash: String)
}

@Database(entities = [Contact::class, Chat::class, Message::class, ContactRequest::class, SharedLocation::class], version = 3, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun chats(): ChatDao
    abstract fun contacts(): ContactDao

    companion object {
        @Volatile private var instance: AppDb? = null

        fun get(context: Context): AppDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDb::class.java, "nearchat.db")
                .addMigrations(Migrations.M1_2, Migrations.M2_3)
                .build().also { instance = it }
        }
    }
}

/** Schema changes. Each keeps existing chats, contacts and messages. */
object Migrations {
    /** 1.0 -> 1.1: replies, reactions, edits, receipts, hops, locations and SOS. */
    val V1_TO_V2 = listOf(
        "ALTER TABLE messages ADD COLUMN replyTo TEXT",
        "ALTER TABLE messages ADD COLUMN replyPreview TEXT",
        "ALTER TABLE messages ADD COLUMN reactions TEXT",
        "ALTER TABLE messages ADD COLUMN edited INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE messages ADD COLUMN deleted INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE messages ADD COLUMN deliveredAt INTEGER",
        "ALTER TABLE messages ADD COLUMN seenAt INTEGER",
        "ALTER TABLE messages ADD COLUMN hops INTEGER",
        "ALTER TABLE messages ADD COLUMN lat REAL",
        "ALTER TABLE messages ADD COLUMN lon REAL",
        "ALTER TABLE messages ADD COLUMN extra TEXT",
        "ALTER TABLE messages ADD COLUMN reported INTEGER NOT NULL DEFAULT 0",
        // 1.0 had no "seen", so everything already received counts as reported.
        "UPDATE messages SET reported = 1 WHERE outgoing = 0",
        "CREATE TABLE IF NOT EXISTS `shared_locations` (`hash` TEXT NOT NULL, `name` TEXT NOT NULL, `lat` REAL NOT NULL, " +
            "`lon` REAL NOT NULL, `accuracy` REAL NOT NULL, `at` INTEGER NOT NULL, `until` INTEGER NOT NULL, PRIMARY KEY(`hash`))",
    )

    val M1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            V1_TO_V2.forEach { db.execSQL(it) }
        }
    }

    /** 1.4 -> 1.5: pin and mute chats, block and rename contacts. */
    val V2_TO_V3 = listOf(
        "ALTER TABLE chats ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE chats ADD COLUMN muted INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE contacts ADD COLUMN blocked INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE contacts ADD COLUMN nickname TEXT",
    )

    val M2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            V2_TO_V3.forEach { db.execSQL(it) }
        }
    }
}
