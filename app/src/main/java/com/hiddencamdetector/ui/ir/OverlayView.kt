package com.hiddencamdetector.ui.ir

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

/**
 * Transparent overlay drawn on top of the CameraX PreviewView.
 * Receives normalised (0-1) bounding boxes from [IrFrameAnalyzer] and renders
 * animated detection rectangles with corner brackets and a confidence indicator.
 */
class OverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val spots = mutableListOf<DetectedSpot>()

    // ── Paints ────────────────────────────────────────────────────────────────

    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color  = Color.parseColor("#FFFF3B55")
        style  = Paint.Style.STROKE
        strokeWidth = 3f
    }

    private val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color  = Color.parseColor("#FFFF3B55")
        style  = Paint.Style.STROKE
        strokeWidth = 6f
        strokeCap = Paint.Cap.ROUND
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#22FF3B55")
        style = Paint.Style.FILL
    }

    private val labelBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#CCFF3B55")
        style = Paint.Style.FILL
    }

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color     = Color.WHITE
        textSize  = 32f
        typeface  = android.graphics.Typeface.MONOSPACE
    }

    private val scanLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4400FF88")
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }

    private var scanLineY = 0f
    private val scanLineSpeed = 4f   // px per invalidate

    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    // ── Public API ────────────────────────────────────────────────────────────

    fun updateSpots(newSpots: List<DetectedSpot>) {
        spots.clear()
        spots.addAll(newSpots)
        invalidate()
    }

    // ── Drawing ───────────────────────────────────────────────────────────────

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val w = width.toFloat()
        val h = height.toFloat()

        // Animated scan line sweeping downward
        scanLineY += scanLineSpeed
        if (scanLineY > h) scanLineY = 0f
        canvas.drawLine(0f, scanLineY, w, scanLineY, scanLinePaint)
        invalidate()   // keep animating

        // Detection boxes
        for (spot in spots) {
            val rect = RectF(
                spot.rect.left   * w,
                spot.rect.top    * h,
                spot.rect.right  * w,
                spot.rect.bottom * h
            )

            // Semi-transparent fill
            canvas.drawRoundRect(rect, 8f, 8f, fillPaint)

            // Dashed border
            canvas.drawRoundRect(rect, 8f, 8f, boxPaint)

            // Corner brackets
            drawCornerBrackets(canvas, rect)

            // Label
            val label = "⚠ IR SOURCE"
            val labelW = labelPaint.measureText(label) + 16f
            val labelH = 44f
            val labelRect = RectF(rect.left, rect.top - labelH, rect.left + labelW, rect.top)
            if (labelRect.top < 0f) {
                labelRect.offset(0f, -labelRect.top)
            }
            canvas.drawRoundRect(labelRect, 6f, 6f, labelBgPaint)
            canvas.drawText(label, labelRect.left + 8f, labelRect.bottom - 10f, labelPaint)
        }
    }

    private fun drawCornerBrackets(canvas: Canvas, rect: RectF) {
        val len = minOf((rect.right - rect.left) * 0.22f, (rect.bottom - rect.top) * 0.22f)
            .coerceAtLeast(18f)

        // Top-left
        canvas.drawLine(rect.left, rect.top + len, rect.left, rect.top, cornerPaint)
        canvas.drawLine(rect.left, rect.top, rect.left + len, rect.top, cornerPaint)
        // Top-right
        canvas.drawLine(rect.right - len, rect.top, rect.right, rect.top, cornerPaint)
        canvas.drawLine(rect.right, rect.top, rect.right, rect.top + len, cornerPaint)
        // Bottom-left
        canvas.drawLine(rect.left, rect.bottom - len, rect.left, rect.bottom, cornerPaint)
        canvas.drawLine(rect.left, rect.bottom, rect.left + len, rect.bottom, cornerPaint)
        // Bottom-right
        canvas.drawLine(rect.right - len, rect.bottom, rect.right, rect.bottom, cornerPaint)
        canvas.drawLine(rect.right, rect.bottom, rect.right, rect.bottom - len, cornerPaint)
    }
}
