package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.ThemeMode
import com.example.ui.navigation.VidLoadRoot
import com.example.ui.theme.VidLoadTheme
import com.example.util.FormatUtils

class MainActivity : ComponentActivity() {

    private var incomingSharedUrl by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        val app = application as VidLoadApp
        setContent {
            val settings by app.settingsRepository.settings.collectAsStateWithLifecycle(
                initialValue = com.example.domain.model.UserSettings(themeMode = ThemeMode.DARK)
            )
            VidLoadTheme(themeMode = settings.themeMode) {
                VidLoadRoot(
                    sharedIncomingUrl = incomingSharedUrl,
                    onConsumeSharedUrl = { incomingSharedUrl = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            val extracted = FormatUtils.extractFirstUrl(sharedText) ?: sharedText?.trim()
            if (!extracted.isNullOrBlank()) {
                incomingSharedUrl = extracted
            }
        }
    }
}
