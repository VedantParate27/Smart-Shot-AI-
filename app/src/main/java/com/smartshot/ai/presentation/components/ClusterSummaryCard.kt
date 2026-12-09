package com.parthmore.smartshotai.presentation.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.parthmore.smartshotai.domain.model.PhotoItem
import com.parthmore.smartshotai.domain.model.SimilarityCluster

/**
 * Summary card representing a [SimilarityCluster] of duplicate or visually similar photos.
 *
 * TODO(Phase 2): Display a horizontal thumbnail preview strip for photos inside the cluster.
 */
@Composable
fun ClusterSummaryCard(
    cluster: SimilarityCluster,
    onClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onClick(cluster.clusterId) },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${cluster.photos.size} similar photos",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Save ${formatBytes(cluster.potentialSavingsBytes)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = "Match confidence: ${(cluster.similarityConfidence * 100).toInt()}%",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ClusterSummaryCardPreview() {
    MaterialTheme {
        ClusterSummaryCard(
            cluster = SimilarityCluster(
                clusterId = "cluster-1",
                photos = listOf(
                    PhotoItem(1L, "", "IMG_001.jpg", null, 0L, 3_100_000L, 4000, 3000),
                    PhotoItem(2L, "", "IMG_002.jpg", null, 0L, 2_900_000L, 4000, 3000),
                ),
                recommendedPhotoId = 1L,
                similarityConfidence = 0.94f,
            ),
            onClick = {},
            modifier = Modifier.padding(12.dp),
        )
    }
}
