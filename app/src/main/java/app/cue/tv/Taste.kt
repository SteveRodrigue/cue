package app.cue.tv

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.util.Locale
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Taste model:
 *  - optional taste.json (bundled in assets or pushed to the device): watched titles, genre/country weights, seed ratings
 *  - in-app ratings (thumbs down -1, thumbs up 1, double thumbs up 2): SharedPreferences, take effect immediately
 */
enum class Mode(val label: String, val hint: String) {
    SAME("Spot on", "What fits your history best"),
    NEAR("Nearby", "Loved by people who love what you love"),
    FAR("Far out", "Not your usual, but outstanding"),
}

class Taste(private val ctx: Context) {
    private val prefs = ctx.getSharedPreferences("ratings", Context.MODE_PRIVATE)
    private val tr: Locale get() = Region.locale

    private var watched: Set<String> = emptySet()
    private var genreW: Map<String, Double> = emptyMap()
    private var countryW: Map<String, Double> = emptyMap()
    private var seedRatings: Map<String, Int> = emptyMap() // normalized title -> rating

    private var similar: Map<String, Double> = emptyMap()
    /** Seed title -> (name, weight, JustWatch's similar list) */
    private var similarBy: List<Triple<String, Double, List<String>>> = emptyList()
    private var similarNames: Map<String, String> = emptyMap()

    var mode: Mode
        get() = runCatching { Mode.valueOf(prefs.getString("_mode", "SAME")!!) }.getOrDefault(Mode.SAME)
        set(v) { prefs.edit().putString("_mode", v.name).apply() }

    /** Whether For You, Series, Films, Explore and Tonight also show watched titles. */
    var showWatched: Boolean
        get() = prefs.getBoolean("_showWatched", false)
        set(v) { prefs.edit().putBoolean("_showWatched", v).apply() }

    /** Names from taste.json "finished"; must be declared before init (otherwise reset after loading) */
    private var finishedNames: Set<String> = emptySet()
    init { loadSeed(); loadSimilar() }

    fun loadSimilar() {
        val f = File(ctx.filesDir, "similar.json")
        if (!f.exists()) return
        runCatching {
            val o = JSONObject(f.readText())
            similar = o.keys().asSequence().associateWith { o.getDouble(it) }
        }
        runCatching {
            val o = JSONObject(File(ctx.filesDir, "similar_by.json").readText())
            val names = HashMap<String, String>()
            similarBy = o.keys().asSequence().map { id ->
                val e = o.getJSONObject(id); val a = e.getJSONArray("ids")
                names[id] = e.getString("t")
                Triple(id, e.optDouble("w", 1.0), (0 until a.length()).map { a.getString(it) })
            }.toList()
            similarNames = names
        }
    }

    private fun loadSeed() {
        val f = File(ctx.filesDir, "taste.json")
        runCatching {
            val bundled = ctx.assets.open("taste.json").bufferedReader().use { it.readText() }
            if (!f.exists() || f.readText() != bundled) f.writeText(bundled)
        }
        if (!f.exists()) return
        runCatching {
            val j = JSONObject(f.readText())
            watched = j.optJSONArray("watched")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet()
            genreW = j.optJSONObject("genres")?.let { o -> o.keys().asSequence().associateWith { o.getDouble(it) } } ?: emptyMap()
            countryW = j.optJSONObject("countries")?.let { o -> o.keys().asSequence().associateWith { o.getDouble(it) } } ?: emptyMap()
            finishedNames = j.optJSONArray("finished")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet()
            seedRatings = j.optJSONObject("ratings")?.let { o -> o.keys().asSequence().associateWith { o.getInt(it) } } ?: emptyMap()
        }
    }

    fun norm(s: String) = s.lowercase(tr).filter { it.isLetterOrDigit() }

    // Computed once when the catalog loads, so card rendering is O(1)
    @Volatile private var watchedIds: Set<String> = emptySet()
    /** taste.json "finished": ids of titles marked as finished (excluded from Continue watching) */
    @Volatile private var finishedSeed: Set<String> = emptySet()
    @Volatile private var seedById: Map<String, Int> = emptyMap()
    private val live = java.util.concurrent.ConcurrentHashMap<String, Int>()

    fun prepare(c: Catalog) {
        // Taste: clearly disliked genres are hidden when browsing; genre rows are ordered by preference
        // Genres hidden in Settings are already filtered out of the catalog; this only adds the taste-based soft block
        c.blockedGenres = genreW.filterValues { it <= -1.0 }.keys
        val counts = c.titles.flatMap { it.genres }.groupingBy { it }.eachCount()
        c.preferredGenres = genreW.entries.filter { it.value > -0.3 && (counts[it.key] ?: 0) >= 150 && it.key !in c.blockedGenres }
            .sortedByDescending { it.value }.map { it.key }.ifEmpty { null }
        val w = HashSet<String>(); val sr = HashMap<String, Int>(); val fin = HashSet<String>()
        c.titles.forEach { t ->
            val a = norm(t.title); val b = t.originalTitle?.let { norm(it) }
            if (watched.contains(a) || (b != null && watched.contains(b))) w += t.id
            if (finishedNames.contains(a) || (b != null && finishedNames.contains(b))) fin += t.id
            (seedRatings[b ?: a] ?: seedRatings[a])?.let { sr[t.id] = it }
        }
        prefs.all.forEach { (k, v) -> if (v is Int) live[k] = v }
        watchedIds = w; seedById = sr; finishedSeed = fin
        // The season count of a watched series is stored once; when a new season arrives the series returns to the lists
        val e = hist.edit(); var changed = false
        c.titles.forEach { t ->
            if (t.isShow && t.seasons != null && !hist.contains("ws:" + t.id) && (w.contains(t.id) || t.id in finishedSeed || isFinished(t))) {
                e.putInt("ws:" + t.id, t.seasons); changed = true
            }
        }
        // Similar lists used to be stored with the marks; see SimilarLists
        hist.all.keys.filter { it.startsWith("ims:") || it.startsWith("jws:") }.forEach { e.remove(it); changed = true }
        if (changed) e.apply()
        loadWatching(c)
    }

    fun rating(t: Title): Int? = live[t.id]?.let { it.takeIf { r -> r != 0 } } ?: if (live.containsKey(t.id)) null else seedById[t.id]

    fun setRating(t: Title, r: Int?) {
        live[t.id] = r ?: 0
        prefs.edit().apply { if (r == null) putInt(t.id, 0) else putInt(t.id, r) }.apply()
    }

    // Titles opened from the catalog: "o:<id>" = opened at, "d:<id>" = finished, "a:<id>" = question answered
    private val hist = ctx.getSharedPreferences("history", Context.MODE_PRIVATE)

    fun markOpened(t: Title) { hist.edit().putLong("o:" + t.id, System.currentTimeMillis()).remove("a:" + t.id).remove("x:" + t.id).apply() }
    fun markFinished(t: Title) {
        hist.edit().putBoolean("d:" + t.id, true).putBoolean("a:" + t.id, true).remove("l:" + t.id)
            .apply { t.seasons?.let { putInt("ws:" + t.id, it) } }.apply()
    }

    /** Whether a new season of a watched series has arrived in the configured country */
    fun hasNewSeason(t: Title): Boolean {
        if (!t.isShow || t.seasons == null) return false
        val at = hist.getInt("ws:" + t.id, -1)
        return at in 1 until t.seasons
    }

    // "My list" (watch later): "l:<id>" = added at
    fun isListed(t: Title) = hist.contains("l:" + t.id)
    fun setListed(t: Title, on: Boolean) {
        hist.edit().apply { if (on) putLong("l:" + t.id, System.currentTimeMillis()) else remove("l:" + t.id) }.apply()
    }
    /** Watch-later list, most recently added first; watched titles drop out. */
    fun myList(c: Catalog): List<Title> =
        hist.all.entries.filter { it.key.startsWith("l:") && it.value is Long }
            .sortedByDescending { it.value as Long }.mapNotNull { c.byId[it.key.removePrefix("l:")] }.filter { !isWatched(it) }
    fun markStillWatching(t: Title) { hist.edit().putBoolean("a:" + t.id, true).apply() }
    fun markNotWatched(t: Title) { hist.edit().remove("o:" + t.id).remove("a:" + t.id).apply() }
    fun isFinished(t: Title) = hist.getBoolean("d:" + t.id, false)
    /** Finished, and no new season has arrived since: the state of the "Watched" buttons. */
    fun isDone(t: Title) = isFinished(t) && !hasNewSeason(t)

    /** Titles marked manually as watched or liked. */
    fun setWatched(t: Title, on: Boolean) {
        val e = hist.edit()
        if (on) e.putBoolean("d:" + t.id, true).putBoolean("a:" + t.id, true).putLong("w:" + t.id, System.currentTimeMillis()).remove("l:" + t.id)
            .apply { t.seasons?.let { putInt("ws:" + t.id, it) } }
        else e.remove("d:" + t.id).remove("w:" + t.id)
        e.apply()
    }
    fun setWatching(t: Title, on: Boolean) {
        val e = hist.edit()
        if (on) e.putLong("o:" + t.id, System.currentTimeMillis()).putBoolean("a:" + t.id, true).remove("x:" + t.id).remove("d:" + t.id).remove("w:" + t.id)
        else e.putBoolean("x:" + t.id, true)
        e.apply()
    }
    fun isWatching(c: Catalog, t: Title) = continueRow(c).any { it.id == t.id }
    /** Titles manually marked as watched, most recent first. */
    fun watchedList(c: Catalog): List<Title> =
        hist.all.entries.filter { it.key.startsWith("w:") && it.value is Long }
            .sortedByDescending { it.value as Long }.mapNotNull { c.byId[it.key.removePrefix("w:")] }

    /** Current episode of YouTube series (1-based). */
    fun episode(t: Title): Int = hist.getInt("ep:" + t.id, 1)
    fun setEpisode(t: Title, n: Int) { hist.edit().putInt("ep:" + t.id, n).apply() }
    /** Starting episode from the personal list: only when nothing is recorded yet; puts the series in Continue without asking. */
    fun seedEpisode(id: String, n: Int) {
        if (hist.contains("ep:$id")) return
        hist.edit().putInt("ep:$id", n).putLong("o:$id", System.currentTimeMillis()).putBoolean("a:$id", true).apply()
    }

    /** Most recent title that was opened but not yet asked about (opened at least 2 minutes ago, not removed from Continue watching). */
    fun pendingQuestion(c: Catalog): Title? {
        val now = System.currentTimeMillis()
        val id = hist.all.entries.asSequence()
            .filter { it.key.startsWith("o:") && it.value is Long }
            .map { it.key.removePrefix("o:") to it.value as Long }
            .filter { (id, at) -> now - at > 2 * 60_000 && !hist.contains("a:$id") && !(hist.getBoolean("d:$id", false) && c.byId[id]?.let(::isDone) != false) && !hist.getBoolean("x:$id", false) }
            .maxByOrNull { it.second }?.first ?: return null
        return c.byId[id]
    }

    // Optional in-progress list (assets/watching.json): id -> (last-episode note, date in ms)
    @Volatile private var seedWatching: Map<String, Pair<String, Long>> = emptyMap()

    private fun loadWatching(c: Catalog) {
        val a = runCatching { org.json.JSONArray(ctx.assets.open("watching.json").bufferedReader().readText()) }.getOrNull() ?: return
        val byName = HashMap<String, Title>()
        c.titles.forEach { t -> if (t.isShow) { byName.putIfAbsent(norm(t.title), t); t.originalTitle?.let { byName.putIfAbsent(norm(it), t) } } }
        val out = HashMap<String, Pair<String, Long>>()
        for (i in 0 until a.length()) {
            val e = a.getJSONObject(i)
            val t = byName[norm(e.getString("title"))] ?: continue
            val ms = runCatching { java.time.LocalDate.parse(e.getString("date")).toEpochDay() * 86_400_000L }.getOrDefault(0L)
            out[t.id] = e.getString("last") to ms
        }
        seedWatching = out
    }

    /** Last-watched note: only for live-tracked YouTube series (other services give no up-to-date episode data). */
    fun lastNote(c: Catalog, t: Title): String? =
        if (c.yt.containsKey(t.id)) "Episode ${episode(t)}" else null

    /** In-progress titles (opened from the catalog and not finished, plus the imported history), most recent first. */
    fun continueRow(c: Catalog): List<Title> {
        val at = HashMap<String, Long>()
        seedWatching.forEach { (id, v) -> at[id] = v.second }
        hist.all.forEach { (k, v) -> if (k.startsWith("o:") && v is Long) at[k.removePrefix("o:")] = maxOf(at[k.removePrefix("o:")] ?: 0L, v) }
        return at.entries.filter { !hist.getBoolean("x:" + it.key, false) }
            .sortedByDescending { it.value }.mapNotNull { c.byId[it.key] }
            .filter { !isDone(it) && (it.id !in finishedSeed || hasNewSeason(it)) }
    }

    /** Remove from "Continue watching": not counted as watched, no rating. Opening the title again puts it back. */
    fun dropFromWatching(t: Title) { hist.edit().putBoolean("x:" + t.id, true).apply() }

    fun isWatched(t: Title): Boolean = (watchedIds.contains(t.id) || t.id in finishedSeed || isFinished(t)) && !hasNewSeason(t)
    fun inNetflixHistory(t: Title): Boolean = watchedIds.contains(t.id) && Providers.NETFLIX in t.platforms

    /** Hidden from lists: "Not for me" titles, and watched and finished ones unless [withWatched]. */
    fun isHidden(t: Title, withWatched: Boolean = false): Boolean = (!withWatched && isWatched(t)) || rating(t) == -1

    private val lists = SimilarLists(ctx)

    /**
     * Similar titles for the detail page: first IMDb's "More like this" list (those in [Catalog.suggested] and not
     * hidden), topped up by genre matching if it falls short. The lists are cached on the device, so no network on the second open.
     * While [Settings.similarLookup] is off nothing is fetched: cached lists are still used, the rest is genre matching.
     */
    fun moreLike(c: Catalog, t: Title, limit: Int = 24): List<Title> {
        fun cached(key: String, fetch: () -> List<String>): List<String> =
            lists.get(key)
                ?: if (!Settings.similarLookup) emptyList() else runCatching(fetch).getOrNull()?.also { lists.put(key, it) }
                ?: emptyList()
        val byImdb = c.suggested.filter { it.imdbId != null }.associateBy { it.imdbId }
        val byId = c.suggested.associateBy { it.id }
        val imdb = t.imdbId?.let { id -> cached("ims:$id") { Sync.imdbSimilar(id) }.mapNotNull { byImdb[it] } } ?: emptyList()
        val jw = cached("jws:${Sync.similarTag()}:${t.id}") { Sync.jwSimilar(t.id) }.mapNotNull { byId[it] }
        // Titles present in both sources first; then alternate one IMDb, one JustWatch
        val score = HashMap<String, Double>()
        imdb.forEachIndexed { i, o -> score[o.id] = (score[o.id] ?: 0.0) + 1.0 - i * 0.02 }
        jw.forEachIndexed { i, o -> score[o.id] = (score[o.id] ?: 0.0) + 1.0 - i * 0.02 }
        val merged = (imdb + jw).distinctBy { it.id }.filter { it.id != t.id && !isHidden(it) }
            .sortedByDescending { score[it.id] ?: 0.0 }
        if (merged.size >= limit) return merged.take(limit)
        val rest = genreLike(c, t, limit).filter { o -> merged.none { it.id == o.id } }
        return (merged + rest).take(limit)
    }

    private fun genreLike(c: Catalog, t: Title, limit: Int): List<Title> {
        val g = t.genres.toSet(); if (g.isEmpty()) return emptyList()
        return c.suggested.asSequence()
            .filter { it.id != t.id && it.isShow == t.isShow && !isHidden(it) && (it.imdbVotes ?: 0) >= 2000 }
            .filter { o -> "Animation" in g || "Animation" !in o.genres }
            .filter { o -> o.genres.none { it in c.blockedGenres } }
            .map { o -> o to (o.genres.count { it in g } * 2.0 + (o.imdb ?: 6.0) + (if (o.countries.any { it in t.countries }) 0.6 else 0.0)) }
            .filter { it.second >= 4 + 6.5 }
            .sortedByDescending { it.second }.take(limit).map { it.first }.toList()
    }

    /** Personal fit score; higher = better fit. Rated titles are left out, except watched ones when [withWatched]. */
    fun recommendations(catalog: Catalog, limit: Int = 60, mode: Mode = this.mode, withWatched: Boolean = false): List<Title> {
        // Genre/country contribution from in-app ratings
        val byId = catalog.titles.associateBy { it.id }
        val liveG = HashMap<String, Double>(); val liveC = HashMap<String, Double>()
        prefs.all.forEach { (id, v) ->
            val r = (v as? Int) ?: return@forEach
            if (r == 0) return@forEach
            val t = byId[id] ?: return@forEach
            val w = if (r < 0) -1.5 else r.toDouble()
            t.genres.forEach { liveG[it] = (liveG[it] ?: 0.0) + w * 0.35 }
            t.countries.forEach { liveC[it] = (liveC[it] ?: 0.0) + w * 0.25 }
        }
        fun score(t: Title): Double {
            if (t.genres.isEmpty()) return -99.0
            val g = t.genres.sumOf { (genreW[it] ?: 0.0) + (liveG[it] ?: 0.0) } / sqrt(t.genres.size.toDouble())
            val c = t.countries.maxOfOrNull { (countryW[it] ?: 0.0) + (liveC[it] ?: 0.0) } ?: 0.0
            val q = ((t.imdb ?: 6.0) - 6.8) * 0.9 + ((t.rt ?: 60) - 70) / 30.0 * 0.4
            val pop = ln(1.0 + (t.imdbVotes ?: 0)) * 0.08
            return g + c + q + pop
        }
        fun quality(t: Title) = ((t.imdb ?: 6.0) - 6.8) * 0.9 + ((t.rt ?: 60) - 70) / 30.0 * 0.4
        fun eligible(t: Title) = if (isWatched(t)) !isHidden(t, withWatched) else rating(t) == null
        val fresh = catalog.suggested.asSequence().filter { eligible(it) && !catalog.isBlocked(it) && (it.imdbVotes ?: 0) >= 3000 }
        return when (mode) {
            Mode.SAME -> fresh.map { it to score(it) }.sortedByDescending { it.second }
            Mode.NEAR -> {
                val near = fresh.filter { !Settings.keepLikes && similar.containsKey(it.id) }
                    .map { it to (similar[it.id]!! * 1.2 + quality(it) * 0.5) }.sortedByDescending { it.second }.toList()
                // if there is little similarity data, fill with near-"same" picks but skip the top slots
                (near + fresh.map { it to score(it) }.sortedByDescending { it.second }.drop(40).take(limit)).asSequence()
            }
            Mode.FAR -> {
                val all = fresh.filter { (it.imdb ?: 0.0) >= 7.4 && ((it.rt ?: 0) >= 85 || (it.imdbVotes ?: 0) >= 50000) }
                    .map { it to score(it) - quality(it) * 0.9 - ln(1.0 + (it.imdbVotes ?: 0)) * 0.08 }.toList()
                // lowest genre/country fit but high quality; titles in clearly disliked genres are dropped
                val disliked = (genreW + liveG).filterValues { it < -1.0 }.keys
                all.filter { (t, _) -> t.genres.none { it in disliked } }
                    .sortedBy { it.second }.take(limit * 2).shuffled(java.util.Random(java.time.LocalDate.now().toEpochDay())).asSequence()
            }
        }.map { it.first }.distinctBy { it.id }.take(limit).toList()
    }

    /** For genres ordered by taste: the best-fitting, highest-rated titles of each genre ("Best in Crime"). */
    fun genreBest(c: Catalog, kind: Kind, n: Int, mode: Mode = Mode.SAME, withWatched: Boolean = false): List<Row> {
        val pool = recommendations(c, limit = 3000, mode = mode, withWatched = withWatched)
            .filter { (kind == Kind.ALL || (kind == Kind.SHOW) == it.isShow) && (it.imdb ?: 0.0) >= 7.0 }
        val order = (c.preferredGenres ?: genreW.entries.sortedByDescending { it.value }.map { it.key })
            .filter { it !in c.blockedGenres && it != "Drama" }
        val used = HashSet<String>()
        return order.mapNotNull { g ->
            val items = pool.filter { g in it.genres && it.id !in used }.sortedWith(rtOrder).take(24)
            if (items.size < 6) null else { used += items.take(8).map { it.id }; Row("Best in $g", items) }
        }.take(n)
    }

    fun becauseRows(c: Catalog, kind: Kind): List<Row> {
        if (similarBy.isEmpty() || Settings.keepLikes) return emptyList()
        val liked = prefs.all.filter { (k, v) -> v is Int && v > 0 && !k.startsWith("_") }.keys
        val seeds = similarBy.sortedByDescending { (id, w, _) -> w + if (id in liked) 10.0 else 0.0 }.take(12)
        val day = java.time.LocalDate.now().toEpochDay().toInt()
        val order = seeds.indices.map { seeds[(it + day) % seeds.size] }
        val shown = c.suggested.associateBy { it.id }
        val out = ArrayList<Row>()
        for ((id, _, ids) in order) {
            if (out.size >= 3) break
            val name = c.byId[id]?.title ?: similarNames[id] ?: continue
            val items = ids.mapNotNull { shown[it] }
                .filter { !isHidden(it) && !c.isBlocked(it) && (kind == Kind.ALL || (kind == Kind.SHOW) == it.isShow) }
            if (items.size >= 5) out += Row("Because you liked $name", items)
        }
        return out
    }

    /** Tonight: movies by mood and length; the top 36 candidates by taste fit. */
    fun tonight(c: Catalog, mood: Mood, maxMinutes: Int?, withWatched: Boolean = false): List<Title> =
        recommendations(c, limit = 4000, mode = Mode.SAME, withWatched = withWatched).asSequence()
            .filter { !it.isShow && (it.imdb ?: 0.0) >= 6.6 && (it.runtime ?: 0) >= 70 }
            .filter { maxMinutes == null || (it.runtime ?: 999) <= maxMinutes }
            .filter { mood.fits(it) }
            .take(36).toList()

    /** Ready-made collections based on taste. */
    fun collections(c: Catalog, kind: Kind, withWatched: Boolean = false): List<Row> {
        fun pool(f: (Title) -> Boolean) = c.suggested.asSequence()
            .filter { (kind == Kind.ALL || (kind == Kind.SHOW) == it.isShow) && !isHidden(it, withWatched) && !c.isBlocked(it) && (it.imdbVotes ?: 0) >= 2000 && f(it) }
            .sortedWith(rtOrder).take(40).toList()
        fun d(t: Title, re: Regex) = t.description?.let { re.containsMatchIn(it) } == true
        val legal = Regex("\\b(lawyer|attorney|courtroom|prosecutor|trial)s?\\b", RegexOption.IGNORE_CASE)
        val trueStory = Regex("true story|based on the true|real-life|true events", RegexOption.IGNORE_CASE)
        val heist = Regex("\\b(heist|con artist|con man|swindl\\w*|scam\\w*)\\b", RegexOption.IGNORE_CASE)
        val nordic = setOf("DK", "SE", "NO", "IS", "FI")
        val all = listOf(
            Row("True-crime documentaries", pool { "Documentary" in it.genres && "Crime" in it.genres }),
            Row("British crime series", pool { it.isShow && it.mainCountry == "GB" && "Crime" in it.genres }),
            Row("Lawyers & courtrooms", pool { "Documentary" !in it.genres && d(it, legal) }),
            Row("Based on a true story", pool { "Documentary" !in it.genres && d(it, trueStory) }),
            Row("Heists & cons", pool { d(it, heist) }),
            Row("Nordic noir", pool { it.mainCountry in nordic && ("Crime" in it.genres || "Mystery & Thriller" in it.genres) }),
            Row("One season, one weekend", pool { it.isShow && it.seasons == 1 && (it.totalMinutes ?: 9999) <= 8 * 60 && (it.imdb ?: 0.0) >= 7.2 }),
        ).filter { it.items.size >= 6 }
        // On the Series / Films tabs only the 4 best-fitting collections for that type
        val keep = when (kind) {
            Kind.SHOW -> listOf("British crime series", "True-crime documentaries", "One season, one weekend", "Nordic noir")
            Kind.MOVIE -> listOf("Based on a true story", "Heists & cons", "Lawyers & courtrooms", "True-crime documentaries")
            Kind.ALL -> return all
        }
        return keep.mapNotNull { k -> all.firstOrNull { it.title == k } }.take(2)
    }

    /** For Sync: ids of liked titles (taste.json seeds + in-app thumbs up) */
    fun seedIds(): Map<String, Double> {
        val out = HashMap<String, Double>()
        File(ctx.filesDir, "taste.json").takeIf { it.exists() }?.let { f ->
            runCatching {
                val o = JSONObject(f.readText()).optJSONObject("seeds")
                o?.keys()?.forEach { out[it] = o.getDouble(it) }
            }
        }
        prefs.all.forEach { (id, v) -> if (v is Int && v > 0 && !id.startsWith("apple:") && !id.startsWith("_")) out[id] = (out[id] ?: 0.0) + v * 1.5 }
        return out
    }

    fun ratedRow(catalog: Catalog): List<Title> =
        catalog.titles.filter { prefs.contains(it.id) && prefs.getInt(it.id, 0) > 0 }
}

/**
 * "More like this" lists fetched for opened titles. Kept apart from the marks, which are read and rewritten often:
 * at most [MAX] lists, for [DAYS] days. An entry is "<day fetched> <id>,<id>...".
 */
private class SimilarLists(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("similar_lists", Context.MODE_PRIVATE)
    private val today get() = System.currentTimeMillis() / 86_400_000L
    private fun day(entry: Any?) = (entry as? String)?.substringBefore(' ')?.toLongOrNull() ?: 0L

    fun get(key: String): List<String>? =
        prefs.getString(key, null)?.takeIf { today - day(it) in 0 until DAYS }?.substringAfter(' ')?.split(',')?.filter { it.isNotEmpty() }

    fun put(key: String, ids: List<String>) {
        val e = prefs.edit()
        val all = prefs.all
        // The oldest quarter goes at once, so a full cache is not sorted at every new title
        if (all.size >= MAX) all.entries.sortedBy { day(it.value) }.take(MAX / 4).forEach { e.remove(it.key) }
        e.putString(key, "$today ${ids.joinToString(",")}").apply()
    }

    private companion object { const val MAX = 400; const val DAYS = 30L }
}

/** "Tonight" moods (movies only). */
enum class Mood(val label: String, val fits: (Title) -> Boolean) {
    EDGE("Edge of my seat", { ("Mystery & Thriller" in it.genres || "Crime" in it.genres) && "Documentary" !in it.genres && "Comedy" !in it.genres }),
    LAUGH("Make me laugh", { "Comedy" in it.genres && "Documentary" !in it.genres && "Horror" !in it.genres }),
    TRUE("Something true", { "Documentary" in it.genres || "History" in it.genres || it.description?.contains("true story", true) == true }),
    EPIC("Big & epic", { ("Action & Adventure" in it.genres || "War & Military" in it.genres || "Western" in it.genres) && "Comedy" !in it.genres }),
    HEAVY("Dark & heavy", { "Drama" in it.genres && ("Crime" in it.genres || "War & Military" in it.genres || "History" in it.genres) && "Comedy" !in it.genres }),
    LIGHT("Easy & light", { ("Comedy" in it.genres || "Romance" in it.genres || "Music & Musical" in it.genres) && it.genres.none { g -> g in setOf("Crime", "War & Military", "Horror", "Mystery & Thriller") } }),
    MIND("Mind-bending", { "Science-Fiction" in it.genres || ("Mystery & Thriller" in it.genres && "Drama" in it.genres && "Crime" !in it.genres) }),
}
