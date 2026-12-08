package com.vignesh.musiclistener

import androidx.compose.ui.geometry.Offset
import kotlin.math.max

/**
 * Pure rules with no Android or Firebase code, so they can be unit-tested on a computer.
 * Winner codes: -1 = still playing, 0 = player 1, 1 = player 2, 2 = draw.
 */
object Rules {

    private val tttLines = listOf(
        intArrayOf(0, 1, 2), intArrayOf(3, 4, 5), intArrayOf(6, 7, 8), intArrayOf(0, 3, 6),
        intArrayOf(1, 4, 7), intArrayOf(2, 5, 8), intArrayOf(0, 4, 8), intArrayOf(2, 4, 6)
    )

    /** Board = 9 chars of '.', 'X' (player 1) or 'O' (player 2). */
    fun tttWinner(b: String): Int {
        tttWinLine(b)?.let { return if (b[it[0]] == 'X') 0 else 1 }
        return if ('.' in b) -1 else 2
    }

    fun tttWinLine(b: String): IntArray? = tttLines.firstOrNull { l ->
        val c = b[l[0]]
        c != '.' && c == b[l[1]] && c == b[l[2]]
    }

    /** Board = 42 chars, 6 rows x 7 columns, row 0 on top. 'R' = player 1, 'Y' = player 2. */
    fun c4Winner(b: String): Int {
        val dirs = listOf(0 to 1, 1 to 0, 1 to 1, 1 to -1)
        for (r in 0 until 6) for (c in 0 until 7) {
            val ch = b[r * 7 + c]
            if (ch == '.') continue
            for ((dr, dc) in dirs) {
                var ok = true
                for (k in 1..3) {
                    val rr = r + dr * k
                    val cc = c + dc * k
                    if (rr !in 0 until 6 || cc !in 0 until 7 || b[rr * 7 + cc] != ch) { ok = false; break }
                }
                if (ok) return if (ch == 'R') 0 else 1
            }
        }
        return if ('.' in b) -1 else 2
    }

    /** Row a disc lands in when dropped in `col`, or null if the column is full. */
    fun c4LandingRow(b: String, col: Int): Int? = (5 downTo 0).firstOrNull { b[it * 7 + col] == '.' }

    fun beats(a: String, b: String) =
        (a == "rock" && b == "scissors") || (a == "paper" && b == "rock") || (a == "scissors" && b == "paper")

    /** Result when player `mySlot` picked `mine` and the other player picked `other`. */
    fun rpsWinner(mine: String, other: String, mySlot: Int): Int = when {
        mine == other -> 2
        beats(mine, other) -> mySlot
        else -> 1 - mySlot
    }

    fun guessMatches(guess: String, word: String) =
        guess.trim().replace(Regex("\\s+"), " ").equals(word.trim(), ignoreCase = true)

    /** Drawing points (0..1) <-> compact text "x,y x,y" with 0..1000 integers. */
    fun encodeLine(pts: List<Offset>): String =
        pts.joinToString(" ") { "${(it.x * 1000).toInt()},${(it.y * 1000).toInt()}" }

    fun decodeLine(s: String): List<Offset> = s.split(' ').mapNotNull { p ->
        val xy = p.split(',')
        if (xy.size != 2) null else {
            val x = xy[0].toIntOrNull()
            val y = xy[1].toIntOrNull()
            if (x == null || y == null) null else Offset(x / 1000f, y / 1000f)
        }
    }

    /** Where the shared song should be now (ms), given the room's last note. */
    fun projectedPos(playing: Boolean, pos: Long, at: Long, serverNow: Long): Long =
        max(0L, if (playing) pos + (serverNow - at) else pos)

    /** Ask WebRTC for higher-quality Opus audio (128 kbps). */
    fun tuneOpus(sdp: String): String {
        val lines = sdp.split("\r\n").toMutableList()
        val pt = lines.firstNotNullOfOrNull {
            Regex("^a=rtpmap:(\\d+) opus/48000").find(it)?.groupValues?.get(1)
        } ?: return sdp
        val idx = lines.indexOfFirst { it.startsWith("a=fmtp:$pt ") }
        if (idx >= 0 && !lines[idx].contains("maxaveragebitrate")) {
            lines[idx] = lines[idx] + ";maxaveragebitrate=128000"
        }
        return lines.joinToString("\r\n")
    }
}
