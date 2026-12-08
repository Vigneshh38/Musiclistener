package com.vignesh.musiclistener

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class MainActivity : ComponentActivity() {
    override fun onStart() {
        super.onStart()
        AppState.foreground = true
    }

    override fun onStop() {
        AppState.foreground = false
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** "JOIN" tapped on a notification -> join right away. */
    private fun handleIntent(i: Intent?) {
        if (i?.getBooleanExtra("join", false) == true) {
            i.removeExtra("join")
            AppState.pendingJoin.value = true
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // LaRa is always dark: keep the clock/battery icons light, even when the phone is in light mode
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        ThemeStore.load(this)
        handleIntent(intent)
        WatchService.start(this)
        setContent {
            LaraTheme {
                var showIntro by rememberSaveable { mutableStateOf(true) }
                val st by RoomManager.state.collectAsStateWithLifecycle()
                Box(Modifier.fillMaxSize()) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        val screen = when {
                            !Config.isFirebaseConfigured -> 0
                            st.code == null -> 1
                            else -> 2
                        }
                        Crossfade(targetState = screen, label = "screen") { s ->
                            when (s) {
                                0 -> SetupNeededScreen()
                                1 -> HomeScreen()
                                else -> RoomScreen(RoomManager.state.collectAsStateWithLifecycle().value)
                            }
                        }
                    }
                    if (showIntro) IntroScreen(onDone = { showIntro = false })
                }
            }
        }
    }
}
