package com.smartisan.music.data.remote

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.smartisan.music.playback.LocalAudioLibrary

/**
 * 后台曲目转成与本地曲库一致的 [MediaItem]，
 * 复用主曲库列表、专辑/歌手聚合、排序分组与播放队列。
 *
 * mediaId / 稳定键约定为 `song:{id}`，与断点续播、收藏、进度上报的键保持一致。
 */
fun RemoteSong.toLibraryMediaItem(): MediaItem {
    val stableKey = "song:$id"
    val extras =
        Bundle().apply {
            putString(LocalAudioLibrary.StableKeyExtraKey, stableKey)
            putString(LocalAudioLibrary.MediaIdExtraKey, stableKey)
            if (!fileFormat.isNullOrBlank()) {
                putString(LocalAudioLibrary.AudioQualityBadgeExtraKey, fileFormat)
            }
            playCount?.let { putLong(LocalAudioLibrary.PlayCountExtraKey, it.toLong()) }
        }

    val metadataBuilder =
        MediaMetadata.Builder()
            .setTitle(title)
            .setDisplayTitle(title)
            .setArtist(artist)
            .setSubtitle(artist)
            .setAlbumTitle(album)
            .setAlbumArtist(albumArtist)
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setExtras(extras)

    trackNumber?.let { metadataBuilder.setTrackNumber(it) }
    releaseYear?.let { metadataBuilder.setReleaseYear(it) }
    durationSeconds?.let { metadataBuilder.setDurationMs(it * 1000L) }
    coverUrl?.takeIf { it.isNotBlank() }?.let { metadataBuilder.setArtworkUri(Uri.parse(it)) }

    val audioUri = audioUrl?.takeIf { it.isNotBlank() }?.let(Uri::parse)
    return MediaItem.Builder()
        .setMediaId(stableKey)
        .apply { audioUri?.let { setUri(it) } }
        .setMediaMetadata(metadataBuilder.build())
        .build()
}
