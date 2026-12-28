package io.github.nickhartjes.clatterboard.data

import org.json.JSONArray
import org.json.JSONObject
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class Place(val name: String, val lat: Double, val lon: Double, val zone: String)
data class Station(val id: String, val name: String, val zone: String)

data class Weather(
    val temp: Double,
    val feels: Double,
    val humidity: Int,
    val wind: Double,
    val code: Int,
    val days: List<Day>,
    val sunrise: LocalTime,
    val sunset: LocalTime,
) {
    data class Day(val date: LocalDate, val code: Int, val max: Double, val min: Double, val rain: Int)
}

data class Departure(
    val time: Instant,
    val delayMin: Long,
    val destination: String,
    val line: String,
    val track: String,
    val live: Boolean,
    val cancelled: Boolean,
)

data class Aircraft(val callsign: String, val type: String, val altitudeFt: Int, val distanceKm: Double)
data class Iss(val lat: Double, val lon: Double, val altitudeKm: Double, val speedKmh: Double, val daylight: Boolean)
data class Quote(val symbol: String, val price: Double, val change: Double)
data class Game(
    val home: String,
    val away: String,
    val homeScore: String,
    val awayScore: String,
    val state: State,
    val start: Instant,
    val clock: String,
) {
    enum class State { UPCOMING, LIVE, FINISHED }
}
data class HistoricEvent(val year: Int, val text: String)

enum class NewsFeed(val label: String, val url: String) {
    BBC("BBC WORLD", "https://feeds.bbci.co.uk/news/world/rss.xml"),
    BBC_TECH("BBC TECHNOLOGY", "https://feeds.bbci.co.uk/news/technology/rss.xml"),
    NOS("NOS NIEUWS", "https://feeds.nos.nl/nosnieuwsalgemeen"),
    NOS_SPORT("NOS SPORT", "https://feeds.nos.nl/nossportalgemeen"),
    GUARDIAN("THE GUARDIAN", "https://www.theguardian.com/world/rss"),
    HACKER_NEWS("HACKER NEWS", "https://news.ycombinator.com/rss"),
}

enum class League(val label: String, val path: String) {
    EREDIVISIE("EREDIVISIE", "soccer/ned.1"),
    PREMIER_LEAGUE("PREMIER LEAGUE", "soccer/eng.1"),
    CHAMPIONS_LEAGUE("CHAMPIONS LEAGUE", "soccer/uefa.champions"),
    LA_LIGA("LA LIGA", "soccer/esp.1"),
    BUNDESLIGA("BUNDESLIGA", "soccer/ger.1"),
    NBA("NBA", "basketball/nba"),
    NFL("NFL", "football/nfl"),
    NHL("NHL", "hockey/nhl"),
}

private const val SECOND = 1000L
private const val MINUTE = 60 * SECOND
private const val HOUR = 60 * MINUTE

/** Every live feed, each with its own refresh rate. None of them needs an account or key. */
class Sources {
    val weather = Cached<Pair<Place, Boolean>, Weather>(10 * MINUTE, 3 * HOUR) { (p, metric) ->
        val units = if (metric) "" else "&temperature_unit=fahrenheit&wind_speed_unit=mph"
        Parse.weather(
            Http.text(
                "https://api.open-meteo.com/v1/forecast?latitude=${p.lat}&longitude=${p.lon}" +
                    "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,wind_speed_10m" +
                    "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                    ",sunrise,sunset" +
                    "&timezone=auto&forecast_days=5$units",
            ),
        )
    }

    val news = Cached<NewsFeed, List<String>>(5 * MINUTE, 6 * HOUR) { Parse.rss(Http.get(it.url)) }

    val departures = Cached<Pair<Station, Boolean>, List<Departure>>(30 * SECOND, 5 * MINUTE) { (s, railOnly) ->
        val filter = if (railOnly) "&mode=$RAIL" else ""
        Parse.departures(
            Http.text("https://api.transitous.org/api/v1/stoptimes?stopId=${Http.enc(s.id)}&n=30$filter"),
        )
    }

    val aircraft = Cached<Place, List<Aircraft>>(15 * SECOND, 2 * MINUTE) {
        Parse.aircraft(Http.text("https://api.adsb.lol/v2/point/${it.lat}/${it.lon}/60"))
    }

    val iss = Cached<Unit, Iss>(9 * SECOND, MINUTE) {
        Parse.iss(Http.text("https://api.wheretheiss.at/v1/satellites/25544"))
    }

    val crypto = Cached<String, List<Quote>>(90 * SECOND, 30 * MINUTE) {
        Parse.crypto(
            Http.text("https://api.coingecko.com/api/v3/coins/markets?vs_currency=${it.lowercase()}&ids=$COINS"),
        )
    }

    val currencies = Cached<String, List<Quote>>(HOUR, 48 * HOUR) { base ->
        val symbols = CURRENCIES.filter { it != base }.joinToString(",")
        val since = LocalDate.now().minusDays(10)
        Parse.currencies(Http.text("https://api.frankfurter.dev/v1/$since..?base=$base&symbols=$symbols"))
    }

    val games = Cached<League, List<Game>>(30 * SECOND, 10 * MINUTE) {
        Parse.games(Http.text("https://site.api.espn.com/apis/site/v2/sports/${it.path}/scoreboard"))
    }

    val history = Cached<LocalDate, List<HistoricEvent>>(24 * HOUR, 48 * HOUR) {
        Parse.history(
            Http.text(
                "https://en.wikipedia.org/api/rest_v1/feed/onthisday/selected/%02d/%02d".format(
                    it.monthValue,
                    it.dayOfMonth,
                ),
            ),
        )
    }

    suspend fun findPlace(query: String): Place? = Parse.place(
        Http.text("https://geocoding-api.open-meteo.com/v1/search?count=1&language=en&name=${Http.enc(query)}"),
    )

    /** With [near], only stations of that city count, however well another name matches. */
    suspend fun findStation(query: String, near: Place? = null): Station? = Parse.station(
        Http.text("https://api.transitous.org/api/v1/geocode?type=STOP&text=${Http.enc(query)}"),
        query,
        near,
    )

    companion object {
        const val RAIL = "HIGHSPEED_RAIL,LONG_DISTANCE,NIGHT_RAIL,REGIONAL_FAST_RAIL,REGIONAL_RAIL"
        const val COINS = "bitcoin,ethereum,solana,ripple,cardano,dogecoin,litecoin"
        val CURRENCIES = listOf("EUR", "USD", "GBP", "JPY", "CHF", "AUD", "CAD", "CNY")
    }
}

/** Turns raw answers into data. No networking here, so all of it is unit tested. */
object Parse {
    fun weather(json: String): Weather {
        val root = JSONObject(json)
        val now = root.getJSONObject("current")
        val d = root.getJSONObject("daily")
        val dates = d.getJSONArray("time")
        return Weather(
            temp = now.getDouble("temperature_2m"),
            feels = now.getDouble("apparent_temperature"),
            humidity = now.getInt("relative_humidity_2m"),
            wind = now.getDouble("wind_speed_10m"),
            code = now.getInt("weather_code"),
            days = (0 until dates.length()).map {
                Weather.Day(
                    LocalDate.parse(dates.getString(it)),
                    d.getJSONArray("weather_code").getInt(it),
                    d.getJSONArray("temperature_2m_max").getDouble(it),
                    d.getJSONArray("temperature_2m_min").getDouble(it),
                    d.getJSONArray("precipitation_probability_max").optInt(it, 0),
                )
            },
            sunrise = LocalTime.parse(d.getJSONArray("sunrise").getString(0).substringAfter('T')),
            sunset = LocalTime.parse(d.getJSONArray("sunset").getString(0).substringAfter('T')),
        )
    }

    fun rss(xml: ByteArray): List<String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(ByteArrayInputStream(xml))
        val items = doc.getElementsByTagName("item")
        return (0 until items.length).mapNotNull {
            val title = (items.item(it) as Element).getElementsByTagName("title").item(0)
            title?.textContent?.trim()?.takeIf(String::isNotEmpty)
        }.take(15).ifEmpty { error("Feed has no items") }
    }

    fun departures(json: String): List<Departure> = JSONObject(json).getJSONArray("stopTimes").objects().mapNotNull {
        val place = it.getJSONObject("place")
        val time = place.optString("departure").ifEmpty { return@mapNotNull null }
        val planned = Instant.parse(place.optString("scheduledDeparture").ifEmpty { time })
        Departure(
            time = Instant.parse(time),
            delayMin = (Instant.parse(time).epochSecond - planned.epochSecond) / 60,
            destination = it.optString("headsign"),
            line = it.optString("displayName").ifEmpty { it.optString("routeShortName") }.substringBefore(" ("),
            track = place.optString("track"),
            live = it.optBoolean("realTime"),
            cancelled =
            it.optBoolean("cancelled") || it.optBoolean("tripCancelled") || place.optBoolean("cancelled"),
        )
    }
        // Overlapping timetables list some trains twice, with slightly different names.
        .sortedBy { it.track.isEmpty() }
        .distinctBy { d ->
            Triple(d.time.epochSecond / 60 - d.delayMin, d.line, d.destination.takeWhile(Char::isLetter))
        }
        .sortedBy { it.time }.toList()

    fun aircraft(json: String): List<Aircraft> = JSONObject(json).getJSONArray("ac").objects().mapNotNull {
        val flight = it.optString("flight").trim()
        val altitude = it.optInt("alt_baro", -1) // the text "ground" when parked or taxiing
        if (flight.isEmpty() || altitude < 0) return@mapNotNull null
        Aircraft(flight, it.optString("t"), altitude, it.optDouble("dst", 0.0) * 1.852)
    }.sortedBy { it.distanceKm }.toList()

    fun iss(json: String): Iss = JSONObject(json).let {
        Iss(
            it.getDouble("latitude"),
            it.getDouble("longitude"),
            it.getDouble("altitude"),
            it.getDouble("velocity"),
            it.optString("visibility") == "daylight",
        )
    }

    fun crypto(json: String): List<Quote> = JSONArray(json).objects().map {
        Quote(
            it.getString("symbol").uppercase(),
            it.getDouble("current_price"),
            it.optDouble("price_change_percentage_24h", 0.0),
        )
    }.toList()

    /** Latest reference rate of each currency, with the change since the previous banking day. */
    fun currencies(json: String): List<Quote> {
        val rates = JSONObject(json).getJSONObject("rates")
        val days = rates.keys().asSequence().sorted().toList()
        val last = rates.getJSONObject(days.last())
        val previous = rates.getJSONObject(days.getOrElse(days.size - 2) { days.last() })
        return Sources.CURRENCIES.filter(last::has).map {
            val price = last.getDouble(it)
            Quote(it, price, (price / previous.optDouble(it, price) - 1) * 100)
        }
    }

    fun games(json: String): List<Game> = JSONObject(json).getJSONArray("events").objects().map { e ->
        val teams = e.getJSONArray("competitions").getJSONObject(0).getJSONArray("competitors").objects().toList()
        val home = teams.first { it.optString("homeAway") == "home" }
        val away = teams.first { it.optString("homeAway") == "away" }
        val status = e.getJSONObject("status")
        val type = status.getJSONObject("type")
        Game(
            home.getJSONObject("team").optString("abbreviation"),
            away.getJSONObject("team").optString("abbreviation"),
            home.optString("score", "0"),
            away.optString("score", "0"),
            when (type.getString("state")) {
                "in" -> Game.State.LIVE
                "post" -> Game.State.FINISHED
                else -> Game.State.UPCOMING
            },
            OffsetDateTime.parse(e.getString("date")).toInstant(),
            type.optString("shortDetail").takeIf { type.getString("state") != "pre" }.orEmpty(),
        )
    }.sortedWith(compareBy({ it.state != Game.State.LIVE }, { it.start })).toList()

    fun history(json: String): List<HistoricEvent> = JSONObject(json).getJSONArray("selected").objects().map {
        HistoricEvent(it.getInt("year"), it.getString("text"))
    }.toList()

    fun place(json: String): Place? = JSONObject(json).optJSONArray("results")?.optJSONObject(0)?.let {
        Place(
            it.getString("name"),
            it.getDouble("latitude"),
            it.getDouble("longitude"),
            it.optString("timezone", "UTC"),
        )
    }

    /** The busiest stop with trains that matches the query, so a city name finds its main station. */
    fun station(json: String, query: String, near: Place? = null): Station? {
        val stops = JSONArray(json).objects().filter { it.optString("type") == "STOP" }.filter {
            near == null || distanceKm(near.lat, near.lon, it.optDouble("lat"), it.optDouble("lon")) < CITY_KM
        }.toList()
        val rail = Sources.RAIL.split(',')
        val withTrains = stops.filter { s ->
            val modes = s.optJSONArray("modes")
            modes != null && (0 until modes.length()).any { modes.getString(it) in rail }
        }
        val words = query.lowercase().split(' ', ',').filter(String::isNotEmpty)
        val best = withTrains.filter { s -> words.all { it in s.getString("name").lowercase() } }
            .maxByOrNull { it.optDouble("importance", 0.0) }
            ?: withTrains.firstOrNull() ?: stops.firstOrNull() ?: return null
        return Station(
            best.getString("id"),
            best.getString("name"),
            best.optString("tz").ifEmpty { ZoneId.systemDefault().id },
        )
    }

    /** How far from its centre a station can still belong to a city. */
    private const val CITY_KM = 40

    private fun JSONArray.objects(): Sequence<JSONObject> = (0 until length()).asSequence().map(::getJSONObject)
}

fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
    return 2 * 6371 * asin(sqrt(a))
}
