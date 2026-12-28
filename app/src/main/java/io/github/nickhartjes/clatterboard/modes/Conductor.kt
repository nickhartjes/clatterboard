package io.github.nickhartjes.clatterboard.modes

import io.github.nickhartjes.clatterboard.Chime
import io.github.nickhartjes.clatterboard.Night
import io.github.nickhartjes.clatterboard.Settings
import io.github.nickhartjes.clatterboard.SettingsStore
import io.github.nickhartjes.clatterboard.audio.Volume
import io.github.nickhartjes.clatterboard.board.Board
import io.github.nickhartjes.clatterboard.board.FlapSpeed
import io.github.nickhartjes.clatterboard.board.Ink
import io.github.nickhartjes.clatterboard.data.Place
import io.github.nickhartjes.clatterboard.data.Sources
import io.github.nickhartjes.clatterboard.data.Station
import io.github.nickhartjes.clatterboard.phone.Note
import io.github.nickhartjes.clatterboard.ui.Picture
import io.github.nickhartjes.clatterboard.ui.Style
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/** Decides what is on the board: runs the current mode, pages through it and rotates to the next. */
class Conductor(
    private val store: SettingsStore,
    /** A message sent from a phone, which goes before everything else until its time is up. */
    private val note: MutableStateFlow<Note?>,
    private val show: (Picture) -> Unit,
) {
    private val sources = Sources()
    private val page = IntArray(Mode.entries.size)

    /** Until when a mode without data is left out of the rotation. */
    private val restsUntil = LongArray(Mode.entries.size)

    /** Bumped on manual navigation, which restarts the current mode's time on the board. */
    private val nudge = MutableStateFlow(0)

    /** The hour being struck. */
    private val hour = MutableStateFlow<ZonedDateTime?>(null)

    /** The end of a countdown, being celebrated. */
    private val finale = MutableStateFlow<Celebration?>(null)

    suspend fun run() = coroutineScope {
        launch { watchTheHour() }
        launch { watchTheCountdown() }
        combine(store.flow, nudge, hour, note, finale) { s, n, hour, note, finale ->
            // These run to their end, whatever is changed in the settings meanwhile.
            if (finale != null) return@combine Turn(n, finale = finale)
            if (hour != null) return@combine Turn(n, hour = hour)
            if (note != null) return@combine Turn(n, note = note)
            // Sound, speed, style and updates do not change what is shown, so they must not restart the mode.
            Turn(
                n,
                s.copy(
                    volume = Volume.OFF,
                    speed = FlapSpeed.STATION,
                    screensaverSound = false,
                    style = Style.SLATE,
                    night = Night.OFF,
                    autoUpdate = true,
                    chime = Chime.OFF,
                    stickyFlap = true,
                    phoneToken = "",
                ),
            )
        }.distinctUntilChanged().collectLatest {
            when {
                it.finale != null -> {
                    celebrate(it.finale)
                    finale.value = null
                }

                it.hour != null -> {
                    strike(it.hour)
                    hour.value = null
                }

                it.note != null -> {
                    show(Picture.Text(Layouts.message(it.note.text)))
                    delay(it.note.until - System.currentTimeMillis())
                    note.compareAndSet(it.note, null)
                }

                it.settings != null -> play(it.settings)
            }
        }
    }

    /** What the board is busy with: exactly one of these. */
    private data class Turn(
        val nudge: Int,
        val settings: Settings? = null,
        val hour: ZonedDateTime? = null,
        val note: Note? = null,
        val finale: Celebration? = null,
    )

    /** [zero] is the moment itself, in milliseconds on the system clock. */
    private data class Celebration(val zero: Long, val title: String, val day: LocalDate)

    private suspend fun watchTheCountdown() {
        var done: LocalDate? = null
        while (true) {
            val s = store.value
            val now = ZonedDateTime.now()
            val day = Layouts.countdownDay(s.countdownDate, now)
            val zero = day.atStartOfDay(now.zone).toInstant().toEpochMilli()
            val left = zero - System.currentTimeMillis()
            val wanted = s.mode == Mode.COUNTDOWN || (s.rotating && Mode.COUNTDOWN in s.rotation)
            // Only once: whoever ends it with the remote does not want it back.
            if (left in 1..Finale.LEAD_MS && wanted && day != done && finale.value == null) {
                done = day
                finale.value = Celebration(zero, s.countdownTitle, day)
            }
            // In short waits, so that it follows when the clock or the date is set.
            delay(if (left > Finale.LEAD_MS) (left - Finale.LEAD_MS).coerceAtMost(10_000) else 1_000)
        }
    }

    /** Shows the end of the countdown now, from a few seconds before it. */
    fun rehearse() {
        val s = store.value
        val day = Layouts.countdownDay(s.countdownDate, ZonedDateTime.now())
        finale.value = Celebration(System.currentTimeMillis() + REHEARSAL_MS, s.countdownTitle, day)
    }

    private suspend fun celebrate(c: Celebration) {
        val from = System.currentTimeMillis() - c.zero - 1_000
        for (cue in Finale.script(c.title, c.day)) {
            if (cue.at < from) continue // it began late
            delay(c.zero + cue.at - System.currentTimeMillis())
            show(Picture.Festive(cue.picture))
        }
        delay(5_000)
    }

    private suspend fun watchTheHour() {
        while (true) {
            val next = ZonedDateTime.now().truncatedTo(ChronoUnit.HOURS).plusHours(1)
            // In short waits, so that it follows when the clock is set.
            while (true) {
                val left = Duration.between(ZonedDateTime.now(), next).toMillis()
                if (left <= 0 || left > HOUR_MS) break
                delay(left.coerceAtMost(30_000))
            }
            val now = ZonedDateTime.now()
            val s = store.value
            val late = Duration.between(next, now).toMillis()
            if (late !in 0..5_000 || finale.value != null || s.chime == Chime.OFF ||
                s.night.covers(now.toLocalTime())
            ) {
                continue
            }
            // The flip clock keeps running and turns by itself; it only gets the strokes.
            if (s.mode != Mode.FLIP_CLOCK || note.value != null) {
                hour.value = now
            } else if (s.chime == Chime.STRIKES) {
                delay(1_500)
                strokes(now.toLocalTime()) { null }
            }
        }
    }

    private suspend fun strike(now: ZonedDateTime) {
        val s = store.value
        val time = now.toLocalTime()
        val strikes = s.chime == Chime.STRIKES
        show(Picture.Sweep(Layouts.hour(time, s.hour24, if (strikes) 0 else null)))
        delay(5_400)
        if (strikes) strokes(time) { Layouts.hour(time, s.hour24, it) }
        delay(1_500)
    }

    private suspend fun strokes(time: LocalTime, board: (Int) -> Board?) {
        val n = Layouts.strokes(time)
        repeat(n) {
            show(Picture.Stroke(board(it + 1), Layouts.strokeColumn(it, n) / (Board.COLS - 1f)))
            delay(1_150)
        }
    }

    /** Whoever has the remote decides: this ends a message, the striking of the hour or the fireworks. */
    private fun interrupt() {
        finale.value = null
        hour.value = null
        note.value = null
        nudge.value++
    }

    fun select(mode: Mode) {
        store.update { it.copy(mode = mode) }
        interrupt()
    }

    /** Shows [mode] and leaves it there. */
    fun stayOn(mode: Mode) {
        store.update { it.copy(mode = mode, rotating = false) }
        interrupt()
    }

    fun step(direction: Int) = select(neighbour(store.value.mode, direction, Mode.entries.toSet()))

    fun turnPage(direction: Int) {
        finale.value = null
        // play() already points at the page after the visible one.
        page[store.value.mode.ordinal] += if (direction > 0) 0 else -2
        nudge.value++
    }

    private suspend fun play(s: Settings) {
        val started = System.currentTimeMillis()
        while (true) {
            val m = s.mode
            var retry = 0L // set when there is nothing to show
            val seconds = m == Mode.COUNTDOWN &&
                Layouts.countsSeconds(s.countdownDate, ZonedDateTime.now().plus(Finale.SNAP_MS, ChronoUnit.MILLIS))
            val pages = try {
                if (m == Mode.FLIP_CLOCK) {
                    listOf(Picture.Clock(Layouts.flipClock(ZonedDateTime.now(), s.hour24, s.clockSeconds)))
                } else if (seconds) {
                    build(s).map { Picture.Snap(it) }
                } else {
                    build(s).map(Picture::Text)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: NoStation) {
                // Trying again will not help; choosing a station restarts this mode.
                retry = NO_STATION_RETRY_MS
                listOf(Picture.Text(noStation(m, e.city)))
            } catch (_: Exception) {
                retry = RETRY_MS
                listOf(Picture.Text(offline(m)))
            }
            val index = page[m.ordinal]
            show(pages[Math.floorMod(index, pages.size)])
            page[m.ordinal] = if (m == Mode.ART || pages.size > 1) index + 1 else 0

            val now = System.currentTimeMillis()
            // Clock-like modes change exactly on the minute or second.
            var wait = when {
                seconds -> 1000 - (now + Finale.SNAP_MS) % 1000
                m == Mode.FLIP_CLOCK && s.clockSeconds -> 1000 - now % 1000
                m.tickMs == 60_000L -> 60_000 - now % 60_000
                else -> m.tickMs
            }
            if (retry > 0) wait = retry
            restsUntil[m.ordinal] = if (retry > 0) now + REST_MS else 0

            val next = if (s.rotating) {
                next(m, s.rotation) {
                    restsUntil[it.ordinal] > now || (it == Mode.HOME && !hasPlans(s))
                }
            } else {
                m
            }
            if (next != m) {
                val left = if (retry > 0) ERROR_MS else started + s.rotateSeconds * 1000L - now
                if (left <= wait) {
                    delay(left.coerceAtLeast(0))
                    // Changes the settings flow, which cancels this call and starts the next mode.
                    store.update { it.copy(mode = next) }
                }
            }
            delay(wait)
        }
    }

    private suspend fun build(s: Settings): List<Board> {
        val now = ZonedDateTime.now()
        return when (s.mode) {
            Mode.FLIP_CLOCK -> error("Not a board")

            Mode.CLOCK -> listOf(Layouts.clock(now, s.hour24, s.clockColor))

            Mode.WORLD -> listOf(Layouts.world(Instant.now(), s.place, s.hour24))

            Mode.WEATHER -> place(s).let {
                listOf(Layouts.weather(it, sources.weather.get(it to s.metric), s.metric, s.hour24))
            }

            Mode.DEPARTURES -> station(s).let {
                val list = sources.departures.get(it to s.trainsOnly)
                listOf(Layouts.departures(it.name, Layouts.zoneOf(it.zone), s.hour24, Instant.now(), list))
            }

            Mode.HOME -> listOf(Layouts.home(now.toLocalDateTime(), s.hour24, s.plans))

            Mode.FLIGHTS -> place(s).let { listOf(Layouts.flights(it, s.metric, sources.aircraft.get(it))) }

            Mode.NEWS -> Layouts.news(s.feed.label, now.toLocalTime(), s.hour24, sources.news.get(s.feed))

            Mode.SPORT -> Layouts.sport(s.league.label, ZoneId.systemDefault(), s.hour24, sources.games.get(s.league))

            Mode.CRYPTO -> listOf(
                Layouts.quotes("CRYPTO", s.currency, sources.crypto.get(s.currency)) {
                    if (it >= 1000) {
                        0
                    } else if (it >= 1) {
                        2
                    } else {
                        4
                    }
                },
            )

            Mode.CURRENCIES -> listOf(
                Layouts.quotes("1 ${s.currency} IS", "RATE", sources.currencies.get(s.currency)) {
                    if (it >= 100) 2 else 4
                },
            )

            Mode.SPACE -> listOf(Layouts.space(sources.iss.get(Unit), s.place, s.metric))

            Mode.HISTORY -> LocalDate.now().let { Layouts.history(it, sources.history.get(it)) }

            Mode.COUNTDOWN -> now.plus(Finale.SNAP_MS, ChronoUnit.MILLIS).let { soon ->
                // Seconds are shown early, to be right when the flaps have landed.
                val at = if (Layouts.countsSeconds(s.countdownDate, soon)) soon else now
                listOf(Layouts.countdown(s.countdownTitle, s.countdownDate, at))
            }

            Mode.MESSAGE -> listOf(Layouts.message(s.message))

            Mode.ART -> listOf(Layouts.art(Math.floorMod(page[Mode.ART.ordinal], 30)))
        }
    }

    private fun hasPlans(s: Settings) = LocalDateTime.now().let { now -> s.plans.any { it.next(now) != null } }

    /** Without a chosen city, the TV's own time zone gives a sensible first guess. */
    private suspend fun place(s: Settings): Place = s.place ?: run {
        val guess = ZoneId.systemDefault().id.substringAfterLast('/').replace('_', ' ')
        val found = sources.findPlace(guess) ?: sources.findPlace("London") ?: error("No location")
        store.update { if (it.place == null) it.copy(place = found) else it }
        found
    }

    private suspend fun station(s: Settings): Station = s.station ?: run {
        val found = place(s).let { sources.findStation(it.name, near = it) ?: throw NoStation(it.name) }
        store.update { if (it.station == null) it.copy(station = found) else it }
        found
    }

    suspend fun findPlace(query: String) = sources.findPlace(query)
    suspend fun findStation(query: String, near: Place? = null) = sources.findStation(query, near)

    private fun offline(mode: Mode) = Board().apply {
        text(0, 0, mode.label, Ink.AMBER)
        center(3, "NO LIVE DATA")
        center(4, "RETRYING", Ink.RED)
    }

    private class NoStation(val city: String) : Exception("No station in $city")

    private fun noStation(mode: Mode, city: String) = Board().apply {
        text(0, 0, mode.label, Ink.AMBER)
        center(2, "NO STATION FOUND FOR")
        center(3, city.uppercase().take(Board.COLS))
        center(5, "PRESS OK AND CHOOSE ONE", Ink.BLUE)
        center(6, "UNDER LIVE DATA", Ink.BLUE)
    }

    companion object {
        private const val HOUR_MS = 60 * 60_000L
        private const val REHEARSAL_MS = 14_000L
        private const val RETRY_MS = 10_000L
        private const val NO_STATION_RETRY_MS = 10 * 60_000L

        /** How long an error stays on a rotating board, and how long that mode then sits out. */
        private const val ERROR_MS = 10_000L
        private const val REST_MS = 5 * 60_000L

        /** The mode after [from] in the rotation, passing over those [resting]; [from] if there is none. */
        fun next(from: Mode, rotation: Set<Mode>, resting: (Mode) -> Boolean): Mode =
            neighbour(from, 1, rotation.filterNot { it != from && resting(it) }.toSet())

        fun neighbour(from: Mode, direction: Int, among: Set<Mode>): Mode {
            val all = Mode.entries
            for (i in 1..all.size) {
                val m = all[Math.floorMod(from.ordinal + i * direction, all.size)]
                if (m in among) return m
            }
            return from
        }
    }
}
