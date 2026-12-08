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
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

/**
 * "Our photos". Pictures are copied from the phone's gallery into LaRa's own
 * private folder, so they stay on this phone only (never uploaded anywhere).
 * The intro picture is always the first photo.
 */
object GalleryStore {

    /** One photo: either a file the user added, or the built-in intro picture. */
    data class Photo(val key: String, val file: File?)

    private val _photos = MutableStateFlow<List<Photo>>(emptyList())
    val photos: StateFlow<List<Photo>> = _photos.asStateFlow()

    private val cache = LruCache<String, ImageBitmap>(40)

    private fun dir(ctx: Context) = File(ctx.filesDir, "gallery").apply { mkdirs() }

    fun load(ctx: Context) {
        val files = dir(ctx).listFiles()?.filter { it.isFile }?.sortedByDescending { it.name } ?: emptyList()
        _photos.value = files.map { Photo(it.name, it) } + Photo("intro", null)
    }

    /** Copies picked photos in (shrunk to max 2048 px, rotated the right way up). */
    suspend fun add(ctx: Context, uris: List<Uri>) = withContext(Dispatchers.IO) {
        uris.forEachIndexed { i, uri ->
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 2048) sample *= 2
                val bmp = ctx.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                } ?: return@forEachIndexed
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
                val upright = if (rotation != 0f) {
                    Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rotation) }, true)
                } else bmp
                val out = File(dir(ctx), "IMG_${System.currentTimeMillis()}_$i.jpg")
                FileOutputStream(out).use { upright.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            } catch (_: Exception) {}
        }
        withContext(Dispatchers.Main) { load(ctx) }
    }

    fun delete(ctx: Context, p: Photo) {
        p.file?.delete()
        cache.evictAll()
        load(ctx)
    }

    /** Loads a photo at roughly `maxPx` size (small for the grid, big for the viewer). */
    suspend fun bitmap(ctx: Context, p: Photo, maxPx: Int): ImageBitmap? {
        val key = "${p.key}@$maxPx"
        cache.get(key)?.let { return it }
        val bmp = withContext(Dispatchers.IO) {
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                if (p.file != null) BitmapFactory.decodeFile(p.file.path, bounds)
                else BitmapFactory.decodeResource(ctx.resources, R.drawable.intro_bg, bounds)
                var sample = 1
                while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxPx) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                val b = if (p.file != null) BitmapFactory.decodeFile(p.file.path, opts)
                else BitmapFactory.decodeResource(ctx.resources, R.drawable.intro_bg, opts)
                b?.asImageBitmap()
            } catch (_: Exception) { null }
        }
        if (bmp != null) cache.put(key, bmp)
        return bmp
    }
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

    LaunchedEffect(Unit) { GalleryStore.load(ctx) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            adding = true
            GalleryStore.add(ctx, uris)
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
                            "${photos.size} ${if (photos.size == 1) "memory" else "memories"} · only on this phone",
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
                        "Tap + to add your photos from the phone gallery ✦",
                        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            itemsIndexed(photos, key = { _, p -> p.key }) { i, p ->
                Polaroid(
                    p, tilt = if (i % 2 == 0) -2.5f else 2f,
                    onClick = { viewing = i },
                    onLongClick = { if (p.file != null) toDelete = p }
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
            text = { Text("It's only removed from LaRa. The original stays in your phone gallery.") },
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
    LaunchedEffect(p.key) { bmp = GalleryStore.bitmap(ctx, p, 600) }
    Column(
        Modifier
            .rotate(tilt)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFFFFF8EE))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 22.dp)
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
            LaunchedEffect(p.key) { bmp = GalleryStore.bitmap(ctx, p, 2048) }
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
