package com.example.gametranslator

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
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
    private var subtitleText: TextView? = null
    private var toggleButton: Button? = null
    private var lockButton: Button? = null

    private var isBarVisible = true
    private var isLocked = false
    private var translator: Translator? = null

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
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        startForegroundNotification()
        setupTranslator()
        createOverlayViews()
        handler.post(autoLoop)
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

    private fun createOverlayViews() {
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        // 1) شريط الترجمة القابل للسحب والإخفاء والقفل
        val barParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = 140
        }

        val bg = GradientDrawable().apply {
            setColor(Color.parseColor("#CC0E1117"))
            cornerRadius = 24f
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = bg
            setPadding(24, 18, 24, 18)
            gravity = Gravity.CENTER_VERTICAL
        }

        val textView = TextView(this).apply {
            text = "جاري تجهيز قاموس الترجمة..."
            setTextColor(Color.WHITE)
            textSize = 16f
            textDirection = View.TEXT_DIRECTION_RTL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val lockBtn = Button(this).apply {
            text = "قفل"
            textSize = 12f
            setOnClickListener {
                isLocked = !isLocked
                text = if (isLocked) "فتح" else "قفل"
                updateBarTouchFlags(barParams)
            }
        }

        val hideBtn = Button(this).apply {
            text = "إخفاء"
            textSize = 12f
            setOnClickListener {
                setBarVisibility(false)
            }
        }

        var startY = 0f
        var origY = 0
        container.setOnTouchListener { _, event ->
            if (isLocked) return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startY = event.rawY
                    origY = barParams.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val deltaY = (startY - event.rawY).toInt()
                    barParams.y = (origY + deltaY).coerceAtLeast(0)
                    windowManager.updateViewLayout(container, barParams)
                    true
                }
                else -> false
            }
        }

        container.addView(textView)
        container.addView(lockBtn)
        container.addView(hideBtn)

        barContainer = container
        subtitleText = textView
        lockButton = lockBtn
        windowManager.addView(container, barParams)

        // 2) زر صغير عائم لإظهار/إخفاء الشريط في أي وقت
        val toggleParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 24
            y = 180
        }

        val toggleBtn = Button(this).apply {
            text = "الترجمة"
            textSize = 12f
            setOnClickListener {
                setBarVisibility(!isBarVisible)
            }
        }

        toggleButton = toggleBtn
        windowManager.addView(toggleBtn, toggleParams)
    }

    private fun updateBarTouchFlags(params: WindowManager.LayoutParams) {
        val container = barContainer ?: return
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
