package io.github.nickhartjes.clatterboard.board

import kotlin.math.PI
import kotlin.math.abs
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

    /** How long the last flap hesitates before it lets go; see [stickOne]. */
    private val hold = LongArray(size)

    /** Motors are never perfectly matched; each module keeps its own slight speed error. */
    private val motor = FloatArray(size) { 0.94f + random.nextFloat() * 0.12f }

    /** Turns to [board]. With [prompt] every module starts at once, as for the stroke of a clock. */
    fun show(board: Board, now: Long, prompt: Boolean = false) {
        require(board.cols == cols && board.rows == rows)
        for (cell in 0 until size) {
            // Orders reach the modules column by column, with some slack in each clutch.
            val delay = if (prompt) 0L else (cell % cols) * 7_000_000L + random.nextLong(45_000_000L)
            retarget(cell, board.faces[cell], board.inks[cell], now, delay)
        }
    }

    /**
     * Turns every module at least half a drum, also where nothing changes, in a wave from left to right or
     * [outwards] from the centre. Modules with further to go turn faster, so that the wave also ends that way.
     */
    fun sweep(board: Board, now: Long, outwards: Boolean = false) {
        require(board.cols == cols && board.rows == rows)
        for (cell in 0 until size) {
            val step = released(cell, now)
            val face = faceAt(cell, step)
            var flaps = Drum.distance(face, board.faces[cell])
            if (flaps < Drum.SIZE / 2) flaps += Drum.SIZE
            val place = if (outwards) abs(cell % cols - cols / 2) else cell % cols
            val delay = place * SWEEP_COLUMN_NS + random.nextLong(70_000_000L)
            begin(cell, face, inkAt(cell, step), flaps, board.inks[cell], now + delay)
            period[cell] = (SWEEP_NS + random.nextLong(160_000_000L)) / flaps
        }
    }

    /**
     * Turns to [board] so that everything lands together after [SNAP_NS], however far it has to go: for
     * counting down, which on this drum takes nearly a full turn every time.
     */
    fun snap(board: Board, now: Long) {
        val changes = (0 until size).filter { faceAt(it, steps[it]) != board.faces[it] }
        // More than this is another picture. That turns at its own pace, and spares slow TVs.
        if (changes.size > size / 2) return show(board, now)
        for (cell in changes) {
            val step = released(cell, now)
            val flaps = Drum.distance(faceAt(cell, step), board.faces[cell])
            if (flaps == 0) continue
            val each = (SNAP_TURN_NS / flaps).coerceAtMost(SNAP_SLOWEST_NS)
            val at = now + SNAP_TURN_NS - (flaps - 1) * each
            begin(cell, faceAt(cell, step), inkAt(cell, step), flaps, board.inks[cell], at)
            period[cell] = each
        }
    }

    /** Turns each module to [board] after its own delay, one flap per [periodNs]; not those with a negative delay. */
    fun launch(board: Board, now: Long, delays: LongArray, periodNs: Long) {
        for (cell in 0 until size) {
            if (delays[cell] < 0) continue
            val step = released(cell, now)
            val flaps = Drum.distance(faceAt(cell, step), board.faces[cell])
            if (flaps == 0) continue
            begin(cell, faceAt(cell, step), inkAt(cell, step), flaps, board.inks[cell], now + delays[cell])
            period[cell] = periodNs.coerceAtMost(LAUNCH_NS / flaps)
        }
    }

    /**
     * Lets one module that has just been given a letter stop a flap short of it for a moment, as happens on
     * real boards. It gives in when the rest of the board is already still, or nobody would notice.
     * Never a figure: a wrong time or price is not funny. Returns whether there was a candidate.
     */
    fun stickOne(now: Long): Boolean {
        val cell = (0 until size).filter {
            start[it] >= now && steps[it] > 1 && faceAt(it, steps[it]) in Drum.faceOf('B')..Drum.faceOf('Z')
        }.randomOrNull(random) ?: return false
        hold[cell] = HOLD_NS + (0 until size).maxOf(::motorStops) - motorStops(cell)
        return true
    }

    private fun motorStops(cell: Int): Long = start[cell] + steps[cell] * period[cell]

    private fun begin(cell: Int, face: Int, ink: Ink, flaps: Int, next: Ink, at: Long) {
        from[cell] = face
        oldInk[cell] = ink
        newInk[cell] = next
        inkStep[cell] = 0
        steps[cell] = flaps
        start[cell] = at
        hold[cell] = 0
    }

    private fun retarget(cell: Int, face: Int, ink: Ink, now: Long, delay: Long) {
        val goal = Math.floorMod(from[cell] + steps[cell], Drum.SIZE)
        if (goal == face && (newInk[cell] == ink || face == Drum.BLANK || face >= Drum.FIRST_BLOCK)) return

        val done = released(cell, now)
        // Also when only the last flap is still falling, bouncing or stuck: the motor has stopped by then.
        if (done == 0 || now >= start[cell] + done * period[cell]) {
            val here = faceAt(cell, done)
            val inkHere = inkAt(cell, done)
            val flaps = Drum.distance(here, face).let { if (it == 0 && inkHere != ink) Drum.SIZE else it }
            begin(cell, here, inkHere, flaps, ink, now + delay)
            period[cell] = (speed.periodMs * motor[cell] * 1_000_000).toLong()
            return
        }
        // Already spinning: flaps in the air cannot be taken back, so just move the stopping point.
        val released = done
        val inkNow = inkAt(cell, released)
        var needed = Drum.distance(from[cell], face)
        while (needed < released || (needed == released && inkNow != ink)) needed += Drum.SIZE
        oldInk[cell] = inkNow
        newInk[cell] = ink
        inkStep[cell] = released
        steps[cell] = needed
        hold[cell] = 0
    }

    /** Number of flaps let go so far. */
    fun released(cell: Int, now: Long): Int {
        val t = now - start[cell]
        if (t < 0 || steps[cell] == 0) return 0
        if (t >= (steps[cell] - 1) * period[cell] + hold[cell]) return steps[cell]
        // The last one is still waiting, however long ago the others went.
        return (t / period[cell] + 1).coerceAtMost(steps[cell] - 1L).toInt()
    }

    /** Number of flaps that have reached the bottom so far. */
    fun landed(cell: Int, now: Long): Int = released(cell, now - FALL_NS)

    fun isMoving(cell: Int, now: Long): Boolean {
        if (steps[cell] == 0) return false
        return now < releaseTime(cell, steps[cell] - 1) + FALL_NS + BOUNCE_NS
    }

    fun isMoving(now: Long): Boolean = (0 until size).any { isMoving(it, now) }

    /** Face showing after [step] flaps have fallen. */
    fun faceAt(cell: Int, step: Int): Int = (from[cell] + step) % Drum.SIZE

    fun inkAt(cell: Int, step: Int): Ink = if (step <= inkStep[cell]) oldInk[cell] else newInk[cell]

    /**
     * Angle of flap number [flap] (0-based): 0 is upright, PI is flat against the lower half.
     */
    fun angle(cell: Int, flap: Int, now: Long): Float {
        val t = now - releaseTime(cell, flap)
        if (t <= 0) return 0f
        if (t < FALL_NS) {
            return fall(t.toFloat() / FALL_NS)
        }
        if (flap != steps[cell] - 1 || t >= FALL_NS + BOUNCE_NS) return PI.toFloat()
        return bounce((t - FALL_NS).toFloat() / BOUNCE_NS)
    }

    /**
     * Reports every flap that hit its stop in the half-open interval ([since], [now]]. Of a module that is
     * spinning too fast to tell them apart, only some.
     */
    inline fun forEachLanding(since: Long, now: Long, action: (cell: Int, time: Long, last: Boolean) -> Unit) {
        for (cell in 0 until size) {
            for (flap in landed(cell, since) until landed(cell, now)) {
                if (isHeard(cell, flap)) action(cell, landingTime(cell, flap), isLast(cell, flap))
            }
        }
    }

    private fun releaseTime(cell: Int, flap: Int): Long =
        start[cell] + flap * period[cell] + if (isLast(cell, flap)) hold[cell] else 0

    fun landingTime(cell: Int, flap: Int): Long = releaseTime(cell, flap) + FALL_NS

    fun isHeard(cell: Int, flap: Int): Boolean = period[cell] > BLUR_NS || flap % 8 == 0 || isLast(cell, flap)

    fun isLast(cell: Int, flap: Int): Boolean = flap == steps[cell] - 1

    companion object {
        const val FALL_NS = 105_000_000L
        const val BOUNCE_NS = 120_000_000L
        private const val SNAP_TURN_NS = 420_000_000L
        private const val SNAP_SLOWEST_NS = 52_000_000L

        /** From the start of [snap] until everything has landed. */
        const val SNAP_NS = SNAP_TURN_NS + FALL_NS
        private const val BLUR_NS = 20_000_000L
        private const val LAUNCH_NS = 2_600_000_000L
        private const val HOLD_NS = 1_700_000_000L
        private const val SWEEP_COLUMN_NS = 60_000_000L
        private const val SWEEP_NS = 2_500_000_000L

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
