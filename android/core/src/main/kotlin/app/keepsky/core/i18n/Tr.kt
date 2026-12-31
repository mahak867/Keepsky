package app.keepsky.core.i18n

import app.keepsky.core.flight.Fmt

/**
 * Every sentence a person reads goes through [tr], keyed by its English text, the same way the iPhone app's
 * Localizable.xcstrings is keyed. `%@` marks an argument (`%1$@` when a language needs another order), so a translation
 * made for one app can serve the other. A sentence with no translation shows in English. The tables are written by
 * `android/tools/strings.py`, which finds the sentences by looking for these calls: give them plain text, not a variable
 * that comes from somewhere else.
 *
 * One English word can need two translations. `tr("Closed##window blind")` says "Closed" and is a sentence of its own.
 */
fun tr(english: String, vararg args: Any?): String = fill(Languages.now.table[english] ?: english.substringBefore("##"), args)

/** "1 flight" or "3 flights". Both forms carry `%@` for the number. Which one a number takes is up to the language: 0 is "0 vol" in French. */
fun trCount(count: Int, one: String, many: String): String =
    tr(if (Languages.now.language.isOne(count)) one else many, if (count < 1_000) count else Fmt.number(count.toDouble()))

/** Things said one after another, each a sentence of its own: "On time. Gate B12.", in Japanese "定刻。ゲートB12。". One that already has its end keeps it. */
fun sentences(said: List<String>): String {
    val (stop, space) = when (Languages.now.language) {
        Language.Japanese, Language.Chinese -> "。" to ""
        Language.Hindi -> "।" to " "
        else -> "." to " "
    }
    return said.filter { it.isNotEmpty() }.joinToString(space) { if (it.last() in ENDS) it else it + stop }
}

private const val ENDS = ".!?…。！？।"

private val slot = Regex("%(?:(\\d+)\\$)?@")

private fun fill(pattern: String, args: Array<out Any?>): String {
    if (args.isEmpty()) return pattern
    var next = 0
    return slot.replace(pattern) { m ->
        val index = m.groupValues[1].toIntOrNull()?.minus(1) ?: next++
        args.getOrNull(index)?.toString().orEmpty()
    }
}
