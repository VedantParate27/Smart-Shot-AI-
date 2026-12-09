package com.smartshot.ai

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.smartshot.ai.data.trash.TrashSpikeProbe
import com.smartshot.ai.presentation.screens.Phase0SpikeScreen
import com.smartshot.ai.ui.theme.SmartShotAITheme

class MainActivity : ComponentActivity() {

    private var sharedUris by mutableStateOf<List<Uri>>(emptyList())
    private var sharedTriggerKey by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            SmartShotAITheme {
                Phase0SpikeScreen(
                    incomingSharedUris = sharedUris,
                    sharedTriggerKey = sharedTriggerKey,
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
        val extracted = TrashSpikeProbe.extractSharedImageUris(intent)
        if (extracted.isNotEmpty()) {
            sharedUris = extracted
            sharedTriggerKey++
        }
    }
}
