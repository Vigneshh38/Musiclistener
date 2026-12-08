package com.vignesh.musiclistener

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.UUID

/** Small app-wide flags. */
object AppState {
    /** true while LaRa is open on screen (then we don't pop notifications). */
    @Volatile var foreground = false

    /** Set when the user taps "JOIN" on a notification. */
    val pendingJoin = MutableStateFlow(false)
}

/** All LaRa notifications in one place. */
object Notify {
    const val CH_MSG = "lara_messages"
    const val CH_JOIN = "lara_presence"
    const val CH_WATCH = "lara_watch"
    private const val JOIN_ID = 2000
    private var msgId = 3000

    fun channels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(CH_MSG, "Messages", NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(CH_JOIN, "Someone joined LaRa", NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(CH_WATCH, "LaRa running quietly", NotificationManager.IMPORTANCE_MIN).apply {
                    setShowBadge(false)
                    description = "Needed so LaRa can tell you when someone joins or texts"
                },
            )
        )
    }

    /** A random id for this phone, kept forever (so we never notify you about yourself). */
    fun deviceId(ctx: Context): String {
        val prefs = ctx.getSharedPreferences("lara", Context.MODE_PRIVATE)
        return prefs.getString("device_id", null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString("device_id", it).apply()
        }
    }

    private fun canPost(ctx: Context) =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun openApp(ctx: Context, join: Boolean): PendingIntent = PendingIntent.getActivity(
        ctx, if (join) 11 else 10,
        Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra("join", join),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    @SuppressLint("MissingPermission")
    fun message(ctx: Context, name: String, text: String) {
        if (!canPost(ctx)) return
        val n = NotificationCompat.Builder(ctx, CH_MSG)
            .setSmallIcon(R.drawable.ic_stat_room)
            .setContentTitle("$name 💬")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx, false))
            .build()
        NotificationManagerCompat.from(ctx).notify(msgId++, n)
    }

    @SuppressLint("MissingPermission")
    fun joined(ctx: Context, name: String) {
        if (!canPost(ctx)) return
        val n = NotificationCompat.Builder(ctx, CH_JOIN)
            .setSmallIcon(R.drawable.ic_stat_room)
            .setContentTitle("$name is in LaRa 🎧")
            .setContentText("Tap to join and talk together")
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx, false))
            .addAction(0, "JOIN", openApp(ctx, true))
            .build()
        NotificationManagerCompat.from(ctx).notify(JOIN_ID, n)
    }

    fun watcher(ctx: Context): Notification =
        NotificationCompat.Builder(ctx, CH_WATCH)
            .setSmallIcon(R.drawable.ic_stat_room)
            .setContentTitle("LaRa is on")
            .setContentText("You'll know when someone joins or texts")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .setContentIntent(openApp(ctx, false))
            .build()
}
