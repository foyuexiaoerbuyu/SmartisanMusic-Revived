package com.smartisan.music.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.MediaItem
import com.smartisan.music.data.remote.SmartisanApi
import com.smartisan.music.data.remote.toLibraryMediaItem
import com.smartisan.music.data.settings.DataSourceSettings
import com.smartisan.music.data.settings.DataSourceSettingsStore
import com.smartisan.music.playback.LocalPlaybackBrowser
import com.smartisan.music.playback.LocalPlaybackLibraryChildrenVersion
import com.smartisan.music.playback.await
import com.smartisan.music.ui.components.hasAudioPermission

@Composable
internal fun rememberLibraryMediaState(libraryRefreshVersion: Int = 0): LibraryMediaState {
    val context = LocalContext.current
    val browser = LocalPlaybackBrowser.current
    val libraryChildrenVersion = LocalPlaybackLibraryChildrenVersion.current
    val hasPermission = hasAudioPermission(context)
    val dataSourceStore = remember(context) { DataSourceSettingsStore(context.applicationContext) }
    val dataSourceSettings by dataSourceStore.settings.collectAsState(initial = DataSourceSettings())
    var state by remember(browser, dataSourceSettings.mode) { mutableStateOf(LibraryMediaState()) }

    LaunchedEffect(
        browser,
        hasPermission,
        libraryRefreshVersion,
        libraryChildrenVersion,
        dataSourceSettings.mode,
        dataSourceSettings.effectiveBaseUrl,
        dataSourceSettings.token,
    ) {
        // 线上模式：曲目直接来自后台曲库，映射成与本地一致的 MediaItem 进入主曲库。
        if (dataSourceSettings.isOnline) {
            runCatching {
                SmartisanApi(dataSourceSettings.effectiveBaseUrl, dataSourceSettings.token)
                    .songs(pageSize = 200)
            }.onSuccess { songs ->
                state = LibraryMediaState(items = songs.map { it.toLibraryMediaItem() }, loaded = true)
            }.onFailure {
                state = LibraryMediaState(loaded = true)
            }
            return@LaunchedEffect
        }

        // 本地模式：读取设备 MediaStore。
        val playbackBrowser =
            browser
                ?: run {
                    state = LibraryMediaState(loaded = true)
                    return@LaunchedEffect
                }
        if (!hasPermission) {
            state = LibraryMediaState(loaded = true)
            return@LaunchedEffect
        }
        val rootItem =
            playbackBrowser.getLibraryRoot(null).await(context).value
                ?: run {
                    state = LibraryMediaState(loaded = true)
                    return@LaunchedEffect
                }
        state =
            LibraryMediaState(
                items =
                    playbackBrowser
                        .getChildren(rootItem.mediaId, 0, Int.MAX_VALUE, null)
                        .await(context)
                        .value
                        ?.toList()
                        .orEmpty(),
                loaded = true,
            )
    }

    return state
}

internal data class LibraryMediaState(
    val items: List<MediaItem> = emptyList(),
    val loaded: Boolean = false,
)
