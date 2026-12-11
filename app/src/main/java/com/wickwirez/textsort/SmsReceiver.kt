package com.wickwirez.textsort

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony

/**
 * Fires when a text arrives. The default messaging app writes the message to the phone's SMS
 * database a moment later, so we wait, then import and sort whatever is new.
 */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val pending = goAsync()
        val app = context.applicationContext
        Thread {
            try {
                Thread.sleep(2500)
                SmsSync.syncNew(app)
                Thread.sleep(3500)
                SmsSync.syncNew(app)
            } catch (e: Exception) {
                // Nothing to do; the next app open or text catches up.
            } finally {
                pending.finish()
            }
        }.start()
    }
}
