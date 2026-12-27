package com.example.gametranslator

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions

class TranslatorService : Service() {

    private lateinit var windowManager: WindowManager
    private var barContainer: LinearLayout? = null
    private var barParams: WindowManager.LayoutParams? = null
    private var subtitleText: TextView? = null
    private var toggleButton: Button? = null

    private var isBarVisible = true
    private var isLocked = false
    private var translator: Translator? = null

    // إعدادات قابلة للتعديل والحفظ
    private var alphaLevel = 0.78f   // 0.25f خفيف جداً - 1.0f غامق
    private var textSizeSp = 16f     // 12f صغير - 26f كبير
    private var posX = 24
    private var posY = 260

    private val prefs by lazy {
        getSharedPreferences("overlay_prefs", Context.MODE_PRIVATE)
    }

    private val handler = Handler(Looper.getMainLooper())
    private var lastDemoIndex = 0
    private val sampleLines = listOf(
        "Hold the line! We are moving at dawn.",
        "Where did you find that ancient scroll?",
        "Watch your back, they are flanking us."
    )

    private val autoLoop = object : Runnable {
        override fun run() {
            if (isBarVisible) {
                val line = sampleLines[lastDemoIndex % sampleLines.size]
                lastDemoIndex++
                translateAndShow(line)
            }
            handler.postDelayed(this, 2500)
        }
    }

    override fun onCreate() {
        super.onCreate()
        loadPrefs()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        startForegroundNotification()
        setupTranslator()
        createOverlayViews()
        handler.post(autoLoop)
    }

    private fun loadPrefs() {
        alphaLevel = prefs.getFloat("alpha", 0.78f).coerceIn(0.20f, 1.0f)
        textSizeSp = prefs.getFloat("text_size", 16f).coerceIn(12f, 28f)
        posX = prefs.getInt("pos_x", 24)
        posY = prefs.getInt("pos_y", 260)
    }

    private fun savePrefs() {
        prefs.edit()
            .putFloat("alpha", alphaLevel)
            .putFloat("text_size", textSizeSp)
            .putInt("pos_x", posX)
            .putInt("pos_y", posY)
            .apply()
    }

    private fun setupTranslator() {
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(TranslateLanguage.ENGLISH)
            .setTargetLanguage(TranslateLanguage.ARABIC)
            .build()
        translator = Translation.getClient(options)
        val conditions = DownloadConditions.Builder().build()
        translator?.downloadModelIfNeeded(conditions)
    }

    private fun translateAndShow(text: String) {
        val activeTranslator = translator ?: return
        activeTranslator.translate(text)
            .addOnSuccessListener { translated ->
                subtitleText?.text = translated
            }
            .addOnFailureListener {
                subtitleText?.text = text
            }
    }

    private fun buildBarBackground(): GradientDrawable {
        val alphaInt = (alphaLevel * 255).toInt().coerceIn(40, 255)
        val colorWithAlpha = Color.argb(alphaInt, 14, 17, 23)
        return GradientDrawable().apply {
            setColor(colorWithAlpha)
            cornerRadius = 28f
            setStroke(2, Color.argb((alphaInt * 0.6f).toInt(), 255, 255, 255))
        }
    }

    private fun applyBarStyle() {
        val container = barContainer ?: return
        val params = barParams ?: return
        container.background = buildBarBackground()
        subtitleText?.textSize = textSizeSp
        val padV = (textSizeSp * 0.85f).toInt().coerceIn(10, 28)
        container.setPadding(22, padV, 22, padV)
        params.x = posX
        params.y = posY
        windowManager.updateViewLayout(container, params)
    }

    private fun createOverlayViews() {
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = posX
            y = posY
        }
        barParams = params

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = buildBarBackground()
            setPadding(22, 14, 22, 14)
        }

        // صف التحكم العلوي: شفافية، حجم، قفل، إخفاء
        val controlsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        fun tinyBtn(label: String, onClick: () -> Unit) = Button(this).apply {
            text = label
            textSize = 10f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#33FFFFFF"))
            minimumWidth = 0
            minWidth = 0
            minimumHeight = 0
            minHeight = 0
            setPadding(14, 6, 14, 6)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = 8 }
            layoutParams = lp
            setOnClickListener { onClick() }
        }

        val alphaBtn = tinyBtn("شفافية") {
            alphaLevel = if (alphaLevel <= 0.30f) 0.90f else (alphaLevel - 0.20f).coerceAtLeast(0.25f)
            applyBarStyle()
            savePrefs()
        }

        val sizeDownBtn = tinyBtn("A-") {
            textSizeSp = (textSizeSp - 2f).coerceAtLeast(12f)
            applyBarStyle()
            savePrefs()
        }

        val sizeUpBtn = tinyBtn("A+") {
            textSizeSp = (textSizeSp + 2f).coerceAtLeast(12f).coerceAtMost(28f)
            applyBarStyle()
            savePrefs()
        }

        lateinit var lockBtn: Button
        lockBtn = tinyBtn("قفل") {
            isLocked = !isLocked
            lockBtn.text = if (isLocked) "فتح" else "قفل"
            updateBarTouchFlags()
        }

        val hideBtn = tinyBtn("إخفاء") {
            setBarVisibility(false)
        }

        controlsRow.addView(alphaBtn)
        controlsRow.addView(sizeDownBtn)
        controlsRow.addView(sizeUpBtn)
        controlsRow.addView(lockBtn)
        controlsRow.addView(hideBtn)

        val textView = TextView(this).apply {
            text = "جاري تجهيز قاموس الترجمة..."
            setTextColor(Color.WHITE)
            textSize = textSizeSp
            textDirection = View.TEXT_DIRECTION_RTL
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 8 }
            layoutParams = lp
        }

        // سحب حر في أي اتجاه (X و Y)
        var startX = 0f
        var startY = 0f
        var origX = 0
        var origY = 0

        val dragListener = View.OnTouchListener { _, event ->
            if (isLocked) return@OnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.rawX
                    startY = event.rawY
                    origX = params.x
                    origY = params.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - startX).toInt()
                    val dy = (event.rawY - startY).toInt()
                    params.x = (origX + dx).coerceAtLeast(0)
                    params.y = (origY + dy).coerceAtLeast(0)
                    posX = params.x
                    posY = params.y
                    windowManager.updateViewLayout(root, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    savePrefs()
                    false
                }
                else -> false
            }
        }
        root.setOnTouchListener(dragListener)
        controlsRow.setOnTouchListener(dragListener)

        root.addView(controlsRow)
        root.addView(textView)

        barContainer = root
        subtitleText = textView
        windowManager.addView(root, params)

        // زر عائم صغير لإظهار/إخفاء الشريط في أي وقت
        val toggleParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 20
            y = 140
        }

        val toggleBtn = Button(this).apply {
            text = "إخفاء"
            textSize = 11f
            setOnClickListener { setBarVisibility(!isBarVisible) }
        }
        toggleButton = toggleBtn
        windowManager.addView(toggleBtn, toggleParams)
    }

    private fun updateBarTouchFlags() {
        val container = barContainer ?: return
        val params = barParams ?: return
        params.flags = if (isLocked) {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        } else {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        }
        windowManager.updateViewLayout(container, params)
    }

    private fun setBarVisibility(visible: Boolean) {
        isBarVisible = visible
        barContainer?.visibility = if (visible) View.VISIBLE else View.GONE
        toggleButton?.text = if (visible) "إخفاء" else "إظهار"
    }

    private fun startForegroundNotification() {
        val channelId = "translator_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "GameTranslator Service",
                NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
        val notification: Notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
                .setContentTitle("GameTranslator شغال")
                .setContentText("شريط الترجمة العائم جاهز")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("GameTranslator شغال")
                .setContentText("شريط الترجمة العائم جاهز")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .build()
        }
        startForeground(1, notification)
    }

    override fun onDestroy() {
        handler.removeCallbacks(autoLoop)
        translator?.close()
        barContainer?.let { windowManager.removeView(it) }
        toggleButton?.let { windowManager.removeView(it) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
