package com.vignesh.musiclistener

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.media.projection.MediaProjectionManager
import android.view.View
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.StopScreenShare
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

private const val TAB_WATCH = 0
private const val TAB_MUSIC = 1
private const val TAB_CHAT = 2

private const val DESKTOP_UA =
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RoomScreen(st: RoomManager.UiState) {
    val ctx = LocalContext.current
    val activity = ctx as Activity
    val lara = LocalLara.current
    val clipboard = LocalClipboardManager.current
    var tab by rememberSaveable { mutableIntStateOf(TAB_WATCH) }
    var fullscreen by remember { mutableStateOf(false) }
    var shareMenu by remember { mutableStateOf(false) }
    var themeMenu by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    var pendingVideo by remember { mutableStateOf(true) }
    var desktopMode by remember { mutableStateOf(false) }
    val webView = rememberMusicWebView()
    val imeVisible = WindowInsets.isImeVisible

    val shareLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { r ->
        val data = r.data
        if (r.resultCode == Activity.RESULT_OK && data != null) {
            CallService.startShare(ctx, r.resultCode, data, pendingVideo)
        }
    }

    fun requestShare(video: Boolean) {
        pendingVideo = video
        val mpm = ctx.getSystemService(MediaProjectionManager::class.java)
        shareLauncher.launch(mpm.createScreenCaptureIntent())
    }

    fun openSite(url: String, desktop: Boolean) {
        desktopMode = desktop
        webView.settings.userAgentString = if (desktop) DESKTOP_UA else WebSettings.getDefaultUserAgent(ctx)
        webView.loadUrl(url)
    }

    fun copyCode() {
        clipboard.setText(AnnotatedString(st.code ?: ""))
        Toast.makeText(ctx, "Code copied", Toast.LENGTH_SHORT).show()
    }

    fun shareCode() {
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
    LaunchedEffect(tab) {
        if (tab == TAB_MUSIC && webView.url == null) openSite("https://music.youtube.com", false)
    }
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
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
        ) {
            // ---------------- top bar
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PixelLogo(block = 4.dp)
                Spacer(Modifier.weight(1f))
                Pill("ROOM ${st.code}", dot = lara.accent, onClick = { copyCode() })
                IconButton(onClick = { shareCode() }) { Icon(Icons.Filled.Share, "Invite") }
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

            // ---------------- tab content
            Box(Modifier.weight(1f).fillMaxWidth()) {
                MusicTab(
                    webView = webView,
                    visible = tab == TAB_MUSIC,
                    sharing = st.sharing,
                    desktopMode = desktopMode,
                    onOpen = { url, desktop -> openSite(url, desktop) },
                    onShareSound = { requestShare(false) }
                )
                when (tab) {
                    TAB_WATCH -> WatchTab(
                        st, showVideo = !fullscreen,
                        onFullscreen = { fullscreen = true },
                        onCopy = { copyCode() }, onInvite = { shareCode() }
                    )
                    TAB_CHAT -> ChatTab(st)
                }
            }

            // ---------------- player-style controls + pill nav (hidden while typing)
            if (!imeVisible) {
                ControlDeck(
                    st = st,
                    shareMenu = shareMenu,
                    onShareMenu = { shareMenu = it },
                    onShare = { video -> shareMenu = false; requestShare(video) },
                    onLeave = { confirmLeave = true }
                )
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
            title = { Text("Leave room?") },
            text = { Text("You will stop talking and sharing with this room.") },
            confirmButton = {
                TextButton(onClick = { confirmLeave = false; RoomManager.leave() }) { Text("LEAVE") }
            },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("STAY") } }
        )
    }
}

// ------------------------------------------------------------------ controls (looks like a player card)

@Composable
private fun ControlDeck(
    st: RoomManager.UiState,
    shareMenu: Boolean,
    onShareMenu: (Boolean) -> Unit,
    onShare: (Boolean) -> Unit,
    onLeave: () -> Unit
) {
    val lara = LocalLara.current
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(CardShape)
            .background(
                Brush.linearGradient(
                    listOf(lara.accent2.copy(alpha = 0.35f), cs.surfaceContainerHigh, lara.accent.copy(alpha = 0.25f))
                )
            )
            .border(1.dp, cs.outline, CardShape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        RoundButton(
            icon = if (st.micMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
            desc = if (st.micMuted) "Unmute" else "Mute",
            bg = if (st.micMuted) cs.error else Color.White.copy(alpha = 0.10f),
            tint = Color.White,
            onClick = { RoomManager.toggleMic() }
        )
        RoundButton(
            icon = if (st.speakerOn) Icons.Filled.VolumeUp else Icons.Filled.Headphones,
            desc = if (st.speakerOn) "Speaker" else "Earphone",
            bg = Color.White.copy(alpha = 0.10f),
            tint = Color.White,
            onClick = { RoomManager.toggleSpeaker() }
        )
        // Big center pill (like the play button)
        Box {
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (st.sharing) lara.accent else Color.White)
                    .clickable { if (st.sharing) RoomManager.stopShare() else onShareMenu(true) }
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    if (st.sharing) Icons.Filled.StopScreenShare else Icons.Filled.ScreenShare,
                    null, tint = Color.Black
                )
                Text(
                    if (st.sharing) "STOP" else "SHARE",
                    style = MaterialTheme.typography.labelLarge, color = Color.Black
                )
            }
            DropdownMenu(expanded = shareMenu, onDismissRequest = { onShareMenu(false) }) {
                DropdownMenuItem(
                    text = { Text("Screen + sound") },
                    leadingIcon = { Icon(Icons.Filled.ScreenShare, null) },
                    onClick = { onShare(true) }
                )
                DropdownMenuItem(
                    text = { Text("Sound only (music)") },
                    leadingIcon = { Icon(Icons.Filled.MusicNote, null) },
                    onClick = { onShare(false) }
                )
            }
        }
        RoundButton(
            icon = Icons.Filled.CallEnd,
            desc = "Leave",
            bg = Color(0xFFE5484D),
            tint = Color.White,
            onClick = onLeave
        )
    }
}

@Composable
private fun RoundButton(icon: ImageVector, desc: String, bg: Color, tint: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(bg)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, desc, tint = tint) }
}

/** Floating pill bottom bar: selected tab is a neon pill with its label. */
@Composable
private fun PillNav(tab: Int, unread: Int, onTab: (Int) -> Unit) {
    val lara = LocalLara.current
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(50))
            .background(cs.surfaceContainer)
            .border(1.dp, cs.outline, RoundedCornerShape(50))
            .padding(6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        listOf(
            Triple(TAB_WATCH, Icons.Filled.Tv, "Watch"),
            Triple(TAB_MUSIC, Icons.Filled.MusicNote, "Music"),
            Triple(TAB_CHAT, Icons.Filled.Chat, "Chat"),
        ).forEach { (id, icon, label) ->
            val sel = id == tab
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (sel) lara.accent else Color.Transparent)
                    .clickable { onTab(id) }
                    .padding(horizontal = if (sel) 20.dp else 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box {
                    Icon(icon, label, tint = if (sel) Color.Black else cs.onSurfaceVariant)
                    if (id == TAB_CHAT && unread > 0 && !sel) {
                        Box(
                            Modifier.align(Alignment.TopEnd).size(9.dp).clip(CircleShape).background(lara.accent)
                        )
                    }
                }
                if (sel) Text(label, style = MaterialTheme.typography.labelLarge, color = Color.Black)
            }
        }
    }
}

// ------------------------------------------------------------------ Watch tab

@Composable
private fun WatchTab(
    st: RoomManager.UiState,
    showVideo: Boolean,
    onFullscreen: () -> Unit,
    onCopy: () -> Unit,
    onInvite: () -> Unit
) {
    val lara = LocalLara.current
    val cs = MaterialTheme.colorScheme
    val sharer = st.sharer
    val video = st.remoteVideo
    val showingVideo = sharer != null && sharer.id != st.myId && sharer.video && video != null

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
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
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp)
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(lara.accent)
                        .clickable(onClick = onFullscreen),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Filled.Fullscreen, "Full screen", tint = Color.Black) }
            }
        } else {
            // Big room-code card
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(CardShape)
                    .background(
                        Brush.linearGradient(
                            listOf(lara.accent2.copy(alpha = 0.8f), lara.accent.copy(alpha = 0.5f), Color(0xFF101014))
                        )
                    )
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("ROOM CODE", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f))
                Text(st.code ?: "", style = CodeStyle, color = Color.White)
                Waveform(Modifier.fillMaxWidth().height(34.dp), Color.White)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SmallAction("COPY", Icons.Filled.ContentCopy, onCopy)
                    SmallAction("INVITE", Icons.Filled.Share, onInvite)
                }
            }

            // Status card
            val (icon, title, body) = when {
                sharer == null -> Triple(
                    Icons.Filled.Tv, "Nothing playing yet",
                    "Tap SHARE → Screen + sound, then open YouTube or any app. Everyone here sees and hears it."
                )
                sharer.id == st.myId -> Triple(
                    Icons.Filled.ScreenShare,
                    if (st.sharingVideo) "You're live — screen + sound" else "You're live — sound",
                    "Go to any app. Friends " + (if (st.sharingVideo) "see and hear" else "hear") +
                        " it. The Music tab plays YT Music or Spotify right here."
                )
                sharer.video -> Triple(
                    Icons.Filled.Tv, "Connecting to ${sharer.name}'s screen…",
                    "If this takes long, your networks may need a TURN server (see README)."
                )
                else -> Triple(Icons.Filled.MusicNote, "${sharer.name} is playing sound", "You're hearing their music or video.")
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(CardShape)
                    .background(cs.surfaceContainer)
                    .border(1.dp, cs.outline, CardShape)
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(lara.accent.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (title.endsWith("…")) CircularProgressIndicator(Modifier.size(22.dp), color = lara.accent, strokeWidth = 2.dp)
                    else Icon(icon, null, tint = lara.accent)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(body, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
            }
        }

        // People
        Text(
            "IN THE ROOM · ${st.members.size}/${Config.MAX_PEOPLE}",
            style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant
        )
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
private fun SmallAction(label: String, icon: ImageVector, onClick: () -> Unit) {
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
            Text(
                m.name.take(1).uppercase(),
                style = MaterialTheme.typography.titleLarge, color = Color.Black
            )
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

// ------------------------------------------------------------------ Music tab

@SuppressLint("SetJavaScriptEnabled")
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
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val scheme = request.url.scheme ?: return true
                    return !(scheme == "http" || scheme == "https")
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onPermissionRequest(request: PermissionRequest) {
                    val allowed = request.resources.filter { it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID }
                    if (allowed.isNotEmpty()) request.grant(allowed.toTypedArray()) else request.deny()
                }
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            CookieManager.getInstance().flush()
            webView.stopLoading()
            webView.destroy()
        }
    }
    return webView
}

@Composable
private fun MusicTab(
    webView: WebView,
    visible: Boolean,
    sharing: Boolean,
    desktopMode: Boolean,
    onOpen: (String, Boolean) -> Unit,
    onShareSound: () -> Unit
) {
    val lara = LocalLara.current
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        if (visible) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RoundButton(Icons.Filled.ArrowBack, "Back", cs.surfaceContainerHigh, cs.onSurface) {
                    if (webView.canGoBack()) webView.goBack()
                }
                RoundButton(Icons.Filled.Refresh, "Reload", cs.surfaceContainerHigh, cs.onSurface) { webView.reload() }
                Pill("YT MUSIC", dot = Color(0xFFFF3D3D)) { onOpen("https://music.youtube.com", false) }
                Pill("SPOTIFY", dot = Color(0xFF1ED760)) { onOpen("https://open.spotify.com", true) }
                Pill("YOUTUBE", dot = Color(0xFFFF3D3D)) { onOpen("https://m.youtube.com", false) }
                Pill(if (desktopMode) "DESKTOP ✓" else "DESKTOP", dot = if (desktopMode) lara.accent else null) {
                    onOpen(webView.url ?: "https://music.youtube.com", !desktopMode)
                }
            }
            if (!sharing) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(lara.accent.copy(alpha = 0.12f))
                        .border(1.dp, lara.accent.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
                        .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Friends can't hear this yet",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "SHARE SOUND",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.Black,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(lara.accent)
                            .clickable(onClick = onShareSound)
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        }
        AndroidView(
            factory = { webView },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(22.dp)),
            update = { it.visibility = if (visible) View.VISIBLE else View.INVISIBLE }
        )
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
    Column(Modifier.fillMaxSize().background(cs.background)) {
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
                    Waveform(Modifier.size(160.dp, 40.dp), lara.accent, bars = 20)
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
            Box(
                Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(if (text.isNotBlank()) lara.accent else cs.surfaceVariant)
                    .clickable(enabled = text.isNotBlank()) { send() },
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Filled.Send, "Send", tint = if (text.isNotBlank()) Color.Black else cs.onSurfaceVariant) }
        }
    }
}
