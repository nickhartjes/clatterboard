package io.github.nickhartjes.clatterboard.board

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/** How fast the motors step. [periodMs] is the time between two flaps being released. */
enum class FlapSpeed(val label: String, val periodMs: Float) {
    RELAXED("RELAXED", 78f),
    STATION("STATION", 52f),
    FAST("FAST", 30f),
}

/**
 * Motion of every module, as a pure function of time.
 *
 * A module's motor releases a flap every `period`; each flap then falls under gravity, which takes
 * longer than one period, so a spinning module has several flaps in the air at once. The last flap
 * bounces before it settles. No per-frame state is kept, so dropped frames never slow a module down.
 *
 * All times are nanoseconds on the same clock.
 */
class FlapEngine(val cols: Int, val rows: Int, private val random: Random = Random.Default) {
    val size = cols * rows
    var speed = FlapSpeed.STATION

    private val from = IntArray(size)
    private val steps = IntArray(size)
    private val start = LongArray(size)
    private val period = LongArray(size) { 1L }
    private val oldInk = Array(size) { Ink.WHITE }
    private val newInk = Array(size) { Ink.WHITE }
    private val inkStep = IntArray(size)

    /** Motors are never perfectly matched; each module keeps its own slight speed error. */
    private val motor = FloatArray(size) { 0.94f + random.nextFloat() * 0.12f }

    fun show(board: Board, now: Long) {
        require(board.cols == cols && board.rows == rows)
        for (cell in 0 until size) {
            // Orders reach the modules column by column, with some slack in each clutch.
            val delay = (cell % cols) * 7_000_000L + random.nextLong(45_000_000L)
            retarget(cell, board.faces[cell], board.inks[cell], now, delay)
        }
    }

    private fun retarget(cell: Int, face: Int, ink: Ink, now: Long, delay: Long) {
        val goal = Math.floorMod(from[cell] + steps[cell], Drum.SIZE)
        if (goal == face && (newInk[cell] == ink || face == Drum.BLANK || face >= Drum.FIRST_BLOCK)) return

        if (!isMoving(cell, now)) {
            from[cell] = goal
            oldInk[cell] = newInk[cell]
            newInk[cell] = ink
            inkStep[cell] = 0
            steps[cell] = Drum.distance(goal, face).let { if (it == 0) Drum.SIZE else it }
            start[cell] = now + delay
            period[cell] = (speed.periodMs * motor[cell] * 1_000_000).toLong()
            return
        }
        // Already spinning: flaps in the air cannot be taken back, so just move the stopping point.
        val released = released(cell, now)
        val inkNow = inkAt(cell, released)
        var needed = Drum.distance(from[cell], face)
        while (needed < released || (needed == released && inkNow != ink)) needed += Drum.SIZE
        oldInk[cell] = inkNow
        newInk[cell] = ink
        inkStep[cell] = released
        steps[cell] = needed
    }

    /** Number of flaps let go so far. */
    fun released(cell: Int, now: Long): Int {
        val t = now - start[cell]
        if (t < 0 || steps[cell] == 0) return 0
        return (t / period[cell] + 1).coerceAtMost(steps[cell].toLong()).toInt()
    }

    /** Number of flaps that have reached the bottom so far. */
    fun landed(cell: Int, now: Long): Int = released(cell, now - FALL_NS)

    fun isMoving(cell: Int, now: Long): Boolean {
        if (steps[cell] == 0) return false
        return now < start[cell] + (steps[cell] - 1) * period[cell] + FALL_NS + BOUNCE_NS
    }

    fun isMoving(now: Long): Boolean = (0 until size).any { isMoving(it, now) }

    /** Face showing after [step] flaps have fallen. */
    fun faceAt(cell: Int, step: Int): Int = (from[cell] + step) % Drum.SIZE

    fun inkAt(cell: Int, step: Int): Ink = if (step <= inkStep[cell]) oldInk[cell] else newInk[cell]

    /**
     * Angle of flap number [flap] (0-based): 0 is upright, PI is flat against the lower half.
     */
    fun angle(cell: Int, flap: Int, now: Long): Float {
        val t = now - start[cell] - flap * period[cell]
        if (t <= 0) return 0f
        if (t < FALL_NS) {
            return fall(t.toFloat() / FALL_NS)
        }
        if (flap != steps[cell] - 1 || t >= FALL_NS + BOUNCE_NS) return PI.toFloat()
        return bounce((t - FALL_NS).toFloat() / BOUNCE_NS)
    }

    /** Reports every flap that hit its stop in the half-open interval ([since], [now]]. */
    inline fun forEachLanding(since: Long, now: Long, action: (cell: Int, time: Long, last: Boolean) -> Unit) {
        for (cell in 0 until size) {
            for (flap in landed(cell, since) until landed(cell, now)) {
                action(cell, landingTime(cell, flap), isLast(cell, flap))
            }
        }
    }

    fun landingTime(cell: Int, flap: Int): Long = start[cell] + flap * period[cell] + FALL_NS

    fun isLast(cell: Int, flap: Int): Boolean = flap == steps[cell] - 1

    companion object {
        const val FALL_NS = 105_000_000L
        const val BOUNCE_NS = 120_000_000L

        /** Angle of a falling flap after the fraction [x] (0 to 1) of its fall. */
        fun fall(x: Float): Float {
            val p = x * (FALL_CURVE.size - 1)
            val i = p.toInt()
            return FALL_CURVE[i] + (FALL_CURVE[(i + 1).coerceAtMost(FALL_CURVE.size - 1)] - FALL_CURVE[i]) * (p - i)
        }

        /** Angle after landing: two decaying hops off the stop, over the fraction [x] (0 to 1). */
        fun bounce(x: Float): Float =
            PI.toFloat() - 0.42f * exp(-3.2f * x) * kotlin.math.abs(sin(x * 2 * PI.toFloat())) * (1 - x)

        /**
         * A flap is a hinged plate toppling from just past upright: angle'' = k sin(angle). Solved
         * once numerically and resampled to an even time grid from 0 to PI.
         */
        private val FALL_CURVE: FloatArray = run {
            val dt = 0.0005
            var a = 0.12
            var v = 1.1 // the drum's own rotation gives the flap a push
            val path = ArrayList<Double>()
            while (a < PI) {
                path += a
                v += sin(a) * 5.0 * dt
                a += v * dt
            }
            FloatArray(65) { i ->
                val raw = path[max(0, (i / 64.0 * (path.size - 1)).toInt())]
                ((raw - 0.12) / (path.last() - 0.12) * PI).toFloat()
            }
        }
    }
}
