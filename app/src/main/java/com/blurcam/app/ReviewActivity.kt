package com.blurcam.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.RectF
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ReviewActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var sourceFile: File? = null
    private var bitmap: Bitmap? = null
    private var editor: MaskEditorView? = null
    private var status: TextView? = null
    private var saveButton: TextView? = null
    private var manualButton: TextView? = null
    private var clearButton: TextView? = null
    private var savedFile: File? = null
    private var saveInProgress = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Ui.BACKGROUND
        window.navigationBarColor = Ui.BACKGROUND

        val path = intent.getStringExtra(EXTRA_IMAGE_PATH)
        if (path.isNullOrBlank()) {
            finish()
            return
        }
        sourceFile = File(path)
        buildReviewUi()
        loadImageAndRegions(intent.getFloatArrayExtra(EXTRA_REGIONS) ?: FloatArray(0))
    }

    private fun buildReviewUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.BACKGROUND)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@ReviewActivity, 18), Ui.dp(this@ReviewActivity, 16), Ui.dp(this@ReviewActivity, 18), Ui.dp(this@ReviewActivity, 12))
        }
        header.addView(Ui.label(this, "REVIEW & PROTECT", 18f, Ui.TEXT, true))
        status = Ui.label(this, "Checking the image…", 12f, Ui.MUTED).apply {
            setPadding(0, Ui.dp(this@ReviewActivity, 7), 0, 0)
        }
        header.addView(status)
        root.addView(header)

        editor = MaskEditorView(this)
        root.addView(editor, LinearLayout.LayoutParams(-1, 0, 1f))
        editor?.onMasksChanged = { blurCount, manualCount, keptCount ->
            if (savedFile == null) {
                if (editor?.isManualMode() != true) manualButton?.text = "ADD MANUAL MASK"
                status?.text = buildString {
                    append("$blurCount faces will be blurred")
                    if (manualCount > 0) append(" · $manualCount manual masks")
                    if (keptCount > 0) append(" · $keptCount kept clear")
                }
            }
        }

        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@ReviewActivity, 14), Ui.dp(this@ReviewActivity, 12), Ui.dp(this@ReviewActivity, 14), Ui.dp(this@ReviewActivity, 16))
            background = Ui.rounded(Ui.PANEL, Ui.dp(this@ReviewActivity, 22).toFloat())
        }
        val hint = Ui.label(this, "All detected faces blur by default. Tap a face only to exempt it. Drag across a missed face to add a manual mask.", 11f, Ui.MUTED)
            .apply { maxLines = 3; setPadding(Ui.dp(this@ReviewActivity, 3), 0, Ui.dp(this@ReviewActivity, 3), Ui.dp(this@ReviewActivity, 10)) }
        footer.addView(hint)
        val tools = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        manualButton = Ui.button(this, "ADD MANUAL MASK") { toggleManualMode() }
        clearButton = Ui.button(this, "CLEAR MANUAL") { editor?.clearManualMasks() }
        tools.addView(manualButton, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(0, 0, Ui.dp(this@ReviewActivity, 8), 0) })
        tools.addView(clearButton, LinearLayout.LayoutParams(0, -2, 1f))
        footer.addView(tools)
        saveButton = Ui.button(this, "SAVE PRIVATE COPY", true) { saveProtectedImage() }
        footer.addView(saveButton, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dp(this@ReviewActivity, 10) })
        root.addView(footer, LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(Ui.dp(this@ReviewActivity, 10), Ui.dp(this@ReviewActivity, 8), Ui.dp(this@ReviewActivity, 10), Ui.dp(this@ReviewActivity, 8))
        })
        setContentView(root)
        Ui.applySafeContent(window, root)
    }

    private fun loadImageAndRegions(flat: FloatArray) {
        val file = sourceFile ?: return
        scope.launch {
            try {
                val decoded = withContext(Dispatchers.IO) { ImageCodec.decodeUpright(file) }
                bitmap = decoded
                val faces = ArrayList<RectF>()
                var index = 0
                while (index + 3 < flat.size) {
                    val rect = RectF(flat[index], flat[index + 1], flat[index + 2], flat[index + 3])
                    if (rect.width() > 0f && rect.height() > 0f) faces += rect
                    index += 4
                }
                editor?.setContent(decoded, faces)

                val total = intent.getIntExtra(EXTRA_TOTAL_PASSES, 0)
                val completed = intent.getIntExtra(EXTRA_COMPLETED_PASSES, 0)
                val failed = intent.getIntExtra(EXTRA_FAILED_PASSES, 0)
                val warnings = intent.getStringArrayListExtra(EXTRA_WARNINGS).orEmpty()
                status?.text = when {
                    failed > 0 || warnings.isNotEmpty() -> "${faces.size} faces detected · $completed/$total scan passes completed. Review carefully; at least one detector/pass reported a warning."
                    faces.isEmpty() -> "No faces detected automatically. Inspect the image and add manual masks where needed."
                    else -> "${faces.size} faces detected by two on-device engines across $completed scan passes. All are selected for blur."
                }
                if (warnings.isNotEmpty()) {
                    Toast.makeText(this@ReviewActivity, warnings.first(), Toast.LENGTH_LONG).show()
                }
            } catch (error: Exception) {
                status?.text = "Image preview failed: ${error.message ?: "unknown error"}"
                saveButton?.isEnabled = false
            }
        }
    }

    private fun toggleManualMode() {
        val view = editor ?: return
        val enabled = !view.isManualMode()
        view.setManualMode(enabled)
        manualButton?.text = if (enabled) "DRAW ON PHOTO…" else "ADD MANUAL MASK"
        status?.text = if (enabled) "Drag over any missed face or sensitive area. One mask will be added." else "Manual mask mode closed."
    }

    private fun saveProtectedImage() {
        if (saveInProgress || savedFile != null) return
        val source = bitmap ?: return
        val masks = editor?.getBlurRegions().orEmpty()
        if (masks.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("No blur regions selected")
                .setMessage("No faces were detected or all detected faces were exempted. Save this image without changes anyway?")
                .setNegativeButton("Review again", null)
                .setPositiveButton("Save unmodified") { _, _ -> performSave(source, masks) }
                .show()
            return
        }
        performSave(source, masks)
    }

    private fun performSave(source: Bitmap, masks: List<RectF>) {
        saveInProgress = true
        saveButton?.isEnabled = false
        saveButton?.text = "APPLYING BLUR…"
        manualButton?.isEnabled = false
        clearButton?.isEnabled = false
        status?.text = "Applying masks and re-encoding without source metadata…"

        scope.launch {
            var redacted: Bitmap? = null
            try {
                val file = withContext(Dispatchers.IO) {
                    redacted = if (masks.isEmpty()) source.copy(Bitmap.Config.ARGB_8888, false)
                    else BlurProcessor.apply(source, masks)
                    val folder = File(filesDir, "photos").apply { mkdirs() }
                    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                    val name = "BlurCam-$stamp-${java.util.UUID.randomUUID().toString().take(8)}.jpg"
                    File(folder, name).also { ImageCodec.writeCleanJpeg(redacted!!, it, 96) }
                }
                source.recycle()
                bitmap = redacted
                editor?.setContent(redacted!!, emptyList())
                sourceFile?.delete()
                savedFile = file
                saveInProgress = false
                status?.text = "Protected copy saved privately. Original temporary capture discarded."
                saveButton?.text = "SHARE PROTECTED COPY"
                saveButton?.isEnabled = true
                saveButton?.setOnClickListener { shareSavedFile() }
                manualButton?.text = "DONE"
                manualButton?.isEnabled = true
                manualButton?.setOnClickListener { finish() }
                clearButton?.text = "OPEN ALBUM"
                clearButton?.isEnabled = true
                clearButton?.setOnClickListener { startActivity(Intent(this@ReviewActivity, LibraryActivity::class.java)) }
            } catch (error: Exception) {
                redacted?.takeIf { it !== source }?.recycle()
                saveInProgress = false
                saveButton?.isEnabled = true
                saveButton?.text = "TRY SAVE AGAIN"
                manualButton?.isEnabled = true
                clearButton?.isEnabled = true
                status?.text = "Save failed: ${error.message ?: "unknown error"}"
            }
        }
    }

    private fun shareSavedFile() {
        val file = savedFile ?: return
        try {
            val uri: Uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(share, "Share protected photo"))
        } catch (error: Exception) {
            Toast.makeText(this, "Could not share: ${error.message}", Toast.LENGTH_LONG).show()
        }
    }

    override fun onBackPressed() {
        if (savedFile == null) sourceFile?.delete()
        super.onBackPressed()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_IMAGE_PATH = "image_path"
        const val EXTRA_REGIONS = "regions"
        const val EXTRA_TOTAL_PASSES = "total_passes"
        const val EXTRA_COMPLETED_PASSES = "completed_passes"
        const val EXTRA_FAILED_PASSES = "failed_passes"
        const val EXTRA_WARNINGS = "warnings"
    }
}
