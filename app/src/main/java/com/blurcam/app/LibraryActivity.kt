package com.blurcam.app

import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LibraryActivity : Activity() {
    private lateinit var grid: GridView
    private lateinit var empty: TextView
    private var photos: List<File> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Ui.BACKGROUND
        window.navigationBarColor = Ui.BACKGROUND
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@LibraryActivity, 14), Ui.dp(this@LibraryActivity, 14), Ui.dp(this@LibraryActivity, 14), Ui.dp(this@LibraryActivity, 8))
            setBackgroundColor(Ui.BACKGROUND)
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(Ui.label(this, "PRIVATE ALBUM", 18f, Ui.TEXT, true), LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(Ui.button(this, "CLOSE") { finish() })
        root.addView(header)
        root.addView(Ui.label(this, "Only BlurCam can browse these app-private files. Nothing is indexed in the public gallery.", 11f, Ui.MUTED).apply {
            setPadding(0, Ui.dp(this@LibraryActivity, 8), 0, Ui.dp(this@LibraryActivity, 12))
        })
        grid = GridView(this).apply {
            numColumns = 3
            verticalSpacing = Ui.dp(this@LibraryActivity, 9)
            horizontalSpacing = Ui.dp(this@LibraryActivity, 9)
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            clipToPadding = false
            setPadding(0, Ui.dp(this@LibraryActivity, 4), 0, Ui.dp(this@LibraryActivity, 12))
        }
        root.addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))
        empty = Ui.label(this, "No protected photos yet. Capture or import an image to get started.", 13f, Ui.MUTED).apply {
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        root.addView(empty, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        val base = Ui.dp(this, 14)
        Ui.applySafeContent(window, root, base, base, base, Ui.dp(this, 8))
    }

    private fun refresh() {
        val folder = File(filesDir, "photos")
        photos = folder.listFiles { file -> file.isFile && file.extension.equals("jpg", true) }
            ?.sortedByDescending { it.lastModified() }.orEmpty()
        empty.visibility = if (photos.isEmpty()) View.VISIBLE else View.GONE
        grid.visibility = if (photos.isEmpty()) View.GONE else View.VISIBLE
        grid.adapter = PhotoAdapter()
    }

    private inner class PhotoAdapter : BaseAdapter() {
        override fun getCount(): Int = photos.size
        override fun getItem(position: Int): File = photos[position]
        override fun getItemId(position: Int): Long = photos[position].lastModified()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val file = getItem(position)
            val item = convertView as? LinearLayout ?: LinearLayout(this@LibraryActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(Ui.dp(this@LibraryActivity, 3), Ui.dp(this@LibraryActivity, 3), Ui.dp(this@LibraryActivity, 3), Ui.dp(this@LibraryActivity, 7))
                background = Ui.rounded(Ui.PANEL, Ui.dp(this@LibraryActivity, 12).toFloat())
            }
            item.removeAllViews()
            val image = ImageView(this@LibraryActivity).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                val options = BitmapFactory.Options().apply { inSampleSize = 8; inPreferredConfig = android.graphics.Bitmap.Config.RGB_565 }
                setImageBitmap(BitmapFactory.decodeFile(file.absolutePath, options))
            }
            item.addView(image, LinearLayout.LayoutParams(-1, Ui.dp(this@LibraryActivity, 108)))
            val date = SimpleDateFormat("MMM d · HH:mm", Locale.getDefault()).format(Date(file.lastModified()))
            item.addView(Ui.label(this@LibraryActivity, date, 9f, Ui.MUTED).apply {
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(this@LibraryActivity, 7), 0, Ui.dp(this@LibraryActivity, 2))
            })
            item.setOnClickListener {
                startActivity(Intent(this@LibraryActivity, PhotoViewerActivity::class.java).putExtra(PhotoViewerActivity.EXTRA_PATH, file.absolutePath))
            }
            return item
        }
    }
}
