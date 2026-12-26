package com.chantha.tubevault.ui.downloads

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chantha.tubevault.domain.model.DownloadItem
import com.chantha.tubevault.domain.model.DownloadStatus
import com.chantha.tubevault.domain.model.MediaKind
import com.chantha.tubevault.domain.util.FormatUtils
import com.chantha.tubevault.ui.components.EmptyStateView
import com.chantha.tubevault.ui.components.MediaThumbnail
import com.chantha.tubevault.ui.components.StatusBadge

@Composable
fun DownloadsScreen(
    viewModel: DownloadsViewModel
) {
    val items by viewModel.queueItems.collectAsStateWithLifecycle()
    val hasQueued = items.any { it.status == DownloadStatus.QUEUED }
    val hasInactive = items.any { it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELLED }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Download Queue",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = if (items.isEmpty()) "All clear" else "${items.size} task(s)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row {
                    if (hasQueued) {
                        IconButton(onClick = viewModel::resumeQueue) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Start queued downloads")
                        }
                    }
                    if (hasInactive) {
                        TextButton(onClick = viewModel::clearInactive) {
                            Text("Clear failed")
                        }
                    }
                }
            }
        }

        if (items.isEmpty()) {
            item {
                EmptyStateView(
                    icon = Icons.Rounded.DownloadDone,
                    title = "No active downloads",
                    subtitle = "Fetch a video or audio link from the Fetch tab to start downloading to your device."
                )
            }
        } else {
            items(items, key = { it.id }) { item ->
                QueueItemCard(
                    item = item,
                    onCancel = { viewModel.cancel(item) },
                    onRetry = { viewModel.retry(item) },
                    onRemove = { viewModel.remove(item) }
                )
            }
        }
    }
}

@Composable
private fun QueueItemCard(
    item: DownloadItem,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit
) {
    val (badgeLabel, badgeContainer, badgeContent) = when (item.status) {
        DownloadStatus.QUEUED -> Triple(
            "Queued",
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
        DownloadStatus.PREPARING -> Triple(
            "Preparing",
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer
        )
        DownloadStatus.DOWNLOADING -> Triple(
            "${item.progressPercent.toInt()}%",
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer
        )
        DownloadStatus.MERGING -> Triple(
            "Saving…",
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer
        )
        DownloadStatus.FAILED -> Triple(
            "Failed",
            MaterialTheme.colorScheme.error.copy(alpha = 0.18f),
            MaterialTheme.colorScheme.error
        )
        DownloadStatus.CANCELLED -> Triple(
            "Cancelled",
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
        DownloadStatus.COMPLETED -> Triple(
            "Done",
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer
        )
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MediaThumbnail(
                    thumbnailUrl = item.thumbnailUrl,
                    contentDescription = item.title,
                    isAudioOnly = item.mediaKind == MediaKind.AUDIO,
                    modifier = Modifier
                        .width(92.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatusBadge(
                            label = badgeLabel,
                            containerColor = badgeContainer,
                            contentColor = badgeContent
                        )
                        Text(
                            text = item.formatLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                when (item.status) {
                    DownloadStatus.QUEUED,
                    DownloadStatus.PREPARING,
                    DownloadStatus.DOWNLOADING,
                    DownloadStatus.MERGING -> IconButton(onClick = onCancel) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cancel download")
                    }

                    DownloadStatus.FAILED,
                    DownloadStatus.CANCELLED -> Row {
                        IconButton(onClick = onRetry) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Retry download")
                        }
                        IconButton(onClick = onRemove) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "Remove",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    DownloadStatus.COMPLETED -> Unit
                }
            }

            if (item.status.isActive) {
                Spacer(modifier = Modifier.height(10.dp))
                if (item.status == DownloadStatus.PREPARING || item.status == DownloadStatus.MERGING) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50)),
                        strokeCap = StrokeCap.Round
                    )
                } else {
                    LinearProgressIndicator(
                        progress = { (item.progressPercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50)),
                        strokeCap = StrokeCap.Round
                    )
                }
                val details = listOfNotNull(
                    item.speedLabel?.takeIf { it.isNotBlank() },
                    FormatUtils.formatEta(item.etaSeconds).takeIf { it.isNotBlank() }
                ).joinToString(" · ")
                if (details.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = details,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (!item.errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = item.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
