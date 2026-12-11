package com.wickwirez.textsort

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Required for Android to let TextSort briefly become the default texting app. Picture messages are not handled. */
class MmsDeliverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {}
}
