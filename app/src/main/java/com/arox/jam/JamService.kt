package com.arox.jam

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.arox.jam.player.OverlayBubble
import com.arox.jam.player.PlayerController
import com.arox.jam.server.JamServer
import com.arox.jam.server.Network
import com.arox.jam.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * Runs the jam in the background: the guest web server, the YouTube driver, the overlay pill and
 * the ongoing notification. Keeps Wi-Fi and the CPU awake so guests can still reach the phone
 * while the screen shows YouTube.
 */
class JamService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var app: JamApp
    private var server: JamServer? = null
    lateinit var player: PlayerController
        private set
    private lateinit var bubble: OverlayBubble
    private var wifiLock: WifiManager.WifiLock? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        app = application as JamApp
        player = PlayerController(this, app.repo, scope)
        bubble = OverlayBubble(this)
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { stopJam(); return START_NOT_STICKY }
            ACTION_SKIP -> { player.skip(); return START_STICKY }
        }
        if (server == null) startJam()
        return START_STICKY
    }

    private fun startJam() {
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, buildNotification(0, null),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
        app.service = this

        var started: JamServer? = null
        var port = 8080
        while (started == null && port < 8090) {
            val s = JamServer(this, app.repo, app.api, port)
            try {
                s.start(5000, false)
                started = s
            } catch (e: IOException) {
                port++
            }
        }
        server = started
        if (started == null) {
            app.repo.setError("Der Jam-Server konnte nicht starten.")
            stopJam()
            return
        }
        val ip = Network.localIpv4()
        val url = ip?.let { "http://$it:$port" }
        app.repo.setRunning(true, url)
        app.repo.setError(if (ip == null) "Kein WLAN gefunden. Verbinde dich mit einem WLAN oder schalte den Hotspot ein." else null)

        acquireLocks()
        player.start()

        scope.launch {
            combine(app.repo.state, app.repo.settings) { s, settings ->
                listOf(s.queue.size, s.nowPlaying?.title, settings.showBubble, settings.keepAwake, settings.dimScreen)
            }.distinctUntilChanged().collect { v ->
                val queued = v[0] as Int
                val title = v[1] as String?
                getSystemService(NotificationManager::class.java)
                    .notify(NOTIFICATION_ID, buildNotification(queued, title))
                if (v[2] as Boolean) { bubble.show(); bubble.update(queued) } else bubble.hideBubbleOnly()
                bubble.setAwake(keep = v[3] as Boolean, dim = v[4] as Boolean)
            }
        }
        // The phone's address can change (Wi-Fi switch, hotspot on). Refresh it now and then.
        scope.launch {
            while (true) {
                kotlinx.coroutines.delay(10_000)
                val fresh = Network.localIpv4()?.let { "http://$it:$port" }
                if (fresh != app.repo.state.value.joinUrl) {
                    app.repo.setRunning(true, fresh)
                    if (fresh != null) app.repo.setError(null)
                }
            }
        }
    }

    private fun stopJam() {
        player.stop()
        server?.stop()
        server = null
        bubble.hide()
        releaseLocks()
        app.repo.setRunning(false, null)
        app.service = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (server != null) {
            server?.stop()
            server = null
            app.repo.setRunning(false, null)
        }
        player.stop()
        bubble.hide()
        releaseLocks()
        if (app.service === this) app.service = null
        scope.cancel()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun acquireLocks() {
        val wifi = applicationContext.getSystemService(WifiManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= 29) WifiManager.WIFI_MODE_FULL_HIGH_PERF else WifiManager.WIFI_MODE_FULL
        wifiLock = wifi?.createWifiLock(mode, "jam:wifi")?.apply { setReferenceCounted(false); acquire() }
        wakeLock = getSystemService(PowerManager::class.java)
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "jam:cpu")
            ?.apply { setReferenceCounted(false); acquire(12 * 60 * 60 * 1000L) }
    }

    private fun releaseLocks() {
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wifiLock = null
        wakeLock = null
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Jam läuft", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Zeigt, dass deine Jam läuft und Gäste Songs hinzufügen können"
                setShowBadge(false)
            }
        )
    }

    private fun buildNotification(queued: Int, nowTitle: String?): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        fun action(a: String, req: Int) = PendingIntent.getService(
            this, req, Intent(this, JamService::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE
        )
        val text = when {
            nowTitle != null && queued > 0 -> "$nowTitle · $queued als Nächstes"
            nowTitle != null -> nowTitle
            queued > 0 -> "$queued Songs in der Warteschlange"
            else -> "Warte auf den ersten Song"
        }
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_jam)
            .setContentTitle("Jam läuft")
            .setContentText(text)
            .setColor(0xFF5A90BD.toInt())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(0, "Überspringen", action(ACTION_SKIP, 1))
            .addAction(0, "Jam beenden", action(ACTION_STOP, 2))
            .build()
    }

    companion object {
        private const val CHANNEL = "jam"
        private const val NOTIFICATION_ID = 7
        const val ACTION_STOP = "com.arox.jam.STOP"
        const val ACTION_SKIP = "com.arox.jam.SKIP"

        fun start(context: Context) =
            ContextCompat.startForegroundService(context, Intent(context, JamService::class.java))

        fun stop(context: Context) =
            context.startService(Intent(context, JamService::class.java).setAction(ACTION_STOP))
    }
}
