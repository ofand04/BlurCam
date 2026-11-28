package com.blurcam.app

import android.Manifest
import androidx.activity.ComponentActivity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.Surface
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class MainActivity : ComponentActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var previewView: PreviewView? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var lensFacing = CameraSelector.LENS_FACING_BACK
    private var torchEnabled = false
    private var shutterButton: TextView? = null
    private var statusLabel: TextView? = null
    private var flashButton: TextView? = null
    private var albumButton: TextView? = null
    private var importButton: TextView? = null
    private var flipButton: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Ui.BACKGROUND
        window.navigationBarColor = Ui.BACKGROUND
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        cleanupOldPendingFiles()
        buildCameraUi()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            initializeCameraProvider()
        } else {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), REQUEST_CAMERA)
        }
    }

    private fun buildCameraUi() {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val preview = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.PERFORMANCE
        }
        previewView = preview
        root.addView(preview, FrameLayout.LayoutParams(-1, -1))

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 18), Ui.dp(this@MainActivity, 12))
            background = Ui.rounded(0xC9080B0E.toInt(), Ui.dp(this@MainActivity, 20).toFloat())
        }
        val topRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; orientation = LinearLayout.HORIZONTAL }
        val brand = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; weightSum = 1f }
        brand.addView(Ui.label(this, "BLURCAM", 19f, Ui.TEXT, true))
        brand.addView(Ui.label(this, "ON-DEVICE PRIVACY CAMERA", 9f, Ui.ACCENT, true).apply { letterSpacing = 1.2f })
        topRow.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        flashButton = Ui.button(this, "FLASH OFF") { toggleFlash() }
        topRow.addView(flashButton)
        top.addView(topRow)
        statusLabel = Ui.label(this, "Faces are detected after capture. All detected faces blur by default.", 11f, 0xFFE0E7EA.toInt())
            .apply { setPadding(0, Ui.dp(this@MainActivity, 12), 0, 0); maxLines = 2 }
        top.addView(statusLabel)
        root.addView(top, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply {
            setMargins(Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 12), 0)
        })

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 16), Ui.dp(this@MainActivity, 22))
            background = Ui.rounded(0xD9080B0E.toInt(), Ui.dp(this@MainActivity, 24).toFloat())
        }
        val album = Ui.button(this, "ALBUM") { startActivity(Intent(this, LibraryActivity::class.java)) }
        albumButton = album
        bottom.addView(album, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(0, 0, Ui.dp(this@MainActivity, 10), 0) })

        shutterButton = TextView(this).apply {
            text = ""
            gravity = Gravity.CENTER
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(Color.WHITE)
                setStroke(Ui.dp(this@MainActivity, 5), Ui.ACCENT)
            }
            isClickable = true
            isFocusable = true
            contentDescription = "Take privacy-protected photo"
            setOnClickListener { takePhoto() }
        }
        bottom.addView(shutterButton, LinearLayout.LayoutParams(Ui.dp(this, 74), Ui.dp(this, 74)).apply {
            setMargins(Ui.dp(this@MainActivity, 10), 0, Ui.dp(this@MainActivity, 10), 0)
        })

        val import = Ui.button(this, "IMPORT") { openImagePicker() }
        importButton = import
        bottom.addView(import, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(Ui.dp(this@MainActivity, 10), 0, 0, 0) })
        val bottomParams = FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
            setMargins(Ui.dp(this@MainActivity, 12), 0, Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 10))
        }
        root.addView(bottom, bottomParams)

        val flip = Ui.button(this, "FLIP CAMERA") { switchCamera() }
        flipButton = flip
        val flipParams = FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = Ui.dp(this@MainActivity, 124)
        }
        root.addView(flip, flipParams)

        val topParams = top.layoutParams as FrameLayout.LayoutParams
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val safe = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            topParams.leftMargin = Ui.dp(this@MainActivity, 12) + safe.left
            topParams.topMargin = Ui.dp(this@MainActivity, 12) + safe.top
            topParams.rightMargin = Ui.dp(this@MainActivity, 12) + safe.right
            top.layoutParams = topParams
            bottomParams.leftMargin = Ui.dp(this@MainActivity, 12) + safe.left
            bottomParams.rightMargin = Ui.dp(this@MainActivity, 12) + safe.right
            bottomParams.bottomMargin = Ui.dp(this@MainActivity, 10) + safe.bottom
            bottom.layoutParams = bottomParams
            flipParams.bottomMargin = Ui.dp(this@MainActivity, 124) + safe.bottom
            flip.layoutParams = flipParams
            insets
        }
        setContentView(root)
        ViewCompat.requestApplyInsets(root)
    }

    private fun initializeCameraProvider() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                cameraProvider = future.get()
                bindCamera()
            } catch (error: Exception) {
                showError("Camera unavailable", error.message ?: "The camera could not be started.")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bindCamera() {
        val provider = cameraProvider ?: return
        val preview = Preview.Builder().build().also {
            it.setSurfaceProvider(previewView?.surfaceProvider)
        }
        val capture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .setJpegQuality(100)
            .setTargetRotation(previewView?.display?.rotation ?: Surface.ROTATION_0)
            .build()
        val selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
        try {
            provider.unbindAll()
            camera = provider.bindToLifecycle(this, selector, preview, capture)
            imageCapture = capture
            camera?.cameraControl?.enableTorch(torchEnabled && lensFacing == CameraSelector.LENS_FACING_BACK)
        } catch (error: Exception) {
            showError("Camera unavailable", "This camera lens could not be opened: ${error.message ?: "unknown error"}")
        }
    }

    private fun takePhoto() {
        val capture = imageCapture ?: run {
            showError("Camera not ready", "Wait for the camera preview to start.")
            return
        }
        setBusy(true, "CAPTURING ORIGINAL LOCALLY…")
        val file = File(cacheDir, "capture-${UUID.randomUUID()}.jpg")
        val options = ImageCapture.OutputFileOptions.Builder(file).build()
        capture.takePicture(options, ContextCompat.getMainExecutor(this), object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                scanFile(file)
            }
            override fun onError(exception: ImageCaptureException) {
                file.delete()
                setBusy(false, "Capture failed. Try again.")
                showError("Photo not captured", exception.message ?: "Camera capture failed.")
            }
        })
    }

    private fun openImagePicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
        }
        startActivityForResult(intent, REQUEST_IMPORT)
    }

    @Deprecated("Using the platform document picker keeps permissions scoped to the selected file.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_IMPORT && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            setBusy(true, "IMPORTING PRIVATELY…")
            scope.launch {
                try {
                    val file = withContext(Dispatchers.IO) { ImageCodec.copyUriToPrivateCache(this@MainActivity, uri) }
                    scanFile(file)
                } catch (error: Exception) {
                    setBusy(false, "Import failed.")
                    showError("Could not import image", error.message ?: "The selected file could not be read.")
                }
            }
        }
    }

    private fun scanFile(file: File) {
        scope.launch {
            try {
                setBusy(true, "SCANNING FULL IMAGE + OVERLAPPING DETAIL TILES…")
                val bitmap = withContext(Dispatchers.IO) { ImageCodec.decodeUpright(file) }
                val result = try {
                    FaceScanEngine(this@MainActivity).scan(bitmap) { completed, total, label ->
                        runOnUiThread {
                            statusLabel?.text = "ANALYSING $completed/$total · $label"
                        }
                    }
                } finally {
                    bitmap.recycle()
                }
                val flat = FloatArray(result.faces.size * 4)
                result.faces.forEachIndexed { index, rect ->
                    flat[index * 4] = rect.left
                    flat[index * 4 + 1] = rect.top
                    flat[index * 4 + 2] = rect.right
                    flat[index * 4 + 3] = rect.bottom
                }
                val intent = Intent(this@MainActivity, ReviewActivity::class.java).apply {
                    putExtra(ReviewActivity.EXTRA_IMAGE_PATH, file.absolutePath)
                    putExtra(ReviewActivity.EXTRA_REGIONS, flat)
                    putExtra(ReviewActivity.EXTRA_TOTAL_PASSES, result.totalPasses)
                    putExtra(ReviewActivity.EXTRA_COMPLETED_PASSES, result.completedPasses)
                    putExtra(ReviewActivity.EXTRA_FAILED_PASSES, result.failedPasses)
                    putStringArrayListExtra(ReviewActivity.EXTRA_WARNINGS, ArrayList(result.warnings))
                }
                setBusy(false, "REVIEW DETECTED FACES BEFORE SAVING")
                startActivity(intent)
            } catch (error: Exception) {
                file.delete()
                setBusy(false, "Scan failed. Try another image.")
                showError("Could not analyse image", error.message ?: "Image processing failed.")
            }
        }
    }

    private fun toggleFlash() {
        torchEnabled = !torchEnabled
        camera?.cameraControl?.enableTorch(torchEnabled && lensFacing == CameraSelector.LENS_FACING_BACK)
        flashButton?.text = if (torchEnabled) "FLASH ON" else "FLASH OFF"
    }

    private fun switchCamera() {
        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
            CameraSelector.LENS_FACING_FRONT
        } else {
            CameraSelector.LENS_FACING_BACK
        }
        if (lensFacing == CameraSelector.LENS_FACING_FRONT && torchEnabled) {
            torchEnabled = false
            flashButton?.text = "FLASH OFF"
        }
        bindCamera()
    }

    private fun setBusy(busy: Boolean, message: String) {
        shutterButton?.isEnabled = !busy
        shutterButton?.alpha = if (busy) 0.45f else 1f
        listOf(flashButton, albumButton, importButton, flipButton).forEach { control ->
            control?.isEnabled = !busy
            control?.alpha = if (busy) 0.45f else 1f
        }
        statusLabel?.text = message
    }

    private fun showError(title: String, message: String) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun cleanupOldPendingFiles() {
        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        cacheDir.listFiles()?.filter { (it.name.startsWith("capture-") || it.name.startsWith("import-")) && it.lastModified() < cutoff }
            ?.forEach { it.delete() }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_CAMERA) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                initializeCameraProvider()
            } else {
                showError("Camera permission required", "Allow camera access to take photos. You can still import an image and blur it locally.")
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val REQUEST_CAMERA = 41
        const val REQUEST_IMPORT = 42
    }
}
