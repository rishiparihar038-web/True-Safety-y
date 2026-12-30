package com.truesafety.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.CallLog
import android.provider.Settings
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private var pageReady = false

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        requestOverlayPermissionIfNeeded()
        if (pageReady) pushRealCallLogToWebView()
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        webView = WebView(this)
        setContentView(webView)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
        }
        webView.addJavascriptInterface(AndroidBridge(), "AndroidBridge")
        webView.webChromeClient = WebChromeClient()
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val uri = request?.url ?: return false
                val scheme = uri.scheme?.lowercase().orEmpty()
                val host = uri.host?.lowercase().orEmpty()
                if (scheme in setOf("tel", "sms", "smsto", "mailto") ||
                    host == "wa.me" || host == "api.whatsapp.com"
                ) {
                    val action = if (scheme == "tel") Intent.ACTION_DIAL else Intent.ACTION_VIEW
                    return try {
                        startActivity(Intent(action, uri))
                        true
                    } catch (_: Exception) {
                        true
                    }
                }
                return false
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                pageReady = true
                val safeUrl = JSONObject.quote(SupabaseConfig.URL)
                val safeKey = JSONObject.quote(SupabaseConfig.ANON_KEY)
                view?.evaluateJavascript(
                    "window.TrueSafetyApp && window.TrueSafetyApp.configureSupabase($safeUrl, $safeKey);",
                    null
                )
                pushRealCallLogToWebView()
            }
        }

        webView.loadUrl("file:///android_asset/true_safety_demo.html")
        requestRuntimePermissions()
    }

    override fun onResume() {
        super.onResume()
        if (pageReady) {
            pushRealCallLogToWebView()
        }
    }

    private fun requestRuntimePermissions() {
        val needed = mutableListOf(
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.READ_CONTACTS
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = needed.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            permissionsLauncher.launch(missing.toTypedArray())
        } else {
            requestOverlayPermissionIfNeeded()
        }
    }

    private fun requestOverlayPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            try { startActivity(intent) } catch (_: Exception) {}
        }
    }

    private fun pushRealCallLogToWebView() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALL_LOG)
            != PackageManager.PERMISSION_GRANTED
        ) return

        val items = JSONArray()
        val sdf = SimpleDateFormat("hh:mm a", Locale.getDefault())
        try {
            val cursor = contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(
                    CallLog.Calls._ID,
                    CallLog.Calls.NUMBER,
                    CallLog.Calls.CACHED_NAME,
                    CallLog.Calls.TYPE,
                    CallLog.Calls.DATE
                ),
                null,
                null,
                "${CallLog.Calls.DATE} DESC"
            )
            cursor?.use { c ->
                var count = 0
                while (c.moveToNext() && count < 30) {
                    val id = c.getString(0) ?: "c_$count"
                    val number = c.getString(1).orEmpty()
                    val cachedName = c.getString(2).orEmpty().ifBlank { number }
                    val callType = c.getInt(3)
                    val dateMs = c.getLong(4)

                    val dir = when (callType) {
                        CallLog.Calls.MISSED_TYPE, CallLog.Calls.REJECTED_TYPE -> "missed"
                        CallLog.Calls.OUTGOING_TYPE -> "outgoing"
                        else -> "incoming"
                    }
                    val initial = cachedName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"

                    val obj = JSONObject()
                        .put("id", id)
                        .put("name", cachedName)
                        .put("number", number)
                        .put("type", if (callType == CallLog.Calls.BLOCKED_TYPE) "scam" else "unknown")
                        .put("dir", dir)
                        .put("avatar", initial)
                        .put("avatarBg", if (callType == CallLog.Calls.BLOCKED_TYPE) "bg-[#3D1214] text-red-400" else "bg-[#1A2230] text-slate-200")
                        .put("signals", if (callType == CallLog.Calls.BLOCKED_TYPE) 1 else 0)
                        .put("time", sdf.format(Date(dateMs)))
                    items.put(obj)
                    count++
                }
            }
        } catch (_: Exception) {
            return
        }

        val json = items.toString()
        webView.post {
            webView.evaluateJavascript(
                "window.TrueSafetyApp && window.TrueSafetyApp.setCallLog($json);",
                null
            )
        }
    }

    inner class AndroidBridge {
        @JavascriptInterface
        fun openNotificationAccessSettings() {
            runOnUiThread {
                try {
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                } catch (_: Exception) {}
            }
        }

        @JavascriptInterface
        fun openUsageAccessSettings() {
            runOnUiThread {
                try {
                    startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                } catch (_: Exception) {}
            }
        }

        @JavascriptInterface
        fun dial1930() {
            runOnUiThread {
                try {
                    startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:1930")))
                } catch (_: Exception) {}
            }
        }
    }
}
