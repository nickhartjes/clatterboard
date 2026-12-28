package io.github.nickhartjes.clatterboard

import io.github.nickhartjes.clatterboard.board.Block
import io.github.nickhartjes.clatterboard.board.Board
import io.github.nickhartjes.clatterboard.board.Drum
import io.github.nickhartjes.clatterboard.data.Departure
import io.github.nickhartjes.clatterboard.data.Place
import io.github.nickhartjes.clatterboard.data.Quote
import io.github.nickhartjes.clatterboard.modes.Conductor
import io.github.nickhartjes.clatterboard.modes.Layouts
import io.github.nickhartjes.clatterboard.modes.Mode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class LayoutsTest {
    private val ams = ZoneId.of("Europe/Amsterdam")
    private val now = ZonedDateTime.of(2026, 12, 28, 19, 15, 0, 0, ams)
    private fun Board.lines() = (0 until rows).map { row(it).trimEnd() }

    @Test fun textIsReducedToWhatTheDrumCanShow() {
        assertEquals("CAFE \"UBER\" STRASSE - OK...", Drum.normalize("Café “Über” straße – ok…"))
        assertEquals("€5", Drum.normalize("€5🙂"))
        assertEquals(Drum.CHARS.length, Drum.CHARS.toSet().size)
    }

    @Test fun wrapsOnWordsAndSplitsMonsters() {
        assertEquals(listOf("ONE TWO", "THREE"), Board.wrap("one two three", 8))
        assertEquals(listOf("ABCD", "EF"), Board.wrap("abcdef", 4))
        assertEquals(emptyList<String>(), Board.wrap("  ", 4))
    }

    @Test fun longTextIsCutWithDots() {
        val lines = Layouts.message("word ".repeat(100)).lines()
        assertTrue(lines.last().endsWith("..."))
    }

    @Test fun clockFillsTheBoard() {
        val lines = Layouts.clock(now, true, Block.WHITE).lines()
        assertEquals("     #  ####     #  ####", lines[1])
        assertEquals("  MONDAY 28 DECEMBER", lines[7].replace(Regex("^ +"), "  "))
    }

    @Test fun flipClockCards() {
        fun at(h: Int) = Layouts.flipClock(now.withHour(h).withSecond(7), false, false)
        assertEquals(listOf("12", "15"), at(0).cards)
        assertEquals("AM", at(0).period)
        assertEquals(listOf("12", "15"), at(12).cards)
        assertEquals("PM", at(12).period)
        val full = Layouts.flipClock(now.withHour(9).withSecond(7), true, true)
        assertEquals(listOf("09", "15", "07"), full.cards)
        assertEquals(null, full.period)
    }

    @Test fun departuresShowDelayAndCancellation() {
        val t = now.toInstant()
        fun d(min: Long, delay: Long, cancelled: Boolean) =
            Departure(t.plusSeconds(min * 60), delay, "Rotterdam Centraal", "IC 29", "11a", true, cancelled)
        val lines =
            Layouts.departures(
                "Amsterdam Centraal",
                ams,
                true,
                t,
                listOf(d(-5, 0, false), d(3, 0, false), d(9, 4, true)),
            ).lines()
        assertEquals("AMSTERDAM CENTRAAL     TRK", lines[0])
        assertEquals("19:18 ROTTERDAM  IC29  11A", lines[1])
        assertEquals("19:24 ROTTERDAM  CANCELLED", lines[2])
        assertEquals("", lines[3])
    }

    @Test fun quotesLineUp() {
        val lines =
            Layouts
                .quotes("CRYPTO", "EUR", listOf(Quote("BTC", 45485.0, -3.05889), Quote("X", 1.0, 0.01))) { 0 }
                .lines()
        assertEquals("BTC       45,485  ▼   3.1%", lines[1])
        assertEquals("X              1      0.0%", lines[2])
    }

    @Test fun countdownSwitchesToHoursOnTheLastDay() {
        assertEquals("       DAYS 4 HOURS", Layouts.countdown("X", null, now).lines()[7].replace("3 ", ""))
        assertTrue(Layouts.countdown("X", LocalDate.of(2026, 12, 29), now).lines()[7].contains("MINUTES"))
        assertTrue(Layouts.countdown("X", LocalDate.of(2026, 12, 28), now).lines().any { "HERE" in it })
    }

    @Test fun worldClockSkipsHomeDuplicate() {
        val lines = Layouts.world(Instant.from(now), Place("London", 0.0, 0.0, "Europe/London"), true).lines()
        assertEquals(1, lines.count { it.startsWith("LONDON") })
        assertEquals("LONDON        18:15    MON", lines[1])
    }

    @Test fun rotationPassesOverModesWithoutData() {
        val on = setOf(Mode.CLOCK, Mode.NEWS, Mode.SPORT)
        val down = setOf(Mode.NEWS)
        assertEquals(Mode.SPORT, Conductor.next(Mode.CLOCK, on) { it in down })
        assertEquals(Mode.CLOCK, Conductor.next(Mode.SPORT, on) { it in down })
        // The failing mode itself is left for the next working one.
        assertEquals(Mode.SPORT, Conductor.next(Mode.NEWS, on) { it in down })
        // With nothing else to show, the board stays where it is.
        assertEquals(Mode.NEWS, Conductor.next(Mode.NEWS, on) { true })
        assertEquals(Mode.CLOCK, Conductor.next(Mode.CLOCK, setOf(Mode.CLOCK)) { false })
    }

    @Test fun rotationWalksThroughEnabledModesOnly() {
        val on = setOf(Mode.CLOCK, Mode.NEWS)
        assertEquals(Mode.NEWS, Conductor.neighbour(Mode.CLOCK, 1, on))
        assertEquals(Mode.CLOCK, Conductor.neighbour(Mode.ART, 1, on))
        assertEquals(Mode.CLOCK, Conductor.neighbour(Mode.CLOCK, 1, emptySet()))
    }

    @Test
    fun countdownWithoutADateReachesNewYear() {
        fun at(time: String) = Layouts.countdown("NEW YEAR", null, ZonedDateTime.parse(time)).lines().joinToString(" ")
        assertTrue("HOURS : MINUTES" in at("2026-12-31T23:49:59+01:00[Europe/Amsterdam]"))
        assertTrue("MINUTES : SECONDS" in at("2026-12-31T23:50:00+01:00[Europe/Amsterdam]"))
        assertTrue("MINUTES : SECONDS" in at("2026-12-31T23:59:59.900+01:00[Europe/Amsterdam]"))
        assertTrue("HAPPY NEW YEAR" in at("2027-01-01T00:00:00+01:00[Europe/Amsterdam]"))
        assertTrue("HAPPY NEW YEAR" in at("2027-01-01T23:59:00+01:00[Europe/Amsterdam]"))
        assertTrue("DAYS" in at("2027-01-02T00:00:00+01:00[Europe/Amsterdam]"))
    }

    @Test fun theHourHasAStrokeForEachBlock() {
        assertEquals(
            listOf(12, 1, 12, 6),
            listOf("00:00", "01:00", "12:00", "18:00").map { Layouts.strokes(LocalTime.parse(it)) },
        )
        for (h in 0..23) {
            val t = LocalTime.of(h, 0)
            val n = Layouts.strokes(t)
            fun blocks(struck: Int, block: Block) =
                Layouts.hour(t, true, struck).faces.drop(7 * Board.COLS).count { it == block.face }
            assertEquals(n, blocks(0, Block.ORANGE))
            assertEquals(1, blocks(1, Block.YELLOW))
            assertEquals(n, blocks(n, Block.YELLOW))
        }
        assertEquals(1, Drum.distance(Block.ORANGE.face, Block.YELLOW.face))
    }
}
