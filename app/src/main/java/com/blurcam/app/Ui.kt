package com.blurcam.app

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.Window
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

object Ui {
    const val BACKGROUND = 0xFF080B0E.toInt()
    const val PANEL = 0xFF11181D.toInt()
    const val MUTED = 0xFF9AA9B1.toInt()
    const val TEXT = 0xFFF4F7F8.toInt()
    const val ACCENT = 0xFF7CF0C2.toInt()
    const val DANGER = 0xFFFF7373.toInt()
    const val BLUE = 0xFF79C8FF.toInt()

    fun label(
        context: Context,
        value: String,
        size: Float = 14f,
        color: Int = TEXT,
        bold: Boolean = false
    ): TextView = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif", Typeface.BOLD)
        gravity = Gravity.CENTER_VERTICAL
        includeFontPadding = false
    }

    fun button(
        context: Context,
        value: String,
        primary: Boolean = false,
        onClick: () -> Unit
    ): TextView = label(context, value, 13f, if (primary) BACKGROUND else TEXT, true).apply {
        gravity = Gravity.CENTER
        setPadding(dp(context, 16), dp(context, 13), dp(context, 16), dp(context, 13))
        background = rounded(
            if (primary) ACCENT else PANEL,
            dp(context, 18).toFloat(),
            if (primary) ACCENT else 0xFF29343B.toInt()
        )
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }

    fun rounded(color: Int, radius: Float, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius
            stroke?.let { setStroke(1, it) }
        }

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density + 0.5f).toInt()

    /** Applies Android 15+ edge-to-edge system-bar insets without hiding controls. */
    fun applySafeContent(
        window: Window,
        content: View,
        baseLeft: Int = 0,
        baseTop: Int = 0,
        baseRight: Int = 0,
        baseBottom: Int = 0
    ) {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        ViewCompat.setOnApplyWindowInsetsListener(content) { view, insets ->
            val safe = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(
                baseLeft + safe.left,
                baseTop + safe.top,
                baseRight + safe.right,
                baseBottom + safe.bottom
            )
            insets
        }
        ViewCompat.requestApplyInsets(content)
    }

    fun panel(context: Context, child: View, padding: Int = 12) {
        child.setPadding(dp(context, padding), dp(context, padding), dp(context, padding), dp(context, padding))
        child.background = rounded(0xD910171C.toInt(), dp(context, 18).toFloat(), 0x553C4A52)
    }
}
