package com.chantha.tubevault.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.chantha.tubevault.domain.model.AppSettings
import com.chantha.tubevault.domain.model.AudioFormat
import com.chantha.tubevault.domain.model.DownloadRequestConfig
import com.chantha.tubevault.domain.model.FormatOption
import com.chantha.tubevault.domain.model.MediaKind
import com.chantha.tubevault.domain.model.VideoContainer
import com.chantha.tubevault.domain.model.VideoMetadata
import com.chantha.tubevault.domain.util.FormatSelector
import com.chantha.tubevault.domain.util.FormatUtils

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FormatPickerSheet(
    metadata: VideoMetadata,
    settings: AppSettings,
    onDismiss: () -> Unit,
    onConfirmDownload: (DownloadRequestConfig) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var mediaKind by remember { mutableStateOf(MediaKind.VIDEO) }
    var videoContainer by remember { mutableStateOf(settings.defaultVideoContainer) }
    var audioFormat by remember { mutableStateOf(settings.defaultAudioFormat) }
    var embedThumbnail by remember { mutableStateOf(settings.embedThumbnail) }
    var embedMetadata by remember { mutableStateOf(settings.embedMetadata) }
    var embedSubtitles by remember { mutableStateOf(settings.embedSubtitles) }
    var showRawStreams by remember { mutableStateOf(false) }

    val videoPresets = remember(metadata.formats, videoContainer) {
        FormatSelector.buildVideoPresets(metadata.formats, videoContainer)
    }

    var selectedVideoOption by remember(videoPresets) {
        mutableStateOf(
            videoPresets.firstOrNull { it.height == settings.defaultQuality.maxHeight }
                ?: videoPresets.firstOrNull()
        )
    }

    val rawStreams = remember(metadata.formats, mediaKind) {
        metadata.formats
            .filter { if (mediaKind == MediaKind.AUDIO) it.isAudioOnly else !it.isAudioOnly }
            .sortedByDescending {
                if (mediaKind == MediaKind.AUDIO) it.audioBitrateKbps ?: 0 else it.height ?: 0
            }
            .take(16)
    }
    var selectedRawStream by remember(mediaKind) { mutableStateOf<FormatOption?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = "Download Options",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = metadata.title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Video vs Audio segmented control
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = mediaKind == MediaKind.VIDEO,
                    onClick = { mediaKind = MediaKind.VIDEO },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    icon = { Icon(Icons.Rounded.Videocam, null, Modifier.size(18.dp)) }
                ) {
                    Text("Video")
                }
                SegmentedButton(
                    selected = mediaKind == MediaKind.AUDIO,
                    onClick = { mediaKind = MediaKind.AUDIO },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    icon = { Icon(Icons.Rounded.Audiotrack, null, Modifier.size(18.dp)) }
                ) {
                    Text("Audio Only")
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            if (mediaKind == MediaKind.VIDEO) {
                Text(
                    text = "Container",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VideoContainer.entries.forEach { container ->
                        FilterChip(
                            selected = videoContainer == container,
                            onClick = {
                                videoContainer = container
                                selectedRawStream = null
                            },
                            label = { Text(container.label) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Quality",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    videoPresets.forEach { preset ->
                        val isSelected = selectedRawStream == null && selectedVideoOption?.label == preset.label
                        FormatChipCard(
                            title = preset.label,
                            subtitle = preset.fileSizeBytes?.let { FormatUtils.formatFileSize(it) } ?: "Auto size",
                            selected = isSelected,
                            onClick = {
                                selectedVideoOption = preset
                                selectedRawStream = null
                            }
                        )
                    }
                }
            } else {
                Text(
                    text = "Audio Format",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AudioFormat.entries.forEach { fmt ->
                        FormatChipCard(
                            title = fmt.label,
                            subtitle = when (fmt) {
                                AudioFormat.MP3 -> "Universal"
                                AudioFormat.M4A -> "High quality"
                                AudioFormat.OPUS -> "Compact"
                            },
                            selected = selectedRawStream == null && audioFormat == fmt,
                            onClick = {
                                audioFormat = fmt
                                selectedRawStream = null
                            }
                        )
                    }
                }
            }

            if (rawStreams.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                TextButton(
                    onClick = { showRawStreams = !showRawStreams },
                    modifier = Modifier.align(Alignment.Start)
                ) {
                    Text(if (showRawStreams) "Hide exact streams" else "Show exact streams (${rawStreams.size})")
                    Icon(
                        imageVector = if (showRawStreams) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null
                    )
                }

                AnimatedVisibility(visible = showRawStreams) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        rawStreams.forEach { stream ->
                            val selected = selectedRawStream?.formatId == stream.formatId
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedRawStream = stream }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stream.label,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        val details = listOfNotNull(
                                            "ID ${stream.formatId}",
                                            stream.vcodec?.substringBefore('.'),
                                            stream.acodec?.substringBefore('.')
                                        ).joinToString(" · ")
                                        Text(
                                            text = details,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = FormatUtils.formatFileSize(stream.fileSizeBytes),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (selected) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Icon(
                                            Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(8.dp))

            OptionToggleRow(
                icon = Icons.Rounded.Image,
                title = "Embed thumbnail",
                checked = embedThumbnail,
                onCheckedChange = { embedThumbnail = it }
            )
            OptionToggleRow(
                icon = Icons.Rounded.Info,
                title = "Embed title & creator metadata",
                checked = embedMetadata,
                onCheckedChange = { embedMetadata = it }
            )
            if (mediaKind == MediaKind.VIDEO) {
                OptionToggleRow(
                    icon = Icons.Rounded.ClosedCaption,
                    title = "Embed subtitles (if available)",
                    checked = embedSubtitles,
                    onCheckedChange = { embedSubtitles = it }
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = {
                    val chosen = selectedRawStream
                    val config = when {
                        chosen != null -> DownloadRequestConfig(
                            formatSelector = FormatSelector.buildExplicitFormatSelector(chosen),
                            formatLabel = chosen.label,
                            mediaKind = if (chosen.isAudioOnly) MediaKind.AUDIO else MediaKind.VIDEO,
                            containerExt = if (mediaKind == MediaKind.AUDIO) audioFormat.ext else videoContainer.ext,
                            embedThumbnail = embedThumbnail,
                            embedMetadata = embedMetadata,
                            embedSubtitles = embedSubtitles && mediaKind == MediaKind.VIDEO
                        )

                        mediaKind == MediaKind.AUDIO -> DownloadRequestConfig(
                            formatSelector = FormatSelector.buildAudioSelector(audioFormat),
                            formatLabel = "${audioFormat.label} Audio",
                            mediaKind = MediaKind.AUDIO,
                            containerExt = audioFormat.ext,
                            embedThumbnail = embedThumbnail,
                            embedMetadata = embedMetadata,
                            embedSubtitles = false
                        )

                        else -> {
                            val preset = selectedVideoOption ?: videoPresets.first()
                            DownloadRequestConfig(
                                formatSelector = preset.formatId,
                                formatLabel = "${preset.label} · ${videoContainer.label}",
                                mediaKind = MediaKind.VIDEO,
                                containerExt = videoContainer.ext,
                                embedThumbnail = embedThumbnail,
                                embedMetadata = embedMetadata,
                                embedSubtitles = embedSubtitles
                            )
                        }
                    }
                    onConfirmDownload(config)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Start Download", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun FormatChipCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun OptionToggleRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
