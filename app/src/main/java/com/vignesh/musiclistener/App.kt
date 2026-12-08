package com.vignesh.musiclistener

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions

class App : Application() {
    override fun onCreate() {
        super.onCreate()

        if (Config.isFirebaseConfigured && FirebaseApp.getApps(this).isEmpty()) {
            val options = FirebaseOptions.Builder()
                .setApiKey(Config.FIREBASE_API_KEY)
                .setApplicationId(Config.FIREBASE_APP_ID)
                .setProjectId(Config.FIREBASE_PROJECT_ID)
                .setDatabaseUrl(Config.FIREBASE_DB_URL)
                .build()
            FirebaseApp.initializeApp(this, options)
        }

        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CallService.CHANNEL, "Room call", NotificationManager.IMPORTANCE_LOW)
        )

        Notify.channels(this)
        RoomManager.init(this)
        RoomManager.watchConnection()
    }
}
