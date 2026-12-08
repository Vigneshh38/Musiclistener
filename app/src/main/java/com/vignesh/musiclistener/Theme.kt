package com.vignesh.musiclistener

import android.content.Context
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

// ------------------------------------------------------------------ themes

data class LaraPalette(
    val name: String,
    val accent: Color,   // main neon colour (buttons, active pill)
    val accent2: Color,  // second colour for gradients
    val glow: Color      // soft glow at the bottom of screens
)

val LaraThemes = listOf(
    LaraPalette("Mint", Color(0xFF3DF5A0), Color(0xFF7B5CFF), Color(0xFF0F6B45)),
    LaraPalette("Ember", Color(0xFFFF7A2F), Color(0xFFFF3D6E), Color(0xFF6B2410)),
    LaraPalette("Violet", Color(0xFFA48BFF), Color(0xFF4FD1FF), Color(0xFF34207A)),
    LaraPalette("Ice", Color(0xFF5CE1FF), Color(0xFF3DF5A0), Color(0xFF0F4A6B)),
    LaraPalette("Rose", Color(0xFFFF6FB5), Color(0xFFFFC857), Color(0xFF6B1043)),
)

/** Remembers the chosen theme (saved on the phone). */
object ThemeStore {
    var index by mutableIntStateOf(0)
        private set

    fun load(ctx: Context) {
        index = ctx.getSharedPreferences("lara", Context.MODE_PRIVATE).getInt("theme", 0)
            .coerceIn(0, LaraThemes.lastIndex)
    }

    fun set(ctx: Context, i: Int) {
        index = i
        ctx.getSharedPreferences("lara", Context.MODE_PRIVATE).edit().putInt("theme", i).apply()
    }
}

val LocalLara = staticCompositionLocalOf { LaraThemes[0] }

val Mono = FontFamily.Monospace

@Composable
fun LaraTheme(content: @Composable () -> Unit) {
    val p = LaraThemes[0] // LaRa always uses the Mint look
    val scheme = darkColorScheme(
        primary = p.accent,
        onPrimary = Color(0xFF07070A),
        secondary = p.accent2,
        onSecondary = Color(0xFF07070A),
        primaryContainer = p.accent.copy(alpha = 0.18f),
        onPrimaryContainer = p.accent,
        secondaryContainer = Color(0xFF1E1E25),
        onSecondaryContainer = Color(0xFFEDEDF2),
        background = Color(0xFF07070A),
        onBackground = Color(0xFFEDEDF2),
        surface = Color(0xFF101014),
        onSurface = Color(0xFFEDEDF2),
        surfaceVariant = Color(0xFF17171D),
        onSurfaceVariant = Color(0xFF8E8E9A),
        surfaceContainer = Color(0xFF141419),
        surfaceContainerHigh = Color(0xFF1A1A21),
        outline = Color(0xFF2A2A33),
        error = Color(0xFFFF5C6C),
    )
    val base = Typography()
    val type = base.copy(
        displaySmall = base.displaySmall.copy(fontFamily = Mono, fontWeight = FontWeight.Bold),
        headlineMedium = base.headlineMedium.copy(fontFamily = Mono, fontWeight = FontWeight.Bold),
        headlineSmall = base.headlineSmall.copy(fontFamily = Mono, fontWeight = FontWeight.Bold),
        titleLarge = base.titleLarge.copy(fontFamily = Mono, fontWeight = FontWeight.Bold),
        titleMedium = base.titleMedium.copy(fontFamily = Mono, fontWeight = FontWeight.SemiBold),
        titleSmall = base.titleSmall.copy(fontFamily = Mono),
        labelLarge = base.labelLarge.copy(fontFamily = Mono, fontWeight = FontWeight.SemiBold),
        labelMedium = base.labelMedium.copy(fontFamily = Mono),
        labelSmall = base.labelSmall.copy(fontFamily = Mono, letterSpacing = 1.sp),
    )
    CompositionLocalProvider(LocalLara provides p) {
        MaterialTheme(colorScheme = scheme, typography = type, content = content)
    }
}

// ------------------------------------------------------------------ pieces

/** Soft coloured glow at the bottom of a screen, like a stage light. */
fun Modifier.bottomGlow(color: Color): Modifier = drawBehind {
    drawRect(
        Brush.radialGradient(
            colors = listOf(color.copy(alpha = 0.55f), Color.Transparent),
            center = Offset(size.width / 2f, size.height * 1.05f),
            radius = size.width * 0.9f
        )
    )
}

private val GLYPHS = mapOf(
    'L' to listOf("X....", "X....", "X....", "X....", "X....", "X....", "XXXXX"),
    'a' to listOf(".....", ".....", ".XXX.", "....X", ".XXXX", "X...X", ".XXXX"),
    'R' to listOf("XXXX.", "X...X", "X...X", "XXXX.", "X.X..", "X..X.", "X...X"),
)

/** Big pixel-block "LaRa" wordmark. `reveal` (0..1) builds it block by block for the intro. */
@Composable
fun PixelLogo(modifier: Modifier = Modifier, block: Dp = 9.dp, text: String = "LaRa", reveal: Float = 1f) {
    val p = LocalLara.current
    val glyphs = text.mapNotNull { GLYPHS[it] }
    val cols = glyphs.size * 6 - 1
    Canvas(modifier.size(block * cols, block * 7)) {
        val b = size.width / cols
        val gap = b * 0.12f
        // left-to-right order so the word "types" itself in
        val cells = mutableListOf<Pair<Int, Int>>()
        glyphs.forEachIndexed { gi, rows ->
            rows.forEachIndexed { r, line ->
                line.forEachIndexed { c, ch -> if (ch == 'X') cells += (gi * 6 + c) to r }
            }
        }
        cells.sortBy { it.first * 10 + it.second }
        val shown = reveal * cells.size
        cells.forEachIndexed { k, (col, row) ->
            val grow = (shown - k).coerceIn(0f, 1f)
            if (grow > 0f) {
                val t = col.toFloat() / cols
                val color = lerpColor(p.accent, p.accent2, t)
                val inner = (b - gap * 2) * grow
                val cx = col * b + b / 2f
                val cy = row * b + b / 2f
                drawRoundRect(
                    color = color,
                    topLeft = Offset(cx - inner / 2f, cy - inner / 2f),
                    size = Size(inner, inner),
                    cornerRadius = CornerRadius(b * 0.18f)
                )
            }
        }
    }
}

private fun lerpColor(a: Color, b: Color, t: Float) = Color(
    red = a.red + (b.red - a.red) * t,
    green = a.green + (b.green - a.green) * t,
    blue = a.blue + (b.blue - a.blue) * t,
    alpha = 1f
)

/** Animated equalizer bars. */
@Composable
fun Waveform(modifier: Modifier, color: Color, bars: Int = 36, animate: Boolean = true) {
    val phase by rememberInfiniteTransition(label = "wave").animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart),
        label = "phase"
    )
    Canvas(modifier) {
        val w = size.width / bars
        for (i in 0 until bars) {
            val ph = if (animate) phase else 0.6f
            val v = 0.25f + 0.75f * abs(sin(i * 0.55f + ph) * sin(i * 0.23f + ph * 0.5f))
            val h = size.height * v
            drawRoundRect(
                color = color.copy(alpha = 0.35f + 0.65f * v),
                topLeft = Offset(i * w + w * 0.2f, (size.height - h) / 2f),
                size = Size(w * 0.6f, h),
                cornerRadius = CornerRadius(w * 0.3f)
            )
        }
    }
}

/** Small outlined pill label like "● MUSIC APP". */
@Composable
fun Pill(text: String, dot: Color? = null, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(50))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (dot != null) Box(Modifier.size(7.dp).clip(CircleShape).background(dot))
        Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** Row of colour circles to pick a theme. */
@Composable
fun ThemePicker(ctx: Context) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        LaraThemes.forEachIndexed { i, t ->
            val selected = i == ThemeStore.index
            Box(
                Modifier
                    .size(if (selected) 34.dp else 28.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(t.accent, t.accent2)))
                    .border(if (selected) 3.dp else 0.dp, Color.White, CircleShape)
                    .clickable { ThemeStore.set(ctx, i) }
            )
        }
    }
}

val CardShape = RoundedCornerShape(28.dp)

val CodeStyle = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 34.sp, letterSpacing = 6.sp)
