package io.github.nickhartjes.clatterboard

import java.time.LocalTime

/** The hours in which the board dims, against burn-in and for a dark room. */
enum class Night(val label: String, private val from: Int, private val to: Int) {
    OFF("OFF", 0, 0),
    FROM_22("22:00 - 07:00", 22, 7),
    FROM_23("23:00 - 07:00", 23, 7),
    FROM_0("00:00 - 08:00", 0, 8),
    ;

    fun covers(time: LocalTime): Boolean = when {
        from <= to -> time.hour in from until to
        else -> time.hour >= from || time.hour < to
    }
}
