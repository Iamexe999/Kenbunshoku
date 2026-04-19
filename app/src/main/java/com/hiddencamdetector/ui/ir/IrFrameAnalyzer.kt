package com.hiddencamdetector.ui.ir

import android.graphics.PointF
import android.graphics.RectF
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import kotlin.math.sqrt

/**
 * Represents a detected bright spot that may be a camera lens or IR emitter.
 *
 * @param rect   Bounding box normalised to 0..1 in both axes.
 * @param intensity  Average luminance of cluster (0..255).
 */
data class DetectedSpot(val rect: RectF, val intensity: Float)

/**
 * Analyses every camera frame (YUV_420_888) for clusters of very-bright pixels.
 *
 * Two real-world phenomena are exploited:
 *  1. **IR emitters** – many covert cameras use near-IR LEDs for night vision.
 *     Phone camera sensors are partially sensitive to near-IR and show these as
 *     very bright, often slightly purple, spots.
 *  2. **Retroreflection** – a camera lens (and only a lens) reflects a flashlight
 *     beam straight back at a characteristic angle, appearing as a very bright
 *     circular glint even when the surrounding area is dark.
 *
 * We work in the Y (luma) plane only for speed. Pixels above [BRIGHTNESS_THRESHOLD]
 * are collected, then connected-component clustering groups them into candidate spots.
 * Clusters that are plausibly lens-sized (not single pixels, not huge areas like a
 * window) are reported back on each frame.
 */
class IrFrameAnalyzer(
    private val onDetection: (List<DetectedSpot>) -> Unit
) : ImageAnalysis.Analyzer {

    companion object {
        /** Luma value (0-255) above which a pixel is considered "suspiciously bright". */
        private const val BRIGHTNESS_THRESHOLD = 228

        /** Skip every N pixels to keep analysis fast at real-time frame rates. */
        private const val SAMPLE_STEP = 3

        /** Minimum bright-pixel count for a cluster to be reported (filters noise). */
        private const val MIN_CLUSTER_PIXELS = 6

        /**
         * Maximum bright-pixel count – very large clusters are likely windows or
         * ceiling lights, not camera lenses.
         */
        private const val MAX_CLUSTER_PIXELS = 3000

        /**
         * Two pixels are considered part of the same cluster if they are within
         * this fraction of the image width of each other.
         */
        private const val CLUSTER_RADIUS_FRACTION = 0.06f
    }

    override fun analyze(image: ImageProxy) {
        try {
            val yPlane   = image.planes[0]
            val buffer   = yPlane.buffer.duplicate() // duplicate so we don't advance the original
            val width    = image.width
            val height   = image.height
            val rowStride = yPlane.rowStride

            val bright = ArrayList<PointF>(256)

            // ── 1. Collect bright pixels ──────────────────────────────────────────
            var row = 0
            while (row < height) {
                var col = 0
                while (col < width) {
                    val idx = row * rowStride + col
                    if (idx < buffer.limit()) {
                        val luma = buffer.get(idx).toInt() and 0xFF
                        if (luma >= BRIGHTNESS_THRESHOLD) {
                            bright.add(PointF(col.toFloat(), row.toFloat()))
                        }
                    }
                    col += SAMPLE_STEP
                }
                row += SAMPLE_STEP
            }

            // ── 2. Cluster bright pixels ──────────────────────────────────────────
            val spots = cluster(bright, width, height)

            // ── 3. Normalise coordinates to 0-1 and report ────────────────────────
            val normalised = spots.map { s ->
                DetectedSpot(
                    rect = RectF(
                        s.rect.left   / width,
                        s.rect.top    / height,
                        s.rect.right  / width,
                        s.rect.bottom / height
                    ),
                    intensity = s.intensity
                )
            }

            onDetection(normalised)
        } finally {
            image.close()
        }
    }

    /**
     * Simple greedy connected-components clustering.
     * Returns spots in pixel coordinates (not normalised).
     */
    private fun cluster(pixels: List<PointF>, imgW: Int, imgH: Int): List<DetectedSpot> {
        if (pixels.isEmpty()) return emptyList()

        val radius  = imgW * CLUSTER_RADIUS_FRACTION
        val radius2 = radius * radius
        val visited = BooleanArray(pixels.size)
        val result  = mutableListOf<DetectedSpot>()

        for (i in pixels.indices) {
            if (visited[i]) continue

            // BFS from pixel i
            val cluster  = mutableListOf<PointF>()
            val queue    = ArrayDeque<Int>()
            queue.add(i)
            visited[i] = true

            while (queue.isNotEmpty()) {
                val cur = queue.removeFirst()
                cluster.add(pixels[cur])

                for (j in pixels.indices) {
                    if (!visited[j]) {
                        val dx = pixels[cur].x - pixels[j].x
                        val dy = pixels[cur].y - pixels[j].y
                        if (dx * dx + dy * dy <= radius2) {
                            visited[j] = true
                            queue.add(j)
                        }
                    }
                }
            }

            val size = cluster.size
            if (size < MIN_CLUSTER_PIXELS || size > MAX_CLUSTER_PIXELS) continue

            // Compute bounding box
            var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
            var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
            for (pt in cluster) {
                if (pt.x < minX) minX = pt.x; if (pt.x > maxX) maxX = pt.x
                if (pt.y < minY) minY = pt.y; if (pt.y > maxY) maxY = pt.y
            }

            val pad = radius * 0.4f
            val rect = RectF(
                (minX - pad).coerceAtLeast(0f),
                (minY - pad).coerceAtLeast(0f),
                (maxX + pad).coerceAtMost(imgW.toFloat()),
                (maxY + pad).coerceAtMost(imgH.toFloat())
            )

            result.add(DetectedSpot(rect, (BRIGHTNESS_THRESHOLD + size).toFloat()))
        }

        return result
    }
}
