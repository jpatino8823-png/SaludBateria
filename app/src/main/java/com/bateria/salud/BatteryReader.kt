package com.bateria.salud

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import java.io.File
import java.util.Locale

data class Section(val title: String, val rows: List<Pair<String, String>>)

data class Snap(
    val level: Int,
    val charging: Boolean,
    val statusLine: String,
    val healthPct: Int?,
    val healthLabel: String,
    val sections: List<Section>
)

object Fmt {
    fun duration(ms: Long): String {
        if (ms <= 0) return "—"
        val m = ms / 60000
        val h = m / 60
        return if (h > 0) "$h h ${m % 60} min" else "$m min"
    }

    fun d1(v: Double): String = String.format(Locale.US, "%.1f", v)
    fun d2(v: Double): String = String.format(Locale.US, "%.2f", v)
}

class BatteryReader(private val ctx: Context) {

    private val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager

    private fun propL(id: Int): Long = try {
        bm.getLongProperty(id)
    } catch (e: Throwable) {
        Long.MIN_VALUE
    }

    private fun propI(id: Int): Int = try {
        bm.getIntProperty(id)
    } catch (e: Throwable) {
        Int.MIN_VALUE
    }

    private fun sys(name: String): Long? = try {
        File("/sys/class/power_supply/battery/$name").readText().trim().toLong()
    } catch (e: Throwable) {
        null
    }

    /** Algunos equipos reportan µAh y otros mAh. */
    private fun norm(v: Double): Double = if (v >= 100000) v / 1000.0 else v

    private fun ma(raw: Long): Double? {
        if (raw == Long.MIN_VALUE || raw == 0L) return null
        val a = Math.abs(raw).toDouble()
        return if (a >= 10000) a / 1000.0 else a
    }

    private fun designMah(): Double? {
        sys("charge_full_design")?.takeIf { it > 0 }?.let { return norm(it.toDouble()) }
        return try {
            val cls = Class.forName("com.android.internal.os.PowerProfile")
            val pp = cls.getConstructor(Context::class.java).newInstance(ctx)
            val cap = cls.getMethod("getBatteryCapacity").invoke(pp) as Double
            if (cap > 0) cap else null
        } catch (e: Throwable) {
            null
        }
    }

    fun read(i: Intent): Snap {
        val rawLevel = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val level = if (rawLevel >= 0 && scale > 0) rawLevel * 100 / scale
        else propI(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)

        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
        val plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING
        val full = status == BatteryManager.BATTERY_STATUS_FULL

        val statusText = when (status) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Cargando"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Descargando"
            BatteryManager.BATTERY_STATUS_FULL -> "Carga completa"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Conectada, sin cargar"
            else -> "Desconocido"
        }
        val plugText = when {
            plugged and BatteryManager.BATTERY_PLUGGED_AC != 0 -> "Cargador (AC)"
            plugged and BatteryManager.BATTERY_PLUGGED_USB != 0 -> "USB"
            plugged and BatteryManager.BATTERY_PLUGGED_WIRELESS != 0 -> "Inalámbrica"
            plugged and 8 != 0 -> "Dock"
            else -> "No conectado"
        }
        val healthSys = when (i.getIntExtra(BatteryManager.EXTRA_HEALTH, 1)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Buena"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Sobrecalentada"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dañada"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Sobrevoltaje"
            BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Falla"
            BatteryManager.BATTERY_HEALTH_COLD -> "Fría"
            else -> "Desconocida"
        }

        val tempC = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10.0
        val voltage = i.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)
        val tech = i.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "—"
        val present = i.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true)

        // Ciclos
        var cycles = -1
        if (Build.VERSION.SDK_INT >= 34) cycles = i.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1)
        if (cycles <= 0) cycles = (sys("cycle_count") ?: -1L).toInt()

        // Capacidades
        val cc = propL(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        val chargeMah = if (cc > 0 && cc != Long.MIN_VALUE) norm(cc.toDouble()) else null
        val est = if (chargeMah != null && level >= 5) chargeMah * 100.0 / level else null
        val design = designMah()
        val fullSys = sys("charge_full")?.takeIf { it > 0 }?.let { norm(it.toDouble()) }
        val fullMah = fullSys ?: est

        // Salud %
        var healthPct: Int? = null
        var healthSrc = ""
        if (Build.VERSION.SDK_INT >= 34) {
            val soh = propI(10) // BATTERY_PROPERTY_STATE_OF_HEALTH
            if (soh in 1..100) {
                healthPct = soh
                healthSrc = "Reportado por el sistema"
            }
        }
        if (healthPct == null && design != null && design > 0) {
            if (fullSys != null) {
                healthPct = (fullSys / design * 100).toInt().coerceIn(1, 100)
                healthSrc = "Capacidad actual / capacidad de diseño"
            } else if (est != null) {
                healthPct = (est / design * 100).toInt().coerceIn(1, 100)
                healthSrc = "Estimado con el contador de carga (aprox.)"
            }
        }
        val healthLabel = when {
            healthPct == null -> healthSys
            healthPct >= 90 -> "Excelente"
            healthPct >= 80 -> "Buena"
            healthPct >= 70 -> "Aceptable"
            else -> "Degradada, considera reemplazarla"
        }

        // Corriente / potencia
        val mA = ma(propL(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW))
        val mAavg = ma(propL(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE))
        val watts = if (mA != null && voltage > 0) mA * voltage / 1_000_000.0 else null
        val energy = propL(BatteryManager.BATTERY_PROPERTY_ENERGY_COUNTER)

        // Tiempos
        val remainNow = chargeMah ?: fullMah?.let { it * level / 100.0 }
        var timeLabel = "Autonomía estimada"
        var timeText = "Calculando…"
        if (charging) {
            timeLabel = "Tiempo para carga completa"
            var ms = -1L
            if (Build.VERSION.SDK_INT >= 28) ms = try { bm.computeChargeTimeRemaining() } catch (e: Throwable) { -1L }
            timeText = when {
                ms > 0 -> Fmt.duration(ms)
                mA != null && fullMah != null && remainNow != null ->
                    Fmt.duration(((fullMah - remainNow) / mA * 3_600_000).toLong())
                else -> "Calculando…"
            }
        } else if (full) {
            timeLabel = "Tiempo para carga completa"
            timeText = "Ya está al 100%"
        } else if (mA != null && remainNow != null) {
            timeText = Fmt.duration((remainNow / mA * 3_600_000).toLong())
        }

        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager

        val estado = Section(
            "Estado", listOf(
                "Nivel" to "$level%",
                "Estado" to statusText,
                "Fuente de energía" to plugText,
                "Ahorro de batería" to if (pm.isPowerSaveMode) "Activado" else "Desactivado",
                "Batería presente" to if (present) "Sí" else "No"
            )
        )

        val saludRows = ArrayList<Pair<String, String>>()
        saludRows.add("Salud (sistema)" to healthSys)
        if (healthPct != null) {
            saludRows.add("Salud (capacidad)" to "$healthPct%")
            saludRows.add("Origen del dato" to healthSrc)
        } else {
            saludRows.add("Salud (capacidad)" to "No disponible en este equipo")
        }
        saludRows.add("Capacidad de diseño" to (design?.let { "${it.toInt()} mAh" } ?: "No disponible"))
        saludRows.add("Capacidad actual" to (fullMah?.let { "${it.toInt()} mAh" } ?: "No disponible"))
        saludRows.add("Carga restante" to (chargeMah?.let { "${it.toInt()} mAh" } ?: "No disponible"))
        saludRows.add("Ciclos de carga" to (if (cycles > 0) "$cycles" else "No disponible"))
        val salud = Section("Salud", saludRows)

        val tiempo = Section("Tiempo", listOf(timeLabel to timeText))

        val elecRows = ArrayList<Pair<String, String>>()
        elecRows.add((if (charging) "Corriente de carga" else "Consumo actual") to (mA?.let { "${it.toInt()} mA" } ?: "No disponible"))
        elecRows.add("Corriente promedio" to (mAavg?.let { "${it.toInt()} mA" } ?: "No disponible"))
        elecRows.add("Voltaje" to (if (voltage > 0) "$voltage mV (${Fmt.d2(voltage / 1000.0)} V)" else "No disponible"))
        elecRows.add("Potencia" to (watts?.let { "${Fmt.d2(it)} W" } ?: "No disponible"))
        if (energy > 0 && energy != Long.MIN_VALUE) elecRows.add("Energía restante" to "${Fmt.d1(energy / 1_000_000.0)} mWh")
        elecRows.add("Temperatura" to "${Fmt.d1(tempC)} °C (${Fmt.d1(tempC * 9 / 5 + 32)} °F)")
        elecRows.add("Tecnología" to tech)
        val elec = Section("Datos eléctricos", elecRows)

        return Snap(
            level, charging, "$statusText · $plugText",
            healthPct, healthLabel,
            listOf(tiempo, salud, elec, estado)
        )
    }
}
