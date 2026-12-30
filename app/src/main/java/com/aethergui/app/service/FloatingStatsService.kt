package com.aethergui.app.service

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import com.aethergui.app.MainActivity
import com.aethergui.app.core.ConnectionManager
import com.aethergui.app.core.StatsCollector
import com.aethergui.app.util.Format
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Small draggable overlay showing live download/upload speed while connected.
 * Requires the "display over other apps" permission.
 */
class FloatingStatsService : android.app.Service() {

    private var windowManager: WindowManager? = null
    private var bubble: View? = null
    private var ticker: Job? = null
    private val scope = CoroutineScope(Dispatchers.Main)

    @SuppressLint("InflateParams")
    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        windowManager = wm
        val text = TextView(this).apply {
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 12f
            val pad = (12 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, pad / 2)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(0xE6121A2E.toInt())
                setCornerRadius(24 * resources.displayMetrics.density)
            }
        }
        bubble = text
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 180
        }
        wm.addView(text, params)
        attachDrag(text, params, wm)

        ticker = scope.launch {
            while (isActive && ConnectionManager.state.value.name == "CONNECTED") {
                // Battery: the overlay is invisible with the screen off,
                // so tick slowly and skip the layout entirely then; while
                // visible, only touch the TextView when the readout
                // actually changed (an idle tunnel used to relayout the
                // bubble every second with identical text).
                val interactive = runCatching {
                    getSystemService(android.os.PowerManager::class.java)?.isInteractive
                }.getOrNull() ?: true
                if (interactive) {
                    val last = ConnectionManager.stats.speeds.value.lastOrNull()
                    val readout = if (last != null) {
                        "\u2193 ${Format.speed(last.rxPerSec)}  \u2191 ${Format.speed(last.txPerSec)}"
                    } else {
                        "\u2193 0 B/s  \u2191 0 B/s"
                    }
                    if (text.text?.toString() != readout) text.text = readout
                }
                delay(if (interactive) 1000 else 5000)
            }
            if (!isActive || ConnectionManager.state.value.name != "CONNECTED") stopSelfSafely()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDrag(view: View, params: WindowManager.LayoutParams, wm: WindowManager) {
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY
                    startX = params.x; startY = params.y; moved = false
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downX).toInt()
                    val dy = (event.rawY - downY).toInt()
                    if (kotlin.math.abs(dx) > 8 || kotlin.math.abs(dy) > 8) moved = true
                    params.x = startX + dx
                    params.y = startY + dy
                    wm.updateViewLayout(view, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        startActivity(
                            Intent(this, MainActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun stopSelfSafely() {
        runCatching { stopSelf() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) stopSelfSafely()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        ticker?.cancel()
        bubble?.let { runCatching { windowManager?.removeView(it) } }
        bubble = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?) = null

    companion object {
        const val ACTION_STOP = "com.aethergui.app.float.STOP"

        fun start(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            context.startService(Intent(context, FloatingStatsService::class.java))
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, FloatingStatsService::class.java).setAction(ACTION_STOP),
            )
        }
    }
}
