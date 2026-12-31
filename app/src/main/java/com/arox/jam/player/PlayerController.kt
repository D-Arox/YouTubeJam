package com.arox.jam.player

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import com.arox.jam.data.JamRepository
import com.arox.jam.data.PlayerApp
import com.arox.jam.data.PlayerStatus
import com.arox.jam.data.QueueItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Plays the queue through the real YouTube (or YouTube Music) app so the host's Premium applies:
 * no ads, background play. It starts each song with a deep link, then watches the app's media
 * session. Shortly before a song ends — or as soon as YouTube switches to something we did not
 * start (autoplay) — it starts the next song from the queue.
 */
class PlayerController(
    private val context: Context,
    private val repo: JamRepository,
    private val scope: CoroutineScope,
) {
    private val sessions = context.getSystemService(MediaSessionManager::class.java)
    private var loop: Job? = null

    private var controller: MediaController? = null
    private var launchedAtMs = 0L          // elapsedRealtime of our last deep link
    private var titleBeforeLaunch: String? = null
    private var confirmedTitle: String? = null
    private var sawPlaying = false
    private var advancing = false

    /** Starts watching. The first song starts as soon as something is in the queue. */
    fun start() {
        if (loop?.isActive == true) return
        loop = scope.launch {
            while (isActive) {
                runCatching { tick() }.onFailure { Log.w(TAG, "tick failed", it) }
                delay(500)
            }
        }
    }

    fun stop() {
        loop?.cancel()
        loop = null
        controller = null
        repo.setPlayer(PlayerStatus())
    }

    /** Host pressed skip (or the song ended): play the next queued song. */
    fun skip() {
        if (repo.state.value.queue.isEmpty()) {
            controller?.transportControls?.pause()
            repo.clearNowPlaying()
        } else {
            playNext()
        }
    }

    fun togglePause() {
        val c = findController() ?: run {
            // YouTube is not open (yet): treat "play" as "start the queue".
            if (repo.state.value.nowPlaying == null) playNext()
            return
        }
        if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls.pause()
        else c.transportControls.play()
    }

    private fun tick() {
        val state = repo.state.value
        val c = findController()
        publishStatus(c)

        val now = state.nowPlaying
        if (now == null) {
            // Idle: start automatically when the first song arrives.
            if (state.queue.isNotEmpty() && !advancing) playNext()
            return
        }
        if (c == null) return

        val sinceLaunch = SystemClock.elapsedRealtime() - launchedAtMs
        if (sinceLaunch < 2500) return

        val pb = c.playbackState
        val title = c.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
        val playing = pb?.state == PlaybackState.STATE_PLAYING

        // Learn which title the YouTube app reports for the song we started.
        if (confirmedTitle == null && title != null && playing) {
            if (title != titleBeforeLaunch || sinceLaunch > 10_000) confirmedTitle = title
        }
        if (playing && confirmedTitle != null) sawPlaying = true
        val confirmed = confirmedTitle ?: return

        // 1) YouTube moved on by itself (autoplay / end screen) → our next song.
        if (title != null && title != confirmed) {
            onSongEnded(); return
        }
        // 2) About to end → cut over before autoplay kicks in.
        val duration = c.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val position = estimatePosition(pb)
        if (playing && duration > 15_000 && position >= duration - END_MARGIN_MS) {
            onSongEnded(); return
        }
        // 3) Playback stopped after it had been playing.
        if (sawPlaying && (pb?.state == PlaybackState.STATE_STOPPED || pb?.state == PlaybackState.STATE_NONE)) {
            onSongEnded()
        }
    }

    private fun onSongEnded() {
        if (repo.state.value.queue.isNotEmpty()) {
            playNext()
        } else {
            // Nothing queued: let YouTube's own autoplay keep the party going until someone adds a song.
            repo.clearNowPlaying()
            confirmedTitle = null
        }
    }

    private fun playNext() {
        if (advancing) return
        advancing = true
        try {
            val item = repo.advance() ?: return
            titleBeforeLaunch = findController()?.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            confirmedTitle = null
            sawPlaying = false
            launchedAtMs = SystemClock.elapsedRealtime()
            launch(item)
        } finally {
            advancing = false
        }
    }

    private fun launch(item: QueueItem) {
        val app = repo.settings.value.playerApp
        val uri = when (app) {
            PlayerApp.YOUTUBE -> Uri.parse("vnd.youtube:${item.videoId}")
            PlayerApp.YOUTUBE_MUSIC -> Uri.parse("https://music.youtube.com/watch?v=${item.videoId}")
        }
        val intent = Intent(Intent.ACTION_VIEW, uri)
            .setPackage(app.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
            repo.setError(null)
        } catch (e: ActivityNotFoundException) {
            repo.setError("${app.label} ist nicht installiert.")
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=${item.videoId}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        } catch (e: SecurityException) {
            repo.setError("Android hat das Starten blockiert. Erlaube „Über anderen Apps einblenden“.")
        }
    }

    private fun findController(): MediaController? {
        if (!MediaWatcherService.isGranted(context)) {
            controller = null
            return null
        }
        val pkg = repo.settings.value.playerApp.packageName
        val active = try {
            sessions?.getActiveSessions(MediaWatcherService.component(context)).orEmpty()
        } catch (e: SecurityException) {
            emptyList()
        }
        controller = active.firstOrNull { it.packageName == pkg }
        return controller
    }

    private fun publishStatus(c: MediaController?) {
        if (c == null) {
            repo.setPlayer(PlayerStatus(connected = false))
            return
        }
        val pb = c.playbackState
        repo.setPlayer(
            PlayerStatus(
                connected = true,
                playing = pb?.state == PlaybackState.STATE_PLAYING,
                // Rounded so the state flow does not emit twice a second for nothing.
                positionMs = estimatePosition(pb) / 1000 * 1000,
                durationMs = c.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0,
                reportedTitle = c.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE),
            )
        )
    }

    private fun estimatePosition(pb: PlaybackState?): Long {
        if (pb == null) return 0
        if (pb.state != PlaybackState.STATE_PLAYING || pb.lastPositionUpdateTime <= 0) return pb.position
        val elapsed = SystemClock.elapsedRealtime() - pb.lastPositionUpdateTime
        return pb.position + (elapsed * pb.playbackSpeed).toLong()
    }

    companion object {
        private const val TAG = "JamPlayer"
        private const val END_MARGIN_MS = 1200L
    }
}
