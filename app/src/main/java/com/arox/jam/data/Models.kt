package com.arox.jam.data

import org.json.JSONObject

/** A song somebody put in the queue. */
data class QueueItem(
    val id: String,
    val videoId: String,
    val title: String,
    val channel: String,
    val thumbnail: String,
    val durationMs: Long,
    val addedBy: String,
    val guestId: String,
    val addedAt: Long = System.currentTimeMillis(),
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("videoId", videoId)
        .put("title", title)
        .put("channel", channel)
        .put("thumbnail", thumbnail)
        .put("durationMs", durationMs)
        .put("addedBy", addedBy)
        .put("guestId", guestId)
}

/** A search result or a resolved link, before it is queued. */
data class VideoInfo(
    val videoId: String,
    val title: String,
    val channel: String,
    val thumbnail: String,
    val durationMs: Long = 0,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("videoId", videoId)
        .put("title", title)
        .put("channel", channel)
        .put("thumbnail", thumbnail)
        .put("durationMs", durationMs)

    companion object {
        fun thumb(videoId: String) = "https://i.ytimg.com/vi/$videoId/mqdefault.jpg"
    }
}

/** What the YouTube app reports through its media session. */
data class PlayerStatus(
    val connected: Boolean = false,
    val playing: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val reportedTitle: String? = null,
)

enum class PlayerApp(val packageName: String, val label: String) {
    YOUTUBE("com.google.android.youtube", "YouTube"),
    YOUTUBE_MUSIC("com.google.android.apps.youtube.music", "YouTube Music");

    companion object {
        fun from(name: String?) = entries.firstOrNull { it.name == name } ?: YOUTUBE
    }
}

data class JamSettings(
    val jamName: String = "Jam",
    val apiKey: String = "",
    val playerApp: PlayerApp = PlayerApp.YOUTUBE,
    val maxPerGuest: Int = 3,
    val showBubble: Boolean = true,
    val keepAwake: Boolean = true,
    val dimScreen: Boolean = false,
)

object VideoIds {
    private val patterns = listOf(
        Regex("""(?:youtube\.com|music\.youtube\.com)/(?:watch\?(?:[^#]*&)?v=|shorts/|embed/|live/|v/)([A-Za-z0-9_-]{11})"""),
        Regex("""youtu\.be/([A-Za-z0-9_-]{11})"""),
    )
    private val bare = Regex("""^[A-Za-z0-9_-]{11}$""")

    /** Pulls the 11-character video id out of any YouTube / YouTube Music link, or null. */
    fun extract(input: String): String? {
        val text = input.trim()
        if (bare.matches(text)) return text
        for (p in patterns) p.find(text)?.let { return it.groupValues[1] }
        return null
    }
}
