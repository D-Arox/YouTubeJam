package com.arox.jam.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.arox.jam.JamApp
import com.arox.jam.JamService
import com.arox.jam.R
import com.arox.jam.data.JamState
import com.arox.jam.data.QueueItem
import com.arox.jam.player.MediaWatcherService
import kotlinx.coroutines.launch

private data class Permissions(val mediaAccess: Boolean, val overlay: Boolean, val notifications: Boolean) {
    val allGood get() = mediaAccess && overlay && notifications
}

private fun readPermissions(context: Context) = Permissions(
    mediaAccess = MediaWatcherService.isGranted(context),
    overlay = Settings.canDrawOverlays(context),
    notifications = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HostScreen(app: JamApp) {
    val context = LocalContext.current
    val state by app.repo.state.collectAsStateWithLifecycle()
    val settings by app.repo.settings.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var resumeTick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumeTick++ }
    val perms = remember(resumeTick) { readPermissions(context) }

    var showSettings by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    var showBigQr by remember { mutableStateOf(false) }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { resumeTick++ }

    Scaffold(
        containerColor = Ice.bgPage,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Ice.bgPage),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(painterResource(R.drawable.fox_logo), null, Modifier.size(30.dp))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(settings.jamName, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            LiveLabel(state.running)
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { showSettings = true }) { Icon(Icons.Rounded.Settings, "Einstellungen") }
                },
            )
        },
    ) { inner ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = inner.calculateTopPadding() + 4.dp,
                bottom = inner.calculateBottomPadding() + 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.lastError?.let { err ->
                item(key = "error") { Banner(err) }
            }
            if (!perms.allGood) {
                item(key = "setup") {
                    SetupCard(
                        perms = perms,
                        onMedia = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
                        onOverlay = {
                            context.startActivity(
                                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                            )
                        },
                        onNotifications = {
                            if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        },
                    )
                }
            }

            if (!state.running) {
                item(key = "start") {
                    StartCard(ready = perms.mediaAccess && perms.overlay, playerLabel = settings.playerApp.label) {
                        JamService.start(context)
                    }
                }
            } else {
                item(key = "qr") {
                    JoinCard(
                        url = state.joinUrl,
                        onFullscreen = { showBigQr = true },
                        onShare = {
                            state.joinUrl?.let { url ->
                                context.startActivity(
                                    Intent.createChooser(
                                        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url),
                                        "Jam-Link teilen",
                                    )
                                )
                            }
                        },
                    )
                }
                item(key = "now") {
                    NowPlayingCard(
                        state = state,
                        onPlayPause = { app.service?.player?.togglePause() },
                        onSkip = { app.service?.player?.skip() },
                    )
                }
                item(key = "queueHeader") {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 12.dp, start = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Als Nächstes", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        if (state.queue.isNotEmpty()) {
                            Text(
                                if (state.queue.size == 1) "1 Song" else "${state.queue.size} Songs",
                                style = MaterialTheme.typography.bodySmall, color = Ice.textMuted,
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                        TextButton(onClick = { showAdd = true }) {
                            Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Song")
                        }
                    }
                }
                if (state.queue.isEmpty()) {
                    item(key = "emptyQueue") { EmptyQueue() }
                } else {
                    items(state.queue, key = { it.id }) { item ->
                        val index = state.queue.indexOf(item)
                        QueueRow(
                            item = item,
                            index = index,
                            isLast = index == state.queue.lastIndex,
                            onPlayNext = { app.repo.playNextUp(item.id) },
                            onUp = { app.repo.move(item.id, -1) },
                            onDown = { app.repo.move(item.id, 1) },
                            onRemove = {
                                app.repo.remove(item.id, null)
                                scope.launch { snackbar.showSnackbar("„${item.title.take(40)}“ entfernt") }
                            },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
                item(key = "stop") {
                    OutlinedButton(
                        onClick = { JamService.stop(context) },
                        modifier = Modifier.fillMaxWidth().padding(top = 20.dp).height(48.dp),
                        border = BorderStroke(1.dp, Ice.danger.copy(alpha = 0.35f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Ice.danger),
                    ) { Text("Jam beenden") }
                }
            }
        }
    }

    if (showSettings) SettingsSheet(app, onDismiss = { showSettings = false })
    if (showAdd) AddSongSheet(app, onDismiss = { showAdd = false }, onAdded = { msg ->
        scope.launch { snackbar.showSnackbar(msg) }
    })
    if (showBigQr) state.joinUrl?.let { BigQrDialog(url = it, jamName = settings.jamName, onDismiss = { showBigQr = false }) }
}

// ── pieces ──────────────────────────────────────────────────────────────────

@Composable
private fun LiveLabel(running: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(7.dp).clip(CircleShape)
                .background(if (running) Ice.success else Ice.textMuted)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            if (running) "Live · Gäste können Songs hinzufügen" else "Bereit",
            style = MaterialTheme.typography.bodySmall, color = Ice.textSecondary,
        )
    }
}

@Composable
fun JamCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = Ice.bgSurface,
        border = BorderStroke(1.dp, Ice.border),
        content = content,
    )
}

@Composable
private fun Banner(text: String) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Ice.warning.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, Ice.warning.copy(alpha = 0.28f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.WarningAmber, null, tint = Ice.warning, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = Ice.textPrimary)
        }
    }
}

@Composable
private fun SetupCard(perms: Permissions, onMedia: () -> Unit, onOverlay: () -> Unit, onNotifications: () -> Unit) {
    JamCard {
        Column(Modifier.padding(vertical = 16.dp)) {
            Text(
                "Einmal einrichten",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Text(
                "Damit die Jam YouTube steuern kann, braucht sie drei Freigaben.",
                style = MaterialTheme.typography.bodyMedium, color = Ice.textSecondary,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 8.dp),
            )
            SetupRow(
                Icons.Rounded.Visibility, "Wiedergabe mitlesen",
                "Zugriff auf Benachrichtigungen, damit die Jam sieht, wann ein Song zu Ende ist. Jam suchen und einschalten.",
                perms.mediaAccess, onMedia,
            )
            SetupRow(
                Icons.Rounded.Layers, "Über anderen Apps einblenden",
                "Nötig, damit der nächste Song in YouTube starten kann, während YouTube offen ist.",
                perms.overlay, onOverlay,
            )
            SetupRow(
                Icons.Rounded.Notifications, "Mitteilungen",
                "Zeigt, dass die Jam läuft, mit Überspringen und Beenden.",
                perms.notifications, onNotifications,
            )
        }
    }
}

@Composable
private fun SetupRow(icon: ImageVector, title: String, text: String, done: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = !done, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(10.dp))
                .background(if (done) Ice.success.copy(alpha = 0.14f) else Ice.interactiveSoft),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = if (done) Ice.success else Ice.accentText, modifier = Modifier.size(20.dp)) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(text, style = MaterialTheme.typography.bodySmall, color = Ice.textMuted)
        }
        Spacer(Modifier.width(12.dp))
        if (done) Text("Erledigt", style = MaterialTheme.typography.labelMedium, color = Ice.success)
        else FilledTonalButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 14.dp)) { Text("Erlauben") }
    }
}

@Composable
private fun StartCard(ready: Boolean, playerLabel: String, onStart: () -> Unit) {
    JamCard {
        Box {
            Box(
                Modifier.matchParentSize()
                    .background(Brush.radialGradient(listOf(Ice.interactive.copy(alpha = 0.18f), Color.Transparent), radius = 700f))
            )
            Column(Modifier.padding(20.dp)) {
                Icon(
                    Icons.AutoMirrored.Rounded.QueueMusic, null, tint = Ice.accentText,
                    modifier = Modifier.size(36.dp),
                )
                Spacer(Modifier.height(16.dp))
                Text("Lass deine Gäste die Musik aussuchen", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Gäste scannen den QR-Code, suchen Songs und füllen die Warteschlange. " +
                        "Gespielt wird über deine $playerLabel-App, mit deinem Premium: ohne Werbung.",
                    style = MaterialTheme.typography.bodyMedium, color = Ice.textSecondary,
                )
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = onStart,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Rounded.PlayArrow, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Jam starten")
                }
                if (!ready) {
                    Text(
                        "Ohne die Freigaben oben läuft nach jedem Song YouTubes eigene Wiedergabe weiter.",
                        style = MaterialTheme.typography.bodySmall, color = Ice.textMuted,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun JoinCard(url: String?, onFullscreen: () -> Unit, onShare: () -> Unit) {
    JamCard {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (url != null) {
                    QrTile(
                        url,
                        modifier = Modifier.width(132.dp).clickable(onClick = onFullscreen),
                        quietZone = 10.dp, corner = 12.dp,
                    )
                } else {
                    Box(
                        Modifier.size(132.dp).clip(RoundedCornerShape(12.dp)).background(Ice.bgRaised),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Rounded.Wifi, null, tint = Ice.textMuted, modifier = Modifier.size(32.dp)) }
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text("Scannen und mitmachen", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Gäste müssen im selben WLAN sein wie dein Handy, oder in deinem Hotspot.",
                        style = MaterialTheme.typography.bodySmall, color = Ice.textSecondary,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        url?.removePrefix("http://") ?: "Kein WLAN",
                        style = MaterialTheme.typography.labelMedium, color = Ice.accentText,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onFullscreen, enabled = url != null, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Fullscreen, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Groß zeigen")
                }
                FilledTonalButton(onClick = onShare, enabled = url != null, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Share, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Link teilen")
                }
            }
        }
    }
}

@Composable
private fun NowPlayingCard(state: JamState, onPlayPause: () -> Unit, onSkip: () -> Unit) {
    val now = state.nowPlaying
    JamCard(Modifier.animateContentSize()) {
        if (now == null) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(Ice.bgRaised),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.PlaylistPlay, null, tint = Ice.textMuted) }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (state.queue.isEmpty()) "Warte auf den ersten Song" else "Startet gleich",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        if (state.queue.isEmpty()) "Sobald jemand etwas hinzufügt, startet YouTube automatisch."
                        else "Der nächste Song wird in YouTube geöffnet.",
                        style = MaterialTheme.typography.bodySmall, color = Ice.textMuted,
                    )
                }
            }
            return@JamCard
        }
        Column {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                AsyncImage(
                    model = "https://i.ytimg.com/vi/${now.videoId}/hqdefault.jpg",
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().background(Ice.bgRaised),
                )
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(0.45f to Color.Transparent, 1f to Ice.bgSurface.copy(alpha = 0.96f))
                    )
                )
            }
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp).padding(top = 0.dp)) {
                Text("Läuft gerade", style = MaterialTheme.typography.labelMedium, color = Ice.accentText)
                Spacer(Modifier.height(4.dp))
                Text(now.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    listOf(now.channel, "von ${now.addedBy}").filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = Ice.textSecondary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                val dur = state.player.durationMs.takeIf { it > 0 } ?: now.durationMs
                val frac = if (dur > 0) (state.player.positionMs.toFloat() / dur).coerceIn(0f, 1f) else 0f
                val animated by animateFloatAsState(frac, tween(900), label = "progress")
                Spacer(Modifier.height(14.dp))
                Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Ice.bgOverlay)) {
                    Box(Modifier.fillMaxWidth(animated).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(Ice.stripe))
                }
                Spacer(Modifier.height(6.dp))
                Row {
                    Text(fmt(state.player.positionMs), style = MaterialTheme.typography.bodySmall, color = Ice.textMuted)
                    Spacer(Modifier.weight(1f))
                    Text(fmt(dur), style = MaterialTheme.typography.bodySmall, color = Ice.textMuted)
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AnimatedVisibility(!state.player.connected, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.weight(1f)) {
                        Text(
                            "YouTube meldet sich nicht. Ist die Freigabe „Wiedergabe mitlesen“ an?",
                            style = MaterialTheme.typography.bodySmall, color = Ice.textMuted,
                        )
                    }
                    if (state.player.connected) Spacer(Modifier.weight(1f))
                    FilledIconButton(
                        onClick = onPlayPause,
                        modifier = Modifier.size(52.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = Ice.interactive),
                    ) {
                        Icon(
                            if (state.player.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            if (state.player.playing) "Pause" else "Abspielen",
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    FilledTonalIconButton(onClick = onSkip, modifier = Modifier.size(52.dp)) {
                        Icon(Icons.Rounded.SkipNext, "Überspringen")
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyQueue() {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .border(1.dp, Ice.border, RoundedCornerShape(14.dp))
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "Noch nichts in der Warteschlange. Zeig deinen Gästen den QR-Code.",
            style = MaterialTheme.typography.bodyMedium, color = Ice.textMuted,
        )
    }
}

@Composable
private fun QueueRow(
    item: QueueItem,
    index: Int,
    isLast: Boolean,
    onPlayNext: () -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "${index + 1}", style = MaterialTheme.typography.labelMedium, color = Ice.textMuted,
            modifier = Modifier.width(22.dp),
        )
        Box {
            AsyncImage(
                model = item.thumbnail, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.width(88.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(Ice.bgRaised),
            )
            if (item.durationMs > 0) {
                Text(
                    fmt(item.durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp)
                        .clip(RoundedCornerShape(4.dp)).background(Color(0xD1060810)).padding(horizontal = 4.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                "von ${item.addedBy}", style = MaterialTheme.typography.bodySmall, color = Ice.textMuted,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Optionen", tint = Ice.textSecondary) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = Ice.bgRaised) {
                if (index > 0) {
                    DropdownMenuItem(
                        text = { Text("Als Nächstes spielen") },
                        leadingIcon = { Icon(Icons.Rounded.PlaylistPlay, null) },
                        onClick = { menu = false; onPlayNext() },
                    )
                    DropdownMenuItem(
                        text = { Text("Nach oben") },
                        leadingIcon = { Icon(Icons.Rounded.ArrowUpward, null) },
                        onClick = { menu = false; onUp() },
                    )
                }
                if (!isLast) {
                    DropdownMenuItem(
                        text = { Text("Nach unten") },
                        leadingIcon = { Icon(Icons.Rounded.ArrowDownward, null) },
                        onClick = { menu = false; onDown() },
                    )
                }
                DropdownMenuItem(
                    text = { Text("Entfernen", color = Ice.danger) },
                    leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = Ice.danger) },
                    onClick = { menu = false; onRemove() },
                )
            }
        }
    }
}

fun fmt(ms: Long): String {
    if (ms <= 0) return "0:00"
    val s = ms / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val r = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, r) else "%d:%02d".format(m, r)
}
