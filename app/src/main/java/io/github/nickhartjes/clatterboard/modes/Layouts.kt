package io.github.nickhartjes.clatterboard.modes

import io.github.nickhartjes.clatterboard.board.Block
import io.github.nickhartjes.clatterboard.board.Board
import io.github.nickhartjes.clatterboard.board.Drum
import io.github.nickhartjes.clatterboard.board.Ink
import io.github.nickhartjes.clatterboard.data.Aircraft
import io.github.nickhartjes.clatterboard.data.Game
import io.github.nickhartjes.clatterboard.data.HistoricEvent
import io.github.nickhartjes.clatterboard.data.Iss
import io.github.nickhartjes.clatterboard.data.Place
import io.github.nickhartjes.clatterboard.data.Quote
import io.github.nickhartjes.clatterboard.data.Weather
import io.github.nickhartjes.clatterboard.data.distanceKm
import io.github.nickhartjes.clatterboard.home.Departure
import io.github.nickhartjes.clatterboard.home.Plan
import io.github.nickhartjes.clatterboard.ui.FlipTime
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import io.github.nickhartjes.clatterboard.data.Departure as Train

/** Turns data into pictures: one function per mode, no networking and no state. */
object Layouts {
    private val DAY = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)
    private val DATE = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)
    private const val LAST = Board.COLS - 1
    private const val SECONDS_MS = 10 * 60_000L
    private const val TITLE = 6
    private val BODY = 1 until Board.ROWS

    fun time(t: LocalTime, h24: Boolean): String =
        DateTimeFormatter.ofPattern(if (h24) "HH:mm" else "h:mm", Locale.ENGLISH).format(t)

    private fun board(draw: Board.() -> Unit) = Board().apply(draw)

    private fun Board.header(title: String, right: String = "") {
        text(0, 0, title, Ink.AMBER, width = if (right.isEmpty()) cols else cols - right.length - 1)
        right(LAST, 0, right, Ink.AMBER)
    }

    fun clock(now: ZonedDateTime, h24: Boolean, color: Block) = board {
        bigDigits(1, time(now.toLocalTime(), h24).padStart(5), color)
        center(7, DATE.format(now), Ink.AMBER)
    }

    fun flipClock(now: ZonedDateTime, h24: Boolean, seconds: Boolean): FlipTime {
        val hour = if (h24) "%02d".format(now.hour) else ((now.hour + 11) % 12 + 1).toString()
        val cards =
            listOf(hour, "%02d".format(now.minute)) + if (seconds) listOf("%02d".format(now.second)) else emptyList()
        return FlipTime(
            cards,
            if (h24) {
                null
            } else if (now.hour < 12) {
                "AM"
            } else {
                "PM"
            },
        )
    }

    fun world(now: Instant, home: Place?, h24: Boolean) = board {
        header("WORLD CLOCK")
        val cities = (listOfNotNull(home?.let { it.name to it.zone }) + CITIES).distinctBy { it.second }
        cities.take(rows - 1).forEachIndexed { i, (name, zone) ->
            val t = now.atZone(zoneOf(zone))
            text(0, i + 1, name, width = 13)
            right(18, i + 1, time(t.toLocalTime(), h24), Ink.AMBER)
            if (!h24) text(19, i + 1, if (t.hour < 12) "A" else "P", Ink.AMBER)
            right(LAST, i + 1, DAY.format(t))
        }
    }

    fun weather(place: Place, w: Weather, metric: Boolean, h24: Boolean) = board {
        val (sky, block) = sky(w.code)
        header(place.name, "${w.temp.roundToInt()}°")
        block(0, 1, block)
        text(2, 1, sky)
        text(0, 2, "FEELS ${w.feels.roundToInt()}°  WIND ${w.wind.roundToInt()} ${if (metric) "KM/H" else "MPH"}")
        text(0, 3, "SUN ${time(w.sunrise, h24)} - ${time(w.sunset, h24)}")
        w.days.drop(1).take(4).forEachIndexed { i, d ->
            val row = 4 + i
            text(0, row, DAY.format(d.date), Ink.AMBER)
            block(4, row, sky(d.code).second)
            right(9, row, "${d.max.roundToInt()}°")
            right(14, row, "${d.min.roundToInt()}°", Ink.BLUE)
            text(17, row, "RAIN")
            right(LAST, row, "${d.rain}%", if (d.rain >= 50) Ink.BLUE else Ink.WHITE)
        }
    }

    /** WMO weather codes. */
    fun sky(code: Int): Pair<String, Block> = when (code) {
        0 -> "CLEAR SKY" to Block.YELLOW
        1 -> "MOSTLY CLEAR" to Block.YELLOW
        2 -> "PARTLY CLOUDY" to Block.ORANGE
        3 -> "OVERCAST" to Block.WHITE
        45, 48 -> "FOG" to Block.WHITE
        51, 53, 55, 56, 57 -> "DRIZZLE" to Block.BLUE
        61, 80 -> "LIGHT RAIN" to Block.BLUE
        63, 81 -> "RAIN" to Block.BLUE
        65, 82 -> "HEAVY RAIN" to Block.BLUE
        66, 67 -> "FREEZING RAIN" to Block.VIOLET
        71, 73, 75, 77, 85, 86 -> "SNOW" to Block.WHITE
        95, 96, 99 -> "THUNDERSTORM" to Block.RED
        else -> "UNKNOWN" to Block.WHITE
    }

    /** Columns: time 0-4, destination 6-15, line 17-22, track 23-25. */
    fun departures(station: String, zone: ZoneId, h24: Boolean, now: Instant, all: List<Train>) = board {
        header(station, "TRK")
        val next = all.filter { it.time >= now.minusSeconds(30) }.take(rows - 1)
        if (next.isEmpty()) return@board paragraph(BODY, "NO DEPARTURES FOUND")
        next.forEachIndexed { i, d ->
            val row = i + 1
            val late = d.delayMin >= 1
            text(0, row, time(d.time.atZone(zone).toLocalTime(), h24).padStart(5), if (late) Ink.RED else Ink.AMBER)
            text(6, row, d.destination, width = 10)
            if (d.cancelled) {
                text(17, row, "CANCELLED", Ink.RED)
            } else {
                text(17, row, d.line.replace(" ", ""), Ink.BLUE, width = 6)
                right(LAST, row, d.track.take(3))
            }
        }
    }

    /** The household's own day. Columns: time or weekday 0-4, title from 6, status or place on the right. */
    fun home(now: LocalDateTime, h24: Boolean, plans: List<Plan>) = board {
        header("HOME DEPARTURES", time(now.toLocalTime(), h24))
        val next = plans.mapNotNull { it.next(now) }.sortedBy { it.at }.take(rows - 1)
        if (next.isEmpty()) {
            center(3, "NOTHING PLANNED")
            center(5, "PRESS OK, THEN", Ink.BLUE)
            center(6, "CONNECT A PHONE", Ink.BLUE)
            return@board
        }
        next.forEachIndexed { i, d ->
            val row = i + 1
            val ahead = ChronoUnit.DAYS.between(now.toLocalDate(), d.at.toLocalDate())
            val status = d.status(now)
            val left = when {
                ahead > 0 -> DAY.format(d.at)
                d.allDay -> "TODAY"
                else -> time(d.at.toLocalTime(), h24).padStart(5)
            }
            text(0, row, left, if (d.delayMin > 0 && !d.cancelled) Ink.RED else Ink.AMBER)

            val title = Drum.normalize(d.plan.title)
            val note = Drum.normalize(d.plan.note)
            val (right, ink) = when (status) {
                Departure.Status.CANCELLED -> "CANCELLED" to Ink.RED

                Departure.Status.DELAYED -> "DELAYED" to Ink.RED

                Departure.Status.BOARDING -> "BOARDING" to Ink.GREEN

                Departure.Status.LAST_CALL -> "LAST CALL" to Ink.GREEN

                Departure.Status.ON_TIME -> when {
                    ahead > 6 -> "IN $ahead DAYS" to Ink.WHITE
                    note.isNotEmpty() -> note to Ink.BLUE
                    ahead > 1 -> "IN $ahead DAYS" to Ink.WHITE
                    ahead == 1L -> "TOMORROW" to Ink.WHITE
                    d.allDay -> "" to Ink.WHITE
                    else -> "ON TIME" to Ink.WHITE
                }.let { (text, ink) ->
                    // Without news, a title that needs the room is worth more. After a week the weekday says too little.
                    (if (ahead > 6 || TITLE + title.length + text.length < cols) text else "") to ink
                }
            }
            text(TITLE, row, title, width = cols - TITLE - if (right.isEmpty()) 0 else right.length + 1)
            right(LAST, row, right, ink)
        }
    }

    /** The hour in large figures, and a row of blocks that light up one by one, a stroke each. */
    fun hour(now: LocalTime, h24: Boolean, struck: Int?) = board {
        bigDigits(1, time(now, h24).padStart(5), Block.WHITE)
        if (struck == null) return@board
        val strokes = strokes(now)
        repeat(strokes) {
            // Neighbours on the drum, so that a stroke is one single flap.
            block(strokeColumn(it, strokes), 7, if (it < struck) Block.YELLOW else Block.ORANGE)
        }
    }

    fun strokes(now: LocalTime): Int = (now.hour + 11) % 12 + 1

    /** The column of stroke [i]. */
    fun strokeColumn(i: Int, strokes: Int): Int {
        val gap = if (strokes > 9) 2 else 3
        return (Board.COLS - (strokes - 1) * gap - 1) / 2 + i * gap
    }

    /** Columns: callsign 0-7, type 9-12, altitude 14-19, distance 21-25. */
    fun flights(place: Place, metric: Boolean, all: List<Aircraft>) = board {
        header("OVER ${place.name}", if (metric) "KM" else "MI")
        if (all.isEmpty()) return@board paragraph(BODY, "THE SKY IS EMPTY")
        all.take(rows - 1).forEachIndexed { i, a ->
            val row = i + 1
            text(0, row, a.callsign, Ink.AMBER, width = 8)
            text(9, row, a.type, width = 4)
            right(20, row, if (metric) "${(a.altitudeFt * 0.3048).roundToInt()}M" else "${a.altitudeFt}FT")
            right(LAST, row, (if (metric) a.distanceKm else a.distanceKm / 1.609).roundToInt().toString(), Ink.GREEN)
        }
    }

    fun news(source: String, now: LocalTime, h24: Boolean, headlines: List<String>) = headlines.map {
        board {
            header(source, time(now, h24))
            paragraph(2 until rows, it)
        }
    }

    /** Columns: home 0-3, score 5-11, away 13-16, state 18-25. */
    fun sport(league: String, zone: ZoneId, h24: Boolean, games: List<Game>): List<Board> {
        if (games.isEmpty()) {
            return listOf(
                board {
                    header(league)
                    paragraph(BODY, "NO GAMES TODAY")
                },
            )
        }
        return games.chunked(Board.ROWS - 1).map { page ->
            board {
                header(league)
                page.forEachIndexed { i, g ->
                    val row = i + 1
                    val live = g.state == Game.State.LIVE
                    val ink = if (live) Ink.GREEN else Ink.WHITE
                    text(0, row, g.home, ink, width = 4)
                    text(13, row, g.away, ink, width = 4)
                    if (g.state == Game.State.UPCOMING) {
                        center(8, row, "-")
                        val t = g.start.atZone(zone)
                        right(LAST, row, "${DAY.format(t).take(2)} ${time(t.toLocalTime(), h24)}", Ink.AMBER)
                    } else {
                        center(8, row, "${g.homeScore}-${g.awayScore}", ink)
                        right(LAST, row, g.clock.replace(" - ", " ").take(8), if (live) Ink.GREEN else Ink.AMBER)
                    }
                }
            }
        }
    }

    private fun Board.center(col: Int, row: Int, text: String, ink: Ink = Ink.WHITE) =
        text(col - (text.length - 1) / 2, row, text, ink)

    fun quotes(title: String, base: String, quotes: List<Quote>, decimals: (Double) -> Int) = board {
        header(title, base)
        quotes.take(rows - 1).forEachIndexed { i, q ->
            val row = i + 1
            text(0, row, q.symbol, Ink.AMBER, width = 5)
            right(15, row, String.format(Locale.ENGLISH, "%,.${decimals(q.price)}f", q.price))
            val change = String.format(Locale.ENGLISH, "%.1f%%", abs(q.change))
            val flat = change == "0.0%"
            val ink = when {
                flat -> Ink.WHITE;
                q.change > 0 -> Ink.GREEN;
                else -> Ink.RED
            }
            if (!flat) text(18, row, (if (q.change > 0) Drum.UP else Drum.DOWN).toString(), ink)
            right(LAST, row, change, ink)
        }
    }

    fun space(iss: Iss, home: Place?, metric: Boolean) = board {
        fun dist(km: Double) = String.format(Locale.ENGLISH, "%,d", (if (metric) km else km / 1.609).roundToInt())
        val unit = if (metric) "KM" else "MI"
        header("SPACE STATION", "LIVE")
        fun line(row: Int, name: String, value: String) {
            text(0, row, name)
            right(LAST, row, value, Ink.AMBER)
        }
        line(2, "LATITUDE", String.format(Locale.ENGLISH, "%.2f° %s", abs(iss.lat), if (iss.lat >= 0) "N" else "S"))
        line(3, "LONGITUDE", String.format(Locale.ENGLISH, "%.2f° %s", abs(iss.lon), if (iss.lon >= 0) "E" else "W"))
        line(4, "ALTITUDE", "${dist(iss.altitudeKm)} $unit")
        line(5, "SPEED", "${dist(iss.speedKmh)} $unit/H")
        line(6, "FLYING IN", if (iss.daylight) "DAYLIGHT" else "DARKNESS")
        home?.let { line(7, "FROM ${it.name}".take(15), "${dist(distanceKm(it.lat, it.lon, iss.lat, iss.lon))} $unit") }
    }

    fun history(date: LocalDate, events: List<HistoricEvent>) = events.map {
        board {
            header(DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH).format(date), it.year.toString())
            paragraph(2 until rows, it.text)
        }
    }

    /** The day counted down to. Without a date that is New Year, all of 1 January. */
    fun countdownDay(target: LocalDate?, now: ZonedDateTime): LocalDate =
        target ?: LocalDate.of(if (now.dayOfYear == 1) now.year else now.year + 1, 1, 1)

    /** Whether the countdown shows seconds: often enough to be exciting, not all day long. */
    fun countsSeconds(target: LocalDate?, now: ZonedDateTime): Boolean =
        Duration.between(now, countdownDay(target, now).atStartOfDay(now.zone)).toMillis() in 1..SECONDS_MS

    fun countdown(title: String, target: LocalDate?, now: ZonedDateTime): Board {
        val day = countdownDay(target, now)
        val left = Duration.between(now, day.atStartOfDay(now.zone))
        if (left.isNegative || left.isZero) return Finale.arrived(title, day)
        return board {
            center(0, title, Ink.AMBER)
            when {
                left.toDays() > 0 -> {
                    bigDigits(1 + 1, left.toDays().toString().takeLast(5), Block.WHITE)
                    center(7, "DAYS ${left.toHours() % 24} HOURS")
                }

                countsSeconds(target, now) -> {
                    val seconds = (left.toMillis() + 999) / 1000
                    bigDigits(2, "%02d:%02d".format(seconds / 60, seconds % 60), Block.YELLOW)
                    center(7, "MINUTES : SECONDS")
                }

                else -> {
                    // Round up, so the board reaches 00:00 exactly at midnight.
                    val minutes = (left.seconds + 59) / 60
                    bigDigits(2, "%02d:%02d".format(minutes / 60, minutes % 60), Block.YELLOW)
                    center(7, "HOURS : MINUTES")
                }
            }
        }
    }

    fun message(text: String) = board { paragraph(0 until rows, text) }

    /** Colour patterns that drift along the drum, so each step is a ripple of short flips. */
    fun art(tick: Int) = board {
        val n = Block.entries.size
        val pattern = tick / ART_STEPS % 5
        val t = tick % ART_STEPS
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val i = when (pattern) {
                    0 -> c / 2 + r + t // diagonal rainbow
                    1 -> maxOf(abs(2 * c - cols + 1) / 4, abs(2 * r - rows + 1) / 2) + t // rings
                    2 -> r + t // horizon
                    3 -> ((c / 2 + r) % 2) * 3 + t // checkerboard
                    else -> (c * 7 + r * 13 + c * r) + t // confetti
                }
                block(c, r, Block.entries[i % n])
            }
        }
    }

    private const val ART_STEPS = 6

    fun zoneOf(id: String): ZoneId = runCatching { ZoneId.of(id) }.getOrDefault(ZoneId.systemDefault())

    private val CITIES = listOf(
        "LONDON" to "Europe/London",
        "NEW YORK" to "America/New_York",
        "LOS ANGELES" to "America/Los_Angeles",
        "DUBAI" to "Asia/Dubai",
        "TOKYO" to "Asia/Tokyo",
        "SYDNEY" to "Australia/Sydney",
        "AUCKLAND" to "Pacific/Auckland",
    )
}
