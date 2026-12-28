package io.github.nickhartjes.clatterboard

import io.github.nickhartjes.clatterboard.board.Board
import io.github.nickhartjes.clatterboard.board.Drum
import io.github.nickhartjes.clatterboard.board.FlapEngine
import io.github.nickhartjes.clatterboard.board.Ink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.random.Random

class FlapEngineTest {
    private val ms = 1_000_000L
    private val engine = FlapEngine(Board.COLS, Board.ROWS, Random(1))
    private fun board(text: String, ink: Ink = Ink.WHITE) = Board().apply { text(0, 0, text, ink) }
    private fun shown(t: Long) = engine.faceAt(0, engine.landed(0, t))

    @Test fun settlesOnTheTarget() {
        engine.show(board("HELLO"), 0)
        assertTrue(engine.isMoving(200 * ms))
        val end = 10_000 * ms
        assertFalse(engine.isMoving(end))
        "HELLO".forEachIndexed { i, c -> assertEquals(Drum.faceOf(c), engine.faceAt(i, engine.landed(i, end))) }
    }

    @Test fun everyFlapInBetweenLandsExactlyOnce() {
        engine.show(board("D"), 0)
        var landings = 0
        var lasts = 0
        for (t in 0L until 3000 step 16) {
            engine.forEachLanding(t * ms, (t + 16) * ms) { cell, _, last ->
                assertEquals(0, cell)
                landings++
                if (last) lasts++
            }
        }
        assertEquals(4, landings) // A B C D
        assertEquals(1, lasts)
    }

    @Test fun drumOnlyTurnsForward() {
        engine.show(board("B"), 0)
        engine.show(board("A"), 5_000 * ms)
        var landings = 0
        engine.forEachLanding(5_000 * ms, 20_000 * ms) { _, _, _ -> landings++ }
        assertEquals(Drum.SIZE - 1, landings)
    }

    @Test fun retargetingMidSpinNeverJumpsBack() {
        engine.show(board("Z"), 0)
        val t = 600 * ms
        val before = shown(t)
        assertTrue(before in 1 until Drum.faceOf('Z'))
        engine.show(board("C"), t) // C has already gone past
        assertEquals(before, shown(t))
        assertEquals(Drum.faceOf('C'), shown(20_000 * ms))
    }

    @Test fun inkChangeNeedsAFullTurn() {
        engine.show(board("A"), 0)
        engine.show(board("A", Ink.RED), 5_000 * ms)
        val end = 20_000 * ms
        assertEquals(Ink.RED, engine.inkAt(0, engine.landed(0, end)))
        assertEquals(Drum.faceOf('A'), shown(end))
    }

    @Test fun sameBoardDoesNotMove() {
        engine.show(board("A"), 0)
        engine.show(board("A"), 5_000 * ms)
        assertFalse(engine.isMoving(5_050 * ms))
    }

    @Test fun aFlapFallsMonotonicallyThenBounces() {
        engine.show(board("A"), 0)
        val landing = engine.landingTime(0, 0)
        var last = 0f
        for (t in landing - FlapEngine.FALL_NS..landing step ms) {
            val a = engine.angle(0, 0, t)
            assertTrue(a >= last)
            last = a
        }
        assertEquals(PI.toFloat(), last, 0.02f)
        assertTrue(engine.angle(0, 0, landing + 25 * ms) < PI - 0.1)
        assertEquals(PI.toFloat(), engine.angle(0, 0, landing + 500 * ms), 0f)
    }
}
