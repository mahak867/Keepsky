package app.keepsky.core.server

import app.keepsky.core.flight.FlightClock
import app.keepsky.core.flight.Fmt
import app.keepsky.core.geo.GeoMath
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Endpoint
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import app.keepsky.core.model.LivePosition
import kotlinx.serialization.Serializable
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * What a live page shows, as the page's script reads it (backend/src/sharePage.ts). Times are milliseconds since 1970.
 * Never the seat, cabin, booking code, notes or anyone's name. The iPhone also sends the path flown (`trk`), which
 * Android doesn't record.
 */
@Serializable
data class LiveSummary(
    val v: Int = 1,
    val number: String,
    val airline: String,
    val airlineCode: String,
    /** A phase by the iPhone's name for it, "enRoute". */
    val status: String,
    val dep: End,
    val arr: End,
    val pos: Position? = null,
    /** When the times or status were last confirmed. */
    val updated: Long,
    val ldg: Long? = null,
    val eta: Estimate? = null,
    val div: String? = null,
    val units: String,
) {
    @Serializable
    data class End(
        val code: String, val city: String, val tz: String, val sched: Long, val est: Long? = null, val act: Long? = null,
        val terminal: String? = null, val gate: String? = null, val delay: Int, val lat: Double? = null, val lon: Double? = null, val belt: String? = null,
    )

    /** Landing worked out from the plane's own distance and speed. [km] were left then. */
    @Serializable
    data class Estimate(val at: Long, val km: Double)

    @Serializable
    data class Position(val lat: Double, val lon: Double, val alt: Double? = null, val kt: Double? = null, val hdg: Double? = null, val at: Long)

    companion object {
        private val recent: Duration = Duration.ofMinutes(30)

        fun of(f: Flight, now: Instant, miles: Boolean): LiveSummary {
            val phase = FlightClock.phase(f, now)
            val moving = phase == FlightPhase.EnRoute || phase == FlightPhase.TaxiOut
            val fix = f.position?.takeIf { moving && !it.onGround && Duration.between(it.reportedAt, now) < recent }
            return LiveSummary(
                number = f.number, airline = f.airlineName.take(60), airlineCode = f.airlineIata.ifEmpty { f.number.take(2) }, status = phase.wire,
                dep = end(f.departure), arr = end(f.arrival, belt = true),
                pos = fix?.let { Position(place(it.lat), place(it.lon), it.altitudeFt, it.groundSpeedKt, it.trackDeg, it.reportedAt.toEpochMilli()) },
                updated = minOf(f.lastUpdated ?: now, now).toEpochMilli(),
                ldg = FlightClock.landing(f).toEpochMilli().takeIf { phase != FlightPhase.Cancelled },
                eta = fix?.takeIf { f.arrival.actual == null }?.let { landing(it, f) },
                div = f.divertedTo?.code.takeIf { phase == FlightPhase.Diverted }, units = if (miles) "mi" else "km",
            )
        }

        private fun end(e: Endpoint, belt: Boolean = false): End {
            val at = e.airport
            val known = at.code.isNotEmpty() && at.code != "???" && (at.lat != 0.0 || at.lon != 0.0)
            return End(
                code = at.code, city = at.place.take(60), tz = at.tz, sched = e.scheduled.toEpochMilli(), est = e.revised?.toEpochMilli(), act = e.actual?.toEpochMilli(),
                terminal = short(e.terminal), gate = short(e.gate), delay = e.delayMinutes, lat = if (known) place(at.lat) else null, lon = if (known) place(at.lon) else null,
                belt = if (belt) short(e.baggageBelt) else null,
            )
        }

        /** The distance left at the speed it flies, and up to ten minutes for the approach. */
        private fun landing(fix: LivePosition, f: Flight): Estimate? {
            val speed = fix.groundSpeedKt?.takeIf { it >= 100 } ?: return null
            val km = GeoMath.distanceKm(fix.coord, (f.divertedTo ?: f.arrival.airport).coord)
            if (km <= 5) return null
            val approach = if (speed > 250) 600 * minOf(1.0, km / 180) else 0.0
            return Estimate(fix.reportedAt.toEpochMilli() + ((km / (speed * 1.852) * 3600 + approach) * 1000).roundToLong(), Math.round(km).toDouble())
        }

        /** Three decimals, about 100 metres: plenty for a map. */
        private fun place(degrees: Double): Double = Math.round(degrees * 1000) / 1000.0
        private fun short(text: String?): String? = text?.trim()?.take(12)?.ifEmpty { null }
    }
}

/** The iPhone's name for the same thing, on its way to other devices: "EnRoute" is "enRoute". */
internal val Enum<*>.wire: String get() = name.replaceFirstChar(Char::lowercase)

/** The page's content as rows, made from the very summary that is sent, so you see what your family sees. */
data class LivePreview(val rows: List<Row>) {
    data class Row(val label: String, val value: String, val details: List<String> = emptyList())

    companion object {
        fun of(s: LiveSummary): LivePreview {
            val phase = FlightPhase.entries.firstOrNull { it.wire == s.status } ?: FlightPhase.Unknown
            val delay = if (phase.hasDeparted) s.arr.delay else s.dep.delay
            val status = when {
                phase == FlightPhase.Diverted && s.div != null -> tr("Diverted to %@", s.div)
                phase != FlightPhase.Cancelled && phase != FlightPhase.Diverted && abs(delay) >= 5 -> phase.label + " · " + Fmt.delay(delay)
                else -> phase.label
            }
            val map = when {
                s.dep.lat == null || s.arr.lat == null -> tr("No map: an airport's location is unknown")
                s.pos != null -> tr("Live position on the route")
                else -> tr("The planned route")
            }
            return LivePreview(
                listOfNotNull(
                    Row(tr("Status"), status), end(s.dep, tr("Departure")), end(s.arr, tr("Arrival")),
                    s.eta?.let { Row(tr("Landing estimate"), tr("%@, from its speed and distance", time(it.at, s.arr.tz))) }, Row(tr("Map"), map),
                ),
            )
        }

        private fun end(e: LiveSummary.End, label: String) = Row(
            label, "${e.code} · ${time(e.act ?: e.est ?: e.sched, e.tz)}",
            listOfNotNull(e.terminal?.let { tr("Terminal %@", it) }, e.gate?.let { tr("Gate %@", it) }, e.belt?.let { tr("Belt %@", it) }),
        )

        private fun time(ms: Long, tz: String): String = Fmt.time(Instant.ofEpochMilli(ms), runCatching { ZoneId.of(tz) }.getOrDefault(ZoneOffset.UTC))
    }
}
