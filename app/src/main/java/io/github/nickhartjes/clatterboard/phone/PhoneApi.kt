package io.github.nickhartjes.clatterboard.phone

import io.github.nickhartjes.clatterboard.board.Drum
import io.github.nickhartjes.clatterboard.home.Departure
import io.github.nickhartjes.clatterboard.home.Plan
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/** A message on the board until [until], in milliseconds since 1970. */
data class Note(val text: String, val until: Long)

/** What the phone can see and change. */
interface Household {
    var note: Note?
    val plans: List<Plan>

    /** Replaces the plans, and shows them. */
    fun change(edit: (List<Plan>) -> List<Plan>)
}

/** The requests of the phone page, apart from the network. Every answer is the new state. */
class PhoneApi(private val home: Household, private val now: () -> LocalDateTime = LocalDateTime::now) {
    /** A request that cannot be carried out, with a reason for the person holding the phone. */
    class Refused(message: String) : Exception(message)

    fun state(): JSONObject {
        val now = now()
        val plans = home.plans.map { it to it.next(now) }.sortedBy { (_, next) -> next?.at ?: LocalDateTime.MAX }
        return JSONObject()
            .put("today", now.toLocalDate().toString())
            .put("note", home.note?.text ?: JSONObject.NULL)
            .put(
                "plans",
                JSONArray(
                    plans.mapNotNull { (plan, next) -> next?.let { plan.toJson().put("next", describe(it, now)) } },
                ),
            )
    }

    fun act(action: String, body: JSONObject): JSONObject {
        when (action) {
            "plan" -> save(body)

            "delete" -> body.getString("id").let { id -> home.change { all -> all.filter { it.id != id } } }

            "delay" -> changeNext(body.getString("id")) {
                it.copy(delayMin = (it.delayMin + body.getInt("minutes")).coerceIn(0, MAX_DELAY))
            }

            "cancel" -> changeNext(body.getString("id")) { it.copy(cancelled = !it.cancelled) }

            "note" -> {
                val text = clean(body.getString("text"), NOTE_LENGTH)
                if (text.isEmpty()) throw Refused("Type a message first.")
                val minutes = body.getInt("minutes").coerceIn(1, 60)
                home.note = Note(text, System.currentTimeMillis() + minutes * 60_000L)
            }

            "clear" -> home.note = null

            else -> throw Refused("Unknown request.")
        }
        return state()
    }

    private fun save(body: JSONObject) {
        val known = body.optString("id").takeIf { id -> home.plans.any { it.id == id } }
        val read = Plan.fromJson(JSONObject(body.toString()).put("id", known ?: UUID.randomUUID().toString()))
        val plan = read.copy(
            title = clean(read.title, 20),
            note = clean(read.note, 10),
            date = read.date.takeIf { read.days.isEmpty() },
            change = null,
        )
        if (plan.title.isEmpty()) throw Refused("Give it a name first.")
        if (plan.date == null && plan.days.isEmpty()) throw Refused("Choose a date or weekdays.")
        if (plan.next(now()) == null) throw Refused("That moment has passed.")
        home.change { all ->
            // Those that will never depart again are of no use to anyone.
            val left = all.filter { it.id != plan.id && it.next(now()) != null }
            if (left.size >= MAX_PLANS) throw Refused("The board is full. Delete something first.")
            left + plan
        }
    }

    private fun changeNext(id: String, edit: (Plan.Change) -> Plan.Change) = home.change { all ->
        all.map { plan ->
            val next = if (plan.id == id) plan.next(now()) else null
            if (next == null) {
                plan
            } else {
                val change = edit(Plan.Change(next.date, next.delayMin, next.cancelled))
                plan.copy(change = change.takeIf { it.delayMin > 0 || it.cancelled })
            }
        }
    }

    /** Only what the flaps can show. */
    private fun clean(text: String, length: Int) =
        Drum.normalize(text).trim().replace(Regex(" +"), " ").take(length).trim()

    private fun describe(d: Departure, now: LocalDateTime): JSONObject {
        val day = when (d.at.toLocalDate()) {
            now.toLocalDate() -> "Today"
            now.toLocalDate().plusDays(1) -> "Tomorrow"
            else -> DAY.format(d.at)
        }
        return JSONObject()
            .put("day", day)
            .put("time", if (d.allDay) "" else TIME.format(d.at))
            .put("delay", d.delayMin)
            .put("status", d.status(now).name)
    }

    private companion object {
        val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
        const val NOTE_LENGTH = 180
        const val MAX_PLANS = 60
        const val MAX_DELAY = 12 * 60
    }
}
