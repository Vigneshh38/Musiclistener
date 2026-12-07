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
import androidx.compose.material.icons.filled.GraphicEq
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
import kotlinx.coroutines.launch

private const val CREATING = "Creating room…"
private const val JOINING = "Joining…"

@Composable
fun HomeScreen() {
    val ctx = LocalContext.current
    val lara = LocalLara.current
    val cs = MaterialTheme.colorScheme
    val prefs = remember { ctx.getSharedPreferences("music_listener", Context.MODE_PRIVATE) }
    var name by rememberSaveable { mutableStateOf(prefs.getString("name", "") ?: "") }
    var code by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<(suspend () -> Unit)?>(null) }
    var pendingLabel by remember { mutableStateOf("") }
    val online by RoomManager.online.collectAsStateWithLifecycle()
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
                Box(
                    Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Color.White),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Filled.GraphicEq, null, tint = Color.Black) }
                Spacer(Modifier.weight(1f))
                Pill(if (online) "ONLINE" else "CONNECTING", dot = if (online) lara.accent else Color(0xFFFFC53D))
                Spacer(Modifier.size(8.dp))
                Pill("4 MAX")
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

            // ---- theme picker
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "THEME · ${lara.name.uppercase()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant
                )
                ThemePicker(ctx)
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

            // ---- create card (gradient, like a "now playing" card)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(CardShape)
                    .background(
                        Brush.linearGradient(
                            listOf(lara.accent2.copy(alpha = 0.85f), lara.accent.copy(alpha = 0.55f), Color(0xFF101014))
                        )
                    )
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("NEW ROOM", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f))
                Text("Start the party", style = MaterialTheme.typography.headlineSmall, color = Color.White)
                Waveform(Modifier.fillMaxWidth().height(36.dp), Color.White)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "You get a 6-letter code.\nSend it to friends.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                            .clickable { start(CREATING) { RoomManager.createRoom(name.trim()) } },
                        contentAlignment = Alignment.Center
                    ) {
                        if (busy == CREATING) {
                            CircularProgressIndicator(Modifier.size(26.dp), color = Color.Black, strokeWidth = 3.dp)
                        } else {
                            Icon(Icons.Filled.PlayArrow, "Create room", tint = Color.Black, modifier = Modifier.size(34.dp))
                        }
                    }
                }
            }

            // ---- join card
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(CardShape)
                    .background(cs.surfaceContainer)
                    .border(1.dp, cs.outline, CardShape)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("JOIN A FRIEND", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                CodeBoxes(code) { v -> code = v.uppercase().filter { it.isLetterOrDigit() }.take(6) }
                val ready = code.length == 6
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(50))
                        .background(if (ready) lara.accent else cs.surfaceVariant)
                        .clickable(enabled = ready) { start(JOINING) { RoomManager.joinRoom(code, name.trim()) } }
                        .padding(vertical = 14.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (busy == JOINING) {
                        CircularProgressIndicator(Modifier.size(20.dp), color = Color.Black, strokeWidth = 2.dp)
                    } else {
                        val c = if (ready) Color.Black else cs.onSurfaceVariant
                        Text("JOIN ROOM", style = MaterialTheme.typography.labelLarge, color = c)
                        Spacer(Modifier.size(8.dp))
                        Icon(Icons.Filled.ArrowForward, null, tint = c)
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

/** 6 letter boxes for the room code (the real text field is hidden behind them). */
@Composable
private fun CodeBoxes(code: String, onChange: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val lara = LocalLara.current
    BasicTextField(
        value = code,
        onValueChange = onChange,
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
        decorationBox = { _ ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                repeat(6) { i ->
                    val ch = code.getOrNull(i)?.toString() ?: ""
                    val active = i == code.length
                    Box(
                        Modifier
                            .weight(1f)
                            .height(54.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(cs.surfaceVariant)
                            .border(
                                if (active) 2.dp else 1.dp,
                                if (active) lara.accent else cs.outline,
                                RoundedCornerShape(14.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(ch, style = CodeStyle.copy(fontSize = 22.sp, letterSpacing = 0.sp), color = cs.onSurface)
                    }
                }
            }
        }
    )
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
