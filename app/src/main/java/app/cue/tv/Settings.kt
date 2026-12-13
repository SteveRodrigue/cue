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
)

/**
 * Runtime settings, persisted in SharedPreferences "settings". Build properties (`cue.country`, `cue.providers`) are
 * only the defaults used until the user changes something in the app.
 *
 * [version] increases on every change; the view model watches it to rebuild the catalog view or to refresh the catalog.
 */
object Settings {
    val DEFAULT_HIDDEN_GENRES = setOf("Kids & Family", "Animation", "Music & Musical")

    /** Metadata languages offered in the app (JustWatch `language` argument). */
    val META_LANGUAGES = listOf("en", "tr", "de", "fr", "es", "it", "nl")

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
    /** Country -> explicitly chosen provider codes. Countries without an entry use the build override or the default list. */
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
        providerChoices = p.all.entries
            .filter { it.key.startsWith("providers.") }
            .mapNotNull { (k, v) -> (v as? Set<*>)?.let { s -> k.removePrefix("providers.") to s.filterIsInstance<String>().toSet() } }
            .toMap()
    }

    val country: String get() = countryValue
    val metaLanguage: String get() = metaLanguageValue
    val hiddenGenres: Set<String> get() = hiddenGenresValue
    val hiddenCountries: Set<String> get() = hiddenCountriesValue
    val langMode: LangMode get() = langModeValue
    val langs: Set<String> get() = langsValue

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

    fun snapshot() = FilterSnapshot(enabledCodes(), hiddenGenresValue, hiddenCountriesValue, langModeValue, langsValue)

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

    fun setLangs(l: Set<String>) {
        if (l == langsValue) return
        langsValue = l
        commit { putStringSet("langs", l.toSet()) }
    }
}
