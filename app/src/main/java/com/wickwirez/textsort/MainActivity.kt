package com.wickwirez.textsort

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.provider.Settings
import android.provider.Telephony
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat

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

    private val notificationLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private val pickContactLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val uri = result.data?.data
            if (result.resultCode == RESULT_OK && uri != null) {
                try {
                    contentResolver.query(
                        uri, arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null
                    )?.use { c ->
                        if (c.moveToFirst()) vm.updateComposeTo(c.getString(0) ?: "")
                    }
                } catch (e: Exception) {
                    Toast.makeText(this, "Could not read that contact.", Toast.LENGTH_SHORT).show()
                }
            }
        }

    private val roleLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            vm.permissionChanged()
            if (SmsSync.isDefaultSmsApp(this)) {
                askForNotifications()
                vm.purge()
                Toast.makeText(this, "TextSort is now your texting app.", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this, "Not changed. TextSort is not the default texting app.", Toast.LENGTH_LONG).show()
            }
        }

    private fun askForNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    /** One-time: asks Android to make TextSort the default texting app. */
    private fun makeDefault() {
        if (SmsSync.isDefaultSmsApp(this)) {
            Toast.makeText(this, "TextSort is already the default texting app.", Toast.LENGTH_SHORT).show()
            return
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

    /** Opens a conversation from a notification, or the compose screen from a "text this number" tap. */
    private fun handleIntent(i: Intent?) {
        if (i == null) return
        val address = i.getStringExtra("address")
        if (address != null) {
            i.removeExtra("address")
            vm.openThread(address, null)
            return
        }
        if (i.action == Intent.ACTION_SENDTO || i.action == Intent.ACTION_SEND) {
            val data = i.data
            if (data != null) {
                val number = Uri.decode(data.schemeSpecificPart.substringBefore('?'))
                i.action = Intent.ACTION_MAIN
                vm.openCompose(number, i.getStringExtra("sms_body"))
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            TextSortTheme {
                Root(
                    vm = vm,
                    onAsk = {
                        permissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.READ_SMS,
                                Manifest.permission.RECEIVE_SMS,
                                Manifest.permission.READ_CONTACTS,
                                Manifest.permission.SEND_SMS
                            )
                        )
                    },
                    onSettings = {
                        startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + packageName)
                            )
                        )
                    },
                    onMakeDefault = { makeDefault() },
                    onPickContact = {
                        pickContactLauncher.launch(
                            Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)
                        )
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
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
