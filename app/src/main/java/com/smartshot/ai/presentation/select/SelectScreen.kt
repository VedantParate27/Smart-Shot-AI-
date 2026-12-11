package com.smartshot.ai.presentation.select

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.smartshot.ai.data.local.entity.AnalysisSessionEntity
import com.smartshot.ai.data.local.entity.SessionInputSource
import com.smartshot.ai.data.local.entity.SessionStatus
import java.text.DateFormat
import java.util.Date

/**
 * Home / Select screen for SmartShot AI's offline Pick & Compare Review mode.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelectScreen(
    pickLimit: Int,
    latestSession: AnalysisSessionEntity?,
    errorMessage: String?,
    onSelectPhotosClick: () -> Unit,
    onOpenSessionResults: (Long) -> Unit,
    onResumeSession: (Long) -> Unit,
    onClearAllData: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showClearDialog by remember { mutableStateOf(false) }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Clear All Analysis Data?") },
            text = {
                Text(
                    "This removes all saved comparison sessions, photo scores, duplicate groups, " +
                        "and cached embeddings from the app database. Your original photos in the " +
                        "Gallery will not be touched.",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearDialog = false
                        onClearAllData()
                    },
                ) {
                    Text("Clear Data")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("SmartShot AI") },
                actions = {
                    TextButton(onClick = onOpenDiagnostics) {
                        Text("Diagnostics")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (errorMessage != null) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onDismissError) {
                            Text("Dismiss")
                        }
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(
                        text = "Offline Pick & Compare",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Find exact duplicates, rank burst shots by sharpness and exposure, " +
                            "and build a private keep-list completely on-device.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = onSelectPhotosClick,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Select Photos to Compare (Up to $pickLimit)")
                    }
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                tonalElevation = 1.dp,
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Tip: Share directly from your Gallery",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "You can also select up to $pickLimit photos in your Gallery app, " +
                            "tap Share, and choose SmartShot AI to compare them right away.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (latestSession != null) {
                RecentSessionCard(
                    session = latestSession,
                    onOpenResults = { onOpenSessionResults(latestSession.sessionId) },
                    onResume = { onResumeSession(latestSession.sessionId) },
                )

                OutlinedButton(
                    onClick = { showClearDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Clear All Analysis Data")
                }
            }
        }
    }
}

@Composable
private fun RecentSessionCard(
    session: AnalysisSessionEntity,
    onOpenResults: () -> Unit,
    onResume: () -> Unit,
) {
    val formattedDate = remember(session.createdAtMillis) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            .format(Date(session.createdAtMillis))
    }
    val sourceLabel = when (session.inputSource) {
        SessionInputSource.PICKER -> "Photo Picker"
        SessionInputSource.SHARE -> "Shared from Gallery"
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Recent / Resume Session",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "${session.imageCount} photos • $sourceLabel",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = "Status: ${session.status.name} • $formattedDate",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (session.status == SessionStatus.COMPLETED) {
                    Button(onClick = onOpenResults) {
                        Text("Open Results")
                    }
                } else {
                    Button(onClick = onResume) {
                        Text("Resume")
                    }
                    OutlinedButton(onClick = onOpenResults) {
                        Text("Open Results")
                    }
                }
            }
        }
    }
}
