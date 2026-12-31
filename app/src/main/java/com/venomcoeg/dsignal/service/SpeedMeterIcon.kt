package com.venomcoeg.dsignal.service

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Icon

/**
 * Renders the compact download speed (e.g. "1.2M") into a small monochrome bitmap so it can be
 * used as a notification small icon. Android tints small bitmap icons with the status bar color
 * and only keeps their alpha, which is why the glyph is painted pure white on a transparent
 * canvas - the result sits right next to the clock.
 */
object SpeedMeterIcon {

    fun build(context: Context, text: String): Icon = Icon.createWithBitmap(render(context, text))

    private fun render(context: Context, text: String): Bitmap {
        val metrics = context.resources.displayMetrics
        val height = statusBarHeightPx(context)
            .coerceIn((14 * metrics.density).toInt(), (48 * metrics.density).toInt())

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = height * 0.76f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.LEFT
            isSubpixelText = true
            isDither = true
        }

        val horizontalPadding = height * 0.18f
        val width = (paint.measureText(text) + horizontalPadding * 2f)
            .toInt()
            .coerceAtLeast(height)

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.TRANSPARENT)

        val canvas = Canvas(bitmap)
        val bounds = android.graphics.Rect()
        paint.getTextBounds(text, 0, text.length, bounds)
        val baselineY = (height - bounds.height()) / 2f - bounds.top
        canvas.drawText(text, horizontalPadding, baselineY, paint)
        return bitmap
    }

    /** Framework status bar height; falls back to the classic 24dp icon box. */
    private fun statusBarHeightPx(context: Context): Int {
        val id = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        if (id != 0) {
            val value = context.resources.getDimensionPixelSize(id)
            if (value > 0) return value
        }
        return (24 * context.resources.displayMetrics.density).toInt()
    }
}
