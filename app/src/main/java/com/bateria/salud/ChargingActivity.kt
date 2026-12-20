package com.bateria.salud

import android.app.Activity
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView

/** Pantalla completa animada de carga; se muestra incluso con el celular bloqueado. */
class ChargingActivity : Activity() {

    private lateinit var reader: BatteryReader
    private lateinit var bg: ChargingBackgroundView
    private lateinit var levelTv: TextView
    private lateinit var statusTv: TextView
    private lateinit var timeTv: TextView
    private lateinit var powerTv: TextView
    private var test = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = update(i)
    }

    private fun tv(text: String, size: Float, color: Int = Color.WHITE, bold: Boolean = false) =
        TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        test = intent.getBooleanExtra("test", false)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        try {
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(2)
        } catch (e: Exception) { }
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE

        reader = BatteryReader(this)
        val frame = FrameLayout(this)
        bg = ChargingBackgroundView(this).apply { charging = true }
        frame.addView(bg, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        val clock = TextClock(this).apply {
            format12Hour = "hh:mm"
            format24Hour = "HH:mm"
            textSize = 44f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        levelTv = tv("--%", 88f, Color.WHITE, true)
        statusTv = tv("Cargando", 18f, 0xFF69F0AE.toInt(), true)
        timeTv = tv("", 18f)
        powerTv = tv("", 15f, 0xFFB0BEC5.toInt())
        col.addView(clock)
        col.addView(tv("⚡", 54f))
        col.addView(levelTv)
        col.addView(statusTv)
        col.addView(timeTv)
        col.addView(powerTv)
        col.addView(tv("Toca la pantalla para cerrar", 12f, 0xFF78909C.toInt()).apply {
            setPadding(0, 48, 0, 0)
        })
        frame.addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        frame.setOnClickListener { finish() }
        setContentView(frame)
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val i = if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(receiver, filter)
        }
        if (i != null) update(i)
    }

    override fun onStop() {
        super.onStop()
        try { unregisterReceiver(receiver) } catch (e: Exception) { }
    }

    private fun update(i: Intent) {
        if (i.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) == 0 && !test) {
            finish()
            return
        }
        val s = reader.read(i)
        bg.level = s.level
        levelTv.text = "${s.level}%"
        statusTv.text = s.statusLine
        val t = s.sections.firstOrNull()?.rows?.firstOrNull()
        timeTv.text = if (t != null) "${t.first}: ${t.second}" else ""
        val pw = s.sections.flatMap { it.rows }.firstOrNull { it.first == "Potencia" }
        val cur = s.sections.flatMap { it.rows }.firstOrNull { it.first == "Corriente de carga" }
        powerTv.text = listOfNotNull(cur, pw).joinToString("  ·  ") { "${it.first}: ${it.second}" }
    }
}
