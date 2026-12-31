```kotlin
package com.truesafety.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.ContactsContract
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class OverlayService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    @Volatile private var isServiceDestroyed = false
    private val autoDismissRunnable = Runnable {
        removeOverlay()
        stopSelf()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isServiceDestroyed = false
        startOverlayForeground()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DISMISS_DELAYED) {
            mainHandler.removeCallbacks(autoDismissRunnable)
            if (overlayView != null) {
                mainHandler.postDelayed(autoDismissRunnable, 5_000L)
            } else {
                stopSelf()
            }
            return START_NOT_STICKY
        }
        mainHandler.removeCallbacks(autoDismissRunnable)
        val rawNumber = intent?.getStringExtra(EXTRA_NUMBER) ?: run {
            stopSelf()
            return START_NOT_STICKY
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        val phone = normalizeE164(rawNumber)
        val activeRemoteApp = ScreenShareGuard.detectActiveRemoteApp(this)
        val contactName = lookupLocalContactName(rawNumber)

        if (contactName != null && activeRemoteApp == null) {
            showOverlay(phone, contactName, 0, 0, false, "Saved Contact", null)
            return START_NOT_STICKY
        }

        showOverlay(
            number = phone,
            name = contactName ?: "Checking Caller ID...",
            risk = 0,
            signals = 0,
            isScam = activeRemoteApp != null,
            statusText = if (activeRemoteApp != null) "Active Remote App: $activeRemoteApp" else "Looking up...",
            remoteApp = activeRemoteApp
        )
        fetchCallerFromSupabase(phone, contactName, activeRemoteApp)
        return START_NOT_STICKY
    }

    private fun startOverlayForeground() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Caller ID Protection",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Displays real-time True Safety caller ID popup on incoming calls."
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.sym_call_incoming)
            .setContentTitle("True Safety Active")
            .setContentText("Checking incoming caller ID for fraud signals")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun normalizeE164(raw: String): String {
        val digits = raw.replace(Regex("\\D"), "")
        return when {
            digits.length == 10 -> "+91$digits"
            digits.length == 12 && digits.startsWith("91") -> "+$digits"
            digits.isEmpty() -> raw.trim()
            else -> "+$digits"
        }
    }

    private fun lookupLocalContactName(rawNumber: String): String? {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS)
            != PackageManager.PERMISSION_GRANTED
        ) return null
        return try {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(rawNumber)
            )
            contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null, null, null
            )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchCallerFromSupabase(phone: String, fallbackContactName: String?, remoteApp: String?) {
        if (!SupabaseConfig.URL.startsWith("https://") || SupabaseConfig.ANON_KEY.isBlank()) {
            postOverlayUpdate(phone, fallbackContactName ?: "Unknown Caller", if (remoteApp != null) 85 else 0, 0, remoteApp != null, "No spam reports yet", remoteApp)
            return
        }
        thread {
            var conn: HttpURLConnection? = null
            try {
                val endpoint = URL("${SupabaseConfig.URL.trimEnd('/')}/rest/v1/rpc/lookup_caller")
                conn = (endpoint.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 4500
                    readTimeout = 4500
                    setRequestProperty("apikey", SupabaseConfig.ANON_KEY)
                    setRequestProperty("Authorization", "Bearer ${SupabaseConfig.ANON_KEY}")
                    setRequestProperty("Content-Type", "application/json")
                }
                OutputStreamWriter(conn.outputStream).use {
                    it.write(JSONObject().put("p_phone", phone).toString())
                }
                val code = conn.responseCode
                if (code in 200..299) {
                    val arr = JSONArray(conn.inputStream.bufferedReader().readText())
                    if (arr.length() > 0) {
                        val hit = arr.getJSONObject(0)
                        val name = hit.optString("display_name").ifBlank { fallbackContactName ?: "Unknown Caller" }
                        val risk = hit.optInt("risk_score", 0)
                        val signals = hit.optInt("spam_signals", 0)
                        val isScam = risk >= 65 || remoteApp != null
                        val status = if (remoteApp != null) "Active Remote App: $remoteApp" else "$signals spam"
                        postOverlayUpdate(phone, name, if (remoteApp != null) maxOf(risk, 85) else risk, signals, isScam, status, remoteApp)
                    } else {
                        postOverlayUpdate(phone, fallbackContactName ?: "Unknown Caller", if (remoteApp != null) 85 else 0, 0, remoteApp != null, "No spam", remoteApp)
                    }
                } else {
                    postOverlayUpdate(phone, fallbackContactName ?: "Unknown Caller", if (remoteApp != null) 85 else 0, 0, remoteApp != null, "Lookup ($code)", remoteApp)
                }
            } catch (_: Exception) {
                postOverlayUpdate(phone, fallbackContactName ?: "Unknown Caller", if (remoteApp != null) 85 else 0, 0, remoteApp != null, "Offline", remoteApp)
            } finally {
                conn?.disconnect()
            }
        }
    }

    private fun reportSpamNumber(phone: String) {
        if (!SupabaseConfig.URL.startsWith("https://")) return
        thread {
            var conn: HttpURLConnection? = null
            try {
                val endpoint = URL("${SupabaseConfig.URL.trimEnd('/')}/rest/v1/rpc/report_spam_number")
                conn = (endpoint.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 4500
                    readTimeout = 4500
                    setRequestProperty("apikey", SupabaseConfig.ANON_KEY)
                    setRequestProperty("Authorization", "Bearer ${SupabaseConfig.ANON_KEY}")
                    setRequestProperty("Content-Type", "application/json")
                }
                val payload = JSONObject()
                    .put("p_phone", phone)
                    .put("p_category", "scam")
                    .put("p_note", "Reported from incoming call overlay")
                OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }
                val ok = conn.responseCode in 200..299
                mainHandler.post {
                    Toast.makeText(
                        this@OverlayService,
                        if (ok) "Spam reported to True Safety" else "Could not report spam",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } catch (_: Exception) {
            } finally {
                conn?.disconnect()
            }
        }
    }

    private fun postOverlayUpdate(
        number: String, name: String, risk: Int, signals: Int,
        isScam: Boolean, statusText: String, remoteApp: String?
    ) {
        mainHandler.post {
            if (!isServiceDestroyed) {
                showOverlay(number, name, risk, signals, isScam, statusText, remoteApp)
            }
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun showOverlay(
        number: String, name: String, risk: Int, signals: Int,
        isScam: Boolean, statusText: String, remoteApp: String?
    ) {
        removeOverlay()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        // Final AMOLED Dark Theme: Emerald Green accent (#22C55E), switching to red only for remote-app critical alert
        val accentHex = if (remoteApp != null) "#EF4444" else "#22C55E"
        val accentSoftBg = if (remoteApp != null) "#3D1214" else "#0F2F1E"
        val pillTextHex = if (remoteApp != null) "#FCA5A5" else "#4ADE80"
        val accentColor = Color.parseColor(accentHex)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }

        // Sleek AMOLED Dark Card (#0F141C) with subtle 1dp green/red border
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0F141C"))
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), accentColor)
            }
            setPadding(dp(16), dp(12), dp(16), dp(14))
        }

        // Header Row: dot + TRUE SAFETY | X close
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(10))
        }
        val dot = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(8), dp(8)).apply { rightMargin = dp(8) }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(accentColor)
            }
        }
        val brandTv = TextView(this).apply {
            text = if (remoteApp != null) "TRUE SAFETY · $remoteApp ACTIVE" else "TRUE SAFETY"
            setTextColor(accentColor)
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val closeX = TextView(this).apply {
            text = "✕"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 15f
            setPadding(dp(8), 0, dp(2), 0)
            setOnClickListener { removeOverlay(); stopSelf() }
        }
        header.addView(dot)
        header.addView(brandTv)
        header.addView(closeX)

        // Main Info Row: Circular Shield Avatar + Name/Pill/Number/Risk Bar
        val infoRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(2), 0, dp(12))
        }
        val shieldCircle = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(50), dp(50)).apply { rightMargin = dp(14) }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(accentSoftBg))
            }
        }
        shieldCircle.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_ts_shield)
            setColorFilter(accentColor)
            layoutParams = LinearLayout.LayoutParams(dp(24), dp(24))
        })

        val infoCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val nameTv = TextView(this).apply {
            text = name
            setTextColor(Color.WHITE)
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, dp(8), 0)
        }
        val pillTv = TextView(this).apply {
            text = if (signals > 0) "$signals spam" else if (isScam) "Alert" else statusText
            setTextColor(Color.parseColor(pillTextHex))
            textSize = 10.5f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(2), dp(8), dp(2))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(accentSoftBg))
                cornerRadius = dp(12).toFloat()
            }
        }
        titleRow.addView(nameTv)
        titleRow.addView(pillTv)

        val numTv = TextView(this).apply {
            text = number
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 13f
            setPadding(0, dp(2), 0, dp(8))
        }

        // Thin AI Risk Bar
        val clampedRisk = risk.coerceIn(0, 100)
        val barTrack = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(4))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E293B"))
                cornerRadius = dp(4).toFloat()
            }
        }
        val barFill = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(4), clampedRisk.coerceAtLeast(3).toFloat())
            background = GradientDrawable().apply {
                setColor(accentColor)
                cornerRadius = dp(4).toFloat()
            }
        }
        val barRest = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(4), (100 - clampedRisk.coerceAtLeast(3)).toFloat())
        }
        barTrack.addView(barFill)
        barTrack.addView(barRest)

        val riskTv = TextView(this).apply {
            text = "AI Risk $clampedRisk%"
            setTextColor(Color.parseColor(pillTextHex))
            textSize = 11f
            setPadding(0, dp(4), 0, 0)
        }

        infoCol.addView(titleRow)
        infoCol.addView(numTv)
        infoCol.addView(barTrack)
        infoCol.addView(riskTv)

        infoRow.addView(shieldCircle)
        infoRow.addView(infoCol)

        // Hairline Divider
        val divider = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply {
                bottomMargin = dp(12)
            }
            setBackgroundColor(Color.parseColor("#1E293B"))
        }

        // 4 Circular Icon Actions: WhatsApp | 1930 | Block | Save
        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        fun makeCircleAction(label: String, iconRes: Int, tintHex: String, onClick: () -> Unit): LinearLayout {
            return LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener { onClick() }

                val circle = LinearLayout(this@OverlayService).apply {
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.parseColor("#171E28"))
                    }
                    addView(ImageView(this@OverlayService).apply {
                        setImageResource(iconRes)
                        setColorFilter(Color.parseColor(tintHex))
                        layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
                    })
                }
                val lbl = TextView(this@OverlayService).apply {
                    text = label
                    setTextColor(Color.parseColor("#CBD5E1"))
                    textSize = 10.5f
                    setPadding(0, dp(5), 0, 0)
                }
                addView(circle)
                addView(lbl)
            }
        }

        actionsRow.addView(makeCircleAction("WhatsApp", R.drawable.ic_ts_chat, "#22C55E") {
            val digits = number.replace(Regex("\\D"), "")
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digits")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            } catch (_: Exception) {}
        })
        actionsRow.addView(makeCircleAction("1930", R.drawable.ic_ts_phone, "#F59E0B") {
            try {
                startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:1930")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            } catch (_: Exception) {}
            removeOverlay(); stopSelf()
        })
        actionsRow.addView(makeCircleAction("Block", R.drawable.ic_ts_block, "#EF4444") {
            reportSpamNumber(number)
            removeOverlay(); stopSelf()
        })
        actionsRow.addView(makeCircleAction("Save", R.drawable.ic_ts_save, "#60A5FA") {
            try {
                val saveIntent = Intent(Intent.ACTION_INSERT).apply {
                    type = ContactsContract.Contacts.CONTENT_TYPE
                    putExtra(ContactsContract.Intents.Insert.PHONE, number)
                    putExtra(ContactsContract.Intents.Insert.NAME, if (name.startsWith("Unknown") || name.startsWith("Checking")) "" else name)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(saveIntent)
            } catch (_: Exception) {}
            removeOverlay(); stopSelf()
        })

        card.addView(header)
        card.addView(infoRow)
        card.addView(divider)
        card.addView(actionsRow)

        // Slim Dark AdMob Banner Strip Directly Below Card
        val adStrip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0B0E12"))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), Color.parseColor("#1E293B"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        adStrip.addView(TextView(this).apply {
            text = "AD"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 9.5f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(6), dp(2), dp(6), dp(2))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#171E28"))
                cornerRadius = dp(4).toFloat()
            }
        })
        adStrip.addView(TextView(this).apply {
            text = "Sponsored Banner Slot"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 11.5f
            setPadding(dp(10), 0, 0, 0)
        })

        root.addView(card)
        root.addView(adStrip)

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        overlayView = root
        try {
            windowManager?.addView(root, params)
        } catch (_: Exception) {
            stopSelf()
        }
    }

    private fun removeOverlay() {
        overlayView?.let {
            try { windowManager?.removeView(it) } catch (_: Exception) {}
        }
        overlayView = null
    }

    override fun onDestroy() {
        isServiceDestroyed = true
        mainHandler.removeCallbacksAndMessages(null)
        removeOverlay()
        super.onDestroy()
    }

    companion object {
        const val ACTION_SHOW = "com.truesafety.app.ACTION_SHOW_OVERLAY"
        const val ACTION_DISMISS_DELAYED = "com.truesafety.app.ACTION_DISMISS_DELAYED"
        const val EXTRA_NUMBER = "extra_number"
        private const val CHANNEL_ID = "true_safety_overlay"
        private const val NOTIF_ID = 1001
    }
}
```
