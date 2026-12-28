package io.github.nickhartjes.clatterboard.modes

import io.github.nickhartjes.clatterboard.board.Block
import io.github.nickhartjes.clatterboard.board.Board
import io.github.nickhartjes.clatterboard.board.Drum
import io.github.nickhartjes.clatterboard.board.FlapEngine
import io.github.nickhartjes.clatterboard.board.Ink
import io.github.nickhartjes.clatterboard.ui.Picture
import java.time.LocalDate
import kotlin.math.hypot

/**
 * The last minute of a countdown and the fireworks after it, as a list of pictures with their moments.
 *
 * Fireworks are possible because of the order of the drum: a star is only a few flaps before the colours, and
 * the colours are followed by the blank. From a sky full of stars every module can flare up at once.
 */
object Finale {
    /** [at] is in milliseconds, before (negative) or after the moment itself. */
    class Cue(val at: Long, val picture: Picture)

    /** Where a rocket bursts, and in what colour. */
    private class Rocket(val col: Int, val row: Int, val color: Block)

    const val LEAD_MS = 60_000L

    /** A turn has to begin this much earlier to be seen on the second. */
    const val SNAP_MS = FlapEngine.SNAP_NS / 1_000_000

    private const val COLS = Board.COLS
    private const val ROWS = Board.ROWS

    /** A module is this much taller than it is wide. */
    private const val ASPECT = 1.66
    private const val LIGHTS = 20

    private const val RADIUS = 4.8

    // Far enough apart to stay round.
    private val first = listOf(
        Rocket(4, 3, Block.RED),
        Rocket(22, 4, Block.GREEN),
        Rocket(13, 2, Block.YELLOW),
        Rocket(9, 6, Block.BLUE),
        Rocket(17, 6, Block.VIOLET),
    )
    private val second = listOf(
        Rocket(20, 2, Block.BLUE),
        Rocket(6, 2, Block.YELLOW),
        Rocket(13, 5, Block.RED),
        Rocket(24, 6, Block.GREEN),
        Rocket(1, 6, Block.VIOLET),
    )

    fun isNewYear(title: String, day: LocalDate) = day.dayOfYear == 1 && "NEW YEAR" in Drum.normalize(title)

    fun script(title: String, day: LocalDate): List<Cue> = buildList {
        // The roar takes a few seconds, so it already turns to the time at which it is over.
        add(Cue(-LEAD_MS, Picture.Sweep(clock(title, 56), outwards = true)))
        for (n in 55 downTo 11) add(Cue(-n * 1000 - SNAP_MS, Picture.Snap(clock(title, n))))
        for (n in 10 downTo 1) add(Cue(-n * 1000 - SNAP_MS, Picture.Snap(number(n), pan = 0.5f)))

        val greeting = Board().apply {
            if (isNewYear(title, day)) {
                center(3, "HAPPY NEW YEAR", Ink.AMBER)
            } else {
                center(3, title, Ink.AMBER)
                center(4, "THE DAY IS HERE", Ink.GREEN)
            }
        }
        val middle = Rocket(COLS / 2, ROWS / 2, Block.WHITE)
        add(Cue(0, launch(greeting, 70, pan = 0.5f) { c, r -> (distance(middle, c, r) * 75).toLong() }))

        add(Cue(7_000, Picture.Sweep(sky(), outwards = true)))
        salvo(11_000, first, arrived(title, day))
        add(Cue(19_500, Picture.Sweep(sky(), outwards = true)))
        salvo(23_500, second, lights(title, day, 0))
        for (i in 1..LIGHTS) add(Cue(31_500 + i * 1_500L, Picture.Text(lights(title, day, i))))
    }.sortedBy { it.at }

    /** What stays on the board on the day itself. */
    fun arrived(title: String, day: LocalDate) = Board().apply {
        if (isNewYear(title, day)) {
            bigDigits(1, day.year.toString(), Block.WHITE)
            center(6, "HAPPY NEW YEAR", Ink.AMBER)
        } else {
            center(3, title, Ink.AMBER)
            center(4, "THE DAY IS HERE", Ink.GREEN)
        }
    }

    /** Running lights along the top and bottom. */
    private fun lights(title: String, day: LocalDate, step: Int) = arrived(title, day).apply {
        val colors = Block.entries
        for (c in 0 until cols) {
            block(c, 0, colors[(c + step) % colors.size])
            block(c, rows - 1, colors[(cols - c + step) % colors.size])
        }
    }

    private fun sky() = Board().apply {
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                set(c, r, Drum.faceOf('*'), if ((c * 7 + r * 11) % 5 == 0) Ink.WHITE else Ink.BLUE)
            }
        }
    }

    private fun clock(title: String, seconds: Int) = sky().apply {
        val name = " ${Drum.normalize(title).take(cols - 2)} "
        val left = (cols - name.length) / 2
        name.forEachIndexed { i, c -> set(left + i, 0, Drum.faceOf(c), Ink.AMBER) }
        bigDigits(2, "%02d:%02d".format(seconds / 60, seconds % 60), Block.YELLOW)
    }

    /** Hotter towards the end. In the order of the drum, so that a lit module needs only one flap. */
    private fun number(n: Int) = sky().apply {
        val color = when {
            n > 7 -> Block.RED
            n > 4 -> Block.ORANGE
            n > 1 -> Block.YELLOW
            else -> Block.WHITE
        }
        hugeNumber(n, color)
    }

    private fun MutableList<Cue>.salvo(start: Long, rockets: List<Rocket>, reveal: Board) {
        // Every module belongs to the nearest burst, so that none has to go round for a second one.
        val owner = Array(ROWS) { r -> IntArray(COLS) { c -> rockets.indices.minBy { distance(rockets[it], c, r) } } }
        rockets.forEachIndexed { i, rocket ->
            val pan = rocket.col / (COLS - 1f)
            val at = start + i * 750L
            val trail = Board().apply { for (r in rocket.row until rows) set(rocket.col, r, Drum.UP_FACE, Ink.AMBER) }
            add(
                Cue(
                    at,
                    launch(trail, 26) { c, r ->
                        if (c == rocket.col && r > rocket.row && owner[r][c] == i) (ROWS - 1 - r) * 70L else NEVER
                    },
                ),
            )
            val bloom = Board().apply {
                for (r in 0 until rows) {
                    for (c in 0 until cols) {
                        val d = distance(rocket, c, r)
                        block(c, r, if (d < 1.5) Block.WHITE else rocket.color)
                    }
                }
            }
            add(
                Cue(
                    at + 550,
                    launch(bloom, 26, pan) { c, r ->
                        val d = distance(rocket, c, r)
                        // The sparks thin out towards the edge.
                        val spark = d < 3 || (d < RADIUS && (c + r) % 2 == 0)
                        if (owner[r][c] == i && spark) (d * 60).toLong() else NEVER
                    },
                ),
            )
            add(
                Cue(
                    at + 1_700,
                    launch(reveal, 75) { c, r ->
                        if (owner[r][c] == i) (distance(rocket, c, r) * 80).toLong() else NEVER
                    },
                ),
            )
        }
    }

    private fun distance(from: Rocket, c: Int, r: Int) = hypot((c - from.col).toDouble(), (r - from.row) * ASPECT)

    private const val NEVER = -1L

    private fun launch(board: Board, periodMs: Long, pan: Float? = null, delayMs: (Int, Int) -> Long) =
        Picture.Launch(board, LongArray(COLS * ROWS) { delayMs(it % COLS, it / COLS) }, periodMs, pan)
}
