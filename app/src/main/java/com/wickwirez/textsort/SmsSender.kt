package com.wickwirez.textsort

import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Telephony
import android.telephony.SmsManager

/** Sends a text and saves it to the phone's Sent messages. Only works while TextSort is the default texting app. */
object SmsSender {
    @Suppress("DEPRECATION")
    private fun manager(ctx: Context): SmsManager =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ctx.getSystemService(SmsManager::class.java)
        } else {
            SmsManager.getDefault()
        }

    fun send(ctx: Context, address: String, body: String): Boolean {
        val app = ctx.applicationContext
        if (!SmsSync.isDefaultSmsApp(app)) return false
        return try {
            val values = ContentValues()
            values.put(Telephony.Sms.ADDRESS, address)
            values.put(Telephony.Sms.BODY, body)
            values.put(Telephony.Sms.DATE, System.currentTimeMillis())
            values.put(Telephony.Sms.READ, 1)
            values.put(Telephony.Sms.SEEN, 1)
            values.put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_SENT)
            val saved = app.contentResolver.insert(Telephony.Sms.Sent.CONTENT_URI, values)

            val sentIntent = Intent(app, SmsSentReceiver::class.java)
                .setAction("com.wickwirez.textsort.SENT")
                .putExtra("uri", saved?.toString())
            val pending = PendingIntent.getBroadcast(
                app,
                (System.nanoTime() and 0x7fffffffL).toInt(),
                sentIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val sm = manager(app)
            val parts = sm.divideMessage(body)
            if (parts.size > 1) {
                val intents = ArrayList<PendingIntent>()
                for (p in parts) intents.add(pending)
                sm.sendMultipartTextMessage(address, null, parts, intents, null)
            } else {
                sm.sendTextMessage(address, null, body, pending, null)
            }
            true
        } catch (e: Exception) {
            false
        }
    }
}
