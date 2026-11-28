package com.blurcam.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.max
import kotlin.math.min

/** Review overlay: tap a detected face to exempt it, or drag to add a manual mask. */
class MaskEditorView(context: Context) : View(context) {
    private var image: Bitmap? = null
    private val faceRegions = ArrayList<RectF>()
    private val manualRegions = ArrayList<RectF>()
    private val keepClear = HashSet<Int>()
    private var manualMode = false
    private var dragStart: Pair<Float, Float>? = null
    private var dragEnd: Pair<Float, Float>? = null
    var onMasksChanged: ((blurCount: Int, manualCount: Int, keepClearCount: Int) -> Unit)? = null

    private val imageRect = RectF()
    private val imagePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val facePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2.2f)
    }
    private val manualPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Ui.BLUE
        style = Paint.Style.STROKE
        strokeWidth = dp(2.4f)
        pathEffect = DashPathEffect(floatArrayOf(dp(8f), dp(5f)), 0f)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = dp(11f)
        typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
    }
    private val dragPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x6679C8FF
        style = Paint.Style.FILL
    }

    fun setContent(bitmap: Bitmap, faces: List<RectF>) {
        image = bitmap
        faceRegions.clear()
        faceRegions.addAll(faces.map(::RectF))
        manualRegions.clear()
        keepClear.clear()
        invalidate()
        dispatchCounts()
    }

    fun setManualMode(enabled: Boolean) {
        manualMode = enabled
        dragStart = null
        dragEnd = null
        invalidate()
    }

    fun isManualMode(): Boolean = manualMode

    fun clearManualMasks() {
        manualRegions.clear()
        invalidate()
        dispatchCounts()
    }

    fun getBlurRegions(): List<RectF> {
        val result = ArrayList<RectF>()
        faceRegions.forEachIndexed { index, rect ->
            if (index !in keepClear) result += RectF(rect)
        }
        manualRegions.forEach { result += RectF(it) }
        return result
    }

    fun detectedFaceCount(): Int = faceRegions.size
    fun manualMaskCount(): Int = manualRegions.size
    fun keepClearCount(): Int = keepClear.size

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.BLACK)
        val bitmap = image ?: return
        calculateImageRect(bitmap)
        canvas.drawBitmap(bitmap, null, imageRect, imagePaint)

        faceRegions.forEachIndexed { index, region ->
            val mapped = toViewRect(region) ?: return@forEachIndexed
            val excluded = index in keepClear
            facePaint.color = if (excluded) Ui.ACCENT else Ui.DANGER
            canvas.drawRoundRect(mapped, dp(9f), dp(9f), facePaint)
            labelPaint.color = if (excluded) Ui.ACCENT else Ui.DANGER
            canvas.drawText(if (excluded) "KEEP CLEAR" else "AUTO BLUR", mapped.left, (mapped.top - dp(7f)).coerceAtLeast(imageRect.top + dp(12f)), labelPaint)
        }

        manualRegions.forEach { region ->
            toViewRect(region)?.let { canvas.drawRoundRect(it, dp(8f), dp(8f), manualPaint) }
        }
        val start = dragStart
        val end = dragEnd
        if (manualMode && start != null && end != null) {
            val dragRect = RectF(
                min(start.first, end.first),
                min(start.second, end.second),
                max(start.first, end.first),
                max(start.second, end.second)
            )
            canvas.drawRoundRect(dragRect, dp(6f), dp(6f), dragPaint)
            canvas.drawRoundRect(dragRect, dp(6f), dp(6f), manualPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val point = toBitmapPoint(event.x, event.y) ?: return false
                if (manualMode) {
                    val viewPoint = Pair(event.x, event.y)
                    dragStart = viewPoint
                    dragEnd = viewPoint
                    invalidate()
                } else {
                    val index = faceRegions.indexOfLast { it.contains(point.first, point.second) }
                    if (index >= 0) {
                        if (!keepClear.add(index)) keepClear.remove(index)
                        invalidate()
                        dispatchCounts()
                    }
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (manualMode && dragStart != null) {
                    dragEnd = Pair(event.x, event.y)
                    invalidate()
                    return true
                }
            }
            MotionEvent.ACTION_UP -> {
                if (manualMode && dragStart != null) {
                    val start = dragStart!!
                    val a = toBitmapPoint(start.first, start.second)
                    val b = toBitmapPoint(event.x, event.y)
                    if (a != null && b != null) {
                        val rect = RectF(
                            min(a.first, b.first), min(a.second, b.second),
                            max(a.first, b.first), max(a.second, b.second)
                        )
                        if (rect.width() >= 12f && rect.height() >= 12f) manualRegions += rect
                    }
                    dragStart = null
                    dragEnd = null
                    manualMode = false
                    invalidate()
                    dispatchCounts()
                    return true
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                dragStart = null
                dragEnd = null
                invalidate()
                return true
            }
        }
        return true
    }

    private fun calculateImageRect(bitmap: Bitmap) {
        val viewWidth = width.toFloat()
        val viewHeight = height.toFloat()
        if (viewWidth <= 0f || viewHeight <= 0f) return
        val scale = min(viewWidth / bitmap.width, viewHeight / bitmap.height)
        val drawWidth = bitmap.width * scale
        val drawHeight = bitmap.height * scale
        val left = (viewWidth - drawWidth) / 2f
        val top = (viewHeight - drawHeight) / 2f
        imageRect.set(left, top, left + drawWidth, top + drawHeight)
    }

    private fun toViewRect(rect: RectF): RectF? {
        val bitmap = image ?: return null
        if (bitmap.width == 0 || bitmap.height == 0) return null
        val scaleX = imageRect.width() / bitmap.width
        val scaleY = imageRect.height() / bitmap.height
        return RectF(
            imageRect.left + rect.left * scaleX,
            imageRect.top + rect.top * scaleY,
            imageRect.left + rect.right * scaleX,
            imageRect.top + rect.bottom * scaleY
        )
    }

    private fun toBitmapPoint(x: Float, y: Float): Pair<Float, Float>? {
        val bitmap = image ?: return null
        if (!imageRect.contains(x, y)) return null
        val px = ((x - imageRect.left) / imageRect.width()) * bitmap.width
        val py = ((y - imageRect.top) / imageRect.height()) * bitmap.height
        return Pair(px.coerceIn(0f, bitmap.width.toFloat()), py.coerceIn(0f, bitmap.height.toFloat()))
    }

    private fun dispatchCounts() {
        onMasksChanged?.invoke(faceRegions.size - keepClear.size, manualRegions.size, keepClear.size)
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density
}
