package io.github.nickhartjes.clatterboard.modes

import io.github.nickhartjes.clatterboard.Settings
import io.github.nickhartjes.clatterboard.SettingsStore
import io.github.nickhartjes.clatterboard.audio.Volume
import io.github.nickhartjes.clatterboard.board.Board
import io.github.nickhartjes.clatterboard.board.FlapSpeed
import io.github.nickhartjes.clatterboard.board.Ink
import io.github.nickhartjes.clatterboard.data.Place
import io.github.nickhartjes.clatterboard.data.Sources
import io.github.nickhartjes.clatterboard.data.Station
import io.github.nickhartjes.clatterboard.ui.Picture
import io.github.nickhartjes.clatterboard.ui.Style
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** Decides what is on the board: runs the current mode, pages through it and rotates to the next. */
class Conductor(private val store: SettingsStore, private val show: (Picture) -> Unit) {
    private val sources = Sources()
    private val page = IntArray(Mode.entries.size)

    /** Bumped on manual navigation, which restarts the current mode's time on the board. */
    private val nudge = MutableStateFlow(0)

    suspend fun run() {
        combine(store.flow, nudge) { s, n ->
            // Sound, speed, style and updates do not change what is shown, so they must not restart the mode.
            s.copy(
                volume = Volume.OFF,
                speed = FlapSpeed.STATION,
                screensaverSound = false,
                style = Style.SLATE,
                autoUpdate = true,
            ) to
                n
        }.distinctUntilChanged().collectLatest { (s, _) -> play(s) }
    }

    fun select(mode: Mode) {
        store.update { it.copy(mode = mode) }
        nudge.value++
    }

    fun step(direction: Int) = select(neighbour(store.value.mode, direction, Mode.entries.toSet()))

    fun turnPage(direction: Int) {
        // play() already points at the page after the visible one.
        page[store.value.mode.ordinal] += if (direction > 0) 0 else -2
        nudge.value++
    }

    private suspend fun play(s: Settings) {
        val started = System.currentTimeMillis()
        while (true) {
            val m = s.mode
            var failed = false
            val pages = try {
                if (m == Mode.FLIP_CLOCK) {
                    listOf(Picture.Clock(Layouts.flipClock(ZonedDateTime.now(), s.hour24, s.clockSeconds)))
                } else {
                    build(s).map(Picture::Text)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
                listOf(Picture.Text(offline(m)))
            }
            val index = page[m.ordinal]
            show(pages[Math.floorMod(index, pages.size)])
            page[m.ordinal] = if (m == Mode.ART || pages.size > 1) index + 1 else 0

            val now = System.currentTimeMillis()
            // Clock-like modes change exactly on the minute or second.
            var wait = when {
                m == Mode.FLIP_CLOCK && s.clockSeconds -> 1000 - now % 1000
                m.tickMs == 60_000L -> 60_000 - now % 60_000
                else -> m.tickMs
            }
            if (failed) wait = 10_000

            val canRotate = s.rotateSeconds > 0 && s.rotation.any { it != m }
            if (canRotate) {
                val left = started + s.rotateSeconds * 1000L - now
                if (left <= wait) {
                    delay(left.coerceAtLeast(if (failed) 5_000 else 0))
                    // Changes the settings flow, which cancels this call and starts the next mode.
                    store.update { it.copy(mode = neighbour(m, 1, s.rotation)) }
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

            Mode.COUNTDOWN -> listOf(Layouts.countdown(s.countdownTitle, s.countdownDate, now))

            Mode.MESSAGE -> listOf(Layouts.message(s.message))

            Mode.ART -> listOf(Layouts.art(Math.floorMod(page[Mode.ART.ordinal], 30)))
        }
    }

    /** Without a chosen city, the TV's own time zone gives a sensible first guess. */
    private suspend fun place(s: Settings): Place = s.place ?: run {
        val guess = ZoneId.systemDefault().id.substringAfterLast('/').replace('_', ' ')
        val found = sources.findPlace(guess) ?: sources.findPlace("London") ?: error("No location")
        store.update { if (it.place == null) it.copy(place = found) else it }
        found
    }

    private suspend fun station(s: Settings): Station = s.station ?: run {
        val found = sources.findStation(place(s).name) ?: error("No station")
        store.update { if (it.station == null) it.copy(station = found) else it }
        found
    }

    suspend fun findPlace(query: String) = sources.findPlace(query)
    suspend fun findStation(query: String) = sources.findStation(query)

    private fun offline(mode: Mode) = Board().apply {
        text(0, 0, mode.label, Ink.AMBER)
        center(3, "NO LIVE DATA")
        center(4, "RETRYING", Ink.RED)
    }

    companion object {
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
