package com.truesafety.app

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process

object ScreenShareGuard {

    private val REMOTE_ACCESS_PACKAGES = mapOf(
        "com.anydesk.anydeskandroid" to "AnyDesk",
        "com.teamviewer.teamviewer.market.mobile" to "TeamViewer",
        "com.teamviewer.quicksupport.market" to "TeamViewer QuickSupport",
        "com.carriez.flutter_hbb" to "RustDesk",
        "com.microsoft.rdc.androidx" to "Remote Desktop",
        "com.splashtop.remote.pad.v2" to "Splashtop"
    )

    fun hasUsageStatsPermission(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Returns the remote screen-share app name if used in the last 3 minutes, else null. */
    fun detectActiveRemoteApp(context: Context): String? {
        if (!hasUsageStatsPermission(context)) return null
        return try {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val now = System.currentTimeMillis()
            val events = usm.queryEvents(now - 3 * 60 * 1000L, now)
            val event = UsageEvents.Event()
            var lastMatch: String? = null
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                    event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
                ) {
                    val pkg = event.packageName ?: continue
                    val appName = REMOTE_ACCESS_PACKAGES[pkg]
                    if (appName != null) {
                        lastMatch = appName
                    }
                }
            }
            lastMatch
        } catch (_: Exception) {
            null
        }
    }
}
