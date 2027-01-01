package com.dshrelay.app.util

import android.os.Build

/** Default device name shown on the pairing screen: the phone model, falling back to "Android". */
object DeviceNames {
    fun default(): String {
        val model = Build.MODEL?.trim().orEmpty()
        return if (model.isNotEmpty() && !model.equals("unknown", ignoreCase = true)) model else "Android"
    }
}
