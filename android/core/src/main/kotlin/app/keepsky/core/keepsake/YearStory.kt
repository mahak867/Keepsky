package app.keepsky.core.keepsake

import app.keepsky.core.flight.Fmt
import app.keepsky.core.flight.Logbook
import app.keepsky.core.geo.distanceKm
import app.keepsky.core.i18n.Languages
import app.keepsky.core.i18n.sentences
import app.keepsky.core.i18n.tr
import app.keepsky.core.i18n.trCount
import app.keepsky.core.model.Airport
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightSource
import java.time.Duration
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

/** One page of the year. [big] is the page's large figure; it counts up to [count] on screen when that is set. */
data class StoryCard(
    val eyebrow: String,
    val big: String,
    val title: String,
    val detail: String,
    val visual: Visual,
    /** What TalkBack reads for the whole page. */
    val speech: String,
    val count: Double? = null,
    val counted: (Double) -> String = { big },
) {
    enum class Symbol { Globe, Late, OnTime }

    sealed interface Visual {
        data class Ring(val share: Double, val symbol: Symbol) : Visual
        data class Routes(val flights: List<Flight>) : Visual
        /** [flight] gives the page the sky it flew through. */
        data class Arc(val from: String, val to: String, val flight: Flight? = null) : Visual
        data class Chips(val codes: List<String>) : Visual
        /** Every path of the year on one projection. */
        data class Contrails(val paths: List<List<PrintPoint>>) : Visual
        /** Numbered, most first. */
        data class Ranking(val rows: List<String>) : Visual
        data class Recap(val recap: YearRecap) : Visual
    }
}

/** The year on one card: totals, records, the top routes and what was new. */
data class YearRecap(
    val totals: List<Stat>,
    val records: List<Stat>,
    /** Up to three, "LHR ⇄ JFK · 4 flights". */
    val topRoutes: List<String>,
    /** "3 new airports, 1 new country", only after a year with earlier flights. */
    val newThisYear: String?,
    val speech: String,
) {
    data class Stat(val label: String, val value: String)
}

/** One calendar year of your flights, with what was new in it. The iPhone's figures (YearStory in Passport.swift). */
class YearStory private constructor(
    /** Null for the whole logbook. */
    val year: Int?,
    val book: Logbook,
    /** In the order you reached them. */
    val newAirports: List<Airport>,
    val newCountries: List<String>,
    val newAirlines: List<String>,
    /** False for the first year with data, where everything would count as new. */
    val hasEarlierFlights: Boolean,
    val onTime: OnTime?,
) {
    /** Landed 15 minutes late or less, among the flights whose real times were reported. */
    data class OnTime(val count: Int, val total: Int) {
        val share: Double get() = if (total == 0) 0.0 else count.toDouble() / total
        val percent: Int get() = (share * 100).roundToInt()
    }

    val isEmpty: Boolean get() = book.count == 0
    private val hours: Double get() = book.airborne.toMillis() / 3_600_000.0

    /** The flight that got in latest against its schedule, by 15 minutes or more. */
    val mostDelayed: Flight? = book.flights.filter { it.source != FlightSource.Manual && it.arrival.delayMinutes >= 15 }
        .maxWithOrNull(compareBy<Flight> { it.arrival.delayMinutes }.thenByDescending { it.departure.scheduled })

    fun topRoutes(limit: Int = 3): List<Pair<String, Int>> = book.routes.take(limit).map { it.name.replace("–", " \u21C4 ") to it.count }

    /** The pages in order. One is left out when the year has nothing honest to say for it. */
    fun cards(miles: Boolean): List<StoryCard> {
        if (isEmpty || year == null) return emptyList()
        val y = year.toString()
        fun flights(n: Int) = trCount(n, "%@ flight", "%@ flights")
        return buildList {
            val laps = book.earthLaps
            val lapsText = if (laps >= 1) tr("That's %@ times around the Earth", Fmt.number(laps, 1)) else tr("That's %@% of the way around the Earth", (laps * 100).roundToInt())
            val distance = Fmt.distance(book.distanceKm, miles)
            add(StoryCard(tr("Distance"), distance, tr("flown"), lapsText, StoryCard.Visual.Ring(minOf(1.0, laps), StoryCard.Symbol.Globe), tr("%@: you flew %@. %@.", y, distance, lapsText), book.distanceKm) { Fmt.distance(it, miles) })

            val days = tr("About %@ days aloft", Fmt.number(hours / 24, 1))
            add(StoryCard(tr("Time"), Fmt.flightTime(hours), tr("above the clouds"), days, StoryCard.Visual.Routes(book.flights), tr("%@: %@ hours in the air. %@.", y, Fmt.number(hours), days), hours, Fmt::flightTime))

            book.routes.firstOrNull()?.takeIf { it.count > 1 }?.let { top ->
                val (a, b) = top.name.split("–")
                val times = tr("flown %@ times", top.count)
                val km = book.flights.first { setOf(it.departure.airport.code, it.arrival.airport.code) == setOf(a, b) }.distanceKm
                // With more than one route the runners-up show too.
                val ranked = topRoutes()
                val visual = if (ranked.size > 1) StoryCard.Visual.Ranking(ranked.map { "${it.first}  ·  ${flights(it.second)}" }) else StoryCard.Visual.Arc(a, b)
                add(StoryCard(tr("Most-flown route"), "$a \u21C4 $b", times, Fmt.distance(km, miles), visual, tr("%@: your most-flown route was %@ to %@, %@.", y, a, b, times)))
            }

            book.longest?.let { f ->
                val a = f.departure.airport.code
                val b = f.arrival.airport.code
                val span = maxOf(Duration.ZERO, Duration.between(f.departure.best, f.arrival.best))
                val detail = listOf(Fmt.distance(f.distanceKm, miles), Fmt.duration(span), month(f)).joinToString(" · ")
                add(StoryCard(tr("Longest flight"), "$a \u2192 $b", tr("longest flight"), detail, StoryCard.Visual.Arc(a, b, f), tr("%@: your longest flight was %@ to %@. %@.", y, a, b, detail)))
            }

            mostDelayed?.let { f ->
                val a = f.departure.airport.code
                val b = f.arrival.airport.code
                val minutes = f.arrival.delayMinutes
                val late = Fmt.duration(Duration.ofMinutes(minutes.toLong()))
                add(StoryCard(
                    tr("Most delayed"), late, tr("late into %@", b), listOf(f.number, "$a \u2192 $b", month(f)).joinToString(" · "),
                    StoryCard.Visual.Ring(minOf(1.0, minutes / 180.0), StoryCard.Symbol.Late), tr("%@: your most delayed flight was %@ from %@ to %@, %@ late.", y, f.number, a, b, late),
                ))
            }

            val shown = (if (hasEarlierFlights) newAirports.map { it.code } else book.airports.map { it.name }).take(8)
            val big = if (hasEarlierFlights) newAirportCount() else trCount(book.airports.size, "%@ airport", "%@ airports")
            val title = if (hasEarlierFlights) newCountryCount() else trCount(book.countries.size, "in %@ country", "in %@ countries")
            add(StoryCard(
                tr("Places"), big, title, if (shown.isEmpty()) tr("Every airport this year was one you had been to before") else "",
                StoryCard.Visual.Chips(shown), tr("%@: %@, %@. %@", y, big, title, shown.joinToString(", ")).trim(),
            ))

            onTime?.let { o ->
                val words = tr("of your flights landed on time")
                val detail = tr("%@ of %@ arrived within 15 minutes of schedule", o.count, o.total)
                add(StoryCard(tr("Punctuality"), "${o.percent}%", words, detail, StoryCard.Visual.Ring(o.share, StoryCard.Symbol.OnTime), tr("%@: %@ %@. %@.", y, "${o.percent}%", words, detail), o.percent.toDouble()) { "${it.roundToInt()}%" })
            }

            val n = book.count
            add(StoryCard(
                tr("Keepsky Prints"), n.toString(), tr("Your year in contrails"), tr("Every path you flew in %@, drawn on one sky.", y),
                StoryCard.Visual.Contrails(Print.overlay(book.flights.map(Print::path))), tr("%@: your year in contrails, %@ flight paths drawn on one sky.", y, n), n.toDouble(),
            ) { it.roundToInt().toString() })

            recap(miles)?.let { add(StoryCard(tr("Year in review"), flights(n), tr("Your year in the air"), "", StoryCard.Visual.Recap(it), it.speech)) }
        }
    }

    /** Null for a year with no flights. */
    fun recap(miles: Boolean): YearRecap? {
        if (isEmpty) return null
        val totals = listOfNotNull(
            // The card's headline already says how many flights, so the grid counts airlines instead.
            tr("Distance") to Fmt.distance(book.distanceKm, miles), tr("Hours") to Fmt.number(hours), tr("Airports") to Fmt.number(book.airports.size.toDouble()),
            tr("Countries") to Fmt.number(book.countries.size.toDouble()), tr("Airlines") to Fmt.number(book.airlines.size.toDouble()), onTime?.let { tr("On time") to "${it.percent}%" },
        ).map { YearRecap.Stat(it.first, it.second) }
        fun route(f: Flight) = "${f.departure.airport.code} \u2192 ${f.arrival.airport.code}"
        val records = listOfNotNull(
            book.longest?.let { YearRecap.Stat(tr("Longest flight"), "${route(it)} · ${Fmt.distance(it.distanceKm, miles)}") },
            mostDelayed?.let { YearRecap.Stat(tr("Most delayed"), "${route(it)} · ${Fmt.delay(it.arrival.delayMinutes)}") },
        )
        val routes = topRoutes().map { "${it.first} · ${trCount(it.second, "%@ flight", "%@ flights")}" }
        val fresh = if (!hasEarlierFlights) null else listOfNotNull(
            newAirportCount().takeIf { newAirports.isNotEmpty() }, newCountryCount().takeIf { newCountries.isNotEmpty() },
            trCount(newAirlines.size, "%@ new airline", "%@ new airlines").takeIf { newAirlines.isNotEmpty() },
        ).joinToString(", ").ifEmpty { null }
        val spoken = listOf(trCount(book.count, "%@ flight", "%@ flights")) + (totals + records).map { "${it.label}: ${it.value}" } +
            listOfNotNull(routes.takeIf { it.isNotEmpty() }?.let { tr("Top routes") + ": " + it.joinToString("; ") }, fresh?.let { tr("New this year") + ": " + it })
        return YearRecap(totals, records, routes, fresh, sentences(listOf(if (year == null) "" else tr("%@ in review.", year)) + spoken))
    }

    private fun newAirportCount() = trCount(newAirports.size, "%@ new airport", "%@ new airports")
    private fun newCountryCount() = trCount(newCountries.size, "%@ new country", "%@ new countries")
    private fun month(f: Flight) = f.departure.airport.zone.let { Period.label(f.departure.scheduled, f.departure.scheduled, hideExact = true, zone = it) }

    companion object {
        fun of(year: Int, all: List<Flight>, now: Instant): YearStory = make(year, all, now)

        /** Totals and records over every year. Nothing is new in it, so it has no pages. */
        fun allTime(all: List<Flight>, now: Instant): YearStory = make(null, all, now)

        private fun make(year: Int?, all: List<Flight>, now: Instant): YearStory {
            val book = Logbook.of(all, now, year)
            // The same book for every year, so sample trips and your own are never mixed.
            val earlier = Logbook.of(all, now).flights.filter { year != null && Logbook.localYear(it) < year }
            val mine = book.flights.sortedBy { it.departure.best }
            val ends = mine.flatMap { listOf(it.departure.airport, it.arrival.airport) }
            val before = earlier.flatMap { listOf(it.departure.airport, it.arrival.airport) }
            fun airline(f: Flight) = f.airlineName.ifEmpty { f.airlineIata }
            val timed = mine.filter { it.source != FlightSource.Manual }
            return YearStory(
                year = year, book = book,
                newAirports = ends.filter { a -> before.none { it.code == a.code } }.distinctBy { it.code },
                newCountries = ends.map { it.country }.filter { c -> c.isNotEmpty() && before.none { it.country == c } }.distinct().sorted(),
                newAirlines = mine.map(::airline).filter { a -> a.isNotEmpty() && earlier.none { airline(it) == a } }.distinct(),
                hasEarlierFlights = earlier.isNotEmpty(),
                onTime = if (timed.isEmpty()) null else OnTime(timed.count { it.arrival.delayMinutes <= 15 }, timed.size),
            )
        }
    }
}

/** "March – November 2026", month and year only, or "14 Mar 2026 – 22 Nov 2026". */
object Period {
    /** Each end in the time of the airport it left from: [zone] and [lastZone]. */
    fun label(first: Instant, last: Instant, hideExact: Boolean, zone: ZoneId, lastZone: ZoneId = zone, locale: Locale = Languages.locale): String {
        val (from, to) = listOf(first.atZone(zone), last.atZone(lastZone)).sortedBy { it.toInstant() }
        if (!hideExact) return listOf(from, to).map { Fmt.dayYear(it.toInstant(), it.zone, locale) }.distinct().joinToString(" – ")
        val a = YearMonth.from(from)
        val b = YearMonth.from(to)
        val whole = Fmt.month(a, locale = locale)
        return when {
            a == b -> whole
            a.year != b.year -> "$whole – ${Fmt.month(b, locale = locale)}"
            // The year comes first in these, so it is the first month that carries it.
            locale.language in setOf("zh", "ja", "ko") -> "$whole – ${Fmt.month(b, year = false, locale)}"
            else -> "${Fmt.month(a, year = false, locale)} – ${Fmt.month(b, locale = locale)}"
        }
    }
}
