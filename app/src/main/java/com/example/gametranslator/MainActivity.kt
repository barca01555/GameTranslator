package com.example.gametranslator

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private val overlayRequestCode = 1001
    private val projectionRequestCode = 1002

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 96, 48, 48)
        }

        val title = TextView(this).apply {
            text = "GameTranslator"
            textSize = 24f
        }

        val status = TextView(this).apply {
            text = "1. فعّل الظهور فوق التطبيقات\n2. اضغط بدء لتحديد شريط الترجمة"
            setPadding(0, 24, 0, 48)
        }

        val permBtn = Button(this).apply {
            text = "صلاحية الظهور فوق التطبيقات"
            setOnClickListener {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivityForResult(intent, overlayRequestCode)
            }
        }

        val startBtn = Button(this).apply {
            text = "بدء الترجمة التلقائية"
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    status.text = "فعّل صلاحية الظهور فوق التطبيقات أولاً"
                    return@setOnClickListener
                }
                val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                startActivityForResult(mgr.createScreenCaptureIntent(), projectionRequestCode)
            }
        }

        layout.addView(title)
        layout.addView(status)
        layout.addView(permBtn)
        layout.addView(startBtn)
        setContentView(layout)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == projectionRequestCode && resultCode == Activity.RESULT_OK && data != null) {
            val serviceIntent = Intent(this, TranslatorService::class.java).apply {
                putExtra("resultCode", resultCode)
                putExtra("data", data)
            }
            startForegroundService(serviceIntent)
            finish()
        }
    }
}
