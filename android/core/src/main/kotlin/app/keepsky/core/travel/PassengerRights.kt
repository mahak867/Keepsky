package app.keepsky.core.travel

import app.keepsky.core.data.AirlineDirectory
import app.keepsky.core.flight.FlightNumber
import app.keepsky.core.flight.Fmt
import app.keepsky.core.geo.distanceKm
import app.keepsky.core.i18n.tr
import app.keepsky.core.model.EventKind
import app.keepsky.core.model.Flight
import app.keepsky.core.model.FlightPhase
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * What an airline may owe a passenger when a flight is badly delayed or cancelled.
 *
 * Rules as of December 2026, from the regulators' own summaries:
 * - India: DGCA CAR Section 3, Series M, Part IV (domestic flights).
 * - EU: Regulation (EC) 261/2004 (the 2026 revision applies from mid-2027, so the current rules still hold).
 * - UK: UK261 as published by the Civil Aviation Authority.
 * - US: DOT refund rule (significant delay is 3 h domestic, 6 h international).
 *
 * Every amount is "up to". This is a guide, not legal advice. The iPhone app has the same rules (PassengerRights.swift);
 * change both together.
 */
object PassengerRights {
    enum class Regime(val source: String) {
        Dgca("DGCA CAR Section 3, Series M, Part IV"),
        Eu261("Regulation (EC) 261/2004"),
        Uk261("UK261 (Civil Aviation Authority)"),
        UsDot("US DOT refund rule");

        val title: String
            get() = when (this) {
                Dgca -> tr("India (DGCA)")
                Eu261 -> tr("EU rules (EU261)")
                Uk261 -> tr("UK rules (UK261)")
                UsDot -> tr("US refund rules (DOT)")
            }
    }

    /** What one set of rules gives for one flight, the most valuable first. */
    data class Finding(
        val regime: Regime,
        val headline: String,
        val items: List<String>,
        /** The most that can be owed, when there is such a sum. */
        val amount: Int? = null,
        val currency: String? = null,
    )

    /** The facts the rules depend on. */
    data class Situation(
        val cancelled: Boolean,
        val arrivalDelay: Int,
        val departureDelay: Int,
        val distanceKm: Double,
        /** Scheduled, gate to gate. */
        val blockMinutes: Int,
        val fromCountry: String,
        val toCountry: String,
        /** Home of the airline that flies it, as an ISO code, when known. */
        val airlineCountry: String? = null,
        /** How long before departure the cancellation was announced, when known. */
        val cancellationNoticeHours: Double? = null,
        /** On the departure airport's clock. */
        val departureLocalHour: Int = 10,
    )

    /** EU members with Iceland, Norway and Switzerland, which apply the same rules. Names as in the airport database. */
    private val euCountries = setOf(
        "Austria", "Belgium", "Bulgaria", "Croatia", "Cyprus", "Czech Republic", "Denmark", "Estonia", "Finland", "France",
        "Germany", "Greece", "Hungary", "Ireland", "Italy", "Latvia", "Lithuania", "Luxembourg", "Malta", "Netherlands",
        "Poland", "Portugal", "Romania", "Slovakia", "Slovenia", "Spain", "Sweden",
        "Iceland", "Norway", "Switzerland",
        // Outermost regions that are part of the EU.
        "Guadeloupe", "Martinique", "French Guiana", "Reunion", "Mayotte",
    )
    private val euAirlineCountries = setOf(
        "AT", "BE", "BG", "HR", "CY", "CZ", "DK", "EE", "FI", "FR", "DE", "GR", "HU", "IE", "IT", "LV", "LT", "LU", "MT", "NL",
        "PL", "PT", "RO", "SK", "SI", "ES", "SE", "IS", "NO", "CH",
    )
    private const val UK = "United Kingdom"
    internal val usCountries = setOf("United States", "Puerto Rico", "Guam", "Virgin Islands", "American Samoa", "Northern Mariana Islands")

    /** Minutes late from which any of the rules can matter. */
    private const val MINIMUM_DELAY = 120

    fun situation(f: Flight): Situation {
        val cancelled = f.phase == FlightPhase.Cancelled
        val told = if (cancelled) f.events.filter { it.kind == EventKind.Cancelled }.minOfOrNull { it.at } else null
        val code = f.operatingNumber?.let { FlightNumber.parse(it)?.airline } ?: f.airlineIata
        return Situation(
            cancelled = cancelled,
            arrivalDelay = f.arrival.delayMinutes,
            departureDelay = f.departure.delayMinutes,
            distanceKm = f.distanceKm,
            blockMinutes = maxOf(1, (Duration.between(f.departure.scheduled, f.arrival.scheduled).seconds / 60.0).roundToInt()),
            fromCountry = f.departure.airport.country,
            toCountry = f.arrival.airport.country,
            // The made-up airlines of the sample trips have codes that are real airlines' too.
            airlineCountry = if (f.isSample) null else AirlineDirectory.airline(code)?.country,
            cancellationNoticeHours = told?.let { Duration.between(it, f.departure.scheduled).seconds / 3600.0 },
            departureLocalHour = f.departure.scheduled.atZone(f.departure.airport.zone).hour,
        )
    }

    /** Every set of rules that covers this flight and gives the passenger something now. A flight moved well ahead isn't late: [ScheduleChange] has the rules for that. */
    fun assess(f: Flight): List<Finding> = if (f.isFriend || ScheduleChange.of(f) != null) emptyList() else assess(situation(f))

    fun assess(s: Situation): List<Finding> =
        if (!s.cancelled && maxOf(s.arrivalDelay, s.departureDelay) < MINIMUM_DELAY) emptyList() else listOfNotNull(india(s), eu(s), uk(s), us(s))

    // India

    private fun rupees(amount: Int) = Fmt.number(amount.toDouble())

    private fun india(s: Situation): Finding? {
        if (s.fromCountry != "India" || s.toCountry != "India") return null
        val items = mutableListOf<String>()
        var amount: Int? = null
        if (s.cancelled) {
            items += tr("An alternate flight or a full refund, your choice.")
            val cap = if (s.blockMinutes <= 60) 5_000 else if (s.blockMinutes <= 120) 7_500 else 10_000
            val notice = s.cancellationNoticeHours
            items += when {
                // What Keepsky noticed is the latest you were told, so only a long notice is certain.
                notice == null || notice < 24 -> tr("Compensation of up to ₹%@ if you were told less than 24 hours ahead (capped at your one-way basic fare plus fuel charge).", rupees(cap))
                else -> tr("No cash compensation, because the cancellation was announced at least 24 hours ahead.")
            }
            if (notice == null || notice < 24) amount = cap
            items += tr("Meals and refreshments while you wait at the airport for the replacement flight.")
        } else {
            val mealAt = if (s.blockMinutes <= 150) 120 else if (s.blockMinutes <= 300) 180 else 240
            if (s.departureDelay >= mealAt) items += tr("Free meals and refreshments, owed from %@ hours of delay on a flight of this length.", mealAt / 60)
            if (s.departureDelay > 360) items += tr("An alternate flight within 6 hours or a full refund, unless the new time was announced more than 24 hours before departure.")
            val overnight = s.departureLocalHour >= 20 || s.departureLocalHour < 3
            if (s.departureDelay > 24 * 60 || overnight && s.departureDelay > 360) items += tr("A hotel with transfers if you need one.")
            if (items.isEmpty()) return null
            items += tr("Delays alone carry no cash compensation in India.")
        }
        val headline = amount?.let { tr("Up to ₹%@ compensation", rupees(it)) } ?: if (s.cancelled) tr("Refund or a new flight") else tr("Care while you wait")
        return Finding(Regime.Dgca, headline, items, amount, amount?.let { "INR" })
    }

    // EU and UK

    /** Short, medium or long: 0, 1 or 2. */
    private fun band(km: Double, within: Boolean): Int = if (km <= 1500) 0 else if (within || km <= 3500) 1 else 2

    private fun euBand(s: Situation): Int? {
        val from = s.fromCountry in euCountries
        val to = s.toCountry in euCountries
        return if (from || to && s.airlineCountry in euAirlineCountries) band(s.distanceKm, from && to) else null
    }

    private val euAmounts = listOf(250, 400, 600)

    /** What EU rules set for a flight this far, or null when they don't cover it. */
    internal fun euAmount(s: Situation): Int? = euBand(s)?.let(euAmounts::get)

    private fun eu(s: Situation): Finding? {
        val band = euBand(s) ?: return null
        return europe(s, Regime.Eu261, band, euAmounts[band], if (band == 2) 300 else null, "€", "EUR")
    }

    private fun uk(s: Situation): Finding? {
        val from = s.fromCountry == UK
        val to = s.toCountry == UK
        // From the EU to the UK is the EU rules' own. The UK's cover flights from the UK, and into it from elsewhere on a UK or EU airline.
        if (!from && !(to && (s.airlineCountry == "GB" || s.airlineCountry in euAirlineCountries) && s.fromCountry !in euCountries)) return null
        val band = band(s.distanceKm, from && to)
        return europe(s, Regime.Uk261, band, listOf(220, 350, 520)[band], if (band == 2) 260 else null, "£", "GBP")
    }

    private fun europe(s: Situation, regime: Regime, band: Int, full: Int, reduced: Int?, symbol: String, currency: String): Finding? {
        val items = mutableListOf<String>()
        var amount: Int? = null
        if (s.cancelled) {
            items += tr("A refund or a new flight, your choice.")
            val notice = s.cancellationNoticeHours
            if (notice != null && notice >= 14 * 24) items += tr("No compensation, because the cancellation was announced at least 14 days ahead.")
            else {
                amount = full
                items += tr("Compensation of up to %@%@ unless you were told 14 or more days ahead. It can be lower if the new flight gets you there close to the original time.", symbol, full)
            }
        } else {
            if (s.arrivalDelay >= 180) {
                val value = reduced?.takeIf { s.arrivalDelay < 240 } ?: full
                amount = value
                items += tr("Compensation of up to %@%@ for arriving %@ hours or more late.", symbol, value, s.arrivalDelay / 60)
            }
            if (s.departureDelay >= 300) items += tr("A full refund if you choose not to fly, after 5 hours of delay.")
        }
        if (s.cancelled || s.departureDelay >= listOf(120, 180, 240)[band]) {
            items += tr("Meals, refreshments and a way to contact people while you wait, and a hotel if you have to stay overnight.")
        }
        if (items.isEmpty()) return null
        val headline = amount?.let { tr("Up to %@%@ compensation", symbol, it) } ?: if (s.cancelled) tr("Refund or a new flight") else tr("Care while you wait")
        return Finding(regime, headline, items, amount, amount?.let { currency })
    }

    // United States

    private fun us(s: Situation): Finding? {
        val from = s.fromCountry in usCountries
        val to = s.toCountry in usCountries
        if (!from && !to) return null
        val items = when {
            s.cancelled -> listOf(
                tr("A full refund to your original payment if you turn down the rebooking or travel credit, whatever the reason for the cancellation."),
                tr("Card refunds are due within 7 business days."),
            )
            s.arrivalDelay < (if (from && to) 180 else 360) -> return null
            else -> listOf(
                if (from && to) tr("A full refund if you decide not to travel, because the delay is 3 hours or more on a domestic flight.")
                else tr("A full refund if you decide not to travel, because the delay is 6 hours or more on an international flight."),
                tr("US rules don't require cash compensation for delays."),
            )
        }
        return Finding(Regime.UsDot, tr("Cash refund if you don't fly"), items)
    }

    // Claim text

    private val stamp = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH)

    /** Plain facts to paste into an airline's claim form, in English as those forms are. Never the seat or booking code. */
    fun claimSummary(f: Flight, findings: List<Finding>): String {
        fun local(at: Instant, zone: ZoneId) = stamp.format(at.atZone(zone)) + " local"
        return buildList {
            add("Flight ${f.number}, ${f.departure.airport.code} to ${f.arrival.airport.code}")
            add("Scheduled departure: ${local(f.departure.scheduled, f.departure.airport.zone)}")
            if (f.phase == FlightPhase.Cancelled) add("Status: cancelled")
            else {
                val zone = f.arrival.airport.zone
                add("Scheduled arrival: ${local(f.arrival.scheduled, zone)}")
                add("${if (f.arrival.actual == null) "Expected" else "Actual"} arrival: ${local(f.arrival.best, zone)} (${f.arrival.delayMinutes} minutes late)")
            }
            if (findings.isNotEmpty()) add("Rules that may apply: " + findings.joinToString("; ") { it.regime.source })
            add("I request the care, refund and compensation these rules provide.")
            if (f.isSample) add("Sample data")
        }.joinToString("\n")
    }
}
