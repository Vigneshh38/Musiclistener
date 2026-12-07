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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.StopScreenShare
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RoomScreen(st: RoomManager.UiState) {
    val ctx = LocalContext.current
    val activity = ctx as Activity
    val clipboard = LocalClipboardManager.current
    var tab by rememberSaveable { mutableIntStateOf(TAB_WATCH) }
    var fullscreen by remember { mutableStateOf(false) }
    var shareMenu by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    var pendingVideo by remember { mutableStateOf(true) }
    var desktopMode by remember { mutableStateOf(false) }
    val webView = rememberMusicWebView()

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

    // Back button: leave fullscreen, or go back in the music page, or keep the call running in background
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

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("Room ${st.code}", fontWeight = FontWeight.Bold)
                            Text(
                                "${st.members.size}/${Config.MAX_PEOPLE} people",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = {
                            clipboard.setText(AnnotatedString(st.code ?: ""))
                            Toast.makeText(ctx, "Code copied", Toast.LENGTH_SHORT).show()
                        }) { Icon(Icons.Filled.ContentCopy, "Copy code") }
                        IconButton(onClick = {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, "Join my Music Listener room: ${st.code}")
                            }
                            ctx.startActivity(Intent.createChooser(send, "Share room code"))
                        }) { Icon(Icons.Filled.Share, "Share code") }
                    }
                )
            },
            bottomBar = {
                Column {
                    Controls(
                        st = st,
                        shareMenu = shareMenu,
                        onShareMenu = { shareMenu = it },
                        onShare = { video -> shareMenu = false; requestShare(video) },
                        onLeave = { confirmLeave = true }
                    )
                    NavigationBar {
                        NavigationBarItem(
                            selected = tab == TAB_WATCH, onClick = { tab = TAB_WATCH },
                            icon = { Icon(Icons.Filled.Tv, null) }, label = { Text("Watch") }
                        )
                        NavigationBarItem(
                            selected = tab == TAB_MUSIC, onClick = { tab = TAB_MUSIC },
                            icon = { Icon(Icons.Filled.MusicNote, null) }, label = { Text("Music") }
                        )
                        NavigationBarItem(
                            selected = tab == TAB_CHAT, onClick = { tab = TAB_CHAT },
                            icon = {
                                BadgedBox(badge = {
                                    if (st.unread > 0 && tab != TAB_CHAT) Badge { Text("${st.unread}") }
                                }) { Icon(Icons.Filled.Chat, null) }
                            },
                            label = { Text("Chat") }
                        )
                    }
                }
            }
        ) { inner ->
            Box(
                Modifier
                    .padding(inner)
                    .consumeWindowInsets(inner)
                    .fillMaxSize()
            ) {
                // The music page is always kept alive (just hidden) so music keeps playing on other tabs.
                MusicTab(
                    webView = webView,
                    visible = tab == TAB_MUSIC,
                    sharing = st.sharing,
                    desktopMode = desktopMode,
                    onOpen = { url, desktop -> openSite(url, desktop) },
                    onShareSound = { requestShare(false) }
                )
                when (tab) {
                    TAB_WATCH -> WatchTab(st, showVideo = !fullscreen, onFullscreen = { fullscreen = true })
                    TAB_CHAT -> ChatTab(st)
                }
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
                TextButton(onClick = { confirmLeave = false; RoomManager.leave() }) { Text("Leave") }
            },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Stay") } }
        )
    }
}

// ------------------------------------------------------------------ bottom controls

@Composable
private fun Controls(
    st: RoomManager.UiState,
    shareMenu: Boolean,
    onShareMenu: (Boolean) -> Unit,
    onShare: (Boolean) -> Unit,
    onLeave: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        ControlButton(
            icon = if (st.micMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
            label = if (st.micMuted) "Unmute" else "Mute",
            container = if (st.micMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondaryContainer,
            onClick = { RoomManager.toggleMic() }
        )
        ControlButton(
            icon = if (st.speakerOn) Icons.Filled.VolumeUp else Icons.Filled.Headphones,
            label = if (st.speakerOn) "Speaker" else "Earphone",
            container = MaterialTheme.colorScheme.secondaryContainer,
            onClick = { RoomManager.toggleSpeaker() }
        )
        Box {
            ControlButton(
                icon = if (st.sharing) Icons.Filled.StopScreenShare else Icons.Filled.ScreenShare,
                label = if (st.sharing) "Stop share" else "Share",
                container = if (st.sharing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                onClick = { if (st.sharing) RoomManager.stopShare() else onShareMenu(true) }
            )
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
        ControlButton(
            icon = Icons.Filled.CallEnd,
            label = "Leave",
            container = Color(0xFFE5484D),
            onClick = onLeave
        )
    }
}

@Composable
private fun ControlButton(icon: ImageVector, label: String, container: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FilledIconButton(
            onClick = onClick,
            modifier = Modifier.size(52.dp),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = container)
        ) { Icon(icon, label) }
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

// ------------------------------------------------------------------ Watch tab

@Composable
private fun WatchTab(st: RoomManager.UiState, showVideo: Boolean, onFullscreen: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val sharer = st.sharer
        val video = st.remoteVideo
        when {
            sharer == null -> InfoCard(
                Icons.Filled.Tv, "Nobody is sharing yet",
                "Tap Share → \"Screen + sound\", then open YouTube, a browser or any app. " +
                    "Everyone here will see and hear it."
            )
            sharer.id == st.myId -> InfoCard(
                Icons.Filled.ScreenShare,
                if (st.sharingVideo) "You are sharing your screen" else "You are sharing your sound",
                "Go to any app. Your friends " +
                    (if (st.sharingVideo) "see and hear" else "hear") +
                    " it. Tip: the Music tab plays YT Music or Spotify right inside this app."
            )
            sharer.video && video != null -> {
                Text("${sharer.name} is sharing", style = MaterialTheme.typography.titleSmall)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black)
                ) {
                    if (showVideo) VideoView(video, Modifier.fillMaxSize())
                    FilledIconButton(
                        onClick = onFullscreen,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp)
                    ) { Icon(Icons.Filled.Fullscreen, "Full screen") }
                }
            }
            sharer.video -> InfoCard(
                Icons.Filled.Tv, "Connecting to ${sharer.name}'s screen…",
                "If this takes long, your networks may need a TURN server (see README)."
            )
            else -> InfoCard(
                Icons.Filled.MusicNote, "${sharer.name} is sharing sound",
                "You are hearing their music or video sound."
            )
        }

        Text("People", style = MaterialTheme.typography.titleSmall)
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            st.members.forEach { m ->
                AssistChip(
                    onClick = {},
                    label = { Text(if (m.id == st.myId) "${m.name} (you)" else m.name) },
                    leadingIcon = {
                        Box(
                            Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(statusColor(m.status))
                        )
                    }
                )
            }
        }
        if (st.members.any { it.status == "failed" }) {
            Text(
                "Can't reach someone. On different mobile networks you need a TURN server (see README).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

private fun statusColor(status: String) = when (status) {
    "you", "connected" -> Color(0xFF3DD68C)
    "failed" -> Color(0xFFE5484D)
    else -> Color(0xFFFFC53D)
}

@Composable
private fun InfoCard(icon: ImageVector, title: String, body: String) {
    Card(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(20.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (title.endsWith("…")) CircularProgressIndicator(Modifier.size(28.dp))
            else Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Text(
                body, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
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
                    // Stay inside the app; ignore "open in YouTube Music app" links
                    return !(scheme == "http" || scheme == "https")
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onPermissionRequest(request: PermissionRequest) {
                    // Spotify needs "protected media" (DRM) to play songs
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
    Column(Modifier.fillMaxSize()) {
        if (visible) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { if (webView.canGoBack()) webView.goBack() }) {
                    Icon(Icons.Filled.ArrowBack, "Back")
                }
                IconButton(onClick = { webView.reload() }) { Icon(Icons.Filled.Refresh, "Reload") }
                AssistChip(onClick = { onOpen("https://music.youtube.com", false) }, label = { Text("YT Music") })
                AssistChip(onClick = { onOpen("https://open.spotify.com", true) }, label = { Text("Spotify") })
                AssistChip(onClick = { onOpen("https://m.youtube.com", false) }, label = { Text("YouTube") })
                FilterChip(
                    selected = desktopMode,
                    onClick = { onOpen(webView.url ?: "https://music.youtube.com", !desktopMode) },
                    label = { Text("Desktop site") },
                    leadingIcon = { Icon(Icons.Filled.Computer, null, Modifier.size(18.dp)) }
                )
            }
            if (!sharing) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Friends can't hear this yet.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onShareSound) { Text("Share sound") }
                }
            }
        }
        AndroidView(
            factory = { webView },
            modifier = Modifier.weight(1f).fillMaxWidth(),
            update = { it.visibility = if (visible) View.VISIBLE else View.INVISIBLE }
        )
    }
}

// ------------------------------------------------------------------ Chat tab

@Composable
private fun ChatTab(st: RoomManager.UiState) {
    var text by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(st.chat.size) {
        if (st.chat.isNotEmpty()) listState.animateScrollToItem(st.chat.size - 1)
    }
    fun send() {
        RoomManager.sendChat(text)
        text = ""
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
    ) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (st.chat.isEmpty()) item {
                Text(
                    "No messages yet. Say hi!",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    textAlign = TextAlign.Center
                )
            }
            items(st.chat, key = { it.id }) { m ->
                val mine = m.fromId == st.myId
                Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
                    Column(
                        Modifier
                            .widthIn(max = 280.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (mine) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceContainer
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        if (!mine) Text(
                            m.name, style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            m.text,
                            color = if (mine) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(500) },
                placeholder = { Text("Message") },
                maxLines = 4,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { send() }, enabled = text.isNotBlank()) {
                Icon(Icons.Filled.Send, "Send")
            }
        }
    }
}
