package com.wickwirez.textsort

import android.app.Service
import android.content.Intent
import android.os.IBinder

/** Required for the default-texting-app role ("respond via message"). Does nothing. */
class RespondService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        stopSelf()
        return START_NOT_STICKY
    }
}
