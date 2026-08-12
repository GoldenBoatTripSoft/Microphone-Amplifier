package com.ronasoftstudios.earmaxfxpro

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.util.AttributeSet
import android.view.View

/**
 * The live red waveform behind the LISTEN / RECORD buttons.
 *
 * The sample feeds this from an [android.media.audiofx.Visualizer] waveform capture and renders it
 * with the AOSP AudioFxDemo mapping — the dex references `mBytes` / `mPoints` / `drawLines` /
 * `setCaptureSize` / `setDataCaptureListener` and no `getFft`, i.e. waveform capture only.
 *
 * Capture bytes are 8-bit *unsigned* PCM centred on 0x80; `(byte)(b + 128)` is the round-trip that
 * reads them back as signed, so 0 maps to the top, 0x80 to the centre line and 0xFF to the bottom.
 * Each pair of consecutive samples becomes one line segment across the full width — a connected
 * trace, not the mirrored RMS bar this view used to draw (that was invented, and rendered a flat
 * sliver where the sample shows a full-height trace).
 */
class VisualizerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : View(context, attrs, defStyle) {

    private val forePaint = Paint().apply {
        strokeWidth = 1f
        isAntiAlias = true
        color = Color.RED
    }

    private var bytes: ByteArray? = null
    private var points: FloatArray? = null
    private val rect = Rect()

    /** Feed one waveform capture. Safe to call from the Visualizer's capture thread. */
    fun updateVisualizer(waveform: ByteArray?) {
        bytes = waveform
        postInvalidateOnAnimation()
    }

    /** Blank the strip — the sample shows nothing when neither listening nor recording. */
    fun clear() {
        bytes = null
        postInvalidateOnAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val data = bytes ?: return
        if (data.size < 2) return

        val needed = data.size * 4
        var pts = points
        if (pts == null || pts.size < needed) {
            pts = FloatArray(needed)
            points = pts
        }

        rect.set(0, 0, width, height)
        val w = rect.width().toFloat()
        val h = rect.height().toFloat()
        val last = (data.size - 1).toFloat()

        for (i in 0 until data.size - 1) {
            pts[i * 4] = w * i / last
            pts[i * 4 + 1] = h / 2f + (data[i] + 128).toByte().toInt() * (h / 2f) / 128f
            pts[i * 4 + 2] = w * (i + 1) / last
            pts[i * 4 + 3] = h / 2f + (data[i + 1] + 128).toByte().toInt() * (h / 2f) / 128f
        }
        canvas.drawLines(pts, 0, (data.size - 1) * 4, forePaint)
    }
}
