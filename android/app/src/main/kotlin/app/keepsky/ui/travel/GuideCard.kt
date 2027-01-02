package app.keepsky.ui.travel

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Chair
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.LocalPharmacy
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Flight
import app.keepsky.core.travel.AirportGuide
import app.keepsky.core.travel.AirportMap
import app.keepsky.core.travel.AirportStop
import app.keepsky.core.travel.ConnectionPlan
import app.keepsky.core.travel.Connections
import app.keepsky.core.travel.GuidePlace
import app.keepsky.ui.kit.ChoiceChip
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.PillButton
import app.keepsky.ui.kit.RowGroup
import app.keepsky.ui.kit.ScreenBar
import app.keepsky.ui.kit.SectionTitle
import app.keepsky.ui.kit.rememberNow
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.nav.Screen
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space

/** Who knows the inside of airports. Null where nobody does, and then nothing speaks of it. */
val LocalAirportMap = staticCompositionLocalOf<AirportMap?> { null }

internal sealed interface Asked {
    data object Waiting : Asked
    data object Nobody : Asked
    data class Here(val guide: AirportGuide) : Asked
}

@Composable
internal fun rememberGuide(stop: AirportStop): Asked {
    val map = LocalAirportMap.current
    val found = key(stop.airport.code) { produceState<Pair<Boolean, List<GuidePlace>?>>(false to null) { if (map != null) value = true to map.places(stop.airport) }.value }
    return remember(found, stop) { found.let { (answered, places) -> if (!answered) Asked.Waiting else if (places == null) Asked.Nobody else Asked.Here(AirportGuide.of(stop, places)) } }
}

@Suppress("DEPRECATION")
private val GuidePlace.Kind.icon: ImageVector
    get() = when (this) {
        GuidePlace.Kind.Lounge -> Icons.Rounded.Chair
        GuidePlace.Kind.Pharmacy -> Icons.Rounded.LocalPharmacy
        GuidePlace.Kind.Charging -> Icons.Rounded.BatteryChargingFull
        GuidePlace.Kind.Quiet -> Icons.Rounded.SelfImprovement
        else -> Icons.Rounded.Restaurant
    }

private fun failed(code: String) = tr("Couldn't reach OpenStreetMap for %@. Keepsky tries again later.", code)

/** Your gate at each airport of the flight, the way to it, and the nearest place of each kind. */
@Composable
fun GuideCard(f: Flight, stops: List<AirportStop>, nav: Navigator, modifier: Modifier = Modifier) {
    if (LocalAirportMap.current == null || stops.isEmpty()) return
    val c = Keepsky.colors
    KeepskyCard(modifier) {
        SectionTitle(tr("Airport guide"))
        stops.forEachIndexed { i, stop ->
            if (i > 0) Hairline()
            val asked = rememberGuide(stop)
            Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                StopName(stop)
                when (asked) {
                    Asked.Waiting -> Text(tr("Looking up %@ on OpenStreetMap…", stop.airport.code), style = MaterialTheme.typography.bodyMedium, color = c.muted)
                    Asked.Nobody -> Text(failed(stop.airport.code), style = MaterialTheme.typography.bodyMedium, color = c.muted)
                    is Asked.Here -> {
                        Way(asked.guide)
                        if (asked.guide.places.isEmpty()) asked.guide.note?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.muted) }
                        for (p in asked.guide.picks()) PlaceLine(p)
                    }
                }
            }
        }
        PillButton(tr("See everything near your gate"), { nav.open(Screen.Guide(f.id)) })
        Text(tr("Places © OpenStreetMap contributors. Walks are Keepsky's own estimate."), style = MaterialTheme.typography.bodySmall, color = c.muted)
    }
}

@Composable
private fun StopName(stop: AirportStop) = Column {
    Text(stop.title, style = MaterialTheme.typography.titleMedium, color = Keepsky.colors.ink)
    Text(stop.where, style = MaterialTheme.typography.bodyMedium, color = Keepsky.colors.muted)
}

@Suppress("DEPRECATION")
@Composable
private fun Way(g: AirportGuide) = g.walkLine?.let {
    Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        Icon(Icons.Rounded.DirectionsWalk, null, Modifier.padding(top = 1.dp).size(20.dp), tint = Keepsky.colors.route)
        Text(it, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = Keepsky.colors.ink)
    }
}

@Composable
private fun PlaceLine(n: AirportGuide.Near, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth(), Arrangement.spacedBy(Space.m), Alignment.CenterVertically) {
    val c = Keepsky.colors
    Icon(n.place.kind.icon, null, Modifier.size(20.dp), tint = c.sky)
    Column(Modifier.weight(1f)) {
        Text(n.place.title, style = MaterialTheme.typography.bodyLarge, color = c.ink)
        if (n.detail.isNotEmpty()) Text(n.detail, style = MaterialTheme.typography.bodySmall, color = c.muted)
    }
    Text(tr("%@ min", n.minutes), style = Keepsky.type.small, color = c.ink)
}

/** Everything the map has near your gates, by kind. A tap opens the place in a map. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GuideScreen(id: String, flights: FlightsModel, nav: Navigator) {
    val c = Keepsky.colors
    val device = LocalDevice.current
    val state by flights.state.collectAsState()
    val now by rememberNow(60_000)
    val f = state.flights.firstOrNull { it.id == id }
    LaunchedEffect(f == null, state.loaded) { if (state.loaded && f == null) nav.back() }
    val stops = remember(f, state.flights) { f?.let { stopsOf(it, Connections.plans(Connections.active(state.flights, now), state.settings.citizenship, state.settings.useMiles)) }.orEmpty() }
    var at by rememberSaveable { mutableStateOf(0) }
    var kind by rememberSaveable { mutableStateOf<GuidePlace.Kind?>(null) }
    Column(Modifier.fillMaxSize().background(c.sheet).statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        ScreenBar(tr("Airport guide"), { nav.back() }, Modifier.widthIn(max = Space.reading))
        val stop = stops.getOrNull(at.coerceAtMost(stops.lastIndex.coerceAtLeast(0))) ?: return@Column
        Column(
            Modifier.widthIn(max = Space.reading).fillMaxSize().verticalScroll(rememberScrollState()).padding(start = Space.edge, end = Space.edge, top = Space.s, bottom = Space.xl).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            if (stops.size > 1) FlowRow(Modifier.selectableGroup(), Arrangement.spacedBy(Space.s)) { stops.forEachIndexed { i, s -> ChoiceChip("${s.airport.code} · ${s.airport.place}", i == at, { at = i; kind = null }) } }
            when (val asked = rememberGuide(stop)) {
                Asked.Waiting -> Text(tr("Looking up %@ on OpenStreetMap…", stop.airport.code), style = MaterialTheme.typography.bodyMedium, color = c.muted)
                Asked.Nobody -> Text(failed(stop.airport.code), style = MaterialTheme.typography.bodyMedium, color = c.muted)
                is Asked.Here -> {
                    val g = asked.guide
                    KeepskyCard { StopName(stop); Way(g); g.note?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.muted) } }
                    val kinds = g.places.groupingBy { it.place.kind }.eachCount()
                    if (kinds.size > 1) FlowRow(Modifier.selectableGroup(), Arrangement.spacedBy(Space.s), Arrangement.spacedBy(Space.s)) {
                        ChoiceChip(tr("All"), kind == null, { kind = null })
                        for (k in GuidePlace.Kind.entries.filter(kinds::containsKey)) ChoiceChip(k.label, kind == k, { kind = k }, icon = k.icon, count = kinds[k].toString())
                    }
                    val shown = g.places.filter { kind == null || it.place.kind == kind }.take(MOST)
                    if (shown.isNotEmpty()) RowGroup {
                        for (n in shown) PlaceLine(n, Modifier.clickable(role = Role.Button, onClickLabel = tr("Open in maps")) { device.openMap(n.place.coord, n.place.title) }.heightIn(min = 60.dp).padding(horizontal = Space.l, vertical = Space.s))
                    }
                }
            }
            Text(tr("Places © OpenStreetMap contributors. Walks are Keepsky's own estimate."), style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
    }
}

/** The nearest hundred. Nobody reads further, and the biggest airports have many more. */
private const val MOST = 100

internal fun stopsOf(f: Flight, plans: List<ConnectionPlan>): List<AirportStop> = AirportStop.of(f, plans.firstOrNull { it.next.id == f.id }, plans.firstOrNull { it.first.id == f.id })
