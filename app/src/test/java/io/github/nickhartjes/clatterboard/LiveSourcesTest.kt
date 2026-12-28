package io.github.nickhartjes.clatterboard

import io.github.nickhartjes.clatterboard.data.Http
import io.github.nickhartjes.clatterboard.data.League
import io.github.nickhartjes.clatterboard.data.NewsFeed
import io.github.nickhartjes.clatterboard.data.Place
import io.github.nickhartjes.clatterboard.data.Sources
import io.github.nickhartjes.clatterboard.update.Release
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Runs the real parsers on real answers, to notice when a service changes or stops. Only with `-Plive`. */
class LiveSourcesTest {
    private val amsterdam = Place("Amsterdam", 52.37, 4.89, "Europe/Amsterdam")

    /** Three attempts, so that one hiccup does not raise the alarm. */
    private fun <T> live(ask: suspend (Sources) -> T): T = runBlocking {
        repeat(2) { attempt ->
            runCatching { ask(Sources()) }.onSuccess { return@runBlocking it }
            delay((attempt + 1) * 10_000L)
        }
        ask(Sources())
    }

    @Test fun weather() = assertEquals(5, live { it.weather.get(amsterdam to true) }.days.size)

    @Test fun place() = assertEquals("Amsterdam", live { it.findPlace("Amsterdam") }?.name)

    @Test fun departures() {
        val list = live { sources ->
            val station = sources.findStation("Amsterdam", near = amsterdam) ?: error("No station")
            sources.departures.get(station to false)
        }
        assertTrue(list.isNotEmpty())
        assertTrue(list.any { it.destination.isNotEmpty() && it.line.isNotEmpty() })
    }

    @Test fun news() {
        val broken = NewsFeed.entries.filter { feed -> runCatching { live { it.news.get(feed) } }.isFailure }
        assertEquals(emptyList<NewsFeed>(), broken)
    }

    @Test fun sport() {
        // Out of season a league has no games, but its answer still has to make sense.
        val broken = League.entries.filter { league -> runCatching { live { it.games.get(league) } }.isFailure }
        assertEquals(emptyList<League>(), broken)
    }

    @Test fun aircraft() = assertTrue(live { it.aircraft.get(amsterdam) }.all { it.distanceKm < 150 })

    @Test fun spaceStation() = assertTrue(live { it.iss.get(Unit) }.altitudeKm in 300.0..500.0)

    @Test fun crypto() = assertEquals(Sources.COINS.split(',').size, live { it.crypto.get("EUR") }.size)

    @Test fun currencies() = assertEquals(Sources.CURRENCIES.size - 1, live { it.currencies.get("EUR") }.size)

    @Test fun history() = assertTrue(live { it.history.get(LocalDate.now()) }.isNotEmpty())

    @Test fun update() {
        val release =
            live { Release.parse(Http.text("https://api.github.com/repos/nickhartjes/clatterboard/releases/latest")) }
        assertNotNull(release?.sha256)
    }
}
