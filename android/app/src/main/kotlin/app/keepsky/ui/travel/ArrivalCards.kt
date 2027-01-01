package app.keepsky.ui.travel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.LocalTaxi
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.FlightClock
import app.keepsky.core.flight.Fmt
import app.keepsky.core.geo.GeoMath
import app.keepsky.core.i18n.tr
import app.keepsky.core.i18n.trCount
import app.keepsky.core.model.Flight
import app.keepsky.core.travel.ArrivalForecast
import app.keepsky.core.travel.Daylight
import app.keepsky.core.travel.Emissions
import app.keepsky.core.travel.JetLag
import app.keepsky.core.travel.TripLinks
import app.keepsky.ui.detail.Facts
import app.keepsky.ui.detail.cabinName
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.PillButton
import app.keepsky.ui.kit.SectionTitle
import app.keepsky.ui.share.LocalSharing
import app.keepsky.ui.share.shareMessage
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space
import java.time.Instant
import kotlin.math.abs

/** Light or dark where you land, and what the change of clock does to you. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ArrivalCard(f: Flight, modifier: Modifier = Modifier) {
    val c = Keepsky.colors
    val a = f.arrival.airport
    val landing = FlightClock.landing(f)
    val light = remember(a.coord, landing) { Daylight.isLight(a.coord, landing) }
    val turn = remember(a.coord, landing) { Daylight.next(a.coord, landing, rising = !light) }
    val lag = remember(f) { JetLag.of(f) }
    KeepskyCard(modifier) {
        SectionTitle(tr("On arrival"))
        Row(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(Space.m), Alignment.CenterVertically) {
            Icon(if (light) Icons.Rounded.WbSunny else Icons.Rounded.NightsStay, null, Modifier.size(26.dp), tint = if (light) c.warn else c.sky)
            Column(Modifier.weight(1f)) {
                Text(if (light) tr("You land in daylight") else tr("You land in the dark"), style = MaterialTheme.typography.titleMedium, color = c.ink)
                if (turn != null) {
                    val time = Fmt.timeNamingZone(turn, a.zone, a.place)
                    Text(if (light) tr("Sunset at %@: %@", a.place, time) else tr("Sunrise at %@: %@", a.place, time), style = MaterialTheme.typography.bodyMedium, color = c.muted)
                }
            }
        }
        Hairline()
        val hours = Fmt.number(abs(lag.shiftHours), if (lag.shiftHours % 1 == 0.0) 0 else 1)
        val shift = if (abs(lag.shiftHours) < 0.5) tr("Same time zone") else tr("%@ h · %@", (if (lag.shiftHours > 0) "+" else "−") + hours, lag.direction)
        FlowRow(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, Arrangement.SpaceBetween) {
            Text(tr("Jet lag"), style = MaterialTheme.typography.bodyLarge, color = c.ink)
            Text(shift, style = Keepsky.type.small, color = c.ink)
        }
        if (lag.recoveryDays > 0) Text(trCount(lag.recoveryDays, "Expect about %@ day to adjust.", "Expect about %@ days to adjust."), style = MaterialTheme.typography.bodyMedium, color = c.muted)
        for (t in lag.tips) Row(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(Space.s)) {
            Text("•", Modifier.clearAndSetSemantics { }, style = MaterialTheme.typography.bodyMedium, color = c.route)
            Text(t, style = MaterialTheme.typography.bodyMedium, color = c.ink)
        }
        LandingWeather(f)
    }
}

/** From gate to gate as it looks now, leg by leg. */
@Composable
fun ArrivalForecastCard(f: Flight, now: Instant, modifier: Modifier = Modifier) {
    val c = Keepsky.colors
    val plan = ArrivalForecast.of(f, now)
    val from = f.departure.airport
    val to = f.arrival.airport
    KeepskyCard(modifier) {
        SectionTitle(tr("Arrival forecast"))
        Text(
            if (plan.lateMinutes <= -5) tr("Arrives %@ min early", -plan.lateMinutes) else if (plan.lateMinutes >= 5) tr("Arrives %@ min late", plan.lateMinutes) else tr("Arrives on time"),
            style = Keepsky.type.figure, color = if (plan.lateMinutes >= 15) c.warn else if (plan.lateMinutes <= -5) c.ok else c.ink,
        )
        Text(tr("Against the scheduled %@. This is our own estimate, not the airline's.", Fmt.timeNamingZone(f.arrival.scheduled, to.zone, to.place)), style = MaterialTheme.typography.bodyMedium, color = c.muted)
        val steps = listOf(
            Triple(tr("Leaves the gate"), Fmt.timeNamingZone(plan.out, from.zone, from.place), true), Triple(tr("Taxi out"), Fmt.duration(plan.taxiOut), false),
            Triple(tr("Takeoff"), Fmt.timeNamingZone(plan.takeoff, from.zone, from.place), true), Triple(tr("Air time"), Fmt.duration(plan.air), false),
            Triple(tr("Landing"), Fmt.timeNamingZone(plan.landing, to.zone, to.place), true), Triple(tr("Taxi in"), Fmt.duration(plan.taxiIn), false),
            Triple(tr("At the gate"), Fmt.timeNamingZone(plan.gate, to.zone, to.place), true),
        )
        Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
            for ((what, value, isMoment) in steps) Row(Modifier.clearAndSetSemantics { contentDescription = "$what, $value" }, Arrangement.spacedBy(Space.m), Alignment.CenterVertically) {
                Text(what, Modifier.weight(1f).padding(start = if (isMoment) 0.dp else Space.m), style = if (isMoment) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium, color = if (isMoment) c.ink else c.muted)
                Text(value, style = if (isMoment) Keepsky.type.small else MaterialTheme.typography.bodyMedium, color = if (isMoment) c.ink else c.muted)
            }
        }
        Text(tr("Estimated from the airline's times, our delay forecast and typical taxi times. It updates as the flight progresses."), style = MaterialTheme.typography.bodySmall, color = c.muted)
    }
}

@Composable
fun FootprintCard(f: Flight, miles: Boolean, modifier: Modifier = Modifier) {
    val km = GeoMath.distanceKm(f.departure.airport.coord, f.arrival.airport.coord)
    KeepskyCard(modifier) {
        SectionTitle(tr("Distance and footprint"))
        Facts(listOf(tr("Distance") to Fmt.distance(km, miles), tr("CO₂ per passenger") to "≈ ${Fmt.number(Emissions.kgCo2(km, f.cabin))} kg"))
        Text(tr("Estimate for %@ using typical per-km factors; your airline's own figure may differ.", cabinName(f.cabin ?: "Economy")), style = MaterialTheme.typography.bodySmall, color = Keepsky.colors.muted)
    }
}

/** What other apps do better: a ride, a chat, the airline's check-in. Nothing opens before you tap it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TripHelpersCard(f: Flight, now: Instant, name: String, modifier: Modifier = Modifier) {
    val c = Keepsky.colors
    val device = LocalDevice.current
    val pages by LocalSharing.current.pages.state.collectAsState()
    val departed = FlightClock.phase(f, now).hasDeparted
    val rides = TripLinks.rides(f, departed)
    @Composable fun Group(title: String, buttons: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Text(title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = c.muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) { buttons() }
    }
    KeepskyCard(modifier) {
        SectionTitle(tr("Trip helpers"))
        if (rides.isNotEmpty()) Group(if (departed) tr("Ride from %@", f.arrival.airport.code) else tr("Ride to %@", f.departure.airport.code)) {
            for (r in rides) PillButton(r.name, { device.openUrl(r.url) }, icon = Icons.Rounded.LocalTaxi)
        }
        Group(tr("Send your flight")) {
            PillButton("WhatsApp", { device.openUrl(TripLinks.whatsApp(shareMessage(f, now, pages.page(f.id, now), name))) }, icon = Icons.Rounded.ChatBubble)
        }
        if (!departed) {
            val checkIn = TripLinks.checkIn(f)
            val digi = TripLinks.isIndia(f.departure.airport)
            if (checkIn != null && TripLinks.isCheckInTime(f, now) || digi) Group(tr("Before you fly")) {
                if (checkIn != null && TripLinks.isCheckInTime(f, now)) PillButton(tr("Find %@ check-in", f.airlineName.ifBlank { f.airlineIata }), { device.openUrl(checkIn) }, icon = Icons.Rounded.Search)
                if (digi) PillButton(tr("DigiYatra for faster entry"), { device.openUrl(TripLinks.DIGI_YATRA) }, icon = Icons.Rounded.Face)
            }
        }
        Text(tr("Each of these opens another app or site, and only when you tap it."), style = MaterialTheme.typography.bodySmall, color = c.muted)
    }
}
