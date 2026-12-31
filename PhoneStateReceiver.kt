package com.truesafety.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat

class PhoneStateReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return

        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        @Suppress("DEPRECATION")
        val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)

        when (state) {
            TelephonyManager.EXTRA_STATE_RINGING -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
                    return
                }
                // Android 9+ fires two broadcasts; ignore ```kotlin
package com.truesafety.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat

class PhoneStateReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return

        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        @Suppress("DEPRECATION")
        val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)

        when (state) {
            TelephonyManager.EXTRA_STATE_RINGING -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
                    return
                }
                if (!number.isNullOrBlank()) {
                    val overlayIntent = Intent(context, OverlayService::class.java).apply {
                        action = OverlayService.ACTION_SHOW
                        putExtra(OverlayService.EXTRA_NUMBER, number)
                    }
                    try {
                        ContextCompat.startForegroundService(context, overlayIntent)
                    } catch (_: Exception) {
                    }
                }
            }
            TelephonyManager.EXTRA_STATE_IDLE -> {
                try {
                    context.startService(Intent(context, OverlayService::class.java).apply {
                        action = OverlayService.ACTION_DISMISS_DELAYED
                    })
                } catch (_: Exception) {
                }
            }
        }
    }
}
```
