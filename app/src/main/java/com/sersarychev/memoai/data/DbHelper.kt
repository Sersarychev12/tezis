package com.sersarychev.memoai.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class DbHelper(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    "memo.db",
    null,
    1
) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE messages (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "role TEXT NOT NULL, " +
                "content TEXT NOT NULL, " +
                "created_at INTEGER NOT NULL)"
        )
        db.execSQL(
            "CREATE TABLE notes (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "title TEXT NOT NULL, " +
                "body TEXT NOT NULL, " +
                "created_at INTEGER NOT NULL, " +
                "updated_at INTEGER NOT NULL)"
        )
        db.execSQL(
            "CREATE TABLE reminders (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "text TEXT NOT NULL, " +
                "trigger_at INTEGER NOT NULL, " +
                "done INTEGER NOT NULL DEFAULT 0)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // MVP: schema is v1, migrations will be added later.
    }
}

class Repository(context: Context) {
    private val helper = DbHelper(context)

    fun addMessage(role: String, content: String): ChatMessage {
        val now = System.currentTimeMillis()
        val db = helper.writableDatabase
        val id = db.insert(
            "messages",
            null,
            ContentValues().apply {
                put("role", role)
                put("content", content)
                put("created_at", now)
            }
        )
        return ChatMessage(id = id, role = role, content = content, createdAt = now)
    }

    fun messages(limit: Int = 200): List<ChatMessage> {
        val result = ArrayList<ChatMessage>()
        helper.readableDatabase.query(
            "messages",
            null,
            null,
            null,
            null,
            null,
            "id DESC",
            limit.toString()
        ).use { c ->
            while (c.moveToNext()) {
                result.add(
                    ChatMessage(
                        id = c.getLong(c.getColumnIndexOrThrow("id")),
                        role = c.getString(c.getColumnIndexOrThrow("role")),
                        content = c.getString(c.getColumnIndexOrThrow("content")),
                        createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"))
                    )
                )
            }
        }
        result.reverse()
        return result
    }

    fun clearMessages() {
        helper.writableDatabase.delete("messages", null, null)
    }

    fun notes(query: String = ""): List<Note> {
        val result = ArrayList<Note>()
        val selection: String?
        val args: Array<String>?
        if (query.isBlank()) {
            selection = null
            args = null
        } else {
            selection = "title LIKE ? OR body LIKE ?"
            val like = "%$query%"
            args = arrayOf(like, like)
        }
        helper.readableDatabase.query(
            "notes",
            null,
            selection,
            args,
            null,
            null,
            "updated_at DESC"
        ).use { c ->
            while (c.moveToNext()) {
                result.add(
                    Note(
                        id = c.getLong(c.getColumnIndexOrThrow("id")),
                        title = c.getString(c.getColumnIndexOrThrow("title")),
                        body = c.getString(c.getColumnIndexOrThrow("body")),
                        createdAt = c.getLong(c.getColumnIndexOrThrow("created_at")),
                        updatedAt = c.getLong(c.getColumnIndexOrThrow("updated_at"))
                    )
                )
            }
        }
        return result
    }

    fun saveNote(note: Note): Long {
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put("title", note.title)
            put("body", note.body)
            put("updated_at", now)
        }
        val db = helper.writableDatabase
        return if (note.id == 0L) {
            values.put("created_at", now)
            db.insert("notes", null, values)
        } else {
            db.update("notes", values, "id = ?", arrayOf(note.id.toString()))
            note.id
        }
    }

    fun deleteNote(id: Long) {
        helper.writableDatabase.delete("notes", "id = ?", arrayOf(id.toString()))
    }

    fun reminders(): List<Reminder> {
        val result = ArrayList<Reminder>()
        helper.readableDatabase.query(
            "reminders",
            null,
            null,
            null,
            null,
            null,
            "done ASC, trigger_at ASC"
        ).use { c ->
            while (c.moveToNext()) {
                result.add(
                    Reminder(
                        id = c.getLong(c.getColumnIndexOrThrow("id")),
                        text = c.getString(c.getColumnIndexOrThrow("text")),
                        triggerAt = c.getLong(c.getColumnIndexOrThrow("trigger_at")),
                        done = c.getInt(c.getColumnIndexOrThrow("done")) != 0
                    )
                )
            }
        }
        return result
    }

    fun reminder(id: Long): Reminder? {
        helper.readableDatabase.query(
            "reminders",
            null,
            "id = ?",
            arrayOf(id.toString()),
            null,
            null,
            null,
            "1"
        ).use { c ->
            if (c.moveToFirst()) {
                return Reminder(
                    id = c.getLong(c.getColumnIndexOrThrow("id")),
                    text = c.getString(c.getColumnIndexOrThrow("text")),
                    triggerAt = c.getLong(c.getColumnIndexOrThrow("trigger_at")),
                    done = c.getInt(c.getColumnIndexOrThrow("done")) != 0
                )
            }
        }
        return null
    }

    fun pendingReminders(): List<Reminder> = reminders().filter { !it.done }

    fun addReminder(text: String, triggerAt: Long): Reminder {
        val db = helper.writableDatabase
        val id = db.insert(
            "reminders",
            null,
            ContentValues().apply {
                put("text", text)
                put("trigger_at", triggerAt)
                put("done", 0)
            }
        )
        return Reminder(id = id, text = text, triggerAt = triggerAt)
    }

    fun updateReminderTrigger(id: Long, triggerAt: Long) {
        helper.writableDatabase.update(
            "reminders",
            ContentValues().apply { put("trigger_at", triggerAt) },
            "id = ?",
            arrayOf(id.toString())
        )
    }

    fun setReminderDone(id: Long, done: Boolean) {
        helper.writableDatabase.update(
            "reminders",
            ContentValues().apply { put("done", if (done) 1 else 0) },
            "id = ?",
            arrayOf(id.toString())
        )
    }

    fun deleteReminder(id: Long) {
        helper.writableDatabase.delete("reminders", "id = ?", arrayOf(id.toString()))
    }
}
