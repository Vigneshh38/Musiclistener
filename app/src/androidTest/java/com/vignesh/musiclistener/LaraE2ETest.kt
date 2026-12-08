package com.vignesh.musiclistener

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.Base64
import android.util.Log
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import androidx.test.services.storage.TestStorage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * End-to-end test of LaRa on a real Android emulator, against the real Firebase database,
 * but in a throwaway test space (rooms/e2e-<time>) that is deleted at the end.
 *
 * A "test bot" plays the second person by writing to Firebase directly (like another phone would).
 * Screenshots of every step are saved and published by the CI workflow.
 */
@RunWith(AndroidJUnit4::class)
class LaraE2ETest {

    @get:Rule
    val permissions: GrantPermissionRule =
        GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)

    @get:Rule
    val compose = createEmptyComposeRule()

    private val space = "e2e-" + System.currentTimeMillis()
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private var scenario: ActivityScenario<MainActivity>? = null
    private val myName = "Vignesh"
    private val ts = JSONObject(mapOf(".sv" to "timestamp"))
    private val bot = JSONObject(mapOf("dev" to "bot-dev", "name" to "TestBot"))

    @Before
    fun setUp() {
        Config.SPACE_ID = space
        // the CI emulator's own apps sometimes freeze; don't let their popups cover LaRa
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("settings put global hide_error_dialogs 1").close()
        ctx.getSharedPreferences("music_listener", Context.MODE_PRIVATE).edit()
            .putBoolean("asked_battery", true).remove("name").apply()
        step("test space = $space")
    }

    @After
    fun tearDown() {
        try { rest("DELETE", "") } catch (e: Exception) { Log.w(TAG, "cleanup failed", e) }
        scenario?.close()
    }

    @Test
    fun everythingWorksEndToEnd() {
        scenario = ActivityScenario.launch(MainActivity::class.java)

        // ---------------------------------------------------------- 1. intro
        compose.mainClock.advanceTimeBy(1600)
        shot("01_intro")
        waitGone("together, anywhere ✦", 20_000)
        step("intro finished")

        // ---------------------------------------------------------- 2. home + lobby
        waitText("Start the vibe")
        shot("02_home_empty")
        put("members/bot", obj("name" to "TestBot", "joinedAt" to ts, "dev" to "bot-dev"))
        waitText("TESTBOT IS HERE")
        waitText("Hop in ✦")
        shot("03_home_bot_is_here")
        step("home shows who is in LaRa")

        // ---------------------------------------------------------- 3. join
        compose.onAllNodes(hasSetTextAction())[0].performTextInput(myName)
        hideKeyboard()
        tap("join_button")
        waitTag("tab_music", 30_000)
        waitRest("I appear in members") {
            (getJson("members") as? JSONObject)?.let { m -> m.keys().asSequence().any { m.getJSONObject(it).optString("name") == myName } } == true
        }
        shot("04_joined_music_tab")
        step("joined the shared space")

        // ---------------------------------------------------------- 3b. YT Music really loads in the Music tab, with the sync script
        var page = ""
        waitRest("YT Music loads in the Music tab", 90_000) {
            page = webEval("document.title + '|' + location.host + '|' + (window.__lara === true) + '|' + document.body.innerText.length") ?: ""
            page.contains("music.youtube.com") && page.contains("|true|")
        }
        step("music page loaded: $page")
        Thread.sleep(4000)
        shot("04b_yt_music_inside_lara")

        // ---------------------------------------------------------- 4. synced music card
        put(
            "music", obj(
                "vid" to "testvid0001", "title" to "Test Song", "artist" to "Test Artist", "art" to "",
                "playing" to false, "pos" to 30000, "at" to ts, "by" to "bot", "byName" to "TestBot", "host" to "music"
            )
        )
        waitText("Test Song")
        waitText("Test Artist · picked by TestBot")
        shot("05_now_playing_from_bot")
        step("music picked by the other person shows in Now Playing")

        // ---------------------------------------------------------- 5. chat both ways
        post("chat", obj("from" to "bot", "name" to "TestBot", "text" to "hello from the test bot 👋", "ts" to ts, "dev" to "bot-dev"))
        tap("tab_chat")
        waitText("hello from the test bot 👋")
        compose.onNodeWithTag("chat_field").performTextInput("hi bot, it works!")
        tap("chat_send")
        hideKeyboard()
        waitRest("my message reaches Firebase") { restText("chat").contains("hi bot, it works!") }
        val chat = getJson("chat") as JSONObject
        val mine = chat.keys().asSequence().map { chat.getJSONObject(it) }.first { it.optString("text") == "hi bot, it works!" }
        check(mine.optString("dev") == Notify.deviceId(ctx)) { "message is missing my device id" }
        waitText("hi bot, it works!")
        shot("06_chat")
        step("chat works both ways")

        // ---------------------------------------------------------- 6. watch tab
        tap("tab_watch")
        waitText("Watch together")
        waitText("TestBot")
        shot("07_watch_tab")
        step("watch tab shows people")

        // ---------------------------------------------------------- 7. shared photos
        val jpg = tinyJpeg()
        put("photo_thumbs/p1", JSONObject.quote(jpg))
        put("photo_full/p1", JSONObject.quote(jpg))
        put("photos/p1", obj("by" to "bot", "byName" to "TestBot", "ts" to ts))
        tap("photos_button")
        waitText("Our photos")
        waitText("♡ TestBot")
        waitText("2 memories · shared with everyone")
        compose.waitForIdle(); Thread.sleep(1500)
        shot("08_photos")
        back()
        waitGone("Our photos")
        step("photo added by the other person shows up")

        // ---------------------------------------------------------- 8. games hub
        tap("tab_games")
        waitText("Tic-Tac-Toe")
        waitText("Truth or Dare")
        shot("09_games_hub")

        // ---------------------------------------------------------- 9. tic-tac-toe vs bot (bot starts)
        put(
            "game", obj(
                "kind" to "ttt", "by" to "TestBot", "p0" to bot, "s0" to 0, "s1" to 0, "turn" to 1, "first" to 0,
                "winner" to -1, "board" to "X........", "pick0" to "", "pick1" to "", "drawer" to 0, "word" to "cat",
                "todName" to "TestBot", "todType" to "", "todText" to ""
            )
        )
        waitTag("ttt_4")
        waitText("Make a move to join as player 2!")
        tap("ttt_4")
        waitRest("my O lands in the middle") { getStr("game/board") == "X...O...." }
        check((getJson("game/p1") as JSONObject).optString("dev") == Notify.deviceId(ctx)) { "I didn't become player 2" }
        put("game/board", JSONObject.quote("XX..O...."))
        put("game/turn", "1")
        waitText("Your turn ✦")
        tap("ttt_2")
        waitRest("second move") { getStr("game/board") == "XXO.O...." }
        put("game/board", JSONObject.quote("XXOXO...."))
        put("game/turn", "1")
        waitText("Your turn ✦")
        tap("ttt_6")
        waitRest("winning move is scored") { getStr("game/board") == "XXOXO.O.." && getInt("game/winner") == 1 && getInt("game/s1") == 1 }
        waitText("You win! 🎉")
        shot("10_tictactoe_win")
        tap("play_again")
        waitRest("board resets, score kept") { getStr("game/board") == "........." && getInt("game/s1") == 1 && getInt("game/winner") == -1 }
        tap("end_game")
        waitRest("game ends") { getJson("game") == JSONObject.NULL }
        waitText("Connect 4")
        step("tic-tac-toe: join, turns, win, rematch, end")

        // ---------------------------------------------------------- 10. connect 4
        tap("game_c4")
        waitRest("connect 4 started by me") { getStr("game/kind") == "c4" && (getJson("game/p0") as? JSONObject)?.optString("name") == myName }
        waitTag("c4_0_3")
        tap("c4_0_3")
        waitRest("disc drops to the bottom row") { getStr("game/board").getOrNull(5 * 7 + 3) == 'R' && getInt("game/turn") == 1 }
        // bot drops on top of mine
        put("game/p1", bot.toString())
        val c4board = CharArray(42) { '.' }.also { it[5 * 7 + 3] = 'R'; it[4 * 7 + 3] = 'Y' }.concatToString()
        put("game/board", JSONObject.quote(c4board))
        put("game/turn", "0")
        waitText("Your turn ✦")
        shot("11_connect4")
        tap("end_game")
        waitRest("game ends") { getJson("game") == JSONObject.NULL }
        step("connect 4: drop, turns")

        // ---------------------------------------------------------- 11. rock paper scissors
        waitTag("game_rps")
        tap("game_rps")
        waitTag("rps_rock")
        tap("rps_rock")
        waitRest("my pick is saved") { getStr("game/pick0") == "rock" }
        waitText("Locked in! Waiting for the other pick…")
        put("game/p1", bot.toString())
        put("game/pick1", JSONObject.quote("scissors"))
        put("game/winner", "0")
        put("game/s0", "1")
        waitText("You win! 🎉")
        shot("12_rock_paper_scissors")
        tap("end_game")
        waitRest("game ends") { getJson("game") == JSONObject.NULL }
        step("rock paper scissors: secret pick + reveal")

        // ---------------------------------------------------------- 12. doodle guess
        waitTag("game_doodle")
        tap("game_doodle")
        waitText("Draw: ")
        waitTag("doodle_canvas")
        compose.onNodeWithTag("doodle_canvas").performTouchInput {
            swipe(centerLeft, centerRight, 600)
        }
        compose.onNodeWithTag("doodle_canvas").performTouchInput {
            swipe(topCenter, bottomCenter, 600)
        }
        waitRest("my drawing reaches Firebase") { (getJson("game/strokes") as? JSONObject)?.length() ?: 0 >= 2 }
        val word = getStr("game/word")
        put("game/p1", bot.toString())
        post("game/guesses", obj("name" to "TestBot", "text" to word, "ok" to true))
        put("game/winner", "1")
        put("game/s0", "1")
        put("game/s1", "1")
        waitText("TestBot guessed it")
        shot("13_doodle_guess")
        tap("end_game")
        waitRest("game ends") { getJson("game") == JSONObject.NULL }
        step("doodle: drawing syncs, correct guess scores")

        // ---------------------------------------------------------- 13. truth or dare
        waitTag("game_tod")
        tap("game_tod")
        waitTag("tod_truth")
        tap("tod_truth")
        waitRest("a truth card is drawn") { getStr("game/todType") == "truth" && getStr("game/todText").isNotEmpty() }
        waitText("TRUTH 💬")
        shot("14_truth_or_dare")
        tap("tod_next")
        waitRest("turn passes to the other person") { getStr("game/todName") == "TestBot" }
        waitText("TESTBOT'S TURN")
        tap("end_game")
        waitRest("game ends") { getJson("game") == JSONObject.NULL }
        step("truth or dare: cards + turns")

        // ---------------------------------------------------------- 14. notifications (app in background)
        device.pressHome()
        Thread.sleep(2500)
        check(!AppState.foreground) { "app should be in the background" }
        post("chat", obj("from" to "bot", "name" to "TestBot", "text" to "ping while you're away", "ts" to ts, "dev" to "bot-dev"))
        waitNotification(Notify.CH_MSG, "ping while you're away")
        put("members/bot2", obj("name" to "Ava", "joinedAt" to ts, "dev" to "bot2-dev"))
        waitNotification(Notify.CH_JOIN, "Ava is in LaRa")
        device.openNotification()
        Thread.sleep(2000)
        shot("15_notifications")
        device.pressHome()
        Thread.sleep(1000)
        ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        waitTag("leave_button", 20_000)
        step("message + join notifications arrive while the app is closed")

        // ---------------------------------------------------------- 15. leave
        tap("leave_button")
        waitText("LEAVE")
        compose.onNodeWithText("LEAVE").performClick()
        waitText("2 PEOPLE HERE", 20_000)
        waitRest("I'm removed from members") {
            (getJson("members") as? JSONObject)?.let { m -> m.keys().asSequence().none { m.getJSONObject(it).optString("name") == myName } } == true
        }
        check(getJson("chat") is JSONObject) { "chat should be kept" }
        shot("16_left_back_home")
        step("leave works, chat and photos are kept")
        step("ALL STEPS PASSED")
    }

    // ================================================================== helpers

    /** Closes "<some system app> isn't responding" popups from the emulator itself. */
    private fun dismissSystemDialogs() {
        try {
            device.findObject(By.pkg("android").text("Wait"))?.click()
            device.findObject(By.pkg("android").text("Close app"))?.let { device.findObject(By.pkg("android").text("Wait"))?.click() }
        } catch (_: Exception) {}
    }

    private fun back() {
        dismissSystemDialogs()
        device.pressBack()
    }

    private fun tap(tag: String) {
        dismissSystemDialogs()
        waitTag(tag)
        compose.onNodeWithTag(tag).performClick()
    }

    /** Runs JavaScript in the Music tab's web page and returns the result. */
    private fun webEval(js: String): String? {
        var result: String? = null
        val latch = java.util.concurrent.CountDownLatch(1)
        scenario?.onActivity { a ->
            val wv = findWebView(a.window.decorView)
            if (wv == null) latch.countDown() else wv.evaluateJavascript(js) { r -> result = r; latch.countDown() }
        }
        latch.await(10, java.util.concurrent.TimeUnit.SECONDS)
        return result
    }

    private fun findWebView(v: android.view.View): android.webkit.WebView? = when (v) {
        is android.webkit.WebView -> v
        is android.view.ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { findWebView(v.getChildAt(it)) }
        else -> null
    }

    private fun step(msg: String) = Log.i(TAG, "STEP ✓ $msg")

    private fun obj(vararg p: Pair<String, Any?>): String = JSONObject(p.toMap()).toString()

    private fun rest(method: String, path: String, body: String? = null): String {
        val url = URL("${Config.FIREBASE_DB_URL}/rooms/$space${if (path.isEmpty()) "" else "/$path"}.json")
        val c = url.openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 15_000
        c.readTimeout = 15_000
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        val code = c.responseCode
        val text = (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: ""
        check(code < 400) { "REST $method $path -> $code $text" }
        return text
    }

    private fun put(path: String, json: String) { rest("PUT", path, json) }
    private fun post(path: String, json: String) { rest("POST", path, json) }
    private fun restText(path: String) = rest("GET", path)
    private fun getJson(path: String): Any? = JSONTokener(rest("GET", path)).nextValue()
    private fun getStr(path: String): String = (getJson(path) as? String) ?: ""
    private fun getInt(path: String): Int = (getJson(path) as? Number)?.toInt() ?: Int.MIN_VALUE

    private fun waitRest(what: String, timeoutMs: Long = 20_000, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (try { cond() } catch (_: Exception) { false }) return
            Thread.sleep(400)
        }
        throw AssertionError("Timed out waiting for: $what")
    }

    private fun waitText(text: String, timeoutMs: Long = 15_000) {
        try {
            compose.waitUntil(timeoutMs) {
                compose.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (e: Throwable) {
            shot("FAIL_waiting_for_text")
            throw AssertionError("Text never appeared: \"$text\"", e)
        }
    }

    private fun waitGone(text: String, timeoutMs: Long = 15_000) {
        compose.waitUntil(timeoutMs) {
            compose.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
        }
    }

    private fun waitTag(tag: String, timeoutMs: Long = 15_000) {
        try {
            compose.waitUntil(timeoutMs) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
        } catch (e: Throwable) {
            shot("FAIL_waiting_for_$tag")
            throw AssertionError("Element never appeared: $tag", e)
        }
    }

    private fun waitNotification(channel: String, text: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        waitRest("notification \"$text\"", 25_000) {
            nm.activeNotifications.any { n ->
                n.notification.channelId == channel &&
                    (n.notification.extras.getCharSequence("android.title")?.toString()?.contains(text) == true ||
                        n.notification.extras.getCharSequence("android.text")?.toString()?.contains(text) == true)
            }
        }
    }

    private fun hideKeyboard() {
        scenario?.onActivity { a ->
            WindowCompat.getInsetsController(a.window, a.window.decorView).hide(WindowInsetsCompat.Type.ime())
        }
        Thread.sleep(600)
    }

    private fun shot(name: String) {
        try {
            dismissSystemDialogs()
            compose.waitForIdle()
            Thread.sleep(500)
            val bmp = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
            TestStorage().openOutputFile("$name.png").use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } catch (e: Exception) {
            Log.w(TAG, "screenshot $name failed", e)
        }
    }

    private fun tinyJpeg(): String {
        val b = Bitmap.createBitmap(240, 300, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint().apply {
            shader = LinearGradient(0f, 0f, 240f, 300f, Color.rgb(255, 179, 107), Color.rgb(123, 92, 255), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, 240f, 300f, p)
        val out = ByteArrayOutputStream()
        b.compress(Bitmap.CompressFormat.JPEG, 85, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    @Suppress("unused")
    private fun keepImports(a: JSONArray) = a

    companion object { private const val TAG = "LaraE2E" }
}
