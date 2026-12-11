package com.wickwirez.textsort

import android.Manifest
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.app.role.RoleManager
import android.os.Build
import android.os.Bundle
import android.provider.Telephony
import android.widget.Toast
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            vm.sync()
        }
    }

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            vm.permissionChanged()
        }

    private val roleLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (Telephony.Sms.getDefaultSmsPackage(this) == packageName) {
                vm.purge()
            } else {
                Toast.makeText(this, "Not changed. Nothing was deleted from Messages.", Toast.LENGTH_LONG).show()
            }
        }

    /** Asks Android to make TextSort the default texting app for a moment, then wipes deleted texts. */
    private fun startPurge() {
        val current = Telephony.Sms.getDefaultSmsPackage(this)
        if (current == packageName) {
            vm.purge()
            return
        }
        if (current != null) {
            getSharedPreferences("textsort", MODE_PRIVATE).edit().putString("prev_sms", current).apply()
        }
        val intent: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_SMS)) {
                rm.createRequestRoleIntent(RoleManager.ROLE_SMS)
            } else {
                null
            }
        } else {
            Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT)
                .putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, packageName)
        }
        if (intent == null) {
            Toast.makeText(this, "This phone won't let TextSort become the default texting app.", Toast.LENGTH_LONG).show()
            return
        }
        roleLauncher.launch(intent)
    }

    /** Hands the default-texting-app role back to the app you had before. */
    private fun switchBack() {
        val prev = getSharedPreferences("textsort", MODE_PRIVATE).getString("prev_sms", null)
        try {
            if (prev != null) {
                startActivity(
                    Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT)
                        .putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, prev)
                )
            } else {
                startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
            }
        } catch (e: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
            } catch (e2: Exception) {
                Toast.makeText(this, "Open Settings > Apps > Default apps > SMS app", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TextSortTheme {
                Root(
                    vm = vm,
                    onAsk = {
                        permissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.READ_SMS,
                                Manifest.permission.RECEIVE_SMS,
                                Manifest.permission.READ_CONTACTS
                            )
                        )
                    },
                    onPurge = { startPurge() },
                    onSwitchBack = { switchBack() },
                    onSettings = {
                        startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + packageName)
                            )
                        )
                    }
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        try {
            contentResolver.registerContentObserver(Uri.parse("content://sms"), true, observer)
        } catch (e: Exception) {
            // Live updates are a bonus; resume still catches up.
        }
    }

    override fun onResume() {
        super.onResume()
        vm.permissionChanged()
    }

    override fun onStop() {
        super.onStop()
        try {
            contentResolver.unregisterContentObserver(observer)
        } catch (e: Exception) {
        }
    }
}
