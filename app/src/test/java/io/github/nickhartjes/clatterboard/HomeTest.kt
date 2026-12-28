package io.github.nickhartjes.clatterboard

import io.github.nickhartjes.clatterboard.board.Board
import io.github.nickhartjes.clatterboard.board.Ink
import io.github.nickhartjes.clatterboard.home.Departure
import io.github.nickhartjes.clatterboard.home.Plan
import io.github.nickhartjes.clatterboard.modes.Layouts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class HomeTest {
    private val monday = LocalDate.of(2026, 12, 28)
    private val now: LocalDateTime = monday.atTime(17, 42)
    private fun Board.lines() = (0 until rows).map { row(it).trimEnd() }
    private fun at(time: String) = monday.atTime(LocalTime.parse(time))
    private val dinner = Plan("1", "Dinner", "Kitchen", LocalTime.of(18, 30), monday)

    @Test fun boardLooksLikeAStation() {
        val plans = listOf(
            Plan("7", "New Year", date = LocalDate.of(2027, 1, 1)),
            Plan("5", "Bed", time = LocalTime.of(22, 30), days = DayOfWeek.entries.toSet()),
            dinner,
            Plan("2", "Football Mia", "Field 3", LocalTime.of(19, 5), monday, change = Plan.Change(monday, 10, false)),
            Plan("3", "Bins out", time = LocalTime.of(17, 50), days = setOf(DayOfWeek.MONDAY)),
            Plan("6", "Grandma", date = LocalDate.of(2026, 12, 29)),
            Plan("8", "Holiday", "Rome", date = LocalDate.of(2027, 1, 20)),
        )
        assertEquals(
            listOf(
                "HOME DEPARTURES      17:42",
                "17:50 BINS OUT    BOARDING",
                "18:30 DINNER       KITCHEN",
                "19:15 FOOTBALL MIA DELAYED",
                "22:30 BED          ON TIME",
                "TUE   GRANDMA     TOMORROW",
                "FRI   NEW YEAR   IN 4 DAYS",
                "WED   HOLIDAY   IN 23 DAYS",
            ),
            Layouts.home(now, true, plans).lines(),
        )
        assertEquals(Ink.RED, Layouts.home(now, true, plans).inks[3 * Board.COLS])
    }

    @Test fun statusFollowsTheClock() {
        fun status(time: String) = dinner.next(at(time))?.status(at(time))
        assertEquals(Departure.Status.ON_TIME, status("18:14"))
        assertEquals(Departure.Status.BOARDING, status("18:15"))
        assertEquals(Departure.Status.LAST_CALL, status("18:30"))
        assertEquals(Departure.Status.LAST_CALL, status("18:39"))
        assertNull(status("18:40"))
    }

    @Test fun delayOnlyCountsForItsOwnDay() {
        val bed =
            Plan(
                "5",
                "Bed",
                time = LocalTime.of(23, 50),
                days = DayOfWeek.entries.toSet(),
                change = Plan.Change(monday, 30, false),
            )
        // Tonight's bedtime has moved past midnight; the next one is on time again.
        val late = bed.next(monday.plusDays(1).atTime(0, 10))!!
        assertEquals(monday.plusDays(1).atTime(0, 20), late.at)
        assertEquals(monday.plusDays(1).atTime(23, 50), bed.next(monday.plusDays(1).atTime(0, 30))!!.at)
    }

    @Test fun weeklyPlanComesBackNextWeek() {
        val bins = Plan("3", "Bins", time = LocalTime.of(7, 0), days = setOf(DayOfWeek.MONDAY))
        assertEquals(monday.plusDays(7), bins.next(now)!!.date)
    }

    @Test fun longTitleWinsFromThePlace() {
        val lines = Layouts.home(now, true, listOf(dinner.copy(title = "Dinner with everyone"))).lines()
        assertEquals("18:30 DINNER WITH EVERYONE", lines[1])
        val visit = Plan("9", "Oma op bezoek", date = LocalDate.of(2027, 1, 2))
        assertEquals("SAT   OMA OP BEZOEK", Layouts.home(now, true, listOf(visit)).lines()[1])
    }

    @Test fun plansSurviveStorage() {
        val plans = listOf(
            dinner.copy(change = Plan.Change(monday, 20, true)),
            Plan("2", "Bed", days = setOf(DayOfWeek.MONDAY, DayOfWeek.SUNDAY)),
        )
        assertEquals(plans, Plan.listFrom(Plan.listToJson(plans)))
    }

    @Test fun emptyBoardSaysWhatToDo() {
        assertEquals("NOTHING PLANNED", Layouts.home(now, true, emptyList()).lines()[3].trim())
    }
}
