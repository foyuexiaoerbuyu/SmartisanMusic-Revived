package com.smartisan.music.playback

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject

private const val SongProgressStoreName = "song_progress"

private val Context.songProgressDataStore by preferencesDataStore(name = SongProgressStoreName)

/** 单曲进度：记录每首歌上次听到的位置，用于断点续播。 */
internal data class SongProgressEntry(
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
)

internal class SongProgressStore(private val context: Context) {

    val progress: Flow<Map<String, SongProgressEntry>> =
        context.songProgressDataStore.data.map { preferences ->
            preferences[ProgressKey].decodeProgressEntries()
        }

    suspend fun snapshot(): Map<String, SongProgressEntry> = progress.first()

    /** 取某首歌可续播的位置；太靠前或快放完的不续播。 */
    suspend fun resumePositionOf(key: String): Long {
        val entry = snapshot()[key] ?: return 0L
        return entry.resumePositionMs()
    }

    suspend fun record(key: String, positionMs: Long, durationMs: Long) {
        if (key.isBlank()) return
        val entry =
            SongProgressEntry(
                positionMs = positionMs.coerceAtLeast(0L),
                durationMs = durationMs.coerceAtLeast(0L),
                updatedAt = System.currentTimeMillis(),
            )
        context.songProgressDataStore.edit { preferences ->
            val map =
                preferences[ProgressKey]
                    .decodeProgressEntries()
                    .toMutableMap()
            if (entry.isFinished()) {
                map.remove(key)
            } else if (entry.isWorthRemembering()) {
                map[key] = entry
            } else {
                return@edit
            }
            preferences[ProgressKey] = map.trimmed().encodeProgressEntries()
        }
    }

    suspend fun clear(key: String) {
        context.songProgressDataStore.edit { preferences ->
            val map =
                preferences[ProgressKey]
                    .decodeProgressEntries()
                    .toMutableMap()
            if (map.remove(key) != null) {
                preferences[ProgressKey] = map.encodeProgressEntries()
            }
        }
    }
}

private fun SongProgressEntry.resumePositionMs(): Long {
    if (positionMs < SongProgressMinResumeMs) return 0L
    if (durationMs > 0L && positionMs >= durationMs - SongProgressFinishedThresholdMs) return 0L
    return positionMs
}

private fun SongProgressEntry.isWorthRemembering(): Boolean =
    positionMs >= SongProgressMinResumeMs &&
        (durationMs <= 0L || positionMs < durationMs - SongProgressFinishedThresholdMs)

private fun SongProgressEntry.isFinished(): Boolean =
    durationMs > 0L && positionMs >= durationMs - SongProgressFinishedThresholdMs

private fun String?.decodeProgressEntries(): Map<String, SongProgressEntry> {
    val raw = this?.trim().orEmpty()
    if (raw.isEmpty()) return emptyMap()
    val root = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyMap()
    return buildMap {
        root.keys().forEach { key ->
            val entry = root.optJSONObject(key) ?: return@forEach
            put(
                key,
                SongProgressEntry(
                    positionMs = entry.optLong("positionMs", 0L),
                    durationMs = entry.optLong("durationMs", 0L),
                    updatedAt = entry.optLong("updatedAt", 0L),
                ),
            )
        }
    }
}

private fun Map<String, SongProgressEntry>.encodeProgressEntries(): String {
    val root = JSONObject()
    forEach { (key, entry) ->
        root.put(
            key,
            JSONObject()
                .put("positionMs", entry.positionMs)
                .put("durationMs", entry.durationMs)
                .put("updatedAt", entry.updatedAt),
        )
    }
    return root.toString()
}

private fun Map<String, SongProgressEntry>.trimmed(): Map<String, SongProgressEntry> {
    if (size <= SongProgressMaxEntries) return this
    return entries
        .sortedByDescending { (_, entry) -> entry.updatedAt }
        .take(SongProgressMaxEntries)
        .associate { (key, entry) -> key to entry }
}

private val ProgressKey = stringPreferencesKey("entries")

private const val SongProgressMaxEntries = 400
private const val SongProgressMinResumeMs = 5_000L
private const val SongProgressFinishedThresholdMs = 15_000L