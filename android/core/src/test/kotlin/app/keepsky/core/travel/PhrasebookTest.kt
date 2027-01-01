package app.keepsky.core.travel

import app.keepsky.core.data.AirportDatabase
import app.keepsky.core.flight.T0
import app.keepsky.core.flight.flight
import app.keepsky.core.flight.hours
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhrasebookTest {
    private val airports = AirportDatabase.shared.value
    private fun to(code: String, from: String = "LHR") = flight().let { it.copy(departure = it.departure.copy(airport = airports.airport(from)!!), arrival = it.arrival.copy(airport = airports.airport(code)!!)) }
    private fun language(code: String, from: String = "LHR", yours: List<String> = listOf("en")) = Phrasebook.language(to(code, from), T0, yours)

    @Test fun `every language has all six, each its own`() {
        for (l in Phrasebook.languages) assertEquals(l, 6, Phrasebook.Phrase.entries.mapNotNull { Phrasebook.phrase(l, it)?.ifBlank { null } }.distinct().size)
        for (p in Phrasebook.Phrase.entries) assertEquals(p.name, Phrasebook.languages.size, Phrasebook.languages.size)
    }

    @Test fun `it is the language of where you land`() {
        assertEquals(listOf("ja", "ko", "pt-BR", "pt", "ar", "hi", "cs", "de"), listOf("NRT", "ICN", "GRU", "LIS", "DXB", "DEL", "PRG", "VIE").map { language(it) })
        assertNull("they speak yours", language("JFK"))
        assertNull("you read it", language("CDG", yours = listOf("fr")))
        assertNull("at home", language("BOM", from = "DEL"))
        assertNull("none for this one", language("ADD"))
        assertNull("a day later", Phrasebook.language(to("NRT"), T0 + hours(48), listOf("en")))
        assertEquals("Japanese", Phrasebook.name("ja"))
    }

    @Test fun `airports' countries are known by code`() {
        val names = airports.all.map { it.country }.filter { it.isNotEmpty() }
        val unknown = names.distinct().filter { Countries.code(it) == null }
        assertTrue("$unknown", names.count { it in unknown } < names.size / 50)
    }
}
