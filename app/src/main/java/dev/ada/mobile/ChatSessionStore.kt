package dev.ada.mobile

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.database.sqlite.transaction
import java.security.MessageDigest

internal data class ChatSessionSummary(val id: String, val title: String)

internal data class ChatSession(
    val summary: ChatSessionSummary,
    val messages: List<Message> = emptyList(),
    val gatewayId: String? = null,
    val pendingDraft: String? = null,
)

internal interface ChatSessionStore {
    fun list(scope: String, query: String, offset: Int, limit: Int): List<ChatSessionSummary>
    fun gatewayIds(scope: String): Set<String>
    fun activeId(scope: String): String?
    fun select(scope: String, id: String?)
    fun load(scope: String, id: String): ChatSession?
    fun save(scope: String, session: ChatSession)
    fun rename(scope: String, id: String, title: String)
    fun delete(scope: String, id: String)
}

internal fun HermesCredentials.chatScope(): String = MessageDigest.getInstance("SHA-256")
    .digest("${historyEndpoint ?: endpoint}\u0000$token".toByteArray(Charsets.UTF_8))
    .joinToString("") { "%02x".format(it) }

internal class AndroidChatSessionStore(context: Context) : SQLiteOpenHelper(context, "chats.db", null, 1), ChatSessionStore {
    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
        db.compileStatement("PRAGMA secure_delete = ON").use { it.simpleQueryForLong() }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE chats (
                id TEXT PRIMARY KEY, scope TEXT NOT NULL, title TEXT NOT NULL,
                updated INTEGER NOT NULL, gateway_id TEXT, pending_draft TEXT
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX chats_scope_updated ON chats(scope, updated DESC)")
        db.execSQL("""
            CREATE TABLE messages (
                chat_id TEXT NOT NULL REFERENCES chats(id) ON DELETE CASCADE,
                position INTEGER NOT NULL, role TEXT NOT NULL, body TEXT NOT NULL,
                PRIMARY KEY (chat_id, position)
            )
        """.trimIndent())
        db.execSQL("""
            CREATE TABLE active_chats (
                scope TEXT PRIMARY KEY, chat_id TEXT NOT NULL REFERENCES chats(id) ON DELETE CASCADE
            )
        """.trimIndent())
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    override fun list(scope: String, query: String, offset: Int, limit: Int): List<ChatSessionSummary> =
        readableDatabase.query(
            "chats", arrayOf("id", "title"), "scope = ?", arrayOf(scope), null, null, "updated DESC, id",
            if (query.isEmpty()) "$limit OFFSET $offset" else null,
        ).use { cursor ->
            buildList {
                var remainingOffset = if (query.isEmpty()) 0 else offset
                while (size < limit && cursor.moveToNext()) {
                    val title = cursor.getString(1)
                    // Keep the same Unicode case-insensitive search as the chat list.
                    if (!title.contains(query, ignoreCase = true)) continue
                    if (remainingOffset > 0) {
                        remainingOffset--
                    } else {
                        add(ChatSessionSummary(cursor.getString(0), title))
                    }
                }
            }
        }

    override fun gatewayIds(scope: String): Set<String> = readableDatabase.query(
        true, "chats", arrayOf("gateway_id"), "scope = ? AND gateway_id IS NOT NULL",
        arrayOf(scope), null, null, null, null,
    ).use { cursor ->
        buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) }
    }

    override fun activeId(scope: String): String? = readableDatabase.query(
        "active_chats", arrayOf("chat_id"), "scope = ?", arrayOf(scope), null, null, null,
    ).use { if (it.moveToFirst()) it.getString(0) else null }

    override fun select(scope: String, id: String?) {
        writableDatabase.transaction { writeSelection(scope, id) }
    }

    override fun load(scope: String, id: String): ChatSession? = readableDatabase.transaction {
        query("chats", arrayOf("title", "gateway_id", "pending_draft"), "scope = ? AND id = ?",
            arrayOf(scope, id), null, null, null).use { cursor ->
            if (!cursor.moveToFirst()) return@transaction null
            val messages = query("messages", arrayOf("role", "body"), "chat_id = ?", arrayOf(id),
                null, null, "position").use { rows ->
                buildList { while (rows.moveToNext()) add(Message(Role.valueOf(rows.getString(0)), rows.getString(1))) }
            }
            ChatSession(ChatSessionSummary(id, cursor.getString(0)), messages, cursor.getString(1), cursor.getString(2))
        }
    }

    override fun save(scope: String, session: ChatSession) {
        writableDatabase.transaction {
            val id = session.summary.id
            val fields = ContentValues().apply {
                put("title", session.summary.title)
                put("updated", System.currentTimeMillis())
                put("gateway_id", session.gatewayId)
                put("pending_draft", session.pendingDraft)
            }
            if (update("chats", fields, "scope = ? AND id = ?", arrayOf(scope, id)) == 0) {
                fields.put("scope", scope)
                fields.put("id", id)
                insertOrThrow("chats", null, fields)
            }
            val count = rawQuery("SELECT COUNT(*) FROM messages WHERE chat_id = ?", arrayOf(id)).use {
                it.moveToFirst()
                it.getInt(0)
            }
            for (index in count until session.messages.size) {
                val message = session.messages[index]
                insertOrThrow("messages", null, ContentValues().apply {
                    put("chat_id", id)
                    put("position", index)
                    put("role", message.role.name)
                    put("body", message.text)
                })
            }
            writeSelection(scope, id)
        }
    }

    override fun rename(scope: String, id: String, title: String) {
        val fields = ContentValues().apply { put("title", title) }
        check(writableDatabase.update("chats", fields, "scope = ? AND id = ?", arrayOf(scope, id)) == 1)
    }

    override fun delete(scope: String, id: String) {
        writableDatabase.delete("chats", "scope = ? AND id = ?", arrayOf(scope, id))
    }

    private fun SQLiteDatabase.writeSelection(scope: String, id: String?) {
        if (id == null) {
            delete("active_chats", "scope = ?", arrayOf(scope))
            return
        }
        insertWithOnConflict("active_chats", null, ContentValues().apply {
            put("scope", scope)
            put("chat_id", id)
        }, SQLiteDatabase.CONFLICT_REPLACE).also { check(it != -1L) }
    }
}
