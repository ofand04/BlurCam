package com.blurcam.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream

object ImageCodec {
    /** Decode upright and cap decoded pixels to keep high-megapixel phones within memory limits. */
    fun decodeUpright(file: File, maxPixels: Long = 16_000_000L): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Unsupported or unreadable image" }

        var sample = 1
        // Compare the actual current decode size, not the next smaller size.
        // This keeps 48 MP originals from accidentally decoding at full resolution.
        while ((bounds.outWidth.toLong() / sample) * (bounds.outHeight.toLong() / sample) > maxPixels) {
            sample = (sample * 2).coerceAtMost(1 shl 15)
            if (sample == (1 shl 15)) break
        }
        val bitmap = BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inDither = false
            }
        ) ?: throw IllegalStateException("Could not decode image")

        val orientation = runCatching {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
            else -> return bitmap
        }

        return try {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true).also {
                if (it !== bitmap) bitmap.recycle()
            }
        } catch (error: Exception) {
            bitmap.recycle()
            throw error
        }
    }

    /** Re-encoding a Bitmap writes a fresh JPEG and intentionally drops source EXIF/XMP metadata. */
    fun writeCleanJpeg(bitmap: Bitmap, destination: File, quality: Int = 95) {
        destination.parentFile?.mkdirs()
        val temporary = File(destination.parentFile, destination.name + ".tmp")
        try {
            FileOutputStream(temporary).use { output ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(85, 100), output)) {
                    "JPEG encoder failed"
                }
                output.flush()
                output.fd.sync()
            }
            if (destination.exists()) check(destination.delete()) { "Could not replace existing photo" }
            check(temporary.renameTo(destination)) { "Could not finalize protected JPEG" }
        } catch (error: Exception) {
            temporary.delete()
            throw error
        }
    }

    fun copyUriToPrivateCache(context: Context, uri: Uri): File {
        val destination = File(context.cacheDir, "import-${System.nanoTime()}.image")
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("The selected image could not be opened")
        input.use { source ->
            destination.outputStream().use { target -> source.copyTo(target) }
        }
        return destination
    }
}
