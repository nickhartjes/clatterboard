package io.github.nickhartjes.clatterboard.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.View
import io.github.nickhartjes.clatterboard.audio.FlapSound
import io.github.nickhartjes.clatterboard.board.Block
import io.github.nickhartjes.clatterboard.board.Board
import io.github.nickhartjes.clatterboard.board.Drum
import io.github.nickhartjes.clatterboard.board.FlapEngine
import io.github.nickhartjes.clatterboard.board.FlapSpeed
import io.github.nickhartjes.clatterboard.board.Ink
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** Draws the board. Redraws only while something moves. */
class BoardView(context: Context, private val sound: FlapSound) : View(context) {
    private val cols = Board.COLS
    private val rows = Board.ROWS
    private val engine = FlapEngine(cols, rows)

    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val shade = Paint()
    private val edge = Paint()

    private var typeface: Typeface? = null
    private var atlas: Bitmap? = null
    private var casing: Bitmap? = null
    private var atlasCols = 1
    private var flapW = 0
    private var half = 0 // height of one half flap
    private var gap = 0 // slit between the halves
    private var pitchX = 0f
    private var pitchY = 0f
    private var originX = 0f
    private var originY = 0f

    private var lastFrame = System.nanoTime()
    private var driftX = 0f
    private var driftY = 0f
    private var marginX = 0
    private var marginY = 0
    private var pending: Board? = null
    private var nextStickAt = System.nanoTime() + Random.nextLong(STICK_MIN / 3, STICK_MIN)

    /** Very rarely, lets one letter hesitate just before it is right. */
    var stickyFlap = true

    private val src = Rect()
    private val dst = RectF()

    var speed: FlapSpeed
        get() = engine.speed
        set(value) {
            engine.speed = value
        }

    var style = Style.SLATE
        set(value) {
            if (field == value) return
            field = value
            if (atlas != null) {
                buildAtlas()
                buildCasing()
                invalidate()
            }
        }

    fun show(board: Board) {
        if (atlas == null) {
            pending = board
            return
        }
        val now = System.nanoTime()
        engine.show(board, now)
        if (stickyFlap && now > nextStickAt &&
            engine.stickOne(now)
        ) {
            nextStickAt = now + Random.nextLong(STICK_MIN, STICK_MAX)
        }
        postInvalidateOnAnimation()
    }

    /** The whole board turns over, whatever was on it. */
    fun sweep(board: Board, outwards: Boolean = false) {
        if (atlas == null) {
            pending = board
            return
        }
        engine.sweep(board, System.nanoTime(), outwards)
        postInvalidateOnAnimation()
    }

    /** Turns to [board] at once and returns when its first flaps land. */
    fun strike(board: Board): Long {
        val now = System.nanoTime()
        engine.show(board, now, prompt = true)
        postInvalidateOnAnimation()
        return now + FlapEngine.FALL_NS
    }

    /** Turns to [board] fast, all landing together; returns when. */
    fun snap(board: Board): Long {
        val now = System.nanoTime()
        engine.snap(board, now)
        postInvalidateOnAnimation()
        return now + FlapEngine.SNAP_NS
    }

    /** Turns the modules to [board], each after its own delay. */
    fun launch(board: Board, delaysMs: LongArray, periodMs: Long) {
        engine.launch(
            board,
            System.nanoTime(),
            LongArray(delaysMs.size) { delaysMs[it] * 1_000_000 },
            periodMs * 1_000_000,
        )
        postInvalidateOnAnimation()
    }

    fun drift(step: Int) {
        // Whole pixels, so that the flaps stay sharp.
        driftX = (Drift.x(step) * marginX).roundToInt().toFloat()
        driftY = (Drift.y(step) * marginY).roundToInt().toFloat()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w == 0 || h == 0) return
        pitchX = floor(minOf(w * 0.965f / cols, h * 0.93f / rows / 1.66f))
        pitchY = floor(pitchX * 1.66f)
        flapW = (pitchX * 0.92f).toInt()
        gap = maxOf(1, (pitchY * 0.014f).toInt())
        half = ((pitchY * 0.945f - gap) / 2).toInt()
        originX = floor((w - pitchX * cols + (pitchX - flapW)) / 2)
        originY = floor((h - pitchY * rows + (pitchY - 2 * half - gap)) / 2)
        marginX = (w * 0.006f).toInt()
        marginY = (h * 0.012f).toInt()
        driftX = 0f
        driftY = 0f
        edge.strokeWidth = maxOf(1f, pitchY * 0.012f)
        buildAtlas()
        buildCasing()
        pending?.let {
            pending = null
            show(it)
        }
    }

    override fun onDraw(canvas: Canvas) {
        val atlas = atlas ?: return
        val now = System.nanoTime()
        engine.forEachLanding(lastFrame, now) { cell, time, last -> sound.land(cell, time, last) }
        lastFrame = now

        canvas.translate(driftX, driftY)
        casing?.let { canvas.drawBitmap(it, -marginX.toFloat(), -marginY.toFloat(), null) }

        var moving = false
        for (cell in 0 until engine.size) {
            val x = originX + (cell % cols) * pitchX
            val y = originY + (cell / cols) * pitchY
            if (engine.isMoving(cell, now)) {
                moving = true
                drawMoving(canvas, atlas, cell, x, y, now)
            } else {
                val step = engine.released(cell, now)
                val face = engine.faceAt(cell, step)
                val ink = engine.inkAt(cell, step)
                drawUpper(canvas, atlas, face, ink, x, y)
                drawLower(canvas, atlas, face, ink, x, y)
            }
        }
        if (moving) postInvalidateOnAnimation()
    }

    private fun drawUpper(canvas: Canvas, atlas: Bitmap, face: Int, ink: Ink, x: Float, y: Float) {
        source(face, ink, upper = true)
        dst.set(x, y, x + flapW, y + half)
        canvas.drawBitmap(atlas, src, dst, bitmapPaint)
    }

    private fun drawLower(canvas: Canvas, atlas: Bitmap, face: Int, ink: Ink, x: Float, y: Float) {
        source(face, ink, upper = false)
        dst.set(x, y + half + gap, x + flapW, y + 2 * half + gap)
        canvas.drawBitmap(atlas, src, dst, bitmapPaint)
    }

    private fun drawMoving(canvas: Canvas, atlas: Bitmap, cell: Int, x: Float, y: Float, now: Long) {
        val released = engine.released(cell, now)
        // The final flap stays "in the air" until its bounce has died out.
        var landed = engine.landed(cell, now)
        if (landed == released && landed > 0 && engine.isLast(cell, landed - 1)) landed--

        // Behind everything: the next face up top, the last fallen face below.
        drawUpper(canvas, atlas, engine.faceAt(cell, released), engine.inkAt(cell, released), x, y)
        drawLower(canvas, atlas, engine.faceAt(cell, landed), engine.inkAt(cell, landed), x, y)

        val hinge = y + half + gap / 2f

        // Flaps still in the upper half: the most recently released one is furthest back.
        for (flap in released - 1 downTo landed) {
            val angle = engine.angle(cell, flap, now)
            if (angle >= HALF_PI) continue
            val h = cos(angle) * half
            // The space opened up behind a leaning flap is in shadow.
            shade.color = alpha(0.45f * (1 - sin(angle)))
            canvas.drawRect(x, y, x + flapW, hinge - h, shade)
            val bulge = sin(angle) * flapW * PERSPECTIVE
            source(engine.faceAt(cell, flap), engine.inkAt(cell, flap), upper = true)
            dst.set(x - bulge, hinge - h, x + flapW + bulge, hinge)
            canvas.drawBitmap(atlas, src, dst, bitmapPaint)
            // Leaning forward turns the face away from the ceiling lights.
            shade.color = alpha(0.62f * sin(angle))
            canvas.drawRect(dst, shade)
            flapEdge(canvas, x - bulge, x + flapW + bulge, hinge - h, angle)
        }

        // Flaps in the lower half: later ones come down on top of earlier ones.
        for (flap in landed until released) {
            val angle = engine.angle(cell, flap, now)
            if (angle < HALF_PI) continue
            val h = -cos(angle) * half
            // Shadow cast on whatever lies below, tightening as the flap comes down.
            shade.color = alpha(0.5f * sin(angle))
            canvas.drawRect(x, hinge, x + flapW, minOf(hinge + h + half * 0.35f * sin(angle), hinge + half), shade)
            val bulge = sin(angle) * flapW * PERSPECTIVE
            source(engine.faceAt(cell, flap + 1), engine.inkAt(cell, flap + 1), upper = false)
            dst.set(x - bulge, hinge, x + flapW + bulge, hinge + h)
            canvas.drawBitmap(atlas, src, dst, bitmapPaint)
            shade.color = alpha(0.35f * sin(angle))
            canvas.drawRect(dst, shade)
            flapEdge(canvas, x - bulge, x + flapW + bulge, hinge + h, angle)
        }
    }

    /** The thickness of the plastic catches the light when a flap is seen edge-on. */
    private fun flapEdge(canvas: Canvas, x0: Float, x1: Float, y: Float, angle: Float) {
        val a = (sin(angle) * 150).toInt().coerceIn(0, 255)
        edge.color = (a shl 24) or 0x8E8B84
        canvas.drawLine(x0, y, x1, y, edge)
    }

    private fun alpha(a: Float): Int = (a.coerceIn(0f, 1f) * 255).toInt() shl 24

    private fun source(face: Int, ink: Ink, upper: Boolean) {
        val index = ink.ordinal * Drum.SIZE + face
        val left = index % atlasCols * (flapW + PAD)
        val top = index / atlasCols * (2 * half + 2 * PAD) + if (upper) 0 else half + PAD
        src.set(left, top, left + flapW, top + half)
    }

    /** Pre-renders both halves of every face, in every ink. */
    private fun buildAtlas() {
        atlasCols = 4096 / (flapW + PAD)
        val count = Drum.SIZE * Ink.entries.size
        val atlasRows = (count + atlasCols - 1) / atlasCols
        val bitmap = Bitmap.createBitmap(
            atlasCols * (flapW + PAD),
            atlasRows * (2 * half + 2 * PAD),
            Bitmap.Config.ARGB_8888,
        )
        val canvas = Canvas(bitmap)
        typeface = resources.getFont(style.font)
        for (ink in Ink.entries) {
            for (face in 0 until Drum.SIZE) {
                for (upper in booleanArrayOf(true, false)) {
                    source(face, ink, upper)
                    canvas.save()
                    canvas.clipRect(src)
                    canvas.translate(src.left.toFloat(), src.top.toFloat() - if (upper) 0 else half)
                    drawFace(canvas, face, ink, upper)
                    canvas.restore()
                }
            }
        }
        atlas = bitmap
    }

    /** Draws a whole face (both halves, no slit); the caller clips to one half. */
    private fun drawFace(canvas: Canvas, face: Int, ink: Ink, upper: Boolean) {
        val w = flapW.toFloat()
        val h = 2f * half
        val block = Block.entries.getOrNull(face - Drum.FIRST_BLOCK)
        val radius = w * style.corner
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        val (light, dark) = when {
            block != null -> style.block(block).let { tint(it, 1.06f) to tint(it, 0.86f) }
            upper -> rgb(style.upper.first) to rgb(style.upper.second)
            else -> rgb(style.lower.first) to rgb(style.lower.second)
        }
        val y0 = if (upper) 0f else half.toFloat()
        paint.shader = LinearGradient(0f, y0, 0f, y0 + half, light, dark, Shader.TileMode.CLAMP)
        canvas.drawRoundRect(0f, 0f, w, h, radius, radius, paint)
        paint.shader = null

        if (block == null && face != Drum.BLANK) {
            paint.color = style.ink(ink)
            when (val c = Drum.CHARS[face]) {
                Drum.UP, Drum.DOWN -> drawArrow(canvas, paint, w, h, c == Drum.UP)

                else -> {
                    paint.typeface = typeface
                    paint.textSize = h * 0.8f
                    paint.textAlign = Paint.Align.CENTER
                    val s = c.toString()
                    val max = w * 0.86f
                    val measured = paint.measureText(s)
                    if (measured > max) paint.textScaleX = max / measured
                    val caps = Rect().also { paint.getTextBounds("H", 0, 1, it) }
                    canvas.drawText(s, w / 2, h / 2 + caps.height() / 2f, paint)
                }
            }
        }

        // Light catching the top edge, and the darker lip along the slit.
        paint.color = ((if (block != null) 0x40 else style.shine) shl 24) or 0xFFFFFF
        canvas.drawRect(radius, y0, w - radius, y0 + maxOf(1f, h * 0.008f), paint)
        paint.color = 0x55000000
        if (upper) canvas.drawRect(0f, half - maxOf(1f, h * 0.01f), w, half.toFloat(), paint)
    }

    private fun drawArrow(canvas: Canvas, paint: Paint, w: Float, h: Float, up: Boolean) {
        val r = w * 0.32f
        val s = if (up) -1 else 1
        canvas.drawPath(
            Path().apply {
                moveTo(w / 2, h / 2 + s * r)
                lineTo(w / 2 - r, h / 2 - s * r * 0.8f)
                lineTo(w / 2 + r, h / 2 - s * r * 0.8f)
                close()
            },
            paint,
        )
    }

    private fun rgb(color: Int): Int = (0xFF shl 24) or color

    private fun tint(argb: Int, f: Float): Int {
        fun ch(s: Int) = ((argb shr s and 0xFF) * f).toInt().coerceAtMost(255) shl s
        return 0xFF shl 24 or ch(16) or ch(8) or ch(0)
    }

    /** The wall behind the modules, with a shadow and axle pins for each. */
    private fun buildCasing() {
        val bitmap = Backdrop.create(width, height, style, marginX, marginY)
        val canvas = Canvas(bitmap)
        canvas.translate(marginX.toFloat(), marginY.toFloat())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val inset = (pitchX - flapW) * 0.3f
        val module = RectF()
        for (row in 0 until rows) {
            for (col in 0 until cols) {
                val x = originX + col * pitchX
                val y = originY + row * pitchY
                module.set(x, y, x + flapW, y + 2 * half + gap)
                Backdrop.module(canvas, module, flapW * style.corner)
                paint.color = rgb(style.pin)
                val pin = pitchY * 0.035f
                canvas.drawRect(x - inset, y + half - pin, x, y + half + gap + pin, paint)
                canvas.drawRect(x + flapW, y + half - pin, x + flapW + inset, y + half + gap + pin, paint)
            }
        }
        casing = bitmap
    }

    companion object {
        private const val PAD = 2
        private const val STICK_MIN = 60 * 60 * 1_000_000_000L
        private const val STICK_MAX = 3 * STICK_MIN
        private const val PERSPECTIVE = 0.035f
        private const val HALF_PI = (PI / 2).toFloat()
    }
}
