package de.lukaspieper.gcam

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.widget.ImageView
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Minimal image view with pinch zoom, panning, double tap zoom and a horizontal swipe callback.
 * Kept dependency free on purpose, this app has no libraries.
 */
class ZoomImageView(context: Context) : ImageView(context) {

    /** Called with +1 for the next and -1 for the previous image. */
    var onSwipe: ((Int) -> Unit)? = null

    private val drawMatrix = Matrix()
    private var zoom = 1f
    private var panX = 0f
    private var panY = 0f

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                zoomBy(detector.scaleFactor, detector.focusX, detector.focusY)
                return true
            }
        }
    )

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true

            override fun onScroll(
                e1: MotionEvent?,
                e2: MotionEvent,
                distanceX: Float,
                distanceY: Float
            ): Boolean {
                if (zoom > 1f) {
                    panX -= distanceX
                    panY -= distanceY
                    applyMatrix()
                }
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (zoom > 1f) reset() else zoomBy(DOUBLE_TAP_ZOOM, e.x, e.y)
                return true
            }

            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                if (e1 == null || zoom > 1.01f) return false
                val dx = e2.x - e1.x
                if (abs(dx) > width / 6f && abs(velocityX) > abs(velocityY)) {
                    onSwipe?.invoke(if (dx < 0) 1 else -1)
                    return true
                }
                return false
            }
        }
    )

    init {
        scaleType = ScaleType.MATRIX
    }

    fun setBitmap(bitmap: Bitmap?) {
        setImageBitmap(bitmap)
        reset()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        reset()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        if (!scaleDetector.isInProgress) gestureDetector.onTouchEvent(event)
        return true
    }

    private fun reset() {
        zoom = 1f
        panX = 0f
        panY = 0f
        applyMatrix()
    }

    /** Scale that fits the whole image into the view. */
    private fun baseScale(): Float {
        val d = drawable ?: return 1f
        if (d.intrinsicWidth <= 0 || d.intrinsicHeight <= 0 || width == 0 || height == 0) return 1f
        return min(width.toFloat() / d.intrinsicWidth, height.toFloat() / d.intrinsicHeight)
    }

    private fun zoomBy(factor: Float, focusX: Float, focusY: Float) {
        val d = drawable ?: return
        val base = baseScale()
        val oldZoom = zoom
        val newZoom = (zoom * factor).coerceIn(1f, MAX_ZOOM)
        if (newZoom == oldZoom) return

        // keep the image point below the focus where it is
        val oldScale = base * oldZoom
        val left = (width - d.intrinsicWidth * oldScale) / 2f + panX
        val top = (height - d.intrinsicHeight * oldScale) / 2f + panY
        val imageX = (focusX - left) / oldScale
        val imageY = (focusY - top) / oldScale

        val newScale = base * newZoom
        zoom = newZoom
        panX = focusX - imageX * newScale - (width - d.intrinsicWidth * newScale) / 2f
        panY = focusY - imageY * newScale - (height - d.intrinsicHeight * newScale) / 2f
        applyMatrix()
    }

    private fun applyMatrix() {
        val d = drawable ?: return
        val scale = baseScale() * zoom
        val drawnWidth = d.intrinsicWidth * scale
        val drawnHeight = d.intrinsicHeight * scale

        val maxPanX = max(0f, (drawnWidth - width) / 2f)
        val maxPanY = max(0f, (drawnHeight - height) / 2f)
        panX = panX.coerceIn(-maxPanX, maxPanX)
        panY = panY.coerceIn(-maxPanY, maxPanY)

        drawMatrix.setScale(scale, scale)
        drawMatrix.postTranslate((width - drawnWidth) / 2f + panX, (height - drawnHeight) / 2f + panY)
        imageMatrix = drawMatrix
    }

    private companion object {
        const val MAX_ZOOM = 8f
        const val DOUBLE_TAP_ZOOM = 3f
    }
}
