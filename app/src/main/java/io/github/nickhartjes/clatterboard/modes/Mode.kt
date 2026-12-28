package io.github.nickhartjes.clatterboard.modes

/** Everything the board can show. [tickMs] is how often the picture is rebuilt. */
enum class Mode(val label: String, val about: String, val tickMs: Long) {
    CLOCK("CLOCK", "Large time and date", 60_000),
    FLIP_CLOCK("FLIP CLOCK", "Full screen, a few huge cards", 60_000),
    WEATHER("WEATHER", "Current weather and forecast", 60_000),
    DEPARTURES("DEPARTURES", "Live trains from your station", 15_000),
    HOME("HOME DEPARTURES", "Your own plans, sent from a phone", 60_000),
    FLIGHTS("FLIGHTS", "Aircraft overhead right now", 15_000),
    NEWS("NEWS", "Latest headlines", 14_000),
    SPORT("SPORT", "Live scores and fixtures", 15_000),
    CRYPTO("CRYPTO", "Coin prices, 24 h change", 30_000),
    CURRENCIES("CURRENCIES", "Daily reference exchange rates", 60_000),
    WORLD("WORLD CLOCK", "Time around the globe", 60_000),
    SPACE("SPACE STATION", "Where the ISS is flying", 10_000),
    HISTORY("ON THIS DAY", "Events from past years", 16_000),
    COUNTDOWN("COUNTDOWN", "Time left until your date", 60_000),
    MESSAGE("MESSAGE", "Your own text", 60_000),
    ART("FLAP ART", "Moving colour patterns", 7_000),
}
