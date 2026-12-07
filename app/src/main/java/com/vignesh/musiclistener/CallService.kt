package com.vignesh.musiclistener

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat

/**
 * Keeps the call alive when you leave the app (to open YouTube etc.).
 * Android requires a "foreground service" with a visible notification
 * for using the mic and screen sharing in the background.
 */
class CallService : Service() {

    companion object {
        const val CHANNEL = "room_call"
        private const val NOTIF_ID = 42
        private const val ACTION_START = "start"
        private const val ACTION_SHARE = "share"
        private const val EXTRA_RESULT = "result"
        private const val EXTRA_DATA = "data"
        private const val EXTRA_VIDEO = "video"

        var instance: CallService? = null
            private set

        fun start(ctx: Context) {
            ContextCompat.startForegroundService(
                ctx, Intent(ctx, CallService::class.java).setAction(ACTION_START)
            )
        }

        fun startShare(ctx: Context, resultCode: Int, data: Intent, withVideo: Boolean) {
            ContextCompat.startForegroundService(
                ctx,
                Intent(ctx, CallService::class.java)
                    .setAction(ACTION_SHARE)
                    .putExtra(EXTRA_RESULT, resultCode)
                    .putExtra(EXTRA_DATA, data)
                    .putExtra(EXTRA_VIDEO, withVideo)
            )
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, CallService::class.java))
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_SHARE) {
            // Android 14+: the service must be "mediaProjection" type BEFORE getMediaProjection()
            goForeground(true)
            val resultCode = intent.getIntExtra(EXTRA_RESULT, 0)
            val data = IntentCompat.getParcelableExtra(intent, EXTRA_DATA, Intent::class.java)
            val withVideo = intent.getBooleanExtra(EXTRA_VIDEO, true)
            val mpm = getSystemService(MediaProjectionManager::class.java)
            val projection = try {
                data?.let { mpm.getMediaProjection(resultCode, it) }
            } catch (e: Exception) {
                Log.e("CallService", "getMediaProjection failed", e)
                null
            }
            if (projection != null) RoomManager.startShare(projection, withVideo)
            else goForeground(false)
        } else {
            goForeground(false)
        }
        return START_NOT_STICKY
    }

    fun setProjectionActive(active: Boolean) {
        try { goForeground(active) } catch (e: Exception) { Log.w("CallService", "fg update failed", e) }
    }

    private fun goForeground(projection: Boolean) {
        var type = 0
        if (Build.VERSION.SDK_INT >= 30) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        if (projection) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(projection), type)
    }

    private fun buildNotification(sharing: Boolean): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        val code = RoomManager.state.value.code ?: ""
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_room)
            .setContentTitle(if (sharing) "Sharing in room $code" else "In room $code")
            .setContentText("Tap to open Music Listener")
            .setOngoing(true)
            .setContentIntent(open)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .build()
    }
}
