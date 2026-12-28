package io.github.nickhartjes.clatterboard

import io.github.nickhartjes.clatterboard.data.Cached
import io.github.nickhartjes.clatterboard.data.Game
import io.github.nickhartjes.clatterboard.data.Parse
import io.github.nickhartjes.clatterboard.data.Place
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SourcesTest {
    @Test fun rssTitles() {
        val xml = "<rss><channel><title>Feed</title><item><title><![CDATA[ One & two ]]></title></item>" +
            "<item><title>B</title></item></channel></rss>"
        assertEquals(listOf("One & two", "B"), Parse.rss(xml.toByteArray()))
    }

    @Test fun departureDelay() {
        val d = Parse.departures(
            """{"stopTimes":[{"place":{"departure":"2026-12-28T18:19:00Z","scheduledDeparture":"2026-12-28T18:17:00Z","track":"7a","cancelled":false},"headsign":"Enkhuizen","displayName":"IC29","realTime":true,"cancelled":false}]}""",
        ).single()
        assertEquals(2, d.delayMin)
        assertEquals("7a", d.track)
    }

    @Test fun sameTrainFromTwoTimetablesIsShownOnce() {
        fun d(to: String, line: String, track: String) =
            """{"place":{"departure":"2026-12-28T19:01:00Z","scheduledDeparture":"2026-12-28T19:01:00Z"$track},"headsign":"$to","displayName":"$line"}"""
        val list = Parse.departures(
            """{"stopTimes":[${d("Nauen", "RB10", "")},${d("Nauen, Bahnhof", "RB10 (62078)", ",\"track\":\"3\"")},${d(
                "Leipzig Hbf",
                "RB10",
                "",
            )}]}""",
        )
        assertEquals(listOf("3" to "RB10", "" to "RB10"), list.map { it.track to it.line })
    }

    @Test fun aircraftOnTheGroundAreIgnored() {
        val a =
            Parse.aircraft(
                """{"ac":[{"flight":"KLM1  ","t":"B738","alt_baro":3000,"dst":10},{"flight":"KLM2","alt_baro":"ground","dst":1},{"alt_baro":9000}]}""",
            )
        assertEquals(listOf("KLM1"), a.map { it.callsign })
        assertEquals(18.52, a[0].distanceKm, 0.001)
    }

    @Test fun currencyChangeComparesWithPreviousDay() {
        val q =
            Parse
                .currencies("""{"rates":{"2026-12-28":{"USD":1.1},"2026-12-24":{"USD":1.0},"2026-12-23":{"USD":5}}}""")
                .single()
        assertEquals(10.0, q.change, 1e-9)
    }

    @Test fun liveGamesComeFirst() {
        fun g(name: String, state: String) =
            """{"date":"2026-12-29T19:30Z","status":{"type":{"state":"$state","shortDetail":"67'"}},"competitions":[{"competitors":[{"homeAway":"home","score":"1","team":{"abbreviation":"$name"}},{"homeAway":"away","score":"0","team":{"abbreviation":"X"}}]}]}"""
        val games = Parse.games("""{"events":[${g("A", "pre")},${g("B", "in")}]}""")
        assertEquals(listOf("B", "A"), games.map { it.home })
        assertEquals(Game.State.LIVE, games[0].state)
    }

    @Test fun cityNameFindsTheBusiestStationWithTrains() {
        fun s(name: String, mode: String, imp: Double) =
            """{"type":"STOP","id":"$name","name":"$name","tz":"Europe/Amsterdam","importance":$imp,"modes":["$mode"]}"""
        val json = "[${s("Amsterdam, Dam", "TRAM", 0.9)},${s("Amsterdam Zuid", "REGIONAL_RAIL", 0.02)},${s(
            "Amsterdam Centraal",
            "LONG_DISTANCE",
            0.05,
        )},${s("Rotterdam", "LONG_DISTANCE", 0.8)}]"
        assertEquals("Amsterdam Centraal", Parse.station(json, "Amsterdam")?.name)
        assertEquals("Amsterdam Zuid", Parse.station(json, "amsterdam zuid")?.name)
    }

    @Test fun cityOnlyGetsAStationNearby() {
        val json = """[{"type":"STOP","id":"uk","name":"Long Barnaby","lat":51.29,"lon":-2.48,"modes":["BUS"]}]"""
        assertEquals("Long Barnaby", Parse.station(json, "Long")?.name)
        assertEquals(
            null,
            Parse.station(json, "Longyearbyen", Place("Longyearbyen", 78.22, 15.65, "Arctic/Longyearbyen")),
        )
        assertEquals("uk", Parse.station(json, "Bath", Place("Bath", 51.38, -2.36, "Europe/London"))?.id)
    }

    @Test fun cacheServesOldDataOnlyForAWhile() = runBlocking {
        var now = 0L
        var fail = false
        var loads = 0
        val c = Cached<Unit, Int>(100, 60_000, { now }) {
            loads++
            if (fail) error("down") else loads
        }
        assertEquals(1, c.get(Unit))
        now = 50
        assertEquals(1, c.get(Unit))
        now = 200
        fail = true
        assertEquals(1, c.get(Unit))
        assertEquals(1, c.get(Unit))
        assertEquals("a failure is not retried at once", 2, loads)
        now = 70_000
        assertThrows(IllegalStateException::class.java) { runBlocking { c.get(Unit) } }
        fail = false
        now = 100_000
        assertEquals(4, c.get(Unit))
    }
}
