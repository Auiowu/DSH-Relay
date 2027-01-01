package com.dshrelay.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.remember
import com.dshrelay.app.ui.RelayApp
import com.dshrelay.app.ui.theme.SharedPreferencesDeviceNameStore
import com.dshrelay.app.ui.theme.SharedPreferencesThemeStore
import com.dshrelay.app.util.DeviceNames

/** Single-activity entry point. */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repository = (application as RelayApplication).repository
        setContent {
            val themeStore = remember { SharedPreferencesThemeStore(applicationContext) }
            val deviceNameStore = remember { SharedPreferencesDeviceNameStore(applicationContext) }
            val defaultDeviceName = remember { DeviceNames.default() }
            RelayApp(
                repository = repository,
                themeStore = themeStore,
                deviceNameStore = deviceNameStore,
                defaultDeviceName = defaultDeviceName,
            )
        }
    }
}
