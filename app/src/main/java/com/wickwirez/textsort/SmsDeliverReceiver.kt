package com.wickwirez.textsort

import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.provider.Telephony

/**
 * Runs when TextSort is the default texting app. The default app is responsible for saving incoming
 * texts to the phone's SMS database, so we save, sort, and notify.
 */
class SmsDeliverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION) return
        val msgs = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return

        val bodies = LinkedHashMap<String, StringBuilder>()
        val sentAt = HashMap<String, Long>()
        for (m in msgs) {
            val a = m.originatingAddress ?: "Unknown"
            bodies.getOrPut(a) { StringBuilder() }.append(m.messageBody ?: "")
            sentAt[a] = m.timestampMillis
        }

        for ((address, body) in bodies) {
            val v = ContentValues()
            v.put(Telephony.Sms.ADDRESS, address)
            v.put(Telephony.Sms.BODY, body.toString())
            v.put(Telephony.Sms.DATE, System.currentTimeMillis())
            v.put(Telephony.Sms.DATE_SENT, sentAt[address] ?: 0L)
            v.put(Telephony.Sms.READ, 0)
            v.put(Telephony.Sms.SEEN, 0)
            v.put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX)
            try {
                context.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, v)
            } catch (e: Exception) {
                // Nothing more we can do here.
            }
        }

        val app = context.applicationContext
        val pending = goAsync()
        Thread {
            try {
                SmsSync.syncNew(app)
                for ((address, body) in bodies) {
                    Notifier.show(app, address, SmsSync.contactName(app, address), body.toString())
                }
            } finally {
                pending.finish()
            }
        }.start()
    }
}
