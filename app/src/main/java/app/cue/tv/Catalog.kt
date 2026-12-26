package app.cue.tv

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.widget.Toast
import org.json.JSONObject
import java.util.Locale

data class Row(val title: String, val items: List<Title>)

enum class Kind(val label: String) { ALL("All"), MOVIE("Movies"), SHOW("Series") }

/**
 * Default ordering: Rotten Tomatoes first. Well-known titles (IMDb votes >= 2000) that have an RT score
 * come first, sorted by score; titles without RT or with few votes follow, sorted by IMDb.
 */
val rtOrder: Comparator<Title> = compareByDescending<Title> { it.rt != null && (it.imdbVotes ?: 0) >= 2000 }
    .thenByDescending { it.rt ?: -1 }
    .thenByDescending { it.imdb ?: 0.0 }
    .thenBy { it.popularity }

enum class Sort(val label: String) {
    RT("Rotten Tomatoes"), POPULAR("Popular"), IMDB("IMDb rating"), ADDED("Recently added"), YEAR("Newest")
}

data class Filters(
    val platform: Provider? = null,
    val kind: Kind = Kind.ALL,
    val genre: String? = null,
    val minYear: Int? = null,
    val maxYear: Int? = null,
    val minImdb: Double? = null,
    val minRt: Int? = null,
    val maxRuntime: Int? = null,
    val minRuntime: Int? = null,
    val country: String? = null,
    /** Total runtime of a whole series in minutes; when given, only series match */
    val minTotal: Int? = null,
    val maxTotal: Int? = null,
    val sort: Sort = Sort.RT,
)

/** What a catalog file was built for; compared with the current settings to decide whether a refresh is needed. */
data class Built(val country: String?, val lang: String?, val providers: Set<String>)

/**
 * The catalog as the user sees it. [raw] is everything stored in the catalog file; [titles] is [raw] with the runtime
 * [Settings] applied (enabled services, hidden genres and countries, original-language filter, YouTube series). A new instance is
 * created whenever those settings change, see [rebuild].
 */
class Catalog(val raw: List<Title>, val updated: Long, val yt: Map<String, YtShow> = emptyMap(), val version: Int = 1, val built: Built? = null) {
    private val cfg = Settings.snapshot()

    val titles: List<Title> = raw.mapNotNull { visible(it) }
    /**
     * The titles For You, Series, Films, Tonight and "More like this" pick from: [titles] that reach the minimum IMDb
     * rating and the minimum Rotten Tomatoes score. Explore, Search and the personal lists (My list, Continue watching,
     * watched) use all of [titles]. A title without a score does not reach that score's minimum; the curated YouTube series
     * are the user's own picks and always do.
     */
    val suggested: List<Title> =
        if (cfg.minImdb <= 0.0 && cfg.minRt <= 0) titles
        else titles.filter { ((it.imdb ?: 0.0) >= cfg.minImdb && (it.rt ?: 0) >= cfg.minRt) || Providers.YOUTUBE in it.platforms }
    val byId: Map<String, Title> by lazy { titles.associateBy { it.id } }
    private val trLocale = Region.locale

    private fun visible(t: Title): Title? {
        val offers = t.offers.filter { it.platform.code in cfg.providers || (it.platform == Providers.YOUTUBE && cfg.youtube) }
        if (offers.isEmpty()) return null
        if (t.genres.any { it in cfg.hiddenGenres }) return null
        // A co-production stays as long as one of its countries is not hidden
        if (t.countries.isNotEmpty() && t.countries.all { it in cfg.hiddenCountries }) return null
        // Titles whose language is unknown are never dropped by the language filter
        val langs = t.languages
        // A title with several languages stays as long as one of them is allowed
        if (langs.isNotEmpty()) when (cfg.langMode) {
            LangMode.ONLY -> if (langs.none { it in cfg.langs }) return null
            LangMode.HIDE -> if (langs.all { it in cfg.langs }) return null
            LangMode.OFF -> {}
        }
        return if (offers.size == t.offers.size) t else t.copy(offers = offers)
    }

    /** The same data with the current settings applied. */
    fun rebuild() = Catalog(raw, updated, yt, version, built)

    /** The same catalog with replaced titles (for example after original languages were looked up). */
    fun withRaw(newRaw: List<Title>) = Catalog(newRaw, updated, yt, version, built)

    /** True when the catalog file was built for another country, metadata language or service set than the current settings. */
    fun needsSync(): Boolean {
        val b = built ?: return true
        return version < Sync.DATA_VERSION || b.country != Region.country || b.lang != Settings.metaLanguage ||
            !b.providers.containsAll(Settings.enabledCodes() - Providers.YOUTUBE.code)
    }

    /** Taste-based: genres hidden from browse rows (still visible if picked explicitly in Explore). */
    @Volatile var blockedGenres: Set<String> = emptySet()
    /** Genre rows ordered by taste; null means ordered by frequency in the catalog. */
    @Volatile var preferredGenres: List<String>? = null
    fun isBlocked(t: Title) = t.genres.any { it in blockedGenres }

    val genres: List<String> by lazy {
        titles.flatMap { it.genres }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
    }
    val countries: List<String> by lazy {
        titles.flatMap { it.countries }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(30).map { it.key }
    }
    /** Services that have at least one title, in registry order. */
    val providers: List<Provider> by lazy {
        val order = Providers.all
        titles.flatMap { it.platforms }.distinct().sortedBy { order.indexOf(it) }
    }

    // Unfiltered lists for the settings pickers (a hidden genre must stay selectable so it can be shown again)
    private fun <T> ranked(items: Sequence<T>) = items.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
    val allGenres: List<String> by lazy { ranked(raw.asSequence().flatMap { it.genres }) }
    val allCountries: List<String> by lazy { ranked(raw.asSequence().flatMap { it.countries }) }
    val allLanguages: List<String> by lazy { ranked(raw.asSequence().flatMap { it.languages }) }

    fun apply(f: Filters, from: List<Title> = titles): List<Title> {
        val seq = from.asSequence().filter { t ->
            (f.platform == null || t.platforms.contains(f.platform)) &&
                (f.genre in blockedGenres || !isBlocked(t)) &&
                (f.kind == Kind.ALL || (f.kind == Kind.SHOW) == t.isShow) &&
                (f.genre == null || t.genres.contains(f.genre)) &&
                (f.minYear == null || (t.year ?: 0) >= f.minYear) &&
                (f.maxYear == null || (t.year ?: 9999) <= f.maxYear) &&
                (f.minImdb == null || (t.imdb ?: 0.0) >= f.minImdb) &&
                (f.minRt == null || (t.rt ?: -1) >= f.minRt) &&
                (f.maxRuntime == null || (t.runtime != null && t.runtime <= f.maxRuntime)) &&
                (f.minRuntime == null || (t.runtime != null && t.runtime >= f.minRuntime)) &&
                (f.country == null || t.countries.contains(f.country)) &&
                (f.minTotal == null && f.maxTotal == null || (t.totalMinutes ?: -1) in (f.minTotal ?: 0)..(f.maxTotal ?: Int.MAX_VALUE))
        }
        return when (f.sort) {
            Sort.POPULAR -> seq.sortedBy { it.popularity }
            Sort.IMDB -> seq.filter { (it.imdbVotes ?: 0) >= 1000 }.sortedByDescending { it.imdb ?: 0.0 }
            Sort.RT -> seq.sortedWith(rtOrder)
            Sort.ADDED -> seq.sortedByDescending { it.lastAdded ?: "" }
            Sort.YEAR -> seq.sortedByDescending { it.year ?: 0 }
        }.toList()
    }

    private val searchIndex: List<Pair<Title, String>> by lazy {
        titles.map { t ->
            t to (listOf(t.title, t.originalTitle ?: "") + t.cast + t.directors).joinToString("\u0001").lowercase(trLocale)
        }
    }

    fun search(q: String): List<Title> {
        val n = q.trim().lowercase(trLocale)
        if (n.length < 2) return emptyList()
        return searchIndex.asSequence().filter { it.second.contains(n) }.map { it.first }
            .sortedWith(compareByDescending<Title> { it.title.lowercase(trLocale).contains(n) }.then(rtOrder)).take(200).toList()
    }

    private val rowCache = java.util.concurrent.ConcurrentHashMap<Kind, List<Row>>()
    val homeRows: List<Row> get() = homeRows(Kind.ALL)
    fun homeRows(kind: Kind): List<Row> = rowCache.getOrPut(kind) { buildHomeRows(kind) }

    private fun buildHomeRows(kind: Kind): List<Row> {
        val rows = ArrayList<Row>()
        val pool = suggested.filter { !isBlocked(it) && (kind == Kind.ALL || (kind == Kind.SHOW) == it.isShow) }
        fun top(list: List<Title>, minImdb: Double, minVotes: Int) =
            list.filter { (it.imdb ?: 0.0) >= minImdb && (it.imdbVotes ?: 0) >= minVotes }.sortedWith(rtOrder).take(40)
        rows += Row("Recently added", apply(Filters(kind = kind, sort = Sort.ADDED), suggested).take(40))
        if (kind == Kind.ALL) rows += Row("Critics' favourites", pool.filter { (it.rt ?: 0) >= 90 && (it.imdbVotes ?: 0) >= 20000 }.sortedWith(rtOrder).take(40))
        when (kind) {
            Kind.ALL -> {
                rows += Row("Top-rated series", top(pool.filter { it.isShow }, 8.0, 10000))
                rows += Row("Top-rated films", top(pool.filter { !it.isShow }, 7.5, 20000))
                providers.forEach { p ->
                    rows += Row("${p.label} · series", apply(Filters(platform = p, kind = Kind.SHOW), suggested).take(40))
                    rows += Row("${p.label} · films", apply(Filters(platform = p, kind = Kind.MOVIE), suggested).take(40))
                }
            }
            // Series / Films stay minimal: platform and genre rows exist as filters in Explore
            Kind.SHOW -> rows += Row("Top-rated", top(pool, 8.0, 10000))
            Kind.MOVIE -> rows += Row("Top-rated", top(pool, 7.5, 20000))
        }
        if (kind == Kind.ALL) (preferredGenres ?: genres.filter { it !in blockedGenres }.take(10))
            .forEach { g -> rows += Row(g, apply(Filters(kind = kind, genre = g), suggested).take(40)) }
        return rows.filter { it.items.isNotEmpty() }
    }

    companion object {
        fun load(ctx: Context): Catalog? {
            val f = Sync.catalogFile(ctx)
            if (!f.exists()) return null
            return runCatching {
                android.util.JsonReader(f.bufferedReader(Charsets.UTF_8, 64 * 1024)).use { r ->
                    var updated = 0L; var version = 1
                    var bCountry: String? = null; var bLang: String? = null; var bProviders = emptySet<String>()
                    val list = ArrayList<Title>(12000)
                    r.beginObject()
                    while (r.hasNext()) {
                        when (r.nextName()) {
                            "updated" -> updated = r.nextLong(); "v" -> version = r.nextInt()
                            "country" -> bCountry = r.nextString(); "lang" -> bLang = r.nextString(); "pv" -> bProviders = r.strings().toSet()
                            "titles" -> { r.beginArray(); while (r.hasNext()) list += readTitle(r); r.endArray() }
                            else -> r.skipValue()
                        }
                    }
                    r.endObject()
                    val (ytTitles, ytShows) = YtSync.load(ctx)
                    // Original languages looked up on demand are stored apart from the catalog and applied here
                    Catalog(ytTitles + Languages.apply(ctx, list), updated, ytShows, version, Built(bCountry, bLang, bProviders))
                }
            }.onFailure { Log.w("Cue", "load", it) }.getOrNull()
        }

        private fun android.util.JsonReader.strings(): List<String> {
            val out = ArrayList<String>(4); beginArray(); while (hasNext()) out += nextString(); endArray(); return out
        }

        private fun readTitle(r: android.util.JsonReader): Title {
            var id = ""; var s = false; var t = ""; var ot: String? = null; var y: Int? = null; var rt: Int? = null
            var d: String? = null; var p: String? = null; var b: String? = null; var a: String? = null
            var c = emptyList<String>(); var g = emptyList<String>(); var cast = emptyList<String>(); var dir = emptyList<String>()
            var i: Double? = null; var iv: Int? = null; var tom: Int? = null; var se: Int? = null; var pop = Int.MAX_VALUE; var ep: Int? = null; var im: String? = null; var mc: String? = null; var ol: String? = null
            val offers = ArrayList<Offer>(2)
            r.beginObject()
            while (r.hasNext()) {
                when (r.nextName()) {
                    "id" -> id = r.nextString(); "s" -> s = r.nextBoolean(); "t" -> t = r.nextString()
                    "ot" -> ot = r.nextString(); "y" -> y = r.nextInt(); "r" -> rt = r.nextInt()
                    "d" -> d = r.nextString(); "p" -> p = r.nextString(); "b" -> b = r.nextString(); "a" -> a = r.nextString()
                    "c" -> c = r.strings(); "g" -> g = r.strings(); "cast" -> cast = r.strings(); "dir" -> dir = r.strings()
                    "i" -> i = r.nextDouble(); "iv" -> iv = r.nextInt(); "rt" -> tom = r.nextInt(); "se" -> se = r.nextInt()
                    "pop" -> pop = r.nextInt(); "ep" -> ep = r.nextInt(); "im" -> im = r.nextString(); "mc" -> mc = r.nextString(); "ol" -> ol = r.nextString()
                    "o" -> {
                        r.beginArray()
                        while (r.hasNext()) {
                            var pl: Provider? = null; var w: String? = null; var dl: String? = null; var ad: String? = null
                            r.beginObject()
                            while (r.hasNext()) when (r.nextName()) {
                                "pl" -> pl = Providers.of(r.nextString()); "w" -> w = r.nextString()
                                "dl" -> dl = r.nextString(); "ad" -> ad = r.nextString(); else -> r.skipValue()
                            }
                            r.endObject()
                            if (pl != null) offers += Offer(pl, w, dl, ad)
                        }
                        r.endArray()
                    }
                    else -> r.skipValue()
                }
            }
            r.endObject()
            return Title(id, s, t, ot, y, rt, d, p, b, a, c, g, cast, dir, i, iv, tom, se, pop, offers, ep, im, mc, ol)
        }
    }
}

/** Opens a title in the matching streaming app; falls back to opening the app itself. */
object Launcher {
    private val YT_PKG = checkNotNull(Providers.YOUTUBE.androidPkg)
    private val NETFLIX_HOST = Regex("""(.+\.)?netflix\.com""")
    /** app.primevideo.com, or watch.amazon.com, .co.uk, .de... depending on the country */
    private val PRIME_HOST = Regex("""(.+\.)?primevideo\.com|watch\.amazon\.(com|[a-z]{2}|com?\.[a-z]{2})""")

    /** Trailer: searches the YouTube app for "<title> <year> official trailer". */
    fun trailer(ctx: Context, t: Title) {
        val q = listOfNotNull(t.originalTitle ?: t.title, t.year?.toString(), if (t.isShow) "official series trailer" else "official trailer").joinToString(" ")
        val tries = listOf(
            Intent(Intent.ACTION_SEARCH).setPackage("com.google.android.youtube.tv").putExtra("query", q),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(q))),
        )
        for (i in tries) {
            try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return } catch (_: Exception) {}
        }
    }

    /** YouTube series: opens episode n inside its playlist (the next episode follows automatically). */
    fun youtubeEpisode(ctx: Context, show: YtShow, n: Int) {
        val v = show.video(n) ?: return
        val url = "https://www.youtube.com/watch?v=$v&list=${show.playlist}"
        val tries = listOf(view(url, YT_PKG), Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        for (i in tries) { try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return } catch (_: Exception) {} }
    }

    fun youtubeVideo(ctx: Context, vid: String) {
        try { ctx.startActivity(view("https://www.youtube.com/watch?v=$vid", YT_PKG).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
    }

    fun open(ctx: Context, t: Title, offer: Offer) {
        val p = offer.platform
        val pkg = installedPkg(ctx, p)
        val launcher = pkg?.let { ctx.packageManager.getLeanbackLaunchIntentForPackage(it) }
        val tries = buildList {
            when (p.code) {
                Providers.NETFLIX.code -> {
                    val id = offer.webUrl?.substringAfter("/title/", "")?.takeWhile { it.isDigit() }
                    if (!id.isNullOrEmpty() && pkg != null) add(
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://www.netflix.com/title/$id"))
                            .setClassName(pkg, "com.netflix.ninja.MainActivity")
                            .putExtra("source", "30")
                            .addFlags(0x10800000)
                    )
                    if (pkg != null) offer.deeplink?.let { parseOwn(it, pkg, NETFLIX_HOST)?.let(::add) }
                }
                Providers.PRIME.code -> if (pkg != null) {
                    // watch?gti= starts playback directly; detail?gti= opens the title page
                    val link = offer.deeplink?.let { parseOwn(it, pkg, PRIME_HOST) }
                    val gti = link?.data?.getQueryParameter("gti")
                    if (!gti.isNullOrEmpty()) add(view("https://app.primevideo.com/detail?gti=${Uri.encode(gti)}", pkg))
                    link?.let(::add)
                }
                Providers.HBO.code -> offer.webUrl?.let { w ->
                    val path = w.substringAfter("hbomax.com", "").replace(Regex("^/[a-z]{2}/[a-z]{2}"), "")
                    if (path.isNotEmpty() && pkg != null) add(view("https://play.hbomax.com$path", pkg))
                }
                Providers.APPLE.code, Providers.YOUTUBE.code -> offer.webUrl?.let { if (pkg != null) add(view(it, pkg)) }
                else -> {
                    // Generic path: JustWatch's Android TV deep link, then the web link (in the app when its package
                    // is known), then the app's launcher. Any other handler only gets the web link when the app is not
                    // installed: a TV without a browser accepts it just to say that no app can open it
                    offer.deeplink?.let { parseSuitable(appLink(p, it))?.let(::add) }
                    offer.webUrl?.let { appLink(p, it) }?.let { w ->
                        if (pkg != null) add(view(w, pkg))
                        if (launcher == null) add(Intent(Intent.ACTION_VIEW, Uri.parse(w)))
                    }
                }
            }
            launcher?.let(::add)
        }
        for (i in tries) {
            try {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(i); return
            } catch (e: ActivityNotFoundException) {
                Log.w("Cue", "open failed $i", e)
            } catch (e: SecurityException) {
                Log.w("Cue", "open failed $i", e)
            }
        }
        Toast.makeText(ctx, "Couldn't open ${p.label}", Toast.LENGTH_LONG).show()
    }

    /** The installed regional build of the app of [p], or its main package id when none is installed. */
    private fun installedPkg(ctx: Context, p: Provider): String? =
        (listOfNotNull(p.androidPkg) + p.altPkgs)
            .firstOrNull { ctx.packageManager.getLeanbackLaunchIntentForPackage(it) != null } ?: p.androidPkg

    /**
     * [link] with the host the app of [p] accepts. For Canada, JustWatch lists Paramount+ titles under www.cbs.com, but
     * the app only opens www.paramountplus.com, which JustWatch uses with the same paths in the other countries.
     */
    private fun appLink(p: Provider, link: String): String =
        if (p.code == Providers.PARAMOUNT.code) link.replaceFirst("://www.cbs.com/", "://www.paramountplus.com/") else link

    /**
     * A JustWatch deep link that is safe to launch: it must parse as a VIEW intent and must not carry an explicit
     * component or selector (the data comes from a remote service).
     */
    private fun parseSuitable(dl: String): Intent? {
        val i = parse(dl) ?: return null
        val action = i.action
        if ((action != null && action != Intent.ACTION_VIEW) || i.data == null || i.component != null || i.selector != null) return null
        return i
    }

    /**
     * A deep link that also has to be an https link to one of the service's own [hosts], and that can only be opened by
     * the service's app [pkg]: a link naming another app is dropped.
     */
    private fun parseOwn(dl: String, pkg: String, hosts: Regex): Intent? {
        val i = parseSuitable(dl) ?: return null
        if (i.scheme != "https" || i.data?.host?.matches(hosts) != true || (i.`package` != null && i.`package` != pkg)) return null
        return i.setPackage(pkg)
    }

    private fun view(url: String, pkg: String) = Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(pkg)
    private fun parse(dl: String): Intent? = runCatching { Intent.parseUri(dl, Intent.URI_INTENT_SCHEME) }.getOrNull()
}
