package com.smartisan.music.data.settings

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private const val DataSourceSettingsStoreName = "data_source_settings"

private val Context.dataSourceSettingsDataStore by preferencesDataStore(
    name = DataSourceSettingsStoreName,
)

/** 曲库数据源：本地 MediaStore 或后台（锤子音乐模块） */
enum class DataSourceMode {
    Local,
    Online,
}

data class DataSourceSettings(
    val mode: DataSourceMode = DataSourceMode.Online,
    val baseUrl: String = "",
    val username: String = "",
    val token: String = "",
) {
    /** 联调默认后端：真机通过局域网 IP 访问宿主机后端（模拟器可改用 10.0.2.2） */
    val effectiveBaseUrl: String get() = baseUrl.ifBlank { "http://192.168.0.101:8081" }
    val isOnline: Boolean get() = mode == DataSourceMode.Online
    val hasToken: Boolean get() = token.isNotBlank()
}

class DataSourceSettingsStore(
    private val context: Context,
) {

    val settings: Flow<DataSourceSettings> = context.dataSourceSettingsDataStore.data
        .map { preferences ->
            DataSourceSettings(
                mode =
                    preferences[ModeKey]?.let { value ->
                        runCatching { DataSourceMode.valueOf(value) }.getOrNull()
                    } ?: DataSourceMode.Online,
                baseUrl = preferences[BaseUrlKey].orEmpty(),
                username = preferences[UsernameKey].orEmpty(),
                token = preferences[TokenKey].orEmpty(),
            )
        }
        .distinctUntilChanged()

    suspend fun setMode(mode: DataSourceMode) {
        context.dataSourceSettingsDataStore.edit { it[ModeKey] = mode.name }
    }

    suspend fun setBaseUrl(baseUrl: String) {
        context.dataSourceSettingsDataStore.edit { it[BaseUrlKey] = baseUrl.trim() }
    }

    suspend fun setSession(username: String, token: String) {
        context.dataSourceSettingsDataStore.edit {
            it[UsernameKey] = username
            it[TokenKey] = token
        }
    }

    suspend fun clearSession() {
        context.dataSourceSettingsDataStore.edit {
            it.remove(TokenKey)
        }
    }
}

private val ModeKey = stringPreferencesKey("mode")
private val BaseUrlKey = stringPreferencesKey("base_url")
private val UsernameKey = stringPreferencesKey("username")
private val TokenKey = stringPreferencesKey("token")