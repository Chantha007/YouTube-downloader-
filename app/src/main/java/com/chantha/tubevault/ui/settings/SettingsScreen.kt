package com.chantha.tubevault.ui.settings

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalContext
import com.chantha.tubevault.BuildConfig
import com.chantha.tubevault.domain.model.AudioFormat
import com.chantha.tubevault.domain.model.ThemeMode
import com.chantha.tubevault.domain.model.VideoContainer
import com.chantha.tubevault.domain.model.VideoQualityPreset
import com.chantha.tubevault.domain.model.YtDlpChannel
import com.chantha.tubevault.service.WebServerService
import com.chantha.tubevault.ui.components.WebAccessCard
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onShowMessage: (String) -> Unit
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val isUpdating by viewModel.isUpdatingEngine.collectAsStateWithLifecycle()
    val serverState by WebServerService.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.messages.collect { onShowMessage(it) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(modifier = Modifier.padding(top = 8.dp)) {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Customize downloads, player behavior, and engine updates",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Browser / Wi-Fi Web Access
        item {
            WebAccessCard(
                settings = settings,
                serverState = serverState,
                onToggleServer = { enabled ->
                    if (enabled) {
                        WebServerService.start(context, settings.webAccessPort)
                    } else {
                        WebServerService.stop(context)
                    }
                },
                onSelectPort = { port ->
                    viewModel.setWebAccessPort(port)
                    if (serverState.isRunning) {
                        WebServerService.start(context, port)
                    }
                },
                onToggleRequirePin = viewModel::setWebAccessRequirePin,
                onRegeneratePin = viewModel::regenerateWebAccessPin,
                onShowMessage = onShowMessage
            )
        }

        // Download Defaults
        item {
            SettingsCard(title = "Download Preferences") {
                Text("Default Video Quality", style = MaterialTheme.typography.labelLarge)
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VideoQualityPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = settings.defaultQuality == preset,
                            onClick = { viewModel.setDefaultQuality(preset) },
                            label = { Text(preset.label) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text("Default Video Container", style = MaterialTheme.typography.labelLarge)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VideoContainer.entries.forEach { container ->
                        FilterChip(
                            selected = settings.defaultVideoContainer == container,
                            onClick = { viewModel.setDefaultVideoContainer(container) },
                            label = { Text(container.label) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text("Default Audio Format", style = MaterialTheme.typography.labelLarge)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AudioFormat.entries.forEach { fmt ->
                        FilterChip(
                            selected = settings.defaultAudioFormat == fmt,
                            onClick = { viewModel.setDefaultAudioFormat(fmt) },
                            label = { Text(fmt.label) }
                        )
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                SettingsToggle("Wi-Fi only downloads", "Pause queued transfers on cellular", settings.wifiOnly, viewModel::setWifiOnly)
                SettingsToggle("Embed thumbnail", "Save cover art inside media file", settings.embedThumbnail, viewModel::setEmbedThumbnail)
                SettingsToggle("Embed metadata", "Include title, creator, and date tags", settings.embedMetadata, viewModel::setEmbedMetadata)
                SettingsToggle("Embed subtitles", "Bundle available captions into video", settings.embedSubtitles, viewModel::setEmbedSubtitles)
                SettingsToggle("Aria2c acceleration", "Multi-connection downloads for speed", settings.useAria2c, viewModel::setUseAria2c)

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Max concurrent downloads: ${settings.maxConcurrentDownloads}",
                    style = MaterialTheme.typography.labelLarge
                )
                Slider(
                    value = settings.maxConcurrentDownloads.toFloat(),
                    onValueChange = { viewModel.setMaxConcurrentDownloads(it.roundToInt()) },
                    valueRange = 1f..3f,
                    steps = 1
                )
            }
        }

        // Player Preferences
        item {
            SettingsCard(title = "Playback") {
                SettingsToggle(
                    "Remember position",
                    "Resume downloaded videos where you stopped",
                    settings.rememberPlaybackPosition,
                    viewModel::setRememberPlaybackPosition
                )
                SettingsToggle(
                    "Auto-play next",
                    "Automatically start playback on open",
                    settings.autoPlayNext,
                    viewModel::setAutoPlayNext
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Default speed: ${String.format(java.util.Locale.US, "%.2fx", settings.defaultPlaybackSpeed)}",
                    style = MaterialTheme.typography.labelLarge
                )
                Slider(
                    value = settings.defaultPlaybackSpeed,
                    onValueChange = { viewModel.setDefaultPlaybackSpeed((it * 4f).roundToInt() / 4f) },
                    valueRange = 0.5f..2.0f,
                    steps = 5
                )
            }
        }

        // Appearance
        item {
            SettingsCard(title = "Appearance") {
                Text("Theme", style = MaterialTheme.typography.labelLarge)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { viewModel.setThemeMode(mode) },
                            label = { Text(mode.label) }
                        )
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Spacer(modifier = Modifier.height(6.dp))
                    SettingsToggle(
                        "Material You dynamic color",
                        "Match system wallpaper palette",
                        settings.dynamicColor,
                        viewModel::setDynamicColor
                    )
                }
            }
        }

        // Engine & Storage
        item {
            SettingsCard(title = "Engine & Storage") {
                Text(
                    text = "yt-dlp version: ${settings.ytDlpVersion}",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    YtDlpChannel.entries.forEach { channel ->
                        FilterChip(
                            selected = settings.ytDlpChannel == channel,
                            onClick = { viewModel.setYtDlpChannel(channel) },
                            label = { Text(channel.label) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = viewModel::updateYtDlp,
                        enabled = !isUpdating,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        if (isUpdating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Updating…")
                        } else {
                            Icon(Icons.Rounded.SystemUpdate, null, Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Update yt-dlp")
                        }
                    }
                    OutlinedButton(
                        onClick = viewModel::clearCache,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.CleaningServices, null, Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Clear Cache")
                    }
                }
            }
        }

        // About & Licenses
        item {
            SettingsCard(title = "About") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "TubeVault v${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Powered by yt-dlp, youtubedl-android, FFmpeg, AndroidX Media3 ExoPlayer & Jetpack Compose.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun SettingsToggle(
    title: String,
    subtitle: String,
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
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
