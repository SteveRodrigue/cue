package app.cue.tv

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/**
 * Original languages, resolved on demand. JustWatch has no original-language field, so the language is looked up on
 * Wikidata (P364, matched by IMDb id). That only happens while an original-language filter is active in [Settings];
 * a fresh install never contacts Wikidata.
 *
 * Results are cached on the device by IMDb id (`languages.json`; an empty entry means "Wikidata does not know").
 * The cache is applied to titles when the catalog is loaded ([apply]), so a lookup never rewrites the catalog file.
 */
object Languages {
    private const val TAG = "Cue"

    // Language -> countries where it is spoken (in priority order)
    private val LANG_COUNTRIES = mapOf(
        "tr" to listOf("TR"), "ko" to listOf("KR"), "ja" to listOf("JP"), "zh" to listOf("CN", "TW", "HK"), "cn" to listOf("HK", "CN"),
        "hi" to listOf("IN"), "ta" to listOf("IN"), "te" to listOf("IN"), "ml" to listOf("IN"), "bn" to listOf("IN", "BD"),
        "ru" to listOf("RU"), "uk" to listOf("UA"), "pl" to listOf("PL"), "cs" to listOf("CZ"), "sk" to listOf("SK"), "hu" to listOf("HU"),
        "ro" to listOf("RO"), "bg" to listOf("BG"), "sr" to listOf("RS"), "hr" to listOf("HR"), "sl" to listOf("SI"), "el" to listOf("GR"),
        "fr" to listOf("FR", "BE", "CA", "CH"), "de" to listOf("DE", "AT", "CH"), "it" to listOf("IT"), "es" to listOf("ES", "MX", "AR", "CO", "CL", "PE", "UY"),
        "pt" to listOf("BR", "PT"), "nl" to listOf("NL", "BE"), "da" to listOf("DK"), "sv" to listOf("SE"), "no" to listOf("NO"), "nb" to listOf("NO"),
        "fi" to listOf("FI"), "is" to listOf("IS"), "et" to listOf("EE"), "lv" to listOf("LV"), "lt" to listOf("LT"),
        "fa" to listOf("IR"), "he" to listOf("IL"), "ar" to listOf("EG", "LB", "SA", "AE", "JO", "MA", "TN", "QA", "SY", "PS"),
        "th" to listOf("TH"), "id" to listOf("ID"), "tl" to listOf("PH"), "vi" to listOf("VN"),
        "en" to listOf("US", "GB", "IE", "CA", "AU", "NZ"),
    )

    private fun cacheFile(ctx: Context) = File(ctx.filesDir, "languages.json")

    private fun loadCache(ctx: Context): MutableMap<String, List<String>> {
        val cache = ConcurrentHashMap<String, List<String>>()
        runCatching {
            val o = JSONObject(cacheFile(ctx).readText())
            o.keys().forEach { k -> cache[k] = o.getString(k).split(" ").filter { it.isNotEmpty() } }
        }
        return cache
    }

    /** IMDb ids of [titles] that are not in the cache yet. */
    fun missing(ctx: Context, titles: Collection<Title>): List<String> {
        val cache = loadCache(ctx)
        return titles.mapNotNull { it.imdbId }.distinct().filter { !cache.containsKey(it) }
    }

    /**
     * Looks up [ids] on Wikidata and stores the results in the cache. Blocking; call from a background thread.
     * Gives up after a few minutes; ids that were not reached stay missing and are retried on the next trigger.
     */
    fun lookup(ctx: Context, ids: List<String>, progress: (Int) -> Unit) {
        if (ids.isEmpty()) return
        val cache = loadCache(ctx)
        val chunks = ids.chunked(200)
        val done = java.util.concurrent.atomic.AtomicInteger()
        val deadline = System.currentTimeMillis() + 5 * 60_000L
        val pool = java.util.concurrent.Executors.newFixedThreadPool(4)
        chunks.forEach { chunk ->
            pool.execute {
                if (System.currentTimeMillis() > deadline) return@execute
                val values = chunk.joinToString(" ") { "\"$it\"" }
                val q = "SELECT ?imdb (GROUP_CONCAT(DISTINCT ?l) AS ?langs) WHERE { VALUES ?imdb { $values } " +
                    "?f wdt:P345 ?imdb; wdt:P364 ?lang. ?lang wdt:P218 ?l } GROUP BY ?imdb"
                val text = runCatching { Sync.http("https://query.wikidata.org/sparql?format=json&query=" + URLEncoder.encode(q, "UTF-8"), null) }
                    .onFailure { Log.w(TAG, "wikidata", it) }.getOrNull()
                if (text != null) {
                    val b = runCatching { JSONObject(text).getJSONObject("results").getJSONArray("bindings") }.getOrNull()
                    val found = HashSet<String>()
                    if (b != null) for (k in 0 until b.length()) {
                        val o = b.getJSONObject(k)
                        val id = o.getJSONObject("imdb").getString("value")
                        cache[id] = o.getJSONObject("langs").getString("value").split(" ").map(::normalizeLanguage); found += id
                    }
                    // Titles Wikidata does not know are remembered as unknown, so they are not queried again
                    if (b != null) chunk.forEach { if (it !in found) cache[it] = emptyList() }
                }
                progress(done.incrementAndGet() * 100 / chunks.size)
            }
        }
        pool.shutdown()
        pool.awaitTermination(6, java.util.concurrent.TimeUnit.MINUTES)
        runCatching {
            val o = JSONObject(); cache.forEach { (k, v) -> o.put(k, v.joinToString(" ")) }
            cacheFile(ctx).writeText(o.toString())
        }
    }

    /**
     * [titles] with the cached original language set. For co-productions the language is also matched to one of the
     * producing countries to pick the main country. Titles without a cached language are returned unchanged
     * (their language then falls back to the main-country heuristic, see [Title.language]).
     * Every language spoken in a producing country is kept in [Title.langs]: "it en" is both for an Italian-American film,
     * while "hi en" is only Hindi for an Indian one.
     */
    fun apply(ctx: Context, titles: List<Title>): List<Title> {
        if (!cacheFile(ctx).exists()) return titles
        val cache = loadCache(ctx)
        if (cache.isEmpty()) return titles
        return titles.map { t ->
            val ls = t.imdbId?.let { cache[it] }?.takeIf { it.isNotEmpty() } ?: return@map t
            // The main language is one spoken in a producing country, non-English first: "it en" -> Italian for an Italian
            // film, English for an American one
            val ordered = ls.sortedBy { if (it == "en") 1 else 0 }
            fun country(l: String) = LANG_COUNTRIES[l]?.firstOrNull { it in t.countries }
            val spoken = ordered.filter { country(it) != null }.ifEmpty { ordered.take(1) }
            val main = spoken.first()
            t.copy(lang = main, langs = spoken, origin = (if (t.countries.size > 1) country(main) else null) ?: t.origin)
        }
    }
}
