package com.blurcam.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

class PhotoViewerActivity : Activity() {
    private var photo: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Ui.BACKGROUND
        window.navigationBarColor = Ui.BACKGROUND
        photo = intent.getStringExtra(EXTRA_PATH)?.let(::File)
        if (photo?.exists() != true) {
            finish()
            return
        }
        buildUi()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.BACKGROUND)
            setPadding(Ui.dp(this@PhotoViewerActivity, 12), Ui.dp(this@PhotoViewerActivity, 12), Ui.dp(this@PhotoViewerActivity, 12), Ui.dp(this@PhotoViewerActivity, 12))
        }
        root.addView(Ui.label(this, "PROTECTED PHOTO", 15f, Ui.TEXT, true).apply {
            setPadding(Ui.dp(this@PhotoViewerActivity, 4), Ui.dp(this@PhotoViewerActivity, 4), 0, Ui.dp(this@PhotoViewerActivity, 12))
        })
        val image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            val options = BitmapFactory.Options().apply { inSampleSize = 2; inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888 }
            setImageBitmap(BitmapFactory.decodeFile(photo!!.absolutePath, options))
            background = Ui.rounded(0xFF030506.toInt(), Ui.dp(this@PhotoViewerActivity, 12).toFloat())
        }
        root.addView(image, LinearLayout.LayoutParams(-1, 0, 1f))
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        actions.addView(Ui.button(this, "SHARE") { share() }, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(0, Ui.dp(this@PhotoViewerActivity, 12), Ui.dp(this@PhotoViewerActivity, 6), 0) })
        actions.addView(Ui.button(this, "DELETE") { confirmDelete() }, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(Ui.dp(this@PhotoViewerActivity, 6), Ui.dp(this@PhotoViewerActivity, 12), 0, 0) })
        root.addView(actions)
        setContentView(root)
        val base = Ui.dp(this, 12)
        Ui.applySafeContent(window, root, base, base, base, base)
    }

    private fun share() {
        val file = photo ?: return
        try {
            val uri: Uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Share protected photo"))
        } catch (error: Exception) {
            Toast.makeText(this, "Share failed: ${error.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun confirmDelete() {
        AlertDialog.Builder(this)
            .setTitle("Delete protected photo?")
            .setMessage("This permanently removes the private copy stored by BlurCam.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                photo?.delete()
                finish()
            }
            .show()
    }

    companion object {
        const val EXTRA_PATH = "photo_path"
    }
}
