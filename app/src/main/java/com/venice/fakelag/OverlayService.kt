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
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class OverlayService : Service() {

    private lateinit var wm: WindowManager
    private var logo: ImageView? = null
    private var panel: LinearLayout? = null
    private var panelLp: WindowManager.LayoutParams? = null
    private var status: TextView? = null

    companion object {
        private const val CH = "flo"
        @Volatile var running = false
        fun start(c: Context) = c.startForegroundService(Intent(c, OverlayService::class.java))
        fun stop(c: Context) = c.stopService(Intent(c, OverlayService::class.java))
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "Overlay", NotificationManager.IMPORTANCE_MIN))
        startForeground(2, Notification.Builder(this, CH)
            .setContentTitle("Control flotante")
            .setSmallIcon(android.R.drawable.ic_menu_sort_by_size)
            .build())
        addControls()
    }

    private fun windowType(): Int = if (Build.VERSION.SDK_INT >= 26)
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    else WindowManager.LayoutParams.TYPE_PHONE

    private fun addControls() {
        wm = getSystemService(WindowManager::class.java)
        val type = windowType()

        val logoLp = WindowManager.LayoutParams(
            150, 150, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 320
        }

        val tv = ImageView(this).apply {
            setImageResource(R.drawable.carlos_fake_lag)
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(Color.parseColor("#CC111111"))
            setPadding(4, 4, 4, 4)
        }

        var dx = 0
        var dy = 0
        var downAt = 0L
        tv.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    dx = logoLp.x - e.rawX.toInt()
                    dy = logoLp.y - e.rawY.toInt()
                    downAt = System.currentTimeMillis()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    logoLp.x = e.rawX.toInt() + dx
                    logoLp.y = e.rawY.toInt() + dy
                    wm.updateViewLayout(v, logoLp)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (System.currentTimeMillis() - downAt < 350) togglePanel()
                    true
                }
                else -> false
            }
        }
        wm.addView(tv, logoLp)
        logo = tv

        val p = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 14, 18, 14)
            setBackgroundColor(Color.parseColor("#EE222222"))
            visibility = View.GONE
        }
        status = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            text = "Fake Lag: listo"
            setPadding(4, 0, 4, 10)
        }
        p.addView(status)
        p.addView(button("ACTIVAR EFECTO") {
            if (LagVpnService.active) {
                LagVpnService.instance?.arm()
                setStatus("Efecto ACTIVADO")
            } else toast("Primero activa el túnel en la app")
        })
        p.addView(button("DESACTIVAR EFECTO") {
            LagVpnService.instance?.disarm()
            setStatus("Efecto DESACTIVADO")
        })
        p.addView(button("DISPARAR AHORA") {
            if (LagVpnService.active) {
                LagVpnService.instance?.trigger()
                setStatus("Disparo enviado")
            } else toast("Primero activa el túnel en la app")
        })
        p.addView(button("ABRIR APP") {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        })
        p.addView(button("CERRAR PANEL") { p.visibility = View.GONE })

        val plp = WindowManager.LayoutParams(
            390, WindowManager.LayoutParams.WRAP_CONTENT, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 485
        }
        wm.addView(p, plp)
        panel = p
        panelLp = plp
    }

    private fun button(label: String, action: () -> Unit): Button = Button(this).apply {
        text = label
        setTextColor(Color.WHITE)
        setOnClickListener { action() }
        minimumHeight = 52
    }

    private fun togglePanel() {
        panel?.let { it.visibility = if (it.visibility == View.VISIBLE) View.GONE else View.VISIBLE }
        if (panel?.visibility == View.VISIBLE) setStatus(if (LagVpnService.active) "Túnel activo" else "Túnel apagado")
    }

    private fun setStatus(text: String) { status?.text = "Fake Lag: $text" }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    override fun onDestroy() {
        logo?.let { runCatching { wm.removeView(it) } }
        panel?.let { runCatching { wm.removeView(it) } }
        logo = null
        panel = null
        running = false
        super.onDestroy()
    }
}
