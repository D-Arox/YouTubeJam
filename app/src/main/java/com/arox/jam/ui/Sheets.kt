package com.arox.jam.ui

import android.content.Intent
import android.net.Uri
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.arox.jam.JamApp
import com.arox.jam.data.AddResult
import com.arox.jam.data.PlayerApp
import com.arox.jam.data.VideoIds
import com.arox.jam.data.VideoInfo
import com.arox.jam.server.ApiException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun jamFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Ice.interactive,
    unfocusedBorderColor = Ice.border,
    focusedContainerColor = Ice.bgRaised,
    unfocusedContainerColor = Ice.bgRaised,
    cursorColor = Ice.interactive,
)

// ── settings ────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(app: JamApp, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val initial = remember { app.repo.settings.value }
    var name by remember { mutableStateOf(initial.jamName) }
    var key by remember { mutableStateOf(initial.apiKey) }
    var showKey by remember { mutableStateOf(false) }
    var player by remember { mutableStateOf(initial.playerApp) }
    var limit by remember { mutableStateOf(initial.maxPerGuest) }
    var bubble by remember { mutableStateOf(initial.showBubble) }
    var awake by remember { mutableStateOf(initial.keepAwake) }
    var dim by remember { mutableStateOf(initial.dimScreen) }

    fun save() = app.repo.updateSettings {
        it.copy(
            jamName = name.trim().ifBlank { "Jam" }.take(40),
            apiKey = key.trim(), playerApp = player, maxPerGuest = limit, showBubble = bubble,
            keepAwake = awake, dimScreen = dim,
        )
    }

    ModalBottomSheet(
        onDismissRequest = { save(); onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Ice.bgSurface,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(bottom = 24.dp).imePadding(),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            Text("Einstellungen", style = MaterialTheme.typography.headlineSmall)

            Section("Name der Jam", "Steht oben auf der Seite deiner Gäste.") {
                OutlinedTextField(
                    value = name, onValueChange = { name = it.take(40) }, singleLine = true,
                    placeholder = { Text("z. B. Silvester bei Max") },
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = jamFieldColors(),
                )
            }

            Section("Abspielen mit", "Die App, in der du Premium nutzt. YouTube hält den Bildschirm an, solange ein Video läuft.") {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    PlayerApp.entries.forEachIndexed { i, p ->
                        SegmentedButton(
                            selected = player == p,
                            onClick = { player = p },
                            shape = SegmentedButtonDefaults.itemShape(i, PlayerApp.entries.size),
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = Ice.interactiveSoft,
                                activeContentColor = Ice.accentText,
                                inactiveContainerColor = Ice.bgRaised,
                                activeBorderColor = Ice.borderStrong,
                                inactiveBorderColor = Ice.border,
                            ),
                        ) { Text(p.label) }
                    }
                }
            }

            Section("Songs pro Gast", "So viele Songs darf jeder gleichzeitig in der Warteschlange haben.") {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 2, 3, 5, 0).forEach { n ->
                        FilterChip(
                            selected = limit == n,
                            onClick = { limit = n },
                            label = { Text(if (n == 0) "Unbegrenzt" else "$n") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Ice.interactiveSoft,
                                selectedLabelColor = Ice.accentText,
                                containerColor = Ice.bgRaised,
                            ),
                        )
                    }
                }
            }

            Section(
                "Ersatz-Schlüssel für die Suche (optional)",
                "Die Suche läuft ohne Schlüssel über YouTube selbst. Falls das mal hakt, springt ein kostenloser " +
                    "YouTube-Data-API-Schlüssel ein (rund 100 Suchen am Tag). Er bleibt auf deinem Handy.",
            ) {
                OutlinedTextField(
                    value = key, onValueChange = { key = it.trim() }, singleLine = true,
                    placeholder = { Text("API-Schlüssel (AIza…)") },
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        TextButton(onClick = { showKey = !showKey }) { Text(if (showKey) "Verbergen" else "Zeigen") }
                    },
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = jamFieldColors(),
                )
                TextButton(
                    onClick = {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://console.cloud.google.com/apis/library/youtube.googleapis.com"))
                        )
                    },
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                ) { Text("Schlüssel in der Google Cloud Console erstellen") }
            }

            ToggleRow(
                "Party-Modus: Handy bleibt wach",
                "Solange die Jam läuft, geht der Bildschirm nicht aus und das Handy sperrt sich nicht. " +
                    "Ist es gesperrt, kann der nächste Song nicht starten. Am besten ans Ladekabel.",
                awake,
            ) { awake = it }
            if (awake) ToggleRow(
                "Bildschirm abdunkeln",
                "Fast schwarz statt voller Helligkeit, spart Akku. YouTube läuft trotzdem weiter.",
                dim,
            ) { dim = it }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Jam-Blase über YouTube", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Kleine Anzeige mit der Warteschlange. Auf Android 15 und neuer braucht die Jam sie, um den nächsten Song zu starten.",
                        style = MaterialTheme.typography.bodySmall, color = Ice.textMuted,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(checked = bubble, onCheckedChange = { bubble = it })
            }
        }
    }
}

@Composable
private fun ToggleRow(title: String, help: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(help, style = MaterialTheme.typography.bodySmall, color = Ice.textMuted)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun Section(title: String, help: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(help, style = MaterialTheme.typography.bodySmall, color = Ice.textMuted)
        }
        content()
    }
}

// ── host adds a song ────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSongSheet(app: JamApp, onDismiss: () -> Unit, onAdded: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val results = remember { mutableStateListOf<VideoInfo>() }
    val added = remember { mutableStateListOf<String>() }

    fun run() {
        val q = query.trim()
        if (q.length < 2) return
        loading = true; error = null
        scope.launch {
            try {
                val list = withContext(Dispatchers.IO) {
                    val id = if (q.contains("youtu", true)) VideoIds.extract(q) else null
                    when {
                        id != null -> listOf(app.api.resolve(id))
                        q.contains("youtu", true) -> throw ApiException("Das ist kein gültiger YouTube-Link.")
                        else -> app.api.search(q)
                    }
                }
                results.clear(); results.addAll(list)
                if (list.isEmpty()) error = "Nichts gefunden."
            } catch (e: Exception) {
                error = e.message ?: "Das hat nicht geklappt."
            } finally {
                loading = false
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Ice.bgSurface,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).imePadding()) {
            Text("Song hinzufügen", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                placeholder = { Text(if (app.api.canSearch) "Suchen oder Link einfügen" else "YouTube-Link einfügen") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = {
                    if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else if (query.isNotEmpty()) IconButton(onClick = { query = ""; results.clear() }) { Icon(Icons.Rounded.Close, "Leeren") }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { run() }),
                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = jamFieldColors(),
            )
            error?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = Ice.danger, modifier = Modifier.padding(top = 8.dp))
            }
            LazyColumn(Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 520.dp).padding(top = 8.dp)) {
                items(results, key = { it.videoId }) { r ->
                    val done = r.videoId in added
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(
                            model = r.thumbnail, contentDescription = null, contentScale = ContentScale.Crop,
                            modifier = Modifier.width(88.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(Ice.bgRaised),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(r.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOf(r.channel, if (r.durationMs > 0) fmt(r.durationMs) else "").filter { it.isNotBlank() }.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = Ice.textMuted, maxLines = 1,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        FilledIconButton(
                            onClick = {
                                if (done) return@FilledIconButton
                                when (val res = app.repo.addSong(r, guestId = "host", guestName = "Host", isHost = true)) {
                                    is AddResult.Added -> { added.add(r.videoId); onAdded("Hinzugefügt · Platz ${res.position}") }
                                    is AddResult.Rejected -> error = res.reason
                                }
                            },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = if (done) Ice.success.copy(alpha = 0.16f) else Ice.interactive,
                                contentColor = if (done) Ice.success else Ice.onInteractive,
                            ),
                        ) { Icon(if (done) Icons.Rounded.Check else Icons.Rounded.Add, "Hinzufügen") }
                    }
                    HorizontalDivider(color = Ice.border)
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

// ── QR for the room ─────────────────────────────────────────────────────────

@Composable
fun BigQrDialog(url: String, jamName: String, onDismiss: () -> Unit) {
    val view = LocalView.current
    DisposableEffect(Unit) {
        val window = (view.context as? android.app.Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().background(Ice.bgPage).clickable(onClick = onDismiss).navigationBarsPadding(),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(28.dp)) {
                Text(jamName, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Scannen, Song suchen, hinzufügen.",
                    style = MaterialTheme.typography.bodyLarge, color = Ice.textSecondary, textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(28.dp))
                QrTile(url, modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp), quietZone = 22.dp, corner = 24.dp)
                Spacer(Modifier.height(20.dp))
                Text(url.removePrefix("http://"), style = MaterialTheme.typography.titleMedium, color = Ice.accentText)
                Text(
                    "Im selben WLAN wie dieses Handy",
                    style = MaterialTheme.typography.bodySmall, color = Ice.textMuted,
                )
                Spacer(Modifier.height(28.dp))
                Text("Tippen zum Schließen", style = MaterialTheme.typography.labelMedium, color = Ice.textMuted)
            }
        }
    }
}
