package app.keepsky.core.travel

import app.keepsky.core.model.Airport
import app.keepsky.core.model.Flight
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.time.Duration
import java.time.Instant
import java.util.Locale

/** Links that hand a trip on to other apps and sites: rides, chats, check-in. Opened only when you tap one. */
object TripLinks {
    /** [toAirport] is false for a ride that starts there, after you land. */
    data class Ride(val name: String, val url: String, val toAirport: Boolean)

    /** From the DigiYatra Foundation, for flights that leave from an Indian airport. */
    const val DIGI_YATRA = "https://play.google.com/store/apps/details?id=org.digiyatra.org"

    fun isIndia(a: Airport): Boolean = a.country.lowercase(Locale.ROOT).let { it == "india" || it == "in" }

    /** To the airport you leave from until you have left, then from the one you land at. Ola and Rapido only run in India. */
    fun rides(f: Flight, departed: Boolean): List<Ride> {
        val a = if (departed) f.arrival.airport else f.departure.airport
        if (a.coord.lat == 0.0 && a.coord.lon == 0.0) return emptyList()
        val lat = "%.5f".format(Locale.ROOT, a.coord.lat)
        val lon = "%.5f".format(Locale.ROOT, a.coord.lon)
        val uber = link("https://m.uber.com/ul/", "action" to "setPickup") {
            val end = if (departed) "pickup" else "dropoff"
            (if (departed) emptyList() else listOf("pickup" to "my_location")) + listOf("$end[latitude]" to lat, "$end[longitude]" to lon, "$end[nickname]" to a.name)
        }
        // Ola's own link: it opens the app where there is one, and Ola's site otherwise.
        val ola = link("https://olawebcdn.com/assets/ola-universal-link.html") {
            (if (departed) listOf("lat" to lat, "lng" to lon, "address" to a.name) else listOf("drop_lat" to lat, "drop_lng" to lon, "drop_address" to a.name)) + ("landing_page" to "bk")
        }
        return listOfNotNull(
            Ride("Uber", uber, !departed), Ride("Ola", ola, !departed).takeIf { isIndia(a) },
            // Rapido has no public link that fills in a place, so this only opens it.
            Ride("Rapido", "https://www.rapido.bike/", !departed).takeIf { isIndia(a) },
        )
    }

    fun whatsApp(text: String): String = link("https://wa.me/", "text" to text)

    /** A search for the airline's own page. Keepsky has no list of airline sites, so it doesn't guess an address. */
    fun checkIn(f: Flight): String? {
        val airline = f.airlineName.ifBlank { f.airlineIata }
        return if (airline.isBlank()) null else link("https://www.google.com/search", "q" to "$airline web check-in ${f.number}")
    }

    /** Usually from 48 hours before until about 45 minutes before. */
    fun isCheckInTime(f: Flight, now: Instant): Boolean = Duration.between(now, f.departure.best).let { it > Duration.ofMinutes(45) && it < Duration.ofHours(48) }

    private fun link(base: String, vararg fixed: Pair<String, String>, more: () -> List<Pair<String, String>> = { emptyList() }): String =
        base.toHttpUrl().newBuilder().apply { (fixed.toList() + more()).forEach { (k, v) -> addQueryParameter(k, v) } }.build().toString()
}
