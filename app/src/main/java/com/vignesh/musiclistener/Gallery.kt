package com.vignesh.musiclistener

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.util.Base64
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.max

/**
 * "Our photos" — shared by everyone in LaRa.
 *
 * Each photo is shrunk and saved in Firebase in three small parts:
 *   rooms/<space>/photos/<id>       = { by, byName, ts }        (the list everyone watches)
 *   rooms/<space>/photo_thumbs/<id> = small picture (about 480 px) for the grid
 *   rooms/<space>/photo_full/<id>   = bigger picture (about 1600 px) for full screen
 * Pictures are also kept on each phone after the first download, so they open instantly.
 * The intro picture is always shown last as a built-in memory.
 */
object GalleryStore {

    data class Photo(val key: String, val byName: String = "", val ts: Long = 0, val builtIn: Boolean = false)

    private val _photos = MutableStateFlow(listOf(Photo("intro", builtIn = true)))
    val photos: StateFlow<List<Photo>> = _photos.asStateFlow()

    private val cache = LruCache<String, ImageBitmap>(40)
    private var started = false

    private fun space() = RoomManager.spaceRef()
    private fun dir(ctx: Context) = File(ctx.filesDir, "shared_photos").apply { mkdirs() }
    private fun file(ctx: Context, id: String, full: Boolean) = File(dir(ctx), if (full) "${id}_f.jpg" else "${id}_t.jpg")

    /** Start watching the shared photo list (safe to call many times). */
    fun start(ctx: Context) {
        if (started || !Config.isFirebaseConfigured) return
        started = true
        val app = ctx.applicationContext
        space().child("photos").addValueEventListener(object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                val list = s.children.mapNotNull { c ->
                    val id = c.key ?: return@mapNotNull null
                    Photo(
                        key = id,
                        byName = c.child("byName").value as? String ?: "",
                        ts = (c.child("ts").value as? Number)?.toLong() ?: 0L
                    )
                }.sortedByDescending { it.ts }
                _photos.value = list + Photo("intro", builtIn = true)
            }
            override fun onCancelled(error: DatabaseError) {}
        })
        // Photos added in the earlier "only on this phone" version: share them once.
        val old = File(app.filesDir, "gallery").listFiles()?.filter { it.isFile } ?: emptyList()
        if (old.isNotEmpty()) {
            kotlinx.coroutines.MainScope().launch {
                val name = app.getSharedPreferences("music_listener", Context.MODE_PRIVATE).getString("name", "") ?: ""
                old.forEach { f ->
                    BitmapFactory.decodeFile(f.path)?.let { upload(app, it, name) }
                    f.delete()
                }
            }
        }
    }

    /** Adds photos from the phone for everyone (shrunk + rotated the right way up). */
    suspend fun add(ctx: Context, uris: List<Uri>, myName: String) {
        uris.forEach { uri ->
            val bmp = withContext(Dispatchers.IO) { decodeUpright(ctx, uri, 1600) } ?: return@forEach
            upload(ctx, bmp, myName)
        }
    }

    private suspend fun upload(ctx: Context, bmp: Bitmap, myName: String) {
        val id = space().child("photos").push().key ?: return
        val (full, thumb) = withContext(Dispatchers.IO) {
            val f = scaled(bmp, 1600).jpeg(80)
            val t = scaled(bmp, 480).jpeg(72)
            file(ctx, id, true).writeBytes(f)
            file(ctx, id, false).writeBytes(t)
            Base64.encodeToString(f, Base64.NO_WRAP) to Base64.encodeToString(t, Base64.NO_WRAP)
        }
        // Picture data first, then the list entry, so friends never see an empty card.
        space().child("photo_full").child(id).setValue(full)
        space().child("photo_thumbs").child(id).setValue(thumb)
        space().child("photos").child(id).setValue(
            mapOf("by" to RoomManager.state.value.myId, "byName" to myName, "ts" to ServerValue.TIMESTAMP)
        )
    }

    fun delete(ctx: Context, p: Photo) {
        if (p.builtIn) return
        space().child("photos").child(p.key).removeValue()
        space().child("photo_thumbs").child(p.key).removeValue()
        space().child("photo_full").child(p.key).removeValue()
        file(ctx, p.key, true).delete()
        file(ctx, p.key, false).delete()
        cache.evictAll()
    }

    /** Loads a photo: small for the grid, full for the viewer. Downloads once, then uses the phone copy. */
    suspend fun bitmap(ctx: Context, p: Photo, full: Boolean): ImageBitmap? {
        val key = "${p.key}@$full"
        cache.get(key)?.let { return it }
        val bmp = withContext(Dispatchers.IO) {
            try {
                if (p.builtIn) {
                    val opts = BitmapFactory.Options().apply { inSampleSize = if (full) 1 else 2 }
                    BitmapFactory.decodeResource(ctx.resources, R.drawable.intro_bg, opts)
                } else {
                    val f = file(ctx, p.key, full)
                    if (!f.exists()) {
                        val data = readString(space().child(if (full) "photo_full" else "photo_thumbs").child(p.key))
                            ?: return@withContext null
                        f.writeBytes(Base64.decode(data, Base64.DEFAULT))
                    }
                    BitmapFactory.decodeFile(f.path)
                }
            } catch (_: Exception) { null }
        }?.asImageBitmap()
        if (bmp != null) cache.put(key, bmp)
        return bmp
    }

    private suspend fun readString(ref: DatabaseReference): String? = withTimeoutOrNull(20_000) {
        suspendCancellableCoroutine { cont ->
            ref.addListenerForSingleValueEvent(object : ValueEventListener {
                override fun onDataChange(s: DataSnapshot) { if (cont.isActive) cont.resume(s.value as? String) }
                override fun onCancelled(error: DatabaseError) { if (cont.isActive) cont.resume(null) }
            })
        }
    }

    private fun decodeUpright(ctx: Context, uri: Uri, maxPx: Int): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxPx) sample *= 2
        val bmp = ctx.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }
        val rotation = try {
            ctx.contentResolver.openInputStream(uri)?.use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        } catch (_: Exception) { 0f }
        if (bmp != null && rotation != 0f) {
            Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rotation) }, true)
        } else bmp
    } catch (_: Exception) { null }

    private fun scaled(b: Bitmap, maxPx: Int): Bitmap {
        val big = max(b.width, b.height)
        if (big <= maxPx) return b
        val f = maxPx.toFloat() / big
        return Bitmap.createScaledBitmap(b, (b.width * f).toInt().coerceAtLeast(1), (b.height * f).toInt().coerceAtLeast(1), true)
    }

    private fun Bitmap.jpeg(q: Int): ByteArray =
        ByteArrayOutputStream().also { compress(Bitmap.CompressFormat.JPEG, q, it) }.toByteArray()
}

/** Little "📷 PHOTOS" pill used on the home screen. */
@Composable
fun GalleryButton(onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(cs.surfaceContainer)
            .border(1.dp, cs.outline, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(start = 8.dp, end = 14.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        CuteCamera(30.dp)
        Text("OUR PHOTOS", style = MaterialTheme.typography.labelMedium)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GalleryScreen(onBack: () -> Unit, showBack: Boolean) {
    val ctx = LocalContext.current
    val lara = LocalLara.current
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val photos by GalleryStore.photos.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<Int?>(null) }
    var toDelete by remember { mutableStateOf<GalleryStore.Photo?>(null) }

    LaunchedEffect(Unit) { GalleryStore.start(ctx) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            adding = true
            val name = ctx.getSharedPreferences("music_listener", Context.MODE_PRIVATE).getString("name", "") ?: ""
            GalleryStore.add(ctx, uris, RoomManager.state.value.myName.ifEmpty { name })
            adding = false
        }
    }
    fun pick() = picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    BackHandler(enabled = viewing != null || showBack) {
        if (viewing != null) viewing = null else onBack()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(cs.background)
            .bottomGlow(lara.glow)
            .then(if (showBack) Modifier.safeDrawingPadding() else Modifier)
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // header
            item(span = { GridItemSpan(2) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (showBack) {
                        IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "Back") }
                    }
                    CuteCamera(40.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Our photos", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "${photos.size} ${if (photos.size == 1) "memory" else "memories"} · shared with everyone",
                            style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant
                        )
                    }
                    JellyButton(size = 48.dp, colors = listOf(lara.accent, lara.accent2), onClick = { pick() }) {
                        if (adding) CircularProgressIndicator(Modifier.size(20.dp), color = Color.Black, strokeWidth = 2.dp)
                        else Icon(Icons.Filled.Add, "Add photos", tint = Color.Black)
                    }
                }
            }
            if (photos.size <= 1) {
                item(span = { GridItemSpan(2) }) {
                    Text(
                        "Tap + to add photos — they show up on everyone's phone ✦",
                        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            itemsIndexed(photos, key = { _, p -> p.key }) { i, p ->
                Polaroid(
                    p, tilt = if (i % 2 == 0) -2.5f else 2f,
                    onClick = { viewing = i },
                    onLongClick = { if (!p.builtIn) toDelete = p }
                )
            }
        }

        viewing?.let { start -> PhotoViewer(photos, start) { viewing = null } }
    }

    toDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            icon = { CuteCamera(44.dp) },
            title = { Text("Remove this photo?") },
            text = { Text("It's removed from LaRa for everyone. The original stays in your phone gallery.") },
            confirmButton = { TextButton(onClick = { GalleryStore.delete(ctx, p); toDelete = null }) { Text("REMOVE") } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("KEEP") } }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Polaroid(p: GalleryStore.Photo, tilt: Float, onClick: () -> Unit, onLongClick: () -> Unit) {
    val ctx = LocalContext.current
    var bmp by remember(p.key) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(p.key) { bmp = GalleryStore.bitmap(ctx, p, full = false) }
    Column(
        Modifier
            .rotate(tilt)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFFFFF8EE))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 14.dp)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.85f)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFFE9E3D8)),
            contentAlignment = Alignment.Center
        ) {
            val b = bmp
            if (b != null) Image(b, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
        }
        if (p.byName.isNotEmpty()) {
            Text(
                "♡ ${p.byName}",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF6B6578),
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhotoViewer(photos: List<GalleryStore.Photo>, start: Int, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val lara = LocalLara.current
    val pager = rememberPagerState(initialPage = start.coerceIn(0, max(0, photos.size - 1))) { photos.size }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
            val p = photos[page]
            var bmp by remember(p.key) { mutableStateOf<ImageBitmap?>(null) }
            LaunchedEffect(p.key) { bmp = GalleryStore.bitmap(ctx, p, full = true) }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val b = bmp
                if (b != null) Image(b, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                else CircularProgressIndicator(color = lara.accent)
            }
        }
        // top: close button + counter
        Row(
            Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent)))
                .padding(top = 36.dp, start = 8.dp, end = 16.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close", tint = Color.White) }
            Spacer(Modifier.weight(1f))
            Text("${pager.currentPage + 1} / ${photos.size}", style = MaterialTheme.typography.labelLarge, color = Color.White)
        }
        // bottom dots
        if (photos.size in 2..20) {
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 40.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                repeat(photos.size) { i ->
                    Box(
                        Modifier
                            .size(if (i == pager.currentPage) 9.dp else 6.dp)
                            .clip(CircleShape)
                            .background(if (i == pager.currentPage) lara.accent else Color.White.copy(alpha = 0.4f))
                    )
                }
            }
        }
        Spacer(Modifier.height(0.dp))
    }
}
