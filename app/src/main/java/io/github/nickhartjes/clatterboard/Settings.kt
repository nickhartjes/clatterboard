package io.github.nickhartjes.clatterboard

import android.content.Context
import io.github.nickhartjes.clatterboard.audio.Volume
import io.github.nickhartjes.clatterboard.board.Block
import io.github.nickhartjes.clatterboard.board.FlapSpeed
import io.github.nickhartjes.clatterboard.data.League
import io.github.nickhartjes.clatterboard.data.NewsFeed
import io.github.nickhartjes.clatterboard.data.Place
import io.github.nickhartjes.clatterboard.data.Station
import io.github.nickhartjes.clatterboard.home.Plan
import io.github.nickhartjes.clatterboard.modes.Mode
import io.github.nickhartjes.clatterboard.ui.Style
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.time.LocalDate

data class Settings(
    val place: Place? = null,
    val station: Station? = null,
    val trainsOnly: Boolean = true,
    val feed: NewsFeed = NewsFeed.BBC,
    val league: League = League.PREMIER_LEAGUE,
    val currency: String = "EUR",
    val metric: Boolean = true,
    val hour24: Boolean = true,
    val volume: Volume = Volume.MEDIUM,
    val screensaverSound: Boolean = false,
    val speed: FlapSpeed = FlapSpeed.STATION,
    /** Moves on to the next mode by itself; otherwise the board stays on [mode]. */
    val rotating: Boolean = true,
    /** Seconds per mode when rotating. */
    val rotateSeconds: Int = 60,
    val rotation: Set<Mode> = Mode.entries.toSet() - Mode.MESSAGE - Mode.COUNTDOWN - Mode.HOME,
    val style: Style = Style.SLATE,
    val night: Night = Night.FROM_23,
    val chime: Chime = Chime.STRIKES,
    val stickyFlap: Boolean = true,
    val clockColor: Block = Block.WHITE,
    /** Adds a card with seconds to the flip clock. */
    val clockSeconds: Boolean = false,
    val message: String = "HELLO WORLD",
    val countdownTitle: String = "NEW YEAR",
    /** Null counts down to the next New Year. */
    val countdownDate: LocalDate? = null,
    val plans: List<Plan> = emptyList(),
    /** The secret in the address for phones. Empty while phones have no access. */
    val phoneToken: String = "",
    val autoUpdate: Boolean = true,
    val mode: Mode = Mode.CLOCK,
)

class SettingsStore private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())
    val flow: StateFlow<Settings> = state
    val value: Settings get() = state.value

    @Synchronized
    fun update(change: (Settings) -> Settings) {
        val s = change(state.value)
        if (s == state.value) return
        state.value = s
        save(s)
    }

    private fun load(): Settings {
        val d = Settings()
        return Settings(
            place = json("place") {
                Place(it.getString("name"), it.getDouble("lat"), it.getDouble("lon"), it.getString("zone"))
            },
            station = json("station") { Station(it.getString("id"), it.getString("name"), it.getString("zone")) },
            trainsOnly = prefs.getBoolean("trainsOnly", d.trainsOnly),
            feed = enum("feed", d.feed),
            league = enum("league", d.league),
            currency = prefs.getString("currency", null) ?: d.currency,
            metric = prefs.getBoolean("metric", d.metric),
            hour24 = prefs.getBoolean("hour24", d.hour24),
            volume = enum("volume", d.volume),
            screensaverSound = prefs.getBoolean("screensaverSound", d.screensaverSound),
            speed = enum("speed", d.speed),
            // Up to 1.3 an interval of 0 meant that rotation was off.
            rotating = prefs.getBoolean("rotating", prefs.getInt("rotateSeconds", d.rotateSeconds) > 0),
            rotateSeconds = prefs.getInt("rotateSeconds", 0).takeIf { it > 0 } ?: d.rotateSeconds,
            rotation = prefs.getStringSet("rotation", null)
                ?.mapNotNull { n -> Mode.entries.find { it.name == n } }?.toSet() ?: d.rotation,
            style = enum("style", d.style),
            night = enum("night", d.night),
            chime = enum("chime", d.chime),
            stickyFlap = prefs.getBoolean("stickyFlap", d.stickyFlap),
            clockColor = enum("clockColor", d.clockColor),
            clockSeconds = prefs.getBoolean("clockSeconds", d.clockSeconds),
            message = prefs.getString("message", null) ?: d.message,
            countdownTitle = prefs.getString("countdownTitle", null) ?: d.countdownTitle,
            countdownDate = prefs.getString("countdownDate", null)?.let {
                runCatching { LocalDate.parse(it) }.getOrNull()
            },
            plans = prefs.getString("plans", null)?.let { runCatching { Plan.listFrom(it) }.getOrNull() } ?: d.plans,
            phoneToken = prefs.getString("phoneToken", null) ?: d.phoneToken,
            autoUpdate = prefs.getBoolean("autoUpdate", d.autoUpdate),
            mode = enum("mode", d.mode),
        )
    }

    private fun save(s: Settings) = prefs.edit().apply {
        putString(
            "place",
            s.place?.let {
                JSONObject(mapOf("name" to it.name, "lat" to it.lat, "lon" to it.lon, "zone" to it.zone)).toString()
            },
        )
        putString(
            "station",
            s.station?.let { JSONObject(mapOf("id" to it.id, "name" to it.name, "zone" to it.zone)).toString() },
        )
        putBoolean("trainsOnly", s.trainsOnly)
        putString("feed", s.feed.name)
        putString("league", s.league.name)
        putString("currency", s.currency)
        putBoolean("metric", s.metric)
        putBoolean("hour24", s.hour24)
        putString("volume", s.volume.name)
        putBoolean("screensaverSound", s.screensaverSound)
        putString("speed", s.speed.name)
        putBoolean("rotating", s.rotating)
        putInt("rotateSeconds", s.rotateSeconds)
        putStringSet("rotation", s.rotation.map { it.name }.toSet())
        putString("style", s.style.name)
        putString("night", s.night.name)
        putString("chime", s.chime.name)
        putBoolean("stickyFlap", s.stickyFlap)
        putString("clockColor", s.clockColor.name)
        putBoolean("clockSeconds", s.clockSeconds)
        putString("message", s.message)
        putString("countdownTitle", s.countdownTitle)
        putString("countdownDate", s.countdownDate?.toString())
        putString("plans", Plan.listToJson(s.plans))
        putString("phoneToken", s.phoneToken)
        putBoolean("autoUpdate", s.autoUpdate)
        putString("mode", s.mode.name)
    }.apply()

    private fun <T> json(key: String, read: (JSONObject) -> T): T? =
        prefs.getString(key, null)?.let { runCatching { read(JSONObject(it)) }.getOrNull() }

    private inline fun <reified E : Enum<E>> enum(key: String, default: E): E =
        enumValues<E>().find { it.name == prefs.getString(key, null) } ?: default

    companion object {
        @Volatile private var instance: SettingsStore? = null

        /** Shared by the app and the screensaver, which run in the same process. */
        fun get(context: Context): SettingsStore = instance ?: synchronized(this) {
            instance ?: SettingsStore(context.applicationContext).also { instance = it }
        }
    }
}
