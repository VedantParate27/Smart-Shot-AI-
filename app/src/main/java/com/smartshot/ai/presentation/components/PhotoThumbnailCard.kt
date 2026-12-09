package com.parthmore.smartshotai.presentation.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.parthmore.smartshotai.domain.model.PhotoItem
import com.parthmore.smartshotai.domain.model.QualityScore

/**
 * Reusable thumbnail card displaying a [PhotoItem], selection toggle, and optional quality badge.
 *
 * TODO(Phase 1): Render real on-device thumbnails from `photo.contentUri` using Coil or
 *  `ContentResolver.loadThumbnail` (API 29+).
 * TODO(Phase 3): Color-code blur/sharpness indicators based on [QualityScore].
 */
@Composable
fun PhotoThumbnailCard(
    photo: PhotoItem,
    isSelected: Boolean,
    onToggleSelect: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val border = if (isSelected) {
        BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
    } else {
        null
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onToggleSelect(photo.id) },
        shape = RoundedCornerShape(12.dp),
        border = border,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer),
            ) {
                // TODO(Phase 1): Replace placeholder text with actual image thumbnail renderer.
                Text(
                    text = "${photo.width}x${photo.height}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.align(Alignment.Center),
                )

                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onToggleSelect(photo.id) },
                    modifier = Modifier.align(Alignment.TopEnd),
                )

                val quality = photo.qualityScore
                if (quality != null && (quality.isBestShotCandidate || quality.isBlurry)) {
                    StatusBadge(
                        label = if (quality.isBestShotCandidate) "Best Shot" else "Blurry",
                        isHighlight = quality.isBestShotCandidate,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = photo.displayName,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }

            Text(
                text = formatBytes(photo.sizeBytes),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StatusBadge(
    label: String,
    isHighlight: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = if (isHighlight) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.errorContainer
        },
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (isHighlight) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onErrorContainer
            },
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

internal fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return "%.1f KB".format(kb)
    val mb = kb / 1024.0
    return "%.2f MB".format(mb)
}

@Preview(showBackground = true)
@Composable
private fun PhotoThumbnailCardPreview() {
    MaterialTheme {
        PhotoThumbnailCard(
            photo = PhotoItem(
                id = 1L,
                contentUri = "content://media/external/images/media/1",
                displayName = "IMG_20261206_120000.jpg",
                dateTakenMillis = 0L,
                sizeBytes = 2_450_000L,
                width = 4032,
                height = 3024,
                qualityScore = QualityScore(
                    overallScore = 0.92f,
                    sharpnessScore = 0.90f,
                    isBestShotCandidate = true,
                ),
            ),
            isSelected = true,
            onToggleSelect = {},
            modifier = Modifier.padding(8.dp),
        )
    }
}
