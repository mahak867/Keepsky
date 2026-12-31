package app.keepsky.core.i18n

import app.keepsky.core.feed.FeedText
import app.keepsky.core.flight.Fmt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneOffset
import java.util.Locale
import java.util.concurrent.TimeUnit

class LanguagesTest {
    private val before = Locale.getDefault()
    /** The android folder. REPO names the checkout when the tests are built somewhere else. */
    private val android = (generateSequence(File("").absoluteFile) { it.parentFile } + listOfNotNull(System.getenv("REPO")?.let { File(it, "android") }))
        .first { File(it, "tools/strings.py").exists() }
    private val others = Language.entries - Language.English

    @After fun back() = Locale.setDefault(before)

    private fun speak(tag: String) = Locale.setDefault(Locale.forLanguageTag(tag))

    @Test fun `the tables are up to date with the code`() {
        val python = listOf("python3", "python").firstOrNull { name ->
            runCatching { ProcessBuilder(name, "-c", "import sys; sys.exit(sys.version_info < (3, 9))").start().waitFor() == 0 }.getOrDefault(false)
        }
        assumeTrue("Python 3.9 or newer is needed to check this", python != null)
        val said = File.createTempFile("strings", ".txt")
        val check = ProcessBuilder(python, File(android, "tools/strings.py").path, "--check").redirectErrorStream(true).redirectOutput(said)
            .apply { environment()["PYTHONUTF8"] = "1" }.start()
        assertTrue("took too long", check.waitFor(60, TimeUnit.SECONDS))
        assertEquals("Run python3 android/tools/strings.py\n" + said.readText(), 0, check.exitValue())
    }

    @Test fun `every language says the same sentences and uses what it is given`() {
        val slot = Regex("%(?:(\\d+)\\$)?@")
        fun used(text: String) = slot.findAll(text).mapIndexed { i, m -> m.groupValues[1].toIntOrNull() ?: (i + 1) }.toSet()
        val tables = others.associateWith { Languages.table(it) }
        val all = tables.values.flatMap { it.keys }.toSet()
        assertTrue(all.size > 1_000)
        for ((language, table) in tables) {
            assertEquals("missing in $language", emptySet<String>(), all - table.keys)
            for ((english, text) in table) {
                assertTrue("$language: $english", text.isNotBlank())
                assertTrue("$language: $english -> $text", used(english).containsAll(used(text)))
            }
        }
    }

    @Test fun `the phone's settings offer the languages the app has`() {
        val offered = Regex("android:name=\"([^\"]+)\"").findAll(File(android, "app/src/main/res/xml/locales.xml").readText()).map { it.groupValues[1] }.toSet()
        assertEquals(Language.entries.map { it.tag }.toSet(), offered)
        for (tag in offered) assertEquals(tag, Language.of(Locale.forLanguageTag(tag))?.tag)
    }

    @Test fun `another language is picked up at the next call`() {
        speak("en-US")
        assertEquals("Gate B12", tr("Gate %@", "B12"))
        speak("es-ES")
        assertEquals("Puerta B12", tr("Gate %@", "B12"))
        speak("ja-JP")
        assertEquals("ゲート B12".replace(" ", ""), tr("Gate %@", "B12").replace(" ", ""))
        speak("en-US")
        assertEquals("Gate B12", tr("Gate %@", "B12"))
    }

    @Test fun `a language may turn the order around`() {
        speak("zh-CN")
        assertEquals("在 DEL 2 小时", tr("%@ at %@", "2 小时", "DEL"))
    }

    @Test fun `sentences end as their language ends them`() {
        val said = listOf("A", "B!", "")
        speak("en-US"); assertEquals("A. B!", sentences(said))
        speak("ja-JP"); assertEquals("A。B!", sentences(said))
        speak("hi-IN"); assertEquals("A। B!", sentences(said))
    }

    @Test fun `a word with two meanings`() {
        speak("en-GB")
        assertEquals("Closed", tr("Closed##window blind"))
        speak("de-DE")
        assertEquals("Geschlossen", tr("Closed##window blind"))
    }

    @Test fun `numbers take the form their language wants`() {
        fun flights(n: Int) = trCount(n, "%@ flight", "%@ flights")
        speak("en-US"); assertEquals(listOf("0 flights", "1 flight", "2 flights", "1,200 flights"), listOf(0, 1, 2, 1200).map(::flights))
        speak("fr-FR"); assertEquals(listOf("0 vol", "1 vol", "2 vols"), listOf(0, 1, 2).map(::flights))
        speak("de-DE"); assertEquals(listOf("0 Flüge", "1 Flug", "1.200 Flüge"), listOf(0, 1, 1200).map(::flights))
    }

    @Test fun `chinese in traditional characters and languages the app doesn't have are english`() {
        for (tag in listOf("zh-TW", "zh-Hant-HK", "it-IT", "hi-Latn-IN")) {
            speak(tag)
            assertEquals(tag, "Settings", tr("Settings"))
            assertEquals(tag, "en", Languages.locale.language)
        }
        // Italians write the day before the month, in English too.
        speak("it-IT")
        assertEquals("Mon 1 Jun", Fmt.day(june, ZoneOffset.UTC).replace(",", ""))
        for (tag in listOf("zh-CN", "zh-SG", "zh", "zh-Hans")) {
            speak(tag)
            assertEquals(tag, "设置", tr("Settings"))
        }
    }

    private val june: Instant = Instant.parse("2026-06-01T14:05:00Z")

    @Test fun `dates, clocks and amounts`() {
        fun all() = listOf(Fmt.day(june, ZoneOffset.UTC), Fmt.dayYear(june, ZoneOffset.UTC), Fmt.month(YearMonth.of(2026, 6)), Fmt.time(june, ZoneOffset.UTC, use24Hour = true), Fmt.distance(15540.0, miles = false))
            .map { it.replace('\u00A0', ' ').replace('\u202F', ' ') }
        speak("en-US"); assertEquals(listOf("Mon, Jun 1", "Jun 1, 2026", "June 2026", "14:05", "15,540 km"), all())
        speak("es-ES"); assertEquals(listOf("lun 1 jun", "1 jun 2026", "junio 2026", "14:05", "15.540 km"), all())
        speak("fr-FR"); assertEquals(listOf("lun. 1 juin", "1 juin 2026", "juin 2026", "14:05", "15 540 km"), all())
        speak("de-DE"); assertEquals(listOf("Mo., 1. Juni", "1. Juni 2026", "Juni 2026", "14:05", "15.540 km"), all())
        speak("ja-JP"); assertEquals(listOf("6月1日(月)", "2026年6月1日", "2026年6月", "14:05", "15,540 km"), all())
        speak("hi-IN"); assertEquals(listOf("सोम 1 जून", "1 जून 2026", "जून 2026", "14:05", "15,540 किमी"), all())
        speak("zh-CN"); assertEquals(listOf("6月1日 周一", "2026年6月1日", "2026年6月", "14:05", "15,540 公里"), all())
    }

    @Test fun `short counts`() {
        fun all() = listOf(940, 1_250, 12_400, 3_400_000).map { FeedText.count(it).replace('\u00A0', ' ') }
        speak("en-US"); assertEquals(listOf("940", "1.2K", "12K", "3.4M"), all())
        speak("de-DE"); assertEquals(listOf("940", "1.250", "12.400", "3,4 Mio."), all())
        speak("ja-JP"); assertEquals(listOf("940", "1,250", "1.2万", "340万"), all())
        speak("hi-IN"); assertEquals(listOf("940", "1.2 हज़ार", "12 हज़ार", "34 लाख"), all())
    }
}
