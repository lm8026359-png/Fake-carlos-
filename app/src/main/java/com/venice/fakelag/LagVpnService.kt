package com.venice.fakelag

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import com.venice.fakelag.net.Engine

class LagVpnService : VpnService() {

    private var tun: ParcelFileDescriptor? = null
    private var engine: Engine? = null
    private val ui = Handler(Looper.getMainLooper())

    companion object {
        const val CH = "fl"
        const val ACTION_STOP = "com.venice.fakelag.STOP"
        @Volatile var instance: LagVpnService? = null
        @Volatile var active = false
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { stopAll(); return START_NOT_STICKY }
            else -> if (tun == null) startTunnel()
        }
        return START_STICKY
    }

    private fun startTunnel() {
        val b = Builder()
            .setSession("Fake Lag")
            .addAddress("10.8.0.2", 32)
            .addRoute("0.0.0.0", 0)
            .setMtu(1500)
        for (p in Packages.TARGETS) runCatching { b.addAllowedApplication(p) }
        tun = runCatching { b.establish() }.getOrNull() ?: return

        val e = Engine(this, tun!!)
        e.mode = Engine.Mode.OFF
        e.dir = Prefs.dir(this)
        e.delayMs = Prefs.delay(this)
        e.lossPct = Prefs.loss(this)
        e.start()
        engine = e
        active = true
        foreground()
        OverlayService.start(this)
    }

    fun applySettings() {
        engine?.let {
            it.dir = Prefs.dir(this)
            it.delayMs = Prefs.delay(this)
            it.lossPct = Prefs.loss(this)
            it.mode = Prefs.mode(this)
        }
    }

    fun arm() { engine?.mode = Prefs.mode(this) }
    fun disarm() { engine?.mode = Engine.Mode.OFF }

    fun trigger(ms: Long = Prefs.duration(this).toLong()) {
        engine?.let {
            if (it.mode == Engine.Mode.OFF) it.mode = Engine.Mode.FREEZE
            it.freeze(ms)
        }
    }

    private fun foreground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "Fake Lag", NotificationManager.IMPORTANCE_LOW))
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n: Notification = Notification.Builder(this, CH)
            .setContentTitle("Fake Lag activo")
            .setContentText("Túnel arriba. Usá el botón flotante.")
            .setSmallIcon(android.R.drawable.ic_menu_sort_by_size)
            .setOngoing(true)
            .setContentIntent(pi)
            .build()
        startForeground(1, n)
    }

    private fun stopAll() {
        engine?.stop()
        engine = null
        runCatching { tun?.close() }
        tun = null
        active = false
        OverlayService.stop(this)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() { stopAll() }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
        active = false
    }
}
