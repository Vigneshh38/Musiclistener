package com.vignesh.musiclistener

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesTest {

    // ---------------- tic-tac-toe
    @Test fun ttt_emptyBoard_stillPlaying() = assertEquals(-1, Rules.tttWinner("........."))
    @Test fun ttt_rowWin_player1() = assertEquals(0, Rules.tttWinner("XXXOO...."))
    @Test fun ttt_columnWin_player2() = assertEquals(1, Rules.tttWinner("OX.OX.O.X"))
    @Test fun ttt_diagonalWin() = assertEquals(0, Rules.tttWinner("XO.OX...X"))
    @Test fun ttt_antiDiagonalWin() = assertEquals(1, Rules.tttWinner("X.OXO.O.X"))
    @Test fun ttt_fullBoardNoLine_isDraw() = assertEquals(2, Rules.tttWinner("XOXXOOOXX"))
    @Test fun ttt_winOnLastMove_beatsDraw() = assertEquals(0, Rules.tttWinner("XOXOXOOXX"))
    @Test fun ttt_winLine_isReported() = assertArrayEquals(intArrayOf(0, 4, 8), Rules.tttWinLine("XO.OX...X"))
    @Test fun ttt_noWinLine() = assertNull(Rules.tttWinLine("XO......."))

    // ---------------- connect 4
    private fun c4(vararg cells: Pair<Int, Char>): String {
        val b = CharArray(42) { '.' }
        cells.forEach { (i, ch) -> b[i] = ch }
        return b.concatToString()
    }
    private fun at(r: Int, c: Int) = r * 7 + c

    @Test fun c4_empty_stillPlaying() = assertEquals(-1, Rules.c4Winner(".".repeat(42)))
    @Test fun c4_horizontal() = assertEquals(0, Rules.c4Winner(c4(at(5, 0) to 'R', at(5, 1) to 'R', at(5, 2) to 'R', at(5, 3) to 'R')))
    @Test fun c4_vertical() = assertEquals(1, Rules.c4Winner(c4(at(5, 6) to 'Y', at(4, 6) to 'Y', at(3, 6) to 'Y', at(2, 6) to 'Y')))
    @Test fun c4_diagonalDown() = assertEquals(0, Rules.c4Winner(c4(at(2, 0) to 'R', at(3, 1) to 'R', at(4, 2) to 'R', at(5, 3) to 'R')))
    @Test fun c4_diagonalUp() = assertEquals(1, Rules.c4Winner(c4(at(5, 3) to 'Y', at(4, 4) to 'Y', at(3, 5) to 'Y', at(2, 6) to 'Y')))
    @Test fun c4_threeIsNotAWin() = assertEquals(-1, Rules.c4Winner(c4(at(5, 0) to 'R', at(5, 1) to 'R', at(5, 2) to 'R')))
    @Test fun c4_noWrapAroundRows() = assertEquals(-1, Rules.c4Winner(c4(at(4, 5) to 'R', at(4, 6) to 'R', at(5, 0) to 'R', at(5, 1) to 'R')))
    @Test fun c4_fullBoard_isDraw() {
        // columns filled in a pattern that never makes four in a row
        val pattern = listOf("RRYYRRY", "YYRRYYR", "RRYYRRY", "YYRRYYR", "RRYYRRY", "YYRRYYR")
        assertEquals(2, Rules.c4Winner(pattern.joinToString("")))
    }
    @Test fun c4_discFallsToBottom() = assertEquals(5, Rules.c4LandingRow(".".repeat(42), 3))
    @Test fun c4_discStacks() = assertEquals(4, Rules.c4LandingRow(c4(at(5, 3) to 'R'), 3))
    @Test fun c4_fullColumn_rejects() {
        val b = c4(*(0 until 6).map { at(it, 2) to 'R' }.toTypedArray())
        assertNull(Rules.c4LandingRow(b, 2))
    }

    // ---------------- rock paper scissors
    @Test fun rps_rockBeatsScissors() = assertEquals(0, Rules.rpsWinner("rock", "scissors", 0))
    @Test fun rps_paperBeatsRock() = assertEquals(1, Rules.rpsWinner("paper", "rock", 1))
    @Test fun rps_scissorsBeatPaper() = assertEquals(0, Rules.rpsWinner("scissors", "paper", 0))
    @Test fun rps_losingGivesOtherPlayer() = assertEquals(1, Rules.rpsWinner("rock", "paper", 0))
    @Test fun rps_samePick_isDraw() = assertEquals(2, Rules.rpsWinner("paper", "paper", 1))

    // ---------------- doodle
    @Test fun doodle_guessIgnoresCaseAndSpaces() {
        assertTrue(Rules.guessMatches("  Ice   CREAM ", "ice cream"))
        assertTrue(Rules.guessMatches("CAT", "cat"))
        assertFalse(Rules.guessMatches("cats", "cat"))
    }
    @Test fun doodle_lineSurvivesRoundTrip() {
        val pts = listOf(Offset(0f, 0f), Offset(0.5f, 0.25f), Offset(0.999f, 1f))
        val back = Rules.decodeLine(Rules.encodeLine(pts))
        assertEquals(3, back.size)
        pts.zip(back).forEach { (a, b) ->
            assertEquals(a.x, b.x, 0.002f)
            assertEquals(a.y, b.y, 0.002f)
        }
    }
    @Test fun doodle_badTextIsSkipped() = assertEquals(1, Rules.decodeLine("10,20 junk 5").size)

    // ---------------- music sync
    @Test fun music_pausedStaysPut() = assertEquals(30_000L, Rules.projectedPos(false, 30_000, 1_000, 99_000))
    @Test fun music_playingMovesWithTime() = assertEquals(35_000L, Rules.projectedPos(true, 30_000, 1_000, 6_000))
    @Test fun music_neverNegative() = assertEquals(0L, Rules.projectedPos(true, 0, 10_000, 5_000))

    // ---------------- voice quality
    @Test fun opus_bitrateAdded() {
        val sdp = "v=0\r\na=rtpmap:111 opus/48000/2\r\na=fmtp:111 minptime=10;useinbandfec=1\r\n"
        val out = Rules.tuneOpus(sdp)
        assertTrue(out.contains("a=fmtp:111 minptime=10;useinbandfec=1;maxaveragebitrate=128000"))
    }
    @Test fun opus_notAddedTwice() {
        val sdp = "a=rtpmap:111 opus/48000/2\r\na=fmtp:111 maxaveragebitrate=64000\r\n"
        assertEquals(sdp, Rules.tuneOpus(sdp))
    }
    @Test fun opus_missing_leavesSdpAlone() = assertEquals("v=0\r\n", Rules.tuneOpus("v=0\r\n"))
}
