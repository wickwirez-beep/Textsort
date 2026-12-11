package com.wickwirez.textsort

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class Msg(
    val id: Long,
    val address: String,
    val name: String?,
    val body: String,
    val date: Long,
    val category: Category,
    val manual: Boolean,
    val archived: Boolean
)

class Db private constructor(ctx: Context) :
    SQLiteOpenHelper(ctx.applicationContext, "textsort.db", null, 3) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE messages (" +
                "id INTEGER PRIMARY KEY, " +
                "address TEXT NOT NULL, " +
                "skey TEXT NOT NULL, " +
                "name TEXT, " +
                "body TEXT NOT NULL, " +
                "date INTEGER NOT NULL, " +
                "category TEXT NOT NULL, " +
                "manual INTEGER NOT NULL DEFAULT 0, " +
                "deleted INTEGER NOT NULL DEFAULT 0, " +
                "archived INTEGER NOT NULL DEFAULT 0)"
        )
        db.execSQL("CREATE INDEX idx_messages_cat_date ON messages(category, date DESC)")
        db.execSQL("CREATE INDEX idx_messages_skey ON messages(skey)")
        db.execSQL("CREATE TABLE sender_rules (skey TEXT PRIMARY KEY, category TEXT NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE messages ADD COLUMN deleted INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE messages ADD COLUMN archived INTEGER NOT NULL DEFAULT 0")
        }
    }

    /** Highest Android SMS provider _id already imported (deleted rows count, so they never come back). */
    fun maxId(): Long =
        readableDatabase.rawQuery("SELECT COALESCE(MAX(id), 0) FROM messages", null).use { c ->
            if (c.moveToFirst()) c.getLong(0) else 0L
        }

    /** Newest message date we have; used to catch new texts even if Android reuses an old _id. */
    fun maxDate(): Long =
        readableDatabase.rawQuery("SELECT COALESCE(MAX(date), 0) FROM messages", null).use { c ->
            if (c.moveToFirst()) c.getLong(0) else 0L
        }

    /** Messages deleted in TextSort that still exist in the phone's Messages app. */
    fun pendingDeletedIds(): List<Long> {
        val out = ArrayList<Long>()
        readableDatabase.rawQuery("SELECT id FROM messages WHERE deleted = 1", null).use { c ->
            while (c.moveToNext()) out.add(c.getLong(0))
        }
        return out
    }

    /** Forgets messages for good (after they were removed from the phone's SMS database). */
    fun removeRows(ids: List<Long>) {
        if (ids.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (chunk in ids.chunked(500)) {
                val marks = chunk.joinToString(",") { "?" }
                db.delete("messages", "id IN (" + marks + ")", chunk.map { it.toString() }.toTypedArray())
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun counts(): Map<Category, Int> {
        val out = HashMap<Category, Int>()
        readableDatabase.rawQuery(
            "SELECT category, COUNT(*) FROM messages WHERE deleted = 0 AND archived = 0 GROUP BY category", null
        ).use { c ->
            while (c.moveToNext()) {
                val cat = Category.fromId(c.getString(0))
                out[cat] = (out[cat] ?: 0) + c.getInt(1)
            }
        }
        return out
    }

    fun archivedCount(): Int =
        readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM messages WHERE deleted = 0 AND archived = 1", null
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

    fun deletedCount(): Int =
        readableDatabase.rawQuery("SELECT COUNT(*) FROM messages WHERE deleted = 1", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }

    fun rules(): Map<String, Category> {
        val out = HashMap<String, Category>()
        readableDatabase.rawQuery("SELECT skey, category FROM sender_rules", null).use { c ->
            while (c.moveToNext()) out[c.getString(0)] = Category.fromId(c.getString(1))
        }
        return out
    }

    /** archiveMode: 0 = not archived, 1 = archived only, 2 = both (used by search). */
    fun messages(category: Category?, query: String, archiveMode: Int, limit: Int = 2000): List<Msg> {
        val where = ArrayList<String>()
        val args = ArrayList<String>()
        where.add("deleted = 0")
        if (archiveMode == 0) where.add("archived = 0")
        if (archiveMode == 1) where.add("archived = 1")
        if (category != null) {
            where.add("category = ?")
            args.add(category.name)
        }
        val q = query.trim()
        if (q.isNotEmpty()) {
            where.add("(body LIKE ? OR address LIKE ? OR name LIKE ?)")
            val like = "%" + q + "%"
            args.add(like)
            args.add(like)
            args.add(like)
        }
        val sql = "SELECT id, address, name, body, date, category, manual, archived FROM messages" +
            " WHERE " + where.joinToString(" AND ") +
            " ORDER BY date DESC LIMIT " + limit

        val out = ArrayList<Msg>()
        readableDatabase.rawQuery(sql, args.toTypedArray()).use { c ->
            while (c.moveToNext()) {
                out.add(
                    Msg(
                        id = c.getLong(0),
                        address = c.getString(1),
                        name = c.getString(2),
                        body = c.getString(3),
                        date = c.getLong(4),
                        category = Category.fromId(c.getString(5)),
                        manual = c.getInt(6) == 1,
                        archived = c.getInt(7) == 1
                    )
                )
            }
        }
        return out
    }

    /** Moves messages to [cat]; with [applyToSender] also every message from those senders, and future ones. */
    fun moveMessages(ids: List<Long>, cat: Category, applyToSender: Boolean) {
        if (ids.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (chunk in ids.chunked(500)) {
                val marks = chunk.joinToString(",") { "?" }
                val args = chunk.map { it.toString() }.toTypedArray()

                val skeys = ArrayList<String>()
                if (applyToSender) {
                    db.rawQuery("SELECT DISTINCT skey FROM messages WHERE id IN (" + marks + ")", args)
                        .use { c -> while (c.moveToNext()) skeys.add(c.getString(0)) }
                }

                val cv = ContentValues()
                cv.put("category", cat.name)
                cv.put("manual", 1)
                db.update("messages", cv, "id IN (" + marks + ")", args)

                for (k in skeys) {
                    db.update("messages", cv, "skey = ?", arrayOf(k))
                    val rule = ContentValues()
                    rule.put("skey", k)
                    rule.put("category", cat.name)
                    db.insertWithOnConflict("sender_rules", null, rule, SQLiteDatabase.CONFLICT_REPLACE)
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Hides messages inside TextSort. They stay in the phone's Messages app. */
    fun deleteMessages(ids: List<Long>) {
        if (ids.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (chunk in ids.chunked(500)) {
                val marks = chunk.joinToString(",") { "?" }
                val cv = ContentValues()
                cv.put("deleted", 1)
                db.update("messages", cv, "id IN (" + marks + ")", chunk.map { it.toString() }.toTypedArray())
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Archived messages leave the category lists and live under the Archived chip. */
    fun archiveMessages(ids: List<Long>, archived: Boolean) {
        if (ids.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (chunk in ids.chunked(500)) {
                val marks = chunk.joinToString(",") { "?" }
                val cv = ContentValues()
                cv.put("archived", if (archived) 1 else 0)
                db.update("messages", cv, "id IN (" + marks + ")", chunk.map { it.toString() }.toTypedArray())
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun restoreDeleted() {
        writableDatabase.execSQL("UPDATE messages SET deleted = 0 WHERE deleted = 1")
    }

    companion object {
        @Volatile
        private var instance: Db? = null

        fun get(ctx: Context): Db =
            instance ?: synchronized(this) {
                instance ?: Db(ctx.applicationContext).also { instance = it }
            }
    }
}
