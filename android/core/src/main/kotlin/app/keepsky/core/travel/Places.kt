package app.keepsky.core.travel

import app.keepsky.core.i18n.tr
import app.keepsky.core.model.Airport

/** An airport and its terminal, in the words a map app or a calendar shows. */
object Places {
    private val prefix = Regex("^(terminal|term\\.?)\\s*", RegexOption.IGNORE_CASE)

    /** "Terminal 5", "T5" and "5" are all "5". */
    fun bareTerminal(raw: String): String {
        val t = prefix.replace(raw.trim(), "").trim()
        val short = if (t.length >= 2 && t[0] in "Tt" && t[1].isDigit()) t.drop(1) else t
        return short.ifEmpty { raw.trim() }
    }

    /** "Terminal 5"; null when nobody has said which. */
    fun terminalLabel(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return tr("Terminal %@", bareTerminal(raw))
    }

    /** "Terminal 5, Chicago O'Hare International Airport", or the airport's name alone. */
    fun destinationName(a: Airport, terminal: String?): String {
        val name = a.name.ifEmpty { a.code }
        return terminalLabel(terminal)?.let { "$it, $name" } ?: name
    }

    /** "Terminal 5" when it is known, otherwise the airport's code. */
    fun shortTarget(a: Airport, terminal: String?): String = terminalLabel(terminal) ?: a.code
}
