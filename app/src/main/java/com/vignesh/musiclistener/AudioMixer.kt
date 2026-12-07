package com.vignesh.musiclistener

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max

/**
 * Shares the phone's sound (music, video sound) with the room.
 *
 * How it works:
 * 1. Android 10+ lets an app record what other apps are playing
 *    ("playback capture"), after the user allows screen/audio sharing.
 * 2. WebRTC records the mic in small 10 ms pieces. Before each piece is sent,
 *    [process] adds the captured phone sound into it ("mixing").
 * 3. Friends receive one audio stream: your voice + the music.
 *
 * Mute also lives here: when muted we replace the mic part with silence,
 * but the shared music still goes through.
 */
class AudioMixer {

    companion object {
        const val SAMPLE_RATE = 48000
        private const val TAG = "AudioMixer"
    }

    @Volatile var micMuted = false
    @Volatile var shareGain = 1.0f
    @Volatile private var running = false

    private var record: AudioRecord? = null
    private var thread: Thread? = null

    // Ring buffer = a circular queue of audio samples (1 second, mono)
    private val ring = ShortArray(SAMPLE_RATE)
    private var writePos = 0
    private var readPos = 0
    private var count = 0
    private val lock = Any()

    @SuppressLint("MissingPermission") // RECORD_AUDIO is asked before joining a room
    fun start(projection: MediaProjection): Boolean {
        stop()
        val captureConfig = AudioPlaybackCaptureConfiguration.Builder(projection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        val rec = try {
            AudioRecord.Builder()
                .setAudioFormat(format)
                .setBufferSizeInBytes(max(minBuf, 9600) * 2)
                .setAudioPlaybackCaptureConfig(captureConfig)
                .build()
        } catch (e: Exception) {
            Log.e(TAG, "Could not create playback capture", e)
            return false
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            return false
        }
        synchronized(lock) { writePos = 0; readPos = 0; count = 0 }
        record = rec
        running = true
        rec.startRecording()
        thread = Thread({
            val buf = ShortArray(480) // 10 ms
            while (running) {
                val n = rec.read(buf, 0, buf.size)
                if (n > 0) write(buf, n) else if (n < 0) break
            }
        }, "share-audio").apply { start() }
        return true
    }

    fun stop() {
        running = false
        thread?.join(300)
        thread = null
        record?.let {
            try { it.stop() } catch (_: Exception) {}
            it.release()
        }
        record = null
        synchronized(lock) { writePos = 0; readPos = 0; count = 0 }
    }

    private fun write(src: ShortArray, n: Int) = synchronized(lock) {
        for (i in 0 until n) {
            ring[writePos] = src[i]
            writePos = (writePos + 1) % ring.size
            if (count < ring.size) count++ else readPos = (readPos + 1) % ring.size
        }
        // Keep delay small: if more than 150 ms is waiting, skip ahead to 50 ms.
        val maxLag = SAMPLE_RATE * 15 / 100
        if (count > maxLag) {
            val drop = count - SAMPLE_RATE / 20
            readPos = (readPos + drop) % ring.size
            count -= drop
        }
    }

    /** Called by WebRTC for every 10 ms mic piece, right before it is sent. */
    fun process(audioFormat: Int, channelCount: Int, sampleRate: Int, buffer: ByteBuffer) {
        val sharing = running
        if (!sharing && !micMuted) return
        if (audioFormat != AudioFormat.ENCODING_PCM_16BIT) return

        val dup = buffer.duplicate()
        dup.clear()
        dup.order(ByteOrder.nativeOrder())
        val samples = dup.asShortBuffer()
        val ch = max(1, channelCount)
        val frames = samples.limit() / ch
        val gain = shareGain
        val step = SAMPLE_RATE.toFloat() / max(1, sampleRate)

        synchronized(lock) {
            var acc = 0f
            for (f in 0 until frames) {
                var music = 0
                if (sharing && count > 0) {
                    music = ring[readPos].toInt()
                    acc += step
                    while (acc >= 1f && count > 0) {
                        readPos = (readPos + 1) % ring.size
                        count--
                        acc -= 1f
                    }
                }
                for (c in 0 until ch) {
                    val i = f * ch + c
                    val mic = if (micMuted) 0 else samples.get(i).toInt()
                    val mixed = (mic + music * gain).toInt().coerceIn(-32768, 32767)
                    samples.put(i, mixed.toShort())
                }
            }
        }
    }
}
