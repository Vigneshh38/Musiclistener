package com.vignesh.musiclistener

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

// The intro picture is 1080 x 1440. The little sparkle logo sits at these fractions.
private const val IMG_W = 1080f
private const val IMG_H = 1440f
private const val MARK_X = 0.931f
private const val MARK_Y = 0.952f

/**
 * Opening animation (about 3.5 s):
 * 1. the picture fades in and slowly zooms out
 * 2. the LaRa pixel logo builds itself block by block
 * 3. the tagline fades in, a small loader spins (covering the corner logo)
 * 4. everything fades out into the app
 */
@Composable
fun IntroScreen(onDone: () -> Unit) {
    val lara = LocalLara.current
    val picAlpha = remember { Animatable(0f) }
    val zoom = remember { Animatable(1.18f) }
    val logo = remember { Animatable(0f) }
    val tagAlpha = remember { Animatable(0f) }
    val exit = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        launch { picAlpha.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
        launch { zoom.animateTo(1f, tween(3400, easing = LinearOutSlowInEasing)) }
        delay(600)
        launch { logo.animateTo(1f, tween(1200, easing = FastOutSlowInEasing)) }
        delay(1000)
        tagAlpha.animateTo(1f, tween(500))
        delay(1200)
        exit.animateTo(0f, tween(450))
        onDone()
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .graphicsLayer { alpha = exit.value }
    ) {
        val density = LocalDensity.current
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()

        Image(
            painter = painterResource(R.drawable.intro_bg),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = zoom.value
                    scaleY = zoom.value
                    alpha = picAlpha.value
                }
        )

        // dark fade at top (for the logo) and bottom (for the text)
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.6f),
                        0.28f to Color.Transparent,
                        0.62f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.85f)
                    )
                )
        )

        Column(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            PixelLogo(block = 12.dp, reveal = logo.value)
            Text(
                "TALK · LISTEN · WATCH",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = tagAlpha.value * 0.9f)
            )
        }

        Text(
            "together, wherever you are ✦",
            style = MaterialTheme.typography.titleMedium,
            color = Color.White.copy(alpha = tagAlpha.value),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 24.dp, bottom = 56.dp)
        )

        // Where the corner logo ends up on this screen (Crop + centre zoom)
        val base = max(w / IMG_W, h / IMG_H)
        val z = zoom.value
        val mx = w / 2f + (MARK_X * IMG_W - IMG_W / 2f) * base * z
        val my = h / 2f + (MARK_Y * IMG_H - IMG_H / 2f) * base * z
        val markSize = 0.08f * IMG_W * base * z
        val chipPx = max(markSize, with(density) { 44.dp.toPx() })
        val onScreen = mx in 0f..w && my in 0f..h
        val cx = if (onScreen) mx else w - with(density) { 44.dp.toPx() }
        val cy = if (onScreen) my else h - with(density) { 64.dp.toPx() }
        val chipDp = with(density) { chipPx.toDp() }

        Box(
            Modifier
                .offset { IntOffset((cx - chipPx / 2f).roundToInt(), (cy - chipPx / 2f).roundToInt()) }
                .size(chipDp)
                .clip(CircleShape)
                .background(Color(0xE60B0A10)),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(chipDp * 0.55f),
                color = lara.accent,
                strokeWidth = 2.5.dp
            )
        }
    }
}
