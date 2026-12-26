package com.chantha.tubevault.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chantha.tubevault.R
import com.chantha.tubevault.di.AppContainer
import com.chantha.tubevault.domain.model.DownloadStatus
import com.chantha.tubevault.domain.model.PlaybackItem
import com.chantha.tubevault.ui.downloads.DownloadsScreen
import com.chantha.tubevault.ui.downloads.DownloadsViewModel
import com.chantha.tubevault.ui.home.HomeScreen
import com.chantha.tubevault.ui.home.HomeViewModel
import com.chantha.tubevault.ui.library.LibraryScreen
import com.chantha.tubevault.ui.library.LibraryViewModel
import com.chantha.tubevault.ui.player.PlayerScreen
import com.chantha.tubevault.ui.player.PlayerViewModel
import com.chantha.tubevault.ui.settings.SettingsScreen
import com.chantha.tubevault.ui.settings.SettingsViewModel
import kotlinx.coroutines.launch

enum class AppTab(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector
) {
    HOME("home", R.string.nav_home, Icons.Rounded.Link),
    DOWNLOADS("downloads", R.string.nav_downloads, Icons.Rounded.Download),
    LIBRARY("library", R.string.nav_library, Icons.Rounded.VideoLibrary),
    SETTINGS("settings", R.string.nav_settings, Icons.Rounded.Settings)
}

@Composable
fun TubeVaultRoot(
    container: AppContainer,
    incomingSharedUrl: String?,
    requestedTab: String?,
    onConsumeIncomingUrl: () -> Unit,
    onConsumeRequestedTab: () -> Unit
) {
    val context = LocalContext.current.applicationContext
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var currentTab by remember { mutableStateOf(AppTab.HOME) }
    var activePlaybackItem by remember { mutableStateOf<PlaybackItem?>(null) }

    val homeViewModel: HomeViewModel = viewModel(
        factory = HomeViewModel.Factory(context, container.downloadRepository, container.settingsDataStore)
    )
    val downloadsViewModel: DownloadsViewModel = viewModel(
        factory = DownloadsViewModel.Factory(context, container.downloadRepository)
    )
    val libraryViewModel: LibraryViewModel = viewModel(
        factory = LibraryViewModel.Factory(container.downloadRepository, container.mediaRepository)
    )
    val settingsViewModel: SettingsViewModel = viewModel(
        factory = SettingsViewModel.Factory(
            container.settingsDataStore,
            container.ytDlpEngine,
            container.mediaRepository
        )
    )
    val playerViewModel: PlayerViewModel = viewModel(
        factory = PlayerViewModel.Factory(container.mediaRepository, container.settingsDataStore)
    )

    val queueItems by downloadsViewModel.queueItems.collectAsStateWithLifecycle()
    val activeQueueCount = queueItems.count {
        it.status == DownloadStatus.QUEUED || it.status.isActive
    }

    LaunchedEffect(incomingSharedUrl) {
        if (!incomingSharedUrl.isNullOrBlank()) {
            activePlaybackItem = null
            currentTab = AppTab.HOME
            homeViewModel.handleIncomingUrl(incomingSharedUrl)
            onConsumeIncomingUrl()
        }
    }

    LaunchedEffect(requestedTab) {
        if (!requestedTab.isNullOrBlank()) {
            when (requestedTab) {
                "downloads" -> { activePlaybackItem = null; currentTab = AppTab.DOWNLOADS }
                "library" -> { activePlaybackItem = null; currentTab = AppTab.LIBRARY }
                "settings" -> { activePlaybackItem = null; currentTab = AppTab.SETTINGS }
            }
            onConsumeRequestedTab()
        }
    }

    val showMessage: (String) -> Unit = { msg ->
        scope.launch {
            snackbarHostState.showSnackbar(msg)
        }
    }

    val playback = activePlaybackItem
    if (playback != null) {
        PlayerScreen(
            item = playback,
            viewModel = playerViewModel,
            onClose = { activePlaybackItem = null }
        )
        return
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                AppTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = currentTab == tab,
                        onClick = { currentTab = tab },
                        icon = {
                            if (tab == AppTab.DOWNLOADS && activeQueueCount > 0) {
                                BadgedBox(badge = { Badge { Text(activeQueueCount.toString()) } }) {
                                    Icon(tab.icon, contentDescription = stringResource(tab.labelRes))
                                }
                            } else {
                                Icon(tab.icon, contentDescription = stringResource(tab.labelRes))
                            }
                        },
                        label = { Text(stringResource(tab.labelRes)) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (currentTab) {
                AppTab.HOME -> HomeScreen(
                    viewModel = homeViewModel,
                    onOpenPlayer = { activePlaybackItem = it },
                    onShowMessage = showMessage
                )

                AppTab.DOWNLOADS -> DownloadsScreen(
                    viewModel = downloadsViewModel
                )

                AppTab.LIBRARY -> LibraryScreen(
                    viewModel = libraryViewModel,
                    onPlayItem = { activePlaybackItem = it },
                    onShowMessage = showMessage
                )

                AppTab.SETTINGS -> SettingsScreen(
                    viewModel = settingsViewModel,
                    onShowMessage = showMessage
                )
            }
        }
    }
}
