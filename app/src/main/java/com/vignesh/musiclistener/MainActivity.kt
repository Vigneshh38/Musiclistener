package com.vignesh.musiclistener

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ThemeStore.load(this)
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
