package app.keepsky.core.passport

import app.keepsky.core.flight.FlightClock
import app.keepsky.core.flight.Fmt
import app.keepsky.core.geo.GeoMath
import app.keepsky.core.geo.distanceKm
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Coord
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import app.keepsky.core.model.FlightSource
import java.time.Duration
import java.time.Instant
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/** Facts about one finished flight, so every place that asks "was this a red-eye?" gets one answer. */
object Traits {
    /** Times typed or imported are only the schedule, and say nothing about being late. */
    fun hasRealTimes(f: Flight): Boolean = f.source != FlightSource.Manual

    private fun localHour(f: Flight): Int = f.departure.best.atZone(f.departure.airport.zone).hour

    /** Leaves between 21:00 and 03:00 and spends more than four hours in the air. */
    fun isRedEye(f: Flight): Boolean = localHour(f).let { it >= 21 || it < 3 } && Duration.between(FlightClock.takeoff(f), FlightClock.landing(f)) > Duration.ofHours(4)

    fun isDawnDeparture(f: Flight): Boolean = localHour(f) in 4..6

    /** Up to 15 minutes late still counts. */
    fun isOnTime(f: Flight): Boolean = f.arrival.delayMinutes <= 15
    fun arrivedEarly(f: Flight): Boolean = hasRealTimes(f) && f.arrival.delayMinutes <= -10
    fun hadLongDelay(f: Flight): Boolean = hasRealTimes(f) && f.arrival.delayMinutes >= 180

    fun path(f: Flight): List<Coord> = GeoMath.greatCircle(f.departure.airport.coord, f.arrival.airport.coord)

    /** The shorter way between two places on one side of the equator stays on that side, so the ends decide it. */
    fun crossesEquator(f: Flight): Boolean = f.departure.airport.lat * f.arrival.airport.lat < 0

    /** At 180 degrees, which the date line follows over open ocean. */
    fun crossesDateLine(path: List<Coord>): Boolean = path.zipWithNext().any { (a, b) -> abs(a.lon - b.lon) > 180 }
    fun isPolar(path: List<Coord>): Boolean = path.any { abs(it.lat) >= 66.56 }

    /** Minutes on the ground between two flights at one airport, within a day. */
    fun layoverMinutes(a: Flight, b: Flight): Int? {
        if (a.arrival.airport.code != b.departure.airport.code) return null
        return (Duration.between(a.arrival.best, b.departure.best).seconds / 60).toInt().takeIf { it in 0..24 * 60 }
    }
}

enum class Continent {
    Africa, Antarctica, Asia, Europe, NorthAmerica, Oceania, SouthAmerica;

    companion object {
        private val southAmerican = setOf(
            "Asuncion", "Bahia", "Belem", "Boa_Vista", "Bogota", "Buenos_Aires", "Campo_Grande", "Caracas", "Catamarca", "Cayenne", "Cordoba", "Cuiaba", "Eirunepe", "Fortaleza",
            "Guayaquil", "Guyana", "Jujuy", "La_Paz", "Lima", "Maceio", "Manaus", "Mendoza", "Montevideo", "Noronha", "Paramaribo", "Porto_Velho", "Punta_Arenas", "Recife",
            "Rio_Branco", "Santarem", "Santiago", "Sao_Paulo", "Araguaina",
        )
        private val africanIslands = setOf(
            "Indian/Antananarivo", "Indian/Comoro", "Indian/Mahe", "Indian/Mauritius", "Indian/Mayotte", "Indian/Reunion", "Atlantic/Cape_Verde", "Atlantic/St_Helena",
        )

        /** From an airport's time zone, which every airport has. */
        fun of(tz: String): Continent? {
            val region = tz.substringBefore('/')
            val place = tz.substringAfter('/', "")
            return when {
                place.isEmpty() -> null
                tz in africanIslands -> Africa
                else -> when (region) {
                    "Africa" -> Africa
                    "Europe", "Arctic" -> Europe
                    "Antarctica" -> Antarctica
                    "Australia" -> Oceania
                    "Asia" -> if (place == "Nicosia" || place == "Famagusta") Europe else Asia
                    "Indian" -> Asia
                    "Pacific" -> if (place == "Easter" || place == "Galapagos") SouthAmerica else Oceania
                    "Atlantic" -> when (place) {
                        "Bermuda" -> NorthAmerica
                        "Stanley", "South_Georgia" -> SouthAmerica
                        else -> Europe // Azores, Canary, Madeira, Faroe, Reykjavik
                    }
                    "America" -> if (place.startsWith("Argentina/") || place in southAmerican) SouthAmerica else NorthAmerica
                    else -> null
                }
            }
        }
    }
}

enum class BadgeSection {
    Places, Distance, Journeys, Timekeeping, Fun;

    val title: String
        get() = when (this) {
            Places -> tr("Places")
            Distance -> tr("Distance")
            Journeys -> tr("Journeys")
            Timekeeping -> tr("Timekeeping")
            Fun -> tr("Just for fun")
        }
    val families: List<BadgeFamily> get() = BadgeFamily.entries.filter { it.section == this }
}

private const val MOON_KM = 384_400.0

/** Badges about one thing. [levels] is what each level needs, lowest first; distances in kilometres. The iPhone's ids and levels. */
enum class BadgeFamily(val id: String, val section: BadgeSection, vararg val levels: Double) {
    Airports("airports", BadgeSection.Places, 5.0, 10.0, 25.0, 50.0, 100.0),
    Countries("countries", BadgeSection.Places, 2.0, 5.0, 10.0, 25.0, 50.0),
    Continents("continents", BadgeSection.Places, 2.0, 3.0, 4.0, 5.0, 6.0),
    Airlines("airlines", BadgeSection.Places, 2.0, 5.0, 10.0, 20.0),
    Distance("distance", BadgeSection.Distance, 10_000.0, GeoMath.EARTH_CIRCUMFERENCE_KM, 100_000.0, MOON_KM, 2 * MOON_KM),
    Flights("flights", BadgeSection.Distance, 1.0, 10.0, 25.0, 50.0, 100.0, 250.0),
    Longest("longest", BadgeSection.Distance, 1_500.0, 3_000.0, 6_000.0, 9_000.0, 12_000.0),
    RedEye("redEye", BadgeSection.Journeys, 1.0, 5.0, 10.0),
    Dawn("dawn", BadgeSection.Journeys, 1.0, 5.0, 10.0),
    DateLine("dateLine", BadgeSection.Journeys, 1.0, 5.0),
    Equator("equator", BadgeSection.Journeys, 1.0, 5.0),
    Polar("polar", BadgeSection.Journeys, 1.0),
    RoundTrip("roundTrip", BadgeSection.Journeys, 1.0, 5.0, 10.0),
    OnTime("onTime", BadgeSection.Timekeeping, 3.0, 5.0, 10.0, 25.0),
    Early("early", BadgeSection.Timekeeping, 1.0, 5.0, 10.0),
    LongDelay("longDelay", BadgeSection.Fun, 1.0),
    Layover("layover", BadgeSection.Fun, 1.0, 5.0);

    val title: String
        get() = when (this) {
            Airports -> tr("Gate Hopper")
            Countries -> tr("Border Crosser")
            Continents -> tr("Continental Drift")
            Airlines -> tr("Airline Sampler")
            Distance -> tr("Long Way Round")
            Flights -> tr("Wheels Up")
            Longest -> tr("Long Hauler")
            RedEye -> tr("Night Owl")
            Dawn -> tr("Dawn Patrol")
            DateLine -> tr("Time Traveller")
            Equator -> tr("Line Crosser")
            Polar -> tr("Polar Route")
            RoundTrip -> tr("There and Back")
            OnTime -> tr("Clockwork")
            Early -> tr("Ahead of Schedule")
            LongDelay -> tr("Worth the Wait")
            Layover -> tr("Terminal Tourist")
        }

    val howToEarn: String
        get() = when (this) {
            Airports -> tr("Fly from or to different airports.")
            Countries -> tr("Take off or land in different countries.")
            Continents -> tr("Fly to airports on different continents.")
            Airlines -> tr("Fly with different airlines.")
            Distance -> tr("Add up the distance of every flight you take.")
            Flights -> tr("Take flights. Every landing counts.")
            Longest -> tr("Fly farther in a single flight.")
            RedEye -> tr("Take an overnight flight: leave between 9 pm and 3 am local time and stay in the air for more than 4 hours.")
            Dawn -> tr("Leave between 4 and 7 am local time.")
            DateLine -> tr("Cross the international date line, at 180° longitude.")
            Equator -> tr("Fly from one side of the equator to the other.")
            Polar -> tr("Fly inside the Arctic or Antarctic Circle.")
            RoundTrip -> tr("Fly the same route in both directions.")
            OnTime -> tr("Land on time (15 minutes late at most) flight after flight. Your best run is kept, so a late flight never takes a badge away.")
            Early -> tr("Reach the gate 10 minutes or more ahead of schedule.")
            LongDelay -> tr("Arrive 3 hours or more behind schedule. You made it anyway.")
            Layover -> tr("Wait 2 hours or more between two flights at the same airport.")
        }

    /** What a level asks for: "25 airports", "Once around the Earth". [level] counts from 1. */
    fun caption(level: Int, miles: Boolean): String {
        val needs = levels[level - 1]
        val n = needs.roundToInt()
        return when (this) {
            Airports -> tr("%@ airports", n)
            Countries -> tr("%@ countries", n)
            Continents -> tr("%@ continents", n)
            Airlines -> tr("%@ airlines", n)
            Distance -> when (level) {
                2 -> tr("Once around the Earth")
                4 -> tr("All the way to the Moon")
                5 -> tr("To the Moon and back")
                else -> tr("%@ flown", Fmt.distance(needs, miles))
            }
            Flights -> if (n == 1) tr("Your first flight") else tr("%@ flights", n)
            Longest -> tr("%@ in one flight", Fmt.distance(needs, miles))
            RedEye -> if (n == 1) tr("Your first red-eye") else tr("%@ red-eyes", n)
            Dawn -> if (n == 1) tr("Your first dawn departure") else tr("%@ dawn departures", n)
            DateLine, Equator -> if (n == 1) tr("Crossed once") else tr("Crossed %@ times", n)
            Polar -> tr("Inside a polar circle")
            RoundTrip -> if (n == 1) tr("One route both ways") else tr("%@ routes both ways", n)
            OnTime -> tr("%@ on time in a row", n)
            Early -> if (n == 1) tr("Arrived early once") else tr("Arrived early %@ times", n)
            LongDelay -> tr("Made it through a 3-hour delay")
            Layover -> if (n == 1) tr("One long layover") else tr("%@ long layovers", n)
        }
    }

    companion object {
        fun of(id: String): BadgeFamily? = entries.firstOrNull { it.id == id }
    }
}

/** A level the logbook has earned: which flight did it, and when that one landed. */
data class EarnedLevel(val family: BadgeFamily, val level: Int, val flightId: String, val at: Instant) {
    val id: String get() = "${family.id}.$level"
}

/** How far one family is. */
data class Badge(val family: BadgeFamily, val value: Double, val earned: List<EarnedLevel>) {
    val level: Int get() = earned.size
    val isUnlocked: Boolean get() = earned.isNotEmpty()
    val next: Double? get() = family.levels.getOrNull(level)
    /** Towards the next level, counted from zero: 12 of 25 is 0.48. */
    val progress: Double get() = next?.let { (value / it).coerceIn(0.0, 1.0) } ?: 1.0

    /** "12 of 25", or "All levels earned". */
    fun status(miles: Boolean): String {
        fun amount(v: Double) = if (family == BadgeFamily.Distance || family == BadgeFamily.Longest) Fmt.distance(v, miles) else Fmt.number(floor(v))
        return next?.let { tr("%@ of %@", amount(value), amount(it)) } ?: tr("All levels earned")
    }

    fun spoken(miles: Boolean): String = "${if (isUnlocked) tr("Level %@ of %@", level, family.levels.size) else tr("Not earned yet")}, ${status(miles)}"
}

data class BadgeBoard(val badges: List<Badge>, /** From the sample trips, because there are no flights of your own yet. */ val isSample: Boolean) {
    /** Oldest first. */
    val earned: List<EarnedLevel> = badges.flatMap { it.earned }.sortedWith(compareBy({ it.at }, { it.id }))
    val total: Int get() = BadgeFamily.entries.sumOf { it.levels.size }

    operator fun get(family: BadgeFamily): Badge = badges.first { it.family == family }

    /** The newest levels, one for each family. */
    fun latest(count: Int): List<EarnedLevel> = earned.asReversed().distinctBy { it.family }.take(count)
}

object Achievements {
    /** Yours that have landed, in that order; the sample trips only while there are none of yours, as in the logbook. */
    fun counted(all: List<Flight>, now: Instant): List<Flight> {
        val (samples, own) = all.filter { !it.isFriend && it.phase != FlightPhase.Cancelled && it.arrival.best <= now }.partition { it.isSample }
        return own.ifEmpty { samples }.sortedWith(compareBy({ it.arrival.best }, { it.id }))
    }

    /** The same logbook always gives the same board. Slow for thousands of flights, so call it away from the screen's thread. */
    fun evaluate(all: List<Flight>, now: Instant): BadgeBoard {
        val tally = Tally()
        val earned = BadgeFamily.entries.associateWith { mutableListOf<EarnedLevel>() }
        val counted = counted(all, now)
        for (f in counted) {
            tally.add(f)
            for ((family, have) in earned) {
                val value = tally[family]
                while (have.size < family.levels.size && value >= family.levels[have.size] - 1e-9) have += EarnedLevel(family, have.size + 1, f.id, f.arrival.best)
            }
        }
        return BadgeBoard(earned.map { (family, have) -> Badge(family, tally[family], have) }, isSample = counted.firstOrNull()?.isSample == true)
    }

    private class Tally {
        private val airports = HashSet<String>()
        private val countries = HashSet<String>()
        private val continents = HashSet<Continent>()
        private val airlines = HashSet<String>()
        private val routes = HashSet<String>()
        private val roundTrips = HashSet<Set<String>>()
        private val counts = HashMap<BadgeFamily, Double>()
        private var streak = 0
        private var previous: Flight? = null

        operator fun get(family: BadgeFamily): Double = counts[family] ?: 0.0
        private fun count(family: BadgeFamily, on: Boolean) { if (on) counts[family] = this[family] + 1 }

        fun add(f: Flight) {
            for (a in listOf(f.departure.airport, f.arrival.airport)) {
                if (a.code.isNotEmpty() && a.code != "???") airports += a.code
                if (a.country.isNotEmpty()) countries += a.country
                Continent.of(a.tz)?.let { continents += it }
            }
            f.airlineIata.trim().uppercase().ifEmpty { f.airlineName.trim().lowercase() }.takeIf { it.isNotEmpty() }?.let { airlines += it }
            counts[BadgeFamily.Airports] = airports.size.toDouble()
            counts[BadgeFamily.Countries] = countries.size.toDouble()
            counts[BadgeFamily.Continents] = continents.size.toDouble()
            counts[BadgeFamily.Airlines] = airlines.size.toDouble()
            counts[BadgeFamily.Distance] = this[BadgeFamily.Distance] + f.distanceKm
            counts[BadgeFamily.Longest] = maxOf(this[BadgeFamily.Longest], f.distanceKm)

            val path = Traits.path(f)
            count(BadgeFamily.Flights, true)
            count(BadgeFamily.RedEye, Traits.isRedEye(f))
            count(BadgeFamily.Dawn, Traits.isDawnDeparture(f))
            count(BadgeFamily.DateLine, Traits.crossesDateLine(path))
            count(BadgeFamily.Equator, Traits.crossesEquator(f))
            count(BadgeFamily.Polar, Traits.isPolar(path))

            val from = f.departure.airport.code
            val to = f.arrival.airport.code
            if (from != to) {
                routes += "$from>$to"
                if ("$to>$from" in routes) roundTrips += setOf(from, to)
            }
            counts[BadgeFamily.RoundTrip] = roundTrips.size.toDouble()

            // A flight without real times neither adds to a run nor breaks it. The best run is kept.
            if (Traits.hasRealTimes(f)) streak = if (Traits.isOnTime(f)) streak + 1 else 0
            counts[BadgeFamily.OnTime] = maxOf(this[BadgeFamily.OnTime], streak.toDouble())
            count(BadgeFamily.Early, Traits.arrivedEarly(f))
            count(BadgeFamily.LongDelay, Traits.hadLongDelay(f))
            count(BadgeFamily.Layover, previous?.let { Traits.layoverMinutes(it, f) }?.let { it >= 120 } == true)
            previous = f
        }
    }

    /**
     * The levels to celebrate now, at most one for each family, and the ones that count as seen from here on.
     *
     * [since] is when badges were first looked at on this phone, null for never. Whatever was earned before then is
     * history: an old logbook, or one just imported, would fill the screen.
     */
    fun celebrations(board: BadgeBoard, since: Instant?, seen: Set<String>): Pair<List<EarnedLevel>, Set<String>> {
        if (board.isSample) return emptyList<EarnedLevel>() to seen
        val new = board.earned.filter { it.id !in seen }
        val show = if (since == null) emptyList() else new.filter { it.at > since }.groupBy { it.family }.map { (_, levels) -> levels.maxBy { it.level } }
        return show.sortedWith(compareBy({ it.at }, { it.family })) to seen + new.map { it.id }
    }
}
