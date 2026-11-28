package com.blurcam.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.max
import kotlin.math.min

/** Applies opaque-enough, strongly downsampled blur patches only inside supplied regions. */
object BlurProcessor {
    fun apply(source: Bitmap, regions: List<RectF>): Bitmap {
        val output = source.copy(Bitmap.Config.ARGB_8888, true)
            ?: throw IllegalStateException("Could not allocate output image")
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        regions.forEach { raw ->
            val area = expand(raw, source.width, source.height)
            val left = area.left.toInt().coerceIn(0, source.width - 1)
            val top = area.top.toInt().coerceIn(0, source.height - 1)
            val right = area.right.toInt().coerceIn(left + 1, source.width)
            val bottom = area.bottom.toInt().coerceIn(top + 1, source.height)
            val width = right - left
            val height = bottom - top
            if (width < 3 || height < 3) return@forEach

            val crop = Bitmap.createBitmap(source, left, top, width, height)
            val smallWidth = max(8, width / PIXEL_BLOCK)
            val smallHeight = max(8, height / PIXEL_BLOCK)
            val downsampled = Bitmap.createScaledBitmap(crop, smallWidth, smallHeight, true)
            if (downsampled !== crop) crop.recycle()

            val blurredSmall = boxBlur(downsampled, radius = 2, passes = 3)
            if (blurredSmall !== downsampled) downsampled.recycle()
            val enlarged = Bitmap.createScaledBitmap(blurredSmall, width, height, true)
            if (enlarged !== blurredSmall) blurredSmall.recycle()

            // Cover the full expanded rectangle. Rounded clipping can leave
            // unblurred corner wedges where facial details may remain visible.
            val destination = RectF(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())
            canvas.drawBitmap(enlarged, null, destination, paint)
            enlarged.recycle()
        }
        return output
    }

    /** Face boxes are expanded to cover hairline, ears and nearby exposed facial edges. */
    private fun expand(rect: RectF, imageWidth: Int, imageHeight: Int): RectF {
        val extraX = max(12f, rect.width() * 0.28f)
        val extraY = max(14f, rect.height() * 0.34f)
        return RectF(
            (rect.left - extraX).coerceAtLeast(0f),
            (rect.top - extraY).coerceAtLeast(0f),
            (rect.right + extraX).coerceAtMost(imageWidth.toFloat()),
            (rect.bottom + extraY).coerceAtMost(imageHeight.toFloat())
        )
    }

    /** Three light box-blur rounds on a tiny patch create a strong, smooth privacy blur. */
    private fun boxBlur(source: Bitmap, radius: Int, passes: Int): Bitmap {
        val width = source.width
        val height = source.height
        var pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)
        repeat(passes) {
            pixels = blurAxis(pixels, width, height, radius, horizontal = true)
            pixels = blurAxis(pixels, width, height, radius, horizontal = false)
        }
        val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        result.setPixels(pixels, 0, width, 0, 0, width, height)
        return result
    }

    private fun blurAxis(
        source: IntArray,
        width: Int,
        height: Int,
        radius: Int,
        horizontal: Boolean
    ): IntArray {
        val output = IntArray(source.size)
        val lineCount = if (horizontal) height else width
        val lineLength = if (horizontal) width else height

        for (line in 0 until lineCount) {
            var red = 0L
            var green = 0L
            var blue = 0L
            var alpha = 0L
            var count = 0

            fun index(position: Int): Int = if (horizontal) line * width + position else position * width + line
            for (offset in -radius..radius) {
                val position = offset.coerceIn(0, lineLength - 1)
                val color = source[index(position)]
                red += (color ushr 16) and 0xFF
                green += (color ushr 8) and 0xFF
                blue += color and 0xFF
                alpha += (color ushr 24) and 0xFF
                count++
            }

            for (position in 0 until lineLength) {
                output[index(position)] =
                    ((alpha / count).toInt() shl 24) or
                    ((red / count).toInt() shl 16) or
                    ((green / count).toInt() shl 8) or
                    (blue / count).toInt()

                val removePosition = (position - radius).coerceIn(0, lineLength - 1)
                val addPosition = (position + radius + 1).coerceIn(0, lineLength - 1)
                val remove = source[index(removePosition)]
                val add = source[index(addPosition)]
                red += ((add ushr 16) and 0xFF) - ((remove ushr 16) and 0xFF)
                green += ((add ushr 8) and 0xFF) - ((remove ushr 8) and 0xFF)
                blue += (add and 0xFF) - (remove and 0xFF)
                alpha += ((add ushr 24) and 0xFF) - ((remove ushr 24) and 0xFF)
            }
        }
        return output
    }

    private const val PIXEL_BLOCK = 24
}
