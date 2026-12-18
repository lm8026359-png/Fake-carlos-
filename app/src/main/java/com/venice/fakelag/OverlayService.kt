package com.venice.fakelag

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView

class OverlayService : Service() {

    private lateinit var wm: WindowManager
    private var view: View? = null

    companion object {
        private const val CH = "flo"
        fun start(c: Context) = c.startForegroundService(Intent(c, OverlayService::class.java))
        fun stop(c: Context) = c.stopService(Intent(c, OverlayService::class.java))
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "Overlay", NotificationManager.IMPORTANCE_MIN))
        startForeground(2, Notification.Builder(this, CH)
            .setContentTitle("Control flotante")
            .setSmallIcon(android.R.drawable.ic_menu_sort_by_size)
            .build())
        addButton()
    }

    private fun addButton() {
        wm = getSystemService(WindowManager::class.java)
        val type = if (Build.VERSION.SDK_INT >= 26)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else WindowManager.LayoutParams.TYPE_PHONE

        val lp = WindowManager.LayoutParams(
            140, 140, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24; y = 320
        }

        val tv = TextView(this).apply {
            text = "LAG"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#CC111111"))
            gravity = Gravity.CENTER
            textSize = 16f
        }

        var dx = 0; var dy = 0
        var downAt = 0L

        tv.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    dx = lp.x - e.rawX.toInt()
                    dy = lp.y - e.rawY.toInt()
                    downAt = System.currentTimeMillis()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = e.rawX.toInt() + dx
                    lp.y = e.rawY.toInt() + dy
                    wm.updateViewLayout(v, lp)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (System.currentTimeMillis() - downAt < 350) LagVpnService.instance?.trigger()
                    true
                }
                else -> false
            }
        }

        wm.addView(tv, lp)
        view = tv
    }

    override fun onDestroy() {
        view?.let { runCatching { wm.removeView(it) } }
        view = null
        super.onDestroy()
    }
}
