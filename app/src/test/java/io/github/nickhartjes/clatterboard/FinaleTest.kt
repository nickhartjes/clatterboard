package io.github.nickhartjes.clatterboard

import io.github.nickhartjes.clatterboard.board.Board
import io.github.nickhartjes.clatterboard.board.FlapEngine
import io.github.nickhartjes.clatterboard.modes.Finale
import io.github.nickhartjes.clatterboard.ui.Picture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.random.Random

class FinaleTest {
    private val newYear = LocalDate.of(2027, 1, 1)
    private val ms = 1_000_000L

    /** Plays the script on a real engine, and tells what is on the board at a moment. */
    private fun boardAt(title: String, day: LocalDate, moment: Long): String {
        val engine = FlapEngine(Board.COLS, Board.ROWS, Random(1))
        for (cue in Finale.script(title, day)) {
            if (cue.at > moment) break
            val now = (cue.at + 100_000) * ms
            when (val p = cue.picture) {
                is Picture.Sweep -> engine.sweep(p.board, now, p.outwards)

                is Picture.Snap -> engine.snap(p.board, now)

                is Picture.Text -> engine.show(p.board, now)

                is Picture.Launch -> engine.launch(
                    p.board,
                    now,
                    LongArray(208) { p.delaysMs[it] * ms },
                    p.periodMs * ms,
                )

                else -> error("Not in the show")
            }
        }
        val shown = Board()
        for (i in 0 until engine.size) shown.faces[i] = engine.faceAt(i, engine.landed(i, (moment + 100_000) * ms))
        return (0 until Board.ROWS).joinToString("\n") { shown.row(it).trimEnd() }
    }

    @Test fun everySecondIsRightOnTheSecond() {
        val script = Finale.script("NEW YEAR", newYear)
        for (n in 1..55) {
            val cue = script.single { it.picture is Picture.Snap && it.at + Finale.SNAP_MS == -n * 1000L }
            val wanted = (cue.picture as Picture.Snap).board
            assertEquals(
                (0 until 8).joinToString("\n") { wanted.row(it).trimEnd() },
                boardAt("NEW YEAR", newYear, -n * 1000L),
            )
        }
    }

    @Test fun theFireworksRevealTheGreetingAndTheYear() {
        val greeting = boardAt("NEW YEAR", newYear, 6_900)
        assertTrue(greeting, "HAPPY NEW YEAR" in greeting)
        assertFalse(greeting, '*' in greeting || '#' in greeting)
        val year = boardAt("NEW YEAR", newYear, 19_400)
        val still = Finale.arrived("NEW YEAR", newYear)
        assertEquals((0 until 8).joinToString("\n") { still.row(it).trimEnd() }, year)
        assertFalse('*' in boardAt("NEW YEAR", newYear, 32_900))
    }

    @Test fun anotherDayGetsItsOwnName() {
        val board = boardAt("Holiday", LocalDate.of(2027, 7, 14), 6_900)
        assertTrue(board, "HOLIDAY" in board && "THE DAY IS HERE" in board)
        assertFalse(Finale.isNewYear("HOLIDAY", newYear))
    }
}
