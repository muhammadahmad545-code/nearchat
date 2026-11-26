package dev.basalt.nearchat.data

import android.content.Context
import androidx.room.Dao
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
)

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
)

object MsgKind {
    const val TEXT = 0
    const val IMAGE = 1
    const val FILE = 2
    const val VOICE = 3
    const val SYSTEM = 4
}

object MsgStatus {
    const val SENDING = 0
    const val SENT = 1
    const val DELIVERED = 2
    const val RECEIVED = 3
    const val FAILED = 4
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
    @Query("SELECT * FROM chats WHERE type != 2 ORDER BY lastAt DESC")
    fun chats(): Flow<List<Chat>>

    @Query("SELECT * FROM chats WHERE id = :id")
    fun chatFlow(id: String): Flow<Chat?>

    @Query("SELECT * FROM chats WHERE id = :id")
    suspend fun chat(id: String): Chat?

    @Query("SELECT * FROM chats WHERE type = 1")
    suspend fun groups(): List<Chat>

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
}

@Dao
interface ContactDao {
    @Query("SELECT * FROM contacts ORDER BY name COLLATE NOCASE")
    fun contacts(): Flow<List<Contact>>

    @Query("SELECT * FROM contacts WHERE hash = :hash")
    suspend fun contact(hash: String): Contact?

    @Upsert
    suspend fun upsert(c: Contact)

    @Query("DELETE FROM contacts WHERE hash = :hash")
    suspend fun delete(hash: String)

    @Query("SELECT * FROM requests ORDER BY createdAt DESC")
    fun requests(): Flow<List<ContactRequest>>

    @Query("SELECT * FROM requests WHERE hash = :hash")
    suspend fun request(hash: String): ContactRequest?

    @Upsert
    suspend fun upsertRequest(r: ContactRequest)

    @Query("DELETE FROM requests WHERE hash = :hash")
    suspend fun deleteRequest(hash: String)
}

@Database(entities = [Contact::class, Chat::class, Message::class, ContactRequest::class], version = 1, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun chats(): ChatDao
    abstract fun contacts(): ContactDao

    companion object {
        @Volatile private var instance: AppDb? = null

        fun get(context: Context): AppDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDb::class.java, "nearchat.db").build().also { instance = it }
        }
    }
}
