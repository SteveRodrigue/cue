package app.cue.tv

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** A series with all episodes on an official YouTube channel: episode video ids in order. */
data class YtShow(val id: String, val playlist: String, val videos: List<String>, val trailer: String?) {
    val episodeCount get() = videos.size
    /** n: 1-based episode number */
    fun video(n: Int): String? = videos.getOrNull(n - 1)
}

/**
 * Hand-picked official YouTube series (optional assets/youtube.json) ->
 * filesDir/youtube_catalog.json. Works independently of JustWatch; with no youtube.json, or while
 * [Settings.youtube] is off, it is a no-op.
 */
object YtSync {
    private const val TAG = "Cue"
    fun file(ctx: Context) = File(ctx.filesDir, "youtube_catalog.json")

    fun curated(ctx: Context): JSONArray =
        runCatching { JSONArray(ctx.assets.open("youtube.json").bufferedReader().readText()) }.getOrDefault(JSONArray())

    @Synchronized
    fun run(ctx: Context) {
        if (!Settings.youtube) return
        val list = curated(ctx)
        val titles = JSONArray(); val shows = JSONArray()
        for (i in 0 until list.length()) {
            if (!Settings.youtube) return // turned off while this runs
            val e = list.getJSONObject(i)
            runCatching {
                val pl = e.getString("playlist")
                val vids = playlistVideos(pl)
                if (vids.isEmpty()) error("empty playlist $pl")
                val trailerFirst = e.optBoolean("trailerFirst", false)
                val trailer = if (trailerFirst) vids.first() else null
                val episodes = if (trailerFirst) vids.drop(1) else vids
                val imdbId = e.optString("imdb").takeIf { it.isNotEmpty() }
                val meta = imdbId?.let { runCatching { imdbSuggestion(it, e.getString("title")) }.getOrNull() }
                val id = "yt:$pl"
                val t = Title(
                    id = id, isShow = true, title = e.getString("title"), originalTitle = null,
                    year = meta?.optInt("y")?.takeIf { it > 0 } ?: e.optInt("year").takeIf { it > 0 },
                    runtime = null,
                    description = e.optString("description").takeIf { it.isNotEmpty() },
                    poster = meta?.optJSONObject("i")?.optString("imageUrl")?.takeIf { it.isNotEmpty() }
                        ?.replace("._V1_.", "._V1_UX300_.") ?: "https://i.ytimg.com/vi/${episodes.first()}/hqdefault.jpg",
                    backdrop = "https://i.ytimg.com/vi/${episodes.first()}/maxresdefault.jpg",
                    age = null, countries = listOf(Region.country),
                    genres = e.optJSONArray("genres")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList(),
                    cast = e.optJSONArray("cast")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList(),
                    directors = emptyList(), imdb = null, imdbVotes = null, rt = null,
                    seasons = e.optInt("seasons").takeIf { it > 0 }, popularity = 50,
                    offers = listOf(Offer(Providers.YOUTUBE, "https://www.youtube.com/playlist?list=$pl", null, null)),
                )
                titles.put(t.toJson())
                shows.put(JSONObject().put("id", id).put("pl", pl).put("v", JSONArray(episodes)).apply { trailer?.let { put("tr", it) } })
            }.onFailure { Log.w(TAG, "yt ${e.optString("title")}", it) }
        }
        if (titles.length() == 0) return // keep the old file if the network failed
        val tmp = File(ctx.filesDir, "youtube_catalog.tmp")
        tmp.writeText(JSONObject().put("titles", titles).put("shows", shows).toString())
        tmp.renameTo(file(ctx))
    }

    fun load(ctx: Context): Pair<List<Title>, Map<String, YtShow>> {
        val f = file(ctx); if (!f.exists()) return emptyList<Title>() to emptyMap()
        return runCatching {
            val j = JSONObject(f.readText())
            val ts = j.getJSONArray("titles").let { a -> (0 until a.length()).map { Title.fromJson(a.getJSONObject(it)) } }
            val ss = j.getJSONArray("shows").let { a ->
                (0 until a.length()).map { a.getJSONObject(it) }.associate { o ->
                    val v = o.getJSONArray("v"); o.getString("id") to
                        YtShow(o.getString("id"), o.getString("pl"), (0 until v.length()).map { v.getString(it) }, o.optString("tr").takeIf { it.isNotEmpty() })
                }
            }
            ts to ss
        }.onFailure { Log.w(TAG, "yt load", it) }.getOrDefault(emptyList<Title>() to emptyMap())
    }

    /** Video ids on the playlist page, in order (first 100). */
    private fun playlistVideos(pl: String): List<String> {
        val html = get("https://www.youtube.com/playlist?list=$pl&hl=${Region.language}")
        val start = html.indexOf("var ytInitialData").takeIf { it >= 0 } ?: 0
        val ids = LinkedHashSet<String>()
        Regex("\"videoId\":\"([\\w-]{11})\"").findAll(html, start).forEach { ids += it.groupValues[1] }
        return ids.toList()
    }

    private fun imdbSuggestion(imdbId: String, title: String): JSONObject? {
        val q = title.lowercase().filter { it.isLetterOrDigit() }.ifEmpty { "x" }
        val j = JSONObject(get("https://v3.sg.media-imdb.com/suggestion/${q.first()}/${java.net.URLEncoder.encode(title.lowercase(), "UTF-8")}.json"))
        val d = j.optJSONArray("d") ?: return null
        return (0 until d.length()).map { d.getJSONObject(it) }.firstOrNull { it.optString("id") == imdbId }
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 20_000; c.readTimeout = 30_000
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131 Safari/537.36")
        c.setRequestProperty("Accept-Language", Region.acceptLanguage)
        return c.inputStream.bufferedReader().use { it.readText() }
    }
}
