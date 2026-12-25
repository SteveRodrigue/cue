package app.cue.tv

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Locale

/** How the original-language filter treats the selected languages. */
enum class LangMode(val label: String) {
    OFF("Show all languages"), ONLY("Show only selected"), HIDE("Hide selected")
}

/** Immutable copy of the filter settings; a [Catalog] is built against one snapshot. */
data class FilterSnapshot(
    val providers: Set<String>,
    val hiddenGenres: Set<String>,
    val hiddenCountries: Set<String>,
    val langMode: LangMode,
    val langs: Set<String>,
    val minImdb: Double,
    val minRt: Int,
    val youtube: Boolean,
)

/**
 * Runtime settings, persisted in SharedPreferences "settings". Build properties (`cue.country`, `cue.providers`) are
 * only preselection fallbacks for the first-run flow.
 *
 * [version] increases on every change; the view model watches it to rebuild the catalog view or to refresh the catalog.
 */
object Settings {
    val DEFAULT_HIDDEN_GENRES = setOf("Kids & Family", "Animation", "Music & Musical")

    /** Values offered for the minimum IMDb rating; 0 means any rating. */
    val MIN_IMDB_CHOICES = listOf(0.0, 6.0, 6.5, 7.0, 7.5, 8.0, 8.5)

    /** Values offered for the minimum Rotten Tomatoes score in percent; 0 means any score. */
    val MIN_RT_CHOICES = listOf(0, 60, 75, 85, 90, 95)

    /** Metadata languages offered in the app (JustWatch `language` argument). */
    val META_LANGUAGES = listOf("en", "tr", "de", "fr", "es", "it", "nl")
    /** Choices for the number of films on Tonight; the first is the default. */
    val TONIGHT_PICKS = listOf(3, 6, 9)

    /**
     * Original languages offered by the filter before anything has been looked up, so a language can be picked first
     * and the lookup only starts once the filter actually has something to do.
     */
    val COMMON_LANGUAGES = listOf(
        "en", "es", "fr", "de", "it", "pt", "nl", "sv", "da", "no", "fi", "is", "pl", "cs", "hu", "ro", "el", "ru", "uk",
        "tr", "ar", "he", "fa", "hi", "ta", "te", "ml", "ja", "ko", "zh", "th", "id", "tl",
    )

    val version = MutableStateFlow(0)

    @Volatile private var prefs: SharedPreferences? = null

    /** Country codes are interpolated into queries, so only two upper-case letters are accepted. */
    private fun cleanCountry(c: String): String? = c.uppercase(Locale.ROOT).takeIf { it.matches(Regex("[A-Z]{2}")) }

    @Volatile private var countryValue: String = cleanCountry(BuildConfig.COUNTRY) ?: "US"
    @Volatile private var metaLanguageValue: String = "en"
    @Volatile private var hiddenGenresValue: Set<String> = DEFAULT_HIDDEN_GENRES
    @Volatile private var hiddenCountriesValue: Set<String> = emptySet()
    @Volatile private var langModeValue: LangMode = LangMode.OFF
    @Volatile private var langsValue: Set<String> = emptySet()
    @Volatile private var minImdbValue: Double = 0.0
    @Volatile private var minRtValue: Int = 0
    @Volatile private var keepLikesValue: Boolean = false
    @Volatile private var similarLookupValue = true
    @Volatile private var youtubeValue = false
    @Volatile private var tonightPicksValue = TONIGHT_PICKS.first()
    /** Country -> explicitly chosen provider codes. Countries without an entry use the build override or the default list. */
    @Volatile private var setupDoneValue = false
    @Volatile private var providerChoices: Map<String, Set<String>> = emptyMap()

    /** Loads the stored values. Called once from [CueApp.onCreate]. */
    fun init(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)
        prefs = p
        p.getString("country", null)?.let { c -> cleanCountry(c)?.let { countryValue = it } }
        p.getString("metaLanguage", null)?.takeIf { it in META_LANGUAGES }?.let { metaLanguageValue = it }
        p.getStringSet("hiddenGenres", null)?.let { hiddenGenresValue = it.toSet() }
        p.getStringSet("hiddenCountries", null)?.let { hiddenCountriesValue = it.toSet() }
        p.getString("langMode", null)?.let { m -> runCatching { LangMode.valueOf(m) }.getOrNull()?.let { langModeValue = it } }
        p.getStringSet("langs", null)?.let { langsValue = it.toSet() }
        p.getFloat("minImdb", 0f).toDouble().takeIf { it in MIN_IMDB_CHOICES }?.let { minImdbValue = it }
        p.getInt("minRt", 0).takeIf { it in MIN_RT_CHOICES }?.let { minRtValue = it }
        keepLikesValue = p.getBoolean("keepLikes", false)
        similarLookupValue = p.getBoolean("similarLookup", true)
        youtubeValue = p.getBoolean("youtube", false)
        tonightPicksValue = p.getInt("tonightPicks", 0).takeIf { it in TONIGHT_PICKS } ?: TONIGHT_PICKS.first()
        setupDoneValue = p.getBoolean("setupDone", false)
        providerChoices = p.all.entries
            .filter { it.key.startsWith("providers.") }
            .mapNotNull { (k, v) -> (v as? Set<*>)?.let { s -> k.removePrefix("providers.") to s.filterIsInstance<String>().toSet() } }
            .toMap()
    }

    /** True once the first-run choice (country and services) was made, or an existing catalog was adopted. */
    val setupDone: Boolean get() = setupDoneValue

    /** Country preselected in the first-run flow: the device's country if it is selectable, else the `cue.country` build property if given, else US. */
    fun suggestedCountry(): String {
        val device = Locale.getDefault().country.uppercase(Locale.ROOT)
        if (device in Region.countries) return device
        cleanCountry(BuildConfig.COUNTRY)?.takeIf { it in Region.countries }?.let { return it }
        return "US"
    }

    /** Metadata language preselected in the first-run flow: the device language if supported, else English. */
    fun suggestedMetaLanguage(): String = Locale.getDefault().language.takeIf { it in META_LANGUAGES } ?: "en"

    /** Ends the first-run flow with the user's choice. Everything is stored in one commit; the caller starts the sync. */
    fun completeSetup(country: String, codes: Set<String>) {
        val c = cleanCountry(country) ?: return
        countryValue = c
        providerChoices = providerChoices + (c to codes)
        metaLanguageValue = suggestedMetaLanguage()
        setupDoneValue = true
        commit { putString("country", c); putStringSet("providers.$c", codes.toSet()); putString("metaLanguage", metaLanguageValue); putBoolean("setupDone", true) }
    }

    /**
     * An app that already has a catalog skips the first-run flow: the catalog's own country and services become the
     * explicit settings, so nothing is re-downloaded.
     */
    fun adoptExisting(country: String?, codes: Set<String>) {
        if (setupDoneValue) return
        val c = country?.let(::cleanCountry)
        setupDoneValue = true
        commit {
            putBoolean("setupDone", true)
            if (c != null && prefs?.contains("country") != true) { countryValue = c; putString("country", c) }
            if (c != null && !providerChoices.containsKey(c) && codes.isNotEmpty()) {
                providerChoices = providerChoices + (c to codes); putStringSet("providers.$c", codes.toSet())
            }
        }
    }

    val country: String get() = countryValue
    val metaLanguage: String get() = metaLanguageValue
    val hiddenGenres: Set<String> get() = hiddenGenresValue
    val hiddenCountries: Set<String> get() = hiddenCountriesValue
    val langMode: LangMode get() = langModeValue
    val langs: Set<String> get() = langsValue
    /** Lowest IMDb rating a title needs to be suggested, see [Catalog.suggested]; 0 means any. */
    val minImdb: Double get() = minImdbValue
    /** Lowest Rotten Tomatoes score a title needs to be suggested, on top of [minImdb]; 0 means any. */
    val minRt: Int get() = minRtValue
    /** Whether liked titles stay on the device: they are not looked up on JustWatch, and suggestions rely on genre. */
    val keepLikes: Boolean get() = keepLikesValue
    /** Whether opening a title may ask IMDb and JustWatch for similar ones. */
    val similarLookup: Boolean get() = similarLookupValue
    /** Whether the curated YouTube series are downloaded and shown, and [MediaWatch] may follow their episodes. */
    val youtube: Boolean get() = youtubeValue
    /** How many films Tonight shows at once, one of [TONIGHT_PICKS]. */
    val tonightPicks: Int get() = tonightPicksValue

    /** Provider codes enabled for [country]: the user's choice, else the `cue.providers` build override (build country only), else the country default. */
    fun enabledCodes(country: String = countryValue): Set<String> {
        providerChoices[country]?.let { return it }
        if (country == BuildConfig.COUNTRY.uppercase(Locale.ROOT)) {
            val override = Providers.parse(BuildConfig.PROVIDERS)
            if (override.isNotEmpty()) return override.map { it.code }.toSet()
        }
        return Providers.defaultsFor(country).map { it.code }.toSet()
    }

    /** Providers to show in the Services list: everything JustWatch lists for the country plus anything enabled by an override. */
    fun selectableProviders(country: String = countryValue): List<Provider> {
        val available = Providers.availableIn(country)
        val extra = enabledCodes(country).mapNotNull { Providers.of(it) }.filter { it !in available }
        return available + extra
    }

    fun snapshot() = FilterSnapshot(enabledCodes(), hiddenGenresValue, hiddenCountriesValue, langModeValue, langsValue, minImdbValue, minRtValue, youtubeValue)

    // ---------- Setters: each persists and bumps [version] only when the value really changed ----------

    private fun commit(edit: SharedPreferences.Editor.() -> Unit) {
        prefs?.edit()?.apply(edit)?.apply()
        version.value++
    }

    fun setCountry(c: String) {
        val v = cleanCountry(c) ?: return
        if (v == countryValue) return
        countryValue = v
        commit { putString("country", v) }
    }

    fun setMetaLanguage(l: String) {
        if (l == metaLanguageValue || l !in META_LANGUAGES) return
        metaLanguageValue = l
        commit { putString("metaLanguage", l) }
    }

    fun setProviders(country: String, codes: Set<String>) {
        if (codes == enabledCodes(country)) return
        providerChoices = providerChoices + (country to codes)
        commit { putStringSet("providers.$country", codes.toSet()) }
    }

    fun resetProviders(country: String) {
        if (!providerChoices.containsKey(country)) return
        providerChoices = providerChoices - country
        commit { remove("providers.$country") }
    }

    fun setHiddenGenres(g: Set<String>) {
        if (g == hiddenGenresValue) return
        hiddenGenresValue = g
        commit { putStringSet("hiddenGenres", g.toSet()) }
    }

    fun setHiddenCountries(c: Set<String>) {
        if (c == hiddenCountriesValue) return
        hiddenCountriesValue = c
        commit { putStringSet("hiddenCountries", c.toSet()) }
    }

    fun setLangMode(m: LangMode) {
        if (m == langModeValue) return
        langModeValue = m
        commit { putString("langMode", m.name) }
    }

    fun setMinImdb(v: Double) {
        if (v == minImdbValue || v !in MIN_IMDB_CHOICES) return
        minImdbValue = v
        commit { putFloat("minImdb", v.toFloat()) }
    }

    fun setMinRt(v: Int) {
        if (v == minRtValue || v !in MIN_RT_CHOICES) return
        minRtValue = v
        commit { putInt("minRt", v) }
    }

    fun setKeepLikes(on: Boolean) {
        if (on == keepLikesValue) return
        keepLikesValue = on
        commit { putBoolean("keepLikes", on) }
    }

    fun setLangs(l: Set<String>) {
        if (l == langsValue) return
        langsValue = l
        commit { putStringSet("langs", l.toSet()) }
    }

    fun setSimilarLookup(on: Boolean) {
        if (on == similarLookupValue) return
        similarLookupValue = on
        commit { putBoolean("similarLookup", on) }
    }

    fun setYoutube(on: Boolean) {
        if (on == youtubeValue) return
        youtubeValue = on
        commit { putBoolean("youtube", on) }
    }

    fun setTonightPicks(n: Int) {
        if (n == tonightPicksValue || n !in TONIGHT_PICKS) return
        tonightPicksValue = n
        commit { putInt("tonightPicks", n) }
    }
}
