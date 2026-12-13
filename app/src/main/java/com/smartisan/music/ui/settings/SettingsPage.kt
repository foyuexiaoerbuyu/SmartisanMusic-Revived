package com.smartisan.music.ui.settings

import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import com.smartisan.music.R
import com.smartisan.music.data.remote.SmartisanApi
import com.smartisan.music.data.settings.*
import com.smartisan.music.launcher.AppIconManager
import com.smartisan.music.ui.shell.PageStackTransition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun SettingsPage(
    active: Boolean,
    secondaryPage: SettingsSecondaryPage?,
    onSecondaryPageChange: (SettingsSecondaryPage?) -> Unit,
    playbackSettings: PlaybackSettings,
    artistSettings: ArtistSettings,
    navigationSettings: NavigationSettings,
    themeMode: ThemeMode,
    onClose: () -> Unit,
    onScratchEnabledChange: (Boolean) -> Unit,
    onHidePlayerAxisEnabledChange: (Boolean) -> Unit,
    onPopcornSoundEnabledChange: (Boolean) -> Unit,
    onAudioFxEnabledChange: (Boolean) -> Unit,
    onAudioFxPresetChange: (AudioFxPreset) -> Unit,
    onAudioFxCustomGainDbPointsChange: (List<Float>) -> Unit,
    onArtistSeparatorsChange: (Set<String>) -> Unit,
    onTabPinnedChange: (String, Boolean) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val dataSourceStore = remember(context) { DataSourceSettingsStore(context.applicationContext) }
    val dataSourceSettings by
        dataSourceStore.settings.collectAsState(initial = DataSourceSettings())
    val dataSourceScope = rememberCoroutineScope()
    val appIconManager = remember(context) { AppIconManager(context) }
    var appIcon by remember(appIconManager) { mutableStateOf(appIconManager.currentIcon()) }
    var editingArtistSeparators by remember { mutableStateOf(false) }
    var artistSeparatorsInitialValues by remember { mutableStateOf(emptySet<String>()) }
    val latestOnArtistSeparatorsChange by rememberUpdatedState(onArtistSeparatorsChange)

    BackHandler(enabled = active && secondaryPage != null) {
        onSecondaryPageChange(null)
    }
    BackHandler(enabled = active && secondaryPage == null) {
        onClose()
    }

    PageStackTransition(
        secondaryKey = secondaryPage,
        modifier = modifier.fillMaxSize().background(colorResource(R.color.page_background)),
        label = "settings page stack",
        primaryContent = {
            SettingsRootPage(
                active = active,
                playbackSettings = playbackSettings,
                artistSettings = artistSettings,
                navigationSettings = navigationSettings,
                themeMode = themeMode,
                appIcon = appIcon,
                dataSourceSettings = dataSourceSettings,
                onClose = onClose,
                onScratchEnabledChange = onScratchEnabledChange,
                onHidePlayerAxisEnabledChange = onHidePlayerAxisEnabledChange,
                onPopcornSoundEnabledChange = onPopcornSoundEnabledChange,
                onAudioFxClick = {
                    onSecondaryPageChange(SettingsSecondaryPage.AudioFx)
                },
                onArtistSeparatorsClick = {
                    artistSeparatorsInitialValues = artistSettings.separators
                    editingArtistSeparators = true
                },
                onNavigationClick = {
                    onSecondaryPageChange(SettingsSecondaryPage.Navigation)
                },
                onAppIconClick = {
                    onSecondaryPageChange(SettingsSecondaryPage.AppIcon)
                },
                onThemeClick = {
                    onSecondaryPageChange(SettingsSecondaryPage.Theme)
                },
                onDataSourceClick = {
                    onSecondaryPageChange(SettingsSecondaryPage.DataSource)
                },
                modifier = Modifier.fillMaxSize(),
            )
        },
        secondaryContent = { page ->
            when (page) {
                SettingsSecondaryPage.AudioFx ->
                    AudioFxSettingsPage(
                        active = active,
                        playbackSettings = playbackSettings,
                        onClose = {
                            onSecondaryPageChange(null)
                        },
                        onAudioFxEnabledChange = onAudioFxEnabledChange,
                        onAudioFxPresetChange = onAudioFxPresetChange,
                        onAudioFxCustomGainDbPointsChange = onAudioFxCustomGainDbPointsChange,
                        modifier = Modifier.fillMaxSize(),
                    )
                SettingsSecondaryPage.Navigation ->
                    NavigationSettingsPage(
                        active = active,
                        navigationSettings = navigationSettings,
                        onClose = {
                            onSecondaryPageChange(null)
                        },
                        onTabPinnedChange = onTabPinnedChange,
                        modifier = Modifier.fillMaxSize(),
                    )
                SettingsSecondaryPage.Theme ->
                    ThemeSettingsPage(
                        active = active,
                        themeMode = themeMode,
                        onClose = {
                            onSecondaryPageChange(null)
                        },
                        onThemeModeChange = onThemeModeChange,
                        modifier = Modifier.fillMaxSize(),
                    )
                SettingsSecondaryPage.DataSource ->
                    DataSourceSettingsPage(
                        active = active,
                        settings = dataSourceSettings,
                        onClose = {
                            onSecondaryPageChange(null)
                        },
                        onModeChange = { mode ->
                            dataSourceScope.launch { dataSourceStore.setMode(mode) }
                        },
                        onBaseUrlChange = { url ->
                            dataSourceScope.launch { dataSourceStore.setBaseUrl(url) }
                        },
                        onLogin = { username, password ->
                            withContext(Dispatchers.IO) {
                                runCatching {
                                    SmartisanApi(dataSourceSettings.baseUrl).login(username, password)
                                }
                            }
                        },
                        onSessionChange = { username, token ->
                            dataSourceScope.launch { dataSourceStore.setSession(username, token) }
                        },
                        onLogout = {
                            dataSourceScope.launch { dataSourceStore.clearSession() }
                        },
                        onTransfer = { item ->
                            withContext(Dispatchers.IO) {
                                runCatching {
                                    SmartisanApi(dataSourceSettings.baseUrl, dataSourceSettings.token)
                                        .transfer(item)
                                }
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                SettingsSecondaryPage.AppIcon ->
                    AppIconSettingsPage(
                        active = active,
                        selectedIcon = appIcon,
                        onClose = {
                            onSecondaryPageChange(null)
                        },
                        onIconSelected = { selectedIcon ->
                            appIconManager
                                .setIcon(selectedIcon)
                                .onSuccess { appliedIcon ->
                                    appIcon = appliedIcon
                                }
                                .onFailure { error ->
                                    Log.e(
                                        "AppIconSettings",
                                        "Failed to change launcher icon",
                                        error,
                                    )
                                    Toast.makeText(
                                            context,
                                            R.string.app_icon_change_failed,
                                            Toast.LENGTH_SHORT,
                                        )
                                        .show()
                                }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
            }
        },
    )

    if (editingArtistSeparators) {
        ArtistSeparatorsDialog(
            initialSeparators = artistSeparatorsInitialValues,
            onDismiss = { editingArtistSeparators = false },
            onConfirm = { separators ->
                editingArtistSeparators = false
                latestOnArtistSeparatorsChange(separators)
            },
        )
    }
}

internal enum class SettingsSecondaryPage {
    DataSource,
    AudioFx,
    Navigation,
    Theme,
    AppIcon,
}
