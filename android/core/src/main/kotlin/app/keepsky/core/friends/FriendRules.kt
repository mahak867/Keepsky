package app.keepsky.core.friends

import app.keepsky.core.flight.FlightClock
import app.keepsky.core.flight.Fmt
import app.keepsky.core.geo.GeoMath
import app.keepsky.core.i18n.tr
import app.keepsky.core.i18n.trCount
import app.keepsky.core.model.Airport
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import java.text.Normalizer
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

object FriendRules {
    /** The server's alphabet: no 0, O, 1, I or L, which are easy to mix up. */
    private val CODE = Regex("[2-9A-HJKMNP-Z]{8}")
    private val LINK = Regex("/f/([^/?#\\s]*)", RegexOption.IGNORE_CASE)
    private val SPACES = Regex("\\s+")
    private val GAPS = Regex("[\\s\\p{Z}\\p{Pd}\\u2212]")

    fun firstName(name: String): String = name.trim().split(SPACES).first().ifEmpty { name }

    /** The eight letters and digits of whatever was typed or pasted, a whole link included; null when it can't be a code. */
    fun readCode(raw: String): String? {
        val part = LINK.find(raw)?.groupValues?.get(1) ?: raw
        return Normalizer.normalize(part, Normalizer.Form.NFKC).uppercase().replace(GAPS, "").takeIf(CODE::matches)
    }

    /** The code letter by letter, so TalkBack spells it instead of trying to say it as a word. */
    fun spoken(code: String): String = code.filter(Char::isLetterOrDigit).toList().joinToString(", ")

    /**
     * The person's own landed flights as totals, counted as on the iPhone and the web: nothing made up, nothing
     * cancelled or still to come. A diverted flight counts to where it really went. [samples] counts the sample trips
     * instead, for the made-up friends only.
     */
    fun card(flights: List<Flight>, now: Instant, zone: ZoneId = ZoneId.systemDefault(), samples: Boolean = false): CompareCard {
        val landed = flights.filter { !it.isFriend && it.isSample == samples && it.phase != FlightPhase.Cancelled && it.arrival.best <= now }
        val year = now.atZone(zone).year
        // The year is the one on the calendar where the flight left.
        val part = landed.filter { it.departure.scheduled.atZone(it.departure.airport.zone).year == year }
        return CompareCard(totals(landed), CompareCard.Year(year, totals(part)), countries(landed))
    }

    private fun ends(f: Flight): List<Airport> = listOf(f.departure.airport, f.divertedTo ?: f.arrival.airport)

    private fun countries(flights: List<Flight>): List<String> =
        flights.flatMap { f -> ends(f).map { it.country } }.filter { it.isNotEmpty() }.distinct().sorted()

    /** 0 when an airport's place isn't known. */
    private fun km(f: Flight): Double {
        val (a, b) = ends(f).map { it.coord }
        return if ((a.lat == 0.0 && a.lon == 0.0) || (b.lat == 0.0 && b.lon == 0.0)) 0.0 else GeoMath.distanceKm(a, b)
    }

    private fun hours(f: Flight): Double = Duration.between(FlightClock.takeoff(f), FlightClock.landing(f)).seconds.coerceAtLeast(0) / 3600.0

    private fun totals(flights: List<Flight>) = FriendTotals(
        flights = flights.size,
        km = flights.sumOf(::km).roundToInt(),
        hours = flights.sumOf(::hours).roundToInt(),
        countries = countries(flights).size,
        airports = flights.flatMap { f -> ends(f).map { it.code } }.distinct().size,
        longestKm = (flights.maxOfOrNull(::km) ?: 0.0).roundToInt(),
    )

    /** "1.5 times around Earth". */
    fun laps(km: Int): String {
        val laps = km / GeoMath.EARTH_CIRCUMFERENCE_KM
        return if (laps < 0.1) tr("less than a tenth of the way round Earth") else tr("%@ times around Earth", Fmt.number(laps, 1))
    }

    fun flights(n: Int): String = trCount(n, "%@ flight", "%@ flights")
    fun countries(n: Int): String = trCount(n, "%@ country", "%@ countries")
}
