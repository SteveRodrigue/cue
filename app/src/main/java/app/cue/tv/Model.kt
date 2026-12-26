package app.cue.tv

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class Offer(
    val platform: Provider,
    val webUrl: String?,
    val deeplink: String?,
    val added: String?, // yyyy-MM-dd
)

data class Title(
    val id: String,
    val isShow: Boolean,
    val title: String,
    val originalTitle: String?,
    val year: Int?,
    val runtime: Int?,
    val description: String?,
    val poster: String?,
    val backdrop: String? = null,
    val age: String?,
    val countries: List<String>,
    val genres: List<String>, // English genre names
    val cast: List<String>,
    val directors: List<String>,
    val imdb: Double?,
    val imdbVotes: Int?,
    val rt: Int?,
    val seasons: Int?,
    val popularity: Int, // lower = more popular
    val offers: List<Offer>,
    /** Total episodes in the seasons available in the configured country (series only) */
    val episodes: Int? = null,
    val imdbId: String? = null,
    /** Main country resolved from the original language (Wikidata); null if unknown */
    val origin: String? = null,
    /** Original language (ISO 639-1) from Wikidata via the IMDb id; null if unknown, see [language] for the fallback */
    val lang: String? = null,
    /** All original languages spoken in a producing country, [lang] first; set together with [lang] and not stored in the catalog */
    val langs: List<String> = emptyList(),
) {
    /**
     * Original language of the title. JustWatch exposes no original-language field, so this is the Wikidata value
     * when it was resolved during sync, otherwise the main language of [mainCountry]; null when neither is known.
     */
    val language: String? by lazy { lang ?: mainCountry?.let { COUNTRY_LANGUAGE[it] } }

    /** The languages the title counts as in the original-language filter: several for some co-productions, empty when unknown. */
    val languages: List<String> get() = langs.ifEmpty { listOfNotNull(language) }

    /** Total minutes of the whole series (episodes x episode runtime) */
    val totalMinutes: Int? get() = if (isShow && episodes != null && runtime != null) episodes * runtime else null

    val platforms: List<Provider> by lazy { offers.map { it.platform }.distinct() }
    /**
     * Main production country. For co-productions the source lists countries alphabetically, so the
     * first entry is not necessarily the main one. Guessed from the script/letters of the original title.
     */
    val mainCountry: String? by lazy {
        if (countries.size <= 1) return@lazy countries.firstOrNull()
        if (origin != null && origin in countries) return@lazy origin
        val name = (originalTitle ?: title)
        fun has(code: String) = code in countries
        when {
            // Turkish-specific letters in the original title
            has("TR") && name.any { it in "\u011f\u011e\u0131\u0130\u015f\u015e\u00e7\u00c7\u00f6\u00d6\u00fc\u00dc" } -> "TR"
            has("KR") && name.any { it in '\uAC00'..'\uD7A3' } -> "KR"
            has("JP") && name.any { it in '\u3040'..'\u30FF' || it in '\u4E00'..'\u9FFF' } -> "JP"
            has("CN") && name.any { it in '\u4E00'..'\u9FFF' } -> "CN"
            has("IN") && name.any { it in '\u0900'..'\u097F' } -> "IN"
            has("RU") && name.any { it in '\u0400'..'\u04FF' } -> "RU"
            has("US") -> "US"
            has("GB") -> "GB"
            has("TR") -> "TR"
            else -> countries.first()
        }
    }
    val lastAdded: String? by lazy { offers.mapNotNull { it.added }.maxOrNull() }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("s", isShow); put("t", title)
        originalTitle?.let { put("ot", it) }; year?.let { put("y", it) }; runtime?.let { put("r", it) }
        description?.let { put("d", it) }; poster?.let { put("p", it) }; backdrop?.let { put("b", it) }; age?.let { put("a", it) }
        put("c", JSONArray(countries)); put("g", JSONArray(genres)); put("cast", JSONArray(cast)); put("dir", JSONArray(directors))
        imdb?.let { put("i", it) }; imdbVotes?.let { put("iv", it) }; rt?.let { put("rt", it) }; seasons?.let { put("se", it) }; episodes?.let { put("ep", it) }; imdbId?.let { put("im", it) }; origin?.let { put("mc", it) }; lang?.let { put("ol", it) }
        put("pop", popularity)
        put("o", JSONArray(offers.map { o ->
            JSONObject().apply {
                put("pl", o.platform.code); o.webUrl?.let { put("w", it) }; o.deeplink?.let { put("dl", it) }; o.added?.let { put("ad", it) }
            }
        }))
    }

    companion object {
        private fun JSONArray?.strings(): List<String> =
            if (this == null) emptyList() else (0 until length()).map { getString(it) }

        private fun JSONObject.optStr(k: String): String? = if (has(k) && !isNull(k)) getString(k) else null
        private fun JSONObject.optIntOrNull(k: String): Int? = if (has(k) && !isNull(k)) getInt(k) else null
        private fun JSONObject.optDoubleOrNull(k: String): Double? = if (has(k) && !isNull(k)) getDouble(k) else null

        fun fromJson(j: JSONObject): Title {
            val oa = j.optJSONArray("o") ?: JSONArray()
            val offers = (0 until oa.length()).mapNotNull { i ->
                val o = oa.getJSONObject(i)
                Providers.of(o.getString("pl"))?.let { Offer(it, o.optStr("w"), o.optStr("dl"), o.optStr("ad")) }
            }
            return Title(
                id = j.getString("id"), isShow = j.optBoolean("s"), title = j.getString("t"),
                originalTitle = j.optStr("ot"), year = j.optIntOrNull("y"), runtime = j.optIntOrNull("r"),
                description = j.optStr("d"), poster = j.optStr("p"), backdrop = j.optStr("b"), age = j.optStr("a"),
                countries = j.optJSONArray("c").strings(), genres = j.optJSONArray("g").strings(),
                cast = j.optJSONArray("cast").strings(), directors = j.optJSONArray("dir").strings(),
                imdb = j.optDoubleOrNull("i"), imdbVotes = j.optIntOrNull("iv"), rt = j.optIntOrNull("rt"),
                seasons = j.optIntOrNull("se"), popularity = j.optInt("pop", Int.MAX_VALUE), offers = offers, episodes = j.optIntOrNull("ep"), imdbId = j.optStr("im"), origin = j.optStr("mc"), lang = j.optStr("ol"),
            )
        }
    }
}

/** "7.0 and up", or "Any rating" for 0. */
fun minImdbLabel(min: Double): String = if (min <= 0.0) "Any rating" else "$min and up"

/** "75% and up", or "Any score" for 0. */
fun minRtLabel(min: Int): String = if (min <= 0) "Any score" else "$min% and up"

/** Country code → English name */
fun countryName(code: String): String =
    runCatching { java.util.Locale("", code).getDisplayCountry(java.util.Locale.ENGLISH).ifEmpty { code } }.getOrDefault(code)
        .replace("United States", "USA").replace("United Kingdom", "UK")

/** Main language of a production country; fallback for [Title.language] when Wikidata has no original language. */
val COUNTRY_LANGUAGE = mapOf(
    "US" to "en", "GB" to "en", "IE" to "en", "AU" to "en", "NZ" to "en", "CA" to "en",
    "TR" to "tr", "KR" to "ko", "JP" to "ja", "CN" to "zh", "HK" to "zh", "TW" to "zh", "IN" to "hi",
    "RU" to "ru", "UA" to "uk", "PL" to "pl", "CZ" to "cs", "SK" to "sk", "HU" to "hu", "RO" to "ro", "BG" to "bg",
    "RS" to "sr", "HR" to "hr", "SI" to "sl", "GR" to "el", "FR" to "fr", "BE" to "fr", "DE" to "de", "AT" to "de",
    "CH" to "de", "IT" to "it", "ES" to "es", "MX" to "es", "AR" to "es", "CO" to "es", "CL" to "es", "PE" to "es",
    "UY" to "es", "BR" to "pt", "PT" to "pt", "NL" to "nl", "DK" to "da", "SE" to "sv", "NO" to "no", "FI" to "fi",
    "IS" to "is", "EE" to "et", "LV" to "lv", "LT" to "lt", "IR" to "fa", "IL" to "he", "EG" to "ar", "LB" to "ar",
    "SA" to "ar", "AE" to "ar", "TH" to "th", "ID" to "id", "PH" to "tl", "VN" to "vi",
)

/** English display name of an ISO 639-1 language code. */
fun languageName(code: String): String =
    runCatching { Locale(code).getDisplayLanguage(Locale.ENGLISH).ifEmpty { code } }.getOrDefault(code)

/** Wikidata language codes that differ from the ones used in [COUNTRY_LANGUAGE]. */
fun normalizeLanguage(code: String): String = when (code) { "nb", "nn" -> "no"; "cn" -> "zh"; else -> code }
