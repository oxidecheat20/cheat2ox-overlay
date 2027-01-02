package com.cheat2ox.overlay

import android.annotation.SuppressLint
import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.io.BufferedReader
import java.io.File
import java.io.FileReader
import kotlin.concurrent.thread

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
            text = if (canDrawOverlays()) "Start menu + ESP" else "Grant overlay permission"
            setOnClickListener {
                if (!canDrawOverlays()) requestOverlayPermission() else startAll()
            }
        }
        val stopBtn = Button(this).apply {
            text = "Stop all"
            setOnClickListener {
                stopService(Intent(this@MainActivity, OverlayService::class.java))
                stopService(Intent(this@MainActivity, EspOverlayService::class.java))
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

    private fun startAll() {
        val i1 = Intent(this, OverlayService::class.java)
        val i2 = Intent(this, EspOverlayService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(i1); startForegroundService(i2)
        } else { startService(i1); startService(i2) }
    }
}

class OverlayService : Service() {
    private lateinit var wm: WindowManager
    private lateinit var webView: WebView
    private lateinit var params: WindowManager.LayoutParams

    inner class JsBridge {
        @JavascriptInterface fun stopOverlay() { stopSelf() }

        private fun setFlag(name: String, on: Boolean) {
            try {
                val dir = getExternalFilesDir(null)
                File(dir, "$name.flag").writeText(if (on) "1" else "0")
            } catch (_: Exception) {}
        }

        @JavascriptInterface fun setEspEnabled(v: Boolean) = setFlag("esp_on", v)
        @JavascriptInterface fun setAimEnabled(v: Boolean) = setFlag("aim_on", v)
        @JavascriptInterface fun setNoRecoil(v: Boolean) = setFlag("norecoil_on", v)
        @JavascriptInterface fun setFly(v: Boolean) = setFlag("fly_on", v)
        @JavascriptInterface fun setSpeedHack(v: Boolean) = setFlag("speed_on", v)
        @JavascriptInterface fun setSpider(v: Boolean) = setFlag("spider_on", v)
        @JavascriptInterface fun setItemEsp(v: Boolean) = setFlag("items_on", v)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate() {
        super.onCreate()
        startForeground(1, buildNotification())
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val dm = resources.displayMetrics

        val width = (dm.widthPixels * 0.55).toInt()
        val height = (dm.heightPixels * 0.55).toInt()

        params = WindowManager.LayoutParams(
            width, height,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (dm.widthPixels * 0.05).toInt()
            y = (dm.heightPixels * 0.1).toInt()
        }

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            setBackgroundColor(0)
            webViewClient = WebViewClient()
            addJavascriptInterface(JsBridge(), "Android")
            loadUrl("file:///android_asset/index.html")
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

class EspOverlayService : Service() {
    private lateinit var wm: WindowManager
    private lateinit var view: EspView
    private lateinit var params: WindowManager.LayoutParams
    private var running = true

    override fun onCreate() {
        super.onCreate()
        startForeground(2, buildNotification())
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val dm = resources.displayMetrics
        view = EspView(this)
        params = WindowManager.LayoutParams(
            dm.widthPixels, dm.heightPixels,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0; y = 0
        }
        wm.addView(view, params)

        thread {
            while (running) {
                try {
                    val flag = File(getExternalFilesDir(null), "esp_on.flag")
                    val on = flag.exists() && flag.readText().trim() == "1"
                    if (on) {
                        val f = File(getExternalFilesDir(null), "esp.txt")
                        if (f.exists()) {
                            val boxes = ArrayList<RectF>()
                            BufferedReader(FileReader(f)).use { br ->
                                var line: String?
                                while (br.readLine().also { line = it } != null) {
                                    val p = line!!.split(",")
                                    if (p.size == 4) {
                                        val x = p[0].toFloatOrNull() ?: continue
                                        val y = p[1].toFloatOrNull() ?: continue
                                        val w = p[2].toFloatOrNull() ?: continue
                                        val h = p[3].toFloatOrNull() ?: continue
                                        boxes.add(RectF(x, y, x + w, y + h))
                                    }
                                }
                            }
                            view.setBoxes(boxes)
                        }
                    } else {
                        view.setBoxes(emptyList())
                    }
                    Thread.sleep(50)
                } catch (_: Exception) {}
            }
        }.start()
    }

    override fun onDestroy() {
        super.onDestroy()
        running = false
        if (::view.isInitialized) wm.removeView(view)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(): Notification {
        val chId = "esp"
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(NotificationChannel(chId, "ESP", NotificationManager.IMPORTANCE_LOW))
        }
        return Notification.Builder(this, chId)
            .setContentTitle("Cheat2Ox ESP running")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .build()
    }
}

class EspView(context: Context) : View(context) {
    private val boxes = ArrayList<RectF>()
    private val paint = Paint().apply {
        color = 0xFFE05D9E.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 3f
        isAntiAlias = true
    }

    init {
        isClickable = false
        isFocusable = false
    }

    fun setBoxes(newBoxes: List<RectF>) {
        boxes.clear()
        boxes.addAll(newBoxes)
        postInvalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        for (r in boxes) canvas.drawRect(r, paint)
    }
}
