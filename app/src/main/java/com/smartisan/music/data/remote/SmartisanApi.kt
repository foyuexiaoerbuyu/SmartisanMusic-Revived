package com.smartisan.music.data.remote

import android.util.Log
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/** 后台曲目 */
data class RemoteSong(
    val id: Long,
    val title: String,
    val artist: String?,
    val album: String?,
    val genre: String?,
    val albumArtist: String?,
    val trackNumber: Int?,
    val releaseYear: Int?,
    val durationSeconds: Int?,
    val coverUrl: String?,
    val audioUrl: String?,
    val lyric: String?,
    val fileFormat: String?,
    val playCount: Int?,
    val sourceCode: String?,
    val sourceName: String?,
    val loved: Boolean = false,
    val positionMs: Long = 0L,
)

/** 聚合搜索结果（带来源标注） */
data class RemoteSearchItem(
    val sourceCode: String,
    val sourceName: String,
    val trackId: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val durationSeconds: Int?,
    val coverUrl: String?,
    val playUrl: String?,
    val transferable: Boolean,
    val songId: Long?,
)

/** 后台模式与音源信息 */
data class RemoteConfig(
    val defaultMode: String,
    val allowModeSwitch: Boolean,
    val storageType: String,
    val sources: List<RemoteSourceInfo>,
)

data class RemoteSourceInfo(
    val code: String,
    val name: String,
    val transferable: Boolean,
)

class RemoteApiException(message: String) : IOException(message)

/**
 * 锤子音乐后台接口客户端（若依 my-smartisan 模块）
 *
 * 开放接口 /smartisan/open/ 前缀匿名可访问；
 * 登录后拿 token 才能用 /smartisan/app/ 前缀（收藏、进度、转存）。
 */
class SmartisanApi(
    private val baseUrl: String,
    private val token: String = "",
) {
    private val client =
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()

    suspend fun config(): RemoteConfig = withContext(Dispatchers.IO) {
        val data = request("/smartisan/open/config")
        RemoteConfig(
            defaultMode = data.optString("defaultMode", "online"),
            allowModeSwitch = data.optBoolean("allowModeSwitch", true),
            storageType = data.optString("storageType", "local"),
            sources =
                data.optJSONArray("sources")?.let { array ->
                    buildList {
                        for (index in 0 until array.length()) {
                            val item = array.optJSONObject(index) ?: continue
                            add(
                                RemoteSourceInfo(
                                    code = item.optString("code"),
                                    name = item.optString("name"),
                                    transferable = item.optBoolean("transferable"),
                                )
                            )
                        }
                    }
                } ?: emptyList(),
        )
    }

    /** 线上曲库列表（分页） */
    suspend fun songs(keyword: String = "", pageSize: Int = 50): List<RemoteSong> =
        withContext(Dispatchers.IO) {
            val payload = request("/smartisan/open/songs", mapOf("pageSize" to pageSize.toString(), "keyword" to keyword), list = true)
            val rows = payload.optJSONArray("rows") ?: JSONArray()
            buildList {
                for (index in 0 until rows.length()) {
                    rows.optJSONObject(index)?.let { add(it.toRemoteSong()) }
                }
            }
        }

    /** 单曲详情（含播放地址），用于线上队列恢复 */
    suspend fun song(songId: Long): RemoteSong? = withContext(Dispatchers.IO) {
        val data = runCatching { request("/smartisan/open/songs/$songId") }.getOrNull() ?: return@withContext null
        if (data.length() == 0) null else data.toRemoteSong()
    }

    /** 聚合搜索：跨音源，结果带来源 */
    suspend fun search(keyword: String, pageSize: Int = 30): List<RemoteSearchItem> =
        withContext(Dispatchers.IO) {
            val payload =
                request(
                    "/smartisan/open/search",
                    mapOf("keyword" to keyword, "page" to "1", "size" to pageSize.toString()),
                )
            val list = payload.optJSONArray("list") ?: JSONArray()
            buildList {
                for (index in 0 until list.length()) {
                    val item = list.optJSONObject(index) ?: continue
                    add(
                        RemoteSearchItem(
                            sourceCode = item.optString("sourceCode"),
                            sourceName = item.optString("sourceName"),
                            trackId = item.optString("trackId"),
                            title = item.optString("title"),
                            artist = item.optStringOrNull("artist"),
                            album = item.optStringOrNull("album"),
                            durationSeconds = item.optIntOrNull("duration"),
                            coverUrl = item.optStringOrNull("coverUrl"),
                            playUrl = item.optStringOrNull("playUrl"),
                            transferable = item.optBoolean("transferable"),
                            songId = item.optLongOrNull("songId"),
                        )
                    )
                }
            }
        }

    /** 转存到后台存储，返回入库后的曲目 */
    suspend fun transfer(item: RemoteSearchItem): RemoteSong = withContext(Dispatchers.IO) {
        val body =
            JSONObject()
                .put("sourceCode", item.sourceCode)
                .put("trackId", item.trackId)
                .put("title", item.title)
                .put("artist", item.artist)
                .put("album", item.album)
                .put("duration", item.durationSeconds ?: 0)
                .put("coverUrl", item.coverUrl)
                .put("playUrl", item.playUrl)
        val data = request("/smartisan/app/transfer", method = "POST", body = body.toString())
        RemoteSong(
            id = data.optLong("songId"),
            title = data.optString("title", item.title),
            artist = item.artist,
            album = item.album,
            genre = null,
            albumArtist = null,
            trackNumber = null,
            releaseYear = null,
            durationSeconds = item.durationSeconds,
            coverUrl = resolveBackendUrl(item.coverUrl),
            audioUrl = resolveBackendUrl(data.optStringOrNull("audioUrl")),
            lyric = null,
            fileFormat = data.optStringOrNull("fileFormat"),
            playCount = data.optIntOrNull("playCount"),
            sourceCode = data.optStringOrNull("sourceCode"),
            sourceName = data.optStringOrNull("sourceName"),
        )
    }


    /** 若依账号登录，返回 token */
    suspend fun login(username: String, password: String): String = withContext(Dispatchers.IO) {
        val body =
            JSONObject()
                .put("username", username)
                .put("password", password)
                .toString()
        val json = request("/login", method = "POST", body = body, unwrap = true)
        val token = json.optString("token").ifBlank { json.optString("access_token") }
        if (token.isBlank()) {
            throw RemoteApiException("登录失败：未返回 token")
        }
        token
    }

    /** 上报单曲播放进度（断点续播） */
    suspend fun reportProgress(
        songKey: String,
        songId: Long?,
        positionMs: Long,
        durationMs: Long,
        completed: Boolean,
    ) = withContext(Dispatchers.IO) {
        val body =
            JSONObject()
                .put("songKey", songKey)
                .put("songId", songId ?: JSONObject.NULL)
                .put("positionMs", positionMs)
                .put("durationMs", durationMs)
                .put("completed", if (completed) "1" else "0")
        runCatching { request("/smartisan/app/progress", method = "POST", body = body.toString()) }
        Unit
    }

    /** 收藏 / 取消收藏 */
    suspend fun favorite(songId: Long, loved: Boolean) = withContext(Dispatchers.IO) {
        request(
            "/smartisan/app/favorite/$songId",
            mapOf("loved" to loved.toString()),
            method = "POST",
        )
        Unit
    }

    /**
     * 归一化本站音频/封面直链：历史库里可能写死模拟器回环地址 10.0.2.2，真机不可达；
     * 这里把回环/本机占位 host 替换为当前后台地址，第三方外链原样保留。
     */
    private fun resolveBackendUrl(raw: String?): String? {
        val url = raw?.toHttpUrlOrNull() ?: return raw
        if (url.host !in LoopbackHosts) return raw
        val base = baseUrl.trim().trimEnd('/').toHttpUrlOrNull() ?: return raw
        return url.newBuilder()
            .scheme(base.scheme)
            .host(base.host)
            .port(base.port)
            .build()
            .toString()
    }

    private fun request(
        path: String,
        query: Map<String, String> = emptyMap(),
        method: String = "GET",
        body: String? = null,
        list: Boolean = false,
        unwrap: Boolean = true,
    ): JSONObject {
        val normalized = baseUrl.trim().trimEnd('/')
        val builder = (normalized + path).toHttpUrlOrNull()?.newBuilder()
            ?: throw RemoteApiException("后台地址不合法: $baseUrl")
        query.forEach { (key, value) -> builder.addQueryParameter(key, value) }
        val requestBuilder = Request.Builder().url(builder.build())
        Log.d("SmartisanApi", "GET ${builder.build()}")
        if (token.isNotBlank()) {
            requestBuilder.header("Authorization", "Bearer $token")
        }
        when (method) {
            "POST" -> requestBuilder.post((body ?: "{}").toRequestBody(JsonMediaType))
            else -> requestBuilder.get()
        }
        client.newCall(requestBuilder.build()).execute().use { response ->
            val text = response.body?.string().orEmpty()
            Log.d("SmartisanApi", "code=${response.code} body=${text.take(120)}")
            if (!response.isSuccessful) {
                throw RemoteApiException("请求失败 ${response.code}: ${text.take(200)}")
            }
            val json = runCatching { JSONObject(text) }.getOrElse { JSONObject() }
            val code = json.optInt("code", 200)
            if (code != 200) {
                throw RemoteApiException(json.optString("msg", "接口返回错误 $code"))
            }
            if (list || !unwrap) {
                return json
            }
            return json.optJSONObject("data") ?: json
        }
    }

    private fun JSONObject.toRemoteSong(): RemoteSong =
        RemoteSong(
            id = optLong("id"),
            title = optString("title"),
            artist = optStringOrNull("artist"),
            album = optStringOrNull("album"),
            genre = optStringOrNull("genre"),
            albumArtist = optStringOrNull("albumArtist"),
            trackNumber = optIntOrNull("trackNumber"),
            releaseYear = optIntOrNull("releaseYear"),
            durationSeconds = optIntOrNull("duration"),
            coverUrl = resolveBackendUrl(optStringOrNull("coverUrl")),
            audioUrl = resolveBackendUrl(optStringOrNull("audioUrl")),
            lyric = optStringOrNull("lyric"),
            fileFormat = optStringOrNull("fileFormat"),
            playCount = optIntOrNull("playCount"),
            sourceCode = optStringOrNull("sourceCode"),
            sourceName = optStringOrNull("sourceName"),
            loved = optBoolean("loved", false),
            positionMs = optLong("positionMs", 0L),
        )

    private companion object {
        val JsonMediaType = "application/json; charset=utf-8".toMediaType()
        val LoopbackHosts = setOf("10.0.2.2", "127.0.0.1", "localhost", "::1")
    }
}

private fun JSONObject.optStringOrNull(key: String): String? {
    if (!has(key) || isNull(key)) return null
    val value = optString(key)
    return value.ifBlank { null }
}

private fun JSONObject.optIntOrNull(key: String): Int? {
    if (!has(key) || isNull(key)) return null
    return optInt(key)
}

private fun JSONObject.optLongOrNull(key: String): Long? {
    if (!has(key) || isNull(key)) return null
    val value = optLong(key, 0L)
    return if (value == 0L) null else value
}