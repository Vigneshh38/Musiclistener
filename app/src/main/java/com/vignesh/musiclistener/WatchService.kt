package com.vignesh.musiclistener

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.google.firebase.database.ChildEventListener
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.ValueEventListener

/**
 * Quietly listens to the shared space so you get notified when:
 *  - someone joins LaRa ("Ava is in LaRa 🎧" + JOIN button)
 *  - someone sends a chat message
 * It stays connected to Firebase (a tiny, low-power connection) and shows a
 * silent "LaRa is on" notification, which Android requires for this.
 */
class WatchService : Service() {

    companion object {
        fun start(ctx: Context) {
            if (!Config.isFirebaseConfigured) return
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, WatchService::class.java))
            } catch (e: Exception) {
                Log.w("WatchService", "could not start", e)
            }
        }
    }

    private var listening = false
    private val cleanups = mutableListOf<() -> Unit>()
    private val lastJoinNotified = mutableMapOf<String, Long>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            ServiceCompat.startForeground(
                this, 7, Notify.watcher(this), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } catch (e: Exception) {
            Log.w("WatchService", "startForeground failed", e)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!listening) {
            listening = true
            listen()
        }
        return START_STICKY
    }

    private fun listen() {
        val me = Notify.deviceId(this)
        val space = RoomManager.spaceRef()

        // ---- who is here
        var known: Set<String>? = null
        val membersRef = space.child("members")
        val ml = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                val people = s.children.map { c ->
                    val dev = c.child("dev").value as? String ?: (c.key ?: "")
                    dev to (c.child("name").value as? String ?: "Someone")
                }
                val devs = people.map { it.first }.toSet()
                val before = known
                known = devs
                if (before == null) return // first load: don't notify about people already there
                val now = System.currentTimeMillis()
                people.filter { it.first !in before && it.first != me }.forEach { (dev, name) ->
                    // a short network blip can make someone "rejoin": only notify once per 10 min
                    if (now - (lastJoinNotified[dev] ?: 0L) > 10 * 60 * 1000L) {
                        lastJoinNotified[dev] = now
                        if (!AppState.foreground) Notify.joined(this@WatchService, name)
                    }
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        membersRef.addValueEventListener(ml)
        cleanups += { membersRef.removeEventListener(ml) }

        // ---- new chat messages
        val startedAt = System.currentTimeMillis()
        val chatQuery = space.child("chat").limitToLast(1)
        val cl = object : ChildEventListener {
            override fun onChildAdded(s: DataSnapshot, previousChildName: String?) {
                val ts = (s.child("ts").value as? Number)?.toLong() ?: 0L
                if (ts < startedAt - 5_000) return // old message
                if (s.child("dev").value as? String == me) return // my own
                if (AppState.foreground) return // LaRa is open, you'll see it there
                val name = s.child("name").value as? String ?: "Someone"
                val text = s.child("text").value as? String ?: return
                Notify.message(this@WatchService, name, text)
            }
            override fun onChildChanged(s: DataSnapshot, previousChildName: String?) {}
            override fun onChildRemoved(s: DataSnapshot) {}
            override fun onChildMoved(s: DataSnapshot, previousChildName: String?) {}
            override fun onCancelled(error: DatabaseError) {}
        }
        chatQuery.addChildEventListener(cl)
        cleanups += { chatQuery.removeEventListener(cl) }
    }

    override fun onDestroy() {
        cleanups.forEach { it() }
        cleanups.clear()
        super.onDestroy()
    }
}

/** Starts the listener again after the phone restarts or LaRa is updated. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> WatchService.start(ctx)
        }
    }
}
