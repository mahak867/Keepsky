package app.keepsky.ui.flights

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.keepsky.core.flight.FlightEdit
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.flight.Fmt
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import app.keepsky.core.model.FlightSource
import app.keepsky.ui.kit.ChoiceChip
import app.keepsky.ui.kit.DayStrip
import app.keepsky.ui.kit.Device
import app.keepsky.ui.kit.Field
import app.keepsky.ui.kit.KeepskyCard
import app.keepsky.ui.kit.LocalClock
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.Notice
import app.keepsky.ui.kit.PrimaryButton
import app.keepsky.ui.kit.RowGroup
import app.keepsky.ui.kit.ScreenBar
import app.keepsky.ui.kit.SectionTitle
import app.keepsky.ui.kit.SwitchRow
import app.keepsky.ui.kit.TimeField
import app.keepsky.ui.kit.TypedTime
import app.keepsky.ui.detail.cabinName
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

private val CABINS = listOf("Economy", "Premium economy", "Business", "First")

/** Puts right what you typed, or adds the gate from the airport's screen. Times of a flight that is looked up stay the source's. */
@Composable
fun EditFlightScreen(id: String, flights: FlightsModel, nav: Navigator) {
    val state by flights.state.collectAsState()
    val f = state.find(id)
    LaunchedEffect(f == null, state.loaded) { if (state.loaded && f == null) nav.back() }
    Column(Modifier.fillMaxSize().background(Keepsky.colors.sheet).statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        ScreenBar(if (f == null) "" else tr("Edit %@", f.number), { nav.back() }, Modifier.widthIn(max = Space.reading))
        // Filled in once: a check that comes back meanwhile must not overwrite what is being typed.
        if (f != null) Form(remember(id) { f }, flights, nav)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Form(f: Flight, flights: FlightsModel, nav: Navigator) {
    val c = Keepsky.colors
    val device = LocalDevice.current
    val clock = LocalClock.current
    val from = f.departure.airport
    val to = f.arrival.airport
    val use24 = Fmt.clock24 ?: Fmt.uses24Hour()
    val typed = f.source == FlightSource.Manual
    val leftAt = f.departure.scheduled.atZone(from.zone)
    val inAt = f.arrival.scheduled.atZone(to.zone)

    var dayKey by rememberSaveable { mutableStateOf(leftAt.toLocalDate().toString()) }
    val day = LocalDate.parse(dayKey)
    var out by remember { mutableStateOf(typedTime(leftAt.toLocalTime(), use24)) }
    var into by remember { mutableStateOf(typedTime(inAt.toLocalTime(), use24)) }
    var cancelled by rememberSaveable { mutableStateOf(f.phase == FlightPhase.Cancelled) }
    var outTerminal by rememberSaveable { mutableStateOf(f.departure.terminal.orEmpty()) }
    var outGate by rememberSaveable { mutableStateOf(f.departure.gate.orEmpty()) }
    var inTerminal by rememberSaveable { mutableStateOf(f.arrival.terminal.orEmpty()) }
    var belt by rememberSaveable { mutableStateOf(f.arrival.baggageBelt.orEmpty()) }
    var cabin by rememberSaveable { mutableStateOf(f.cabin) }
    var problem by rememberSaveable { mutableStateOf<String?>(null) }

    val leaves = out.time(use24)?.let { day.atTime(it) }
    val lands = into.time(use24)?.let { at -> leaves?.let { arrival(from, to, it, at) } }
    val big = LocalDensity.current.fontScale >= 1.4f
    val edge = Modifier.padding(horizontal = Space.edge)

    Column(
        Modifier.widthIn(max = Space.reading).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(top = Space.xs, bottom = Space.xl).navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(Space.l),
    ) {
        if (typed) {
            val today = remember { clock().atZone(ZoneId.systemDefault()).toLocalDate() }
            DayStrip(tr("Day it leaves"), day, today, { dayKey = it.toString(); problem = null })
            KeepskyCard(edge) {
                SectionTitle(tr("Times"))
                val outField = @Composable { m: Modifier -> TimeField(tr("Leaves %@", from.code), out, { out = it; problem = null }, m, use24) }
                val inField = @Composable { m: Modifier -> TimeField(tr("Lands %@", to.code), into, { into = it; problem = null }, m, use24) }
                BoxWithConstraints {
                    if (big || !use24 && maxWidth < 380.dp * LocalDensity.current.fontScale) Column(verticalArrangement = Arrangement.spacedBy(Space.m)) { outField(Modifier); inField(Modifier) }
                    else Row(horizontalArrangement = Arrangement.spacedBy(Space.m)) { outField(Modifier.weight(1f)); inField(Modifier.weight(1f)) }
                }
                Text(
                    if (leaves != null && lands != null) {
                        val end: Instant = lands.atZone(to.zone).toInstant()
                        tr("Lands %@. Gate to gate %@.", Fmt.day(end, to.zone), Fmt.duration(Duration.between(leaves.atZone(from.zone).toInstant(), end)))
                    } else tr("Type both times as printed. Each is local to its airport."),
                    style = MaterialTheme.typography.bodySmall, color = c.muted,
                )
            }
        }
        KeepskyCard(edge) {
            SectionTitle(tr("Gates"))
            val capitals = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrect = false, imeAction = ImeAction.Next)
            val cell = @Composable { label: String, value: String, set: (String) -> Unit, m: Modifier -> Field(label, value, { set(it.uppercase().take(8)) }, m, options = capitals) }
            Pair(big, { m -> cell(tr("Departure terminal"), outTerminal, { outTerminal = it }, m) }, { m -> cell(tr("Departure gate"), outGate, { outGate = it }, m) })
            Pair(big, { m -> cell(tr("Arrival terminal"), inTerminal, { inTerminal = it }, m) }, { m -> cell(tr("Baggage belt"), belt, { belt = it }, m) })
            if (!typed) Text(tr("When a check brings another gate or belt, that one takes the place of yours."), style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
        KeepskyCard(edge) {
            SectionTitle(tr("Cabin"))
            FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                // A second tap takes the choice back.
                for (k in CABINS) ChoiceChip(cabinName(k), cabin == k, { cabin = if (cabin == k) null else k; device.tap() })
            }
        }
        if (typed) RowGroup(edge) { SwitchRow(tr("Cancelled"), cancelled, { cancelled = it }, detail = tr("Stops the countdown and the reminders")) }
        Column(edge, verticalArrangement = Arrangement.spacedBy(Space.m)) {
            problem?.let { Notice(it) }
            PrimaryButton(tr("Save"), {
                if (typed && (leaves == null || lands == null)) return@PrimaryButton
                problem = flights.edit(f.id, FlightEdit(
                    departure = leaves.takeIf { typed }, arrival = lands.takeIf { typed }, cancelled = cancelled.takeIf { typed },
                    departureTerminal = outTerminal, departureGate = outGate, arrivalTerminal = inTerminal, baggageBelt = belt, cabin = cabin,
                ))?.message
                if (problem == null) { device.tap(Device.Tap.Success); nav.back() }
            }, Modifier.fillMaxWidth(), enabled = !typed || leaves != null && lands != null)
        }
    }
}

private fun typedTime(at: LocalTime, use24: Boolean): TypedTime =
    if (use24) TypedTime("%d%02d".format(java.util.Locale.ROOT, at.hour, at.minute)) else TypedTime("%d%02d".format(java.util.Locale.ROOT, (at.hour + 11) % 12 + 1, at.minute), pm = at.hour >= 12)

/** Side by side, or one under the other in large letters. */
@Composable
private fun Pair(stacked: Boolean, first: @Composable (Modifier) -> Unit, second: @Composable (Modifier) -> Unit) {
    if (stacked) { first(Modifier); second(Modifier) }
    else Row(horizontalArrangement = Arrangement.spacedBy(Space.m)) { first(Modifier.weight(1f)); second(Modifier.weight(1f)) }
}
