package com.medram.aurelplayer

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import com.medram.aurelplayer.ui.AurelRoot
import com.medram.aurelplayer.ui.theme.AurelTheme
import com.medram.aurelplayer.update.LocalUpdates
import com.medram.aurelplayer.update.UpdateBanner
import com.medram.aurelplayer.update.UpdateController
import com.medram.aurelplayer.update.UpdateDialogs
import com.medram.aurelplayer.update.UpdateNotifier

class MainActivity : ComponentActivity() {
    private lateinit var updates: UpdateController

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        updates = UpdateController(this)
        updates.mgr.restoreSavedState(this)
        UpdateNotifier.schedule(this)
        setContent {
            AurelTheme {
                CompositionLocalProvider(LocalUpdates provides updates) {
                    Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
                        Column {
                            UpdateBanner(updates)
                            Box(Modifier.weight(1f)) { AurelRoot() }
                        }
                        UpdateDialogs(updates)
                    }
                }
            }
        }
        updates.handleIntent(intent)
        updates.maybeShowWhatsNew()
        updates.startupCheck()
        updates.scheduleInstallPrompt()
        updates.askNotificationPermission()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        updates.handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        updates.mgr.resumeInstallAfterPermission(this)
    }

    override fun onDestroy() {
        updates.dispose()
        super.onDestroy()
    }
}
