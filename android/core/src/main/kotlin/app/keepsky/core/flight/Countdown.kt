package app.keepsky.core.flight

import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Endpoint
import app.keepsky.core.model.EventKind
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import app.keepsky.core.model.FlightSource
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** What a colour on the lock screen or a widget stands for. */
enum class Tone { Ink, Muted, Route, Ok, Warn, Bad }

/** The countdown on the lock screen, in the words and at the moment it is drawn. The seconds are the phone's to count. */
data class CountdownCard(
    val flightId: String,
    val stage: Stage,
    val number: String,
    val from: End,
    val to: End,
    /** "25m late", "Boarding", "In the air". Empty when there is nothing certain to say. */
    val status: String,
    val tone: Tone,
    /** "Boards in", above the time that is left or [value]. */
    val label: String,
    /** The moment the clock counts down to. Null when there is nothing left to count. */
    val ticksTo: Instant?,
    /** Shown when [ticksTo] is null. */
    val value: String,
    /** One line that stays true for as long as the card does, with the time of day in it. */
    val title: String,
    val text: String,
    val facts: List<Fact>,
    /** What to say when there is no countdown, in a word or two. */
    val short: String?,
    /** From gate to gate, 0 to 1. */
    val progress: Double,
    /** "Checked 9:42", on the phone's clock, or that the flight is made up. Null for one typed by hand. */
    val checked: String?,
    /** True when asking the data source again could bring something new. */
    val canCheck: Boolean,
    /** The card says something else from here on, or is over. */
    val turnsAt: Instant,
    /** The plane on the line has moved enough to draw it again, if that comes before [turnsAt]. */
    val movesAt: Instant?,
    val endsAt: Instant,
) {
    enum class Stage { BeforeBoarding, Boarding, InTheAir, Landed, Disrupted }

    /** [was] is the old time when it moved by five minutes or more. */
    data class End(val code: String, val time: String, val was: String?)

    enum class FactKind { Gate, Terminal, Seat, Belt }

    data class Fact(val kind: FactKind, val value: String) {
        val label: String
            get() = when (kind) {
                FactKind.Gate -> tr("Gate")
                FactKind.Terminal -> tr("Terminal")
                FactKind.Seat -> tr("Seat")
                FactKind.Belt -> tr("Belt")
            }
        val text: String
            get() = when (kind) {
                FactKind.Gate -> tr("Gate %@", value)
                FactKind.Terminal -> tr("Terminal %@", value)
                FactKind.Seat -> tr("Seat %@", value)
                FactKind.Belt -> tr("Belt %@", value)
            }
    }
}

/**
 * Which flight counts down on the lock screen, from when to when, and what the card says.
 *
 * It starts 4 hours before the planned departure and ends 15 minutes after landing, as on the iPhone. The iPhone starts later for
 * a long flight, because it ends such a card by itself after 8 hours; Android has no such limit.
 */
object Countdown {
    val LEAD: Duration = Duration.ofHours(4)
    val AFTER: Duration = Duration.ofMinutes(15)
    private val OLD: Duration = Duration.ofMinutes(30)
    private const val MOVED_MINUTES = 5
    private const val LATE_MINUTES = 15

    data class Window(val start: Instant, val end: Instant)

    /** Null for a flight that never gets a card. */
    fun window(f: Flight): Window? {
        // From the planned time when it is later now: a delay doesn't take a card away that is already up.
        val start = minOf(f.departure.scheduled, f.departure.best) - LEAD
        val end = when (f.phase) {
            // News while the card is up. One cancelled before that never gets a card.
            FlightPhase.Cancelled -> (f.events.lastOrNull { it.kind == EventKind.Cancelled }?.at ?: return null).takeIf { it >= start }?.plus(AFTER) ?: return null
            FlightPhase.Diverted -> f.position?.takeIf { it.onGround }?.let { it.reportedAt + AFTER } ?: (FlightClock.landing(f) + Duration.ofHours(1))
            else -> FlightClock.landing(f) + AFTER
        }
        return Window(start, end).takeIf { end > start }
    }

    /** Your choice for this flight, or else the setting. A sample trip has a card only when you ask for one. */
    fun wanted(f: Flight, settings: Settings): Boolean = f.countdown ?: (settings.countdown && !f.isSample)

    /** What to keep when you turn a flight's switch: only a choice that differs from the setting, so the setting still counts for the rest. */
    fun choice(f: Flight, settings: Settings, on: Boolean): Boolean? = on.takeIf { it != wanted(f.copy(countdown = null), settings) }

    fun isDue(f: Flight, now: Instant): Boolean {
        val window = window(f) ?: return false
        // Late by the clock, and still reported in the air.
        return now >= window.start && (now < window.end || FlightClock.phase(f, now) == FlightPhase.EnRoute)
    }

    /** One card at a time: in the air first, then the one that is boarding, then the next to leave, then the one just landed. */
    fun pick(flights: List<Flight>, settings: Settings, now: Instant): Flight? = flights
        .filter { wanted(it, settings) && isDue(it, now) }
        .minWithOrNull(compareBy<Flight> { rank(stage(it, now)) }.thenBy { it.departure.best })

    /** When a card is due that isn't yet. */
    fun nextStart(flights: List<Flight>, settings: Settings, now: Instant): Instant? =
        flights.filter { wanted(it, settings) }.mapNotNull { window(it)?.start }.filter { it > now }.minOrNull()

    private fun rank(stage: CountdownCard.Stage) = when (stage) {
        CountdownCard.Stage.InTheAir -> 0
        CountdownCard.Stage.Boarding -> 1
        CountdownCard.Stage.BeforeBoarding -> 2
        CountdownCard.Stage.Landed -> 3
        CountdownCard.Stage.Disrupted -> 4
    }

    fun stage(f: Flight, now: Instant): CountdownCard.Stage = when (FlightClock.phase(f, now)) {
        FlightPhase.Cancelled, FlightPhase.Diverted -> CountdownCard.Stage.Disrupted
        FlightPhase.Landed, FlightPhase.Arrived -> CountdownCard.Stage.Landed
        FlightPhase.TaxiOut, FlightPhase.EnRoute -> CountdownCard.Stage.InTheAir
        FlightPhase.Boarding, FlightPhase.GateClosed -> CountdownCard.Stage.Boarding
        else -> CountdownCard.Stage.BeforeBoarding
    }

    fun card(f: Flight, now: Instant, device: ZoneId = ZoneId.systemDefault(), canLookUp: Boolean = true): CountdownCard {
        val phase = FlightClock.phase(f, now)
        val stage = stage(f, now)
        val out = f.departure
        val into = f.arrival
        val facts = facts(f, stage)
        val route = "${out.airport.code} → ${into.airport.code}"
        val gate = facts.firstOrNull { it.kind == CountdownCard.FactKind.Gate }?.text
        val named = "${f.number} · $route"
        fun line(vararg parts: String?) = parts.filterNot { it.isNullOrEmpty() }.joinToString(" · ")
        fun rest(vararg not: CountdownCard.FactKind) = line(*facts.filter { it.kind !in not }.map { it.text }.toTypedArray())

        val boards = FlightClock.boardingStart(f)
        val doors = FlightClock.doorsClose(f)
        val lands = FlightClock.landing(f)
        val status = status(f, phase)
        val gateIsSaid = CountdownCard.FactKind.Gate
        val words = when (stage) {
            CountdownCard.Stage.BeforeBoarding ->
                Words(tr("Boards in"), boards, line(tr("Boards about %@", clock(out, boards)), gate), line(status, named, rest(gateIsSaid)))
            CountdownCard.Stage.Boarding ->
                if (phase == FlightPhase.GateClosed || now >= doors) Words(tr("Departs in"), out.best, line(tr("Doors closing"), gate), line(tr("Departs %@", clock(out)), named, rest(gateIsSaid)))
                else Words(tr("Doors close in"), doors, line(phase.label, gate), line(tr("Doors close %@", clock(out, doors)), named, rest(gateIsSaid)))
            CountdownCard.Stage.InTheAir ->
                Words(tr("Lands in"), lands, tr("Lands at %@", clock(into, lands)), line(named, rest()))
            CountdownCard.Stage.Landed -> {
                val welcome = tr("Welcome to %@", into.airport.place)
                Words(welcome, null, welcome, line(rest().ifEmpty { null }, named), value = facts.firstOrNull()?.text ?: phase.label)
            }
            CountdownCard.Stage.Disrupted ->
                if (phase == FlightPhase.Cancelled) Words(tr("Contact the airline"), null, tr("%@ is cancelled", f.number), line(tr("Contact the airline"), named), value = phase.label)
                else {
                    val where = f.divertedTo?.let { tr("Diverted to %@", it.code) } ?: phase.label
                    val what = tr("%@ → %@ won't land as planned. Times and gates will change.", out.airport.code, into.airport.code)
                    Words(what, null, line(f.number, where), what, value = where)
                }
        }
        val ticksTo = words.to?.takeIf { it > now }
        val end = window(f)?.end ?: now
        val turns = listOf(boards, doors, out.best, FlightClock.takeoff(f), lands, into.best, end).filter { it > now }
        return CountdownCard(
            flightId = f.id, stage = stage, number = f.number,
            from = end(out), to = end(into).let { e -> f.divertedTo?.let { e.copy(code = it.code, time = "", was = null) } ?: e },
            status = status, tone = tone(f, stage), label = words.label, ticksTo = ticksTo,
            // The plane is late in and nobody has said so yet: no clock runs below zero.
            value = if (words.to != null) tr("now") else words.value,
            title = words.title, text = words.text, facts = facts,
            short = when (stage) {
                CountdownCard.Stage.Landed -> into.baggageBelt?.takeIf { it.isNotBlank() }?.let { tr("Belt %@", it) } ?: phase.label
                CountdownCard.Stage.Disrupted -> phase.label
                else -> null
            },
            progress = if (phase == FlightPhase.Cancelled) 0.0 else FlightClock.gateProgress(f, now),
            checked = if (f.isSample) tr("Sample data") else f.lastUpdated?.takeIf { f.source == FlightSource.Live }?.let {
                val at = Fmt.time(it, device)
                if (Duration.between(it, now) > OLD) tr("Last checked %@", at) else tr("Checked %@", at)
            },
            canCheck = canLookUp && f.source == FlightSource.Live && stage != CountdownCard.Stage.Landed && phase != FlightPhase.Cancelled,
            turnsAt = turns.minOrNull() ?: (now + Duration.ofMinutes(5)),
            movesAt = if (stage == CountdownCard.Stage.InTheAir) now + step(f) else null,
            endsAt = end,
        )
    }

    private class Words(val label: String, val to: Instant?, val title: String, val text: String, val value: String = "")

    /** Gate and terminal until you leave, with your seat as on the iPhone; then the gate and the belt you arrive at. Never the booking code. */
    private fun facts(f: Flight, stage: CountdownCard.Stage): List<CountdownCard.Fact> {
        fun fact(kind: CountdownCard.FactKind, value: String?) = value?.trim()?.takeIf { it.isNotEmpty() }?.let { CountdownCard.Fact(kind, it) }
        return when (stage) {
            CountdownCard.Stage.BeforeBoarding, CountdownCard.Stage.Boarding -> listOfNotNull(
                fact(CountdownCard.FactKind.Gate, f.departure.gate), fact(CountdownCard.FactKind.Terminal, f.departure.terminal), fact(CountdownCard.FactKind.Seat, f.seat),
            )
            CountdownCard.Stage.InTheAir -> listOfNotNull(fact(CountdownCard.FactKind.Gate, f.arrival.gate), fact(CountdownCard.FactKind.Terminal, f.arrival.terminal))
            CountdownCard.Stage.Landed -> listOfNotNull(fact(CountdownCard.FactKind.Belt, f.arrival.baggageBelt), fact(CountdownCard.FactKind.Gate, f.arrival.gate))
            CountdownCard.Stage.Disrupted -> emptyList()
        }
    }

    /** How late, before the plane leaves and on its way; else where it is. */
    internal fun status(f: Flight, phase: FlightPhase): String {
        val late = (if (phase.hasDeparted) f.arrival else f.departure).delayMinutes
        return when (phase) {
            FlightPhase.Cancelled -> phase.label
            FlightPhase.Diverted -> f.divertedTo?.let { tr("Diverted to %@", it.code) } ?: phase.label
            FlightPhase.Scheduled, FlightPhase.CheckIn, FlightPhase.Unknown ->
                // Nobody says that a flight typed by hand is on time.
                if (late >= MOVED_MINUTES) Fmt.delay(late) else if (f.source == FlightSource.Manual) "" else tr("On time")
            else -> if (late >= MOVED_MINUTES) "${phase.label} · ${Fmt.delay(late)}" else phase.label
        }
    }

    private fun tone(f: Flight, stage: CountdownCard.Stage): Tone = when (stage) {
        CountdownCard.Stage.BeforeBoarding -> if (f.departure.delayMinutes >= LATE_MINUTES) Tone.Warn else Tone.Ok
        CountdownCard.Stage.Boarding, CountdownCard.Stage.InTheAir -> Tone.Route
        CountdownCard.Stage.Landed -> Tone.Ok
        CountdownCard.Stage.Disrupted -> if (f.phase == FlightPhase.Cancelled) Tone.Bad else Tone.Warn
    }

    private fun end(e: Endpoint) = CountdownCard.End(e.airport.code, clock(e), clock(e, e.scheduled).takeIf { Duration.between(e.scheduled, e.best).toMinutes() >= MOVED_MINUTES })

    private fun clock(e: Endpoint, at: Instant = e.best) = Fmt.time(at, e.airport.zone)

    /** Two hundredths of the way, and never more often than every five minutes. */
    internal fun step(f: Flight): Duration = maxOf(Duration.between(FlightClock.takeoff(f), FlightClock.landing(f)).dividedBy(50), Duration.ofMinutes(5))
}
