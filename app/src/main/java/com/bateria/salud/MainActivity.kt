package com.bateria.salud

import android.app.Activity
import android.app.AlertDialog
import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    private val GREEN = 0xFF69F0AE.toInt()
    private val GREY = 0xFFB0BEC5.toInt()

    private lateinit var reader: BatteryReader
    private lateinit var bg: ChargingBackgroundView
    private lateinit var levelTv: TextView
    private lateinit var statusTv: TextView
    private lateinit var healthTv: TextView
    private lateinit var infoBox: LinearLayout
    private lateinit var appsBox: LinearLayout

    private val handler = Handler(Looper.getMainLooper())
    private var lastIntent: Intent? = null
    private var tick = 0

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            lastIntent = i
            refresh()
        }
    }

    private val ticker = object : Runnable {
        override fun run() {
            refresh()
            tick++
            if (tick % 30 == 0) loadApps()
            handler.postDelayed(this, 2000)
        }
    }

    private var ready = false
    private var askedOverlay = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("crash", MODE_PRIVATE)
        Thread.setDefaultUncaughtExceptionHandler { _, e ->
            try {
                prefs.edit().putString("trace", Log.getStackTraceString(e)).commit()
            } catch (x: Exception) { }
            Process.killProcess(Process.myPid())
        }
        val prev = prefs.getString("trace", null)
        if (prev != null) {
            prefs.edit().remove("trace").apply()
            showCrash(prev)
            return
        }
        reader = BatteryReader(this)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        buildUi()
        ready = true
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        }
    }

    private fun showCrash(trace: String) {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(48), dp(16), dp(16))
            setBackgroundColor(0xFF10151C.toInt())
        }
        root.addView(tv("La app falló la última vez. Copia este error y envíaselo a Claude:", 16f, Color.WHITE, true))
        val t = tv(trace.take(3000), 11f, GREY)
        t.setTextIsSelectable(true)
        val sv = ScrollView(this)
        sv.addView(t)
        root.addView(sv, LinearLayout.LayoutParams(MATCH, 0, 1f))
        root.addView(button("Copiar error") {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("error", trace))
            Toast.makeText(this, "Error copiado", Toast.LENGTH_SHORT).show()
        })
        root.addView(button("Reintentar") { recreate() })
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        if (!ready) return
        if (cfg.getBoolean("screen", true)) {
            ChargeService.start(this)
            if (!Settings.canDrawOverlays(this) && !askedOverlay) {
                askedOverlay = true
                AlertDialog.Builder(this)
                    .setTitle("Permiso necesario")
                    .setMessage("Para abrir la pantalla de carga automáticamente al conectar el cargador, activa \"Mostrar sobre otras apps\" para esta app.")
                    .setPositiveButton("Activar") { _, _ ->
                        openSafely(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                    }
                    .setNegativeButton("Después", null)
                    .show()
            }
        }
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        lastIntent = if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(receiver, filter)
        }
        refresh()
        loadApps()
        handler.postDelayed(ticker, 2000)
    }

    override fun onPause() {
        super.onPause()
        try { unregisterReceiver(receiver) } catch (e: Exception) { }
        handler.removeCallbacks(ticker)
    }

    // ---------- UI ----------

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun tv(text: String, size: Float, color: Int = Color.WHITE, bold: Boolean = false) =
        TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = GradientDrawable().apply {
            cornerRadius = dp(18).toFloat()
            setColor(0x66000000)
        }
        layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(12) }
    }

    private fun row(label: String, value: String): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(0, dp(5), 0, dp(5))
        addView(tv(label, 14f, GREY).apply {
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
        })
        addView(tv(value, 14f, Color.WHITE, true).apply {
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1.2f)
        })
    }

    private fun buildUi() {
        val frame = FrameLayout(this)
        bg = ChargingBackgroundView(this)
        frame.addView(bg, FrameLayout.LayoutParams(MATCH, MATCH))

        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(48), dp(16), dp(32))
        }

        val header = card().apply { gravity = Gravity.CENTER_HORIZONTAL }
        levelTv = tv("--%", 64f, Color.WHITE, true).apply { gravity = Gravity.CENTER }
        statusTv = tv("", 16f, GREEN).apply { gravity = Gravity.CENTER }
        healthTv = tv("", 17f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        }
        header.addView(levelTv)
        header.addView(statusTv)
        header.addView(healthTv)
        root.addView(header)

        infoBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(infoBox)

        root.addView(chargeScreenCard())

        val appsCard = card()
        appsCard.addView(tv("Apps con más uso (últimas 24 h)", 14f, GREEN, true))
        appsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        appsCard.addView(appsBox)
        root.addView(appsCard)

        scroll.addView(root)
        frame.addView(scroll, FrameLayout.LayoutParams(MATCH, MATCH))
        setContentView(frame)
    }

    private val cfg get() = getSharedPreferences("cfg", MODE_PRIVATE)

    private fun chargeScreenCard(): LinearLayout {
        val c = card()
        c.addView(tv("Pantalla de carga (incluso bloqueado)", 14f, GREEN, true))
        val sw = Switch(this)
        sw.text = "Mostrar al conectar el cargador"
        sw.setTextColor(Color.WHITE)
        sw.isChecked = cfg.getBoolean("screen", true)
        sw.setOnCheckedChangeListener { _, on ->
            cfg.edit().putBoolean("screen", on).apply()
            if (on) ChargeService.start(this@MainActivity)
            else stopService(Intent(this@MainActivity, ChargeService::class.java))
        }
        sw.setPadding(0, dp(8), 0, dp(4))
        c.addView(sw)
        c.addView(tv(
            "Para que aparezca con el celular bloqueado, concede estos permisos:",
            12f, GREY
        ))
        val pkg = Uri.parse("package:$packageName")
        c.addView(button("1. Mostrar sobre otras apps") {
            openSafely(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg))
        })
        c.addView(button("2. Notificaciones de pantalla completa") {
            openSafely(Intent("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT", pkg))
        })
        c.addView(button("3. Quitar optimización de batería") {
            openSafely(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        })
        c.addView(button("Probar pantalla de carga") {
            startActivity(Intent(this, ChargingActivity::class.java).putExtra("test", true))
        })
        return c
    }

    // ---------- Datos de batería ----------

    private fun refresh() {
        val i = lastIntent ?: return
        val s = reader.read(i)

        levelTv.text = "${s.level}%"
        statusTv.text = s.statusLine
        healthTv.text = if (s.healthPct != null)
            "Salud de la batería: ${s.healthPct}% · ${s.healthLabel}"
        else "Salud de la batería: ${s.healthLabel}"
        bg.level = s.level
        bg.charging = s.charging

        // Sesión de carga
        val p = getSharedPreferences("bateria", MODE_PRIVATE)
        if (s.charging != p.getBoolean("c", false)) {
            p.edit().putBoolean("c", s.charging)
                .putLong("t", System.currentTimeMillis())
                .putInt("l", s.level).apply()
        }
        val sections = ArrayList(s.sections)
        if (s.charging) {
            val el = System.currentTimeMillis() - p.getLong("t", System.currentTimeMillis())
            val gained = s.level - p.getInt("l", s.level)
            sections.add(0, Section("Sesión de carga", listOf(
                "Tiempo cargando" to Fmt.duration(el),
                "Carga ganada" to "+$gained%"
            )))
        }

        infoBox.removeAllViews()
        for (sec in sections) {
            val c = card()
            c.addView(tv(sec.title, 14f, GREEN, true))
            for (r in sec.rows) c.addView(row(r.first, r.second))
            infoBox.addView(c)
        }
    }

    // ---------- Apps que más usan la batería ----------

    private fun hasUsageAccess(): Boolean = try {
        val ops = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName) ==
            AppOpsManager.MODE_ALLOWED
    } catch (e: Exception) {
        false
    }

    private fun button(text: String, onClick: () -> Unit) = Button(this).apply {
        this.text = text
        isAllCaps = false
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) }
    }

    private fun openSafely(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "No se pudo abrir esa pantalla en este equipo", Toast.LENGTH_SHORT).show()
        }
    }

    private class AppUse(val name: String, val icon: Drawable?, val ms: Long)

    private fun loadApps() {
        if (!hasUsageAccess()) {
            appsBox.removeAllViews()
            appsBox.addView(tv(
                "Para ver qué apps gastan más batería, concede el permiso \"Acceso de uso\" a esta app.",
                14f, GREY
            ).apply { setPadding(0, dp(8), 0, 0) })
            appsBox.addView(button("Conceder permiso de acceso de uso") {
                openSafely(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            })
            appsBox.addView(systemBatteryButton())
            return
        }
        Thread {
            val list = ArrayList<AppUse>()
            var total = 0L
            try {
                val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
                val end = System.currentTimeMillis()
                val map = usm.queryAndAggregateUsageStats(end - 24L * 3600 * 1000, end)
                val pm = packageManager
                total = map.values.sumOf { it.totalTimeInForeground }
                val top = map.values.filter { it.totalTimeInForeground > 60_000 }
                    .sortedByDescending { it.totalTimeInForeground }
                    .take(15)
                for (u in top) {
                    try {
                        val info = pm.getApplicationInfo(u.packageName, 0)
                        list.add(AppUse(
                            pm.getApplicationLabel(info).toString(),
                            pm.getApplicationIcon(info),
                            u.totalTimeInForeground
                        ))
                    } catch (e: Exception) { }
                }
            } catch (e: Exception) { }

            runOnUiThread {
                appsBox.removeAllViews()
                if (list.isEmpty()) {
                    appsBox.addView(tv("Aún no hay datos de uso suficientes.", 14f, GREY))
                }
                for (a in list) {
                    val pct = if (total > 0) a.ms * 100 / total else 0
                    val r = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, dp(6), 0, dp(6))
                    }
                    val iv = ImageView(this).apply {
                        setImageDrawable(a.icon)
                        layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
                    }
                    val txt = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(12), 0, 0, 0)
                        addView(tv(a.name, 15f, Color.WHITE, true))
                        addView(tv("${Fmt.duration(a.ms)} en pantalla · $pct% del uso total", 12f, GREY))
                    }
                    r.addView(iv)
                    r.addView(txt)
                    appsBox.addView(r)
                }
                appsBox.addView(tv(
                    "Android no permite a las apps ver el consumo exacto de otras apps. " +
                        "Más tiempo en pantalla suele significar más consumo.",
                    11f, GREY
                ).apply { setPadding(0, dp(8), 0, 0) })
                appsBox.addView(systemBatteryButton())
            }
        }.start()
    }

    private fun systemBatteryButton() = button("Ver consumo detallado del sistema") {
        openSafely(Intent(Intent.ACTION_POWER_USAGE_SUMMARY))
    }
}
