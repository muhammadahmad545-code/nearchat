package dev.basalt.nearchat.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.sql.DriverManager

/** Runs the 1 -> 2 migration SQL on a copy of the 1.0 schema (as Room created it) in plain SQLite. */
class MigrationTest {
    private val v1 = listOf(
        "CREATE TABLE IF NOT EXISTS `contacts` (`hash` TEXT NOT NULL, `name` TEXT NOT NULL, `xPub` TEXT NOT NULL, `edPub` TEXT NOT NULL, " +
            "`verified` INTEGER NOT NULL, `color` INTEGER NOT NULL, `emoji` TEXT NOT NULL, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`hash`))",
        "CREATE TABLE IF NOT EXISTS `chats` (`id` TEXT NOT NULL, `type` INTEGER NOT NULL, `title` TEXT NOT NULL, `groupKey` TEXT, `members` TEXT, " +
            "`disappearSeconds` INTEGER NOT NULL, `lastAt` INTEGER NOT NULL, `lastPreview` TEXT NOT NULL, `unread` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        "CREATE TABLE IF NOT EXISTS `messages` (`id` TEXT NOT NULL, `chatId` TEXT NOT NULL, `senderHash` TEXT NOT NULL, `senderName` TEXT NOT NULL, " +
            "`outgoing` INTEGER NOT NULL, `kind` INTEGER NOT NULL, `body` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `status` INTEGER NOT NULL, " +
            "`filePath` TEXT, `fileName` TEXT, `fileSize` INTEGER NOT NULL, `mime` TEXT, `expiresAt` INTEGER, PRIMARY KEY(`id`))",
        "CREATE INDEX IF NOT EXISTS `index_messages_chatId` ON `messages` (`chatId`)",
        "CREATE INDEX IF NOT EXISTS `index_messages_expiresAt` ON `messages` (`expiresAt`)",
        "CREATE TABLE IF NOT EXISTS `requests` (`hash` TEXT NOT NULL, `name` TEXT NOT NULL, `xPub` TEXT NOT NULL, `edPub` TEXT NOT NULL, " +
            "`incoming` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`hash`))",
    )

    @Test fun migrationKeepsDataAndAddsColumns() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { c ->
            val st = c.createStatement()
            v1.forEach { st.execute(it) }
            st.execute("INSERT INTO contacts VALUES ('h1','Ben','x','e',1,2,'',10)")
            st.execute("INSERT INTO chats VALUES ('h1',0,'Ben',NULL,NULL,0,20,'hi',1)")
            st.execute("INSERT INTO messages VALUES ('m1','h1','h1','Ben',0,0,'hi',20,3,NULL,NULL,0,NULL,NULL)")
            st.execute("INSERT INTO messages VALUES ('m2','h1','me','Ava',1,0,'hello',30,2,NULL,NULL,0,NULL,NULL)")

            Migrations.V1_TO_V2.forEach { st.execute(it) }

            st.executeQuery("SELECT name FROM contacts WHERE hash='h1'").use { assertTrue(it.next()); assertEquals("Ben", it.getString(1)) }
            st.executeQuery("SELECT unread, lastPreview FROM chats").use { assertTrue(it.next()); assertEquals(1, it.getInt(1)); assertEquals("hi", it.getString(2)) }
            st.executeQuery("SELECT body, edited, deleted, reported, replyTo, hops FROM messages WHERE id='m1'").use {
                assertTrue(it.next())
                assertEquals("hi", it.getString(1))
                assertEquals(0, it.getInt(2))
                assertEquals(0, it.getInt(3))
                assertEquals("old incoming messages count as reported", 1, it.getInt(4))
                assertNull(it.getString(5))
                assertNull(it.getObject(6))
            }
            st.executeQuery("SELECT reported, status FROM messages WHERE id='m2'").use {
                assertTrue(it.next()); assertEquals(0, it.getInt(1)); assertEquals(2, it.getInt(2))
            }
            st.execute("INSERT INTO shared_locations VALUES ('h1','Ben',24.86,67.0,8.0,40,0)")
            st.executeQuery("SELECT COUNT(*) FROM shared_locations").use { it.next(); assertEquals(1, it.getInt(1)) }
            val cols = mutableSetOf<String>()
            st.executeQuery("PRAGMA table_info(messages)").use { while (it.next()) cols += it.getString("name") }
            assertTrue(cols.containsAll(listOf("replyTo", "replyPreview", "reactions", "edited", "deleted", "deliveredAt", "seenAt", "hops", "lat", "lon", "extra", "reported")))
        }
    }

    @Test fun version3AddsPinMuteBlockAndNickname() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { c ->
            val st = c.createStatement()
            v1.forEach { st.execute(it) }
            Migrations.V1_TO_V2.forEach { st.execute(it) }
            st.execute("INSERT INTO contacts VALUES ('h1','Ben','x','e',1,2,'',10)")
            st.execute("INSERT INTO chats VALUES ('h1',0,'Ben',NULL,NULL,0,20,'hi',1)")
            Migrations.V2_TO_V3.forEach { st.execute(it) }
            st.executeQuery("SELECT pinned, muted FROM chats WHERE id='h1'").use { assertTrue(it.next()); assertEquals(0, it.getInt(1)); assertEquals(0, it.getInt(2)) }
            st.executeQuery("SELECT blocked, nickname, name FROM contacts WHERE hash='h1'").use {
                assertTrue(it.next()); assertEquals(0, it.getInt(1)); assertNull(it.getString(2)); assertEquals("Ben", it.getString(3))
            }
        }
    }
}
