package app.keepsky.ui.travel

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Thunderstorm
import androidx.compose.material.icons.rounded.Umbrella
import androidx.compose.material.icons.rounded.Volcano
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbCloudy
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.FlightClock
import app.keepsky.core.flight.Fmt
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Airport
import app.keepsky.core.model.Flight
import app.keepsky.core.travel.Daylight
import app.keepsky.core.weather.AirportWeather
import app.keepsky.core.weather.FaaProgram
import app.keepsky.core.weather.HazardReport
import app.keepsky.core.weather.HourWeather
import app.keepsky.core.weather.RouteHazards
import app.keepsky.core.weather.Skies
import app.keepsky.core.weather.Taf
import app.keepsky.core.weather.isAmerican
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.PillButton
import app.keepsky.ui.kit.SectionTitle
import app.keepsky.ui.theme.Corner
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** Who knows the weather. Null where nobody does, and then nothing speaks of it. */
val LocalSkies = staticCompositionLocalOf<Skies?> { null }

/** What one look at an airport found. Null [weather] and no [holds] means that nobody answered. */
internal class Look(val weather: AirportWeather?, val holds: List<FaaProgram>)

/** Null while asking. */
@Composable
internal fun rememberLook(a: Airport, now: Instant): Look? {
    val skies = LocalSkies.current
    // Another airport starts from nothing, and the same one keeps what it has while asking again.
    return key(a.code) {
        produceState<Look?>(null, now.epochSecond / LOOK_AGAIN) {
            if (skies != null) value = Look(skies.weather(a), if (a.isAmerican) skies.holds().orEmpty().filter { it.airport == a.iata } else emptyList())
        }.value
    }
}

/** How it is at both airports now: the station's report in everyday words, and any hold on flights. */
@Composable
fun ConditionsCard(f: Flight, now: Instant, modifier: Modifier = Modifier) {
    if (LocalSkies.current == null) return
    KeepskyCard(modifier) {
        SectionTitle(tr("Airport conditions"))
        Conditions(f.departure.airport, now)
        Hairline()
        Conditions(f.arrival.airport, now)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Conditions(a: Airport, now: Instant) {
    val c = Keepsky.colors
    val look = rememberLook(a, now)
    val w = look?.weather
    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Column(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(Space.xs)) {
            AirportName(a, a.place)
            w?.line?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = c.ink) }
            for (p in look?.holds.orEmpty()) Said(Icons.Rounded.Error, c.bad, p.plain)
            if (w != null && w.concerns.isNotEmpty()) Said(Icons.Rounded.Warning, c.warn, w.concerns.joinToString(" · "))
            w?.observed?.let { Text(tr("Reported %@", Fmt.ago(it, now)), style = MaterialTheme.typography.bodySmall, color = c.muted) }
            if (look == null) Text(tr("Loading weather…"), style = MaterialTheme.typography.bodyMedium, color = c.muted)
            else if (w == null && look.holds.isEmpty()) Text(tr("No source has reported on this airport yet. That is not the same as running normally."), style = MaterialTheme.typography.bodyMedium, color = c.muted)
        }
        // The coded report is for pilots, a tap away for those who read it.
        if (!w?.raw.isNullOrEmpty()) {
            var open by rememberSaveable(a.code) { mutableStateOf(false) }
            PillButton(tr(if (open) "Hide the original report" else "Original weather report"), { open = !open }, quiet = true)
            if (open) Text(w!!.raw, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = c.muted)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AirportName(a: Airport, detail: String) = FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
    Text(a.code, Modifier.alignByBaseline(), style = MaterialTheme.typography.titleMedium, color = Keepsky.colors.ink)
    Text(detail, Modifier.alignByBaseline(), style = MaterialTheme.typography.bodyMedium, color = Keepsky.colors.muted)
}

@Composable
private fun Said(icon: ImageVector, tint: Color, text: String, detail: String? = null) = Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
    Icon(icon, null, Modifier.padding(top = 2.dp).size(18.dp), tint = tint)
    Column(Modifier.weight(1f)) {
        Text(text, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = Keepsky.colors.ink)
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = Keepsky.colors.muted)
    }
}

private val Taf.Impact.tint: Color
    @Composable get() = Keepsky.colors.let { when (this) { Taf.Impact.Clear -> it.ok; Taf.Impact.Minor -> it.sky; Taf.Impact.Moderate -> it.warn; Taf.Impact.Severe -> it.bad } }
private val Taf.Impact.icon: ImageVector
    get() = when (this) { Taf.Impact.Clear -> Icons.Rounded.CheckCircle; Taf.Impact.Minor -> Icons.Rounded.Info; Taf.Impact.Moderate -> Icons.Rounded.Warning; Taf.Impact.Severe -> Icons.Rounded.Error }
private val Taf.Hazard?.icon: ImageVector
    get() = when (this) {
        Taf.Hazard.Thunderstorms -> Icons.Rounded.Thunderstorm
        Taf.Hazard.SnowIce -> Icons.Rounded.AcUnit
        Taf.Hazard.StrongWind, Taf.Hazard.Dust -> Icons.Rounded.Air
        Taf.Hazard.HeavyRain -> Icons.Rounded.Umbrella
        else -> Icons.Rounded.Cloud
    }

/** The airports' official forecasts around your departure and your landing. */
@Composable
fun OutlookCard(f: Flight, now: Instant, modifier: Modifier = Modifier) {
    if (LocalSkies.current == null) return
    val landing = FlightClock.landing(f)
    KeepskyCard(modifier) {
        SectionTitle(tr("Weather outlook"))
        if (!FlightClock.phase(f, now).hasDeparted) {
            Outlook(f.departure.airport, f.departure.best, tr("Departure %@", Fmt.time(f.departure.best, f.departure.airport.zone)), now)
            Hairline()
        }
        Outlook(f.arrival.airport, landing, tr("Landing %@", Fmt.time(landing, f.arrival.airport.zone)), now)
        Text(tr("From each airport's official forecast (TAF). The mark on the bar is your time. A forecast can change, so check again closer to the day."), style = MaterialTheme.typography.bodySmall, color = Keepsky.colors.muted)
    }
}

@Composable
internal fun Outlook(a: Airport, moment: Instant?, title: String, now: Instant) {
    val c = Keepsky.colors
    val look = rememberLook(a, now)
    val raw = look?.weather?.taf
    val taf = remember(raw) { raw?.let { Taf.read(it, now) } }
    Column(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(Space.s)) {
        AirportName(a, title)
        if (taf == null) {
            val why = if (look == null) tr("Loading the forecast…") else if (look.weather == null) tr("No forecast for %@ right now.", a.code) else if (raw == null) tr("%@ doesn't publish a forecast.", a.code) else tr("Couldn't read the forecast for %@.", a.code)
            Text(why, style = MaterialTheme.typography.bodyMedium, color = c.muted)
            return@Column
        }
        val then = moment?.let(taf::around)
        if (then != null) Said(then.impact.icon, then.impact.tint, if (then.impact == Taf.Impact.Clear) tr("No weather concerns around then") else then.phrase, then.impact.label.takeIf { then.impact >= Taf.Impact.Moderate })
        else if (moment != null && moment >= taf.to) Text(tr("The forecast for %@ runs until %@ and doesn't reach your time yet. It's updated every few hours.", a.code, "${Fmt.day(taf.to, a.zone)} ${Fmt.time(taf.to, a.zone)}"), style = MaterialTheme.typography.bodyMedium, color = c.muted)
        val all = remember(taf, now.epochSecond / LOOK_AGAIN) { taf.windows(now, now + AHEAD) }
        if (all.isEmpty()) return@Column
        HoursBar(all, moment, a.zone)
        val worth = all.filter { it.assessment.impact > Taf.Impact.Clear }
        if (worth.isEmpty()) Text(tr("Nothing in the forecast that usually slows flights."), style = MaterialTheme.typography.bodyMedium, color = c.muted)
        for (w in worth.take(4)) Said(w.assessment.hazard.icon, w.assessment.impact.tint, w.assessment.phrase, "${Fmt.day(w.start, a.zone)} ${Fmt.time(w.start, a.zone)} – ${Fmt.time(w.end, a.zone)}")
    }
}

/** What pilots are warned of along the way, in the order you would meet it. */
@Composable
fun HazardsCard(f: Flight, now: Instant, modifier: Modifier = Modifier) {
    val skies = LocalSkies.current ?: return
    val c = Keepsky.colors
    val soon = now >= FlightClock.takeoff(f) - RouteHazards.REACH
    var asked by remember(f.id) { mutableStateOf(false) }
    val found = key(f.id) { produceState<RouteHazards?>(null, f.departure.best, soon, now.epochSecond / LOOK_AGAIN) { if (soon) { value = skies.hazards(f); asked = true } }.value }
    KeepskyCard(modifier) {
        SectionTitle(tr("Turbulence and hazards"))
        val r = found
        when {
            !soon -> Text(tr("Hazard forecasts only reach a few hours ahead. This card fills in from about 12 hours before takeoff."), style = MaterialTheme.typography.bodyMedium, color = c.muted)
            r == null -> Text(tr(if (asked) "Forecasts and pilot reports can't be reached right now." else "Checking forecasts and pilot reports along your route…"), style = MaterialTheme.typography.bodyMedium, color = c.muted)
            else -> {
                if (r.ahead.isEmpty()) Text(tr("No forecast hazard areas or recent pilot reports cross your planned route. That isn't a promise of a smooth ride."), style = MaterialTheme.typography.bodyLarge, color = c.ink)
                for (h in r.ahead.take(5)) Column(Modifier.semantics(mergeDescendants = true) {}) {
                    val tint = when (h.report.severity) { HazardReport.Severity.Light -> c.sky; HazardReport.Severity.Moderate -> c.warn; HazardReport.Severity.Severe -> c.bad }
                    val icon = when (h.report.kind) { HazardReport.Kind.Turbulence -> Icons.Rounded.Air; HazardReport.Kind.Icing -> Icons.Rounded.AcUnit; HazardReport.Kind.Thunderstorms -> Icons.Rounded.Thunderstorm; HazardReport.Kind.Ash -> Icons.Rounded.Volcano }
                    val seen = if (h.report.source == HazardReport.Source.Pilot) Fmt.ago(h.report.from, now) else null
                    Said(icon, tint, h.report.title, h.timing(f, now) + "\n" + listOfNotNull(h.place?.let { tr("Near %@", it) }, h.report.height, h.said, seen).joinToString(" · "))
                }
                if (r.ahead.size > 5) Text(tr("and %@ more", r.ahead.size - 5), style = MaterialTheme.typography.bodySmall, color = c.muted)
                if (r.partly) Text(tr("Some of the lists couldn't be loaded this time."), style = MaterialTheme.typography.bodySmall, color = c.warn)
                if (!r.pilotsReportHere) Text(tr("Pilot reports come mainly from the US and the North Atlantic, so this route has none to check."), style = MaterialTheme.typography.bodySmall, color = c.muted)
                Text(tr("From the Aviation Weather Center (aviationweather.gov). Forecasts change, and many bumps are never reported, so your crew always has the latest."), style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
        }
    }
}

/** The hours of the forecast as one bar, with a mark at your time. A picture of what the lines beside it say. */
@Composable
private fun HoursBar(windows: List<Taf.Window>, mark: Instant?, zone: ZoneId) {
    val c = Keepsky.colors
    val from = windows.first().start
    val to = windows.last().end
    val span = Duration.between(from, to).seconds.coerceAtLeast(1).toFloat()
    val tints = windows.map { w -> w.assessment.impact.tint.copy(alpha = if (w.assessment.likelihood == Taf.Likelihood.Expected) 0.85f else 0.45f) }
    Column(Modifier.clearAndSetSemantics { }, Arrangement.spacedBy(4.dp)) {
        Canvas(Modifier.fillMaxWidth().height(22.dp)) {
            fun x(t: Instant) = size.width * (Duration.between(from, t).seconds / span)
            val top = 5.dp.toPx()
            val bar = Size(size.width, 12.dp.toPx())
            clipPath(Path().apply { addRoundRect(RoundRect(0f, top, bar.width, top + bar.height, CornerRadius(bar.height / 2))) }) {
                drawRect(c.raised, Offset(0f, top), bar)
                windows.forEachIndexed { i, w -> drawRect(tints[i], Offset(x(w.start), top), Size((x(w.end) - x(w.start)).coerceAtLeast(1f), bar.height)) }
            }
            if (mark != null && mark in from..to) 4.dp.toPx().let { wide -> drawRoundRect(c.route, Offset((x(mark) - wide / 2).coerceIn(0f, size.width - wide), 0f), Size(wide, size.height), CornerRadius(wide / 2)) }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Space.s)) {
            for (t in listOf(from, to)) Text("${Fmt.day(t, zone)} ${Fmt.time(t, zone)}", Modifier.weight(1f), textAlign = if (t == to) TextAlign.End else TextAlign.Start, style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
    }
}

/** The weather hour by hour around landing. Nothing at all until there is a forecast that reaches it. */
@Composable
internal fun LandingWeather(f: Flight) {
    val skies = LocalSkies.current ?: return
    val c = Keepsky.colors
    val device = LocalDevice.current
    val a = f.arrival.airport
    val landing = FlightClock.landing(f)
    var hours by remember(a.code) { mutableStateOf(emptyList<HourWeather>()) }
    LaunchedEffect(a.code, landing.epochSecond / 1800) { hours = skies.landing(a, landing) }
    if (hours.isEmpty()) return
    val nearest = HourWeather.nearest(hours, landing)
    Hairline()
    Text(tr("Weather around landing"), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = c.ink)
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
        for (h in hours) Hour(h, Fmt.time(h.time, a.zone), isLanding = h == nearest, isLight = Daylight.isLight(a.coord, h.time))
    }
    PillButton(tr("Weather data by %@", "Open-Meteo.com"), { device.openUrl("https://open-meteo.com/") }, quiet = true)
}

@Composable
private fun Hour(h: HourWeather, time: String, isLanding: Boolean, isLight: Boolean) {
    val c = Keepsky.colors
    val temp = Fmt.temperature(h.tempC)
    val rain = h.rainChance ?: 0
    val said = (if (isLanding) tr("When you land, %@", time) else time).let { if (rain >= 20) tr("%@: %@, %@, %@% chance of rain", it, h.words, temp, rain) else tr("%@: %@, %@", it, h.words, temp) }
    Column(
        Modifier.clearAndSetSemantics { contentDescription = said }.widthIn(min = 58.dp).clip(Corner.inner).background(if (isLanding) c.route.copy(alpha = 0.12f) else c.raised.copy(alpha = 0.6f))
            .then(if (isLanding) Modifier.border(1.dp, c.route.copy(alpha = 0.6f), Corner.inner) else Modifier).padding(horizontal = 6.dp, vertical = Space.s),
        Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally,
    ) {
        Text(if (isLanding) tr("Land") else time, style = MaterialTheme.typography.bodySmall.copy(fontWeight = if (isLanding) FontWeight.Bold else null), color = if (isLanding) c.route else c.muted, maxLines = 1)
        val (icon, tint) = when (h.sky) {
            HourWeather.Sky.Clear -> if (isLight) Icons.Rounded.WbSunny to c.warn else Icons.Rounded.NightsStay to c.sky
            HourWeather.Sky.PartlyCloudy -> Icons.Rounded.WbCloudy to c.sky
            HourWeather.Sky.Thunder -> Icons.Rounded.Thunderstorm to c.warn
            HourWeather.Sky.Snow -> Icons.Rounded.AcUnit to c.sky
            HourWeather.Sky.Drizzle, HourWeather.Sky.Rain -> Icons.Rounded.WaterDrop to c.sky
            HourWeather.Sky.Cloudy, HourWeather.Sky.Fog, HourWeather.Sky.Mixed -> Icons.Rounded.Cloud to c.muted
        }
        Icon(icon, null, Modifier.size(24.dp), tint = tint)
        Text(temp, style = Keepsky.type.small, color = c.ink, maxLines = 1)
        Text(if (rain >= 20) "$rain%" else " ", style = MaterialTheme.typography.bodySmall, color = c.sky, maxLines = 1)
    }
}

private val AHEAD: Duration = Duration.ofHours(30)
/** Seconds between looks while the page stays open. */
private const val LOOK_AGAIN = 300L
