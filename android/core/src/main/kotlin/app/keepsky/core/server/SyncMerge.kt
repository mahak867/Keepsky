package app.keepsky.core.server

import app.keepsky.core.flight.Settings
import app.keepsky.core.model.Flight
import app.keepsky.core.model.KeepskyJson
import app.keepsky.core.net.flag
import app.keepsky.core.net.list
import app.keepsky.core.net.num
import app.keepsky.core.net.obj
import app.keepsky.core.net.str
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.time.Duration
import java.time.LocalDate
import java.util.UUID

// Bringing two devices' flights together, by the iPhone's rules (Keepsky/Services/SyncMerge.swift).
//
// Each device keeps a ledger: for every flight a digest of what it says, and since when it says that here. When the
// digest changes, the flight changed now; a flight that is gone leaves a mark that it was deleted. Of two versions the
// later one stays, so an edit on one phone and a delete on another end the same way everywhere.

/** One flight in the shared document. Times are seconds since 1970, kept to the digit so that two devices agree on which is later. */
internal data class SyncEntry(val id: String, val updatedAt: Double, val deleted: Boolean, val flight: Flight? = null, /** As it came, with what Android can't read. */ val raw: JsonObject? = null)

internal data class SyncDocument(val entries: List<SyncEntry> = emptyList(), val settingsJson: String? = null, val settingsAt: Double? = null) {
    fun encode(): String = buildJsonObject {
        put("v", 1)
        put("entries", JsonArray(entries.map { e ->
            buildJsonObject {
                put("id", e.id.uppercase())
                put("updatedAt", e.updatedAt)
                put("deleted", e.deleted)
                if (!e.deleted) (e.raw ?: e.flight?.let(FlightWire::write))?.let { put("flight", it) }
            }
        }))
        settingsJson?.let { put("settingsJSON", it) }
        settingsAt?.let { put("settingsUpdatedAt", it) }
    }.toString()

    companion object {
        /** Null when this isn't such a document. */
        fun decode(text: String): SyncDocument? {
            val j = runCatching { KeepskyJson.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
            if (j["entries"] !is JsonArray) return null
            return SyncDocument(j.list("entries").mapNotNull(::entry), j.str("settingsJSON"), j.num("settingsUpdatedAt"))
        }

        private fun entry(j: JsonElement): SyncEntry? {
            val id = j.str("id")?.let { runCatching { UUID.fromString(it).toString() }.getOrNull() } ?: return null
            val raw = j.obj("flight")
            val deleted = j.flag("deleted")
            return SyncEntry(id, j.num("updatedAt") ?: return null, deleted, if (deleted) null else raw?.let(FlightWire::read), raw)
        }
    }
}

@Serializable
internal data class SyncLedger(val flights: Map<String, Mark> = emptyMap(), val settings: Mark? = null, /** Deleted flights, and when. */ val deleted: Map<String, Double> = emptyMap()) {
    @Serializable
    data class Mark(val digest: String, val at: Double)
}

internal object SyncMerge {
    /** Long enough for a device that was away for a while to still learn of a delete. */
    private val deletesKept = Duration.ofDays(60).seconds.toDouble()

    /** What this phone holds, and whether something was added, edited or deleted since the last sync. */
    class Local(val document: SyncDocument, val ledger: SyncLedger, val changed: Boolean)

    fun local(flights: List<Flight>, settings: Settings, before: SyncLedger, now: Double): Local {
        var changed = false
        // Later than anything said here before, even within the same tick: a delete wins a tie, so a flight brought back right after would be lost.
        fun after(last: Double?) = if (last == null) now else maxOf(now, last + 0.001)
        val marks = LinkedHashMap<String, SyncLedger.Mark>()
        val entries = flights.distinctBy { it.id }.map { f ->
            val digest = FlightWire.digest(f)
            val old = before.flights[f.id]
            val mark = old?.takeIf { it.digest == digest } ?: SyncLedger.Mark(digest, after(old?.at ?: before.deleted[f.id])).also { changed = true }
            marks[f.id] = mark
            SyncEntry(f.id, mark.at, deleted = false, f)
        }
        val deleted = before.deleted.filterTo(sortedMapOf()) { (id, at) -> now - at < deletesKept && id !in marks }
        for ((id, mark) in before.flights) if (id !in marks && id !in deleted) { deleted[id] = after(mark.at); changed = true }

        // The first time there is no telling when these were chosen, so what the other devices use is taken over.
        val digest = SettingsWire.digest(settings)
        val old = before.settings
        val mark = if (old?.digest == digest) old else SyncLedger.Mark(digest, if (old == null) 0.0 else after(old.at)).also { changed = true }
        val document = SyncDocument(entries + deleted.map { (id, at) -> SyncEntry(id, at, deleted = true) }, SettingsWire.write(settings), mark.at.takeIf { it > 0 })
        return Local(document, SyncLedger(marks, mark, deleted), changed)
    }

    /** For each flight the later entry. When both say the same time a delete wins, then the server's copy. */
    fun merge(local: SyncDocument, remote: SyncDocument): SyncDocument {
        val all = remote.entries.associateByTo(sortedMapOf()) { it.id }
        for (e in local.entries) {
            val r = all[e.id]
            if (r == null || e.updatedAt > r.updatedAt || e.updatedAt == r.updatedAt && e.deleted && !r.deleted) all[e.id] = e.copy(raw = e.flight?.let { FlightWire.write(it, r?.raw) })
        }
        val newer = (local.settingsAt ?: 0.0) > (remote.settingsAt ?: 0.0) || remote.settingsJson == null
        val settings = if (newer && local.settingsJson != null) settingsText(local, remote) else remote.settingsJson
        return SyncDocument(withoutTwins(all.values.toList()), settings, if (newer) local.settingsAt else remote.settingsAt)
    }

    private fun settingsText(local: SyncDocument, remote: SyncDocument): String? = local.settingsJson?.let { mine -> SettingsWire.read(mine, Settings())?.let { SettingsWire.write(it, remote.settingsJson) } ?: mine }

    private data class Leaves(val from: String, val day: LocalDate, val friend: Boolean)

    /** The same flight added on two devices has two ids. The smaller id stays, so every device picks the same one. */
    private fun withoutTwins(entries: List<SyncEntry>): List<SyncEntry> {
        val out = entries.toMutableList()
        entries.indices.filter { entries[it].flight != null }.groupBy { i ->
            entries[i].flight!!.let { f -> Leaves(f.departure.airport.code, f.departure.scheduled.atZone(f.departure.airport.zone).toLocalDate(), f.isFriend) }
        }.values.forEach { same ->
            for ((n, i) in same.withIndex()) {
                if (out[i].deleted) continue
                val numbers = numbers(out[i])
                for (k in same.drop(n + 1)) if (!out[k].deleted && numbers(out[k]).any(numbers::contains)) {
                    out[k] = SyncEntry(out[k].id, maxOf(out[i].updatedAt, out[k].updatedAt), deleted = true)
                }
            }
        }
        return out
    }

    /** Every number it is sold under, with "UA0841" and "UA 841" as one. A flight without a number is never a twin. */
    private fun numbers(e: SyncEntry): Set<String> {
        val f = e.flight ?: return emptySet()
        val sold = e.raw.list("marketingNumbers").mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        return (listOfNotNull(f.number, f.operatingNumber) + sold).map { n ->
            val plain = n.uppercase().filter(Char::isLetterOrDigit)
            plain.takeWhile { !it.isDigit() } + plain.dropWhile { !it.isDigit() }.trimStart('0')
        }.filterTo(HashSet()) { it.isNotEmpty() }
    }

    class Applied(val flights: List<Flight>, val settings: Settings, val ledger: SyncLedger)

    /**
     * What to keep on this phone after a merge. [sent] is what it held when the document was made: a flight or setting
     * changed here since then is newer than the merge and stays, and the next sync sends it.
     */
    fun apply(merged: SyncDocument, flights: List<Flight>, settings: Settings, sent: List<Flight>, sentSettings: Settings): Applied {
        val theirs = LinkedHashMap<String, Flight>()
        val deleted = LinkedHashMap<String, Double>()
        val marks = LinkedHashMap<String, SyncLedger.Mark>()
        for (e in merged.entries) {
            if (e.deleted) { deleted[e.id] = e.updatedAt; continue }
            // Read back from what the other devices get, so that every device tells the same thing about it.
            val f = (e.raw?.let(FlightWire::read) ?: e.flight) ?: continue
            theirs[e.id] = f
            marks[e.id] = SyncLedger.Mark(FlightWire.digest(f), e.updatedAt)
        }
        val before = sent.associateBy { it.id }
        val kept = flights.mapNotNull { f ->
            val m = theirs.remove(f.id)
            when {
                m != null -> if (before[f.id] == f) m.on(f) else f
                f.id !in before && f.id !in deleted -> f
                else -> null
            }
        }
        val chosen = merged.settingsJson?.let { SettingsWire.read(it, settings) } ?: settings
        val mark = SyncLedger.Mark(SettingsWire.digest(chosen), merged.settingsAt ?: 0.0)
        return Applied(kept + theirs.values.sortedBy { it.departure.scheduled }, if (settings == sentSettings) chosen else settings, SyncLedger(marks, mark, deleted))
    }

    /** What you chose for a flight on this phone stays on this phone. */
    private fun Flight.on(mine: Flight) = copy(alerts = mine.alerts, countdown = mine.countdown, sourceName = if (source == mine.source) mine.sourceName else sourceName)
}
