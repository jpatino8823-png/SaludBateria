package com.bateria.salud

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.view.View
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** Fondo animado: olas y burbujas que suben según el nivel mientras la batería carga. */
class ChargingBackgroundView(ctx: Context) : View(ctx) {

    var charging = false
        set(v) {
            if (field != v) {
                field = v
                updateShader()
                invalidate()
            }
        }

    var level = 0
        set(v) {
            field = v
            invalidate()
        }

    private class Dot(var x: Float, var y: Float, var r: Float, var v: Float)

    private val bgPaint = Paint()
    private val wave1 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x5500E676 }
    private val wave2 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x4400BFA5 }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val startNs = System.nanoTime()
    private val dots = ArrayList<Dot>()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateShader()
        dots.clear()
        repeat(30) {
            dots.add(
                Dot(
                    Random.nextFloat() * w,
                    Random.nextFloat() * h,
                    3f + Random.nextFloat() * 7f,
                    0.6f + Random.nextFloat() * 1.8f
                )
            )
        }
    }

    private fun updateShader() {
        if (height == 0) return
        val top: Int
        val bottom: Int
        if (charging) {
            top = 0xFF031A12.toInt(); bottom = 0xFF0B3D2E.toInt()
        } else {
            top = 0xFF10151C.toInt(); bottom = 0xFF1B2735.toInt()
        }
        bgPaint.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), top, bottom, Shader.TileMode.CLAMP)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        c.drawRect(0f, 0f, w, h, bgPaint)
        if (!charging) return

        val t = (System.nanoTime() - startNs) / 1_000_000_000f
        val base = h * (1f - (level.coerceIn(0, 100) / 100f) * 0.8f)
        drawWave(c, w, h, base, 28f, t * 1.6f, 1.4f, wave1)
        drawWave(c, w, h, base + 16f, 22f, -t * 1.1f + 1f, 2.0f, wave2)

        for (d in dots) {
            d.y -= d.v * 2.2f
            if (d.y < -20f) {
                d.y = h + 20f
                d.x = Random.nextFloat() * w
            }
            val alpha = (40 + (d.r * 10)).toInt().coerceIn(0, 140)
            dotPaint.color = Color.argb(alpha, 255, 255, 255)
            c.drawCircle(d.x, d.y, d.r, dotPaint)
        }
        postInvalidateOnAnimation()
    }

    private fun drawWave(
        c: Canvas, w: Float, h: Float, base: Float,
        amp: Float, phase: Float, freq: Float, p: Paint
    ) {
        path.reset()
        path.moveTo(0f, h)
        var x = 0f
        while (x <= w) {
            val a = (x / w).toDouble() * 2.0 * PI * freq.toDouble() + phase.toDouble()
            path.lineTo(x, base + amp * sin(a).toFloat())
            x += 10f
        }
        path.lineTo(w, h)
        path.close()
        c.drawPath(path, p)
    }
}
