package com.cheat2ox.overlay

import android.annotation.SuppressLint
import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
            gravity = Gravity.CENTER
        }
        val title = TextView(this).apply { text = "Cheat2Ox Overlay"; textSize = 22f }
        val btn = Button(this).apply {
            text = if (canDrawOverlays()) "Start floating menu" else "Grant overlay permission"
            setOnClickListener {
                if (!canDrawOverlays()) requestOverlayPermission() else startOverlay()
            }
        }
        val stopBtn = Button(this).apply {
            text = "Stop floating menu"
            setOnClickListener {
                stopService(Intent(this@MainActivity, OverlayService::class.java))
            }
        }
        layout.addView(title)
        layout.addView(btn)
        layout.addView(stopBtn)
        setContentView(layout)
    }

    private fun canDrawOverlays(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Settings.canDrawOverlays(this) else true

    private fun requestOverlayPermission() {
        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
    }

    private fun startOverlay() {
        val i = Intent(this, OverlayService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(i) else startService(i)
    }
}

class OverlayService : Service() {
    private lateinit var wm: WindowManager
    private lateinit var webView: WebView
    private lateinit var params: WindowManager.LayoutParams

    private var initialX = 0
    private var initialY = 0
    private var initialTouchX = 0f
    private var initialTouchY = 0f
    private var isDragging = false

    inner class JsBridge {
        @JavascriptInterface fun stopOverlay() { stopSelf() }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate() {
        super.onCreate()
        startForeground(1, buildNotification())
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val dm = resources.displayMetrics

        val width = (dm.widthPixels * 0.92).toInt()
        val height = (dm.heightPixels * 0.78).toInt()

        params = WindowManager.LayoutParams(
            width,
            height,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (dm.widthPixels * 0.04).toInt()
            y = (dm.heightPixels * 0.11).toInt()
        }

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            setBackgroundColor(0)
            webViewClient = WebViewClient()
            addJavascriptInterface(JsBridge(), "Android")
            loadUrl("file:///android_asset/index.html")

            setOnTouchListener { _, event ->
                val density = resources.displayMetrics.density
                val topBarHeight = 44 * density

                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        if (event.y <= topBarHeight) {
                            initialX = params.x
                            initialY = params.y
                            initialTouchX = event.rawX
                            initialTouchY = event.rawY
                            isDragging = true
                            true
                        } else {
                            isDragging = false
                            false
                        }
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (isDragging) {
                            params.x = (initialX + (event.rawX - initialTouchX).toInt()).coerceAtLeast(0)
                            params.y = (initialY + (event.rawY - initialTouchY).toInt()).coerceAtLeast(0)
                            wm.updateViewLayout(webView, params)
                            true
                        } else false
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        isDragging = false
                        false
                    }
                    else -> false
                }
            }
        }

        wm.addView(webView, params)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::webView.isInitialized) wm.removeView(webView)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(): Notification {
        val chId = "overlay"
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(NotificationChannel(chId, "Overlay", NotificationManager.IMPORTANCE_LOW))
        }
        return Notification.Builder(this, chId)
            .setContentTitle("Cheat2Ox running")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .build()
    }
}
