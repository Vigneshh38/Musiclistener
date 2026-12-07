package com.vignesh.musiclistener

import org.webrtc.PeerConnection

/**
 * Fill these in once (see README, "Step 1: Firebase").
 * Values come from the google-services.json file that Firebase gives you.
 */
object Config {
    // google-services.json -> "client" -> "api_key" -> "current_key"
    const val FIREBASE_API_KEY = "PASTE_API_KEY"

    // google-services.json -> "client" -> "client_info" -> "mobilesdk_app_id"
    const val FIREBASE_APP_ID = "PASTE_APP_ID"

    // google-services.json -> "project_info" -> "project_id"
    const val FIREBASE_PROJECT_ID = "PASTE_PROJECT_ID"

    // Firebase console -> Realtime Database -> the URL at the top of the Data tab
    // Example: https://my-project-default-rtdb.asia-southeast1.firebasedatabase.app
    const val FIREBASE_DB_URL = "PASTE_DATABASE_URL"

    /**
     * Optional TURN server (a relay). Needed when friends are on different
     * mobile networks and the call stays on "connecting".
     * Several URLs can be separated by commas.
     */
    const val TURN_URLS = ""
    const val TURN_USERNAME = ""
    const val TURN_PASSWORD = ""

    const val MAX_PEOPLE = 4

    val isFirebaseConfigured: Boolean
        get() = !FIREBASE_DB_URL.startsWith("PASTE") && !FIREBASE_APP_ID.startsWith("PASTE")

    fun iceServers(): List<PeerConnection.IceServer> {
        val list = mutableListOf(
            PeerConnection.IceServer.builder(
                listOf("stun:stun.l.google.com:19302", "stun:stun1.l.google.com:19302")
            ).createIceServer()
        )
        if (TURN_URLS.isNotBlank()) {
            list += PeerConnection.IceServer.builder(TURN_URLS.split(",").map { it.trim() })
                .setUsername(TURN_USERNAME)
                .setPassword(TURN_PASSWORD)
                .createIceServer()
        }
        return list
    }
}
