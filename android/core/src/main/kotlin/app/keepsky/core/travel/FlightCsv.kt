package app.keepsky.core.travel

import app.keepsky.core.geo.distanceKm
import app.keepsky.core.model.Flight
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Your flights as a table any spreadsheet opens, with the iPhone app's columns, so one app can read the other's file. */
object FlightCsv {
    const val FILE_NAME = "Keepsky flights.csv"
    private const val HEADER = "Date,Flight number,From,To,Dep time,Arr time,Airline,Aircraft,Registration,Seat,Class,Dep terminal,Dep gate,Arr terminal,Arr gate,Delay min,Distance km,Note"
    private val minute = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")
    private val number = Regex("-\\d+(\\.\\d+)?")

    /** Sample trips are never yours to keep. */
    fun export(flights: List<Flight>): String = buildString {
        append(HEADER).append('\n')
        for (f in flights.filter { !it.isSample && !it.isFriend }.sortedBy { it.departure.scheduled }) {
            val out = f.departure
            val into = f.arrival
            fun local(at: Instant, zone: ZoneId) = minute.format(at.atZone(zone))
            listOf(
                out.scheduled.atZone(out.airport.zone).toLocalDate().toString(), f.number, out.airport.code, into.airport.code,
                local(out.best, out.airport.zone), local(into.best, into.airport.zone), f.airlineName, f.aircraft?.model, f.aircraft?.registration,
                f.seat, f.cabin, out.terminal, out.gate, into.terminal, into.gate, "${out.delayMinutes}", "${f.distanceKm.toInt()}", f.notes,
            ).joinTo(this, ",", transform = ::cell)
            append('\n')
        }
    }

    private val afterSemicolon = Regex("(;\\s*)(?=[=+@])")

    private fun cell(value: String?): String {
        val v = value.orEmpty()
        // A cell that starts like a formula would run in a spreadsheet. A number such as -5 stays as it is.
        val formula = v.isNotEmpty() && (v[0] in "=+@\t\r" || v[0] == '-' && !number.matches(v))
        // Where a spreadsheet splits at semicolons, what follows one is a cell of its own.
        val safe = (if (formula) "'$v" else v).replace(afterSemicolon, "$1'")
        return "\"${safe.replace("\"", "\"\"")}\""
    }
}
