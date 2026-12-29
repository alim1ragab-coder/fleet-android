package com.tagaddod.fleet.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.tagaddod.fleet.R
import com.tagaddod.fleet.VoiceCaptureActivity

/**
 * The floating dictation bubble: an overlay window that stays over other apps, so a rep can
 * dictate while he is inside WhatsApp. The bubble itself never touches the microphone — it only
 * opens [VoiceCaptureActivity], which records in a foreground context.
 */
class BubbleService : Service() {

    private var windowManager: WindowManager? = null
    private var bubble: View? = null
    private var closeButton: View? = null
    private var params: WindowManager.LayoutParams? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        startAsForeground()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_HIDE) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!Settings.canDrawOverlays(this)) {
            // Refused: no bubble, no crash. The widget stays as the fallback.
            stopSelf()
            return START_NOT_STICKY
        }
        showBubble()
        return START_STICKY
    }

    private fun startAsForeground() {
        val channelId = "bubble"
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "الزر العائم", NotificationManager.IMPORTANCE_LOW)
            channel.description = "زر عائم للتحويل الصوتي فوق التطبيقات التانية"
            manager.createNotificationChannel(channel)
        }
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, VoiceCaptureActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification: Notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("الزر العائم شغال — دوس على الأيقونة واتكلم، الحركة بتتحفظ لوحدها.")
            .setOngoing(true)
            .setContentIntent(open)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 34) {
            android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    private fun showBubble() {
        if (bubble != null) return
        val wm = windowManager ?: return
        val size = dp(56)
        val view = FrameLayout(this)
        val circle = TextView(this).apply {
            text = "🎤"
            textSize = 24f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#6B102E"))
                setStroke(dp(2), Color.parseColor("#40FFFFFF"))
            }
        }
        view.addView(circle, FrameLayout.LayoutParams(size, size))

        val layout = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12)
            y = dp(220)
        }
        params = layout

        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var dragged = false
        var downAt = 0L

        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = layout.x
                    startY = layout.y
                    dragged = false
                    downAt = System.currentTimeMillis()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (Math.abs(dx) > dp(8) || Math.abs(dy) > dp(8)) dragged = true
                    if (dragged) {
                        layout.x = startX + dx.toInt()
                        layout.y = startY + dy.toInt()
                        try {
                            wm.updateViewLayout(view, layout)
                        } catch (_: Exception) {
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val held = System.currentTimeMillis() - downAt
                    if (!dragged && held < 500) {
                        openCapture()
                    } else if (!dragged && held >= 600) {
                        toggleClose()
                    }
                    true
                }
                else -> false
            }
        }

        try {
            wm.addView(view, layout)
            bubble = view
        } catch (_: Exception) {
            stopSelf()
        }
    }

    /** Long-press shows a small × next to the bubble; nothing disappears on a single tap. */
    private fun toggleClose() {
        val wm = windowManager ?: return
        val existing = closeButton
        if (existing != null) {
            try {
                wm.removeView(existing)
            } catch (_: Exception) {
            }
            closeButton = null
            return
        }
        val size = dp(28)
        val close = TextView(this).apply {
            text = "×"
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#991B1B"))
            }
            setOnClickListener {
                prefs().edit().putBoolean(KEY_BUBBLE_ON, false).apply()
                stopSelf()
            }
        }
        val layout = WindowManager.LayoutParams(
            size,
            size,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (params?.x ?: 0) + dp(52)
            y = (params?.y ?: 0) - dp(6)
        }
        try {
            wm.addView(close, layout)
            closeButton = close
        } catch (_: Exception) {
        }
    }

    private fun openCapture() {
        val intent = Intent(this, VoiceCaptureActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(intent)
    }

    override fun onDestroy() {
        windowManager?.let { wm ->
            bubble?.let { runCatching { wm.removeView(it) } }
            closeButton?.let { runCatching { wm.removeView(it) } }
        }
        bubble = null
        closeButton = null
        super.onDestroy()
    }

    private fun prefs() = getSharedPreferences("fleet_prefs", Context.MODE_PRIVATE)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val NOTIFICATION_ID = 4711
        const val ACTION_SHOW = "com.tagaddod.fleet.BUBBLE_SHOW"
        const val ACTION_HIDE = "com.tagaddod.fleet.BUBBLE_HIDE"
        const val KEY_BUBBLE_ON = "bubble_on"

        fun isEnabled(context: Context): Boolean =
            context.getSharedPreferences("fleet_prefs", Context.MODE_PRIVATE).getBoolean(KEY_BUBBLE_ON, false)

        fun setEnabled(context: Context, enabled: Boolean) {
            context.getSharedPreferences("fleet_prefs", Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_BUBBLE_ON, enabled).apply()
        }

        fun start(context: Context) {
            val intent = Intent(context, BubbleService::class.java).setAction(ACTION_SHOW)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
            else context.startService(intent)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, BubbleService::class.java).setAction(ACTION_HIDE))
        }
    }
}
