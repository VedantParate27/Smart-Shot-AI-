package com.parthmore.smartshotai.presentation.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.parthmore.smartshotai.presentation.components.formatBytes

/**
 * Placeholder screen summarizing staged deletions and total reclaimed storage.
 *
 * TODO(Phase 5): Integrate Android 11+ scoped-storage confirmation (`IntentSender` launcher)
 *  and show post-cleanup undo / trash status.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CleanupSummaryScreen(
    selectedCount: Int,
    estimatedReclaimBytes: Long,
    totalReclaimedBytes: Long,
    onConfirmCleanup: () -> Unit,
    onClearSelection: () -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(text = "Cleanup Summary") },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Ready to Clean",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Selected photos: $selectedCount",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = "Estimated space to free: ${formatBytes(estimatedReclaimBytes)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Total reclaimed this session: ${formatBytes(totalReclaimedBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onConfirmCleanup,
                    enabled = selectedCount > 0,
                ) {
                    Text(text = "Move to Trash")
                }
                OutlinedButton(
                    onClick = onClearSelection,
                    enabled = selectedCount > 0,
                ) {
                    Text(text = "Clear Selection")
                }
                OutlinedButton(onClick = onNavigateBack) {
                    Text(text = "Back")
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun CleanupSummaryScreenPreview() {
    MaterialTheme {
        CleanupSummaryScreen(
            selectedCount = 5,
            estimatedReclaimBytes = 14_200_000L,
            totalReclaimedBytes = 0L,
            onConfirmCleanup = {},
            onClearSelection = {},
            onNavigateBack = {},
        )
    }
}
