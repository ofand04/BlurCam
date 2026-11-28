package com.blurcam.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import org.opencv.objdetect.FaceDetectorYN
import java.io.File

/** Independent OpenCV YuNet detector. The ONNX model is fetched and SHA-256 checked at build time. */
class YuNetFaceDetector(context: Context) {
    private val detector: FaceDetectorYN

    init {
        check(OpenCVLoader.initLocal()) { "OpenCV native runtime could not be initialized" }
        val model = copyBundledModel(context.applicationContext)
        detector = FaceDetectorYN.create(
            model.absolutePath,
            "",
            Size(MODEL_INPUT.toDouble(), MODEL_INPUT.toDouble()),
            SCORE_THRESHOLD,
            NMS_THRESHOLD,
            TOP_K
        )
        check(detector.getNativeObjAddr() != 0L) { "YuNet detector initialization failed" }
    }

    /** Returns rectangles in the supplied bitmap's pixel coordinates. */
    fun detect(bitmap: Bitmap): List<RectF> {
        val rgba = Mat()
        val bgr = Mat()
        val faces = Mat()
        try {
            Utils.bitmapToMat(bitmap, rgba)
            Imgproc.cvtColor(rgba, bgr, Imgproc.COLOR_RGBA2BGR)
            detector.setInputSize(Size(bgr.cols().toDouble(), bgr.rows().toDouble()))
            detector.detect(bgr, faces)

            val result = ArrayList<RectF>(faces.rows())
            for (row in 0 until faces.rows()) {
                val values = faces.get(row, 0) ?: continue
                if (values.size < 15 || values[14] < SCORE_THRESHOLD) continue
                val left = values[0].toFloat()
                val top = values[1].toFloat()
                val right = left + values[2].toFloat()
                val bottom = top + values[3].toFloat()
                val rect = RectF(
                    left.coerceIn(0f, bitmap.width.toFloat()),
                    top.coerceIn(0f, bitmap.height.toFloat()),
                    right.coerceIn(0f, bitmap.width.toFloat()),
                    bottom.coerceIn(0f, bitmap.height.toFloat())
                )
                if (rect.width() >= 4f && rect.height() >= 4f) result += rect
            }
            return result
        } finally {
            rgba.release()
            bgr.release()
            faces.release()
        }
    }


    private fun copyBundledModel(context: Context): File {
        val directory = File(context.noBackupFilesDir, "models").apply { mkdirs() }
        val model = File(directory, MODEL_NAME)
        if (model.exists() && model.length() > MIN_MODEL_BYTES) return model
        val temporary = File(directory, "$MODEL_NAME.tmp")
        try {
            temporary.delete()
            context.assets.open("yunet/$MODEL_NAME").use { input ->
                temporary.outputStream().use { output -> input.copyTo(output) }
            }
            check(temporary.length() > MIN_MODEL_BYTES) { "YuNet model asset is missing or incomplete" }
            if (model.exists()) check(model.delete()) { "Could not replace incomplete YuNet model" }
            check(temporary.renameTo(model)) { "Could not install YuNet model in private storage" }
            return model
        } catch (error: Exception) {
            temporary.delete()
            throw error
        }
    }

    private companion object {
        const val MODEL_NAME = "face_detection_yunet_2023mar.onnx"
        const val MIN_MODEL_BYTES = 100_000L
        const val MODEL_INPUT = 640
        const val SCORE_THRESHOLD = 0.35f
        const val NMS_THRESHOLD = 0.30f
        const val TOP_K = 5000
    }
}
