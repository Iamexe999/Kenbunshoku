package com.hiddencamdetector.ui.magnetic

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import kotlin.math.*

/**
 * Draws a half-circle arc gauge:
 *
 *   ·   0 µT  — left  (safe, green)
 *   · ~65 µT  — center (earth normal)
 *   · 150 µT  — right  (high, red)
 *
 * The needle sweeps between 180° and 0° (left to right).
 */
class MagneticGaugeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    companion object {
        private const val MAX_FIELD   = 150f   // µT – right end of gauge
        private const val WARN_FIELD  = 65f    // µT – yellow zone starts
        private const val DANGER_FIELD = 100f  // µT – red zone starts

        // Gauge arc goes from 180° → 0° (left to right across the top)
        private const val START_ANGLE = 180f
        private const val SWEEP_ANGLE = 180f
    }

    // ── State ─────────────────────────────────────────────────────────────────

    private var currentMagnitude = 0f
    private var animatedAngle    = START_ANGLE  // displayed needle angle in degrees

    // ── Paints ────────────────────────────────────────────────────────────────

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style       = Paint.Style.STROKE
        strokeWidth = 20f
        strokeCap   = Paint.Cap.ROUND
        color       = Color.parseColor("#1F2937")
    }

    private val greenArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style       = Paint.Style.STROKE
        strokeWidth = 20f
        color       = Color.parseColor("#00FF88")
    }

    private val yellowArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style       = Paint.Style.STROKE
        strokeWidth = 20f
        color       = Color.parseColor("#FFD700")
    }

    private val redArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style       = Paint.Style.STROKE
        strokeWidth = 20f
        color       = Color.parseColor("#FF3B55")
    }

    private val needlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style       = Paint.Style.STROKE
        strokeWidth = 6f
        color       = Color.WHITE
        strokeCap   = Paint.Cap.ROUND
    }

    private val needleDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }

    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style       = Paint.Style.STROKE
        strokeWidth = 2f
        color       = Color.parseColor("#374151")
    }

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color     = Color.parseColor("#9CA3AF")
        textSize  = 28f
        textAlign = Paint.Align.CENTER
        typeface  = Typeface.MONOSPACE
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style       = Paint.Style.STROKE
        strokeWidth = 30f
        strokeCap   = Paint.Cap.ROUND
        maskFilter  = BlurMaskFilter(15f, BlurMaskFilter.Blur.NORMAL)
    }

    // ── Public API ────────────────────────────────────────────────────────────

    fun setMagnitude(µT: Float) {
        currentMagnitude = µT.coerceIn(0f, MAX_FIELD)
        invalidate()
    }

    // ── Drawing ───────────────────────────────────────────────────────────────

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val w = width.toFloat()
        val h = height.toFloat()

        // Gauge arc radius
        val padding = 48f
        val radius  = (minOf(w, h * 2f) / 2f) - padding
        val cx      = w / 2f
        val cy      = h - padding + 16f   // anchor bottom-centre

        val arcRect = RectF(cx - radius, cy - radius, cx + radius, cy + radius)

        // ── Background track ──────────────────────────────────────────────────
        canvas.drawArc(arcRect, START_ANGLE, SWEEP_ANGLE, false, trackPaint)

        // ── Coloured zone arcs ────────────────────────────────────────────────
        // Green: 0 → WARN
        val greenSweep  = (WARN_FIELD  / MAX_FIELD) * SWEEP_ANGLE
        val yellowSweep = ((DANGER_FIELD - WARN_FIELD) / MAX_FIELD) * SWEEP_ANGLE
        val redSweep    = SWEEP_ANGLE - greenSweep - yellowSweep

        canvas.drawArc(arcRect, START_ANGLE, greenSweep, false, greenArcPaint)
        canvas.drawArc(arcRect, START_ANGLE + greenSweep, yellowSweep, false, yellowArcPaint)
        canvas.drawArc(arcRect, START_ANGLE + greenSweep + yellowSweep, redSweep, false, redArcPaint)

        // ── Tick marks ────────────────────────────────────────────────────────
        val ticks = listOf(0f, 25f, 50f, 65f, 80f, 100f, 120f, 150f)
        for (tick in ticks) {
            val angle  = Math.toRadians((START_ANGLE + (tick / MAX_FIELD) * SWEEP_ANGLE).toDouble())
            val cos    = cos(angle).toFloat()
            val sin    = sin(angle).toFloat()
            val inner  = radius - 26f
            val outer  = radius + 4f
            canvas.drawLine(
                cx + inner * cos, cy + inner * sin,
                cx + outer * cos, cy + outer * sin,
                tickPaint
            )
            // Labels for key values
            if (tick == 0f || tick == 65f || tick == 150f) {
                val lx = cx + (radius - 50f) * cos
                val ly = cy + (radius - 50f) * sin
                canvas.drawText("${tick.toInt()}", lx, ly + 10f, labelPaint)
            }
        }

        // ── Animated needle ───────────────────────────────────────────────────
        val targetAngle = START_ANGLE + (currentMagnitude / MAX_FIELD) * SWEEP_ANGLE
        // Smooth towards target
        animatedAngle += (targetAngle - animatedAngle) * 0.18f

        val needleAngleRad = Math.toRadians(animatedAngle.toDouble())
        val needleLen = radius - 12f
        val nx = cx + needleLen * cos(needleAngleRad).toFloat()
        val ny = cy + needleLen * sin(needleAngleRad).toFloat()

        // Glow under needle (colour based on zone)
        glowPaint.color = needleColor(currentMagnitude).let {
            Color.argb(80, Color.red(it), Color.green(it), Color.blue(it))
        }
        canvas.drawLine(cx, cy, nx, ny, glowPaint)

        needlePaint.color = needleColor(currentMagnitude)
        canvas.drawLine(cx, cy, nx, ny, needlePaint)

        // Pivot dot
        canvas.drawCircle(cx, cy, 12f, needleDotPaint)

        // Keep animating until settled
        if (abs(animatedAngle - targetAngle) > 0.5f) invalidate()
    }

    private fun needleColor(µT: Float): Int = when {
        µT >= DANGER_FIELD -> Color.parseColor("#FF3B55")
        µT >= WARN_FIELD   -> Color.parseColor("#FFD700")
        else               -> Color.parseColor("#00FF88")
    }
}
