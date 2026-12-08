package com.vignesh.musiclistener

import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.hardware.display.DisplayManager
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import com.google.firebase.database.ChildEventListener
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import com.google.android.gms.tasks.Task
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpSender
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.audio.AudioRecordDataCallback
import org.webrtc.audio.JavaAudioDeviceModule
import java.nio.ByteBuffer
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The brain of the app.
 *
 * Firebase (the "signaling" server) only helps phones find each other:
 *   rooms/<CODE>/members/<id>       -> who is in the room
 *   rooms/<CODE>/signals/<id>/...   -> connection messages for that person
 *   rooms/<CODE>/sharer             -> who is sharing right now
 *   rooms/<CODE>/chat/...           -> text messages
 *
 * Voice and screen video go directly phone-to-phone with WebRTC
 * (every person connects to every other person: a "mesh").
 */
object RoomManager {

    private const val TAG = "RoomManager"
    private const val CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    data class Member(val id: String, val name: String, val status: String)
    data class ChatMsg(val id: String, val fromId: String, val name: String, val text: String)
    data class Sharer(val id: String, val name: String, val video: Boolean)

    data class UiState(
        val code: String? = null,
        val myId: String = "",
        val myName: String = "",
        val members: List<Member> = emptyList(),
        val chat: List<ChatMsg> = emptyList(),
        val unread: Int = 0,
        val micMuted: Boolean = false,
        val speakerOn: Boolean = true,
        val sharing: Boolean = false,
        val sharingVideo: Boolean = false,
        val sharer: Sharer? = null,
        val remoteVideo: VideoTrack? = null
    )

    private class Peer(val id: String, val pc: PeerConnection) {
        var remoteDescSet = false
        val pendingIce = mutableListOf<IceCandidate>()
        var remoteVideo: VideoTrack? = null
    }

    private val main = Handler(Looper.getMainLooper())
    private lateinit var appContext: Context
    private var factory: PeerConnectionFactory? = null
    val eglBase: EglBase by lazy { EglBase.create() }
    val mixer = AudioMixer()

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var roomRef: DatabaseReference? = null
    private val cleanups = mutableListOf<() -> Unit>()
    private val peers = mutableMapOf<String, Peer>()
    private val earlyIce = mutableMapOf<String, MutableList<IceCandidate>>()
    private val memberNames = linkedMapOf<String, String>()
    private val peerStatus = mutableMapOf<String, String>()
    private var sharerRaw: Pair<String, Boolean>? = null

    private var audioSource: AudioSource? = null
    private var audioTrack: AudioTrack? = null

    private var projection: MediaProjection? = null
    private var capturer: ProjectionCapturer? = null
    private var videoSource: VideoSource? = null
    private var screenTrack: VideoTrack? = null
    private var textureHelper: SurfaceTextureHelper? = null

    // ---------------------------------------------------------------- setup

    fun init(ctx: Context) {
        if (factory != null) return
        appContext = ctx.applicationContext
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(appContext).createInitializationOptions()
        )
        val adm = JavaAudioDeviceModule.builder(appContext)
            .setUseHardwareAcousticEchoCanceler(true)
            .setUseHardwareNoiseSuppressor(true)
            .setInputSampleRate(AudioMixer.SAMPLE_RATE)
            .setOutputSampleRate(AudioMixer.SAMPLE_RATE)
            .setAudioRecordDataCallback(object : AudioRecordDataCallback {
                override fun onAudioDataRecorded(
                    audioFormat: Int, channelCount: Int, sampleRate: Int, audioBuffer: ByteBuffer
                ) {
                    mixer.process(audioFormat, channelCount, sampleRate, audioBuffer)
                }
            })
            .createAudioDeviceModule()
        factory = PeerConnectionFactory.builder()
            .setAudioDeviceModule(adm)
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(eglBase.eglBaseContext))
            .createPeerConnectionFactory()

        // When the phone rotates while sharing, resize the shared picture.
        appContext.registerComponentCallbacks(object : ComponentCallbacks {
            override fun onConfigurationChanged(newConfig: Configuration) {
                main.postDelayed({
                    capturer?.let { val (w, h) = captureSize(); it.changeCaptureFormat(w, h, 30) }
                }, 300)
            }
            @Deprecated("Deprecated in Java")
            override fun onLowMemory() {}
        })
    }

    // ---------------------------------------------------------------- rooms


    /** true when the phone is connected to the Firebase server. */
    private val _online = MutableStateFlow(false)
    val online: StateFlow<Boolean> = _online.asStateFlow()

    fun watchConnection() {
        if (!Config.isFirebaseConfigured) return
        FirebaseDatabase.getInstance().getReference(".info/connected")
            .addValueEventListener(object : ValueEventListener {
                override fun onDataChange(s: DataSnapshot) { _online.value = s.value == true }
                override fun onCancelled(error: DatabaseError) {}
            })
    }

    private fun friendly(msg: String?): String = when {
        msg == null -> "Something went wrong. Try again."
        msg.contains("ermission", ignoreCase = true) ->
            "Server said no (permission denied). In Firebase → Realtime Database → Rules, paste the LaRa rules and tap Publish."
        else -> msg
    }

    private fun timeoutMsg() =
        "Can't reach the LaRa server. Check your internet, and that the database URL in Config.kt is right."

    /** Waits for a Firebase write, but gives up after 10 s with a clear message. */
    private suspend fun <T> Task<T>.awaitSafe(): T = try {
        withTimeout(10_000) { await() }
    } catch (e: TimeoutCancellationException) {
        throw IllegalStateException(timeoutMsg())
    } catch (e: Exception) {
        throw IllegalStateException(friendly(e.message))
    }

    /** Reads a value once, with a 10 s limit. */
    private suspend fun readOnce(ref: DatabaseReference): DataSnapshot = try {
        withTimeout(10_000) {
            suspendCancellableCoroutine { cont ->
                ref.addListenerForSingleValueEvent(object : ValueEventListener {
                    override fun onDataChange(s: DataSnapshot) { if (cont.isActive) cont.resume(s) }
                    override fun onCancelled(error: DatabaseError) {
                        if (cont.isActive) cont.resumeWithException(IllegalStateException(friendly(error.message)))
                    }
                })
            }
        }
    } catch (e: TimeoutCancellationException) {
        throw IllegalStateException(timeoutMsg())
    }

    /** The one shared space everyone joins (no room codes). */
    fun spaceRef(): DatabaseReference =
        FirebaseDatabase.getInstance().getReference("rooms").child(Config.SPACE_ID)

    /** Who is in LaRa right now — shown on the home screen before you join. */
    private val _lobby = MutableStateFlow<List<String>>(emptyList())
    val lobby: StateFlow<List<String>> = _lobby.asStateFlow()
    private var lobbyStarted = false

    fun watchLobby() {
        if (lobbyStarted || !Config.isFirebaseConfigured) return
        lobbyStarted = true
        spaceRef().child("members").addValueEventListener(object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                _lobby.value = s.children.mapNotNull { it.child("name").value as? String }
            }
            override fun onCancelled(error: DatabaseError) {}
        })
    }

    /** Join the shared space. */
    suspend fun join(name: String) {
        FirebaseDatabase.getInstance().goOnline()
        val count = readOnce(spaceRef().child("members")).childrenCount
        if (count >= Config.MAX_PEOPLE) error("LaRa is full right now (max ${Config.MAX_PEOPLE} people)")
        enter(Config.SPACE_ID, name)
    }

    private suspend fun enter(code: String, name: String) {
        if (_state.value.code != null) leave()
        val ref = FirebaseDatabase.getInstance().getReference("rooms").child(code)
        val myId = ref.child("members").push().key ?: error("Could not get an id")
        val me = ref.child("members").child(myId)
        me.onDisconnect().removeValue()
        ref.child("signals").child(myId).onDisconnect().removeValue()
        me.setValue(mapOf("name" to name, "joinedAt" to ServerValue.TIMESTAMP, "dev" to Notify.deviceId(appContext))).awaitSafe()

        roomRef = ref
        memberNames.clear(); peerStatus.clear(); earlyIce.clear(); sharerRaw = null
        mixer.micMuted = false
        val speaker = !headsetConnected()
        _state.value = UiState(code = code, myId = myId, myName = name, speakerOn = speaker)
        startAudio()
        setAudioRouting(true, speaker)
        listen(ref, myId, name)
        MusicSync.start(ref, myId, name)
        GameSync.start(ref, Notify.deviceId(appContext), name)
    }

    private fun listen(ref: DatabaseReference, myId: String, myName: String) {
        // --- members
        val membersRef = ref.child("members")
        val membersListener = object : ChildEventListener {
            override fun onChildAdded(s: DataSnapshot, previousChildName: String?) {
                val id = s.key ?: return
                memberNames[id] = s.child("name").value as? String ?: "Friend"
                // The person who joined later (bigger id) starts the call. No clashes.
                if (id != myId && myId > id && !peers.containsKey(id)) callPeer(id)
                publish()
            }
            override fun onChildRemoved(s: DataSnapshot) {
                val id = s.key ?: return
                if (id == myId) {
                    // Our entry vanished (network blip). Add ourselves back.
                    if (roomRef === ref) {
                        val me = membersRef.child(myId)
                        me.onDisconnect().removeValue()
                        me.setValue(mapOf("name" to myName, "joinedAt" to ServerValue.TIMESTAMP, "dev" to Notify.deviceId(appContext)))
                    }
                    return
                }
                memberNames.remove(id)
                earlyIce.remove(id)
                closePeer(id)
                publish()
            }
            override fun onChildChanged(s: DataSnapshot, previousChildName: String?) {}
            override fun onChildMoved(s: DataSnapshot, previousChildName: String?) {}
            override fun onCancelled(error: DatabaseError) { Log.w(TAG, "members: ${error.message}") }
        }
        membersRef.addChildEventListener(membersListener)
        cleanups += { membersRef.removeEventListener(membersListener) }

        // --- signals sent to me
        val sigRef = ref.child("signals").child(myId)
        val sigListener = object : ChildEventListener {
            override fun onChildAdded(s: DataSnapshot, previousChildName: String?) {
                s.ref.removeValue()
                val from = s.child("from").value as? String ?: return
                when (s.child("type").value as? String) {
                    "offer" -> (s.child("sdp").value as? String)?.let { onOffer(from, it) }
                    "answer" -> (s.child("sdp").value as? String)?.let { onAnswer(from, it) }
                    "ice" -> {
                        val cand = s.child("cand").value as? String ?: return
                        val mid = s.child("mid").value as? String
                        val idx = (s.child("idx").value as? Number)?.toInt() ?: 0
                        onIce(from, IceCandidate(mid, idx, cand))
                    }
                }
            }
            override fun onChildRemoved(s: DataSnapshot) {}
            override fun onChildChanged(s: DataSnapshot, previousChildName: String?) {}
            override fun onChildMoved(s: DataSnapshot, previousChildName: String?) {}
            override fun onCancelled(error: DatabaseError) { Log.w(TAG, "signals: ${error.message}") }
        }
        sigRef.addChildEventListener(sigListener)
        cleanups += { sigRef.removeEventListener(sigListener) }

        // --- who is sharing
        val sharerRef = ref.child("sharer")
        val sharerListener = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                val id = s.child("id").value as? String
                sharerRaw = id?.let { it to (s.child("video").value as? Boolean ?: true) }
                // Someone else started sharing -> we stop (one sharer at a time).
                if (_state.value.sharing && id != null && id != myId) stopShare()
                publish()
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        sharerRef.addValueEventListener(sharerListener)
        cleanups += { sharerRef.removeEventListener(sharerListener) }

        // --- chat
        val chatQuery = ref.child("chat").limitToLast(100)
        val chatListener = object : ChildEventListener {
            override fun onChildAdded(s: DataSnapshot, previousChildName: String?) {
                val msg = ChatMsg(
                    id = s.key ?: return,
                    fromId = s.child("from").value as? String ?: "",
                    name = s.child("name").value as? String ?: "Friend",
                    text = s.child("text").value as? String ?: return
                )
                val st = _state.value
                if (st.chat.any { it.id == msg.id }) return
                _state.value = st.copy(
                    chat = (st.chat + msg).takeLast(100),
                    unread = if (msg.fromId != myId) st.unread + 1 else st.unread
                )
            }
            override fun onChildRemoved(s: DataSnapshot) {}
            override fun onChildChanged(s: DataSnapshot, previousChildName: String?) {}
            override fun onChildMoved(s: DataSnapshot, previousChildName: String?) {}
            override fun onCancelled(error: DatabaseError) {}
        }
        chatQuery.addChildEventListener(chatListener)
        cleanups += { chatQuery.removeEventListener(chatListener) }
    }

    fun leave() {
        val st = _state.value
        MusicSync.stop()
        GameSync.stop()
        if (st.sharing) stopShare()
        cleanups.forEach { it() }
        cleanups.clear()
        peers.keys.toList().forEach { closePeer(it) }
        earlyIce.clear()
        roomRef?.let { ref ->
            val me = ref.child("members").child(st.myId)
            me.onDisconnect().cancel()
            me.removeValue()
            ref.child("signals").child(st.myId).onDisconnect().cancel()
            ref.child("signals").child(st.myId).removeValue()
            // Last person out pauses the music (photos and chat are kept).
            ref.child("members").get().addOnSuccessListener { snap ->
                if (snap.childrenCount == 0L) ref.child("music").child("playing").setValue(false)
            }
        }
        roomRef = null
        audioTrack?.dispose(); audioTrack = null
        audioSource?.dispose(); audioSource = null
        setAudioRouting(false, false)
        memberNames.clear(); peerStatus.clear(); sharerRaw = null
        _state.value = UiState()
        if (::appContext.isInitialized) CallService.stop(appContext)
    }

    // ---------------------------------------------------------------- controls

    fun toggleMic() {
        val muted = !_state.value.micMuted
        mixer.micMuted = muted
        _state.value = _state.value.copy(micMuted = muted)
    }

    fun toggleSpeaker() {
        val on = !_state.value.speakerOn
        applySpeaker(on)
        _state.value = _state.value.copy(speakerOn = on)
    }

    fun markChatRead() {
        if (_state.value.unread != 0) _state.value = _state.value.copy(unread = 0)
    }

    fun sendChat(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        val st = _state.value
        roomRef?.child("chat")?.push()?.setValue(
            mapOf(
                "from" to st.myId, "name" to st.myName, "text" to t,
                "ts" to ServerValue.TIMESTAMP, "dev" to Notify.deviceId(appContext)
            )
        )
    }

    // ---------------------------------------------------------------- audio

    private fun startAudio() {
        if (audioTrack != null) return
        val f = factory ?: return
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
            // Noise suppression / auto volume damage music quality, so they stay off.
            // (The phone's own hardware noise filter still cleans the mic.)
            mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "false"))
            mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "false"))
            mandatory.add(MediaConstraints.KeyValuePair("googHighpassFilter", "true"))
        }
        val source = f.createAudioSource(constraints)
        audioSource = source
        audioTrack = f.createAudioTrack("mic0", source).apply { setEnabled(true) }
    }

    private val headsetTypes = setOf(
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        26 // TYPE_BLE_HEADSET
    )

    private fun audioManager() = appContext.getSystemService(AudioManager::class.java)

    private fun headsetConnected(): Boolean =
        audioManager().getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
            it.type in headsetTypes || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
        }

    private fun setAudioRouting(active: Boolean, speaker: Boolean) {
        val am = audioManager()
        if (!active) {
            if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice()
            else setSpeakerLegacy(am, false)
            am.mode = AudioManager.MODE_NORMAL
            return
        }
        am.mode = AudioManager.MODE_IN_COMMUNICATION
        applySpeaker(speaker)
    }

    private fun applySpeaker(on: Boolean) {
        val am = audioManager()
        if (Build.VERSION.SDK_INT >= 31) {
            val devices = am.availableCommunicationDevices
            val target = if (on) {
                devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            } else {
                devices.firstOrNull { it.type in headsetTypes }
                    ?: devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
            }
            if (target != null) am.setCommunicationDevice(target) else am.clearCommunicationDevice()
        } else {
            setSpeakerLegacy(am, on)
        }
    }

    @Suppress("DEPRECATION")
    private fun setSpeakerLegacy(am: AudioManager, on: Boolean) {
        am.isSpeakerphoneOn = on
    }

    // ---------------------------------------------------------------- screen / sound sharing

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            // User pressed "Stop sharing" in the Android notification/status bar
            main.post { if (_state.value.sharing) stopShare() }
        }
    }

    /** Called by [CallService] after the user allowed sharing. */
    fun startShare(proj: MediaProjection, withVideo: Boolean) {
        val f = factory ?: return
        if (_state.value.code == null) { proj.stop(); return }
        if (_state.value.sharing) stopShare()

        projection = proj
        proj.registerCallback(projectionCallback, main) // must happen before createVirtualDisplay
        mixer.start(proj)

        if (withVideo) {
            val helper = SurfaceTextureHelper.create("ScreenShare", eglBase.eglBaseContext)
            val source = f.createVideoSource(true)
            val cap = ProjectionCapturer(proj)
            cap.initialize(helper, appContext, source.capturerObserver)
            val (w, h) = captureSize()
            cap.startCapture(w, h, 30)
            val track = f.createVideoTrack("screen0", source)
            textureHelper = helper; videoSource = source; capturer = cap; screenTrack = track
            peers.values.forEach { attachVideo(it, track) }
        }

        val st = _state.value
        _state.value = st.copy(sharing = true, sharingVideo = withVideo)
        roomRef?.child("sharer")?.let {
            it.onDisconnect().removeValue()
            it.setValue(mapOf("id" to st.myId, "video" to withVideo))
        }
        CallService.instance?.setProjectionActive(true)
        publish()
    }

    fun stopShare() {
        peers.values.forEach { attachVideo(it, null) }
        try { capturer?.stopCapture() } catch (_: Exception) {}
        capturer?.dispose(); capturer = null
        screenTrack?.dispose(); screenTrack = null
        videoSource?.dispose(); videoSource = null
        textureHelper?.dispose(); textureHelper = null
        mixer.stop()
        projection?.let {
            try { it.unregisterCallback(projectionCallback); it.stop() } catch (_: Exception) {}
        }
        projection = null

        val st = _state.value
        if (st.sharing) {
            _state.value = st.copy(sharing = false, sharingVideo = false)
            val ref = roomRef?.child("sharer")
            if (ref != null && sharerRaw?.first == st.myId) {
                ref.onDisconnect().cancel()
                ref.removeValue()
            }
        }
        CallService.instance?.setProjectionActive(false)
        publish()
    }

    /** Share at 720p on the short side; keeps phone shape and handles rotation. */
    private fun captureSize(): Pair<Int, Int> {
        val display = appContext.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        val m = DisplayMetrics()
        @Suppress("DEPRECATION")
        display?.getRealMetrics(m)
        val sw = if (m.widthPixels > 0) m.widthPixels else 1080
        val sh = if (m.heightPixels > 0) m.heightPixels else 2400
        val scale = 720f / min(sw, sh).coerceAtLeast(1)
        fun even(x: Float) = ((x.roundToInt() / 2) * 2).coerceAtLeast(2)
        return even(sw * scale) to even(sh * scale)
    }

    private fun attachVideo(peer: Peer, track: VideoTrack?) {
        val sender = peer.pc.transceivers
            .firstOrNull { it.mediaType == MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO }?.sender ?: return
        sender.setTrack(track, false)
        if (track != null) tuneVideoSender(sender)
    }

    private fun tuneVideoSender(sender: RtpSender) {
        try {
            val p = sender.parameters
            p.encodings.forEach { it.maxBitrateBps = 2_500_000; it.maxFramerate = 30 }
            sender.setParameters(p)
        } catch (e: Exception) {
            Log.w(TAG, "tune video failed", e)
        }
    }

    // ---------------------------------------------------------------- WebRTC peers

    private fun createPeer(id: String): Peer? {
        val f = factory ?: return null
        val config = PeerConnection.RTCConfiguration(Config.iceServers()).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }
        lateinit var peer: Peer
        val pc = f.createPeerConnection(config, object : PeerConnection.Observer {
            override fun onIceCandidate(c: IceCandidate) {
                send(id, mapOf("type" to "ice", "mid" to c.sdpMid, "idx" to c.sdpMLineIndex, "cand" to c.sdp))
            }

            override fun onConnectionChange(newState: PeerConnection.PeerConnectionState) {
                main.post {
                    if (peers[id] !== peer) return@post
                    peerStatus[id] = when (newState) {
                        PeerConnection.PeerConnectionState.CONNECTED -> "connected"
                        PeerConnection.PeerConnectionState.FAILED -> "failed"
                        PeerConnection.PeerConnectionState.DISCONNECTED -> "reconnecting"
                        else -> "connecting"
                    }
                    publish()
                    if (newState == PeerConnection.PeerConnectionState.FAILED) retryLater(id, peer)
                }
            }

            override fun onTrack(transceiver: RtpTransceiver) {
                val track = transceiver.receiver.track()
                if (track is VideoTrack) main.post {
                    if (peers[id] === peer) { peer.remoteVideo = track; publish() }
                }
            }

            override fun onSignalingChange(state: PeerConnection.SignalingState) {}
            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {}
            override fun onIceConnectionReceivingChange(receiving: Boolean) {}
            override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {}
            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) {}
            override fun onAddStream(stream: MediaStream) {}
            override fun onRemoveStream(stream: MediaStream) {}
            override fun onDataChannel(channel: DataChannel) {}
            override fun onRenegotiationNeeded() {}
        }) ?: return null
        peer = Peer(id, pc)
        earlyIce.remove(id)?.let { peer.pendingIce += it }
        peers[id] = peer
        peerStatus[id] = "connecting"
        return peer
    }

    private fun retryLater(id: String, peer: Peer) {
        main.postDelayed({
            val myId = _state.value.myId
            if (peers[id] === peer && memberNames.containsKey(id) && myId > id) {
                closePeer(id)
                callPeer(id)
            }
        }, 2000)
    }

    /**
     * Audio and video "lanes" are opened once at the start. Screen sharing later
     * just puts a picture into the video lane, so no re-connection is needed.
     */
    private fun callPeer(id: String) {
        val peer = createPeer(id) ?: return
        val track = audioTrack ?: return
        peer.pc.addTransceiver(
            track,
            RtpTransceiver.RtpTransceiverInit(RtpTransceiver.RtpTransceiverDirection.SEND_RECV, listOf("room"))
        )
        val video = peer.pc.addTransceiver(
            MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO,
            RtpTransceiver.RtpTransceiverInit(RtpTransceiver.RtpTransceiverDirection.SEND_RECV)
        )
        screenTrack?.let { video.sender.setTrack(it, false); tuneVideoSender(video.sender) }

        peer.pc.createOffer(object : SdpAdapter() {
            override fun onCreateSuccess(desc: SessionDescription) {
                val tuned = SessionDescription(desc.type, tuneSdp(desc.description))
                peer.pc.setLocalDescription(object : SdpAdapter() {
                    override fun onSetSuccess() {
                        send(id, mapOf("type" to "offer", "sdp" to tuned.description))
                    }
                }, tuned)
            }
        }, MediaConstraints())
    }

    private fun onOffer(from: String, sdp: String) {
        closePeer(from)
        val peer = createPeer(from) ?: return
        peer.pc.setRemoteDescription(object : SdpAdapter() {
            override fun onSetSuccess() {
                main.post {
                    if (peers[from] !== peer) return@post
                    peer.remoteDescSet = true
                    peer.pc.transceivers.forEach { t ->
                        t.setDirection(RtpTransceiver.RtpTransceiverDirection.SEND_RECV)
                        when (t.mediaType) {
                            MediaStreamTrack.MediaType.MEDIA_TYPE_AUDIO ->
                                t.sender.setTrack(audioTrack, false)
                            MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO ->
                                screenTrack?.let { t.sender.setTrack(it, false); tuneVideoSender(t.sender) }
                            else -> {}
                        }
                    }
                    drainIce(peer)
                    peer.pc.createAnswer(object : SdpAdapter() {
                        override fun onCreateSuccess(desc: SessionDescription) {
                            val tuned = SessionDescription(desc.type, tuneSdp(desc.description))
                            peer.pc.setLocalDescription(object : SdpAdapter() {
                                override fun onSetSuccess() {
                                    send(from, mapOf("type" to "answer", "sdp" to tuned.description))
                                }
                            }, tuned)
                        }
                    }, MediaConstraints())
                }
            }
        }, SessionDescription(SessionDescription.Type.OFFER, sdp))
    }

    private fun onAnswer(from: String, sdp: String) {
        val peer = peers[from] ?: return
        peer.pc.setRemoteDescription(object : SdpAdapter() {
            override fun onSetSuccess() {
                main.post { peer.remoteDescSet = true; drainIce(peer) }
            }
        }, SessionDescription(SessionDescription.Type.ANSWER, sdp))
    }

    private fun onIce(from: String, c: IceCandidate) {
        val peer = peers[from]
        when {
            peer == null -> earlyIce.getOrPut(from) { mutableListOf() } += c
            peer.remoteDescSet -> peer.pc.addIceCandidate(c)
            else -> peer.pendingIce += c
        }
    }

    private fun drainIce(peer: Peer) {
        peer.pendingIce.forEach { peer.pc.addIceCandidate(it) }
        peer.pendingIce.clear()
    }

    private fun closePeer(id: String) {
        val p = peers.remove(id) ?: return
        peerStatus.remove(id)
        try { p.pc.close(); p.pc.dispose() } catch (_: Exception) {}
    }

    private fun send(to: String, data: Map<String, Any?>) {
        val ref = roomRef ?: return
        ref.child("signals").child(to).push().setValue(data + ("from" to _state.value.myId))
    }

    /** Ask for higher-quality Opus audio (128 kbps) so music sounds good. */
    private fun tuneSdp(sdp: String): String {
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

    // ---------------------------------------------------------------- UI state

    private fun publish() {
        val s = _state.value
        val members = memberNames.map { (id, name) ->
            Member(id, name, if (id == s.myId) "you" else peerStatus[id] ?: "connecting")
        }
        val sharer = sharerRaw?.let { (id, video) -> Sharer(id, memberNames[id] ?: "Someone", video) }
        val remote = sharer?.takeIf { it.id != s.myId && it.video }?.let { peers[it.id]?.remoteVideo }
        _state.value = s.copy(members = members, sharer = sharer, remoteVideo = remote)
    }
}

/** Empty SdpObserver so we only override what we need. */
open class SdpAdapter : SdpObserver {
    override fun onCreateSuccess(desc: SessionDescription) {}
    override fun onSetSuccess() {}
    override fun onCreateFailure(error: String?) { Log.w("Sdp", "create failed: $error") }
    override fun onSetFailure(error: String?) { Log.w("Sdp", "set failed: $error") }
}
