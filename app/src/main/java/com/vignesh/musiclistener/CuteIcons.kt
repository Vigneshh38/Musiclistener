package com.vignesh.musiclistener

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp

/*
 * Cute hand-drawn icons for LaRa. Every icon is drawn in a square of size `s`
 * using fractions (0..1) so it scales to any size.
 */

private val Ink = Color(0xFF16131F)        // eyes / outlines
private val Blush = Color(0xFFFF8FB1)
private val Cream = Color(0xFFFFF4E6)

/** Two shiny eyes, a smile and pink cheeks. `w` = width of the face. */
private fun DrawScope.face(c: Offset, w: Float, eye: Color = Ink, sleepy: Boolean = false, open: Boolean = false) {
    val ex = w * 0.22f
    val ey = c.y - w * 0.04f
    if (sleepy) {
        for (dx in listOf(-ex, ex)) {
            drawArc(
                eye, 20f, 140f, false,
                topLeft = Offset(c.x + dx - w * 0.08f, ey - w * 0.06f),
                size = Size(w * 0.16f, w * 0.1f),
                style = Stroke(w * 0.045f, cap = StrokeCap.Round)
            )
        }
    } else {
        for (dx in listOf(-ex, ex)) {
            drawOval(eye, Offset(c.x + dx - w * 0.06f, ey - w * 0.08f), Size(w * 0.12f, w * 0.16f))
            drawCircle(Color.White, w * 0.025f, Offset(c.x + dx + w * 0.015f, ey - w * 0.035f))
        }
    }
    // cheeks
    for (dx in listOf(-w * 0.36f, w * 0.36f)) {
        drawOval(Blush.copy(alpha = 0.75f), Offset(c.x + dx - w * 0.08f, c.y + w * 0.06f), Size(w * 0.16f, w * 0.08f))
    }
    // mouth
    if (open) {
        drawOval(eye, Offset(c.x - w * 0.06f, c.y + w * 0.08f), Size(w * 0.12f, w * 0.1f))
    } else {
        drawArc(
            eye, 20f, 140f, false,
            topLeft = Offset(c.x - w * 0.08f, c.y + w * 0.02f),
            size = Size(w * 0.16f, w * 0.12f),
            style = Stroke(w * 0.04f, cap = StrokeCap.Round)
        )
    }
}

private fun grad(a: Color, b: Color, s: Float) = Brush.linearGradient(listOf(a, b), Offset(0f, 0f), Offset(s, s))

/** Headphones buddy — LaRa's mascot. */
@Composable
fun CuteHeadphones(size: Dp, modifier: Modifier = Modifier) {
    val p = LocalLara.current
    Canvas(modifier.size(size)) {
        val s = this.size.width
        val c = Offset(s * 0.5f, s * 0.56f)
        // band
        drawArc(
            grad(p.accent2, p.accent, s), 190f, 160f, false,
            topLeft = Offset(s * 0.12f, s * 0.1f), size = Size(s * 0.76f, s * 0.76f),
            style = Stroke(s * 0.09f, cap = StrokeCap.Round)
        )
        // head
        drawCircle(Cream, s * 0.3f, c)
        // ear cups
        for (x in listOf(s * 0.08f, s * 0.74f)) {
            drawRoundRect(grad(p.accent2, p.accent, s), Offset(x, s * 0.42f), Size(s * 0.18f, s * 0.3f), CornerRadius(s * 0.09f))
            drawRoundRect(Color.White.copy(alpha = 0.35f), Offset(x + s * 0.04f, s * 0.46f), Size(s * 0.05f, s * 0.12f), CornerRadius(s * 0.03f))
        }
        face(c, s * 0.46f)
    }
}

/** TV buddy — the Watch tab. */
@Composable
fun CuteTv(size: Dp, modifier: Modifier = Modifier, dim: Boolean = false) {
    val p = LocalLara.current
    Canvas(modifier.size(size)) {
        val s = this.size.width
        val a = if (dim) 0.55f else 1f
        // antennae
        drawLine(p.accent2.copy(alpha = a), Offset(s * 0.5f, s * 0.26f), Offset(s * 0.32f, s * 0.08f), s * 0.05f, StrokeCap.Round)
        drawLine(p.accent2.copy(alpha = a), Offset(s * 0.5f, s * 0.26f), Offset(s * 0.68f, s * 0.08f), s * 0.05f, StrokeCap.Round)
        drawCircle(p.accent.copy(alpha = a), s * 0.05f, Offset(s * 0.32f, s * 0.08f))
        drawCircle(p.accent.copy(alpha = a), s * 0.05f, Offset(s * 0.68f, s * 0.08f))
        // body
        drawRoundRect(grad(p.accent2.copy(alpha = a), p.accent.copy(alpha = a), s), Offset(s * 0.06f, s * 0.24f), Size(s * 0.88f, s * 0.6f), CornerRadius(s * 0.16f))
        // screen
        drawRoundRect(Ink, Offset(s * 0.14f, s * 0.32f), Size(s * 0.72f, s * 0.44f), CornerRadius(s * 0.1f))
        face(Offset(s * 0.5f, s * 0.53f), s * 0.5f, eye = Cream)
        // feet
        drawLine(p.accent2.copy(alpha = a), Offset(s * 0.3f, s * 0.86f), Offset(s * 0.26f, s * 0.94f), s * 0.06f, StrokeCap.Round)
        drawLine(p.accent2.copy(alpha = a), Offset(s * 0.7f, s * 0.86f), Offset(s * 0.74f, s * 0.94f), s * 0.06f, StrokeCap.Round)
    }
}

/** Music-note buddy — the Music tab. */
@Composable
fun CuteNote(size: Dp, modifier: Modifier = Modifier, dim: Boolean = false) {
    val p = LocalLara.current
    Canvas(modifier.size(size)) {
        val s = this.size.width
        val a = if (dim) 0.55f else 1f
        // stem
        drawRoundRect(p.accent2.copy(alpha = a), Offset(s * 0.58f, s * 0.1f), Size(s * 0.09f, s * 0.62f), CornerRadius(s * 0.045f))
        // flag
        val flag = Path().apply {
            moveTo(s * 0.62f, s * 0.1f)
            cubicTo(s * 0.8f, s * 0.12f, s * 0.92f, s * 0.22f, s * 0.86f, s * 0.4f)
            cubicTo(s * 0.82f, s * 0.3f, s * 0.74f, s * 0.26f, s * 0.64f, s * 0.27f)
            close()
        }
        drawPath(flag, p.accent2.copy(alpha = a))
        // head
        val c = Offset(s * 0.42f, s * 0.7f)
        drawCircle(grad(p.accent, p.accent2, s), s * 0.26f, c, alpha = a)
        drawCircle(Color.White.copy(alpha = 0.3f), s * 0.06f, Offset(c.x - s * 0.11f, c.y - s * 0.12f))
        face(Offset(c.x, c.y + s * 0.01f), s * 0.38f)
    }
}

/** Speech-bubble buddy — the Chat tab. */
@Composable
fun CuteChat(size: Dp, modifier: Modifier = Modifier, dim: Boolean = false) {
    val p = LocalLara.current
    Canvas(modifier.size(size)) {
        val s = this.size.width
        val a = if (dim) 0.55f else 1f
        val tail = Path().apply {
            moveTo(s * 0.22f, s * 0.66f)
            lineTo(s * 0.14f, s * 0.92f)
            lineTo(s * 0.44f, s * 0.7f)
            close()
        }
        drawPath(tail, p.accent.copy(alpha = a))
        drawRoundRect(grad(p.accent, p.accent2, s), Offset(s * 0.06f, s * 0.12f), Size(s * 0.88f, s * 0.62f), CornerRadius(s * 0.28f), alpha = a)
        drawRoundRect(Color.White.copy(alpha = 0.3f), Offset(s * 0.18f, s * 0.18f), Size(s * 0.16f, s * 0.06f), CornerRadius(s * 0.03f))
        face(Offset(s * 0.5f, s * 0.43f), s * 0.5f)
    }
}

/** Microphone buddy. Sleepy when muted. */
@Composable
fun CuteMic(size: Dp, muted: Boolean, modifier: Modifier = Modifier) {
    val p = LocalLara.current
    Canvas(modifier.size(size)) {
        val s = this.size.width
        val body = if (muted) Color(0xFFB8B4C8) else Cream
        // stand
        drawArc(
            Color.White, 20f, 140f, false,
            topLeft = Offset(s * 0.2f, s * 0.3f), size = Size(s * 0.6f, s * 0.46f),
            style = Stroke(s * 0.06f, cap = StrokeCap.Round)
        )
        drawLine(Color.White, Offset(s * 0.5f, s * 0.76f), Offset(s * 0.5f, s * 0.88f), s * 0.06f, StrokeCap.Round)
        drawLine(Color.White, Offset(s * 0.36f, s * 0.9f), Offset(s * 0.64f, s * 0.9f), s * 0.06f, StrokeCap.Round)
        // head
        drawRoundRect(body, Offset(s * 0.3f, s * 0.08f), Size(s * 0.4f, s * 0.58f), CornerRadius(s * 0.2f))
        drawRoundRect(if (muted) Color(0xFF8E8AA0) else p.accent, Offset(s * 0.3f, s * 0.08f), Size(s * 0.4f, s * 0.18f), CornerRadius(s * 0.2f))
        face(Offset(s * 0.5f, s * 0.42f), s * 0.36f, sleepy = muted)
        if (muted) {
            // little "z"
            val z = Path().apply {
                moveTo(s * 0.74f, s * 0.1f); lineTo(s * 0.86f, s * 0.1f)
                lineTo(s * 0.74f, s * 0.22f); lineTo(s * 0.86f, s * 0.22f)
            }
            drawPath(z, Color.White, style = Stroke(s * 0.035f, cap = StrokeCap.Round))
        }
    }
}

/** Speaker buddy with sound waves. */
@Composable
fun CuteSpeaker(size: Dp, modifier: Modifier = Modifier) {
    val p = LocalLara.current
    Canvas(modifier.size(size)) {
        val s = this.size.width
        val cone = Path().apply {
            moveTo(s * 0.36f, s * 0.36f)
            lineTo(s * 0.58f, s * 0.16f)
            lineTo(s * 0.58f, s * 0.84f)
            lineTo(s * 0.36f, s * 0.64f)
            close()
        }
        drawPath(cone, p.accent)
        drawRoundRect(Cream, Offset(s * 0.08f, s * 0.3f), Size(s * 0.34f, s * 0.4f), CornerRadius(s * 0.1f))
        face(Offset(s * 0.25f, s * 0.5f), s * 0.28f)
        for ((i, r) in listOf(0.14f, 0.26f).withIndex()) {
            drawArc(
                Color.White.copy(alpha = 1f - i * 0.35f), -50f, 100f, false,
                topLeft = Offset(s * 0.56f - s * r, s * 0.5f - s * r * 1.1f),
                size = Size(s * r * 2f, s * r * 2.2f),
                style = Stroke(s * 0.06f, cap = StrokeCap.Round)
            )
        }
    }
}

/** Camera buddy — "our photos". The face lives in the lens. */
@Composable
fun CuteCamera(size: Dp, modifier: Modifier = Modifier, dim: Boolean = false) {
    val p = LocalLara.current
    Canvas(modifier.size(size)) {
        val s = this.size.width
        val a = if (dim) 0.55f else 1f
        // top bump + flash
        drawRoundRect(p.accent2.copy(alpha = a), Offset(s * 0.2f, s * 0.14f), Size(s * 0.24f, s * 0.18f), CornerRadius(s * 0.06f))
        // body
        drawRoundRect(grad(p.accent2, p.accent, s), Offset(s * 0.06f, s * 0.26f), Size(s * 0.88f, s * 0.6f), CornerRadius(s * 0.18f), alpha = a)
        drawCircle(Color(0xFFFFE07A).copy(alpha = a), s * 0.05f, Offset(s * 0.8f, s * 0.36f))
        // lens
        drawCircle(Ink, s * 0.26f, Offset(s * 0.5f, s * 0.57f))
        drawCircle(Cream, s * 0.21f, Offset(s * 0.5f, s * 0.57f))
        face(Offset(s * 0.5f, s * 0.58f), s * 0.34f)
    }
}

/** Gamepad buddy — the Games tab. */
@Composable
fun CuteGamepad(size: Dp, modifier: Modifier = Modifier, dim: Boolean = false) {
    val p = LocalLara.current
    Canvas(modifier.size(size)) {
        val s = this.size.width
        val a = if (dim) 0.55f else 1f
        val body = grad(p.accent2, p.accent, s)
        // grips + body
        drawCircle(body, s * 0.2f, Offset(s * 0.24f, s * 0.66f), alpha = a)
        drawCircle(body, s * 0.2f, Offset(s * 0.76f, s * 0.66f), alpha = a)
        drawRoundRect(body, Offset(s * 0.04f, s * 0.26f), Size(s * 0.92f, s * 0.48f), CornerRadius(s * 0.24f), alpha = a)
        // d-pad
        drawRoundRect(Cream, Offset(s * 0.13f, s * 0.44f), Size(s * 0.2f, s * 0.07f), CornerRadius(s * 0.03f))
        drawRoundRect(Cream, Offset(s * 0.195f, s * 0.375f), Size(s * 0.07f, s * 0.2f), CornerRadius(s * 0.03f))
        // buttons
        drawCircle(Color(0xFFFFE07A), s * 0.045f, Offset(s * 0.76f, s * 0.41f))
        drawCircle(Blush, s * 0.045f, Offset(s * 0.85f, s * 0.5f))
        // face
        face(Offset(s * 0.5f, s * 0.48f), s * 0.3f)
    }
}

/** Hand-drawn icon for each game: "ttt", "c4", "rps", "doodle", "tod". */
@Composable
fun GameIcon(kind: String, size: Dp, modifier: Modifier = Modifier) {
    val p = LocalLara.current
    Canvas(modifier.size(size)) {
        val s = this.size.width
        when (kind) {
            "ttt" -> {
                // board
                drawRoundRect(Cream, Offset(s * 0.06f, s * 0.06f), Size(s * 0.88f, s * 0.88f), CornerRadius(s * 0.2f))
                val line = Color(0xFFD9D0E6)
                for (k in 1..2) {
                    val x = s * (0.06f + 0.88f * k / 3f)
                    drawLine(line, Offset(x, s * 0.16f), Offset(x, s * 0.84f), s * 0.035f, StrokeCap.Round)
                    drawLine(line, Offset(s * 0.16f, x), Offset(s * 0.84f, x), s * 0.035f, StrokeCap.Round)
                }
                // X (top-left) and X (bottom-right)
                for ((cx, cy) in listOf(0.21f to 0.21f, 0.79f to 0.79f)) {
                    val r = s * 0.08f
                    drawLine(p.accent2, Offset(s * cx - r, s * cy - r), Offset(s * cx + r, s * cy + r), s * 0.06f, StrokeCap.Round)
                    drawLine(p.accent2, Offset(s * cx + r, s * cy - r), Offset(s * cx - r, s * cy + r), s * 0.06f, StrokeCap.Round)
                }
                // smiling O in the middle
                drawCircle(Color(0xFFFF8FB1), s * 0.14f, Offset(s * 0.5f, s * 0.5f))
                face(Offset(s * 0.5f, s * 0.51f), s * 0.24f)
                drawCircle(p.accent, s * 0.07f, Offset(s * 0.79f, s * 0.21f), style = Stroke(s * 0.045f))
            }
            "c4" -> {
                drawRoundRect(
                    Brush.linearGradient(listOf(Color(0xFF4F5BFF), Color(0xFF2A2366)), Offset.Zero, Offset(s, s)),
                    Offset(s * 0.06f, s * 0.12f), Size(s * 0.88f, s * 0.8f), CornerRadius(s * 0.18f)
                )
                val cols = listOf(0.25f, 0.5f, 0.75f)
                val rows = listOf(0.32f, 0.52f, 0.72f)
                val discs = mapOf((0 to 2) to 'R', (1 to 2) to 'Y', (2 to 2) to 'R', (1 to 1) to 'R', (2 to 1) to 'Y')
                for ((ci, cx) in cols.withIndex()) for ((ri, cy) in rows.withIndex()) {
                    val c = when (discs[ci to ri]) {
                        'R' -> Color(0xFFFF5C6C)
                        'Y' -> Color(0xFFFFD34D)
                        else -> Color(0xFF15122E)
                    }
                    drawCircle(c, s * 0.085f, Offset(s * cx, s * cy))
                }
                // the falling disc with a face
                drawCircle(Color(0xFFFFD34D), s * 0.13f, Offset(s * 0.25f, s * 0.13f))
                face(Offset(s * 0.25f, s * 0.14f), s * 0.2f)
            }
            "rps" -> {
                // paper (back)
                rotate(-12f, Offset(s * 0.62f, s * 0.42f)) {
                    drawRoundRect(Color.White, Offset(s * 0.44f, s * 0.12f), Size(s * 0.38f, s * 0.48f), CornerRadius(s * 0.05f))
                    for (k in 0..2) drawLine(
                        Color(0xFFCFC8DA), Offset(s * 0.5f, s * (0.24f + k * 0.1f)), Offset(s * 0.76f, s * (0.24f + k * 0.1f)),
                        s * 0.025f, StrokeCap.Round
                    )
                }
                // scissors
                drawLine(Color(0xFFB8C2D6), Offset(s * 0.62f, s * 0.6f), Offset(s * 0.9f, s * 0.34f), s * 0.05f, StrokeCap.Round)
                drawLine(Color(0xFFB8C2D6), Offset(s * 0.62f, s * 0.6f), Offset(s * 0.92f, s * 0.56f), s * 0.05f, StrokeCap.Round)
                drawCircle(p.accent2, s * 0.07f, Offset(s * 0.58f, s * 0.74f), style = Stroke(s * 0.04f))
                drawCircle(p.accent2, s * 0.07f, Offset(s * 0.74f, s * 0.82f), style = Stroke(s * 0.04f))
                // rock buddy (front)
                val rock = Path().apply {
                    moveTo(s * 0.1f, s * 0.7f)
                    cubicTo(s * 0.06f, s * 0.48f, s * 0.24f, s * 0.36f, s * 0.38f, s * 0.42f)
                    cubicTo(s * 0.54f, s * 0.4f, s * 0.62f, s * 0.58f, s * 0.56f, s * 0.76f)
                    cubicTo(s * 0.5f, s * 0.92f, s * 0.16f, s * 0.92f, s * 0.1f, s * 0.7f)
                    close()
                }
                drawPath(rock, Brush.linearGradient(listOf(Color(0xFFB7B2C9), Color(0xFF7D7894)), Offset.Zero, Offset(s, s)))
                face(Offset(s * 0.33f, s * 0.64f), s * 0.3f)
            }
            "doodle" -> {
                // squiggle
                val sq = Path().apply {
                    moveTo(s * 0.08f, s * 0.82f)
                    cubicTo(s * 0.2f, s * 0.6f, s * 0.3f, s * 0.95f, s * 0.42f, s * 0.78f)
                    cubicTo(s * 0.5f, s * 0.66f, s * 0.56f, s * 0.86f, s * 0.64f, s * 0.8f)
                }
                drawPath(sq, Color(0xFFFF6FB5), style = Stroke(s * 0.05f, cap = StrokeCap.Round))
                // pencil buddy, tilted
                rotate(40f, Offset(s * 0.58f, s * 0.42f)) {
                    drawRoundRect(Color(0xFFFFD34D), Offset(s * 0.44f, s * 0.12f), Size(s * 0.28f, s * 0.5f), CornerRadius(s * 0.06f))
                    drawRoundRect(Color(0xFFFF8FB1), Offset(s * 0.44f, s * 0.04f), Size(s * 0.28f, s * 0.12f), CornerRadius(s * 0.06f))
                    val tip = Path().apply {
                        moveTo(s * 0.44f, s * 0.62f); lineTo(s * 0.72f, s * 0.62f); lineTo(s * 0.58f, s * 0.82f); close()
                    }
                    drawPath(tip, Color(0xFFF3D9B1))
                    drawCircle(Ink, s * 0.035f, Offset(s * 0.58f, s * 0.78f))
                    face(Offset(s * 0.58f, s * 0.38f), s * 0.24f)
                }
            }
            else -> { // "tod": dice buddy with a heart
                rotate(-10f, Offset(s * 0.5f, s * 0.5f)) {
                    drawRoundRect(
                        Brush.linearGradient(listOf(Color(0xFFFF7A2F), Color(0xFFFF3D6E)), Offset.Zero, Offset(s, s)),
                        Offset(s * 0.12f, s * 0.12f), Size(s * 0.76f, s * 0.76f), CornerRadius(s * 0.22f)
                    )
                    drawRoundRect(Color.White.copy(alpha = 0.25f), Offset(s * 0.2f, s * 0.18f), Size(s * 0.3f, s * 0.08f), CornerRadius(s * 0.04f))
                    for ((x, y) in listOf(0.27f to 0.32f, 0.73f to 0.32f, 0.27f to 0.74f)) drawCircle(Cream, s * 0.05f, Offset(s * x, s * y))
                    face(Offset(s * 0.5f, s * 0.52f), s * 0.34f, eye = Cream)
                    val heart = Path().apply {
                        val cx = s * 0.73f; val cy = s * 0.72f; val r = s * 0.06f
                        moveTo(cx, cy + r)
                        cubicTo(cx - r * 2f, cy - r * 0.2f, cx - r * 0.8f, cy - r * 1.6f, cx, cy - r * 0.5f)
                        cubicTo(cx + r * 0.8f, cy - r * 1.6f, cx + r * 2f, cy - r * 0.2f, cx, cy + r)
                        close()
                    }
                    drawPath(heart, Cream)
                }
            }
        }
    }
}

/** Screen buddy with a sparkle — "share my screen". */
@Composable
fun CuteScreen(size: Dp, modifier: Modifier = Modifier) {
    val p = LocalLara.current
    Canvas(modifier.size(size)) {
        val s = this.size.width
        drawRoundRect(grad(p.accent2, p.accent, s), Offset(s * 0.06f, s * 0.14f), Size(s * 0.88f, s * 0.6f), CornerRadius(s * 0.14f))
        drawRoundRect(Ink, Offset(s * 0.13f, s * 0.21f), Size(s * 0.74f, s * 0.46f), CornerRadius(s * 0.09f))
        face(Offset(s * 0.5f, s * 0.44f), s * 0.46f, eye = Cream, open = true)
        drawLine(p.accent2, Offset(s * 0.5f, s * 0.76f), Offset(s * 0.5f, s * 0.86f), s * 0.07f, StrokeCap.Round)
        drawLine(p.accent2, Offset(s * 0.32f, s * 0.9f), Offset(s * 0.68f, s * 0.9f), s * 0.07f, StrokeCap.Round)
        // sparkle
        val sp = Path().apply {
            val cx = s * 0.86f; val cy = s * 0.12f; val r = s * 0.1f
            moveTo(cx, cy - r); quadraticBezierTo(cx, cy, cx + r, cy)
            quadraticBezierTo(cx, cy, cx, cy + r); quadraticBezierTo(cx, cy, cx - r, cy)
            quadraticBezierTo(cx, cy, cx, cy - r); close()
        }
        drawPath(sp, Color(0xFFFFE07A))
    }
}

/**
 * Round "jelly" button: soft gradient, a shiny highlight on top, content in the middle.
 */
@Composable
fun JellyButton(
    size: Dp,
    colors: List<Color>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.verticalGradient(colors))
            .drawBehind {
                drawOval(
                    Color.White.copy(alpha = 0.22f),
                    Offset(this.size.width * 0.2f, this.size.height * 0.06f),
                    Size(this.size.width * 0.6f, this.size.height * 0.28f)
                )
            }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content() }
}

val JellyDark = listOf(Color(0xFF2B2838), Color(0xFF1A1824))
val JellyRed = listOf(Color(0xFFFF6B7A), Color(0xFFD93448))

