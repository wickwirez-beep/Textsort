package com.wickwirez.textsort

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Telephony

/** Marks a sent text as failed if the phone could not send it. */
class SmsSentReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (resultCode == Activity.RESULT_OK) return
        val uri = intent.getStringExtra("uri") ?: return
        try {
            val cv = ContentValues()
            cv.put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_FAILED)
            context.contentResolver.update(Uri.parse(uri), cv, null, null)
        } catch (e: Exception) {
            // Nothing else to do.
        }
    }
}
