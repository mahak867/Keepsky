package app.keepsky.core.travel

import java.text.Normalizer
import java.util.Locale

/** The two-letter code of a country as the airport list names it: "South Korea" is KR. */
object Countries {
    private val others = mapOf(
        "united states of america" to "US", "south korea" to "KR", "korea, south" to "KR", "north korea" to "KP", "czech republic" to "CZ", "burma" to "MM", "myanmar" to "MM",
        "ivory coast" to "CI", "cote d'ivoire" to "CI", "cape verde" to "CV", "swaziland" to "SZ", "macedonia" to "MK", "east timor" to "TL", "hong kong" to "HK", "macau" to "MO",
        "palestine" to "PS", "congo (kinshasa)" to "CD", "congo (brazzaville)" to "CG", "turkey" to "TR", "turkiye" to "TR", "china mainland" to "CN", "virgin islands" to "VI",
        "kosovo" to "XK", "reunion" to "RE", "curacao" to "CW", "caribbean netherlands" to "BQ", "micronesia" to "FM",
    )
    private val names: Map<String, String> by lazy { Locale.getISOCountries().associateBy { plain(Locale.Builder().setRegion(it).build().getDisplayCountry(Locale.ENGLISH)) } }

    private fun plain(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)
        .replace("&", "and").replace('’', '\'').replace("st. ", "saint ").trim().replace(Regex("\\s+"), " ")

    fun code(name: String): String? = plain(name).let { others[it] ?: names[it] }
}
