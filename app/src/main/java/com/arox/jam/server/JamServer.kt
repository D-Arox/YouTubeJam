package com.arox.jam.server

import android.content.Context
import com.arox.jam.data.AddResult
import com.arox.jam.data.JamRepository
import com.arox.jam.data.VideoIds
import fi.iki.elonen.NanoHTTPD
import org.json.JSONArray
import org.json.JSONObject
import java.io.FileNotFoundException

/**
 * The guest-facing side: a tiny web server on the phone. Guests on the same Wi-Fi open the page
 * from the QR code, search, and queue songs. Everything is JSON over plain HTTP on the LAN.
 */
class JamServer(
    private val context: Context,
    private val repo: JamRepository,
    private val api: YouTubeApi,
    port: Int,
) : NanoHTTPD(port) {

    // Very small rate limit per guest so one phone cannot hammer the search quota.
    private val lastSearch = HashMap<String, Long>()

    override fun serve(session: IHTTPSession): Response = try {
        route(session)
    } catch (e: Exception) {
        json(Response.Status.INTERNAL_ERROR, JSONObject().put("error", "Da ist etwas schiefgelaufen."))
    }

    private fun route(session: IHTTPSession): Response {
        val uri = session.uri
        return when {
            uri == "/" || uri == "/index.html" -> asset("web/index.html", "text/html; charset=utf-8")
            uri.startsWith("/static/") -> {
                val name = uri.removePrefix("/static/")
                if (name.contains("..")) notFound() else asset("web/$name", mime(name), cache = true)
            }
            uri == "/api/state" -> json(Response.Status.OK, stateJson(session.parameters["g"]?.firstOrNull()))
            uri == "/api/search" -> search(session)
            uri == "/api/add" && session.method == Method.POST -> add(session)
            uri == "/api/remove" && session.method == Method.POST -> remove(session)
            uri == "/favicon.ico" -> asset("web/fox.png", "image/png", cache = true)
            else -> notFound()
        }
    }

    private fun stateJson(guestId: String?): JSONObject {
        val s = repo.state.value
        val settings = repo.settings.value
        val queue = JSONArray()
        s.queue.forEach { queue.put(it.toJson().apply { remove("guestId"); put("mine", it.guestId == guestId) }) }
        val now = s.nowPlaying?.toJson()?.apply { remove("guestId") }
        return JSONObject()
            .put("jamName", settings.jamName)
            .put("running", s.running)
            .put("canSearch", api.canSearch)
            .put("maxPerGuest", settings.maxPerGuest)
            .put("nowPlaying", now ?: JSONObject.NULL)
            .put("queue", queue)
            .put(
                "player", JSONObject()
                    .put("playing", s.player.playing)
                    .put("positionMs", s.player.positionMs)
                    .put("durationMs", s.player.durationMs)
                    .put("at", System.currentTimeMillis())
            )
    }

    private fun search(session: IHTTPSession): Response {
        val q = session.parameters["q"]?.firstOrNull().orEmpty().trim()
        val guest = session.parameters["g"]?.firstOrNull().orEmpty()
        if (q.length < 2) return json(Response.Status.OK, JSONObject().put("results", JSONArray()))

        // A pasted link is not a search: resolve it directly (no quota).
        if (q.contains("youtu", ignoreCase = true)) {
            val id = VideoIds.extract(q) ?: return error("Das ist kein gültiger YouTube-Link.")
            return try {
                json(Response.Status.OK, JSONObject().put("results", JSONArray().put(api.resolve(id).toJson())))
            } catch (e: ApiException) {
                error(e.message ?: "Link konnte nicht geladen werden.")
            }
        }

        synchronized(lastSearch) {
            val now = System.currentTimeMillis()
            if (now - (lastSearch[guest] ?: 0) < 1200) return error("Nicht so schnell – kurz warten.")
            lastSearch[guest] = now
        }
        return try {
            val arr = JSONArray()
            api.search(q).forEach { arr.put(it.toJson()) }
            json(Response.Status.OK, JSONObject().put("results", arr))
        } catch (e: ApiException) {
            error(e.message ?: "Suche fehlgeschlagen.")
        }
    }

    private fun add(session: IHTTPSession): Response {
        val body = readJson(session) ?: return error("Ungültige Anfrage.")
        if (!repo.state.value.running) return error("Die Jam ist gerade pausiert.")
        val videoId = VideoIds.extract(body.optString("videoId")) ?: return error("Kein gültiges Video.")
        val guestId = body.optString("guestId").take(40).ifBlank { return error("Ungültige Anfrage.") }
        val name = body.optString("name")
        val info = try {
            api.resolve(videoId)
        } catch (e: ApiException) {
            return error(e.message ?: "Video konnte nicht geladen werden.")
        }
        return when (val r = repo.addSong(info, guestId, name)) {
            is AddResult.Added -> json(
                Response.Status.OK,
                JSONObject().put("ok", true).put("position", r.position).put("title", r.item.title)
            )
            is AddResult.Rejected -> error(r.reason)
        }
    }

    private fun remove(session: IHTTPSession): Response {
        val body = readJson(session) ?: return error("Ungültige Anfrage.")
        val ok = repo.remove(body.optString("id"), body.optString("guestId"))
        return if (ok) json(Response.Status.OK, JSONObject().put("ok", true))
        else error("Du kannst nur deine eigenen Songs entfernen.")
    }

    // ── helpers ─────────────────────────────────────────────────────────────
    private fun readJson(session: IHTTPSession): JSONObject? {
        return try {
            val files = HashMap<String, String>()
            session.parseBody(files)
            val body = files["postData"] ?: return null
            JSONObject(body)
        } catch (e: Exception) {
            null
        }
    }

    private fun asset(path: String, mime: String, cache: Boolean = false): Response = try {
        val bytes = context.assets.open(path).use { it.readBytes() }
        newFixedLengthResponse(Response.Status.OK, mime, bytes.inputStream(), bytes.size.toLong()).apply {
            addHeader("Cache-Control", if (cache) "public, max-age=86400" else "no-cache")
        }
    } catch (e: FileNotFoundException) {
        notFound()
    }

    private fun json(status: Response.Status, obj: JSONObject): Response =
        newFixedLengthResponse(status, "application/json; charset=utf-8", obj.toString()).apply {
            addHeader("Cache-Control", "no-store")
        }

    private fun error(message: String) =
        json(Response.Status.BAD_REQUEST, JSONObject().put("error", message))

    private fun notFound() = newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found")

    private fun mime(name: String) = when (name.substringAfterLast('.')) {
        "css" -> "text/css; charset=utf-8"
        "js" -> "application/javascript; charset=utf-8"
        "png" -> "image/png"
        "svg" -> "image/svg+xml"
        "ttf" -> "font/ttf"
        "woff2" -> "font/woff2"
        else -> "application/octet-stream"
    }
}
