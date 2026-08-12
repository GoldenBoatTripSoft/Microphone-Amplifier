package com.ronasoftstudios.earmaxfxpro

import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import android.view.MotionEvent
import androidx.appcompat.widget.AppCompatSeekBar

/**
 * A SeekBar drawn bottom-to-top, used for the equalizer band columns.
 *
 * The sample's bands fill RED upward from the bottom to the thumb, with the unfilled part in
 * `#21272B` above it — i.e. exactly a horizontal SeekBar rotated -90°. Rotating the *canvas* (rather
 * than using View.rotation) keeps the view's measured bounds vertical, so the band columns lay out
 * as normal weighted cells.
 */
class VerticalSeekBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = android.R.attr.seekBarStyle
) : AppCompatSeekBar(context, attrs, defStyle) {

    /** Fires only for user drags, mirroring OnSeekBarChangeListener.onProgressChanged(fromUser=true). */
    var onUserProgress: ((Int) -> Unit)? = null

    /** Fires when the user lets go — the right moment to log the final value. */
    var onUserStop: ((Int) -> Unit)? = null

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // Measure as if horizontal, then swap: the superclass lays the track out along its "width".
        super.onMeasure(heightMeasureSpec, widthMeasureSpec)
        setMeasuredDimension(measuredHeight, measuredWidth)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(h, w, oldh, oldw)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.save()
        // -90° + translate puts progress=0 at the BOTTOM and max at the top.
        canvas.rotate(-90f)
        canvas.translate(-height.toFloat(), 0f)
        super.onDraw(canvas)
        canvas.restore()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                isPressed = true
                // Don't let the enclosing ScrollView steal the drag — without this, dragging a band
                // scrolls the page instead of moving the band.
                parent?.requestDisallowInterceptTouchEvent(true)
                updateFromTouch(event)
            }

            MotionEvent.ACTION_MOVE -> updateFromTouch(event)

            MotionEvent.ACTION_UP -> {
                updateFromTouch(event)
                isPressed = false
                parent?.requestDisallowInterceptTouchEvent(false)
                onUserStop?.invoke(progress)
            }

            MotionEvent.ACTION_CANCEL -> {
                isPressed = false
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return true
    }

    private fun updateFromTouch(event: MotionEvent) {
        if (height <= 0) return
        // y is measured from the top, progress grows upward -> invert.
        val fraction = 1f - (event.y / height).coerceIn(0f, 1f)
        val value = (min + fraction * (max - min)).toInt()
        if (value != progress) {
            progress = value
            onUserProgress?.invoke(value)
        }
        onSizeChanged(width, height, 0, 0)
    }
}
