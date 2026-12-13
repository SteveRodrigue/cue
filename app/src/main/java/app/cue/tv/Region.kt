package app.cue.tv

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Region-dependent values, derived from the country in [Settings]. The country defaults to the Gradle property
 * `cue.country` (exposed as [BuildConfig.COUNTRY]) until the user picks another one in the app.
 */
object Region {
    /** ISO 3166-1 alpha-2 country code, upper case (e.g. "TR", "US"). */
    val country: String get() = Settings.country

    /** Country -> Apple TV storefront id. Countries missing here skip the Apple TV+ sync. */
    private val APPLE_STOREFRONTS = mapOf(
        "TR" to "143480", "US" to "143441", "GB" to "143444", "DE" to "143443", "FR" to "143442",
        "NL" to "143452", "ES" to "143454", "IT" to "143450", "CA" to "143455", "AU" to "143460",
    )

    /** Country -> Accept-Language header value. */
    private val ACCEPT_LANGUAGE = mapOf(
        "TR" to "tr-TR,tr;q=0.9", "US" to "en-US,en;q=0.9", "GB" to "en-GB,en;q=0.9", "DE" to "de-DE,de;q=0.9",
        "FR" to "fr-FR,fr;q=0.9", "NL" to "nl-NL,nl;q=0.9", "ES" to "es-ES,es;q=0.9", "IT" to "it-IT,it;q=0.9",
        "CA" to "en-CA,en;q=0.9", "AU" to "en-AU,en;q=0.9",
    )

    /** Countries selectable in the app (the ones with a known storefront and language). */
    val countries: List<String> = APPLE_STOREFRONTS.keys.toList()

    /** Apple storefront id for the current country, or null when unknown. */
    val appleStorefront: String? get() = APPLE_STOREFRONTS[country]

    val acceptLanguage: String get() = ACCEPT_LANGUAGE[country] ?: "en-US,en;q=0.9"

    /** Primary language code of the country (e.g. "tr"). */
    val language: String get() = acceptLanguage.substringBefore('-')

    private val locales = ConcurrentHashMap<String, Locale>()

    /** Locale used for case-folding and matching titles. */
    val locale: Locale get() = language.let { l -> locales.getOrPut(l) { Locale(l) } }
}
