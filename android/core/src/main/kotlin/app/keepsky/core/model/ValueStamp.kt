@file:UseSerializers(InstantMillis::class)

package app.keepsky.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.Instant

/** Who said one value of a flight, when they last said so, and since when it is what it is. */
@Serializable
data class ValueStamp(val source: String, val seen: Instant, val changed: Instant? = null) {
    /** The values that are kept track of, under the names the iPhone gives them. */
    enum class Value(val wire: String, val of: (Flight) -> Any?) {
        Departure("depTime", { it.departure.best }),
        Arrival("arrTime", { it.arrival.best }),
        DepartureGate("depGate", { it.departure.gate }),
        ArrivalGate("arrGate", { it.arrival.gate }),
        DepartureTerminal("depTerminal", { it.departure.terminal }),
        ArrivalTerminal("arrTerminal", { it.arrival.terminal }),
        Belt("belt", { it.arrival.baggageBelt }),
        Status("status", { f -> f.phase.takeIf { f.phaseIsReported } }),
        Plane("aircraft", { it.aircraft?.registration ?: it.aircraft?.model });

        /** Without a stamp of its own, a value is as old as the flight's last check. */
        fun stamp(f: Flight): ValueStamp? = if (of(f) == null) null else f.stamps[wire] ?: f.lastUpdated?.let { ValueStamp(f.sourceName, it) }
    }

    companion object {
        /** [next] is what became of [old] when [said] came in at [now]. What [said] leaves out keeps the stamp it has. */
        fun after(old: Flight, next: Flight, said: Flight, now: Instant): Map<String, ValueStamp> = next.stamps + Value.entries.mapNotNull { v ->
            val value = v.of(next) ?: return@mapNotNull null
            val moved = value != v.of(old)
            // What you typed counts only where it changed something.
            if (v.of(said) == null || said.source == FlightSource.Manual && !moved) return@mapNotNull null
            v.wire to ValueStamp(said.sourceName, now, if (moved) now else old.stamps[v.wire]?.changed)
        }
    }
}
