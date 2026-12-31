package com.arox.jam.server

import com.arox.jam.data.VideoInfo
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

class ApiException(message: String) : Exception(message)

/**
 * Song lookup. Searching needs no key: the phone asks YouTube's own web search. If that ever
 * breaks, an optional YouTube Data API v3 key (stays on the phone) takes over. Links are resolved
 * through oEmbed, which needs no key either.
 */
class YouTubeApi(private val apiKey: () -> String) {

    private data class Cached(val at: Long, val results: List<VideoInfo>)
    private val searchCache = ConcurrentHashMap<String, Cached>()
    private val infoCache = ConcurrentHashMap<String, VideoInfo>()

    val canSearch: Boolean get() = true

    fun search(query: String): List<VideoInfo> {
        val q = query.trim().take(100)
        val cacheKey = q.lowercase()
        searchCache[cacheKey]?.let { if (System.currentTimeMillis() - it.at < 15 * 60_000) return it.results }

        val results = try {
            searchWeb(q)
        } catch (e: Exception) {
            // YouTube's web search changed or refused: fall back to the official API if there is a key.
            if (apiKey().isBlank()) throw ApiException("Die Suche klappt gerade nicht. Füge einen YouTube-Link ein.")
            searchDataApi(q)
        }
        results.forEach { infoCache[it.videoId] = it }
        searchCache[cacheKey] = Cached(System.currentTimeMillis(), results)
        return results
    }

    /**
     * Keyless search through the endpoint youtube.com itself uses (no quota). Unofficial: if
     * YouTube changes its response shape, [search] falls back to the Data API.
     */
    private fun searchWeb(q: String): List<VideoInfo> {
        val body = JSONObject()
            .put(
                "context", JSONObject().put(
                    "client", JSONObject()
                        .put("clientName", "WEB")
                        .put("clientVersion", WEB_CLIENT_VERSION)
                        .put("hl", "de")
                        .put("gl", "DE")
                )
            )
            .put("query", q)
            .put("params", "EgIQAQ==") // filter: videos only
        val json = post("https://www.youtube.com/youtubei/v1/search?prettyPrint=false", body)
        val found = LinkedHashMap<String, VideoInfo>()
        collectVideos(json, found)
        if (found.isEmpty() && !json.toString().contains("\"contents\"")) throw ApiException("Unerwartete Antwort")
        return found.values.take(15)
    }

    private fun collectVideos(node: Any?, out: MutableMap<String, VideoInfo>) {
        if (out.size >= 15) return
        when (node) {
            is JSONObject -> {
                val vr = node.optJSONObject("videoRenderer")
                if (vr != null) {
                    parseVideoRenderer(vr)?.let { out.putIfAbsent(it.videoId, it) }
                    return
                }
                val keys = node.keys()
                while (keys.hasNext()) collectVideos(node.opt(keys.next()), out)
            }
            is JSONArray -> for (i in 0 until node.length()) collectVideos(node.opt(i), out)
        }
    }

    private fun parseVideoRenderer(vr: JSONObject): VideoInfo? {
        val id = vr.optString("videoId")
        if (id.length != 11) return null
        val length = vr.optJSONObject("lengthText")?.optString("simpleText").orEmpty()
        if (length.isBlank()) return null // live streams and upcoming premieres
        return VideoInfo(
            videoId = id,
            title = text(vr.optJSONObject("title")).ifBlank { return null },
            channel = text(vr.optJSONObject("ownerText")).ifBlank { text(vr.optJSONObject("longBylineText")) },
            thumbnail = VideoInfo.thumb(id),
            durationMs = parseClock(length),
        )
    }

    private fun text(o: JSONObject?): String {
        if (o == null) return ""
        o.optString("simpleText").takeIf { it.isNotBlank() }?.let { return it }
        val runs = o.optJSONArray("runs") ?: return ""
        return (0 until runs.length()).joinToString("") { runs.optJSONObject(it)?.optString("text").orEmpty() }
    }

    private fun searchDataApi(q: String): List<VideoInfo> {
        val key = apiKey().trim()
        val searchJson = get(
            "https://www.googleapis.com/youtube/v3/search?part=snippet&type=video&maxResults=12" +
                "&safeSearch=none&q=${enc(q)}&key=${enc(key)}"
        )
        val items = searchJson.optJSONArray("items") ?: return emptyList()
        val basic = (0 until items.length()).mapNotNull { i ->
            val it = items.getJSONObject(i)
            val id = it.optJSONObject("id")?.optString("videoId").orEmpty()
            val sn = it.optJSONObject("snippet") ?: return@mapNotNull null
            if (id.isBlank()) return@mapNotNull null
            if (sn.optString("liveBroadcastContent") == "live") return@mapNotNull null
            VideoInfo(
                videoId = id,
                title = unescape(sn.optString("title")),
                channel = unescape(sn.optString("channelTitle")),
                thumbnail = VideoInfo.thumb(id),
            )
        }
        val durations = runCatching {
            val ids = basic.joinToString(",") { it.videoId }
            val v = get("https://www.googleapis.com/youtube/v3/videos?part=contentDetails&id=$ids&key=${enc(key)}")
            val arr = v.optJSONArray("items")
            buildMap {
                if (arr != null) for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    put(o.optString("id"), parseIsoDuration(o.optJSONObject("contentDetails")?.optString("duration")))
                }
            }
        }.getOrDefault(emptyMap())
        return basic.map { it.copy(durationMs = durations[it.videoId] ?: 0) }
    }

    /** Title and channel for a video id. Uses the key for a duration when there is one. */
    fun resolve(videoId: String): VideoInfo {
        infoCache[videoId]?.let { return it }
        val key = apiKey().trim()
        if (key.isNotBlank()) {
            runCatching {
                val v = get("https://www.googleapis.com/youtube/v3/videos?part=snippet,contentDetails&id=$videoId&key=${enc(key)}")
                val o = v.optJSONArray("items")?.optJSONObject(0)
                if (o != null) {
                    val sn = o.getJSONObject("snippet")
                    val info = VideoInfo(
                        videoId = videoId,
                        title = sn.optString("title"),
                        channel = sn.optString("channelTitle"),
                        thumbnail = VideoInfo.thumb(videoId),
                        durationMs = parseIsoDuration(o.optJSONObject("contentDetails")?.optString("duration")),
                    )
                    infoCache[videoId] = info
                    return info
                }
            }
        }
        val o = try {
            get("https://www.youtube.com/oembed?format=json&url=${enc("https://www.youtube.com/watch?v=$videoId")}")
        } catch (e: ApiException) {
            throw ApiException("Das Video gibt es nicht oder es ist privat.")
        }
        val info = VideoInfo(
            videoId = videoId,
            title = o.optString("title").ifBlank { "YouTube-Video" },
            channel = o.optString("author_name"),
            thumbnail = VideoInfo.thumb(videoId),
        )
        infoCache[videoId] = info
        return info
    }

    private fun post(url: String, body: JSONObject): JSONObject {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 8000
        conn.readTimeout = 8000
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("X-YouTube-Client-Name", "1")
        conn.setRequestProperty("X-YouTube-Client-Version", WEB_CLIENT_VERSION)
        conn.setRequestProperty(
            "User-Agent",
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        )
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code !in 200..299) throw ApiException("YouTube antwortet nicht ($code).")
            return JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        } finally {
            conn.disconnect()
        }
    }

    private fun get(url: String): JSONObject {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 8000
        conn.readTimeout = 8000
        conn.setRequestProperty("Accept", "application/json")
        try {
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val reason = runCatching {
                    JSONObject(body).getJSONObject("error").getJSONArray("errors").getJSONObject(0).optString("reason")
                }.getOrNull()
                throw ApiException(
                    when (reason) {
                        "quotaExceeded", "dailyLimitExceeded" -> "Das Suchlimit für heute ist erreicht. Links funktionieren weiter."
                        "keyInvalid", "badRequest" -> "Der YouTube-API-Schlüssel ist ungültig."
                        else -> "YouTube antwortet nicht ($code)."
                    }
                )
            }
            return JSONObject(body)
        } catch (e: ApiException) {
            throw e
        } catch (e: Exception) {
            throw ApiException("Keine Verbindung zu YouTube. Hat das Handy Internet?")
        } finally {
            conn.disconnect()
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun unescape(s: String) = s
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&lt;", "<").replace("&gt;", ">")

    companion object {
        private const val WEB_CLIENT_VERSION = "2.20241210.01.00"

        /** "3:45" or "1:02:03" → milliseconds. */
        fun parseClock(s: String): Long =
            s.trim().split(':').mapNotNull { it.trim().toLongOrNull() }.fold(0L) { acc, n -> acc * 60 + n } * 1000

        private val iso = Regex("""P(?:(\d+)D)?T?(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?""")
        fun parseIsoDuration(s: String?): Long {
            if (s.isNullOrBlank()) return 0
            val m = iso.matchEntire(s) ?: return 0
            val (d, h, min, sec) = m.destructured
            return ((d.toLongOrNull() ?: 0) * 86400 + (h.toLongOrNull() ?: 0) * 3600 +
                (min.toLongOrNull() ?: 0) * 60 + (sec.toLongOrNull() ?: 0)) * 1000
        }
    }
}
