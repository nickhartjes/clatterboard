package io.github.nickhartjes.clatterboard.ui

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nickhartjes.clatterboard.Chime
import io.github.nickhartjes.clatterboard.Night
import io.github.nickhartjes.clatterboard.R
import io.github.nickhartjes.clatterboard.Settings
import io.github.nickhartjes.clatterboard.SettingsStore
import io.github.nickhartjes.clatterboard.audio.Volume
import io.github.nickhartjes.clatterboard.board.Block
import io.github.nickhartjes.clatterboard.board.FlapSpeed
import io.github.nickhartjes.clatterboard.data.League
import io.github.nickhartjes.clatterboard.data.NewsFeed
import io.github.nickhartjes.clatterboard.data.Sources
import io.github.nickhartjes.clatterboard.modes.Conductor
import io.github.nickhartjes.clatterboard.modes.Mode
import io.github.nickhartjes.clatterboard.phone.Phone
import io.github.nickhartjes.clatterboard.update.Updater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate
import android.provider.Settings as SystemSettings

internal val Ivory = Color(0xFFF3EFE4)
internal val Muted = Color(0xFFA9A59B)
internal val Amber = Color(0xFFF5B52E)
internal val Ground = Color(0xFF14171C)
private val Barlow = FontFamily(Font(R.font.barlow_semi_condensed))

private val ROTATIONS = listOf(0, 30, 60, 120, 300)

@Composable
fun Panel(
    open: Boolean,
    toast: String?,
    store: SettingsStore,
    conductor: Conductor,
    updater: Updater,
    phone: Phone,
    onClose: () -> Unit,
) {
    // Keeps the last text while the hint fades out.
    var hint by remember { mutableStateOf("") }
    if (toast != null) hint = toast

    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            open,
            Modifier.align(Alignment.CenterEnd),
            enter = slideInHorizontally { it } + fadeIn(),
            exit = slideOutHorizontally { it } + fadeOut(),
        ) { PanelContent(store, conductor, updater, phone, onClose) }

        AnimatedVisibility(
            toast != null && !open,
            Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Label(
                hint,
                18.sp,
                Ivory,
                Modifier.background(Ground, RoundedCornerShape(6.dp)).padding(horizontal = 20.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun PanelContent(
    store: SettingsStore,
    conductor: Conductor,
    updater: Updater,
    phone: Phone,
    onClose: () -> Unit,
) {
    var connecting by remember { mutableStateOf(false) }
    if (connecting) {
        PhoneCard(phone, onClose = { connecting = false })
        return
    }
    val update by updater.state.collectAsState()
    val s by store.flow.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val first = remember { FocusRequester() }
    var status by remember { mutableStateOf<String?>(null) }
    val initialMode = remember { store.value.mode }
    // Decided when the panel opens, so that no row moves under the viewer's thumb.
    val updateReady = remember { updater.state.value is Updater.State.Ready }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialMode.ordinal + if (updateReady) 1 else 0,
    )

    LaunchedEffect(Unit) { first.requestFocus() }

    /** Looks something up online, telling the viewer what happened. */
    fun lookUp(query: String, find: suspend () -> Boolean) {
        status = "Searching for $query"
        scope.launch {
            status = try {
                if (find()) null else "Nothing found for $query"
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                "Search failed. Check the connection and try again."
            }
        }
    }

    Column(Modifier.fillMaxHeight().width(400.dp).background(Ground)) {
        LazyColumn(
            Modifier.weight(1f),
            state = listState,
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (updateReady) item { UpdateRow(updater, onStatus = { status = it }) }
            item {
                Choice("Rotate modes", ROTATIONS, if (s.rotating) s.rotateSeconds else 0, ::rotationLabel) { v ->
                    store.update {
                        if (v == 0) it.copy(rotating = false) else it.copy(rotating = true, rotateSeconds = v)
                    }
                }
            }
            item {
                Item("Connect a phone", value = if (s.phoneToken.isEmpty()) "Off" else "On") { connecting = true }
            }
            item { Heading("Modes") }
            items(Mode.entries) { mode ->
                val on = mode in s.rotation
                Item(
                    title = mode.label,
                    subtitle = mode.about,
                    value = if (on) "In rotation" else "",
                    active = s.mode == mode,
                    modifier = if (mode == initialMode) Modifier.focusRequester(first) else Modifier,
                    onClick = {
                        conductor.stayOn(mode)
                        status = "Staying on ${mode.label}. Rotate modes, at the top, moves on by itself."
                    },
                    onSide = {
                        store.update { it.copy(rotation = if (on) it.rotation - mode else it.rotation + mode) }
                    },
                )
            }

            item { Heading("Board") }
            item { Choice("Style", Style.entries, s.style, { it.label }) { v -> store.update { it.copy(style = v) } } }
            item {
                Choice("Night dimming", Night.entries, s.night, { it.label }) { v ->
                    store.update { it.copy(night = v) }
                }
            }
            item {
                Choice("On the hour", Chime.entries, s.chime, { it.label }) { v -> store.update { it.copy(chime = v) } }
            }
            item { Toggle("Sticky flap", s.stickyFlap) { v -> store.update { it.copy(stickyFlap = v) } } }
            item {
                Choice("Flap sound", Volume.entries, s.volume, { it.label }) { v ->
                    store.update { it.copy(volume = v) }
                }
            }
            item {
                val active = isScreensaver(context)
                Item("Use as screensaver", value = if (active) "Active" else "Choose") {
                    val opened =
                        runCatching { context.startActivity(Intent(SystemSettings.ACTION_DREAM_SETTINGS)) }.isSuccess
                    status = when {
                        active -> "Clatterboard is the screensaver."
                        opened -> "Choose Clatterboard in the screensaver list."
                        else -> "This TV has no screensaver menu. See the project page for the adb command."
                    }
                }
            }
            item {
                Toggle("Sound in screensaver", s.screensaverSound) { v ->
                    store.update { it.copy(screensaverSound = v) }
                }
            }
            item {
                Choice("Flap speed", FlapSpeed.entries, s.speed, { it.label }) { v ->
                    store.update { it.copy(speed = v) }
                }
            }
            item {
                Choice("Clock colour", Block.entries, s.clockColor, {
                    if (it == Block.WHITE) "PLAIN" else it.name
                }) { v -> store.update { it.copy(clockColor = v) } }
            }
            item { Toggle("Flip clock seconds", s.clockSeconds) { v -> store.update { it.copy(clockSeconds = v) } } }
            item {
                Choice("Time format", listOf(true, false), s.hour24, {
                    if (it) "24 HOUR" else "12 HOUR"
                }) { v -> store.update { it.copy(hour24 = v) } }
            }
            item {
                Choice("Units", listOf(true, false), s.metric, {
                    if (it) "METRIC" else "IMPERIAL"
                }) { v -> store.update { it.copy(metric = v) } }
            }

            item { Heading("Live data") }
            item {
                Item("City", value = s.place?.name ?: "Automatic") {
                    ask(context, "City", s.place?.name.orEmpty()) { q ->
                        lookUp(q) {
                            val p = conductor.findPlace(q)
                            // A new city also gets its own main station.
                            val station = p?.let {
                                runCatching { conductor.findStation(it.name, near = it) }.getOrNull()
                            }
                            if (p != null) store.update { it.copy(place = p, station = station) }
                            p != null
                        }
                    }
                }
            }
            item {
                Item("Station", value = s.station?.name ?: "Automatic") {
                    ask(context, "Station or stop", s.station?.name.orEmpty()) { q ->
                        lookUp(q) {
                            val st = conductor.findStation(q)
                            if (st != null) store.update { it.copy(station = st) }
                            st != null
                        }
                    }
                }
            }
            item {
                Choice("Departures", listOf(true, false), s.trainsOnly, {
                    if (it) "TRAINS" else "ALL TRANSPORT"
                }) { v -> store.update { it.copy(trainsOnly = v) } }
            }
            item { Choice("News", NewsFeed.entries, s.feed, { it.label }) { v -> store.update { it.copy(feed = v) } } }
            item {
                Choice("Sport", League.entries, s.league, { it.label }) { v -> store.update { it.copy(league = v) } }
            }
            item {
                Choice("Currency", Sources.CURRENCIES, s.currency, { it }) { v ->
                    store.update { it.copy(currency = v) }
                }
            }

            item { Heading("Your text") }
            item {
                Item("Message", value = s.message) {
                    ask(context, "Message", s.message, multiline = true) { t -> store.update { it.copy(message = t) } }
                }
            }
            item {
                Item("Countdown name", value = s.countdownTitle) {
                    ask(context, "Countdown name", s.countdownTitle) { t ->
                        store.update { it.copy(countdownTitle = t) }
                    }
                }
            }
            item {
                Item("Countdown date", value = s.countdownDate?.toString() ?: "Next New Year") {
                    ask(
                        context,
                        "Date as year-month-day, for example 2027-07-14",
                        s.countdownDate?.toString().orEmpty(),
                    ) { t ->
                        val date = runCatching { LocalDate.parse(t) }.getOrNull()
                        status = if (date == null) "$t is not a date. Use the form 2027-07-14." else null
                        if (date != null) store.update { it.copy(countdownDate = date) }
                    }
                }
            }
            item {
                Item("Preview the fireworks", subtitle = "What happens when the countdown ends") {
                    conductor.rehearse()
                    onClose()
                }
            }

            item { Heading("Updates") }
            item { Toggle("Update automatically", s.autoUpdate) { v -> store.update { it.copy(autoUpdate = v) } } }
            item { UpdateRow(updater, onStatus = { status = it }) }

            item { Heading("Sources") }
            item {
                Label(
                    "Weather Open-Meteo.com. Departures Transitous and its open data providers. " +
                        "Aircraft adsb.lol (ODbL). " +
                        "Crypto CoinGecko. Rates Frankfurter. Scores ESPN. ISS wheretheiss.at. " +
                        "History Wikipedia (CC BY-SA). " +
                        "Flap sound cut from mab-bigboard by mab, freesound.org (CC BY 3.0). Typefaces Barlow, Bebas Neue, B612 and Arvo (OFL).",
                    13.sp,
                    Muted,
                    Modifier.padding(horizontal = 12.dp),
                    maxLines = 12,
                )
            }
        }
        Label(
            status ?: (update as? Updater.State.Failed)?.reason
                ?: "OK stays on a mode.  ◀ ▶ puts it in or out of rotation.",
            14.sp,
            if (status != null) Amber else Muted,
            Modifier.fillMaxWidth().background(Color(0xFF1C2027)).padding(horizontal = 32.dp, vertical = 12.dp),
            maxLines = 3,
        )
    }
}

/** Shows where updating stands; OK checks, or installs what is ready. */
@Composable
private fun UpdateRow(updater: Updater, onStatus: (String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val u by updater.state.collectAsState()
    val ready = u as? Updater.State.Ready
    Item(
        title =
        if (ready != null) "Install version ${ready.version}" else "Version ${updater.installed}",
        value = when (val now = u) {
            Updater.State.Idle -> "Check now"
            Updater.State.Checking -> "Checking"
            Updater.State.UpToDate -> "Up to date"
            is Updater.State.Downloading -> "Downloading ${now.version}"
            is Updater.State.Ready -> "Install now"
            is Updater.State.Installing -> "Installing"
            is Updater.State.Failed -> "Try again"
        },
    ) {
        onStatus(null)
        when {
            ready == null -> scope.launch { updater.check() }

            updater.allowed -> updater.install()

            else -> {
                val opened =
                    updater.permissionScreen()?.let { runCatching { context.startActivity(it) }.isSuccess }
                        ?: false
                onStatus(
                    if (opened) {
                        "Allow Clatterboard to install apps, then choose Install again."
                    } else {
                        "Allow Clatterboard under Unknown sources in the TV settings."
                    },
                )
            }
        }
    }
}

/** Null-safe on TVs that hide this setting from apps. */
private fun isScreensaver(context: Context): Boolean = runCatching {
    SystemSettings.Secure.getString(context.contentResolver, "screensaver_components")
        .orEmpty().split(',').any { it.startsWith(context.packageName + "/") }
}.getOrDefault(false)

private fun rotationLabel(seconds: Int) = when {
    seconds == 0 -> "OFF"
    seconds < 60 -> "EVERY $seconds S"
    else -> "EVERY ${seconds / 60} MIN"
}

@Composable
private fun <T> Choice(title: String, options: List<T>, value: T, label: (T) -> String, onChange: (T) -> Unit) {
    fun move(by: Int) = onChange(options[Math.floorMod(options.indexOf(value) + by, options.size)])
    Item(title, value = "◀ ${label(value)} ▶", onSide = { move(it) }, onClick = { move(1) })
}

@Composable
private fun Toggle(title: String, value: Boolean, onChange: (Boolean) -> Unit) =
    Choice(title, listOf(false, true), value, { if (it) "ON" else "OFF" }, onChange)

@Composable
private fun Heading(text: String) =
    Label(text, 22.sp, Amber, Modifier.padding(start = 12.dp, top = 18.dp, bottom = 6.dp))

/** One focusable row. Left and right on the remote call [onSide] with -1 or 1. */
@Composable
internal fun Item(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    value: String = "",
    active: Boolean = false,
    onSide: ((Int) -> Unit)? = null,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val ink = if (focused) Color(0xFF111113) else Ivory
    val soft = if (focused) Color(0xFF4A4740) else Muted
    Row(
        modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { e ->
                val side = when (e.key) {
                    Key.DirectionLeft -> -1
                    Key.DirectionRight -> 1
                    else -> return@onKeyEvent false
                }
                if (e.type == KeyEventType.KeyDown) onSide?.invoke(side)
                true // never let focus wander off the panel sideways
            }
            .background(if (focused) Ivory else Color.Transparent, RoundedCornerShape(6.dp))
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (active) {
            Box(Modifier.size(8.dp).background(if (focused) ink else Amber, RoundedCornerShape(2.dp)))
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Label(title, 18.sp, ink)
            if (subtitle != null) Label(subtitle, 13.sp, soft)
        }
        Spacer(Modifier.width(12.dp))
        Label(value, 15.sp, soft, Modifier.widthIn(max = 210.dp))
    }
}

@Composable
internal fun Label(text: String, size: TextUnit, color: Color, modifier: Modifier = Modifier, maxLines: Int = 1) =
    BasicText(
        text,
        modifier,
        style = TextStyle(color = color, fontSize = size, fontFamily = Barlow),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )

/** The platform dialog brings up the TV keyboard reliably on every device. */
private fun ask(
    context: Context,
    title: String,
    current: String,
    multiline: Boolean = false,
    onDone: (String) -> Unit,
) {
    val input = EditText(context).apply {
        setText(current)
        setSelection(text.length)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS or
            if (multiline) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0
        if (!multiline) imeOptions = EditorInfo.IME_ACTION_DONE
    }
    val margin = (24 * context.resources.displayMetrics.density).toInt()
    val frame = FrameLayout(context).apply {
        setPadding(margin, margin / 2, margin, 0)
        addView(input)
    }
    fun finish() = input.text.toString().trim().let { if (it.isNotEmpty()) onDone(it) }
    val dialog = AlertDialog.Builder(context, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        .setTitle(title)
        .setView(frame)
        .setPositiveButton("Save") { _, _ -> finish() }
        .setNegativeButton("Cancel", null)
        .create()
    if (!multiline) {
        input.setOnEditorActionListener { _, action, _ ->
            (action == EditorInfo.IME_ACTION_DONE).also {
                if (it) {
                    finish()
                    dialog.dismiss()
                }
            }
        }
    }
    dialog.show()
}
