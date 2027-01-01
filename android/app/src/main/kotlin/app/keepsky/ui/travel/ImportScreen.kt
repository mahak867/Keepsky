package app.keepsky.ui.travel

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.keepsky.core.data.AirportDatabase
import app.keepsky.core.flight.FlightsModel
import app.keepsky.core.flight.Fmt
import app.keepsky.core.flight.sameFlightKeys
import app.keepsky.core.friends.FollowLink
import app.keepsky.core.i18n.tr
import app.keepsky.core.i18n.trCount
import app.keepsky.core.travel.Import
import app.keepsky.core.travel.ImportCandidate
import app.keepsky.core.travel.SharedText
import app.keepsky.ui.flights.clip20
import app.keepsky.ui.flights.hairline
import app.keepsky.ui.kit.CalendarAnswer
import app.keepsky.ui.kit.Device
import app.keepsky.ui.kit.EmptyState
import app.keepsky.ui.kit.Field
import app.keepsky.ui.kit.LinkRow
import app.keepsky.ui.kit.LocalClock
import app.keepsky.ui.kit.LocalDevice
import app.keepsky.ui.kit.Notice
import app.keepsky.ui.kit.PillButton
import app.keepsky.ui.kit.PrimaryButton
import app.keepsky.ui.kit.RowGroup
import app.keepsky.ui.kit.ScreenBar
import app.keepsky.ui.kit.SectionTitle
import app.keepsky.ui.kit.Skeleton
import app.keepsky.ui.kit.TimeField
import app.keepsky.ui.kit.TypedTime
import app.keepsky.ui.nav.Navigator
import app.keepsky.ui.nav.Screen
import app.keepsky.ui.theme.Corner
import app.keepsky.ui.theme.Keepsky
import app.keepsky.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId

/** What was last handed to the app to read, from another app, a file or the clipboard. It is never written anywhere. */
object ImportInbox {
    sealed interface Item {
        data class Text(val shared: SharedText) : Item
        /** A file that is too big, or isn't text. */
        data object Unreadable : Item
    }

    var item by mutableStateOf<Item?>(null)

    fun put(shared: SharedText?) { item = if (shared == null) Item.Unreadable else Item.Text(shared) }
}

/** iPhone's own limit for pasted text. */
private const val MOST_TYPED = 50_000

/** Reads flights out of a mail, a boarding pass's text, a calendar file or a logbook, and adds the ones you pick. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImportScreen(flights: FlightsModel, nav: Navigator) {
    val c = Keepsky.colors
    val device = LocalDevice.current
    val clock = LocalClock.current
    val scope = rememberCoroutineScope()
    @Suppress("DEPRECATION") val clipboard = LocalClipboardManager.current
    val state by flights.state.collectAsState()
    val today = remember { clock().atZone(ZoneId.systemDefault()).toLocalDate() }
    val canLookUp = state.source.canLookUp

    val item = ImportInbox.item
    var typed by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf<List<ImportCandidate>?>(null) }
    var picked by remember { mutableStateOf(emptySet<Int>()) }
    var times by remember { mutableStateOf(emptyMap<Int, TypedTime>()) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var fromCalendar by remember { mutableStateOf(false) }

    val mine = remember(state.flights) { state.flights.filter { !it.isSample }.flatMapTo(HashSet(), ::sameFlightKeys) }
    fun known(f: ImportCandidate) = Import.key(f) in mine
    /** With the time typed here, when the text gave none. */
    fun whole(i: Int, f: ImportCandidate) = times[i]?.time(Fmt.clock24 ?: Fmt.uses24Hour())?.let { Import.withTime(f, it) } ?: f
    fun canAdd(i: Int, f: ImportCandidate) = !known(f) && Import.state(whole(i, f), today, canLookUp).let { it == Import.State.Ready || it == Import.State.LookUp }

    LaunchedEffect(item) {
        found = null; problem = null; times = emptyMap(); picked = emptySet()
        if (item !is ImportInbox.Item.Text) return@LaunchedEffect
        // A message with a friend's flight in it: that one is followed, not added as yours.
        FollowLink.find(item.shared.text)?.let { link -> ImportInbox.item = null; nav.replace(Screen.Follow(link)); return@LaunchedEffect }
        val read = withContext(Dispatchers.Default) { Import.read(item.shared, AirportDatabase.shared.value, today) }
        picked = read.indices.filterTo(HashSet()) { canAdd(it, read[it]) }
        found = read
    }

    fun add() {
        val list = found ?: return
        if (busy) return
        busy = true
        problem = null
        scope.launch {
            try {
                // What needs no lookup goes in at once, and each looked-up flight as it comes, so leaving halfway loses none.
                val (slow, quick) = picked.sorted().map { it to whole(it, list[it]) }.partition { Import.state(it.second, today, canLookUp) == Import.State.LookUp }
                val done = HashSet<Int>()
                var one: String? = null
                val ready = quick.mapNotNull { (i, f) -> Import.resolve(f, flights, today, canLookUp)?.also { done += i } }
                if (ready.size == 1) one = flights.add(ready[0]) else if (ready.isNotEmpty()) flights.addAll(ready)
                for ((i, f) in slow) Import.resolve(f, flights, today, canLookUp)?.let { one = flights.add(it); done += i }
                val missed = slow.size + quick.size - done.size
                if (missed == 0) {
                    device.tap(Device.Tap.Success)
                    ImportInbox.item = null
                    one?.takeIf { done.size == 1 }?.let { nav.replace(Screen.FlightDetail(it)) } ?: nav.back()
                } else {
                    device.tap(Device.Tap.Warning)
                    val left = list.indices.filter { it !in done }
                    found = left.map { list[it] }
                    times = left.withIndex().mapNotNull { (now, was) -> times[was]?.let { now to it } }.toMap()
                    picked = emptySet()
                    problem = trCount(missed, "%@ flight couldn't be found. Check the number and the day, or add it by hand.", "%@ flights couldn't be found. Check the numbers and the days, or add them by hand.")
                }
            } finally {
                busy = false
            }
        }
    }

    Column(Modifier.fillMaxSize().background(c.sheet).statusBarsPadding().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        ScreenBar(tr("Import flights"), { ImportInbox.item = null; nav.back() }, Modifier.widthIn(max = Space.reading))
        val list = found
        LazyColumn(Modifier.widthIn(max = Space.reading).weight(1f).fillMaxWidth(), contentPadding = PaddingValues(start = Space.edge, end = Space.edge, top = Space.s, bottom = Space.xl)) {
            if (item == null) item(key = "paste") {
                PasteBox(typed, { typed = it.take(MOST_TYPED) }, onFind = { fromCalendar = false; ImportInbox.put(SharedText(typed)) }, onPaste = {
                    val text = clipboard.getText()?.text?.take(MOST_TYPED)
                    if (text.isNullOrBlank()) problem = tr("There is no text on the clipboard.") else { typed = text; ImportInbox.put(SharedText(text)) }
                }, onFile = { device.openText(ImportInbox::put) }, onPhoto = { device.photographPass(ImportInbox::put) }, onCalendar = {
                    device.readCalendar { answer ->
                        when (answer) {
                            is CalendarAnswer.Read -> { fromCalendar = true; ImportInbox.put(answer.shared) }
                            CalendarAnswer.Refused -> problem = tr("Keepsky can't see your calendar. You can allow it in the phone's settings, under Permissions.")
                            CalendarAnswer.Unreadable -> problem = tr("Couldn't read the calendar on this phone.")
                        }
                    }
                }, problem = problem)
            }
            if (item is ImportInbox.Item.Unreadable) item(key = "unreadable") {
                EmptyState(
                    Icons.Rounded.SearchOff, tr("Couldn't read that file."), tr("Keepsky reads text, pictures, PDFs, CSV and calendar files up to 10 MB. A PDF with a password has to be opened elsewhere; copy its text and paste it here."),
                    action = tr("Paste text"), onAction = { ImportInbox.item = null }, second = tr("Open another file"), onSecond = { device.openText(ImportInbox::put) },
                )
            }
            if (item is ImportInbox.Item.Text && list == null) item(key = "reading") { Reading() }
            if (list != null && list.isEmpty()) item(key = "none") {
                val shared = (item as? ImportInbox.Item.Text)?.shared
                val csv = shared?.kind == SharedText.Kind.Csv
                // A picture or a scanned PDF, where only the barcode can be read.
                val picture = shared != null && shared.text.isBlank()
                EmptyState(
                    Icons.Rounded.SearchOff, tr("No flights found"),
                    if (fromCalendar) tr("No event in your calendar from last month to a year ahead has a flight number and a date.")
                    else if (picture) tr("There is no boarding pass barcode to read in it. Hold the phone flat over the whole code, in good light and without glare.")
                    else if (csv) tr("The file needs From and To columns.") else tr("Paste the whole email including the flight number, or add the flight by its number."),
                    action = if (picture && !fromCalendar) tr("Try another photo") else tr("Paste text"),
                    onAction = { ImportInbox.item = null; if (picture && !fromCalendar) device.photographPass(ImportInbox::put); fromCalendar = false }, second = tr("Add a flight"), onSecond = { ImportInbox.item = null; nav.replace(Screen.AddFlight) },
                )
            }
            if (!list.isNullOrEmpty()) {
                item(key = "head") { Head(list.size, picked.size, list.indices.filter { canAdd(it, list[it]) }, problem) { picked = it } }
                items(list.size, key = { it }) { i ->
                    val f = list[i]
                    val ready = canAdd(i, f)
                    CandidateRow(
                        f, Import.state(f, today, canLookUp), known = known(f), on = i in picked, enabled = ready && !busy, onChange = { on -> picked = if (on) picked + i else picked - i },
                        time = times[i] ?: TypedTime(), onTime = { t ->
                            times = times + (i to t)
                            picked = if (canAdd(i, f)) picked + i else picked - i
                        },
                        modifier = Modifier.clip20(i, list.size).background(c.card).hairline(i < list.lastIndex, c.line, start = 56.dp),
                    )
                }
                item(key = "privacy") {
                    Text(tr("Read on this phone only. Nothing is added until you tap Add."), Modifier.padding(horizontal = Space.xs, vertical = Space.m), style = MaterialTheme.typography.bodySmall, color = c.muted)
                }
            }
        }
        if (!list.isNullOrEmpty()) Column(Modifier.widthIn(max = Space.reading).fillMaxWidth().padding(horizontal = Space.edge, vertical = Space.s).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(Space.s)) {
            val lookups = picked.count { Import.state(list[it], today, canLookUp) == Import.State.LookUp }
            if (lookups > 0) Text(
                trCount(lookups, "Looks up %@ flight for live times.", "Looks up %@ flights for live times."),
                style = MaterialTheme.typography.bodySmall, color = c.muted,
            )
            PrimaryButton(if (picked.isEmpty()) tr("Pick a flight to add") else trCount(picked.size, "Add %@ flight", "Add %@ flights"), ::add, Modifier.fillMaxWidth(), enabled = picked.isNotEmpty(), busy = busy)
        } else Box(Modifier.navigationBarsPadding())
    }
}

@Composable
private fun PasteBox(typed: String, onType: (String) -> Unit, onFind: () -> Unit, onPaste: () -> Unit, onFile: () -> Unit, onPhoto: () -> Unit, onCalendar: () -> Unit, problem: String?) {
    val c = Keepsky.colors
    Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
        Field(
            tr("Paste a confirmation email, itinerary or message"), typed, onType, Modifier.heightIn(max = 300.dp), hint = "BA 117 LHR to JFK, 14 March", singleLine = false,
            options = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrect = false),
        )
        if (typed.isBlank()) PrimaryButton(tr("Paste"), onPaste, Modifier.fillMaxWidth(), Icons.Rounded.ContentPaste)
        else PrimaryButton(tr("Find flights"), onFind, Modifier.fillMaxWidth())
        problem?.let { Notice(it) }
        RowGroup {
            LinkRow(tr("Photograph a boarding pass"), onPhoto, icon = Icons.Rounded.PhotoCamera, detail = tr("Its barcode has the flight, the day and your seat"))
            LinkRow(tr("Open a file or picture"), onFile, icon = Icons.Rounded.FileOpen, detail = tr("PDF, screenshot, calendar file or CSV"))
            LinkRow(tr("Look in your calendar"), onCalendar, icon = Icons.Rounded.CalendarMonth, detail = tr("Finds flights airlines and mail apps put there"))
        }
        Text(
            tr("Everything is read on this phone only. Works with airline and travel-agency emails, calendar invites and chats."), Modifier.padding(horizontal = Space.xs),
            style = MaterialTheme.typography.bodySmall, color = c.muted,
        )
        Text(
            tr("CSV import works with exports from myFlightradar24, OpenFlights, App in the Air, FlightMemory, Logmyflight, JetLovers, Flighty and most spreadsheets."), Modifier.padding(horizontal = Space.xs),
            style = MaterialTheme.typography.bodySmall, color = c.muted,
        )
    }
}

@Composable
private fun Reading() = Column(Modifier.semantics { contentDescription = tr("Reading the text on this device") }, verticalArrangement = Arrangement.spacedBy(Space.s)) {
    repeat(3) { Skeleton(Modifier.fillMaxWidth().height(84.dp), Corner.card) }
}

@Composable
private fun Head(found: Int, picked: Int, addable: List<Int>, problem: String?, onPick: (Set<Int>) -> Unit) {
    Column(Modifier.padding(bottom = Space.s), verticalArrangement = Arrangement.spacedBy(Space.s)) {
        problem?.let { Notice(it) }
        SectionTitle(tr("Found %@", found), Modifier.heightIn(min = Space.touch).padding(start = Space.xs).semantics { liveRegion = LiveRegionMode.Polite }) {
            if (addable.size > 1) PillButton(if (picked == addable.size) tr("Select none") else tr("Select all"), { onPick(if (picked == addable.size) emptySet() else addable.toSet()) }, quiet = true)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CandidateRow(
    f: ImportCandidate, state: Import.State, known: Boolean, on: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit, time: TypedTime, onTime: (TypedTime) -> Unit, modifier: Modifier,
) {
    val c = Keepsky.colors
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().toggleable(on, enabled = enabled, role = Role.Checkbox, onValueChange = onChange).heightIn(min = 64.dp).padding(start = Space.xs, end = Space.l, top = Space.s, bottom = Space.s),
            horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalAlignment = Alignment.CenterVertically,
        ) {
            // The row is what is tapped; this only shows it.
            Box(Modifier.widthIn(min = 48.dp), Alignment.Center) {
                Checkbox(on, null, enabled = enabled, colors = CheckboxDefaults.colors(checkedColor = c.routeFill, uncheckedColor = c.muted, checkmarkColor = Color.White, disabledUncheckedColor = c.line))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    if (f.number != ImportCandidate.NO_NUMBER) Text(f.number, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = c.ink)
                    if (f.from != null || f.to != null) Text("${f.from?.code ?: "?"} → ${f.to?.code ?: "?"}", style = MaterialTheme.typography.bodyLarge, color = c.ink)
                }
                val zone = f.from?.zone ?: ZoneId.of("UTC")
                val day = f.day?.let { Fmt.dayYear(it.atTime(12, 0).atZone(zone).toInstant(), zone) } ?: tr("No date")
                val whenLine = listOfNotNull(day, f.departs?.let { Fmt.time(it, zone) })
                val yours = listOfNotNull(f.airlineName, f.seat?.let { tr("Seat %@", it) }, f.bookingCode?.let { tr("Ref %@", it) })
                Text(whenLine.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = c.muted)
                if (yours.isNotEmpty()) Text(yours.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 2)
                val note = when {
                    known -> tr("Already in your flights") to c.ok
                    state == Import.State.LookUp && (f.from == null || f.to == null) -> tr("Airports missing: will look up by number") to c.warn
                    state == Import.State.Incomplete -> missing(f) to c.warn
                    state == Import.State.NeedsTime -> tr("The departure time is missing. Type it from your booking.") to c.warn
                    else -> null
                }
                note?.let { (text, tint) -> Text(text, style = MaterialTheme.typography.bodySmall, color = tint) }
            }
        }
        if (state == Import.State.NeedsTime && !known) TimeField(tr("Leaves"), time, onTime, Modifier.widthIn(max = 220.dp).padding(start = 56.dp, end = Space.l, bottom = Space.m))
    }
}

private fun missing(f: ImportCandidate): String = when {
    f.day == null -> tr("The date is missing. Add this one by hand.")
    f.from == null || f.to == null -> tr("An airport is missing. Add this one by hand.")
    f.from?.code == f.to?.code -> tr("Choose two different airports")
    else -> tr("The flight number is missing. Add this one by hand.")
}
