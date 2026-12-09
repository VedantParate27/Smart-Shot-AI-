package com.parthmore.smartshotai.presentation.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.parthmore.smartshotai.domain.model.PhotoItem
import com.parthmore.smartshotai.domain.model.SimilarityCluster
import com.parthmore.smartshotai.presentation.components.ClusterSummaryCard
import com.parthmore.smartshotai.presentation.components.formatBytes

/**
 * Placeholder screen for the Gallery & Scan Overview dashboard.
 *
 * TODO(Phase 1): Request storage/media runtime permissions before triggering [onStartScan].
 * TODO(Phase 2): Display live scan progress, category filters (Duplicates, Blurry, Best Shots),
 *  and navigation to [ClusterComparisonScreen] and [CleanupSummaryScreen].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanOverviewScreen(
    totalPhotosCount: Int,
    clusters: List<SimilarityCluster>,
    isScanning: Boolean,
    potentialSavingsBytes: Long,
    onStartScan: () -> Unit,
    onClusterClick: (String) -> Unit,
    onOpenCleanupSummary: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(text = "SmartShot AI") },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
        ) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Offline Library Overview",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Indexed photos: $totalPhotosCount",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = "Potential savings: ${formatBytes(potentialSavingsBytes)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = onStartScan,
                            enabled = !isScanning,
                        ) {
                            if (isScanning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Text(text = "Scan Photos")
                            }
                        }

                        OutlinedButton(onClick = onOpenCleanupSummary) {
                            Text(text = "Review Cleanup")
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Detected Clusters (${clusters.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )

            Spacer(modifier = Modifier.height(8.dp))

            if (clusters.isEmpty()) {
                Text(
                    text = "No duplicate clusters yet. Run a local scan to analyze your gallery offline.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                ) {
                    items(clusters, key = { it.clusterId }) { cluster ->
                        ClusterSummaryCard(
                            cluster = cluster,
                            onClick = onClusterClick,
                        )
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ScanOverviewScreenPreview() {
    MaterialTheme {
        ScanOverviewScreen(
            totalPhotosCount = 124,
            clusters = listOf(
                SimilarityCluster(
                    clusterId = "c1",
                    photos = listOf(
                        PhotoItem(1L, "", "IMG_01.jpg", null, 0L, 2_500_000L, 4000, 3000),
                        PhotoItem(2L, "", "IMG_02.jpg", null, 0L, 2_400_000L, 4000, 3000),
                    ),
                    recommendedPhotoId = 1L,
                    similarityConfidence = 0.95f,
                ),
            ),
            isScanning = false,
            potentialSavingsBytes = 2_400_000L,
            onStartScan = {},
            onClusterClick = {},
            onOpenCleanupSummary = {},
        )
    }
}
