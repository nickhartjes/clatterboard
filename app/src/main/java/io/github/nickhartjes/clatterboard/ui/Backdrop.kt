package io.github.nickhartjes.clatterboard.ui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.hypot
import kotlin.random.Random

/** The wall behind the flaps: a soft glow from the middle, and the shadows the modules cast on it. */
object Backdrop {
    /** Larger than the screen by [marginX] and [marginY] on each side, so that [Drift] never exposes an edge. */
    fun create(width: Int, height: Int, style: Style, marginX: Int, marginY: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(width + 2 * marginX, height + 2 * marginY, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint()
        paint.shader = RadialGradient(
            marginX + width / 2f,
            marginY + height * 0.46f,
            hypot(width.toFloat(), height.toFloat()) / 2,
            opaque(style.casing.first),
            opaque(style.casing.second),
            Shader.TileMode.CLAMP,
        )
        canvas.drawPaint(paint)
        // Faint grain hides the steps a TV panel shows in dark gradients.
        val grain = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        val random = Random(7)
        grain.setPixels(
            IntArray(128 * 128) { (random.nextInt(7) shl 24) or if (random.nextBoolean()) 0xFFFFFF else 0 },
            0,
            128,
            0,
            0,
            128,
            128,
        )
        paint.shader = BitmapShader(grain, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        canvas.drawPaint(paint)
        return bitmap
    }

    /** The shadow under one module and the dark gap between its two halves. */
    fun module(canvas: Canvas, rect: RectF, radius: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val size = rect.height()
        paint.color = 0x90000000.toInt()
        paint.maskFilter = BlurMaskFilter(size * 0.05f, BlurMaskFilter.Blur.NORMAL)
        canvas.drawRoundRect(
            rect.left,
            rect.top + size * 0.03f,
            rect.right,
            rect.bottom + size * 0.045f,
            radius,
            radius,
            paint,
        )
        paint.maskFilter = null
        paint.color = 0xFF050506.toInt()
        canvas.drawRoundRect(rect.left + 1, rect.top + 1, rect.right - 1, rect.bottom - 1, radius, radius, paint)
    }

    fun opaque(rgb: Int): Int = (0xFF shl 24) or rgb
}
