package app.keepsky.core.i18n

import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.util.Locale

/** The languages the app speaks. [tag] is the name of its table, and of its entry in the app's `res/xml/locales.xml`. */
enum class Language(val tag: String) {
    English("en"), Spanish("es"), French("fr"), German("de"), Japanese("ja"), Hindi("hi"), Chinese("zh-Hans");

    /** Whether [count] things take the singular, as Unicode's plural rules have it for whole numbers. */
    fun isOne(count: Int): Boolean = when (this) {
        French, Hindi -> count == 0 || count == 1
        Japanese, Chinese -> false
        else -> count == 1
    }

    /** Hindi hangs its letters from one line, and space between them tears it. */
    val spacesLetters: Boolean get() = this != Hindi

    companion object {
        /** Null for a language, or a way of writing one, that the app has no words in. */
        fun of(locale: Locale): Language? = when (locale.language) {
            // Traditional characters are read by other people than simplified ones.
            "zh" -> Chinese.takeUnless { locale.script == "Hant" || locale.script.isEmpty() && locale.country in setOf("TW", "HK", "MO") }
            "hi" -> Hindi.takeUnless { locale.script == "Latn" }
            else -> entries.firstOrNull { it.tag == locale.language }
        }
    }
}

/** What [tr] looks words up in, and the locale that dates and numbers beside those words are written in. */
object Languages {
    class Spoken(internal val asked: Locale, val language: Language, val locale: Locale, val table: Map<String, String>)

    @Volatile private var spoken: Spoken? = null

    /** Follows the default locale, which Android sets to the language chosen for this app, or else the phone's. Another language is picked up at the next call. */
    val now: Spoken
        get() {
            val asked = Locale.getDefault()
            return spoken?.takeIf { it.asked == asked } ?: load(asked).also { spoken = it }
        }

    /** In a language the app doesn't have, everything is English, dates too, but written as in the person's own region. */
    val locale: Locale get() = now.locale

    private fun load(asked: Locale): Spoken {
        val language = Language.of(asked)
        return Spoken(asked, language ?: Language.English, if (language == null) english(asked) else asked, table(language ?: Language.English))
    }

    private fun english(asked: Locale): Locale {
        val there = Locale("en", asked.country.takeIf { REGION.matches(it) }.orEmpty())
        // English is known in only some regions, and falls back to the American order elsewhere.
        return if (dayFirst(asked) && !dayFirst(there)) Locale.UK else there
    }

    private fun dayFirst(locale: Locale): Boolean {
        val short = DateTimeFormatterBuilder.getLocalizedDateTimePattern(FormatStyle.SHORT, null, IsoChronology.INSTANCE, locale)
        return short.indexOf('d') < short.indexOf('M')
    }

    /** A line for each sentence: the English, a tab, the translation. */
    internal fun table(language: Language): Map<String, String> {
        if (language == Language.English) return emptyMap()
        val file = checkNotNull(Languages::class.java.getResourceAsStream("/strings/${language.tag}.tsv")) { "strings/${language.tag}.tsv is missing" }
        return file.bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.filter { it.isNotEmpty() }.associate { line ->
                val tab = line.indexOf('\t')
                plain(line.substring(0, tab)) to plain(line.substring(tab + 1))
            }
        }
    }

    private fun plain(text: String) = if ('\\' in text) text.replace("\\n", "\n") else text

    private val REGION = Regex("[A-Z]{2}")
}
