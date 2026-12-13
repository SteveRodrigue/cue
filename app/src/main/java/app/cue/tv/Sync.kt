package app.cue.tv

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Calendar
import java.util.Locale

/**
 * Catalog sources (all for the country and services configured in [Settings]):
 *  - Subscription services: JustWatch, paged per enabled provider
 *  - Apple TV+: Apple's own web API (tv.apple.com, per-country storefront) when the storefront is known, else JustWatch;
 *    ratings/genres are matched from JustWatch
 */
object Sync {
    private const val TAG = "Cue"
    private const val JW = "https://apis.justwatch.com/graphql"
    private const val UA = "Mozilla/5.0 (Linux; Android 11) Cue/1.0 (+https://github.com/amercans/cue)"
    private fun appleQuery(storefront: String) =
        "caller=web&locale=en-GB&pfm=web&sf=$storefront&utscf=OjAAAAEAAAAAAAQAEAAAACMAKwAsAC0AOAA~" +
            "&utsk=6e3013c6d6fae3c2::::::235656c069bb0efb&v=102"

    /** Metadata (title, description) uses the configured language; genres stay English because the app's logic relies on those names. */
    private fun contentFields(country: String, lang: String) = """
        content(country:$country,language:"$lang"){
          title originalTitle originalReleaseYear runtime shortDescription posterUrl ageCertification
          productionCountries genres{translation(language:"en")} credits{role name}
          scoring{imdbScore imdbVotes tomatoMeter} backdrops{backdropUrl} externalIds{imdbId}
        }"""

    private fun listQuery(country: String, lang: String) = """
        query(${'$'}f:TitleFilter,${'$'}after:String){
          popularTitles(country:$country,first:100,after:${'$'}after,filter:${'$'}f,sortBy:POPULAR){
            pageInfo{endCursor hasNextPage}
            edges{node{id objectType ... on Show{totalSeasonCount seasons{totalEpisodeCount}}
              ${contentFields(country, lang)}
              offers(country:$country,platform:WEB){monetizationType elementCount dateCreated availableTo package{shortName} standardWebURL deeplinkURL(platform:ANDROID_TV)}
            }}
          }
        }""".trimIndent()

    private fun searchQuery(country: String, lang: String) = """
        query(${'$'}f:TitleFilter){
          popularTitles(country:$country,first:5,filter:${'$'}f){
            edges{node{id objectType ... on Show{totalSeasonCount seasons{totalEpisodeCount}} ${contentFields(country, lang)} }}
          }
        }""".trimIndent()

    /** Bumped when the catalog format changes; an old-format catalog is re-fetched at launch. */
    const val DATA_VERSION = 3

    fun catalogFile(ctx: Context) = File(ctx.filesDir, "catalog.json")

    private val pkgCache = java.util.concurrent.ConcurrentHashMap<String, Set<String>>()

    /**
     * JustWatch short names of the subscription (FLATRATE) packages that exist in [country], or null if the lookup fails.
     * Needed because JustWatch silently ignores unknown package names in a filter, which would return the whole catalog.
     */
    private fun availablePackages(country: String): Set<String>? {
        pkgCache[country]?.let { return it }
        return runCatching {
            val a = jw("{packages(country:$country,platform:WEB){shortName monetizationTypes}}", JSONObject()).getJSONArray("packages")
            (0 until a.length()).map { a.getJSONObject(it) }
                .filter { p -> p.getJSONArray("monetizationTypes").let { m -> (0 until m.length()).any { m.getString(it) == "FLATRATE" } } }
                .map { it.getString("shortName") }.toSet()
        }.onFailure { Log.w(TAG, "packages $country", it) }.getOrNull()?.also { pkgCache[country] = it }
    }

    /** The JustWatch short names to query for [p] in [country]: its codes that JustWatch really lists there. */
    private fun jwCodes(p: Provider, country: String): List<String> {
        val available = availablePackages(country) ?: return p.jwCodes
        return p.jwCodes.filter { it in available }
    }

    /** Providers (without YouTube) enabled for the current country. */
    private fun enabledProviders(): List<Provider> =
        Settings.enabledCodes().mapNotNull { Providers.of(it) }.filter { it != Providers.YOUTUBE }.distinct()
            .sortedBy { Providers.all.indexOf(it) }

    /** Changes when country or services change; keys cached similarity lists. */
    fun similarTag(): String = Region.country + ":" + Settings.enabledCodes().sorted().joinToString(",").hashCode()

    /** Fetches the whole catalog and writes it to disk. progress(0..100, message) */
    fun run(ctx: Context, progress: (Int, String) -> Unit = { _, _ -> }): Int {
        // Settings can change while a sync runs: everything below uses one snapshot
        val country = Region.country
        val lang = Settings.metaLanguage
        val storefront = Region.appleStorefront
        val enabled = enabledProviders()
        val appleViaApi = Providers.APPLE in enabled && storefront != null
        val allowed = enabled.toSet()
        val listQ = listQuery(country, lang)
        val byId = LinkedHashMap<String, Title>()
        var pop = 0
        val jwProviders = enabled.filter { !(it == Providers.APPLE && appleViaApi) }
        // JustWatch returns at most 2000 titles per list: first the 2000 most popular (for ordering),
        // then, only for providers that hit that cap, the gaps are filled with movie/show x release-year buckets.
        val years = listOf(0 to 1999, 2000 to 2009, 2010 to 2014, 2015 to 2017, 2018 to 2019, 2020 to 2021, 2022 to 2023, 2024 to 2100)
        fun merge(t: Title) {
            val prev = byId[t.id]
            byId[t.id] = if (prev == null) t else prev.copy(
                offers = (prev.offers + t.offers).distinctBy { it.platform },
                popularity = minOf(prev.popularity, t.popularity),
            )
        }
        /** Returns the number of titles the list returned. */
        fun fetchAll(filter: JSONObject, maxPages: Int, popOf: (Title) -> Int, onPage: () -> Unit): Int {
            var after: String? = null
            var page = 0
            var n = 0
            do {
                val vars = JSONObject().put("f", filter)
                if (after != null) vars.put("after", after)
                val data = jw(listQ, vars).getJSONObject("popularTitles")
                val edges = data.getJSONArray("edges")
                n += edges.length()
                for (i in 0 until edges.length()) {
                    val t = parseNode(edges.getJSONObject(i).getJSONObject("node"), 0, allowed, appleViaApi) ?: continue
                    merge(t.copy(popularity = popOf(t)))
                }
                val pi2 = data.getJSONObject("pageInfo")
                after = if (pi2.getBoolean("hasNextPage")) pi2.getString("endCursor") else null
                page++; onPage()
            } while (after != null && page < maxPages)
            return n
        }
        val span = 82 / maxOf(1, jwProviders.size)
        jwProviders.forEachIndexed { pi, pl ->
            val codes = jwCodes(pl, country)
            if (codes.isEmpty()) { Log.i(TAG, "${pl.label} is not listed by JustWatch for $country; skipping"); return@forEachIndexed }
            var pages = 0
            val tick = { pages++; progress(pi * span + minOf(span - 1, pages / 4), "${pl.label} · ${byId.size} titles") }
            fun base() = JSONObject().put("packages", JSONArray(codes)).put("monetizationTypes", JSONArray(listOf("FLATRATE")))
            // JustWatch stops a list at ~2000 entries without always reporting a next page, so a full list means "cut off".
            val first = runCatching { fetchAll(base(), 20, { pop++ }, tick) }.onFailure { Log.w(TAG, "list ${pl.code}", it) }.getOrDefault(0)
            if (first >= 1900) for (type in listOf("MOVIE", "SHOW")) for ((a, b) in years) {
                val f = base().put("objectTypes", JSONArray(listOf(type))).put("releaseYear", JSONObject().put("min", a).put("max", b))
                runCatching {
                    fetchAll(f, 20, { t -> 10_000 + (1_000_000 - minOf(t.imdbVotes ?: 0, 999_999)) / 100 }, tick)
                }.onFailure { Log.w(TAG, "bucket ${pl.code} $type $a-$b", it) }
            }
        }

        if (appleViaApi) {
            progress(85, "Apple TV+")
            runCatching { addApple(byId, pop, country, lang, storefront!!, allowed) { p -> progress(85 + p * 14 / 100, "Apple TV+ · matching ratings") } }
                .onFailure { Log.w(TAG, "apple", it) }
        } else if (Providers.APPLE in enabled) {
            Log.i(TAG, "No Apple TV+ storefront known for $country; using JustWatch for Apple TV+")
        }

        progress(98, "Countries of origin and languages")
        runCatching { fixOrigins(ctx, byId) { p -> progress(98, "Countries of origin and languages · $p%") } }.onFailure { Log.w(TAG, "origin", it) }

        progress(99, "Building recommendations")
        runCatching { buildSimilar(ctx, country, lang, enabled) }.onFailure { Log.w(TAG, "similar", it) }

        val arr = JSONArray()
        byId.values.forEach { arr.put(it.toJson()) }
        val out = JSONObject().put("v", DATA_VERSION).put("updated", System.currentTimeMillis())
            .put("country", country).put("lang", lang).put("pv", JSONArray(enabled.map { it.code }))
            .put("titles", arr)
        val tmp = File(ctx.filesDir, "catalog.tmp")
        tmp.writeText(out.toString())
        tmp.renameTo(catalogFile(ctx))
        progress(100, "Ready · ${byId.size} titles")
        return byId.size
    }

    private fun parseNode(node: JSONObject, pop: Int, allowed: Set<Provider>, skipApple: Boolean, keepAllOffers: Boolean = false): Title? {
        val c = node.optJSONObject("content") ?: return null
        val offersArr = node.optJSONArray("offers") ?: JSONArray()
        val offers = ArrayList<Offer>()
        var regionSeasons = 0 // seasons available on subscriptions in the configured country (not the global total)
        val today = java.time.LocalDate.now().toString()
        for (i in 0 until offersArr.length()) {
            val o = offersArr.getJSONObject(i)
            if (o.optString("monetizationType") != "FLATRATE") continue
            val pl = Providers.of(o.getJSONObject("package").getString("shortName")) ?: continue
            // Offers of services that are not enabled are ignored; Apple TV+ comes from Apple's own API when that is used
            if (pl !in allowed || (pl == Providers.APPLE && skipApple)) continue
            // Expired offers (no longer on the platform) are ignored
            if ((o.strOrNull("availableTo") ?: "9999") < today) continue
            regionSeasons = maxOf(regionSeasons, o.optInt("elementCount", 0))
            offers += Offer(pl, o.strOrNull("standardWebURL"), o.strOrNull("deeplinkURL"), o.strOrNull("dateCreated"))
        }
        val uniqueOffers = offers.groupBy { it.platform }.map { (_, l) -> l.minByOrNull { it.added ?: "9" }!! }
        if (uniqueOffers.isEmpty() && !keepAllOffers) return null
        val credits = c.optJSONArray("credits") ?: JSONArray()
        val cast = ArrayList<String>(); val dirs = ArrayList<String>()
        for (i in 0 until credits.length()) {
            val cr = credits.getJSONObject(i)
            when (cr.optString("role")) {
                "ACTOR" -> if (cast.size < 8) cast += cr.getString("name")
                "DIRECTOR" -> if (dirs.size < 3) dirs += cr.getString("name")
            }
        }
        val genres = c.optJSONArray("genres")?.let { g -> (0 until g.length()).mapNotNull { g.getJSONObject(it).strOrNull("translation") } } ?: emptyList()
        val countries = c.optJSONArray("productionCountries")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
        val sc = c.optJSONObject("scoring")
        return Title(
            id = node.getString("id"),
            isShow = node.optString("objectType") == "SHOW",
            title = c.optString("title"),
            originalTitle = c.strOrNull("originalTitle"),
            year = c.intOrNull("originalReleaseYear"),
            runtime = c.intOrNull("runtime")?.takeIf { it > 0 },
            description = c.strOrNull("shortDescription"),
            backdrop = c.optJSONArray("backdrops")?.optJSONObject(0)?.strOrNull("backdropUrl")?.let { "https://images.justwatch.com" + it.replace("{profile}", "s1440").replace("{format}", "webp") },
            poster = c.strOrNull("posterUrl")?.let { "https://images.justwatch.com" + it.replace("{profile}", "s276").replace("{format}", "webp") },
            age = c.strOrNull("ageCertification"),
            countries = countries, genres = genres, cast = cast, directors = dirs,
            imdb = sc?.doubleOrNull("imdbScore"), imdbVotes = sc?.intOrNull("imdbVotes"), rt = sc?.intOrNull("tomatoMeter"),
            seasons = if (node.optString("objectType") == "SHOW") regionSeasons.takeIf { it > 0 } ?: node.intOrNull("totalSeasonCount") else null,
            popularity = pop, offers = uniqueOffers,
            episodes = if (node.optString("objectType") == "SHOW") episodesIn(node, regionSeasons) else null,
            imdbId = c.optJSONObject("externalIds")?.strOrNull("imdbId"),
        )
    }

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

    /**
     * Resolves the original language of titles from Wikidata (P364, matched by IMDb id), since JustWatch has no such field.
     * For co-productions the language is also matched to one of the producing countries to pick the main country.
     */
    private fun fixOrigins(ctx: Context, byId: LinkedHashMap<String, Title>, progress: (Int) -> Unit) {
        // Languages are cached by IMDb id, so later syncs only look up titles that are new to the catalog.
        val cacheFile = File(ctx.filesDir, "languages.json")
        val cache = java.util.concurrent.ConcurrentHashMap<String, List<String>>()
        runCatching {
            val o = JSONObject(cacheFile.readText())
            o.keys().forEach { k -> cache[k] = o.getString(k).split(" ").filter { it.isNotEmpty() } }
        }
        val missing = byId.values.mapNotNull { it.imdbId }.distinct().filter { !cache.containsKey(it) }
        val chunks = missing.chunked(200)
        val done = java.util.concurrent.atomic.AtomicInteger()
        val deadline = System.currentTimeMillis() + 4 * 60_000L // never let this step block a sync for long
        val pool = java.util.concurrent.Executors.newFixedThreadPool(4)
        chunks.forEach { chunk ->
            pool.execute {
                if (System.currentTimeMillis() > deadline) return@execute
                val values = chunk.joinToString(" ") { "\"$it\"" }
                val q = "SELECT ?imdb (GROUP_CONCAT(DISTINCT ?l) AS ?langs) WHERE { VALUES ?imdb { $values } " +
                    "?f wdt:P345 ?imdb; wdt:P364 ?lang. ?lang wdt:P218 ?l } GROUP BY ?imdb"
                val text = runCatching { http("https://query.wikidata.org/sparql?format=json&query=" + URLEncoder.encode(q, "UTF-8"), null) }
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
        pool.awaitTermination(5, java.util.concurrent.TimeUnit.MINUTES)
        runCatching {
            val o = JSONObject(); cache.forEach { (k, v) -> o.put(k, v.joinToString(" ")) }
            cacheFile.writeText(o.toString())
        }
        byId.values.toList().forEach { t ->
            val ls = t.imdbId?.let { cache[it] }?.takeIf { it.isNotEmpty() } ?: return@forEach
            // Non-English languages first: "it en" -> Italian / Italy
            val ordered = ls.sortedBy { if (it == "en") 1 else 0 }
            val pick = if (t.countries.size > 1) ordered.firstNotNullOfOrNull { l -> LANG_COUNTRIES[l]?.firstOrNull { it in t.countries } } else null
            byId[t.id] = t.copy(lang = ordered.firstOrNull(), origin = pick ?: t.origin)
        }
    }

    private fun episodesIn(node: JSONObject, seasons: Int): Int? {
        val a = node.optJSONArray("seasons") ?: return null
        val n = if (seasons > 0) minOf(seasons, a.length()) else a.length()
        val sum = (0 until n).sumOf { a.optJSONObject(it)?.optInt("totalEpisodeCount", 0) ?: 0 }
        return sum.takeIf { it > 0 }
    }

    /** JustWatch short names of the enabled services that exist in [country]; empty if none (then no similarity lookup is made). */
    private fun similarPackages(country: String, enabled: List<Provider>): List<String> =
        enabled.flatMap { jwCodes(it, country) }.distinct()

    private fun similarQuery(country: String, lang: String, packages: List<String>) = """
        query(${'$'}id:ID!){node(id:${'$'}id){... on MovieOrShow{
          content(country:$country,language:"$lang"){title}
          similarTitlesV2(country:$country,first:20,filter:{packages:[${packages.joinToString(",") { "\"$it\"" }}],monetizationTypes:[FLATRATE]}){edges{node{id}}}
        }}}""".trimIndent()

    /** JustWatch's similar-titles list (catalog ids). */
    fun jwSimilar(id: String): List<String> {
        val country = Region.country
        val packages = similarPackages(country, enabledProviders())
        if (packages.isEmpty()) return emptyList()
        val edges = jw(similarQuery(country, Settings.metaLanguage, packages), JSONObject().put("id", id)).optJSONObject("node")
            ?.optJSONObject("similarTitlesV2")?.optJSONArray("edges") ?: return emptyList()
        return (0 until edges.length()).map { edges.getJSONObject(it).getJSONObject("node").getString("id") }
    }

    /** "Similar" titles of the liked ones -> similar.json (id -> score) */
    fun buildSimilar(ctx: Context, country: String, lang: String, enabled: List<Provider>) {
        val seeds = Taste(ctx).seedIds().entries.sortedByDescending { it.value }.take(60)
        val packages = similarPackages(country, enabled)
        if (seeds.isEmpty() || packages.isEmpty()) return
        val query = similarQuery(country, lang, packages)
        val score = HashMap<String, Double>()
        val bySeed = JSONObject() // For "Because you liked X" rows: seed -> {t: title, ids: [...]}
        seeds.forEach { (id, w) ->
            runCatching {
                val node = jw(query, JSONObject().put("id", id)).optJSONObject("node") ?: return@runCatching
                val edges = node.optJSONObject("similarTitlesV2")?.optJSONArray("edges") ?: return@runCatching
                val ids = JSONArray()
                for (i in 0 until edges.length()) {
                    val sid = edges.getJSONObject(i).getJSONObject("node").getString("id")
                    score[sid] = (score[sid] ?: 0.0) + w * (1.0 - i * 0.03)
                    ids.put(sid)
                }
                node.optJSONObject("content")?.strOrNull("title")?.let { bySeed.put(id, JSONObject().put("t", it).put("w", w).put("ids", ids)) }
            }
            Thread.sleep(100)
        }
        val o = JSONObject(); score.forEach { (k, v) -> o.put(k, v) }
        File(ctx.filesDir, "similar.json").writeText(o.toString())
        File(ctx.filesDir, "similar_by.json").writeText(bySeed.toString())
    }

    // ---------- Apple TV+ ----------
    private fun apple(path: String, storefront: String): JSONObject {
        val u = "https://tv.apple.com/api/uts/v3/$path?${appleQuery(storefront)}"
        return JSONObject(http(u, null)).getJSONObject("data")
    }

    private fun addApple(
        byId: LinkedHashMap<String, Title>, popStart: Int, country: String, lang: String, storefront: String,
        allowed: Set<Provider>, progress: (Int) -> Unit,
    ) {
        val searchQ = searchQuery(country, lang)
        val items = LinkedHashMap<String, JSONObject>()
        fun take(shelves: JSONArray?) {
            if (shelves == null) return
            for (i in 0 until shelves.length()) {
                val its = shelves.getJSONObject(i).optJSONArray("items") ?: continue
                for (k in 0 until its.length()) {
                    val it = its.getJSONObject(k)
                    val type = it.optString("type")
                    if ((type == "Movie" || type == "Show") && it.optBoolean("isAppleOriginal", true)) items.putIfAbsent(it.getString("id"), it)
                }
            }
        }
        val ch = apple("canvases/channels/tvs.sbd.4000", storefront).getJSONObject("canvas").getJSONArray("shelves")
        take(ch)
        val rooms = ch.getJSONObject(ch.length() - 1).optJSONArray("items") ?: JSONArray()
        for (i in 0 until rooms.length()) {
            val id = rooms.getJSONObject(i).optString("id")
            runCatching { take(apple("canvases/rooms/" + URLEncoder.encode(id, "UTF-8"), storefront).optJSONObject("canvas")?.optJSONArray("shelves")) }
        }
        var pop = popStart
        val list = items.values.toList()
        list.forEachIndexed { idx, a ->
            if (idx % 10 == 0) progress(idx * 100 / maxOf(1, list.size))
            val isShow = a.optString("type") == "Show"
            val name = a.optString("title")
            val year = a.optLong("releaseDate", 0L).takeIf { it > 0 }?.let { ms ->
                Calendar.getInstance().apply { timeInMillis = ms }.get(Calendar.YEAR)
            }
            val url = a.strOrNull("url")?.substringBefore("?")
            val offer = Offer(Providers.APPLE, url, null, null)
            // Find the same title on JustWatch (for ratings, genres, poster)
            val match = runCatching {
                val vars = JSONObject().put("f", JSONObject().put("searchQuery", name))
                val edges = jw(searchQ, vars).getJSONObject("popularTitles").getJSONArray("edges")
                (0 until edges.length()).map { edges.getJSONObject(it).getJSONObject("node") }
                    .mapNotNull { parseNode(it, 0, allowed, skipApple = true, keepAllOffers = true) }
                    .firstOrNull { t ->
                        t.isShow == isShow && (norm(t.title) == norm(name) || norm(t.originalTitle ?: "") == norm(name)) &&
                            (year == null || t.year == null || kotlin.math.abs(t.year - year) <= 1)
                    }
            }.getOrNull()
            val existing = match?.let { byId[it.id] }
            if (existing != null) {
                byId[existing.id] = existing.copy(offers = (existing.offers + offer).distinctBy { it.platform })
            } else if (match != null) {
                byId[match.id] = match.copy(offers = listOf(offer), popularity = pop++)
            } else {
                val genres = a.optJSONArray("genres")?.let { g -> (0 until g.length()).map { g.getJSONObject(it).optString("name") } } ?: emptyList()
                val bd = a.optJSONObject("images")?.optJSONObject("shelfImageBackground")?.strOrNull("url")
                    ?.replace("{w}", "1440")?.replace("{h}", "810")?.replace("{f}", "jpg")
                val img = a.optJSONObject("images")?.let { im ->
                    (im.optJSONObject("coverArt") ?: im.optJSONObject("shelfImageBackgroundTall") ?: im.optJSONObject("shelfImageBackground"))
                        ?.strOrNull("url")?.replace("{w}", "330")?.replace("{h}", "495")?.replace("{f}", "jpg")
                }
                byId["apple:" + a.getString("id")] = Title(
                    id = "apple:" + a.getString("id"), isShow = isShow, title = name, originalTitle = null, year = year,
                    runtime = a.optInt("duration", 0).takeIf { it > 0 }?.let { it / 60 },
                    description = a.strOrNull("heroDescription"), poster = img, backdrop = bd,
                    age = a.optJSONObject("rating")?.strOrNull("displayName"), countries = emptyList(), genres = genres,
                    cast = emptyList(), directors = emptyList(), imdb = null, imdbVotes = null, rt = null, seasons = null,
                    popularity = pop++, offers = listOf(offer),
                )
            }
            Thread.sleep(120)
        }
    }

    private fun norm(s: String) = s.lowercase(Region.locale).filter { it.isLetterOrDigit() }

    // ---------- HTTP ----------
    private fun jw(query: String, vars: JSONObject): JSONObject {
        val body = JSONObject().put("query", query).put("variables", vars).toString()
        var last: Exception? = null
        repeat(3) { attempt ->
            try {
                val j = JSONObject(http(JW, body))
                if (j.has("errors") && !j.has("data")) throw RuntimeException(j.getJSONArray("errors").toString().take(300))
                return j.getJSONObject("data")
            } catch (e: Exception) {
                last = e; Thread.sleep(1500L * (attempt + 1))
            }
        }
        throw last!!
    }

    /** IMDb's "More like this" list (IMDb ids). No API key; personal use. */
    fun imdbSimilar(imdbId: String): List<String> {
        val q = JSONObject().put("query", "{title(id:\"$imdbId\"){moreLikeThisTitles(first:30){edges{node{id}}}}}")
        val j = JSONObject(http("https://caching.graphql.imdb.com/", q.toString(), mapOf("x-imdb-client-name" to "imdb-web-next-localized")))
        val edges = j.optJSONObject("data")?.optJSONObject("title")?.optJSONObject("moreLikeThisTitles")?.optJSONArray("edges") ?: return emptyList()
        return (0 until edges.length()).mapNotNull { edges.optJSONObject(it)?.optJSONObject("node")?.optString("id")?.ifEmpty { null } }
    }

    private fun http(url: String, body: String?, headers: Map<String, String> = emptyMap()): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 20000; c.readTimeout = 40000
        c.setRequestProperty("User-Agent", UA)
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        if (body != null) {
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        if (code !in 200..299) throw RuntimeException("HTTP $code: ${text.take(200)}")
        return text
    }

    private fun JSONObject.strOrNull(k: String): String? = if (has(k) && !isNull(k)) optString(k).ifEmpty { null } else null
    private fun JSONObject.intOrNull(k: String): Int? = if (has(k) && !isNull(k)) optInt(k) else null
    private fun JSONObject.doubleOrNull(k: String): Double? = if (has(k) && !isNull(k)) optDouble(k) else null
}
