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
    val manual: Boolean
)

class Db private constructor(ctx: Context) :
    SQLiteOpenHelper(ctx.applicationContext, "textsort.db", null, 1) {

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
                "manual INTEGER NOT NULL DEFAULT 0)"
        )
        db.execSQL("CREATE INDEX idx_messages_cat_date ON messages(category, date DESC)")
        db.execSQL("CREATE INDEX idx_messages_skey ON messages(skey)")
        db.execSQL("CREATE TABLE sender_rules (skey TEXT PRIMARY KEY, category TEXT NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    /** Highest Android SMS provider _id already imported. */
    fun maxId(): Long =
        readableDatabase.rawQuery("SELECT COALESCE(MAX(id), 0) FROM messages", null).use { c ->
            if (c.moveToFirst()) c.getLong(0) else 0L
        }

    fun counts(): Map<Category, Int> {
        val out = HashMap<Category, Int>()
        readableDatabase.rawQuery(
            "SELECT category, COUNT(*) FROM messages GROUP BY category", null
        ).use { c ->
            while (c.moveToNext()) {
                val cat = Category.fromId(c.getString(0))
                out[cat] = (out[cat] ?: 0) + c.getInt(1)
            }
        }
        return out
    }

    fun rules(): Map<String, Category> {
        val out = HashMap<String, Category>()
        readableDatabase.rawQuery("SELECT skey, category FROM sender_rules", null).use { c ->
            while (c.moveToNext()) out[c.getString(0)] = Category.fromId(c.getString(1))
        }
        return out
    }

    fun messages(category: Category?, query: String, limit: Int = 2000): List<Msg> {
        val where = ArrayList<String>()
        val args = ArrayList<String>()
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
        val sql = "SELECT id, address, name, body, date, category, manual FROM messages" +
            (if (where.isEmpty()) "" else " WHERE " + where.joinToString(" AND ")) +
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
                        manual = c.getInt(6) == 1
                    )
                )
            }
        }
        return out
    }

    /** Moves one message (or every message from the same sender, and future ones) to [cat]. */
    fun setCategory(id: Long, cat: Category, applyToSender: Boolean) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val skey = db.rawQuery(
                "SELECT skey FROM messages WHERE id = ?", arrayOf(id.toString())
            ).use { c -> if (c.moveToFirst()) c.getString(0) else null }

            val cv = ContentValues()
            cv.put("category", cat.name)
            cv.put("manual", 1)

            if (applyToSender && skey != null) {
                db.update("messages", cv, "skey = ?", arrayOf(skey))
                val rule = ContentValues()
                rule.put("skey", skey)
                rule.put("category", cat.name)
                db.insertWithOnConflict("sender_rules", null, rule, SQLiteDatabase.CONFLICT_REPLACE)
            } else {
                db.update("messages", cv, "id = ?", arrayOf(id.toString()))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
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
