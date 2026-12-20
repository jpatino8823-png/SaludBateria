package com.bateria.salud

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.IBinder
import android.provider.Settings

/** Servicio que escucha cuando se conecta el cargador y abre la pantalla de carga. */
class ChargeService : Service() {

    companion object {
        fun start(c: Context) {
            try {
                val i = Intent(c, ChargeService::class.java)
                if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i) else c.startService(i)
            } catch (e: Throwable) { }
        }
    }

    private var wasPlugged = false
    private var lastShow = 0L

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_POWER_CONNECTED -> showCharging(c)
                Intent.ACTION_BATTERY_CHANGED -> {
                    val plugged = i.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) != 0
                    if (plugged && !wasPlugged) showCharging(c)
                    wasPlugged = plugged
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(
                    NotificationChannel("servicio", "Servicio de carga", NotificationManager.IMPORTANCE_MIN)
                )
                nm.createNotificationChannel(
                    NotificationChannel("carga", "Pantalla de carga", NotificationManager.IMPORTANCE_HIGH)
                )
            }
            val n = Notification.Builder(this, "servicio")
                .setSmallIcon(android.R.drawable.ic_lock_idle_charging)
                .setContentTitle("Salud de Batería")
                .setContentText("Esperando que conectes el cargador")
                .setOngoing(true)
                .build()
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(1, n, 1 shl 30) // FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                startForeground(1, n)
            }
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_BATTERY_CHANGED)
            }
            val sticky = if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(receiver, filter)
            }
            wasPlugged = (sticky?.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        } catch (e: Throwable) {
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        try { unregisterReceiver(receiver) } catch (e: Exception) { }
        super.onDestroy()
    }

    private fun showCharging(c: Context) {
        val now = System.currentTimeMillis()
        if (now - lastShow < 4000) return
        lastShow = now
        val i = Intent(c, ChargingActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        try {
            val pi = PendingIntent.getActivity(
                c, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val n = Notification.Builder(c, "carga")
                .setSmallIcon(android.R.drawable.ic_lock_idle_charging)
                .setContentTitle("Cargando")
                .setContentText("Toca para ver la pantalla de carga")
                .setCategory(Notification.CATEGORY_ALARM)
                .setFullScreenIntent(pi, true)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(2, n)
        } catch (e: Throwable) { }
        try {
            if (Settings.canDrawOverlays(c)) c.startActivity(i)
        } catch (e: Throwable) { }
    }
}
