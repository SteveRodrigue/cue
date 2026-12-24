package app.cue.tv

import androidx.compose.ui.graphics.Color

/**
 * A streaming service the catalog can contain.
 *
 * @property code JustWatch package short name; also the stable id stored in catalog.json and used in `cue.providers`.
 * @property androidPkg Android TV package id, or null when unknown (such services open through their web link).
 * @property short Label used on a focused poster that has a single service.
 * @property tiny Label used when a poster has several services.
 * @property aliases Additional JustWatch short names that denote the same service in some countries
 *   (for example Prime Video is `prv` in most countries and `amp` in others; Paramount+ has several plan packages).
 * @property altPkgs Package ids of other regional builds of the same Android TV app, used when [androidPkg] is not installed.
 */
data class Provider(
    val code: String,
    val label: String,
    val androidPkg: String?,
    val short: String,
    val tiny: String,
    val color: Color,
    val aliases: List<String> = emptyList(),
    val altPkgs: List<String> = emptyList(),
) {
    /** Every JustWatch short name that maps to this provider. */
    val jwCodes: List<String> get() = listOf(code) + aliases
}

/**
 * Registry of known providers and the per-country service lists.
 *
 * The per-country lists were built from JustWatch's `packages(country, platform: WEB)` response: a provider is listed for
 * a country only when JustWatch reports one of its short names with the FLATRATE monetization type there. Availability
 * changes over time, so sync additionally intersects the enabled providers with the live package list.
 */
object Providers {
    val NETFLIX = Provider("nfx", "Netflix", "com.netflix.ninja", "NETFLIX", "NF", Color(0xFFE50914))
    val PRIME = Provider("prv", "Prime Video", "com.amazon.amazonvideo.livingroom", "PRIME", "PV", Color(0xFF00A8E1), listOf("amp"))
    val HBO = Provider("mxx", "HBO Max", "com.wbd.stream", "MAX", "MAX", Color(0xFF8A4DFF))
    val APPLE = Provider("atp", "Apple TV", "com.apple.atve.androidtv.appletv", "TV+", "TV+", Color(0xFFE8E8ED))
    val YOUTUBE = Provider("yt", "YouTube", "com.google.android.youtube.tv", "YOUTUBE", "YT", Color(0xFFFF3B30))

    private val DISNEY = Provider("dnp", "Disney+", "com.disney.disneyplus", "DISNEY+", "D+", Color(0xFF3B6CFF))
    private val HULU = Provider("hlu", "Hulu", "com.hulu.livingroomplus", "HULU", "HULU", Color(0xFF1CE783))
    // com.cbs.ott is the US app; Canada and other countries have a separate one, com.cbs.ca
    private val PARAMOUNT = Provider("pmp", "Paramount+", "com.cbs.ott", "PARAMOUNT+", "P+", Color(0xFF0064FF), listOf("ppp", "ppe", "pba"), listOf("com.cbs.ca"))
    private val PEACOCK = Provider("pct", "Peacock", null, "PEACOCK", "PCK", Color(0xFFFFD400), listOf("pcp"))
    private val CRUNCHYROLL = Provider("cru", "Crunchyroll", "com.crunchyroll.crunchyroid", "CRUNCHY", "CR", Color(0xFFF47521))
    private val MUBI = Provider("mbi", "MUBI", null, "MUBI", "MUBI", Color(0xFF9AA7FF))
    private val STARZ = Provider("stz", "Starz", null, "STARZ", "STZ", Color(0xFF00B7C3))
    private val MGM = Provider("epx", "MGM+", null, "MGM+", "MGM", Color(0xFFD4A24C))
    private val AMC = Provider("acp", "AMC+", null, "AMC+", "AMC", Color(0xFF2DB3FF))
    private val BRITBOX = Provider("bbo", "BritBox", null, "BRITBOX", "BB", Color(0xFFE0457B))
    private val BBC = Provider("bbc", "BBC iPlayer", null, "iPLAYER", "BBC", Color(0xFFFF4E8A))
    private val ITVX = Provider("itv", "ITVX", null, "ITVX", "ITVX", Color(0xFFB4E33D))
    private val C4 = Provider("al4", "Channel 4", null, "CHANNEL 4", "C4", Color(0xFF7BDCB5))
    private val C5 = Provider("myf", "Channel 5", null, "5", "5", Color(0xFF3FA9F5))
    private val NOW = Provider("ntv", "NOW", null, "NOW", "NOW", Color(0xFF00D1B2))
    private val CANAL = Provider("cpd", "Canal+", null, "CANAL+", "C+", Color(0xFFE8E8ED))
    private val TF1 = Provider("tf1", "TF1+", null, "TF1+", "TF1", Color(0xFFFF6A3D))
    private val M6 = Provider("sxp", "M6+", null, "M6+", "M6", Color(0xFFFFB400))
    private val RTL = Provider("rps", "RTL+", null, "RTL+", "RTL", Color(0xFFFF4D4D))
    private val JOYN = Provider("jyn", "Joyn", null, "JOYN", "JOYN", Color(0xFFFF5CA8))
    private val WOW = Provider("sko", "WOW", null, "WOW", "WOW", Color(0xFF5CC8FF))
    private val ARD = Provider("dem", "ARD Mediathek", null, "ARD", "ARD", Color(0xFF4F8DFF))
    private val ZDF = Provider("zdf", "ZDF", null, "ZDF", "ZDF", Color(0xFFFF8A3D))
    private val VIDEOLAND = Provider("vil", "Videoland", null, "VIDEOLAND", "VL", Color(0xFFFF4D6D))
    private val NPO = Provider("npo", "NPO Start", null, "NPO", "NPO", Color(0xFFFF8F3D))
    private val VIAPLAY = Provider("vip", "Viaplay", null, "VIAPLAY", "VP", Color(0xFFFF4DA6))
    private val SKYSHOWTIME = Provider("sst", "SkyShowtime", null, "SKYSHOWTIME", "SST", Color(0xFF7A7CFF))
    private val MOVISTAR = Provider("mp9", "Movistar Plus+", null, "MOVISTAR+", "M+", Color(0xFF3CC6FF))
    private val FILMIN = Provider("fil", "Filmin", null, "FILMIN", "FIL", Color(0xFFFFC857))
    private val ATRES = Provider("atr", "Atres Player", null, "ATRES", "AP", Color(0xFFFF6B6B))
    private val RTVE = Provider("rtv", "RTVE", null, "RTVE", "RTVE", Color(0xFF6BB5FF))
    private val RAI = Provider("rai", "RaiPlay", null, "RAIPLAY", "RAI", Color(0xFF4DA3FF))
    private val MEDIASET = Provider("msp", "Mediaset Infinity", null, "INFINITY", "INF", Color(0xFFFF9F43))
    private val TIMVISION = Provider("tvi", "TIMVISION", null, "TIMVISION", "TIM", Color(0xFF5C7CFF))
    private val DISCOVERY = Provider("dpe", "Discovery+", null, "DISCOVERY+", "D+", Color(0xFF3D7BFF), listOf("dpu"))
    private val STAN = Provider("stn", "Stan", null, "STAN", "STAN", Color(0xFF2E8BFF))
    private val BINGE = Provider("bng", "Binge", null, "BINGE", "BNG", Color(0xFF6FE3C1))
    private val FOXTEL = Provider("ftp", "Foxtel", null, "FOXTEL", "FOX", Color(0xFFFF6A3D))
    private val CRAVE = Provider("crv", "Crave", null, "CRAVE", "CRV", Color(0xFF4DB8FF))
    private val EXXEN = Provider("exn", "Exxen", null, "EXXEN", "EXX", Color(0xFFFFD43B))
    private val TABII = Provider("tab", "tabii", null, "TABII", "TAB", Color(0xFF63E6BE))
    private val TVPLUS = Provider("ttp", "TV+", null, "TV+", "TV+", Color(0xFF4DA8FF))
    private val TOD = Provider("tdt", "TOD", null, "TOD", "TOD", Color(0xFFFF7A59))

    /** All providers, in display order. Netflix, Prime Video, HBO Max, Apple TV and YouTube keep their positions first. */
    val all: List<Provider> = listOf(
        NETFLIX, PRIME, HBO, APPLE, YOUTUBE,
        DISNEY, HULU, PARAMOUNT, PEACOCK, CRUNCHYROLL, MUBI, STARZ, MGM, AMC, BRITBOX,
        BBC, ITVX, C4, C5, NOW, CANAL, TF1, M6, RTL, JOYN, WOW, ARD, ZDF,
        VIDEOLAND, NPO, VIAPLAY, SKYSHOWTIME, MOVISTAR, FILMIN, ATRES, RTVE, RAI, MEDIASET, TIMVISION, DISCOVERY,
        STAN, BINGE, FOXTEL, CRAVE, EXXEN, TABII, TVPLUS, TOD,
    )

    private val byCode: Map<String, Provider> = buildMap {
        all.forEach { p -> p.jwCodes.forEach { putIfAbsent(it, p) } }
    }

    /** Looks a provider up by its code or any alias. */
    fun of(code: String): Provider? = byCode[code]

    /** Fallback for countries without an entry below: the services the catalog always supported. */
    private val FALLBACK = listOf("nfx", "prv", "mxx", "atp")

    /**
     * Services JustWatch lists as subscription (FLATRATE) for each country, restricted to the registry.
     * Apple TV is available everywhere in this list: JustWatch does not list it for TR, but the Apple web API covers it.
     */
    private val AVAILABLE: Map<String, List<String>> = mapOf(
        "TR" to listOf("nfx", "prv", "mxx", "atp", "dnp", "cru", "mbi", "exn", "tab", "ttp", "tdt"),
        "US" to listOf("nfx", "prv", "mxx", "atp", "dnp", "hlu", "pmp", "pct", "cru", "mbi", "stz", "epx", "acp", "bbo", "dpe"),
        "GB" to listOf("nfx", "prv", "mxx", "atp", "dnp", "pmp", "cru", "mbi", "bbc", "itv", "al4", "myf", "ntv", "dpe"),
        "DE" to listOf("nfx", "prv", "mxx", "atp", "dnp", "pmp", "cru", "mbi", "rps", "jyn", "sko", "dem", "zdf", "dpe"),
        "FR" to listOf("nfx", "prv", "mxx", "atp", "dnp", "pmp", "cru", "mbi", "cpd", "tf1", "sxp"),
        "NL" to listOf("nfx", "prv", "mxx", "atp", "dnp", "cru", "mbi", "cpd", "vil", "npo", "vip", "sst"),
        "ES" to listOf("nfx", "prv", "mxx", "atp", "dnp", "cru", "mbi", "sst", "mp9", "fil", "atr", "rtv"),
        "IT" to listOf("nfx", "prv", "mxx", "atp", "dnp", "pmp", "cru", "mbi", "ntv", "rai", "msp", "tvi", "dpe"),
        "CA" to listOf("nfx", "prv", "atp", "dnp", "pmp", "cru", "mbi", "acp", "bbo", "dpe", "crv"),
        "AU" to listOf("nfx", "prv", "mxx", "atp", "dnp", "pmp", "cru", "mbi", "acp", "bbo", "stn", "bng", "ftp"),
    )

    /** Services enabled by default for each country (major subscription services with an Android TV app). */
    private val DEFAULTS: Map<String, List<String>> = mapOf(
        "TR" to listOf("nfx", "prv", "mxx", "atp", "dnp", "exn", "tab", "ttp", "tdt"),
        "US" to listOf("nfx", "prv", "mxx", "atp", "dnp", "hlu", "pmp", "pct"),
        "GB" to listOf("nfx", "prv", "mxx", "atp", "dnp", "pmp", "bbc", "itv", "al4", "myf", "ntv"),
        "DE" to listOf("nfx", "prv", "mxx", "atp", "dnp", "pmp", "rps", "jyn", "sko"),
        "FR" to listOf("nfx", "prv", "mxx", "atp", "dnp", "pmp", "cpd", "tf1", "sxp"),
        "NL" to listOf("nfx", "prv", "mxx", "atp", "dnp", "vil", "npo", "vip", "sst"),
        "ES" to listOf("nfx", "prv", "mxx", "atp", "dnp", "sst", "mp9", "fil", "atr"),
        "IT" to listOf("nfx", "prv", "mxx", "atp", "dnp", "pmp", "rai", "msp", "tvi", "ntv"),
        "CA" to listOf("nfx", "prv", "atp", "dnp", "pmp", "crv"),
        "AU" to listOf("nfx", "prv", "mxx", "atp", "dnp", "pmp", "stn", "bng"),
    )

    private fun resolve(codes: List<String>): List<Provider> = codes.mapNotNull { byCode[it] }.distinct()

    /** Providers the user can toggle for [country]. */
    fun availableIn(country: String): List<Provider> = resolve(AVAILABLE[country] ?: FALLBACK)

    /** Providers enabled out of the box for [country]. */
    fun defaultsFor(country: String): List<Provider> = resolve(DEFAULTS[country] ?: FALLBACK)

    /** Parses a comma separated provider list (the `cue.providers` property); unknown codes are ignored. */
    fun parse(csv: String): List<Provider> =
        resolve(csv.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() })
}
