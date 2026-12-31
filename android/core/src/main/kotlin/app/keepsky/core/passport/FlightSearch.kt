package app.keepsky.core.passport

import app.keepsky.core.data.AirportDatabase.Companion.fold
import app.keepsky.core.flight.FlightClock
import app.keepsky.core.geo.SunMath
import app.keepsky.core.geo.distanceKm
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Airport
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import app.keepsky.core.travel.WhenToLeave
import java.time.Instant
import java.time.ZoneId

/** Finds flights by what people type: "longest flight this year", "to Tokyo", "delayed 2025", "BA 117", "window 12A". */
object FlightSearch {
    /** [explanation] says how the words were read, so a wrong reading shows. */
    data class Found(val flights: List<Flight>, val explanation: String)

    private val year = Regex("\\b(19|20)\\d{2}\\b")
    /** Words that say something to a person and nothing about one flight. */
    private val filler = (
        "flight flights my the longest shortest most all show to from in on delayed late upcoming past previous night red eye redeye international domestic next with " +
            "cancelled canceled what was is which a an of and i did have this last year when where"
        ).split(' ').toSet()
    private val between = Regex("[^\\p{L}\\p{N}]+")

    fun run(query: String, flights: List<Flight>, now: Instant, phone: ZoneId = ZoneId.systemDefault()): Found {
        var q = query.take(200).lowercase().trim()
        var pool = flights
        val notes = mutableListOf<String>()
        fun keep(note: String, test: (Flight) -> Boolean) { pool = pool.filter(test); notes += note }
        fun inYear(y: Int) = keep(tr("in %@##year", y)) { it.departure.scheduled.atZone(it.departure.airport.zone).year == y }
        val thisYear = now.atZone(phone).year

        if ("this year" in q) { inYear(thisYear); q = q.replace("this year", " ") }
        if ("last year" in q) { inYear(thisYear - 1); q = q.replace("last year", " ") }
        year.find(q)?.let { inYear(it.value.toInt()); q = q.removeRange(it.range) }
        val said = q.split(between).toSet()
        fun has(vararg words: String) = words.any { it in said }
        if (has("upcoming", "next")) keep(tr("upcoming")) { it.departure.best > now }
        if (has("past", "previous")) keep(tr("past")) { it.arrival.best <= now }
        if (has("delayed", "late")) keep(tr("delayed 15+ min")) { it.arrival.delayMinutes >= 15 }
        if (has("cancelled", "canceled")) keep(tr("cancelled")) { it.phase == FlightPhase.Cancelled }
        if (has("night", "redeye") || has("red") && has("eye")) keep(tr("departing in darkness")) { SunMath.elevation(it.departure.airport.coord, FlightClock.takeoff(it)) <= -0.833 }
        if (has("international")) keep(tr("international"), WhenToLeave::isInternational)
        if (has("domestic")) keep(tr("domestic")) { !WhenToLeave.isInternational(it) }

        fun place(word: String): String? = Regex("(?:^|\\s)$word\\s+(?!(?:from|to|in|on|with)\\b)([\\p{L} .'-]+?)(?=\\s+(?:to|from|in|on|with)\\s|$)").find(q)?.groupValues?.get(1)?.let(::fold)?.trim()?.ifEmpty { null }
        val to = place("to")
        val from = place("from")
        if (to != null) keep(tr("to %@", to)) { it.arrival.airport.isIn(to) }
        if (from != null) keep(tr("from %@", from)) { it.departure.airport.isIn(from) }

        val used = listOfNotNull(to, from).flatMap { it.split(between) }.toSet()
        for (w in fold(q).split(between).filter { it.isNotEmpty() && it !in filler && it !in used }) keep(tr("matching “%@”", w)) { f -> f.words.any { w in it } }

        val several = "flights" in said
        pool = when {
            has("longest") -> { notes.add(0, tr("longest")); pool.sortedByDescending { it.distanceKm }.take(if (several) 10 else 1) }
            has("shortest") -> { notes.add(0, tr("shortest")); pool.sortedBy { it.distanceKm }.take(if (several) 10 else 1) }
            else -> pool.sortedByDescending { it.departure.scheduled }
        }
        return Found(pool, if (notes.isEmpty()) tr("All flights") else tr("Showing flights %@", notes.joinToString(", ")))
    }

    private fun Airport.isIn(place: String): Boolean = code.equals(place, ignoreCase = true) || listOf(city, country, name).any { place in fold(it) }

    /** Everything about a flight that a word can be found in, on the phone alone. */
    private val Flight.words: List<String>
        get() = listOfNotNull(
            number, number.filterNot(Char::isWhitespace), airlineName, airlineIata, aircraft?.model, aircraft?.registration, departure.airport.city, arrival.airport.city,
            departure.airport.country, arrival.airport.country, departure.airport.code, arrival.airport.code, notes, seat,
        ).map(::fold)
}
