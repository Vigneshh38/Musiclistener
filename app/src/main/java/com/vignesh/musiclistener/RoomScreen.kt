package com.vignesh.musiclistener

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.BitmapFactory
import android.media.projection.MediaProjectionManager
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack
import java.net.URL

private const val TAB_WATCH = 0
private const val TAB_MUSIC = 1
private const val TAB_CHAT = 2

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RoomScreen(st: RoomManager.UiState) {
    val ctx = LocalContext.current
    val activity = ctx as Activity
    val lara = LocalLara.current
    val cs = MaterialTheme.colorScheme
    val clipboard = LocalClipboardManager.current
    val now by MusicSync.now.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(TAB_MUSIC) }
    var fullscreen by remember { mutableStateOf(false) }
    var themeMenu by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    val webView = rememberMusicWebView()
    val imeVisible = WindowInsets.isImeVisible

    val shareLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { r ->
        val data = r.data
        if (r.resultCode == Activity.RESULT_OK && data != null) {
            CallService.startShare(ctx, r.resultCode, data, true)
        }
    }

    fun shareScreen() {
        val mpm = ctx.getSystemService(MediaProjectionManager::class.java)
        shareLauncher.launch(mpm.createScreenCaptureIntent())
    }

    fun copyCode() {
        clipboard.setText(AnnotatedString(st.code ?: ""))
        Toast.makeText(ctx, "Code copied ✦", Toast.LENGTH_SHORT).show()
    }

    fun invite() {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "Join my LaRa room 🎧 Code: ${st.code}")
        }
        ctx.startActivity(Intent.createChooser(send, "Invite friends"))
    }

    BackHandler {
        when {
            fullscreen -> fullscreen = false
            tab == TAB_MUSIC && webView.canGoBack() -> webView.goBack()
            else -> activity.moveTaskToBack(true)
        }
    }

    LaunchedEffect(tab, st.chat.size) { if (tab == TAB_CHAT) RoomManager.markChatRead() }
    LaunchedEffect(st.remoteVideo) { if (st.remoteVideo == null) fullscreen = false }
    LaunchedEffect(fullscreen) {
        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        if (fullscreen) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    // Keep the screen awake while music plays (YouTube stops music when the screen turns off)
    val playing = now?.playing == true
    DisposableEffect(playing) {
        if (playing) activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    DisposableEffect(Unit) {
        onDispose {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                .show(WindowInsetsCompat.Type.systemBars())
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .bottomGlow(lara.glow)
    ) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            // ---------------- top bar
            Row(
                Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CuteHeadphones(34.dp)
                Spacer(Modifier.width(8.dp))
                PixelLogo(block = 3.5.dp)
                Spacer(Modifier.weight(1f))
                Pill("ROOM ${st.code ?: ""}", dot = lara.accent, onClick = { copyCode() })
                IconButton(onClick = { invite() }) { Icon(Icons.Filled.Share, "Invite") }
                Box {
                    IconButton(onClick = { themeMenu = true }) { Icon(Icons.Filled.Palette, "Theme") }
                    DropdownMenu(expanded = themeMenu, onDismissRequest = { themeMenu = false }) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("THEME", style = MaterialTheme.typography.labelSmall)
                            ThemePicker(ctx)
                        }
                    }
                }
            }

            // ---------------- content
            Box(Modifier.weight(1f).fillMaxWidth()) {
                // The music player page always stays alive underneath, so music keeps playing on every tab.
                MusicTab(webView = webView, now = now)
                if (tab != TAB_MUSIC) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(cs.background)
                            .bottomGlow(lara.glow.copy(alpha = 0.6f))
                            .pointerInput(Unit) { detectTapGestures { } }
                    ) {
                        when (tab) {
                            TAB_WATCH -> WatchTab(
                                st, showVideo = !fullscreen,
                                onFullscreen = { fullscreen = true },
                                onCopy = { copyCode() }, onInvite = { invite() },
                                onShareScreen = { shareScreen() }
                            )
                            TAB_CHAT -> ChatTab(st)
                        }
                    }
                }
            }

            // ---------------- bottom (hidden while typing)
            if (!imeVisible) {
                if (tab != TAB_MUSIC) now?.let { MiniPlayer(it) { tab = TAB_MUSIC } }
                ControlDeck(st = st, now = now, onPickSong = { tab = TAB_MUSIC }, onLeave = { confirmLeave = true })
                PillNav(tab = tab, unread = st.unread, onTab = { tab = it })
            }
        }

        if (fullscreen && st.remoteVideo != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .pointerInput(Unit) { detectTapGestures { } }
            ) {
                VideoView(st.remoteVideo, Modifier.fillMaxSize())
                IconButton(
                    onClick = { fullscreen = false },
                    modifier = Modifier.align(Alignment.TopEnd).padding(16.dp)
                ) { Icon(Icons.Filled.FullscreenExit, "Exit full screen", tint = Color.White) }
            }
        }
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            icon = { CuteHeadphones(48.dp) },
            title = { Text("Leave the room?") },
            text = { Text("You'll stop hearing your friends and the music.") },
            confirmButton = {
                TextButton(onClick = { confirmLeave = false; RoomManager.leave() }) { Text("LEAVE") }
            },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("STAY") } }
        )
    }
}

// ------------------------------------------------------------------ bottom controls

@Composable
private fun ControlDeck(
    st: RoomManager.UiState,
    now: MusicSync.NowPlaying?,
    onPickSong: () -> Unit,
    onLeave: () -> Unit
) {
    val lara = LocalLara.current
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .clip(CardShape)
            .background(
                Brush.linearGradient(
                    listOf(lara.accent2.copy(alpha = 0.3f), cs.surfaceContainerHigh, lara.accent.copy(alpha = 0.22f))
                )
            )
            .border(1.dp, cs.outline, CardShape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom
    ) {
        LabeledJelly(
            label = if (st.micMuted) "Muted" else "Mic on",
            colors = if (st.micMuted) listOf(Color(0xFF5B5770), Color(0xFF3A3748)) else JellyDark,
            onClick = { RoomManager.toggleMic() }
        ) { CuteMic(34.dp, muted = st.micMuted) }

        LabeledJelly(
            label = if (st.speakerOn) "Speaker" else "Earphone",
            colors = JellyDark,
            onClick = { RoomManager.toggleSpeaker() }
        ) { if (st.speakerOn) CuteSpeaker(34.dp) else CuteHeadphones(34.dp) }

        // Big centre button = play / pause the room's music
        LabeledJelly(
            label = when {
                now == null -> "Pick a song"
                now.playing -> "Pause for all"
                else -> "Play for all"
            },
            colors = listOf(lara.accent, lara.accent2),
            size = 66.dp,
            onClick = { if (now == null) onPickSong() else MusicSync.togglePlay() }
        ) {
            when {
                now == null -> CuteNote(38.dp)
                now.playing -> Icon(Icons.Filled.Pause, null, tint = Color.Black, modifier = Modifier.size(34.dp))
                else -> Icon(Icons.Filled.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(38.dp))
            }
        }

        LabeledJelly(label = "Leave", colors = JellyRed, onClick = onLeave) {
            Icon(Icons.Filled.CallEnd, null, tint = Color.White, modifier = Modifier.size(26.dp))
        }
    }
}

@Composable
private fun LabeledJelly(
    label: String,
    colors: List<Color>,
    onClick: () -> Unit,
    size: Dp = 54.dp,
    content: @Composable () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        JellyButton(size = size, colors = colors, onClick = onClick, content = content)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Floating pill bar with the cute tab buddies. */
@Composable
private fun PillNav(tab: Int, unread: Int, onTab: (Int) -> Unit) {
    val lara = LocalLara.current
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(50))
            .background(cs.surfaceContainer)
            .border(1.dp, cs.outline, RoundedCornerShape(50))
            .padding(6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        listOf(TAB_WATCH to "Watch", TAB_MUSIC to "Music", TAB_CHAT to "Chat").forEach { (id, label) ->
            val sel = id == tab
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (sel) lara.accent.copy(alpha = 0.18f) else Color.Transparent)
                    .border(if (sel) 1.dp else 0.dp, if (sel) lara.accent else Color.Transparent, RoundedCornerShape(50))
                    .clickable { onTab(id) }
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box {
                    when (id) {
                        TAB_WATCH -> CuteTv(32.dp, dim = !sel)
                        TAB_MUSIC -> CuteNote(32.dp, dim = !sel)
                        else -> CuteChat(32.dp, dim = !sel)
                    }
                    if (id == TAB_CHAT && unread > 0 && !sel) {
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFFF5C8A)),
                            contentAlignment = Alignment.Center
                        ) { Text("$unread", fontSize = 9.sp, color = Color.White, fontWeight = FontWeight.Bold) }
                    }
                }
                if (sel) Text(label, style = MaterialTheme.typography.labelLarge, color = lara.accent)
            }
        }
    }
}

/** Small "now playing" strip shown on the Watch and Chat tabs. */
@Composable
private fun MiniPlayer(np: MusicSync.NowPlaying, onOpen: () -> Unit) {
    val lara = LocalLara.current
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(cs.surfaceContainerHigh)
            .clickable(onClick = onOpen)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        NetImage(np.art, Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)))
        Column(Modifier.weight(1f)) {
            Text(np.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(np.artist.ifEmpty { "picked by ${np.byName}" }, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (np.playing) Waveform(Modifier.size(44.dp, 22.dp), lara.accent, bars = 8)
        IconButton(onClick = { MusicSync.togglePlay() }) {
            Icon(if (np.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Play / pause")
        }
    }
}

// ------------------------------------------------------------------ Music tab

@Composable
private fun MusicTab(webView: WebView, now: MusicSync.NowPlaying?) {
    val lara = LocalLara.current
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().background(cs.background)) {
        if (now != null) NowPlayingCard(now)
        else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp)
                    .clip(CardShape)
                    .background(Brush.linearGradient(listOf(lara.accent2.copy(alpha = 0.55f), lara.accent.copy(alpha = 0.35f))))
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CuteNote(46.dp)
                Column {
                    Text("Pick any song below", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                    Text(
                        "It plays for everyone, in sync. Anyone can pause or change it.",
                        style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f)
                    )
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SmallRound(Icons.Filled.ArrowBack, "Back") { if (webView.canGoBack()) webView.goBack() }
            SmallRound(Icons.Filled.Home, "Home") { MusicSync.openHome(false) }
            SmallRound(Icons.Filled.Refresh, "Reload") { webView.reload() }
            Pill("YT MUSIC", dot = Color(0xFFFF3D3D)) { MusicSync.openHome(false) }
            Pill("YOUTUBE", dot = Color(0xFFFF3D3D)) { MusicSync.openHome(true) }
        }

        AndroidView(
            factory = { webView },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(22.dp))
        )
    }
}

@Composable
private fun NowPlayingCard(np: MusicSync.NowPlaying) {
    val lara = LocalLara.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .clip(CardShape)
            .background(Brush.linearGradient(listOf(lara.accent2.copy(alpha = 0.85f), lara.accent.copy(alpha = 0.45f), Color(0xFF15131C))))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NetImage(np.art, Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    if (np.loading) "SYNCING…" else if (np.playing) "● NOW PLAYING" else "PAUSED",
                    style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f)
                )
                Text(np.title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOf(np.artist, "picked by ${if (np.mine) "you" else np.byName}").filter { it.isNotEmpty() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.8f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            JellyButton(size = 52.dp, colors = listOf(Color.White, Color(0xFFE4E1EE)), onClick = { MusicSync.togglePlay() }) {
                if (np.loading) CircularProgressIndicator(Modifier.size(22.dp), color = Color.Black, strokeWidth = 2.dp)
                else Icon(if (np.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Play / pause", tint = Color.Black, modifier = Modifier.size(30.dp))
            }
            JellyButton(size = 42.dp, colors = listOf(Color.Black.copy(alpha = 0.35f), Color.Black.copy(alpha = 0.5f)), onClick = { MusicSync.next() }) {
                Icon(Icons.Filled.SkipNext, "Next song", tint = Color.White)
            }
        }
        // progress
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(fmt(np.posMs), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f))
            val frac = if (np.durMs > 0) (np.posMs.toFloat() / np.durMs).coerceIn(0f, 1f) else 0f
            Box(
                Modifier
                    .weight(1f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.25f))
            ) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(frac)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White)
                )
            }
            Text(if (np.durMs > 0) fmt(np.durMs) else "--:--", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f))
        }
    }
}

private fun fmt(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

@Composable
private fun SmallRound(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(cs.surfaceContainerHigh)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, desc, modifier = Modifier.size(20.dp)) }
}

/** Loads a picture from the internet (song artwork) with a tiny memory cache. */
private object ArtCache {
    val map = object : LinkedHashMap<String, ImageBitmap>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?) = size > 30
    }
}

@Composable
private fun NetImage(url: String, modifier: Modifier) {
    val lara = LocalLara.current
    var bmp by remember(url) { mutableStateOf(ArtCache.map[url]) }
    LaunchedEffect(url) {
        if (bmp == null && url.startsWith("http")) {
            val loaded = withContext(Dispatchers.IO) {
                try { URL(url).openStream().use { BitmapFactory.decodeStream(it) }?.asImageBitmap() } catch (_: Exception) { null }
            }
            if (loaded != null) { ArtCache.map[url] = loaded; bmp = loaded }
        }
    }
    val b = bmp
    if (b != null) Image(b, null, contentScale = ContentScale.Crop, modifier = modifier)
    else Box(modifier.background(Brush.linearGradient(listOf(lara.accent2, lara.accent))), contentAlignment = Alignment.Center) {
        CuteNote(28.dp)
    }
}

@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
@Composable
private fun rememberMusicWebView(): WebView {
    val ctx = LocalContext.current
    val webView = remember {
        WebView(ctx).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            // Look like normal mobile Chrome so the sites show their full player
            settings.userAgentString = WebSettings.getDefaultUserAgent(ctx)
                .replace("; wv", "")
                .replace(Regex("Version/\\S+ "), "")
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            addJavascriptInterface(MusicSync.Bridge, "LaraBridge")
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val scheme = request.url.scheme ?: return true
                    return !(scheme == "http" || scheme == "https")
                }
                override fun onPageFinished(view: WebView, url: String?) {
                    view.evaluateJavascript(MusicSync.BRIDGE_JS, null)
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onPermissionRequest(request: PermissionRequest) {
                    val allowed = request.resources.filter { it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID }
                    if (allowed.isNotEmpty()) request.grant(allowed.toTypedArray()) else request.deny()
                }
                override fun onProgressChanged(view: WebView, newProgress: Int) {
                    // SPA pages: make sure the bridge is in even before the page "finishes"
                    if (newProgress >= 60) view.evaluateJavascript(MusicSync.BRIDGE_JS, null)
                }
            }
        }
    }
    DisposableEffect(Unit) {
        MusicSync.attach(webView)
        onDispose {
            MusicSync.detach(webView)
            CookieManager.getInstance().flush()
            webView.stopLoading()
            webView.destroy()
        }
    }
    return webView
}

// ------------------------------------------------------------------ Watch tab

@Composable
private fun WatchTab(
    st: RoomManager.UiState,
    showVideo: Boolean,
    onFullscreen: () -> Unit,
    onCopy: () -> Unit,
    onInvite: () -> Unit,
    onShareScreen: () -> Unit
) {
    val lara = LocalLara.current
    val cs = MaterialTheme.colorScheme
    val sharer = st.sharer
    val video = st.remoteVideo
    val showingVideo = sharer != null && sharer.id != st.myId && sharer.video && video != null

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp)
            .then(if (showingVideo) Modifier else Modifier.verticalScroll(rememberScrollState())),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (showingVideo && sharer != null && video != null) {
            Pill("${sharer.name.uppercase()} IS SHARING", dot = lara.accent)
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(CardShape)
                    .background(Color.Black)
                    .border(1.dp, cs.outline, CardShape)
            ) {
                if (showVideo) VideoView(video, Modifier.fillMaxSize())
                JellyButton(
                    size = 46.dp, colors = listOf(lara.accent, lara.accent2), onClick = onFullscreen,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp)
                ) { Icon(Icons.Filled.Fullscreen, "Full screen", tint = Color.Black) }
            }
        } else {
            // Room code card
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(CardShape)
                    .background(Brush.linearGradient(listOf(lara.accent2.copy(alpha = 0.8f), lara.accent.copy(alpha = 0.5f), Color(0xFF101014))))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("ROOM CODE", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f))
                Text(st.code ?: "", style = CodeStyle, color = Color.White)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SmallAction("COPY", Icons.Filled.ContentCopy, onCopy)
                    SmallAction("INVITE", Icons.Filled.Share, onInvite)
                }
            }

            // Watch together card
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(CardShape)
                    .background(cs.surfaceContainer)
                    .border(1.dp, cs.outline, CardShape)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CuteScreen(52.dp)
                    Column(Modifier.weight(1f)) {
                        val title = when {
                            sharer == null -> "Watch together"
                            sharer.id == st.myId -> "You're sharing your screen"
                            else -> "Connecting to ${sharer.name}'s screen…"
                        }
                        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            if (sharer?.id == st.myId) "Open any app — friends see and hear it."
                            else "YouTube videos: open Music → YOUTUBE, they play in sync for all. Other apps: share your screen.",
                            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant
                        )
                    }
                }
                val me = sharer?.id == st.myId
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(50))
                        .background(if (me) Color(0xFFE5484D) else lara.accent)
                        .clickable { if (me) RoomManager.stopShare() else onShareScreen() }
                        .padding(vertical = 13.dp),
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        if (me) "STOP SHARING" else "SHARE MY SCREEN",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (me) Color.White else Color.Black
                    )
                }
            }
        }

        // People
        Text("IN THE ROOM · ${st.members.size}/${Config.MAX_PEOPLE}", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            st.members.forEach { m -> Avatar(m, isMe = m.id == st.myId) }
        }
        if (st.members.any { it.status == "failed" }) {
            Text(
                "Can't reach someone. On different mobile networks you need a TURN server (see README).",
                style = MaterialTheme.typography.bodySmall, color = cs.error
            )
        }
    }
}

@Composable
private fun SmallAction(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(16.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White)
    }
}

@Composable
private fun Avatar(m: RoomManager.Member, isMe: Boolean) {
    val lara = LocalLara.current
    val ring = when (m.status) {
        "you", "connected" -> lara.accent
        "failed" -> Color(0xFFE5484D)
        else -> Color(0xFFFFC53D)
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier
                .size(58.dp)
                .border(2.dp, ring, CircleShape)
                .padding(4.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(lara.accent2, lara.accent))),
            contentAlignment = Alignment.Center
        ) {
            Text(m.name.take(1).uppercase(), style = MaterialTheme.typography.titleLarge, color = Color.Black)
        }
        Text(
            if (isMe) "You" else m.name,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 72.dp)
        )
    }
}

@Composable
fun VideoView(track: VideoTrack, modifier: Modifier) {
    var renderer by remember { mutableStateOf<SurfaceViewRenderer?>(null) }
    AndroidView(
        factory = { c ->
            SurfaceViewRenderer(c).apply {
                init(RoomManager.eglBase.eglBaseContext, null)
                setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT)
                setEnableHardwareScaler(true)
            }.also { renderer = it }
        },
        modifier = modifier,
        onRelease = { it.release() }
    )
    DisposableEffect(track, renderer) {
        val r = renderer
        if (r != null) try { track.addSink(r) } catch (_: Exception) {}
        onDispose { if (r != null) try { track.removeSink(r) } catch (_: Exception) {} }
    }
}

// ------------------------------------------------------------------ Chat tab

@Composable
private fun ChatTab(st: RoomManager.UiState) {
    val lara = LocalLara.current
    val cs = MaterialTheme.colorScheme
    var text by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(st.chat.size) {
        if (st.chat.isNotEmpty()) listState.animateScrollToItem(st.chat.size - 1)
    }
    fun send() {
        RoomManager.sendChat(text)
        text = ""
    }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (st.chat.isEmpty()) item {
                Column(
                    Modifier.fillMaxWidth().padding(top = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CuteChat(84.dp)
                    Text("NO MESSAGES YET — SAY HI", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                }
            }
            items(st.chat, key = { it.id }) { m ->
                val mine = m.fromId == st.myId
                Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
                    Column(
                        Modifier
                            .widthIn(max = 280.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (mine) lara.accent else cs.surfaceContainerHigh)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        if (!mine) Text(m.name.uppercase(), style = MaterialTheme.typography.labelSmall, color = lara.accent)
                        Text(m.text, color = if (mine) Color.Black else cs.onSurface)
                    }
                }
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .clip(RoundedCornerShape(50))
                .background(cs.surfaceContainer)
                .border(1.dp, cs.outline, RoundedCornerShape(50))
                .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.weight(1f)) {
                if (text.isEmpty()) Text("Message…", color = cs.onSurfaceVariant)
                BasicTextField(
                    value = text,
                    onValueChange = { text = it.take(500) },
                    textStyle = TextStyle(color = cs.onSurface, fontSize = 16.sp),
                    cursorBrush = SolidColor(lara.accent),
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send() }),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            JellyButton(
                size = 42.dp,
                colors = if (text.isNotBlank()) listOf(lara.accent, lara.accent2) else JellyDark,
                onClick = { if (text.isNotBlank()) send() }
            ) { Icon(Icons.Filled.Send, "Send", tint = if (text.isNotBlank()) Color.Black else cs.onSurfaceVariant) }
        }
    }
}
