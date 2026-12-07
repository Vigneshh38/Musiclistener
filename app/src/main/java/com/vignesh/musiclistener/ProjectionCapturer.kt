package com.vignesh.musiclistener

import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.projection.MediaProjection
import android.view.Surface
import org.webrtc.CapturerObserver
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoCapturer

/**
 * Turns the phone screen into a WebRTC video track.
 *
 * Android mirrors the screen into a "virtual display" (a fake screen) whose
 * picture is drawn onto a texture that WebRTC reads frame by frame.
 * We use our own MediaProjection here so the same permission can also be
 * used to capture the phone's sound (see [AudioMixer]).
 */
class ProjectionCapturer(private val projection: MediaProjection) : VideoCapturer {

    private var helper: SurfaceTextureHelper? = null
    private var observer: CapturerObserver? = null
    private var display: VirtualDisplay? = null
    private var surface: Surface? = null
    private var dpi = 320
    private var width = 0
    private var height = 0

    override fun initialize(
        surfaceTextureHelper: SurfaceTextureHelper,
        context: Context,
        capturerObserver: CapturerObserver
    ) {
        helper = surfaceTextureHelper
        observer = capturerObserver
        dpi = context.resources.displayMetrics.densityDpi
    }

    override fun startCapture(width: Int, height: Int, framerate: Int) {
        val h = helper ?: return
        this.width = width
        this.height = height
        h.setTextureSize(width, height)
        val s = Surface(h.surfaceTexture)
        surface = s
        display = projection.createVirtualDisplay(
            "MusicListenerScreen", width, height, dpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, s, null, null
        )
        observer?.onCapturerStarted(true)
        h.startListening { frame -> observer?.onFrameCaptured(frame) }
    }

    override fun stopCapture() {
        helper?.stopListening()
        display?.release()
        display = null
        surface?.release()
        surface = null
        observer?.onCapturerStopped()
    }

    /** Called when the phone rotates, so landscape videos fill the frame. */
    override fun changeCaptureFormat(width: Int, height: Int, framerate: Int) {
        if (width == this.width && height == this.height) return
        val h = helper ?: return
        this.width = width
        this.height = height
        h.setTextureSize(width, height)
        display?.resize(width, height, dpi)
    }

    override fun dispose() {}

    override fun isScreencast(): Boolean = true
}
