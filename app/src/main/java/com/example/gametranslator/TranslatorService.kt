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
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlin.math.abs

class TranslatorService : Service() {

    private lateinit var windowManager: WindowManager
    private var barContainer: LinearLayout? = null
    private var controlsRow: LinearLayout? = null
    private var toolsChip: Button? = null
    private var barParams: WindowManager.LayoutParams? = null
    private var subtitleText: TextView? = null
    private var toggleButton: Button? = null

    private var isBarVisible = true
    private var isLocked = false
    private var translator: Translator? = null

    private var alphaLevel = 0.78f
    private var textSizeSp = 16f
    private var barWidthPx = 820
    private var screenWidthPx = 1080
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

    private val hideControlsRunnable = Runnable {
        if (!isLocked) {
            setControlsVisible(false)
        }
    }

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
        screenWidthPx = getCurrentScreenWidth()
        loadPrefs()
        startForegroundNotification()
        setupTranslator()
        createOverlayViews()
        scheduleAutoHideControls()
        handler.post(autoLoop)
    }

    private fun getCurrentScreenWidth(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.currentWindowMetrics.bounds.width().coerceAtLeast(600)
        } else {
            @Suppress("DEPRECATION")
            resources.displayMetrics.widthPixels.coerceAtLeast(600)
        }
    }

    private fun loadPrefs() {
        alphaLevel = prefs.getFloat("alpha", 0.78f).coerceIn(0.20f, 1.0f)
        textSizeSp = prefs.getFloat("text_size", 16f).coerceIn(12f, 28f)
        val defaultWidth = (screenWidthPx * 0.85f).toInt().coerceAtLeast(360)
        barWidthPx = prefs.getInt("bar_width", defaultWidth).coerceIn(320, screenWidthPx)
        posX = prefs.getInt("pos_x", 24).coerceIn(0, (screenWidthPx - 200).coerceAtLeast(0))
        posY = prefs.getInt("pos_y", 260).coerceAtLeast(0)
    }

    private fun savePrefs() {
        prefs.edit()
            .putFloat("alpha", alphaLevel)
            .putFloat("text_size", textSizeSp)
            .putInt("bar_width", barWidthPx)
            .putInt("pos_x", posX)
            .putInt("pos_y", posY)
            .apply()
    }

    private fun scheduleAutoHideControls() {
        handler.removeCallbacks(hideControlsRunnable)
        handler.postDelayed(hideControlsRunnable, 4000)
    }

    private fun setControlsVisible(visible: Boolean) {
        controlsRow?.visibility = if (visible) View.VISIBLE else View.GONE
        toolsChip?.visibility = if (visible || isLocked) View.GONE else View.VISIBLE
        if (visible) {
            scheduleAutoHideControls()
        }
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
        screenWidthPx = getCurrentScreenWidth()
        barWidthPx = barWidthPx.coerceIn(320, screenWidthPx)
        posX = posX.coerceIn(0, (screenWidthPx - barWidthPx).coerceAtLeast(0))

        container.background = buildBarBackground()
        subtitleText?.textSize = textSizeSp
        val padV = (textSizeSp * 0.85f).toInt().coerceIn(10, 28)
        container.setPadding(22, padV, 22, padV)

        params.width = barWidthPx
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
            barWidthPx,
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

        fun tinyBtn(label: String, onClick: () -> Unit) = Button(this).apply {
            text = label
            textSize = 10f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#33FFFFFF"))
            minimumWidth = 0
            minWidth = 0
            minimumHeight = 0
            minHeight = 0
            setPadding(12, 6, 12, 6)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = 6 }
            layoutParams = lp
            setOnClickListener {
                scheduleAutoHideControls()
                onClick()
            }
        }

        val chip = tinyBtn("أدوات") {
            setControlsVisible(true)
        }.apply {
            visibility = View.GONE
        }
        toolsChip = chip

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val dragHandle = tinyBtn("✥") {}

        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var startX = 0f
        var startY = 0f
        var origX = 0
        var origY = 0
        var isDragging = false

        val handleDragListener = View.OnTouchListener { _, event ->
            if (isLocked) return@OnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    screenWidthPx = getCurrentScreenWidth()
                    startX = event.rawX
                    startY = event.rawY
                    origX = params.x
                    origY = params.y
                    isDragging = false
                    setControlsVisible(true)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - startX
                    val dy = event.rawY - startY
                    if (!isDragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        isDragging = true
                    }
                    if (isDragging) {
                        val maxX = (screenWidthPx - params.width).coerceAtLeast(0)
                        params.x = (origX + dx.toInt()).coerceIn(0, maxX)
                        params.y = (origY + dy.toInt()).coerceAtLeast(0)
                        posX = params.x
                        posY = params.y
                        scheduleAutoHideControls()
                        windowManager.updateViewLayout(root, params)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (isDragging) {
                        savePrefs()
                    } else {
                        setControlsVisible(true)
                    }
                    isDragging = false
                    true
                }
                else -> false
            }
        }
        dragHandle.setOnTouchListener(handleDragListener)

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

        val widthDownBtn = tinyBtn("W-") {
            barWidthPx = (barWidthPx - 90).coerceAtLeast(320)
            applyBarStyle()
            savePrefs()
        }

        val widthUpBtn = tinyBtn("W+") {
            barWidthPx = (barWidthPx + 90).coerceAtMost(screenWidthPx)
            applyBarStyle()
            savePrefs()
        }

        lateinit var lockBtn: Button
        lockBtn = tinyBtn("قفل") {
            isLocked = !isLocked
            lockBtn.text = if (isLocked) "فتح" else "قفل"
            updateBarTouchFlags()
            if (!isLocked) {
                setControlsVisible(true)
            }
        }

        val hideBtn = tinyBtn("إخفاء") {
            setBarVisibility(false)
        }

        row.addView(dragHandle)
        row.addView(alphaBtn)
        row.addView(sizeDownBtn)
        row.addView(sizeUpBtn)
        row.addView(widthDownBtn)
        row.addView(widthUpBtn)
        row.addView(lockBtn)
        row.addView(hideBtn)
        controlsRow = row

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

        root.addView(chip)
        root.addView(row)
        root.addView(textView)

        barContainer = root
        subtitleText = textView
        windowManager.addView(root, params)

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
            controlsRow?.visibility = View.GONE
            toolsChip?.visibility = View.GONE
            handler.removeCallbacks(hideControlsRunnable)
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
        if (visible) {
            setControlsVisible(true)
        } else {
            handler.removeCallbacks(hideControlsRunnable)
        }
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
        handler.removeCallbacks(hideControlsRunnable)
        translator?.close()
        barContainer?.let { windowManager.removeView(it) }
        toggleButton?.let { windowManager.removeView(it) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
