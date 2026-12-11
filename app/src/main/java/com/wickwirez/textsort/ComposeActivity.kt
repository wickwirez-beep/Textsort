package com.wickwirez.textsort

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Telephony

/**
 * Required for the default-texting-app role. TextSort has no compose screen, so anything sent here
 * (like tapping a phone number) is passed straight on to your real messaging app.
 */
class ComposeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val def = Telephony.Sms.getDefaultSmsPackage(this)
        if (def != null && def != packageName) {
            val forward = Intent(intent)
            forward.component = null
            forward.setPackage(def)
            try {
                startActivity(forward)
            } catch (e: Exception) {
                // No other app to hand it to.
            }
        }
        finish()
    }
}
