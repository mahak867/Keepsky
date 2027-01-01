package app.keepsky.core.flight

import app.keepsky.core.i18n.tr
import app.keepsky.core.i18n.trCount
import app.keepsky.core.model.Endpoint
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import app.keepsky.core.model.FlightSource
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** What a widget says when it has no flight, and what a tap on it does. */
data class EmptyFace(val title: String, val hint: String, val opens: Opens) {
    enum class Opens { AddFlight, Picker }
}

/** The "Next flight" widget: one flight, readable from across the room. */
data class NextFace(
    val flightId: String,
    val number: String,
    val airline: String,
    val from: Stop,
    val to: Stop,
    /** Where to be next: the gate you leave from, and once you have left the one you arrive at, or the belt. */
    val gate: String,
    val status: String,
    val tone: Tone,
    /** "Departs in", above the time that is left or [value]. */
    val label: String,
    /** The moment the clock counts down to; null when [value] is shown. */
    val ticksTo: Instant?,
    val value: String,
    /** From gate to gate, 0 to 1. */
    val progress: Double,
    /** Gate to gate, "7h 55m". */
    val duration: String,
    val isSample: Boolean,
    /** Who shared it with you, when it is a friend's flight. */
    val friend: String?,
    /** True when asking the data source again could bring something new. */
    val canCheck: Boolean,
    /** The whole face as sentences for TalkBack, with times of day that stay true. */
    val spoken: String,
) {
    /** [note] is the gate you need there, else the terminal. */
    data class Stop(val code: String, val time: String, val late: Boolean, val note: String)

    val route: String get() = "${from.code} → ${to.code}"
}

/** The "Today's trip" widget: every leg, and the time between two of them. */
data class TripFace(
    val title: String,
    val count: String,
    val route: String,
    val legs: List<Leg>,
    val current: Int,
    val isSample: Boolean,
    private val chain: TripChain,
) {
    data class Leg(
        val flightId: String, val route: String, val number: String, val time: String, val late: Boolean, val status: String, val tone: Tone,
        /** How long you have to change to the next leg, when it leaves from the same airport. */
        val connection: Connection?, val spoken: String,
    )

    fun rows(limit: Int): List<Leg> = legs.slice(chain.shown(limit))

    /** "2 more legs in Keepsky", or null when all of them fit. */
    fun hidden(limit: Int): String? = (legs.size - rows(limit).size).takeIf { it > 0 }?.let { trCount(it, "%@ more leg in Keepsky", "%@ more legs in Keepsky") }
}

/** The "Trip countdown" widget until the day itself: how many nights are left. */
data class DaysFace(val flightId: String, val number: String, val days: Int, val label: String, val route: String, val date: String, val isSample: Boolean, val spoken: String)

/** Which flight a "Next flight" widget follows: your next one, moving on by itself, or one you picked, yours or a friend's. */
sealed interface WidgetPick {
    data object Next : WidgetPick
    data class One(val flightId: String) : WidgetPick
}

object WidgetFaces {
    /** A widget that would reach zero before it can be drawn again shows the time of day for the last minutes. */
    val LAST_MINUTES: Duration = Duration.ofMinutes(10)
    private const val LATE_MINUTES = 15
    private val A_DAY: Duration = Duration.ofHours(24)

    // Next flight

    fun flight(state: FlightsState, pick: WidgetPick, now: Instant): Flight? = when (pick) {
        WidgetPick.Next -> FlightPick.featured(state.flights, now)
        is WidgetPick.One -> state.find(pick.flightId)
    }

    fun empty(pick: WidgetPick): EmptyFace = when (pick) {
        WidgetPick.Next -> EmptyFace(tr("No upcoming flights"), tr("Add one in Keepsky and it shows here."), EmptyFace.Opens.AddFlight)
        is WidgetPick.One -> EmptyFace(tr("Pick a flight"), tr("The one this widget followed is gone from your list."), EmptyFace.Opens.Picker)
    }

    fun next(f: Flight, now: Instant, canLookUp: Boolean): NextFace {
        val phase = FlightClock.phase(f, now)
        val key = key(f, phase, now)
        val status = status(f, phase)
        val gate = f.departure.gate?.takeIf { it.isNotBlank() }
        val belt = f.arrival.baggageBelt?.takeIf { it.isNotBlank() }
        val away = f.divertedTo ?: f.arrival.airport
        val leaving = place(gate, f.departure.terminal)
        val arriving = if (f.divertedTo != null) "" else belt?.let { tr("Belt %@", it) } ?: place(f.arrival.gate, null)
        return NextFace(
            flightId = f.id, number = f.number, airline = f.airlineName,
            from = NextFace.Stop(f.departure.airport.code, clock(f.departure), f.departure.delayMinutes >= LATE_MINUTES, leaving),
            to = NextFace.Stop(away.code, if (f.divertedTo == null) clock(f.arrival) else "", f.arrival.delayMinutes >= LATE_MINUTES, arriving),
            gate = if (phase == FlightPhase.Cancelled || phase == FlightPhase.Diverted) "" else if (phase.hasDeparted) arriving else leaving,
            status = status, tone = tone(f, phase), label = key.label, ticksTo = key.ticksTo, value = key.value,
            progress = if (phase == FlightPhase.Cancelled) 0.0 else FlightClock.gateProgress(f, now),
            duration = Fmt.duration(Duration.between(f.departure.best, f.arrival.best)),
            isSample = f.isSample, friend = f.friendName, canCheck = canLookUp && f.source == FlightSource.Live && !phase.isFinished,
            spoken = listOfNotNull(
                if (f.isSample) tr("Sample data") else null, f.friendName?.let { tr("Shared by %@", it) },
                tr("%@ to %@", f.number, f.arrival.airport.place), status.ifEmpty { null },
                when {
                    phase == FlightPhase.Cancelled || phase == FlightPhase.Diverted -> null
                    phase == FlightPhase.Arrived -> tr("Arrived %@", clock(f.arrival))
                    phase.hasDeparted -> tr("Lands at %@", Fmt.time(FlightClock.landing(f), f.arrival.airport.zone))
                    else -> tr("Departs %@ %@", Fmt.day(f.departure.best, f.departure.airport.zone), clock(f.departure))
                },
                if (!phase.hasDeparted && phase != FlightPhase.Cancelled) gate?.let { tr("Gate %@", it) } else if (phase == FlightPhase.Landed || phase == FlightPhase.Arrived) belt?.let { tr("Bags on belt %@", it) } else null,
            ).joinToString(". "),
        )
    }

    private class Key(val label: String, val ticksTo: Instant?, val value: String)

    /** Departure, then landing: one clock that ticks when it is close enough and has minutes to spare. */
    private fun key(f: Flight, phase: FlightPhase, now: Instant): Key {
        val departs = f.departure.best
        val lands = FlightClock.landing(f)
        val into = f.arrival.airport.zone
        return when {
            phase == FlightPhase.Cancelled -> Key(tr("Contact the airline"), null, phase.label)
            phase == FlightPhase.Diverted -> Key(f.divertedTo?.let { tr("Now going to") } ?: tr("Contact the airline"), null, f.divertedTo?.place ?: phase.label)
            phase == FlightPhase.Arrived -> Key(phase.label, null, clock(f.arrival))
            phase == FlightPhase.Landed -> Key(phase.label, null, Fmt.time(minOf(lands, now), into))
            phase.hasDeparted -> if (lands - LAST_MINUTES > now) Key(tr("Lands in"), lands, "") else Key(tr("Lands"), null, Fmt.time(maxOf(lands, now), into))
            departs - LAST_MINUTES <= now -> Key(tr("Departs"), null, clock(f.departure))
            departs - A_DAY <= now -> Key(tr("Departs in"), departs, "")
            else -> Key(tr("Departs in"), null, trCount(daysUntil(f, now), "%@ day", "%@ days"))
        }
    }

    /** Midnights until departure at the airport you leave from: 1 is tomorrow, whatever the hour. */
    internal fun daysUntil(f: Flight, now: Instant): Int {
        val zone = f.departure.airport.zone
        return maxOf(1, ChronoUnit.DAYS.between(now.atZone(zone).toLocalDate(), f.departure.best.atZone(zone).toLocalDate()).toInt())
    }

    // Trip countdown

    /** Null without a trip ahead, and on the day you travel: then the flight itself says more. */
    fun days(flights: List<Flight>, now: Instant): DaysFace? {
        val f = flights.filter { it.departure.best > now && FlightClock.phase(it, now) != FlightPhase.Cancelled && !FlightClock.phase(it, now).hasDeparted }.minByOrNull { it.departure.best } ?: return null
        // A trip that has begun comes before the next one.
        if (FlightPick.featured(flights, now)?.let { it.id != f.id && it.departure.best <= now } == true) return null
        val zone = f.departure.airport.zone
        if (f.departure.best.atZone(zone).toLocalDate() <= now.atZone(zone).toLocalDate()) return null
        val days = daysUntil(f, now)
        val date = Fmt.day(f.departure.best, zone)
        return DaysFace(
            f.id, f.number, days, if (days == 1) tr("day to go") else tr("days to go"), "${f.departure.airport.code} → ${f.arrival.airport.code}", date, f.isSample,
            listOfNotNull(if (f.isSample) tr("Sample data") else null, tr("%@ to %@", f.number, f.arrival.airport.place), trCount(days, "%@ day", "%@ days"), date).joinToString(". "),
        )
    }

    // Today's trip

    val noTrip: EmptyFace
        get() = EmptyFace(tr("No trip coming up"), tr("Add a flight in Keepsky and every leg of the trip shows here."), EmptyFace.Opens.AddFlight)

    fun trip(flights: List<Flight>, now: Instant, citizenship: String = ""): TripFace? {
        val chain = TripChain.of(flights, now) ?: return null
        val first = chain.legs[0]
        val zone = first.departure.airport.zone
        val today = first.departure.best <= now || first.departure.best.atZone(zone).toLocalDate() == now.atZone(zone).toLocalDate()
        return TripFace(
            title = if (today) tr("Today's trip") else tr("Next trip · %@", Fmt.day(first.departure.best, zone)),
            count = trCount(chain.legs.size, "%@ flight", "%@ flights"),
            route = chain.route,
            legs = chain.legs.mapIndexed { i, f -> leg(f, chain.legs.getOrNull(i + 1), now, citizenship) },
            current = chain.current, isSample = first.isSample, chain = chain,
        )
    }

    private fun leg(f: Flight, next: Flight?, now: Instant, citizenship: String): TripFace.Leg {
        val phase = FlightClock.phase(f, now)
        val gate = f.departure.gate?.takeIf { it.isNotBlank() && !phase.hasDeparted && phase != FlightPhase.Cancelled }
        val status = gate?.let { tr("Gate %@", it) } ?: status(f, phase)
        val off = phase == FlightPhase.Cancelled || phase == FlightPhase.Diverted || next?.phase == FlightPhase.Cancelled
        return TripFace.Leg(
            flightId = f.id, route = "${f.departure.airport.code} → ${f.arrival.airport.code}", number = f.number,
            time = clock(f.departure), late = f.departure.delayMinutes >= LATE_MINUTES, status = status, tone = tone(f, phase),
            connection = next?.takeIf { !off }?.let { Connection.between(f, it, citizenship) },
            spoken = listOf(tr("%@ to %@", f.departure.airport.place, f.arrival.airport.place), f.number, tr("Departs %@", clock(f.departure)), status).filter { it.isNotEmpty() }.joinToString(". "),
        )
    }

    // When to draw them again

    /** What the widgets and the countdown show of your flights. A check that only moved the plane or the forecast leaves it the same. */
    fun digest(flights: List<Flight>): List<Flight> = flights.map {
        val quarter = it.lastUpdated?.let { at -> Instant.ofEpochSecond(at.epochSecond / 900 * 900) }
        it.copy(position = null, inbound = null, forecast = null, events = emptyList(), bookingCode = null, notes = null, lastUpdated = quarter)
    }

    /**
     * The next moment a widget with these flights would say something else. Null when nothing is left to change. A clock
     * that ticks stops [LAST_MINUTES] before zero, so a phone that is a few minutes late with this never shows one below it.
     */
    fun nextChange(flights: List<Flight>, now: Instant): Instant? = flights.flatMap { changes(it, now) }.filter { it > now }.minOrNull()

    private fun changes(f: Flight, now: Instant): List<Instant> {
        val departs = f.departure.best
        val lands = FlightClock.landing(f)
        val gone = f.arrival.best + FlightPick.JUST_LANDED
        if (gone <= now) return emptyList()
        if (f.phase == FlightPhase.Cancelled) return listOf(f.departure.scheduled, gone)
        val zone = f.departure.airport.zone
        val midnight = now.atZone(zone).toLocalDate().plusDays(1).atTime(LocalTime.MIDNIGHT).atZone(zone).toInstant()
        return buildList {
            if (departs > now) add(midnight)
            add(departs - A_DAY)
            add(FlightClock.boardingStart(f))
            add(FlightClock.doorsClose(f))
            add(departs - LAST_MINUTES)
            add(departs)
            add(FlightClock.takeoff(f))
            add(lands - LAST_MINUTES)
            add(lands)
            add(f.arrival.best)
            add(gone)
            if (FlightClock.phase(f, now) == FlightPhase.EnRoute) add(now + Countdown.step(f))
        }
    }

    // Shared words

    private fun status(f: Flight, phase: FlightPhase): String = when (phase) {
        FlightPhase.Arrived -> if (f.arrival.delayMinutes >= 5) "${phase.label} · ${Fmt.delay(f.arrival.delayMinutes)}" else phase.label
        FlightPhase.TaxiOut, FlightPhase.EnRoute, FlightPhase.Landed, FlightPhase.Boarding, FlightPhase.GateClosed -> phase.label
        else -> Countdown.status(f, phase)
    }

    private fun tone(f: Flight, phase: FlightPhase): Tone = when (phase) {
        FlightPhase.Cancelled -> Tone.Bad
        FlightPhase.Diverted -> Tone.Warn
        FlightPhase.TaxiOut, FlightPhase.EnRoute, FlightPhase.Boarding -> Tone.Route
        FlightPhase.GateClosed -> Tone.Warn
        FlightPhase.Landed, FlightPhase.Arrived -> Tone.Ok
        else -> if (f.departure.delayMinutes >= LATE_MINUTES) Tone.Warn else if (f.source == FlightSource.Manual) Tone.Muted else Tone.Ok
    }

    private fun place(gate: String?, terminal: String?): String =
        gate?.takeIf { it.isNotBlank() }?.let { tr("Gate %@", it) } ?: terminal?.takeIf { it.isNotBlank() }?.let { tr("Terminal %@", it) } ?: ""

    private fun clock(e: Endpoint) = Fmt.time(e.best, e.airport.zone)
}

/** Which lines fit in a widget. The sizes follow the phone's text size, so large letters mean fewer lines, never cut ones. */
object WidgetFit {
    enum class Part { Figure, Route, Times, Status, Line, Label, Gate, Heading, Notes }

    /** Heights in dp of what is drawn at a fixed size, and of one small line at the normal text size. */
    private const val PADDING = 26
    private const val FIGURE = 34
    private const val CODES = 28
    private const val LINE = 18
    private const val TEXT = 17f

    /** The small widget, from what has to be there to what is nice to have. */
    fun small(heightDp: Float, fontScale: Float): Set<Part> = fill(
        heightDp, fontScale, listOf(Part.Figure to FIGURE, Part.Route to CODES),
        listOf(Part.Status to 0, Part.Heading to 0, Part.Label to 0, Part.Gate to 0, Part.Line to LINE),
    )

    fun wide(heightDp: Float, fontScale: Float): Set<Part> = fill(
        heightDp, fontScale, listOf(Part.Figure to FIGURE, Part.Route to CODES),
        listOf(Part.Heading to 0, Part.Times to 0, Part.Line to LINE, Part.Notes to 0),
    )

    /** Takes each part that still fits, in order. A height of 0 stands for one small line of text. */
    private fun fill(height: Float, fontScale: Float, always: List<Pair<Part, Int>>, wanted: List<Pair<Part, Int>>): Set<Part> {
        var left = height - PADDING - always.sumOf { it.second }
        return always.mapTo(linkedSetOf()) { it.first }.also { parts ->
            for ((part, fixed) in wanted) {
                val cost = if (fixed > 0) fixed.toFloat() else TEXT * fontScale
                if (cost <= left) { parts += part; left -= cost }
            }
        }
    }

    data class Trip(val legs: Int, val route: Boolean, val title: Boolean, val more: Boolean)

    /** The trip widget: the current leg first, then the way as a whole, then as many of the [count] legs as fit, each with the line about the change before it. */
    fun trip(heightDp: Float, fontScale: Float, count: Int): Trip {
        val text = TEXT * fontScale
        val leg = text * 2 + 8
        val gap = 4
        var left = heightDp - PADDING - leg
        val route = left >= CODES
        if (route) left -= CODES
        val title = left >= text
        if (title) left -= text
        val next = leg + gap + text
        var legs = 1
        while (legs < count && left >= next) { legs++; left -= next }
        // The last one makes room for the line that says there are more.
        if (legs in 2 until count && left < gap + text) { legs--; left += next }
        return Trip(legs, route, title, more = legs < count && left >= gap + text)
    }
}
