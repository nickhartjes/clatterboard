package io.github.nickhartjes.clatterboard

import io.github.nickhartjes.clatterboard.ui.Drift
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime
import kotlin.math.abs

class BurnInTest {
    @Test fun nightRunsPastMidnight() {
        val night = Night.FROM_23
        assertFalse(night.covers(LocalTime.of(22, 59)))
        assertTrue(night.covers(LocalTime.of(23, 0)))
        assertTrue(night.covers(LocalTime.of(0, 0)))
        assertTrue(night.covers(LocalTime.of(6, 59)))
        assertFalse(night.covers(LocalTime.of(7, 0)))
    }

    @Test fun nightFromMidnightAndNoNight() {
        assertTrue(Night.FROM_0.covers(LocalTime.MIDNIGHT))
        assertFalse(Night.FROM_0.covers(LocalTime.of(8, 0)))
        assertTrue((0..23).none { Night.OFF.covers(LocalTime.of(it, 0)) })
    }

    @Test fun driftStartsCentredMovesSlowlyAndStaysInBounds() {
        assertEquals(0f, Drift.x(0), 0f)
        assertEquals(0f, Drift.y(0), 0f)
        val steps = 0..10_000
        assertTrue(steps.all { abs(Drift.x(it)) <= 1 && abs(Drift.y(it)) <= 1 })
        assertTrue(
            steps.all { abs(Drift.x(it + 1) - Drift.x(it)) < 0.14f && abs(Drift.y(it + 1) - Drift.y(it)) < 0.14f },
        )
    }

    @Test fun driftUsesTheWholeAreaWithinTwoDays() {
        val corners = (0 until 2880).map { (Drift.x(it) > 0.6f) to (Drift.y(it) > 0.6f) }.toSet()
        assertEquals(4, corners.size)
    }
}
