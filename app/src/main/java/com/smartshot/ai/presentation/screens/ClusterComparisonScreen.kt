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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.parthmore.smartshotai.domain.model.PhotoItem
import com.parthmore.smartshotai.domain.model.QualityScore
import com.parthmore.smartshotai.domain.model.SimilarityCluster
import com.parthmore.smartshotai.presentation.components.PhotoThumbnailCard
import com.parthmore.smartshotai.presentation.components.formatBytes

/**
 * Placeholder screen for side-by-side comparison of photos inside a [SimilarityCluster].
 *
 * TODO(Phase 3): Highlight OpenCV sharpness & ML Kit face quality breakdowns per photo.
 * TODO(Phase 4): Support pinch-to-zoom comparison and one-tap "Keep Best Shot Only" selection.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClusterComparisonScreen(
    cluster: SimilarityCluster?,
    selectedPhotoIds: Set<Long>,
    onTogglePhotoSelection: (Long) -> Unit,
    onSelectRecommendedForCleanup: () -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(text = "Cluster Comparison") },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
        ) {
            if (cluster == null) {
                Text(
                    text = "No cluster selected.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(onClick = onNavigateBack) {
                    Text(text = "Back")
                }
                return@Column
            }

            Text(
                text = "Potential savings: ${formatBytes(cluster.potentialSavingsBytes)}",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(onClick = onSelectRecommendedForCleanup) {
                    Text(text = "Auto-Select Duplicates")
                }
                OutlinedButton(onClick = onNavigateBack) {
                    Text(text = "Back")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(cluster.photos, key = { it.id }) { photo ->
                    PhotoThumbnailCard(
                        photo = photo,
                        isSelected = photo.id in selectedPhotoIds,
                        onToggleSelect = onTogglePhotoSelection,
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ClusterComparisonScreenPreview() {
    MaterialTheme {
        ClusterComparisonScreen(
            cluster = SimilarityCluster(
                clusterId = "c1",
                photos = listOf(
                    PhotoItem(
                        id = 1L,
                        contentUri = "",
                        displayName = "IMG_01.jpg",
                        dateTakenMillis = 0L,
                        sizeBytes = 3_000_000L,
                        width = 4000,
                        height = 3000,
                        qualityScore = QualityScore(0.9f, 0.9f, isBestShotCandidate = true),
                    ),
                    PhotoItem(
                        id = 2L,
                        contentUri = "",
                        displayName = "IMG_02.jpg",
                        dateTakenMillis = 0L,
                        sizeBytes = 2_800_000L,
                        width = 4000,
                        height = 3000,
                        qualityScore = QualityScore(0.4f, 0.3f, isBlurry = true),
                    ),
                ),
                recommendedPhotoId = 1L,
                similarityConfidence = 0.92f,
            ),
            selectedPhotoIds = setOf(2L),
            onTogglePhotoSelection = {},
            onSelectRecommendedForCleanup = {},
            onNavigateBack = {},
        )
    }
}
