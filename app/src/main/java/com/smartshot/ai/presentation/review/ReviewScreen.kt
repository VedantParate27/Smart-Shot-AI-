package com.smartshot.ai.presentation.review

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.smartshot.ai.analysis.decode.SafeBitmapDecoder
import com.smartshot.ai.data.local.entity.GroupReviewStatus
import com.smartshot.ai.data.local.entity.PhotoGroupKind
import com.smartshot.ai.domain.GroupMemberDetail
import com.smartshot.ai.domain.PhotoGroupDetail
import com.smartshot.ai.domain.SessionReviewData

/**
 * Review & Keep-List screen highlighting Best Shots in each duplicate/burst group, letting
 * users swap keepers or mark groups reviewed without mutating gallery media directly.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(
    reviewData: SessionReviewData?,
    onSwapKeeper: (groupId: Long, newKeeperPhotoId: Long) -> Unit,
    onToggleReviewed: (groupId: Long, currentStatus: GroupReviewStatus) -> Unit,
    onBackHome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var miscExpanded by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Review & Keep List") },
                actions = {
                    TextButton(onClick = onBackHome) {
                        Text("Home")
                    }
                },
            )
        },
    ) { innerPadding ->
        if (reviewData == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Loading session results...",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(onClick = onBackHome) {
                        Text("Back to Home")
                    }
                }
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "summary") {
                ReviewSummaryCard(
                    duplicateGroupCount = reviewData.duplicateGroups.size,
                    totalReclaimableBytes = reviewData.totalReclaimableBytes,
                )
            }

            if (reviewData.duplicateGroups.isEmpty()) {
                item(key = "no-duplicates") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "No Duplicates or Bursts Found",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "All analyzed photos look distinct.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                items(
                    items = reviewData.duplicateGroups,
                    key = { it.groupId },
                ) { group ->
                    DuplicateGroupCard(
                        group = group,
                        onSwapKeeper = { photoId -> onSwapKeeper(group.groupId, photoId) },
                        onToggleReviewed = { onToggleReviewed(group.groupId, group.status) },
                    )
                }
            }

            val miscGroup = reviewData.miscGroup
            if (miscGroup != null && miscGroup.members.isNotEmpty()) {
                item(key = "misc-section") {
                    MiscPhotosCard(
                        miscGroup = miscGroup,
                        expanded = miscExpanded,
                        onToggleExpanded = { miscExpanded = !miscExpanded },
                    )
                }
            }
        }
    }
}

@Composable
private fun ReviewSummaryCard(
    duplicateGroupCount: Int,
    totalReclaimableBytes: Long,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "$duplicateGroupCount Duplicate / Burst Group(s)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Estimated space reclaimable: ${formatStorageSize(totalReclaimableBytes)}",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f),
            ) {
                Text(
                    text = "Review & Keep-List Mode: keep the highlighted Best Shots and remove " +
                        "the remaining extras in your Gallery app.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(10.dp),
                )
            }
        }
    }
}

@Composable
private fun DuplicateGroupCard(
    group: PhotoGroupDetail,
    onSwapKeeper: (Long) -> Unit,
    onToggleReviewed: () -> Unit,
) {
    val isReviewed = group.status == GroupReviewStatus.KEPT
    val kindLabel = when (group.kind) {
        PhotoGroupKind.EXACT_DUPLICATE -> "Exact Duplicate"
        PhotoGroupKind.NEAR_DUPLICATE -> "Near Duplicate"
        PhotoGroupKind.MISC -> "Miscellaneous"
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BadgeChip(
                        text = kindLabel,
                        isPrimary = group.kind == PhotoGroupKind.EXACT_DUPLICATE,
                    )
                    if (group.isCloseCall) {
                        BadgeChip(
                            text = "Close call",
                            isWarning = true,
                        )
                    }
                }
                Text(
                    text = "Save ${formatStorageSize(group.reclaimableBytes)}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = group.selectionReason,
                style = MaterialTheme.typography.bodyMedium,
            )

            Spacer(modifier = Modifier.height(10.dp))

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(
                    items = group.members,
                    key = { it.photoId },
                ) { member ->
                    GroupMemberCard(
                        member = member,
                        onSwapKeeper = { onSwapKeeper(member.photoId) },
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                if (isReviewed) {
                    FilledTonalButton(onClick = onToggleReviewed) {
                        Text("Reviewed ✓")
                    }
                } else {
                    OutlinedButton(onClick = onToggleReviewed) {
                        Text("Mark Reviewed")
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupMemberCard(
    member: GroupMemberDetail,
    onSwapKeeper: () -> Unit,
) {
    val border = if (member.isKeeper) {
        BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
    } else {
        null
    }

    Card(
        modifier = Modifier.width(176.dp),
        border = border,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            SafePhotoThumbnail(
                uriString = member.uriString,
                contentDescription = "Photo ${member.photoId}",
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(8.dp)),
            )

            Spacer(modifier = Modifier.height(6.dp))

            if (member.isKeeper) {
                BadgeChip(
                    text = if (member.userOverride) "KEEP (Your Choice)" else "KEEP (Best Shot)",
                    isPrimary = true,
                )
            } else {
                Text(
                    text = "Extra • ${formatStorageSize(member.sizeBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            val dims = if (member.width > 0 && member.height > 0) {
                "${member.width}x${member.height} • "
            } else {
                ""
            }
            Text(
                text = "${dims}${formatStorageSize(member.sizeBytes)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Sharp ${(member.sharpness * 100).toInt()}% • Exp ${(member.exposure * 100).toInt()}%",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (!member.isKeeper) {
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedButton(
                    onClick = onSwapKeeper,
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = "Keep This Instead",
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun MiscPhotosCard(
    miscGroup: PhotoGroupDetail,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Miscellaneous (Unique Photos)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${miscGroup.members.size} unmatched photo(s)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onToggleExpanded) {
                    Text(if (expanded) "Hide" else "Show")
                }
            }

            if (expanded) {
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(
                        items = miscGroup.members,
                        key = { it.photoId },
                    ) { member ->
                        Column(modifier = Modifier.width(108.dp)) {
                            SafePhotoThumbnail(
                                uriString = member.uriString,
                                contentDescription = "Unique photo ${member.photoId}",
                                modifier = Modifier
                                    .size(108.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = formatStorageSize(member.sizeBytes),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

private sealed interface ThumbnailLoadState {
    data object Loading : ThumbnailLoadState
    data class Ready(val bitmap: ImageBitmap) : ThumbnailLoadState
    data class Unavailable(val reason: String) : ThumbnailLoadState
}

@Composable
private fun SafePhotoThumbnail(
    uriString: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val decoder = remember(context) { SafeBitmapDecoder(context.contentResolver) }

    val state by produceState<ThumbnailLoadState>(
        initialValue = ThumbnailLoadState.Loading,
        key1 = uriString,
    ) {
        value = when (val result = decoder.decode(Uri.parse(uriString), maxLongSidePx = 360)) {
            is SafeBitmapDecoder.DecodeResult.Success ->
                ThumbnailLoadState.Ready(result.bitmap.asImageBitmap())

            is SafeBitmapDecoder.DecodeResult.Failure ->
                ThumbnailLoadState.Unavailable(result.reason.name)
        }
    }

    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        when (val current = state) {
            ThumbnailLoadState.Loading -> {
                Text(
                    text = "Loading...",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }

            is ThumbnailLoadState.Ready -> {
                Image(
                    bitmap = current.bitmap,
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            is ThumbnailLoadState.Unavailable -> {
                Text(
                    text = "Preview\nunavailable",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(6.dp),
                )
            }
        }
    }
}

@Composable
private fun BadgeChip(
    text: String,
    isPrimary: Boolean = false,
    isWarning: Boolean = false,
) {
    val containerColor = when {
        isPrimary -> MaterialTheme.colorScheme.primary
        isWarning -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val contentColor = when {
        isPrimary -> MaterialTheme.colorScheme.onPrimary
        isWarning -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }

    Surface(
        shape = RoundedCornerShape(50),
        color = containerColor,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

private fun formatStorageSize(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return "%.0f KB".format(kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return "%.1f MB".format(mb)
    val gb = mb / 1024.0
    return "%.2f GB".format(gb)
}
