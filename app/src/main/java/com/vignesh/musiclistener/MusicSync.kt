package com.vignesh.musiclistener

import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.max

/**
 * Listen-together without screen sharing.
 *
 * Every phone plays the song itself (in the Music tab's YT Music page).
 * The room only shares a small "what's playing" note in Firebase:
 *   rooms/<CODE>/music = { vid, title, artist, art, playing, pos, at, by, byName, host }
 *     vid     = YouTube video id of the song
 *     playing = true / false
 *     pos     = position in ms at time `at` (server clock)
 *
 * When you play, pause, seek or pick a song, your phone writes that note.
 * Everyone else's phone reads it and does the same thing on their own player.
 * The last person who acted is the "DJ": their player is the one others follow.
 */
object MusicSync {

    const val HOME_MUSIC = "https://music.youtube.com"
    const val HOME_YT = "https://m.youtube.com"

    data class Track(
        val vid: String = "",
        val title: String = "",
        val artist: String = "",
        val art: String = "",
        val playing: Boolean = false,
        val pos: Long = 0,
        val at: Long = 0,
        val by: String = "",
        val byName: String = "",
        val host: String = "music"
    )

    private data class Local(
        val vid: String = "",
        val playing: Boolean = false,
        val pos: Long = 0,
        val dur: Long = 0,
        val title: String = "",
        val artist: String = "",
        val art: String = "",
        val ad: Boolean = false
    )

    /** What the UI shows in the "now playing" card. */
    data class NowPlaying(
        val vid: String,
        val title: String,
        val artist: String,
        val art: String,
        val playing: Boolean,
        val posMs: Long,
        val durMs: Long,
        val byName: String,
        val mine: Boolean,
        val loading: Boolean
    )

    private val main = Handler(Looper.getMainLooper())
    private val _now = MutableStateFlow<NowPlaying?>(null)
    val now: StateFlow<NowPlaying?> = _now.asStateFlow()

    private var musicRef: DatabaseReference? = null
    private var musicListener: ValueEventListener? = null
    private var offsetListener: ValueEventListener? = null
    private var myId = ""
    private var myName = ""
    private var serverOffset = 0L

    private var room: Track? = null
    private var local = Local()
    private var web: WebView? = null

    private var suppressUntil = 0L      // ignore player events we caused ourselves
    private var pendingApply = false    // waiting for a new song page to load
    private var lastCorrection = 0L

    // ------------------------------------------------------------ room lifecycle

    fun start(roomRef: DatabaseReference, id: String, name: String) {
        stop()
        myId = id
        myName = name
        val ref = roomRef.child("music")
        musicRef = ref
        val l = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                val vid = s.child("vid").value as? String
                room = if (vid.isNullOrEmpty()) null else Track(
                    vid = vid,
                    title = s.child("title").value as? String ?: "",
                    artist = s.child("artist").value as? String ?: "",
                    art = s.child("art").value as? String ?: "",
                    playing = s.child("playing").value as? Boolean ?: false,
                    pos = (s.child("pos").value as? Number)?.toLong() ?: 0L,
                    at = (s.child("at").value as? Number)?.toLong() ?: serverNow(),
                    by = s.child("by").value as? String ?: "",
                    byName = s.child("byName").value as? String ?: "",
                    host = s.child("host").value as? String ?: "music"
                )
                // A song left "playing" hours ago (everyone left) -> treat as paused.
                room?.let { if (it.playing && serverNow() - it.at > 3 * 60 * 60 * 1000L) room = it.copy(playing = false) }
                val r = room
                if (r != null && r.by != myId) applyRoom()
                publish()
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        ref.addValueEventListener(l)
        musicListener = l

        val off = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                serverOffset = (s.value as? Number)?.toLong() ?: 0L
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        FirebaseDatabase.getInstance().getReference(".info/serverTimeOffset").addValueEventListener(off)
        offsetListener = off
    }

    fun stop() {
        musicListener?.let { musicRef?.removeEventListener(it) }
        offsetListener?.let {
            FirebaseDatabase.getInstance().getReference(".info/serverTimeOffset").removeEventListener(it)
        }
        musicListener = null
        offsetListener = null
        musicRef = null
        room = null
        local = Local()
        pendingApply = false
        _now.value = null
    }

    /** The Music tab's WebView registers itself here. */
    fun attach(w: WebView) {
        web = w
        val r = room
        if (r != null) applyRoom(force = true) else w.loadUrl(HOME_MUSIC)
    }

    fun detach(w: WebView) {
        if (web === w) web = null
    }

    // ------------------------------------------------------------ buttons in the LaRa UI

    fun togglePlay() {
        val w = web ?: return
        val r = room
        if (local.vid.isEmpty() && r != null) {
            // Our player has no song yet: load the room's song.
            applyRoom(force = true)
            return
        }
        w.evaluateJavascript("window.laraToggle && laraToggle()", null)
    }

    fun next() {
        web?.evaluateJavascript("window.laraNext && laraNext()", null)
    }

    fun openHome(youtube: Boolean) {
        web?.loadUrl(if (youtube) HOME_YT else HOME_MUSIC)
    }

    // ------------------------------------------------------------ time helpers

    private fun serverNow() = System.currentTimeMillis() + serverOffset

    private fun projected(r: Track): Long =
        max(0L, if (r.playing) r.pos + (serverNow() - r.at) else r.pos)

    // ------------------------------------------------------------ room -> my player

    private fun applyRoom(force: Boolean = false) {
        val r = room ?: return
        val w = web ?: return
        val now = System.currentTimeMillis()
        if (local.vid != r.vid) {
            if (pendingApply && !force) return
            pendingApply = true
            suppressUntil = now + 10_000
            val host = if (r.host == "yt") HOME_YT else HOME_MUSIC
            w.loadUrl("$host/watch?v=${r.vid}")
            publish()
            return
        }
        pendingApply = false
        suppressUntil = now + 2_500
        lastCorrection = now
        val sec = projected(r) / 1000.0
        w.evaluateJavascript("window.laraApply && laraApply(${r.playing}, $sec)", null)
    }

    // ------------------------------------------------------------ my player -> room

    private fun broadcast(l: Local) {
        val ref = musicRef ?: return
        if (l.vid.isEmpty()) return
        val host = if (web?.url?.contains("music.youtube.com") == true) "music" else "yt"
        ref.setValue(
            mapOf(
                "vid" to l.vid, "title" to l.title, "artist" to l.artist, "art" to l.art,
                "playing" to l.playing, "pos" to l.pos, "at" to ServerValue.TIMESTAMP,
                "by" to myId, "byName" to myName, "host" to host
            )
        )
    }

    /** Called (on the main thread) for every event the page reports. */
    private fun onPlayerEvent(type: String, e: JSONObject) {
        val l = Local(
            vid = e.optString("vid"),
            playing = e.optBoolean("playing"),
            pos = e.optLong("pos"),
            dur = e.optLong("dur"),
            title = e.optString("title"),
            artist = e.optString("artist"),
            art = e.optString("art"),
            ad = e.optBoolean("ad")
        )
        local = l
        publish()
        if (l.ad || l.vid.isEmpty()) return

        val r = room
        val now = System.currentTimeMillis()

        // A song we asked for has finished loading -> jump to the right spot.
        if (pendingApply && r != null && l.vid == r.vid) {
            applyRoom()
            return
        }
        if (now < suppressUntil) return

        when (type) {
            "play", "pause", "seeked" -> {
                if (r != null && r.vid == l.vid && r.playing == l.playing && abs(projected(r) - l.pos) < 2_000) return
                broadcast(l)
            }
            "song" -> {
                if (r != null && r.vid == l.vid) return
                val auto = e.optBoolean("auto")
                val iAmDj = r == null || r.by == myId
                if (auto && !iAmDj && r != null) {
                    // My player moved to its own "next song". Wait for the DJ's choice instead.
                    suppressUntil = now + 1_500
                    web?.evaluateJavascript("window.laraApply && laraApply(false, 0)", null)
                    val endedVid = r.vid
                    main.postDelayed({
                        // DJ didn't pick anything (maybe they left) -> my song becomes the room's song.
                        if (room?.vid == endedVid && local.vid.isNotEmpty()) broadcast(local.copy(playing = true))
                    }, 7_000)
                    return
                }
                broadcast(l)
            }
            "meta" -> {
                if (r != null && r.vid == l.vid && r.by == myId && l.title.isNotEmpty() && l.title != r.title) {
                    musicRef?.updateChildren(mapOf("title" to l.title, "artist" to l.artist, "art" to l.art))
                }
            }
            "tick" -> {
                if (r == null || r.vid != l.vid) return
                val drift = abs(projected(r) - l.pos)
                if (r.by == myId) {
                    // I'm the DJ: if my player fell behind (buffering), re-share my real position.
                    if (r.playing && l.playing && drift > 3_000) broadcast(l)
                } else if (now - lastCorrection > 4_000 && (r.playing != l.playing || drift > 2_000)) {
                    applyRoom()
                }
            }
        }
    }

    private fun publish() {
        val r = room
        val l = local
        if (r == null && l.vid.isEmpty()) { _now.value = null; return }
        val same = r != null && l.vid == r.vid
        val vid = r?.vid ?: l.vid
        _now.value = NowPlaying(
            vid = vid,
            title = r?.title?.takeIf { it.isNotEmpty() } ?: (if (same || r == null) l.title else "") .ifEmpty { "Loading song…" },
            artist = r?.artist?.takeIf { it.isNotEmpty() } ?: (if (same || r == null) l.artist else ""),
            art = r?.art?.takeIf { it.isNotEmpty() } ?: l.art.ifEmpty { "https://i.ytimg.com/vi/$vid/hqdefault.jpg" },
            playing = if (same || r == null) l.playing else r.playing,
            posMs = if (same || r == null) l.pos else projected(r),
            durMs = if (same || r == null) l.dur else 0,
            byName = r?.byName ?: myName,
            mine = r == null || r.by == myId,
            loading = r != null && !same
        )
    }

    // ------------------------------------------------------------ JavaScript bridge

    object Bridge {
        @JavascriptInterface
        fun onEvent(json: String) {
            main.post {
                val url = web?.url ?: return@post
                if (!url.contains("youtube.com")) return@post
                try {
                    val e = JSONObject(json)
                    onPlayerEvent(e.optString("type"), e)
                } catch (_: Exception) {}
            }
        }
    }

    /**
     * Injected into YT Music / YouTube pages. Watches the page's <video> and reports
     * play / pause / seek / song changes, and lets LaRa control it.
     */
    val BRIDGE_JS = """
(function(){
  if (window.__lara) return; window.__lara = true;
  function mp(){ return document.getElementById('movie_player'); }
  function video(){ return document.querySelector('video'); }
  function vid(){
    try { var p = mp(); if (p && p.getVideoData) { var d = p.getVideoData(); if (d && d.video_id) return d.video_id; } } catch(e){}
    try { return new URL(location.href).searchParams.get('v') || ''; } catch(e){ return ''; }
  }
  function meta(){
    var t='', a='', art='';
    try { var m = navigator.mediaSession && navigator.mediaSession.metadata;
      if (m) { t = m.title||''; a = m.artist||''; if (m.artwork && m.artwork.length) art = m.artwork[m.artwork.length-1].src || ''; } } catch(e){}
    if (!t) { try { var d = mp().getVideoData(); t = d.title||''; a = a || d.author||''; } catch(e){} }
    return {title:t, artist:a, art:art};
  }
  function isAd(){
    return !!document.querySelector('.ad-showing, .ad-interrupting, ytmusic-player[player-ui-state_="AD"]');
  }
  var nearEndAt = 0;
  function send(type, extra){
    var v = video(); var m = meta();
    var s = { type:type, vid:vid(), playing: !!(v && !v.paused && !v.ended),
      pos: v ? Math.round(v.currentTime*1000) : 0,
      dur: (v && isFinite(v.duration)) ? Math.round(v.duration*1000) : 0,
      ad: isAd(), title:m.title, artist:m.artist, art:m.art };
    if (extra) for (var k in extra) s[k] = extra[k];
    try { LaraBridge.onEvent(JSON.stringify(s)); } catch(e){}
  }
  var hooked = null;
  function hook(){
    var v = video(); if (!v || v === hooked) return; hooked = v;
    ['play','pause','seeked'].forEach(function(n){ v.addEventListener(n, function(){ send(n); }); });
    v.addEventListener('ended', function(){ nearEndAt = Date.now(); });
    v.addEventListener('loadedmetadata', function(){ send('tick'); });
  }
  var lastVid = vid(), lastTitle = '';
  setInterval(function(){
    hook();
    var v = video();
    if (v && isFinite(v.duration) && v.duration > 0 && v.currentTime > v.duration - 2) nearEndAt = Date.now();
    var cv = vid();
    if (cv && cv !== lastVid) { lastVid = cv; send('song', { auto: (Date.now() - nearEndAt) < 6000 }); }
    var t = meta().title; if (t && t !== lastTitle) { lastTitle = t; send('meta'); }
    send('tick');
  }, 1000);
  window.laraApply = function(playing, sec){
    var v = video(); if (!v) return 'novideo';
    if (Math.abs(v.currentTime - sec) > 1.2) { try { v.currentTime = sec; } catch(e){} }
    if (playing && v.paused) { var p = v.play(); if (p && p.catch) p.catch(function(){}); }
    if (!playing && !v.paused) v.pause();
    return 'ok';
  };
  window.laraToggle = function(){
    var v = video(); if (!v) return;
    if (v.paused) { var p = v.play(); if (p && p.catch) p.catch(function(){}); } else v.pause();
  };
  window.laraNext = function(){
    var b = document.querySelector('ytmusic-player-bar .next-button, .next-button, .ytp-next-button, [aria-label="Next"], [aria-label="Next video"]');
    if (b) { b.click(); return 'ok'; }
    try { var p = mp(); if (p && p.nextVideo) { p.nextVideo(); return 'ok'; } } catch(e){}
    return 'none';
  };
  hook();
})();
""".trimIndent()
}
