package app.cue.tv

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** The main list and its sub-pages. */
private enum class Page { Main, Country, Services, Rating, Tomatoes, Meta, Mode, Langs, Genres, Origins, Features }

/**
 * Settings, laid out like Apple TV's: a context panel on the left that follows the focused row, the rows on the right.
 * Rows that offer a choice open a sub-page in the same two-pane layout instead of a dialog.
 *
 * Every option is persisted by [Settings]; [AppVm] reacts to the change (re-filter, refresh the catalog, look up languages).
 * Single choices apply when picked; multiple choices apply when the sub-page is left.
 */
@Composable
fun SettingsScreen(c: Catalog, syncing: Pair<Int, String>?, error: String?, langLookup: Int?) {
    val ver by Settings.version.collectAsState()
    var page by remember { mutableStateOf(Page.Main) }
    /** Row of the main list to focus when coming back from a sub-page */
    var lastMain by remember { mutableStateOf<String?>(null) }
    /** Pending selection of a multiple-choice sub-page */
    var draft by remember { mutableStateOf<Set<String>?>(null) }
    var focusedKey by remember { mutableStateOf<String?>(null) }

    // Read after `ver` so every change recomposes the values below
    val country = remember(ver) { Settings.country }
    val selectable = remember(ver) { Settings.selectableProviders(country) }
    val enabled = remember(ver) { Settings.enabledCodes(country) }
    val hiddenGenres = remember(ver) { Settings.hiddenGenres }
    val hiddenCountries = remember(ver) { Settings.hiddenCountries }
    val mode = remember(ver) { Settings.langMode }
    val langs = remember(ver) { Settings.langs }
    val meta = remember(ver) { Settings.metaLanguage }
    val minImdb = remember(ver) { Settings.minImdb }
    val minRt = remember(ver) { Settings.minRt }
    val keepLikes = remember(ver) { Settings.keepLikes }
    val similarLookup = remember(ver) { Settings.similarLookup }
    val youtube = remember(ver) { Settings.youtube }
    val tonightPicks = remember(ver) { Settings.tonightPicks }
    val ctx = LocalContext.current
    val hasYoutubeList = remember { YtSync.curated(ctx).length() > 0 }

    fun stored(p: Page): Set<String> = when (p) {
        Page.Services -> enabled; Page.Langs -> langs; Page.Genres -> hiddenGenres; Page.Origins -> hiddenCountries
        else -> emptySet()
    }
    fun sel(p: Page): Set<String> = draft ?: stored(p)

    fun commit(p: Page) {
        val d = draft ?: return
        when (p) {
            Page.Services -> Settings.setProviders(country, d)
            Page.Langs -> Settings.setLangs(d)
            Page.Genres -> Settings.setHiddenGenres(d)
            Page.Origins -> Settings.setHiddenCountries(d)
            else -> {}
        }
        draft = null
    }
    fun open(p: Page, from: String) {
        lastMain = from; draft = if (p in setOf(Page.Services, Page.Langs, Page.Genres, Page.Origins)) stored(p) else null
        focusedKey = null; page = p
    }
    fun leave() { commit(page); focusedKey = null; page = Page.Main }
    // Leaving the page by any route (rail, another tab) must not lose a pending selection
    val latestCommit by rememberUpdatedState { commit(page) }
    DisposableEffect(Unit) { onDispose { latestCommit() } }
    BackHandler(enabled = page != Page.Main) { leave() }

    fun reset(defaults: Set<String>) = PaneRowSpec("reset", "Reset to defaults", gapBefore = true) { draft = defaults }
    fun empty(why: String) = PaneRowSpec("empty", "Nothing to choose from yet", info = PaneInfo("Nothing here yet", why), onClick = { leave() })

    fun pageInfo(p: Page): PaneInfo = when (p) {
        Page.Main -> PaneInfo("Settings", "Your country and services decide what Cue downloads. Everything else only filters what you already have.")
        Page.Country -> PaneInfo("Country", "Where you watch. Cue downloads only this country's catalog and replaces the current one.", countryName(country))
        Page.Services -> PaneInfo(
            "Services in ${countryName(country)}", "Cue downloads only titles that are on the services you pick. Availability follows JustWatch data for the country.",
            count(sel(p).size, "service", "services"),
        )
        Page.Rating -> PaneInfo(
            "Minimum IMDb rating", "For You, Series, Films, Tonight and \"More like this\" only show titles rated at least this high; unrated ones are left out. Explore and Search still show everything.",
            minImdbLabel(minImdb),
        )
        Page.Tomatoes -> PaneInfo(
            "Minimum Rotten Tomatoes score", "Works together with the minimum IMDb rating: titles must reach both. Many titles have no Rotten Tomatoes score, and those are left out.",
            minRtLabel(minRt),
        )
        Page.Meta -> PaneInfo("Metadata language", "The language of titles and descriptions. Changing it refreshes the catalog.", languageName(meta))
        Page.Mode -> PaneInfo("Original language", "Show everything, only some original languages, or leave some out.", mode.label)
        Page.Langs -> PaneInfo(
            if (mode == LangMode.ONLY) "Show only these languages" else "Hide these languages",
            "Dubs don't count: a title dubbed in your language can still be hidden. Co-productions stay if one of their languages is allowed. Titles with an unknown language are never hidden.",
            if (sel(p).isEmpty()) "None selected" else count(sel(p).size, "language", "languages"),
        )
        Page.Genres -> PaneInfo("Hidden genres", "Titles in these genres are left out of the library.", if (sel(p).isEmpty()) "None" else count(sel(p).size, "genre", "genres"))
        Page.Origins -> PaneInfo("Hidden countries", "Titles produced only in these countries are left out of the library. Co-productions with another country stay.", if (sel(p).isEmpty()) "None" else count(sel(p).size, "country", "countries"))
        Page.Features -> PaneInfo(
            "Optional features",
            "Extras you can change or switch off. Each one has a privacy rating for what it contacts or reads beyond the catalog, which always comes from JustWatch and, for Apple TV+, from Apple.",
        )
    }

    fun toggle(p: Page, key: String) { val s = sel(p); draft = if (key in s) s - key else s + key }

    /** An on/off row: OK switches it in place. */
    fun switch(key: String, label: String, on: Boolean, privacy: Privacy, body: String, set: (Boolean) -> Unit): PaneRowSpec {
        val value = if (on) "On" else "Off"
        return PaneRowSpec(key, label, value, info = PaneInfo(label, body, value, privacy)) { set(!on) }
    }

    fun rowsFor(p: Page): List<PaneRowSpec> = when (p) {
        Page.Main -> buildList {
            add(PaneRowSpec(
                Page.Country.name, "Country", countryName(country), chevron = true,
                info = PaneInfo("Country", "Where you watch. Changing it downloads that country's catalog and replaces the current one.", countryName(country)),
            ) { open(Page.Country, Page.Country.name) })
            add(PaneRowSpec(
                Page.Services.name, "Services", count(enabled.size, "service", "services"), chevron = true,
                info = PaneInfo("Services", "Cue downloads only titles that are on the services you pick.", count(enabled.size, "service", "services")),
            ) { open(Page.Services, Page.Services.name) })
            add(PaneRowSpec(
                Page.Rating.name, "Minimum IMDb rating", minImdbLabel(minImdb), chevron = true,
                info = pageInfo(Page.Rating),
            ) { open(Page.Rating, Page.Rating.name) })
            add(PaneRowSpec(
                Page.Tomatoes.name, "Minimum Rotten Tomatoes", minRtLabel(minRt), chevron = true,
                info = pageInfo(Page.Tomatoes),
            ) { open(Page.Tomatoes, Page.Tomatoes.name) })
            add(PaneRowSpec(
                Page.Meta.name, "Metadata language", languageName(meta), chevron = true,
                info = pageInfo(Page.Meta),
            ) { open(Page.Meta, Page.Meta.name) })
            add(PaneRowSpec(
                Page.Mode.name, "Original language", mode.label, chevron = true,
                info = PaneInfo(
                    "Original language", "Filter by the language a title was made in. Languages are looked up only once you pick one, which takes a few minutes the first time. Wikidata gets their IMDb ids, not your choice.",
                    mode.label, Privacy.LOW,
                ),
            ) { open(Page.Mode, Page.Mode.name) })
            if (mode != LangMode.OFF) add(PaneRowSpec(
                Page.Langs.name, "Languages", summary(langs.map { languageName(it) }.sorted(), "None selected"), chevron = true,
                info = PaneInfo(pageInfo(Page.Langs).title, pageInfo(Page.Langs).body, if (langs.isEmpty()) "None selected" else count(langs.size, "language", "languages")),
            ) { open(Page.Langs, Page.Langs.name) })
            add(PaneRowSpec(
                Page.Genres.name, "Hidden genres", summary(hiddenGenres.sorted(), "None"), chevron = true,
                info = PaneInfo("Hidden genres", "Titles in these genres are left out of the library.", if (hiddenGenres.isEmpty()) "None" else count(hiddenGenres.size, "genre", "genres")),
            ) { open(Page.Genres, Page.Genres.name) })
            add(PaneRowSpec(
                Page.Origins.name, "Hidden countries", summary(hiddenCountries.map { countryName(it) }.sorted(), "None"), chevron = true,
                info = PaneInfo("Hidden countries", "Titles produced only in these countries are left out of the library. Co-productions with another country stay.", if (hiddenCountries.isEmpty()) "None" else count(hiddenCountries.size, "country", "countries")),
            ) { open(Page.Origins, Page.Origins.name) })
            add(PaneRowSpec(
                Page.Features.name, "Optional features", chevron = true, info = pageInfo(Page.Features),
            ) { open(Page.Features, Page.Features.name) })
        }
        Page.Features -> listOfNotNull(
            switch(
                "similarLookup", "Look up similar titles", similarLookup, Privacy.MEDIUM,
                "When you open a title, IMDb and JustWatch are asked for similar ones. They get its id and your internet address, but no name or account. " +
                    "When off, similar titles are picked by genre on the TV.",
                Settings::setSimilarLookup,
            ),
            switch(
                "keepLikes", "Keep likes on the TV", keepLikes, if (keepLikes) Privacy.LOW else Privacy.MEDIUM,
                "When on, titles you like are not sent to JustWatch, and suggestions rely on genre. The privacy gain is small: even when off, " +
                    "JustWatch gets your internet address but no name or account.",
                Settings::setKeepLikes,
            ),
            // Nothing to switch in a build without a series list
            if (!hasYoutubeList) null else switch(
                "youtube", "YouTube series", youtube, Privacy.HIGH,
                "Shows hand-picked series, loaded from YouTube and IMDb. Following your episode needs notification access, granted separately; what it reads stays on the TV.",
                Settings::setYoutube,
            ),
            // OK steps through the choices in place
            PaneRowSpec(
                "tonightPicks", "Films on Tonight", "$tonightPicks",
                info = PaneInfo(
                    "Films on Tonight", "How many films Tonight shows at once. With 6 or 9 the cards are smaller, so they all fit on one screen.",
                    "$tonightPicks", Privacy.NONE,
                ),
            ) { Settings.setTonightPicks(Settings.TONIGHT_PICKS.let { it[(it.indexOf(tonightPicks) + 1) % it.size] }) },
        )
        Page.Country -> Region.countries.map { it to countryName(it) }.sortedBy { it.second }
            .map { (code, name) -> PaneRowSpec(code, name, checked = code == country) { Settings.setCountry(code); leave() } }
        Page.Rating -> Settings.MIN_IMDB_CHOICES.map { v ->
            PaneRowSpec(v.toString(), minImdbLabel(v), checked = v == minImdb) { Settings.setMinImdb(v); leave() }
        }
        Page.Tomatoes -> Settings.MIN_RT_CHOICES.map { v ->
            PaneRowSpec(v.toString(), minRtLabel(v), checked = v == minRt) { Settings.setMinRt(v); leave() }
        }
        Page.Meta -> Settings.META_LANGUAGES.map { l ->
            PaneRowSpec(l, languageName(l), checked = l == meta) { Settings.setMetaLanguage(l); leave() }
        }
        Page.Mode -> LangMode.entries.map { m ->
            PaneRowSpec(
                m.name, m.label, checked = m == mode,
                info = PaneInfo(
                    "Original language",
                    when (m) {
                        LangMode.OFF -> "Nothing is filtered by language."
                        LangMode.ONLY -> "Only titles made in the languages you pick are shown. Dubs don't count."
                        LangMode.HIDE -> "Titles made in the languages you pick are left out, even if they are dubbed."
                    },
                    m.label,
                ),
            ) { Settings.setLangMode(m); leave() }
        }
        Page.Services -> selectable.map { pr -> PaneRowSpec(pr.code, pr.label, checked = pr.code in sel(p)) { toggle(p, pr.code) } } +
            reset(Providers.defaultsFor(country).map { it.code }.toSet())
        Page.Langs -> {
            // Languages found in this catalog first (once looked up), then the common ones
            val keys = (c.allLanguages + langs + Settings.COMMON_LANGUAGES).distinct()
            if (keys.isEmpty()) listOf(empty(if (langLookup != null) "Looking up languages. The list fills in when it is done." else "Languages appear once Cue has looked them up."))
            else keys.map { l -> PaneRowSpec(l, languageName(l), checked = l in sel(p)) { toggle(p, l) } } + reset(emptySet())
        }
        Page.Genres -> {
            val keys = (c.allGenres + hiddenGenres).distinct()
            if (keys.isEmpty()) listOf(empty("Genres appear once the catalog has been downloaded."))
            else keys.map { g -> PaneRowSpec(g, g, checked = g in sel(p)) { toggle(p, g) } } + reset(Settings.DEFAULT_HIDDEN_GENRES)
        }
        Page.Origins -> {
            val keys = (c.allCountries + hiddenCountries).distinct()
            if (keys.isEmpty()) listOf(empty("Countries appear once the catalog has been downloaded."))
            else keys.map { k -> k to countryName(k) }.sortedBy { it.second }.map { (k, n) -> PaneRowSpec(k, n, checked = k in sel(p)) { toggle(p, k) } } + reset(emptySet())
        }
    }

    // Initial focus: the row we came from, the selected item of a single choice, else the first row
    fun focusKeyFor(p: Page): String? = when (p) {
        Page.Main -> lastMain ?: Page.Country.name
        Page.Country -> country; Page.Rating -> minImdb.toString(); Page.Tomatoes -> minRt.toString(); Page.Meta -> meta; Page.Mode -> mode.name
        else -> null
    }

    val status = when {
        langLookup != null -> "Looking up languages… $langLookup%"
        syncing != null -> "Updating the catalog · ${syncing.first}% · ${syncing.second}"
        error != null -> error
        // The minimum scores do not apply to Explore and Search, so both counts are given
        minImdb > 0.0 || minRt > 0 -> "%,d titles reach your minimums\n%,d in Explore and Search".format(c.suggested.size, c.titles.size)
        else -> "%,d of %,d titles shown".format(c.titles.size, c.raw.size)
    }
    val statusIsError = error != null && syncing == null && langLookup == null

    val liveRows = rowsFor(page)
    val info = liveRows.firstOrNull { it.key == focusedKey }?.info ?: pageInfo(page)

    TwoPane(
        Modifier.padding(start = 28.dp),
        left = { ContextPanel(info, Modifier.padding(top = 8.dp, bottom = 28.dp), status = status, statusIsError = statusIsError) },
        right = {
            AnimatedContent(
                targetState = page,
                transitionSpec = {
                    val deeper = targetState != Page.Main
                    val dx: (Int) -> Int = { w -> if (deeper) w / 8 else -w / 8 }
                    (slideInHorizontally(tween(250, easing = FastOutSlowInEasing), dx) + fadeIn(tween(250))) togetherWith
                        (slideOutHorizontally(tween(250, easing = FastOutSlowInEasing)) { -dx(it) } + fadeOut(tween(200)))
                },
                modifier = Modifier.fillMaxSize(),
                label = "page",
            ) { p ->
                PaneList(rowsFor(p), focusKeyFor(p), onFocused = { focusedKey = it })
            }
        },
    )
}
