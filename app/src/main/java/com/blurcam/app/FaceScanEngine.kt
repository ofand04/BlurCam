package com.blurcam.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.RectF
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.min

/**
 * Still-photo detector designed for recall rather than preview speed.
 * Each image pass is examined by ML Kit and YuNet, then a second pass scans
 * overlapping high-resolution tiles. All output coordinates refer to source.
 */
class FaceScanEngine(private val context: Context) {
    data class Result(
        val faces: List<RectF>,
        val totalPasses: Int,
        val completedPasses: Int,
        val failedPasses: Int,
        val warnings: List<String>
    ) {
        val isComplete: Boolean
            get() = completedPasses == totalPasses && failedPasses == 0 && warnings.isEmpty()
    }

    suspend fun scan(
        source: Bitmap,
        onProgress: (completed: Int, total: Int, label: String) -> Unit = { _, _, _ -> }
    ): Result = withContext(Dispatchers.Default) {
        val detectorOptions = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_NONE)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE)
            .setContourMode(FaceDetectorOptions.CONTOUR_MODE_NONE)
            // A low floor favors smaller faces at the cost of processing time.
            .setMinFaceSize(0.008f)
            .build()

        val mlKit = FaceDetection.getClient(detectorOptions)
        val candidates = ArrayList<RectF>()
        val warnings = ArrayList<String>()
        var completed = 0
        var failed = 0
        var yuNet: YuNetFaceDetector? = try {
            YuNetFaceDetector(context.applicationContext)
        } catch (error: Exception) {
            warnings += "YuNet second detector unavailable: ${error.message ?: error.javaClass.simpleName}. ML Kit fallback is active."
            null
        }

        val detail = resizeToMax(source, DETAIL_MAX_EDGE)
        val tileRects = buildTileRects(detail.width, detail.height)
        val microRects = buildMicroTileRects(detail.width, detail.height)
        val total = 1 + tileRects.size + microRects.size

        try {
            // Pass 1: context-rich whole-frame scan.
            val global = resizeToMax(source, GLOBAL_MAX_EDGE)
            try {
                val input = ensureMinimumInput(global)
                try {
                    var successes = 0
                    try {
                        mlKit.processAwait(input).forEach { face ->
                            candidates += toSourceRect(
                                face, 0f, 0f,
                                source.width.toFloat() / input.width,
                                source.height.toFloat() / input.height,
                                source.width, source.height
                            )
                        }
                        successes++
                    } catch (error: Exception) {
                        warnings += "ML Kit full-frame pass failed: ${error.message ?: error.javaClass.simpleName}"
                    }

                    val secondDetector = yuNet
                    if (secondDetector != null) {
                        try {
                            val sx = source.width.toFloat() / input.width
                            val sy = source.height.toFloat() / input.height
                            secondDetector.detect(input).forEach { box ->
                                candidates += RectF(box.left * sx, box.top * sy, box.right * sx, box.bottom * sy)
                                    .clampTo(source.width.toFloat(), source.height.toFloat())
                            }
                            successes++
                        } catch (error: Exception) {
                            warnings += "YuNet full-frame pass failed: ${error.message ?: error.javaClass.simpleName}"
                            yuNet = null
                        }
                    }
                    if (successes == 0) failed++
                } finally {
                    if (input !== global) input.recycle()
                }
            } finally {
                if (global !== source) global.recycle()
                completed++
                onProgress(completed, total, "Full-frame scan")
            }

            // Pass 2: overlapping high-resolution crops make distant faces larger in model input.
            val sourceScaleX = source.width.toFloat() / detail.width
            val sourceScaleY = source.height.toFloat() / detail.height
            tileRects.forEachIndexed { index, tileRect ->
                var tileBitmap: Bitmap? = null
                try {
                    val crop = Bitmap.createBitmap(
                        detail,
                        tileRect.left,
                        tileRect.top,
                        tileRect.width(),
                        tileRect.height()
                    )
                    tileBitmap = crop
                    val input = ensureMinimumInput(crop)
                    try {
                        val tileScaleX = crop.width.toFloat() / input.width
                        val tileScaleY = crop.height.toFloat() / input.height
                        var successes = 0

                        try {
                            mlKit.processAwait(input).forEach { face ->
                                val box = face.boundingBox
                                val detailLeft = tileRect.left + box.left * tileScaleX
                                val detailTop = tileRect.top + box.top * tileScaleY
                                val detailRight = tileRect.left + box.right * tileScaleX
                                val detailBottom = tileRect.top + box.bottom * tileScaleY
                                candidates += RectF(
                                    detailLeft * sourceScaleX,
                                    detailTop * sourceScaleY,
                                    detailRight * sourceScaleX,
                                    detailBottom * sourceScaleY
                                ).clampTo(source.width.toFloat(), source.height.toFloat())
                            }
                            successes++
                        } catch (error: Exception) {
                            warnings += "ML Kit detail tile ${index + 1} failed: ${error.message ?: error.javaClass.simpleName}"
                        }

                        val secondDetector = yuNet
                        if (secondDetector != null) {
                            try {
                                secondDetector.detect(input).forEach { box ->
                                    val detailLeft = tileRect.left + box.left * tileScaleX
                                    val detailTop = tileRect.top + box.top * tileScaleY
                                    val detailRight = tileRect.left + box.right * tileScaleX
                                    val detailBottom = tileRect.top + box.bottom * tileScaleY
                                    candidates += RectF(
                                        detailLeft * sourceScaleX,
                                        detailTop * sourceScaleY,
                                        detailRight * sourceScaleX,
                                        detailBottom * sourceScaleY
                                    ).clampTo(source.width.toFloat(), source.height.toFloat())
                                }
                                successes++
                            } catch (error: Exception) {
                                warnings += "YuNet detail tile ${index + 1} failed: ${error.message ?: error.javaClass.simpleName}"
                                yuNet = null
                            }
                        }
                        if (successes == 0) failed++
                    } finally {
                        if (input !== crop) input.recycle()
                    }
                } catch (error: Exception) {
                    failed++
                    warnings += "Detail tile ${index + 1} failed: ${error.message ?: error.javaClass.simpleName}"
                } finally {
                    tileBitmap?.recycle()
                    completed++
                    onProgress(completed, total, "Detail scan ${index + 1}/${tileRects.size}")
                }
            }

            // Pass 3: zoomed micro-tiles. Each 640 px crop is enlarged 2x before
            // YuNet inference, giving distant faces more pixels without stretching
            // the entire photograph. This is YuNet-only to keep the extra pass bounded.
            val microTotal = total
            microRects.forEachIndexed { index, tileRect ->
                var crop: Bitmap? = null
                var enlarged: Bitmap? = null
                try {
                    val cropBitmap = Bitmap.createBitmap(
                        detail,
                        tileRect.left,
                        tileRect.top,
                        tileRect.width(),
                        tileRect.height()
                    )
                    crop = cropBitmap
                    val secondDetector = yuNet
                    if (secondDetector == null) {
                        failed++
                    } else {
                        val upscaled = Bitmap.createScaledBitmap(
                            cropBitmap,
                            cropBitmap.width * MICRO_UPSCALE,
                            cropBitmap.height * MICRO_UPSCALE,
                            true
                        )
                        enlarged = upscaled
                        secondDetector.detect(upscaled).forEach { box ->
                            val detailLeft = tileRect.left + box.left / MICRO_UPSCALE
                            val detailTop = tileRect.top + box.top / MICRO_UPSCALE
                            val detailRight = tileRect.left + box.right / MICRO_UPSCALE
                            val detailBottom = tileRect.top + box.bottom / MICRO_UPSCALE
                            candidates += RectF(
                                detailLeft * sourceScaleX,
                                detailTop * sourceScaleY,
                                detailRight * sourceScaleX,
                                detailBottom * sourceScaleY
                            ).clampTo(source.width.toFloat(), source.height.toFloat())
                        }
                    }
                } catch (error: Exception) {
                    failed++
                    warnings += "YuNet zoom tile ${index + 1} failed: ${error.message ?: error.javaClass.simpleName}"
                    yuNet = null
                } finally {
                    if (enlarged !== crop) enlarged?.recycle()
                    crop?.recycle()
                    completed++
                    onProgress(completed, microTotal, "Small-face zoom ${index + 1}/${microRects.size}")
                }
            }

            val merged = suppressDuplicates(candidates)
            if (failed > 0 || warnings.isNotEmpty()) {
                warnings += "One or more model passes were unavailable. Inspect the entire photo and add manual masks before sharing."
            }
            Result(merged, total, completed, failed, warnings.distinct())
        } finally {
            if (detail !== source) detail.recycle()
            mlKit.close()
        }
    }

    private suspend fun FaceDetector.processAwait(bitmap: Bitmap): List<Face> =
        suspendCancellableCoroutine { continuation ->
            process(InputImage.fromBitmap(bitmap, 0))
                .addOnSuccessListener { faces ->
                    if (continuation.isActive) continuation.resume(faces)
                }
                .addOnFailureListener { error ->
                    if (continuation.isActive) continuation.resumeWithException(error)
                }
        }

    private fun resizeToMax(source: Bitmap, maxEdge: Int): Bitmap {
        val longest = max(source.width, source.height)
        if (longest <= maxEdge) return source
        val scale = maxEdge.toFloat() / longest
        val width = (source.width * scale).toInt().coerceAtLeast(1)
        val height = (source.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, width, height, true)
    }

    private fun ensureMinimumInput(source: Bitmap): Bitmap {
        val minimumSide = min(source.width, source.height)
        if (minimumSide >= MIN_MODEL_SIDE) return source
        val scale = MIN_MODEL_SIDE.toFloat() / minimumSide
        val proposedWidth = (source.width * scale).toInt()
        val proposedHeight = (source.height * scale).toInt()
        if (max(proposedWidth, proposedHeight) > MAX_MODEL_EDGE) return source
        return Bitmap.createScaledBitmap(source, proposedWidth, proposedHeight, true)
    }

    private fun buildTileRects(width: Int, height: Int): List<Rect> {
        val xs = TilePlanner.starts(width, TILE_SIZE, TILE_OVERLAP)
        val ys = TilePlanner.starts(height, TILE_SIZE, TILE_OVERLAP)
        return buildList {
            ys.forEach { top ->
                xs.forEach { left ->
                    add(Rect(left, top, min(width, left + TILE_SIZE), min(height, top + TILE_SIZE)))
                }
            }
        }
    }

    private fun buildMicroTileRects(width: Int, height: Int): List<Rect> {
        val xs = TilePlanner.starts(width, MICRO_TILE_SIZE, MICRO_TILE_OVERLAP)
        val ys = TilePlanner.starts(height, MICRO_TILE_SIZE, MICRO_TILE_OVERLAP)
        return buildList {
            ys.forEach { top ->
                xs.forEach { left ->
                    add(Rect(left, top, min(width, left + MICRO_TILE_SIZE), min(height, top + MICRO_TILE_SIZE)))
                }
            }
        }
    }

    private fun toSourceRect(
        face: Face,
        offsetX: Float,
        offsetY: Float,
        scaleX: Float,
        scaleY: Float,
        sourceWidth: Int,
        sourceHeight: Int
    ): RectF {
        val box = face.boundingBox
        return RectF(
            offsetX + box.left * scaleX,
            offsetY + box.top * scaleY,
            offsetX + box.right * scaleX,
            offsetY + box.bottom * scaleY
        ).clampTo(sourceWidth.toFloat(), sourceHeight.toFloat())
    }

    /** Duplicate boxes are removed only when both overlap and their centers agree. */
    private fun suppressDuplicates(input: List<RectF>): List<RectF> {
        val sorted = input
            .filter { it.width() >= 4f && it.height() >= 4f }
            .sortedByDescending { it.width() * it.height() }
        val kept = ArrayList<RectF>()
        sorted.forEach { candidate ->
            val duplicate = kept.any { existing ->
                val intersection = intersectionArea(existing, candidate)
                val smaller = min(existing.width() * existing.height(), candidate.width() * candidate.height())
                val union = existing.width() * existing.height() + candidate.width() * candidate.height() - intersection
                val containment = if (smaller > 0f) intersection / smaller else 0f
                val iou = if (union > 0f) intersection / union else 0f
                val dx = existing.centerX() - candidate.centerX()
                val dy = existing.centerY() - candidate.centerY()
                val centerDistance = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
                // Be conservative in crowded scenes: a little overlap is not enough
                // to discard a nearby person's face as a duplicate.
                val centerTolerance = max(6f, min(existing.width(), candidate.width()) * 0.28f)
                centerDistance <= centerTolerance && (containment >= 0.72f || iou >= 0.45f)
            }
            if (!duplicate) kept += RectF(candidate)
        }
        return kept
    }

    private fun intersectionArea(a: RectF, b: RectF): Float {
        val width = (min(a.right, b.right) - max(a.left, b.left)).coerceAtLeast(0f)
        val height = (min(a.bottom, b.bottom) - max(a.top, b.top)).coerceAtLeast(0f)
        return width * height
    }

    private fun RectF.clampTo(width: Float, height: Float): RectF = RectF(
        left.coerceIn(0f, width),
        top.coerceIn(0f, height),
        right.coerceIn(0f, width),
        bottom.coerceIn(0f, height)
    )

    private companion object {
        const val GLOBAL_MAX_EDGE = 1920
        const val DETAIL_MAX_EDGE = 3072
        const val TILE_SIZE = 1280
        const val TILE_OVERLAP = 320
        const val MICRO_TILE_SIZE = 640
        const val MICRO_TILE_OVERLAP = 192
        const val MICRO_UPSCALE = 2
        const val MIN_MODEL_SIDE = 480
        const val MAX_MODEL_EDGE = 1600
    }
}
