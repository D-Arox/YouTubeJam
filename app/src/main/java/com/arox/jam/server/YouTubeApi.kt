package com.arox.jam.server

import com.arox.jam.data.VideoInfo
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

class ApiException(message: String) : Exception(message)

/**
 * Song lookup. Searching uses the YouTube Data API v3 with the host's own key (the key never
 * leaves the phone: guests call the phone, the phone calls Google). Links are resolved through
 * oEmbed, which needs no key.
 */
class YouTubeApi(private val apiKey: () -> String) {

    private data class Cached(val at: Long, val results: List<VideoInfo>)
    private val searchCache = ConcurrentHashMap<String, Cached>()
    private val infoCache = ConcurrentHashMap<String, VideoInfo>()

    val canSearch: Boolean get() = apiKey().isNotBlank()

    fun search(query: String): List<VideoInfo> {
        val key = apiKey().trim()
        if (key.isBlank()) throw ApiException("Suche ist aus. Füge einen YouTube-Link ein.")
        val q = query.trim().take(100)
        val cacheKey = q.lowercase()
        searchCache[cacheKey]?.let { if (System.currentTimeMillis() - it.at < 15 * 60_000) return it.results }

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
        // One extra cheap call (1 quota unit) for durations, so guests see how long a song is.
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
        val results = basic.map { it.copy(durationMs = durations[it.videoId] ?: 0) }
        results.forEach { infoCache[it.videoId] = it }
        searchCache[cacheKey] = Cached(System.currentTimeMillis(), results)
        return results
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
