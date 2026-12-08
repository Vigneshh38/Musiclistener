package com.vignesh.musiclistener

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// ======================================================================= live game state

/**
 * One game at a time, shared by everyone in the space:
 *   rooms/<space>/game = { kind, p0, p1, s0, s1, turn, first, winner, board, pick0, pick1,
 *                          drawer, word, strokes/…, guesses/…, todName, todType, todText, by }
 * Player 1 (p0) is whoever started. Player 2 (p1) is the first other person who plays.
 * winner: -1 = still playing, 0 / 1 = that player won the round, 2 = draw.
 */
object GameSync {

    data class Player(val dev: String, val name: String)
    data class Line(val color: Int, val pts: List<Offset>)
    data class Guess(val name: String, val text: String, val ok: Boolean)

    data class Game(
        val kind: String,
        val by: String,
        val p0: Player?, val p1: Player?,
        val s0: Int, val s1: Int,
        val turn: Int, val first: Int, val winner: Int,
        val board: String,
        val pick0: String, val pick1: String,
        val drawer: Int, val word: String,
        val lines: List<Line>, val guesses: List<Guess>,
        val todName: String, val todType: String, val todText: String
    )

    private val _game = MutableStateFlow<Game?>(null)
    val game: StateFlow<Game?> = _game.asStateFlow()

    private var ref: DatabaseReference? = null
    private var listener: ValueEventListener? = null
    var myDev = ""
        private set
    var myName = ""
        private set

    fun start(space: DatabaseReference, dev: String, name: String) {
        stop()
        myDev = dev
        myName = name
        val r = space.child("game")
        ref = r
        val l = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) { _game.value = parse(s) }
            override fun onCancelled(error: DatabaseError) {}
        }
        r.addValueEventListener(l)
        listener = l
    }

    fun stop() {
        listener?.let { ref?.removeEventListener(it) }
        listener = null
        ref = null
        _game.value = null
    }

    private fun parse(s: DataSnapshot): Game? {
        val kind = s.child("kind").value as? String ?: return null
        fun int(k: String, d: Int = 0) = (s.child(k).value as? Number)?.toInt() ?: d
        fun str(k: String) = s.child(k).value as? String ?: ""
        fun player(k: String): Player? {
            val c = s.child(k)
            val dev = c.child("dev").value as? String ?: return null
            return Player(dev, c.child("name").value as? String ?: "Player")
        }
        val lines = s.child("strokes").children.map { c ->
            Line((c.child("c").value as? Number)?.toInt() ?: 0, decode(c.child("p").value as? String ?: ""))
        }
        val guesses = s.child("guesses").children.map { c ->
            Guess(c.child("name").value as? String ?: "", c.child("text").value as? String ?: "", c.child("ok").value as? Boolean ?: false)
        }.takeLast(5)
        return Game(
            kind, str("by"), player("p0"), player("p1"), int("s0"), int("s1"),
            int("turn"), int("first"), int("winner", -1), str("board"),
            str("pick0"), str("pick1"), int("drawer"), str("word"), lines, guesses,
            str("todName"), str("todType"), str("todText")
        )
    }

    private fun me() = mapOf("dev" to myDev, "name" to myName)

    fun slotOf(g: Game) = when (myDev) {
        g.p0?.dev -> 0
        g.p1?.dev -> 1
        else -> -1
    }

    /** My player number, claiming the free Player-2 seat if needed. Adds the claim to `up`. */
    private fun seat(g: Game, up: MutableMap<String, Any?>): Int {
        val s = slotOf(g)
        if (s >= 0) return s
        if (g.p1 == null && g.p0?.dev != myDev) { up["p1"] = me(); return 1 }
        return -1
    }

    // ---------------------------------------------------------------- start / end

    fun startGame(kind: String) {
        ref?.setValue(
            mapOf(
                "kind" to kind, "by" to myName, "p0" to me(), "s0" to 0, "s1" to 0,
                "turn" to 0, "first" to 0, "winner" to -1,
                "board" to when (kind) { "ttt" -> ".".repeat(9); "c4" -> ".".repeat(42); else -> "" },
                "pick0" to "", "pick1" to "", "drawer" to 0, "word" to WORDS.random(),
                "todName" to myName, "todType" to "", "todText" to ""
            )
        )
    }

    fun endGame() { ref?.removeValue() }

    /** Next round, same players, scores kept. */
    fun rematch(g: Game) {
        val first = 1 - g.first
        ref?.updateChildren(
            mapOf(
                "board" to when (g.kind) { "ttt" -> ".".repeat(9); "c4" -> ".".repeat(42); else -> "" },
                "first" to first, "turn" to first, "winner" to -1,
                "pick0" to "", "pick1" to "",
                "drawer" to if (g.kind == "doodle") 1 - g.drawer else g.drawer,
                "word" to WORDS.random(), "strokes" to null, "guesses" to null
            )
        )
    }

    private fun scoreFor(g: Game, w: Int) = if (w == 0) "s0" to g.s0 + 1 else "s1" to g.s1 + 1

    // ---------------------------------------------------------------- tic-tac-toe

    fun tttMove(g: Game, i: Int) {
        if (g.winner != -1 || g.board.getOrNull(i) != '.') return
        val up = mutableMapOf<String, Any?>()
        val slot = seat(g, up)
        if (slot != g.turn) return
        val b = g.board.toCharArray().also { it[i] = if (slot == 0) 'X' else 'O' }.concatToString()
        val w = tttWinner(b)
        up["board"] = b
        up["turn"] = 1 - slot
        up["winner"] = w
        if (w == 0 || w == 1) scoreFor(g, w).let { up[it.first] = it.second }
        ref?.updateChildren(up)
    }

    private val tttLines = listOf(
        intArrayOf(0, 1, 2), intArrayOf(3, 4, 5), intArrayOf(6, 7, 8), intArrayOf(0, 3, 6),
        intArrayOf(1, 4, 7), intArrayOf(2, 5, 8), intArrayOf(0, 4, 8), intArrayOf(2, 4, 6)
    )

    fun tttWinner(b: String): Int {
        for (l in tttLines) {
            val c = b[l[0]]
            if (c != '.' && c == b[l[1]] && c == b[l[2]]) return if (c == 'X') 0 else 1
        }
        return if ('.' in b) -1 else 2
    }

    fun tttWinLine(b: String): IntArray? = tttLines.firstOrNull { l ->
        val c = b[l[0]]; c != '.' && c == b[l[1]] && c == b[l[2]]
    }

    // ---------------------------------------------------------------- connect 4 (7 x 6)

    fun c4Drop(g: Game, col: Int) {
        if (g.winner != -1) return
        val up = mutableMapOf<String, Any?>()
        val slot = seat(g, up)
        if (slot != g.turn) return
        val row = (5 downTo 0).firstOrNull { g.board[it * 7 + col] == '.' } ?: return
        val b = g.board.toCharArray().also { it[row * 7 + col] = if (slot == 0) 'R' else 'Y' }.concatToString()
        val w = c4Winner(b)
        up["board"] = b
        up["turn"] = 1 - slot
        up["winner"] = w
        if (w == 0 || w == 1) scoreFor(g, w).let { up[it.first] = it.second }
        ref?.updateChildren(up)
    }

    fun c4Winner(b: String): Int {
        val dirs = listOf(0 to 1, 1 to 0, 1 to 1, 1 to -1)
        for (r in 0 until 6) for (c in 0 until 7) {
            val ch = b[r * 7 + c]
            if (ch == '.') continue
            for ((dr, dc) in dirs) {
                var ok = true
                for (k in 1..3) {
                    val rr = r + dr * k; val cc = c + dc * k
                    if (rr !in 0 until 6 || cc !in 0 until 7 || b[rr * 7 + cc] != ch) { ok = false; break }
                }
                if (ok) return if (ch == 'R') 0 else 1
            }
        }
        return if ('.' in b) -1 else 2
    }

    // ---------------------------------------------------------------- rock paper scissors

    private fun beats(a: String, b: String) =
        (a == "rock" && b == "scissors") || (a == "paper" && b == "rock") || (a == "scissors" && b == "paper")

    fun rpsPick(g: Game, choice: String) {
        if (g.winner != -1) return
        val up = mutableMapOf<String, Any?>()
        val slot = seat(g, up)
        if (slot < 0) return
        val mine = if (slot == 0) g.pick0 else g.pick1
        if (mine.isNotEmpty()) return
        val other = if (slot == 0) g.pick1 else g.pick0
        up["pick$slot"] = choice
        if (other.isNotEmpty()) {
            val w = when {
                choice == other -> 2
                beats(choice, other) -> slot
                else -> 1 - slot
            }
            up["winner"] = w
            if (w == 0 || w == 1) scoreFor(g, w).let { up[it.first] = it.second }
        }
        ref?.updateChildren(up)
    }

    // ---------------------------------------------------------------- doodle guess

    fun addLine(color: Int, pts: List<Offset>) {
        if (pts.size < 2) return
        ref?.child("strokes")?.push()?.setValue(mapOf("c" to color, "p" to encode(pts)))
    }

    fun clearCanvas() { ref?.child("strokes")?.removeValue() }

    fun newWord() {
        ref?.updateChildren(mapOf("word" to WORDS.random(), "strokes" to null, "guesses" to null))
    }

    fun joinAsGuesser(g: Game) {
        val up = mutableMapOf<String, Any?>()
        seat(g, up)
        if (up.isNotEmpty()) ref?.updateChildren(up)
    }

    fun guess(g: Game, text: String) {
        val t = text.trim()
        if (t.isEmpty() || g.winner != -1) return
        val up = mutableMapOf<String, Any?>()
        val slot = seat(g, up)
        if (slot < 0 || slot == g.drawer) return
        val ok = t.equals(g.word, ignoreCase = true)
        ref?.child("guesses")?.push()?.setValue(mapOf("name" to myName, "text" to t, "ok" to ok))
        if (ok) {
            up["winner"] = slot
            up["s0"] = g.s0 + 1 // both score: guesser for guessing, drawer for drawing well
            up["s1"] = g.s1 + 1
        }
        if (up.isNotEmpty()) ref?.updateChildren(up)
    }

    private fun encode(pts: List<Offset>) =
        pts.joinToString(" ") { "${(it.x * 1000).toInt()},${(it.y * 1000).toInt()}" }

    private fun decode(s: String): List<Offset> = s.split(' ').mapNotNull { p ->
        val xy = p.split(',')
        if (xy.size != 2) null else {
            val x = xy[0].toIntOrNull(); val y = xy[1].toIntOrNull()
            if (x == null || y == null) null else Offset(x / 1000f, y / 1000f)
        }
    }

    // ---------------------------------------------------------------- truth or dare

    fun todDraw(type: String) {
        val text = (if (type == "truth") TRUTHS else DARES).random()
        ref?.updateChildren(mapOf("todType" to type, "todText" to text))
    }

    fun todNext(g: Game, names: List<String>) {
        if (names.isEmpty()) return
        val i = names.indexOf(g.todName)
        val next = names[(i + 1).mod(names.size)]
        ref?.updateChildren(mapOf("todName" to next, "todType" to "", "todText" to ""))
    }

    // ---------------------------------------------------------------- word & card lists

    val WORDS = listOf(
        "cat", "dog", "pizza", "sun", "moon", "house", "tree", "car", "fish", "star",
        "heart", "flower", "cake", "ice cream", "banana", "apple", "rainbow", "cloud", "rocket", "boat",
        "guitar", "phone", "glasses", "umbrella", "snowman", "butterfly", "bicycle", "camera", "clock", "crown",
        "ghost", "robot", "pencil", "book", "cup", "key", "balloon", "tea", "dosa", "auto rickshaw",
        "elephant", "peacock", "kite", "mango", "coconut", "beach", "mountain", "bridge", "train", "bus",
        "headphones", "popcorn", "burger", "donut", "candle", "gift", "ring", "smile", "panda", "rabbit",
        "turtle", "snake", "spider", "bee", "chair", "bed", "door", "window", "lamp", "shoe"
    )

    val TRUTHS = listOf(
        "What was your first impression of me?",
        "What's a song that always reminds you of me?",
        "What's the funniest thing you've ever done when nobody was watching?",
        "What's one thing you've never told anyone here?",
        "What's your most embarrassing childhood memory?",
        "Which of my habits secretly annoys you?",
        "What's the best day we've had together?",
        "If you could swap lives with anyone for a day, who would it be?",
        "What's your weirdest food combo that you actually love?",
        "What's a small thing that instantly makes your day better?",
        "What's the last lie you told?",
        "What's your biggest fear?",
        "Who was your first crush?",
        "What's something you're secretly proud of?",
        "What's the most childish thing you still do?",
        "If we went on a trip tomorrow, where would you take me?",
        "What's a nickname you'd give me right now?",
        "What do you do when you can't sleep?",
        "What's one thing you want to learn this year?",
        "What made you smile today?",
        "What's the most random thing in your phone gallery?",
        "Which movie character are you most like?",
        "What's your go-to excuse to skip something?",
        "What's a dream you remember really clearly?"
    )

    val DARES = listOf(
        "Sing the chorus of any song in your silliest voice.",
        "Talk like a news reporter for the next 2 minutes.",
        "Send the 5th photo in your gallery to the chat.",
        "Do your best impression of me.",
        "Say a tongue twister 3 times fast.",
        "Describe your day using only emojis in the chat.",
        "Make up a 4-line poem about the other person.",
        "Show the last thing you searched for.",
        "Speak only in questions until your next turn.",
        "Do 10 squats right now, counting out loud.",
        "Give a dramatic movie-trailer voice intro of yourself.",
        "Hum a song and let the others guess it.",
        "Say something nice about everyone here.",
        "Pretend to be a cat until your next turn.",
        "Change your LaRa theme to the other person's favourite colour.",
        "Draw the other person in Doodle Guess next round.",
        "Tell a joke. If nobody laughs, tell another.",
        "Do your best dance move for 10 seconds.",
        "Read your last sent message out loud dramatically.",
        "Let the other person pick the next song.",
        "Whisper everything you say until your next turn.",
        "Name 5 things you like about today, fast!"
    )
}

// ======================================================================= UI

private data class GameInfo(val kind: String, val emoji: String, val title: String, val desc: String, val a: Color, val b: Color)

private val GAMES = listOf(
    GameInfo("ttt", "❌⭕", "Tic-Tac-Toe", "The classic. Three in a row wins.", Color(0xFF7B5CFF), Color(0xFF3DF5A0)),
    GameInfo("c4", "🔴🟡", "Connect 4", "Drop discs. Get four in a line.", Color(0xFFFF5C6C), Color(0xFFFFC857)),
    GameInfo("rps", "✊✋✌️", "Rock Paper Scissors", "Pick in secret, reveal together.", Color(0xFF4FD1FF), Color(0xFF7B5CFF)),
    GameInfo("doodle", "🎨", "Doodle Guess", "One draws, the other guesses.", Color(0xFFFF6FB5), Color(0xFFFFC857)),
    GameInfo("tod", "🎲", "Truth or Dare", "Cute questions and silly dares.", Color(0xFFFF7A2F), Color(0xFFFF3D6E)),
)

@Composable
fun GamesTab(st: RoomManager.UiState) {
    val g by GameSync.game.collectAsStateWithLifecycle()
    val game = g
    if (game == null) GameHub() else GameView(game, st)
}

@Composable
private fun GameHub() {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CuteGamepad(44.dp)
            Spacer(Modifier.width(10.dp))
            Column {
                Text("Games", style = MaterialTheme.typography.titleLarge)
                Text("Play live together · tap one to start", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            }
        }
        GAMES.forEach { info ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(CardShape)
                    .background(Brush.linearGradient(listOf(info.a.copy(alpha = 0.75f), info.b.copy(alpha = 0.45f), Color(0xFF15131C))))
                    .clickable { GameSync.startGame(info.kind) }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    Modifier.size(58.dp).clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        info.emoji, maxLines = 1, softWrap = false,
                        fontSize = when { info.emoji.length > 2 -> 15.sp; info.emoji.length == 2 -> 20.sp; else -> 30.sp }
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(info.title, style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Text(info.desc, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f))
                }
                Text("PLAY", style = MaterialTheme.typography.labelLarge, color = Color.White)
            }
        }
    }
}

@Composable
private fun GameView(g: GameSync.Game, st: RoomManager.UiState) {
    val lara = LocalLara.current
    val cs = MaterialTheme.colorScheme
    val info = GAMES.firstOrNull { it.kind == g.kind } ?: GAMES[0]
    val mySlot = GameSync.slotOf(g)
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // header
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(info.emoji, fontSize = 22.sp)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(info.title, style = MaterialTheme.typography.titleMedium)
                Text("started by ${g.by}", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            }
            Text(
                "END GAME",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFFE5484D).copy(alpha = 0.85f))
                    .clickable { GameSync.endGame() }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }

        if (g.kind != "tod") Scoreboard(g, mySlot)

        when (g.kind) {
            "ttt" -> TicTacToe(g, mySlot)
            "c4" -> ConnectFour(g, mySlot)
            "rps" -> RockPaperScissors(g, mySlot)
            "doodle" -> Doodle(g, mySlot)
            "tod" -> TruthOrDare(g, st)
        }

        // round over -> play again
        if (g.winner != -1 && g.kind != "tod") {
            val msg = when {
                g.winner == 2 -> "It's a draw 🤝"
                g.kind == "doodle" -> "${(if (g.winner == 0) g.p0 else g.p1)?.name ?: "Someone"} guessed it: ${g.word.uppercase()} 🎉"
                g.winner == mySlot -> "You win! 🎉"
                else -> "${(if (g.winner == 0) g.p0 else g.p1)?.name ?: "They"} wins! ✨"
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(CardShape)
                    .background(Brush.linearGradient(listOf(lara.accent2.copy(alpha = 0.6f), lara.accent.copy(alpha = 0.4f))))
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(msg, style = MaterialTheme.typography.titleMedium, color = Color.White, textAlign = TextAlign.Center)
                Text(
                    if (g.kind == "doodle") "NEXT ROUND · SWAP ROLES" else "PLAY AGAIN",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.Black,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.White)
                        .clickable { GameSync.rematch(g) }
                        .padding(horizontal = 22.dp, vertical = 12.dp)
                )
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun Scoreboard(g: GameSync.Game, mySlot: Int) {
    val lara = LocalLara.current
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for (slot in 0..1) {
            val p = if (slot == 0) g.p0 else g.p1
            val score = if (slot == 0) g.s0 else g.s1
            val active = when (g.kind) {
                "ttt", "c4" -> g.winner == -1 && g.turn == slot
                "doodle" -> g.drawer == slot
                else -> false
            }
            val mark = when (g.kind) {
                "ttt" -> if (slot == 0) "❌" else "⭕"
                "c4" -> if (slot == 0) "🔴" else "🟡"
                "doodle" -> if (g.drawer == slot) "🎨" else "🤔"
                else -> if (slot == 0) "①" else "②"
            }
            Row(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(2.dp, if (active) lara.accent else Color.Transparent, RoundedCornerShape(20.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(mark, fontSize = 18.sp)
                Column(Modifier.weight(1f)) {
                    Text(
                        when {
                            p == null -> "Waiting…"
                            slot == mySlot -> "You"
                            else -> p.name
                        },
                        style = MaterialTheme.typography.labelLarge, maxLines = 1
                    )
                    if (p == null) Text("tap the board to join", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("$score", style = MaterialTheme.typography.titleLarge, color = lara.accent)
            }
        }
    }
}

@Composable
private fun TurnHint(g: GameSync.Game, mySlot: Int) {
    if (g.winner != -1) return
    val text = when {
        mySlot == -1 && g.p1 != null -> "You're watching 👀"
        mySlot == -1 -> "Make a move to join as player 2!"
        g.turn == mySlot -> "Your turn ✦"
        else -> "${(if (g.turn == 0) g.p0 else g.p1)?.name ?: "Player 2"}'s turn…"
    }
    Text(text, style = MaterialTheme.typography.titleSmall, color = LocalLara.current.accent, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
}

// ---------------------------------------------------------------- tic-tac-toe

@Composable
private fun TicTacToe(g: GameSync.Game, mySlot: Int) {
    val lara = LocalLara.current
    val cs = MaterialTheme.colorScheme
    val winLine = GameSync.tttWinLine(g.board)
    TurnHint(g, mySlot)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        for (r in 0 until 3) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (c in 0 until 3) {
                    val i = r * 3 + c
                    val ch = g.board.getOrNull(i) ?: '.'
                    val win = winLine?.contains(i) == true
                    Box(
                        Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(22.dp))
                            .background(if (win) lara.accent.copy(alpha = 0.25f) else cs.surfaceContainerHigh)
                            .border(1.dp, cs.outline, RoundedCornerShape(22.dp))
                            .clickable { GameSync.tttMove(g, i) },
                        contentAlignment = Alignment.Center
                    ) {
                        when (ch) {
                            'X' -> Text("✕", fontSize = 44.sp, fontWeight = FontWeight.Black, color = lara.accent)
                            'O' -> Text("◯", fontSize = 40.sp, fontWeight = FontWeight.Black, color = lara.accent2)
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- connect 4

@Composable
private fun ConnectFour(g: GameSync.Game, mySlot: Int) {
    TurnHint(g, mySlot)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0xFF2A2366))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        for (r in 0 until 6) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (c in 0 until 7) {
                    val ch = g.board.getOrNull(r * 7 + c) ?: '.'
                    Box(
                        Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .clip(CircleShape)
                            .background(
                                when (ch) {
                                    'R' -> Color(0xFFFF5C6C)
                                    'Y' -> Color(0xFFFFD34D)
                                    else -> Color(0xFF0F0C1F)
                                }
                            )
                            .clickable { GameSync.c4Drop(g, c) }
                    )
                }
            }
        }
    }
    Text(
        "Tap any column to drop your disc",
        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center
    )
}

// ---------------------------------------------------------------- rock paper scissors

private val RPS = listOf("rock" to "✊", "paper" to "✋", "scissors" to "✌️")
private fun rpsEmoji(k: String) = RPS.firstOrNull { it.first == k }?.second ?: "❔"

@Composable
private fun RockPaperScissors(g: GameSync.Game, mySlot: Int) {
    val lara = LocalLara.current
    val cs = MaterialTheme.colorScheme
    val mine = when (mySlot) { 0 -> g.pick0; 1 -> g.pick1; else -> "" }
    val revealed = g.winner != -1
    // the two hands
    Row(
        Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(cs.surfaceContainerHigh)
            .padding(vertical = 22.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (slot in 0..1) {
            val pick = if (slot == 0) g.pick0 else g.pick1
            val p = if (slot == 0) g.p0 else g.p1
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    when {
                        pick.isEmpty() -> "🤔"
                        revealed || slot == mySlot -> rpsEmoji(pick)
                        else -> "✅"
                    },
                    fontSize = 54.sp
                )
                Text(if (slot == mySlot) "You" else p?.name ?: "Waiting…", style = MaterialTheme.typography.labelLarge)
            }
            if (slot == 0) Text("VS", style = MaterialTheme.typography.titleLarge, color = lara.accent)
        }
    }
    if (!revealed) {
        Text(
            when {
                mine.isNotEmpty() -> "Locked in! Waiting for the other pick…"
                mySlot == -1 && g.p1 != null -> "You're watching 👀"
                else -> "Pick one — it stays secret until both choose"
            },
            style = MaterialTheme.typography.titleSmall, color = lara.accent,
            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            RPS.forEach { (k, e) ->
                JellyButton(
                    size = 84.dp,
                    colors = if (mine == k) listOf(lara.accent, lara.accent2) else JellyDark,
                    onClick = { GameSync.rpsPick(g, k) }
                ) { Text(e, fontSize = 38.sp) }
            }
        }
    }
}

// ---------------------------------------------------------------- doodle guess

private val INK_COLORS = listOf(
    Color(0xFF16131F), Color(0xFFFF5C6C), Color(0xFFFF9F43), Color(0xFFFFD34D),
    Color(0xFF3DD68C), Color(0xFF4FA3FF), Color(0xFF9B7BFF), Color(0xFFFF6FB5)
)

@Composable
private fun Doodle(g: GameSync.Game, mySlot: Int) {
    val lara = LocalLara.current
    val cs = MaterialTheme.colorScheme
    val iDraw = mySlot == g.drawer && mySlot >= 0
    var color by remember { mutableIntStateOf(0) }
    val current = remember { mutableStateListOf<Offset>() }
    var guess by remember { mutableStateOf("") }

    // role line
    if (iDraw) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(lara.accent.copy(alpha = 0.15f))
                .border(1.dp, lara.accent.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Draw: ", style = MaterialTheme.typography.titleSmall)
            Text(g.word.uppercase(), style = MaterialTheme.typography.titleMedium, color = lara.accent, modifier = Modifier.weight(1f))
            if (g.winner == -1) {
                Text(
                    "NEW WORD", style = MaterialTheme.typography.labelMedium, color = Color.Black,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(lara.accent)
                        .clickable { GameSync.newWord() }.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }
    } else {
        Text(
            when {
                mySlot == -1 && g.p1 != null -> "You're watching 👀"
                else -> "Guess what ${(if (g.drawer == 0) g.p0 else g.p1)?.name ?: "they"} is drawing! (${g.word.length} letters)"
            },
            style = MaterialTheme.typography.titleSmall, color = lara.accent,
            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center
        )
    }

    // canvas
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0xFFFFF8EE))
    ) {
        Canvas(
            Modifier
                .fillMaxSize()
                .then(
                    if (iDraw && g.winner == -1) Modifier.pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { o -> current.clear(); current.add(Offset(o.x / size.width, o.y / size.height)) },
                            onDragEnd = {
                                GameSync.addLine(color, current.toList())
                                current.clear()
                            },
                            onDragCancel = { current.clear() }
                        ) { change, _ ->
                            change.consume()
                            current.add(Offset(change.position.x / size.width, change.position.y / size.height))
                            if (current.size >= 40) { // send long lines in pieces so the other phone sees it live
                                val last = current.last()
                                GameSync.addLine(color, current.toList())
                                current.clear()
                                current.add(last)
                            }
                        }
                    } else Modifier
                )
        ) {
            fun ink(pts: List<Offset>, c: Color) {
                if (pts.size < 2) return
                val path = Path()
                path.moveTo(pts[0].x * size.width, pts[0].y * size.height)
                for (p in pts.drop(1)) path.lineTo(p.x * size.width, p.y * size.height)
                drawPath(path, c, style = Stroke(width = 9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            g.lines.forEach { ink(it.pts, INK_COLORS.getOrElse(it.color) { INK_COLORS[0] }) }
            ink(current.toList(), INK_COLORS[color])
        }
        if (g.lines.isEmpty() && current.isEmpty()) {
            Text(
                if (iDraw) "Draw here ✏️" else "Waiting for the drawing…",
                color = Color(0xFF9A93A8), modifier = Modifier.align(Alignment.Center)
            )
        }
    }

    if (iDraw && g.winner == -1) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            INK_COLORS.forEachIndexed { i, c ->
                Box(
                    Modifier
                        .size(if (i == color) 30.dp else 24.dp)
                        .clip(CircleShape)
                        .background(c)
                        .border(if (i == color) 3.dp else 1.dp, Color.White, CircleShape)
                        .clickable { color = i }
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                "CLEAR", style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(cs.surfaceContainerHigh)
                    .clickable { GameSync.clearCanvas() }.padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    }

    // guesses so far
    if (g.guesses.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            g.guesses.forEach { q ->
                Text(
                    "${q.name}: ${q.text} ${if (q.ok) "✅" else "❌"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (q.ok) lara.accent else cs.onSurfaceVariant
                )
            }
        }
    }

    // guess box (for the guesser)
    if (!iDraw && g.winner == -1 && (mySlot >= 0 || g.p1 == null)) {
        fun send() { GameSync.guess(g, guess); guess = "" }
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(50))
                .background(cs.surfaceContainer)
                .border(1.dp, cs.outline, RoundedCornerShape(50))
                .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.weight(1f)) {
                if (guess.isEmpty()) Text("Type your guess…", color = cs.onSurfaceVariant)
                BasicTextField(
                    value = guess,
                    onValueChange = { guess = it.take(40) },
                    singleLine = true,
                    textStyle = TextStyle(color = cs.onSurface, fontSize = 16.sp),
                    cursorBrush = SolidColor(lara.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send() }),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            JellyButton(size = 42.dp, colors = listOf(lara.accent, lara.accent2), onClick = { send() }) {
                Icon(Icons.Filled.Send, "Guess", tint = Color.Black)
            }
        }
    }
}

// ---------------------------------------------------------------- truth or dare

@Composable
private fun TruthOrDare(g: GameSync.Game, st: RoomManager.UiState) {
    val lara = LocalLara.current
    val names = st.members.map { if (it.id == st.myId) st.myName else it.name }
    val mine = g.todName == st.myName
    Column(
        Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(
                Brush.linearGradient(
                    when (g.todType) {
                        "truth" -> listOf(Color(0xFF4FD1FF), Color(0xFF7B5CFF))
                        "dare" -> listOf(Color(0xFFFF7A2F), Color(0xFFFF3D6E))
                        else -> listOf(lara.accent2, lara.accent)
                    }
                )
            )
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            if (mine) "YOUR TURN" else "${g.todName.uppercase()}'S TURN",
            style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.9f)
        )
        Text(
            when (g.todType) { "truth" -> "TRUTH 💬"; "dare" -> "DARE 🔥"; else -> "🎲" },
            style = MaterialTheme.typography.headlineSmall, color = Color.White
        )
        Text(
            g.todText.ifEmpty { "Pick truth or dare…" },
            style = MaterialTheme.typography.titleMedium, color = Color.White,
            textAlign = TextAlign.Center, modifier = Modifier.height(110.dp)
        )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf("truth" to "TRUTH", "dare" to "DARE").forEach { (k, label) ->
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .background(if (k == "truth") Color(0xFF5B6CFF) else Color(0xFFFF5C6C))
                    .clickable { GameSync.todDraw(k) }
                    .padding(vertical = 14.dp)
            )
        }
    }
    Text(
        "NEXT PERSON ▶",
        style = MaterialTheme.typography.labelLarge,
        color = Color.Black,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(50))
            .background(lara.accent)
            .clickable { GameSync.todNext(g, names) }
            .padding(vertical = 14.dp)
    )
}
