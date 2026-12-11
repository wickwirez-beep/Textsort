package com.wickwirez.textsort

import android.Manifest
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Bundle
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
