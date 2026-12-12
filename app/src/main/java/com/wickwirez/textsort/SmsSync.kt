package com.wickwirez.textsort

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Telephony
import androidx.core.content.ContextCompat

private class SmsRow(
    val id: Long,
    val address: String,
    val body: String,
    val name: String?,
    val category: String
)

/** Reads the phone's SMS inbox into TextSort's own database and sorts each message. */
object SmsSync {
    private val lock = Any()

    fun canReadSms(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_SMS) ==
            PackageManager.PERMISSION_GRANTED

    fun isDefaultSmsApp(ctx: Context): Boolean {
        try {
            if (Telephony.Sms.getDefaultSmsPackage(ctx) == ctx.packageName) return true
        } catch (e: Exception) {
            // fall through to the role check
        }
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            try {
                val rm = ctx.getSystemService(android.app.role.RoleManager::class.java)
                if (rm != null && rm.isRoleHeld(android.app.role.RoleManager.ROLE_SMS)) return true
            } catch (e: Exception) {
                // ignore
            }
        }
        return false
    }

    fun contactName(ctx: Context, address: String): String? = lookupName(ctx.applicationContext, address)

    /** Marks a conversation's unread texts as read (only possible as the default texting app). */
    fun markThreadRead(ctx: Context, address: String) {
        val app = ctx.applicationContext
        if (!isDefaultSmsApp(app)) return
        try {
            val clause = ThreadRepo.addressClause(address)
            val cv = ContentValues()
            cv.put(Telephony.Sms.READ, 1)
            cv.put(Telephony.Sms.SEEN, 1)
            app.contentResolver.update(
                Telephony.Sms.Inbox.CONTENT_URI, cv, clause.first + " AND read = 0", clause.second
            )
        } catch (e: Exception) {
            // Not critical.
        }
    }

    private fun canReadContacts(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    /** Imports every inbox message newer than the last one we have. First run = all existing texts. */
    fun syncNew(ctx: Context): Int {
        val app = ctx.applicationContext
        if (!canReadSms(app)) return 0
        return synchronized(lock) { importNew(app) }
    }

    /** Re-runs the sorter on every message you have not moved by hand. */
    fun resortAll(ctx: Context) {
        val app = ctx.applicationContext
        if (!canReadSms(app)) return
        synchronized(lock) { reclassify(app) }
    }

    /**
     * Removes everything deleted in TextSort from the phone's SMS database.
     * Only works while TextSort is the default texting app. Returns how many were removed, or -1 if not allowed.
     */
    fun purgeDeleted(ctx: Context): Int {
        val app = ctx.applicationContext
        return synchronized(lock) {
            val helper = Db.get(app)
            val ids = helper.pendingDeletedIds()
            val done = ArrayList<Long>()
            var removed = 0
            var denied = false
            for (id in ids) {
                try {
                    val n = app.contentResolver.delete(
                        Uri.withAppendedPath(Telephony.Sms.CONTENT_URI, id.toString()), null, null
                    )
                    if (n > 0) removed++
                    done.add(id)
                } catch (e: SecurityException) {
                    denied = true
                    break
                }
            }
            helper.removeRows(done)
            if (denied && done.isEmpty()) -1 else removed
        }
    }

    private fun importNew(app: Context): Int {
        val helper = Db.get(app)
        val db = helper.writableDatabase
        val rules = helper.rules()
        val names = HashMap<String, String>()
        val lastId = helper.maxId()
        val lastDate = helper.maxDate()
        var added = 0

        val cursor = app.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
            Telephony.Sms._ID + " > ? OR " + Telephony.Sms.DATE + " > ?",
            arrayOf(lastId.toString(), lastDate.toString()),
            Telephony.Sms._ID + " ASC"
        ) ?: return 0

        cursor.use { c ->
            val iId = c.getColumnIndexOrThrow(Telephony.Sms._ID)
            val iAddr = c.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
            val iBody = c.getColumnIndexOrThrow(Telephony.Sms.BODY)
            val iDate = c.getColumnIndexOrThrow(Telephony.Sms.DATE)

            db.beginTransaction()
            try {
                while (c.moveToNext()) {
                    val address = (c.getString(iAddr) ?: "").trim().ifEmpty { "Unknown" }
                    val body = c.getString(iBody) ?: ""
                    val key = senderKey(address)
                    val name = names.getOrPut(key) { lookupName(app, address) ?: "" }.ifEmpty { null }
                    val cat = rules[key] ?: Classifier.classify(address, body, name != null)

                    val cv = ContentValues()
                    cv.put("id", c.getLong(iId))
                    cv.put("address", address)
                    cv.put("skey", key)
                    cv.put("name", name)
                    cv.put("body", body)
                    cv.put("date", c.getLong(iDate))
                    cv.put("category", cat.name)
                    cv.put("manual", 0)
                    if (db.insertWithOnConflict("messages", null, cv, SQLiteDatabase.CONFLICT_REPLACE) != -1L) {
                        added++
                    }
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        return added
    }

    private fun reclassify(app: Context) {
        val helper = Db.get(app)
        val db = helper.writableDatabase
        val rules = helper.rules()

        val rows = ArrayList<SmsRow>()
        db.rawQuery(
            "SELECT id, address, body, name, category FROM messages WHERE manual = 0", null
        ).use { c ->
            while (c.moveToNext()) {
                rows.add(SmsRow(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4)))
            }
        }

        val names = HashMap<String, String>()
        db.beginTransaction()
        try {
            for (r in rows) {
                val key = senderKey(r.address)
                val name = names.getOrPut(key) { lookupName(app, r.address) ?: "" }.ifEmpty { null }
                val cat = rules[key] ?: Classifier.classify(r.address, r.body, name != null)
                if (cat.name != r.category || name != r.name) {
                    val cv = ContentValues()
                    cv.put("category", cat.name)
                    cv.put("name", name)
                    db.update("messages", cv, "id = ?", arrayOf(r.id.toString()))
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Returns the contact's display name, or null if the number is not in your contacts. */
    private fun lookupName(ctx: Context, address: String): String? {
        if (!canReadContacts(ctx)) return null
        if (address.isBlank() || address.any { it.isLetter() }) return null
        return try {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(address)
            )
            ctx.contentResolver.query(
                uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null
            )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        } catch (e: Exception) {
            null
        }
    }
}
