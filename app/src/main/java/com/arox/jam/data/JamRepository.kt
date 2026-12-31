package com.arox.jam.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

/** Result of a guest trying to add a song. */
sealed interface AddResult {
    data class Added(val item: QueueItem, val position: Int) : AddResult
    data class Rejected(val reason: String) : AddResult
}

data class JamState(
    val running: Boolean = false,
    val joinUrl: String? = null,
    val nowPlaying: QueueItem? = null,
    val queue: List<QueueItem> = emptyList(),
    val history: List<QueueItem> = emptyList(),
    val player: PlayerStatus = PlayerStatus(),
    val guests: Map<String, String> = emptyMap(), // guestId -> name
    val lastError: String? = null,
)

/**
 * Single source of truth for the jam. The web server (guests), the player controller and the UI
 * all read and write through here, so every change is serialized with [lock].
 */
class JamRepository(context: Context) {
    private val prefs = context.getSharedPreferences("jam", Context.MODE_PRIVATE)
    private val lock = Any()

    private val _state = MutableStateFlow(JamState())
    val state: StateFlow<JamState> = _state.asStateFlow()

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<JamSettings> = _settings.asStateFlow()

    // ── settings ────────────────────────────────────────────────────────────
    private fun loadSettings() = JamSettings(
        jamName = prefs.getString("jamName", null) ?: "Jam",
        apiKey = prefs.getString("apiKey", null) ?: "",
        playerApp = PlayerApp.from(prefs.getString("playerApp", null)),
        maxPerGuest = prefs.getInt("maxPerGuest", 3),
        showBubble = prefs.getBoolean("showBubble", true),
        keepAwake = prefs.getBoolean("keepAwake", true),
        dimScreen = prefs.getBoolean("dimScreen", false),
    )

    fun updateSettings(transform: (JamSettings) -> JamSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        prefs.edit()
            .putString("jamName", next.jamName)
            .putString("apiKey", next.apiKey.trim())
            .putString("playerApp", next.playerApp.name)
            .putInt("maxPerGuest", next.maxPerGuest)
            .putBoolean("showBubble", next.showBubble)
            .putBoolean("keepAwake", next.keepAwake)
            .putBoolean("dimScreen", next.dimScreen)
            .apply()
    }

    // ── lifecycle ───────────────────────────────────────────────────────────
    fun setRunning(running: Boolean, joinUrl: String?) =
        _state.update { it.copy(running = running, joinUrl = joinUrl) }

    fun setPlayer(status: PlayerStatus) {
        if (_state.value.player != status) _state.update { it.copy(player = status) }
    }

    fun setError(message: String?) = _state.update { it.copy(lastError = message) }

    // ── guests ──────────────────────────────────────────────────────────────
    fun addSong(info: VideoInfo, guestId: String, guestName: String, isHost: Boolean = false): AddResult {
        synchronized(lock) {
            val s = _state.value
            val name = guestName.trim().take(24).ifBlank { "Gast" }
            if (s.nowPlaying?.videoId == info.videoId || s.queue.any { it.videoId == info.videoId }) {
                return AddResult.Rejected("Der Song ist schon in der Warteschlange.")
            }
            val limit = _settings.value.maxPerGuest
            if (!isHost && limit > 0 && s.queue.count { it.guestId == guestId } >= limit) {
                return AddResult.Rejected(
                    if (limit == 1) "Du hast schon einen Song in der Warteschlange. Warte, bis er läuft."
                    else "Du hast schon $limit Songs in der Warteschlange. Warte, bis einer läuft."
                )
            }
            val item = QueueItem(
                id = UUID.randomUUID().toString().take(8),
                videoId = info.videoId,
                title = info.title,
                channel = info.channel,
                thumbnail = info.thumbnail,
                durationMs = info.durationMs,
                addedBy = name,
                guestId = guestId,
            )
            _state.update {
                it.copy(queue = it.queue + item, guests = it.guests + (guestId to name))
            }
            return AddResult.Added(item, _state.value.queue.size)
        }
    }

    /** Guests may remove their own songs; the host ([guestId] == null) may remove any. */
    fun remove(itemId: String, guestId: String?): Boolean {
        synchronized(lock) {
            val item = _state.value.queue.firstOrNull { it.id == itemId } ?: return false
            if (guestId != null && item.guestId != guestId) return false
            _state.update { s -> s.copy(queue = s.queue.filterNot { it.id == itemId }) }
            return true
        }
    }

    // ── host queue editing ──────────────────────────────────────────────────
    fun move(itemId: String, delta: Int) = synchronized(lock) {
        _state.update { s ->
            val list = s.queue.toMutableList()
            val from = list.indexOfFirst { it.id == itemId }
            if (from < 0) return@update s
            val to = (from + delta).coerceIn(0, list.lastIndex)
            list.add(to, list.removeAt(from))
            s.copy(queue = list)
        }
    }

    fun playNextUp(itemId: String) = synchronized(lock) {
        _state.update { s ->
            val item = s.queue.firstOrNull { it.id == itemId } ?: return@update s
            s.copy(queue = listOf(item) + s.queue.filterNot { it.id == itemId })
        }
    }

    fun clearQueue() = synchronized(lock) { _state.update { it.copy(queue = emptyList()) } }

    // ── player ──────────────────────────────────────────────────────────────
    /** Moves the head of the queue into "now playing" and returns it, or null if the queue is empty. */
    fun advance(): QueueItem? = synchronized(lock) {
        val s = _state.value
        val next = s.queue.firstOrNull()
        val history = (listOfNotNull(s.nowPlaying) + s.history).take(30)
        _state.value = s.copy(nowPlaying = next, queue = s.queue.drop(1), history = history)
        next
    }

    fun clearNowPlaying() = synchronized(lock) {
        _state.update { s ->
            s.copy(nowPlaying = null, history = (listOfNotNull(s.nowPlaying) + s.history).take(30))
        }
    }
}
