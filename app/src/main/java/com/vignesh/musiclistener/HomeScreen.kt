package com.vignesh.musiclistener

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.launch

private const val JOINING = "Joining LaRa…"

@Composable
fun HomeScreen() {
    val ctx = LocalContext.current
    val lara = LocalLara.current
    val cs = MaterialTheme.colorScheme
    val prefs = remember { ctx.getSharedPreferences("music_listener", Context.MODE_PRIVATE) }
    var name by rememberSaveable { mutableStateOf(prefs.getString("name", "") ?: "") }
    val lobby by RoomManager.lobby.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { RoomManager.watchLobby(); GalleryStore.start(ctx) }
    var busy by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<(suspend () -> Unit)?>(null) }
    var pendingLabel by remember { mutableStateOf("") }
    var showGallery by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun launchAction(label: String, action: suspend () -> Unit) {
        scope.launch {
            busy = label
            error = null
            try {
                prefs.edit().putString("name", name.trim()).apply()
                action()
                CallService.start(ctx)
            } catch (e: Exception) {
                val msg = e.message ?: "Something went wrong. Try again."
                error = msg
                Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                if (RoomManager.state.value.code != null) RoomManager.leave()
            } finally {
                busy = null
            }
        }
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val action = pending
        pending = null
        val micOk = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (micOk) action?.let { launchAction(pendingLabel, it) }
        else error = "LaRa needs the microphone so you can talk in a room."
    }

    fun start(label: String, action: suspend () -> Unit) {
        if (name.isBlank()) { error = "Type your name first"; return }
        if (busy != null) return
        val needed = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = needed.filter {
            ContextCompat.checkSelfPermission(ctx, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) launchAction(label, action)
        else { pending = action; pendingLabel = label; permLauncher.launch(missing.toTypedArray()) }
    }

    // ---- first open: allow notifications, then let LaRa run in the background
    fun askBatteryOnce() {
        val pm = ctx.getSystemService(android.os.PowerManager::class.java)
        if (pm.isIgnoringBatteryOptimizations(ctx.packageName) || prefs.getBoolean("asked_battery", false)) return
        prefs.edit().putBoolean("asked_battery", true).apply()
        try {
            ctx.startActivity(
                android.content.Intent(
                    android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    android.net.Uri.parse("package:${ctx.packageName}")
                )
            )
        } catch (_: Exception) {}
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        WatchService.start(ctx)
        askBatteryOnce()
    }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            askBatteryOnce()
        }
    }

    // ---- "JOIN" tapped on a notification
    val pendingJoin by AppState.pendingJoin.collectAsStateWithLifecycle()
    LaunchedEffect(pendingJoin) {
        if (pendingJoin) {
            AppState.pendingJoin.value = false
            if (name.isNotBlank()) start(JOINING) { RoomManager.join(name.trim()) }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .bottomGlow(lara.glow)
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // ---- top bar
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                CuteHeadphones(44.dp)
                Spacer(Modifier.weight(1f))
                GalleryButton { showGallery = true }
            }

            // ---- logo
            Column(
                Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PixelLogo(block = 11.dp)
                Text(
                    "TALK · LISTEN · WATCH — TOGETHER",
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant
                )
            }

            // ---- name
            LaraField(
                value = name,
                onChange = { name = it.take(20) },
                label = "YOUR NAME",
                placeholder = "Type your name",
                caps = KeyboardCapitalization.Words
            )

            // ---- error banner (always visible near the top)
            error?.let { msg ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(cs.error.copy(alpha = 0.15f))
                        .border(1.dp, cs.error.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.ErrorOutline, null, tint = cs.error)
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = cs.onSurface)
                }
            }

            // ---- join card (one shared space, no codes)
            val here = lobby
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(CardShape)
                    .background(
                        Brush.linearGradient(
                            listOf(lara.accent2.copy(alpha = 0.85f), lara.accent.copy(alpha = 0.55f), Color(0xFF101014))
                        )
                    )
                    .clickable { start(JOINING) { RoomManager.join(name.trim()) } }
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        Modifier.size(8.dp).clip(CircleShape)
                            .background(if (here.isNotEmpty()) lara.accent else Color.White.copy(alpha = 0.5f))
                    )
                    Text(
                        when (here.size) {
                            0 -> "NOBODY HERE YET"
                            1 -> "${here[0].uppercase()} IS HERE"
                            else -> "${here.size} PEOPLE HERE"
                        },
                        style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.9f)
                    )
                }
                Text(
                    if (here.isNotEmpty()) "Hop in ✦" else "Start the vibe",
                    style = MaterialTheme.typography.headlineSmall, color = Color.White
                )
                Waveform(Modifier.fillMaxWidth().height(36.dp), Color.White)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Talk, listen and watch together.\nTap to join.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                            .testTag("join_button")
                            .clickable { start(JOINING) { RoomManager.join(name.trim()) } },
                        contentAlignment = Alignment.Center
                    ) {
                        if (busy == JOINING) {
                            CircularProgressIndicator(Modifier.size(26.dp), color = Color.Black, strokeWidth = 3.dp)
                        } else {
                            Icon(Icons.Filled.PlayArrow, "Join", tint = Color.Black, modifier = Modifier.size(34.dp))
                        }
                    }
                }
            }

            busy?.let {
                Text(
                    it, style = MaterialTheme.typography.labelMedium, color = lara.accent,
                    modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center
                )
            }
            Spacer(Modifier.height(24.dp))
        }
        if (showGallery) GalleryScreen(onBack = { showGallery = false }, showBack = true)
    }
}

/** Rounded dark text field with a small mono label. */
@Composable
fun LaraField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    placeholder: String,
    caps: KeyboardCapitalization = KeyboardCapitalization.None
) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = cs.onSurface, fontSize = 17.sp, fontFamily = Mono),
            cursorBrush = SolidColor(cs.primary),
            keyboardOptions = KeyboardOptions(capitalization = caps),
            decorationBox = { inner ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(cs.surfaceContainer)
                        .border(1.dp, cs.outline, RoundedCornerShape(18.dp))
                        .padding(horizontal = 16.dp, vertical = 15.dp)
                ) {
                    if (value.isEmpty()) Text(placeholder, color = cs.onSurfaceVariant, fontFamily = Mono)
                    inner()
                }
            }
        )
    }
}

@Composable
fun SetupNeededScreen() {
    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        PixelLogo(block = 8.dp)
        Spacer(Modifier.height(20.dp))
        Text("One-time setup needed", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(12.dp))
        Text("Open Config.kt and paste your Firebase values, then build again.", textAlign = TextAlign.Center)
    }
}
