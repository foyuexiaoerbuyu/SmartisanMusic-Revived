package com.smartisan.music.playback

import androidx.media3.common.MediaItem
import com.smartisan.music.isExternalAudioLaunchItem

internal fun MediaItem.canResolveDirectSessionPlaybackItem(): Boolean {
    return isExternalAudioLaunchItem() || isOnlineSongPlaybackItem()
}

internal fun MediaItem.toDirectSessionPlaybackItemOrNull(): MediaItem? {
    return takeIf(MediaItem::canResolveDirectSessionPlaybackItem)
}

internal fun List<MediaItem>.resolveDirectSessionPlaybackItemsOrNull(): MutableList<MediaItem>? {
    val resolvedItems = ArrayList<MediaItem>(size)
    for (item in this) {
        resolvedItems += item.toDirectSessionPlaybackItemOrNull() ?: return null
    }
    return resolvedItems
}

/**
 * 后台曲库曲目（mediaId 约定为 `song:{id}`）在下发播放命令时已携带可播放的 uri，
 * 可直接交给播放器，无需再回 MediaStore 或后台二次解析。
 */
private fun MediaItem.isOnlineSongPlaybackItem(): Boolean {
    if (!mediaId.startsWith("song:")) return false
    val uri = localConfiguration?.uri ?: return false
    return !uri.scheme.isNullOrBlank()
}
