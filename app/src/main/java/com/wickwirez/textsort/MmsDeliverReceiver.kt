package com.wickwirez.textsort

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Picture and group messages are not supported yet. We let you know one arrived. */
class MmsDeliverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Notifier.showNote(
            context.applicationContext,
            "Picture or group message",
            "A picture or group message arrived, but TextSort can't download or show those yet."
        )
    }
}
