package io.github.nickhartjes.clatterboard.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import io.github.nickhartjes.clatterboard.audio.FlapSound
import io.github.nickhartjes.clatterboard.board.FlapEngine
import io.github.nickhartjes.clatterboard.board.Ink
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** What the flip clock shows: one text per card, and AM or PM on the first. */
data class FlipTime(val cards: List<String>, val period: String? = null)

/** A few very large cards, each turning over once when its number changes. */
class FlipClockView(context: Context, private val sound: FlapSound) : View(context) {

    private class Card {
        val rect = RectF()
        var text = ""
        var face: Bitmap? = null
        var previous: Bitmap? = null

        /** The bitmap of an earlier number, drawn over for the next one. */
        var spare: Bitmap? = null
        var start = 0L
        var landed = true
    }

    private var cards = emptyList<Card>()
    private var period: String? = null
    private var backdrop: Bitmap? = null
    private var driftX = 0f
    private var driftY = 0f
    private var margin = 0
    private var gap = 0f

    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val matrix3d = Matrix()
    private val from = FloatArray(8)
    private val to = FloatArray(8)

    var style = Style.SLATE
        set(value) {
            if (field == value) return
            field = value
            rebuild()
        }

    fun show(time: FlipTime) {
        val now = System.nanoTime()
        if (time.cards.size != cards.size) {
            cards = time.cards.map { Card() }
            layoutCards()
        }
        val newPeriod = time.period != period
        period = time.period
        cards.forEachIndexed { i, card ->
            if (card.text == time.cards[i] && !(i == 0 && newPeriod)) return@forEachIndexed
            retire(card)
            card.previous = card.face ?: face(card, "", null)
            card.text = time.cards[i]
            card.face = face(card, card.text, if (i == 0) period else null)
            // Seconds, minutes and hours do not drop at exactly the same moment.
            card.start = now + (cards.size - 1 - i) * 70_000_000L
            card.landed = false
        }
        postInvalidateOnAnimation()
    }

    /** Blanks the cards, so the clock flips into view the next time it is shown. */
    fun clear() {
        cards = emptyList()
        period = null
    }

    /** These few huge figures burn in the most, so they get to use most of the free space around them. */
    fun drift(step: Int) {
        driftX = (Drift.x(step) * margin).roundToInt().toFloat()
        driftY = (Drift.y(step) * margin).roundToInt().toFloat()
        invalidate()
    }

    /** Keeps the bitmap of a number that has gone, so that a clock with seconds does not make a new one each time. */
    private fun retire(card: Card) {
        card.previous?.let { card.spare = it }
        card.previous = null
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = rebuild()

    private fun rebuild() {
        layoutCards()
        cards.forEachIndexed { i, card ->
            retire(card)
            val old = card.face
            card.face = face(card, card.text, if (i == 0) period else null)
            card.spare = old
            card.landed = true
            card.start = 0
        }
        invalidate()
    }

    private fun layoutCards() {
        if (width == 0 || cards.isEmpty()) return
        val n = cards.size
        val space = width * 0.022f
        val size = minOf((width * 0.86f - space * (n - 1)) / n, height * 0.76f)
        gap = maxOf(2f, size * 0.008f)
        val left = (width - n * size - (n - 1) * space) / 2
        val top = (height - size) / 2
        cards.forEachIndexed { i, card ->
            card.rect.set(left + i * (size + space), top, left + i * (size + space) + size, top + size)
        }

        margin = (width * 0.028f).toInt()
        val bitmap = Backdrop.create(width, height, style, margin, margin)
        val canvas = Canvas(bitmap)
        canvas.translate(margin.toFloat(), margin.toFloat())
        val radius = size * RADIUS
        for (card in cards) Backdrop.module(canvas, card.rect, radius)
        val pin = Paint(Paint.ANTI_ALIAS_FLAG)
        pin.color = Backdrop.opaque(style.pin)
        for (card in cards) {
            val r = card.rect
            val w = size * 0.012f
            val h = size * 0.045f
            for (x in floatArrayOf(r.left - w, r.right)) {
                canvas.drawRoundRect(x, r.centerY() - h, x + w, r.centerY() + h, w * 0.3f, w * 0.3f, pin)
            }
        }
        backdrop = bitmap
    }

    /** Renders one whole card; the slit is left out when drawing the halves. */
    private fun face(card: Card, text: String, period: String?): Bitmap? {
        val size = card.rect.width().toInt()
        if (size <= 0) return null
        val bitmap = card.spare?.takeIf { it.width == size }?.apply { eraseColor(0) }
            ?: Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        card.spare = null
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val s = size.toFloat()
        val radius = s * RADIUS
        for ((y, colors) in listOf(0f to style.upper, s / 2 to style.lower)) {
            canvas.save()
            canvas.clipRect(0f, y, s, y + s / 2)
            paint.shader = LinearGradient(
                0f,
                y,
                0f,
                y + s / 2,
                Backdrop.opaque(colors.first),
                Backdrop.opaque(colors.second),
                Shader.TileMode.CLAMP,
            )
            canvas.drawRoundRect(0f, 0f, s, s, radius, radius, paint)
            canvas.restore()
        }
        paint.shader = null
        paint.color = (style.shine shl 24) or 0xFFFFFF
        canvas.drawRect(radius, 0f, s - radius, maxOf(1f, s * 0.003f), paint)

        paint.typeface = resources.getFont(style.clockFont)
        paint.color = style.ink(Ink.WHITE)
        paint.textAlign = Paint.Align.CENTER
        // Sized so that figures fill the card, whatever the typeface's own proportions.
        paint.textSize = 100f
        val box = Rect().also { paint.getTextBounds("0", 0, 1, it) }
        paint.textSize = 100f * s * 0.74f / box.height()
        val widest = paint.measureText("00")
        if (widest > s * 0.88f) paint.textScaleX = s * 0.88f / widest
        paint.getTextBounds("0", 0, 1, box)
        canvas.drawText(text, s / 2, s / 2 - box.exactCenterY(), paint)

        if (period != null) {
            paint.textScaleX = 1f
            paint.textSize = s * 0.085f
            paint.textAlign = Paint.Align.LEFT
            canvas.drawText(period, s * 0.055f, if (period == "AM") s * 0.115f else s * 0.945f, paint)
        }
        return bitmap
    }

    override fun onDraw(canvas: Canvas) {
        val now = System.nanoTime()
        canvas.translate(driftX, driftY)
        backdrop?.let { canvas.drawBitmap(it, -margin.toFloat(), -margin.toFloat(), null) }
        var moving = false
        cards.forEachIndexed { i, card ->
            val face = card.face ?: return@forEachIndexed
            val previous = card.previous
            val t = now - card.start
            if (previous == null || t >= FALL_NS + BOUNCE_NS) {
                half(canvas, face, card.rect, upper = true)
                half(canvas, face, card.rect, upper = false)
                retire(card)
                return@forEachIndexed
            }
            moving = true
            if (!card.landed && t >= FALL_NS) {
                card.landed = true
                sound.strike((i + 0.5f) / cards.size, card.start + FALL_NS)
            }
            val angle = when {
                t <= 0 -> 0f
                t < FALL_NS -> FlapEngine.fall(t.toFloat() / FALL_NS)
                else -> FlapEngine.bounce((t - FALL_NS).toFloat() / BOUNCE_NS)
            }
            half(canvas, face, card.rect, upper = true)
            half(canvas, previous, card.rect, upper = false)
            shadows(canvas, card.rect, angle)
            flap(canvas, if (angle < HALF_PI) previous else face, card.rect, angle)
        }
        if (moving) postInvalidateOnAnimation()
    }

    private fun half(canvas: Canvas, face: Bitmap, r: RectF, upper: Boolean) {
        canvas.save()
        if (upper) {
            canvas.clipRect(r.left, r.top, r.right, r.centerY() - gap / 2)
        } else {
            canvas.clipRect(r.left, r.centerY() + gap / 2, r.right, r.bottom)
        }
        canvas.drawBitmap(face, r.left, r.top, bitmapPaint)
        canvas.restore()
    }

    /** The falling flap darkens the number behind it, then the one it is about to cover. */
    private fun shadows(canvas: Canvas, r: RectF, angle: Float) {
        val radius = r.width() * RADIUS
        canvas.save()
        if (angle < HALF_PI) {
            shade.color = (0.5f * (1 - sin(angle)) * 255).toInt() shl 24
            canvas.clipRect(r.left, r.top, r.right, r.centerY() - gap / 2)
        } else {
            shade.color = (0.55f * sin(angle) * 255).toInt() shl 24
            canvas.clipRect(r.left, r.centerY() + gap / 2, r.right, r.bottom)
        }
        canvas.drawRoundRect(r, radius, radius, shade)
        canvas.restore()
    }

    /** Draws a half card turned [angle] around the hinge, in true perspective. */
    private fun flap(canvas: Canvas, face: Bitmap, r: RectF, angle: Float) {
        val size = r.width()
        val half = size / 2 - gap / 2
        val near = DISTANCE / (DISTANCE - 0.5f * sin(angle)) // the free edge swings towards the viewer
        val reach = half * cos(angle) * near
        val spread = size * (near - 1) / 2
        val upper = angle < HALF_PI
        val hinge = if (upper) r.centerY() - gap / 2 else r.centerY() + gap / 2
        val free = hinge - reach
        val srcHinge = if (upper) half else size - half
        val srcFree = if (upper) 0f else size
        corners(from, 0f, size, srcHinge, 0f, size, srcFree)
        corners(to, r.left, r.right, hinge, r.left - spread, r.right + spread, free)
        if (!matrix3d.setPolyToPoly(from, 0, to, 0, 4)) return // exactly edge-on

        canvas.save()
        canvas.concat(matrix3d)
        canvas.clipRect(0f, minOf(srcHinge, srcFree), size, maxOf(srcHinge, srcFree))
        canvas.drawBitmap(face, 0f, 0f, bitmapPaint)
        shade.color = ((if (upper) 0.6f else 0.4f) * sin(angle) * 255).toInt() shl 24
        val radius = size * RADIUS
        canvas.drawRoundRect(0f, 0f, size, size, radius, radius, shade)
        canvas.restore()
    }

    private fun corners(a: FloatArray, l1: Float, r1: Float, y1: Float, l2: Float, r2: Float, y2: Float) {
        a[0] = l1
        a[1] = y1
        a[2] = r1
        a[3] = y1
        a[4] = r2
        a[5] = y2
        a[6] = l2
        a[7] = y2
    }

    private companion object {
        const val RADIUS = 0.055f
        const val DISTANCE = 2.6f // of the viewer, in card heights
        const val FALL_NS = 380_000_000L
        const val BOUNCE_NS = 220_000_000L
        const val HALF_PI = (PI / 2).toFloat()
    }
}
