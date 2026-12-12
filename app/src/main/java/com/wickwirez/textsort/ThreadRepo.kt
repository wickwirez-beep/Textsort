package com.wickwirez.textsort

import android.content.Context
import android.provider.Telephony

class ConvMsg(
    val id: Long,
    val body: String,
    val date: Long,
    val outgoing: Boolean,
    val failed: Boolean
)

/** Reads a whole conversation (received and sent texts) straight from the phone's SMS database. */
object ThreadRepo {
    /** SQL that matches every text to or from [address] (so +1 555... and 555... are one person). */
    fun addressClause(address: String): Pair<String, Array<String>> {
        val key = senderKey(address)
        return if (address.any { it.isLetter() } || key.length < 7) {
            Pair("address = ?", arrayOf(address.trim()))
        } else {
            Pair("address LIKE ?", arrayOf("%" + key))
        }
    }

    fun load(ctx: Context, address: String): List<ConvMsg> {
        if (!SmsSync.canReadSms(ctx)) return emptyList()
        val clause = addressClause(address)
        val out = ArrayList<ConvMsg>()
        try {
            ctx.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(Telephony.Sms._ID, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.TYPE),
                clause.first + " AND type IN (1,2,4,5)",
                clause.second,
                "date DESC"
            )?.use { c ->
                while (c.moveToNext() && out.size < 500) {
                    val type = c.getInt(3)
                    out.add(
                        ConvMsg(
                            id = c.getLong(0),
                            body = c.getString(1) ?: "",
                            date = c.getLong(2),
                            outgoing = type != 1,
                            failed = type == 5
                        )
                    )
                }
            }
        } catch (e: Exception) {
            return emptyList()
        }
        out.reverse()
        return out
    }
}
