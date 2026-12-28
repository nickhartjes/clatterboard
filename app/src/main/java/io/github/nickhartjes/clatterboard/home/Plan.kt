package io.github.nickhartjes.clatterboard.home

import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Something the household is going to do: once, on [date], or every week on [days]. Without a [time]
 * it takes all day. [change] is the delay or cancellation of a single day.
 */
data class Plan(
    val id: String,
    val title: String,
    val note: String = "",
    val time: LocalTime? = null,
    val date: LocalDate? = null,
    val days: Set<DayOfWeek> = emptySet(),
    val change: Change? = null,
) {
    data class Change(val date: LocalDate, val delayMin: Int, val cancelled: Boolean)

    /** The departure that is under way or comes next, or null if there is none any more. */
    fun next(now: LocalDateTime): Departure? {
        val today = now.toLocalDate()
        // From yesterday, because a late plan can run past midnight.
        val dates = if (days.isEmpty()) {
            listOfNotNull(date)
        } else {
            (-1L..7L).map(today::plusDays).filter {
                it.dayOfWeek in days
            }
        }
        return dates.map { Departure(this, it, change?.takeIf { c -> c.date == it }) }.firstOrNull { it.ends > now }
    }

    fun toJson(): JSONObject = JSONObject().put("id", id).put("title", title).put("note", note).apply {
        time?.let { put("time", it.toString()) }
        date?.let { put("date", it.toString()) }
        if (days.isNotEmpty()) put("days", JSONArray(days.map { it.value }.sorted()))
        change?.let {
            put(
                "change",
                JSONObject().put("date", it.date.toString()).put("delay", it.delayMin).put("cancelled", it.cancelled),
            )
        }
    }

    companion object {
        /** Throws if [json] makes no sense, so that nothing half-understood is kept. */
        fun fromJson(json: JSONObject): Plan {
            val days = json.optJSONArray("days")
            return Plan(
                id = json.getString("id"),
                title = json.getString("title"),
                note = json.optString("note"),
                time = json.optString("time").takeIf(String::isNotEmpty)?.let(LocalTime::parse),
                date = json.optString("date").takeIf(String::isNotEmpty)?.let(LocalDate::parse),
                days = if (days ==
                    null
                ) {
                    emptySet()
                } else {
                    (0 until days.length()).map { DayOfWeek.of(days.getInt(it)) }.toSet()
                },
                change = json.optJSONObject("change")?.let {
                    Change(LocalDate.parse(it.getString("date")), it.getInt("delay"), it.getBoolean("cancelled"))
                },
            )
        }

        fun listFrom(json: String): List<Plan> =
            JSONArray(json).let { a -> (0 until a.length()).map { fromJson(a.getJSONObject(it)) } }

        fun listToJson(plans: List<Plan>): String = JSONArray(plans.map { it.toJson() }).toString()
    }
}

/** One day of a plan. */
data class Departure(val plan: Plan, val date: LocalDate, private val change: Plan.Change?) {
    val cancelled = change?.cancelled == true
    val delayMin = change?.delayMin ?: 0
    val allDay = plan.time == null

    /** When it really starts, delay included. */
    val at: LocalDateTime = date.atTime(plan.time ?: LocalTime.MIDNIGHT).plusMinutes(delayMin.toLong())
    val ends: LocalDateTime = if (allDay) date.plusDays(1).atStartOfDay() else at.plusMinutes(LAST_CALL_MIN)

    enum class Status { ON_TIME, DELAYED, BOARDING, LAST_CALL, CANCELLED }

    fun status(now: LocalDateTime): Status = when {
        cancelled -> Status.CANCELLED
        allDay -> Status.ON_TIME
        now >= at -> Status.LAST_CALL
        now >= at.minusMinutes(BOARDING_MIN) -> Status.BOARDING
        delayMin > 0 -> Status.DELAYED
        else -> Status.ON_TIME
    }

    private companion object {
        const val BOARDING_MIN = 15L
        const val LAST_CALL_MIN = 10L
    }
}
