package com.rom2na.esma3

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val duration: Int,
    val thumb: String,
    val downloadable: Boolean = false,
    val localPath: String = "",
    val source: String = "audius",
    val webUrl: String = "",
    val video: Boolean = false,
    val addedAt: Long = 0L,
)

/// مصدر مفتوح ومرخّص: Audius (بحث + بث + تنزيل للمسموح).
object Audius {
    private const val HOST = "https://discoveryprovider.audius.co"
    private const val APP = "ROM2NA"

    private fun get(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12000
            readTimeout = 12000
            setRequestProperty("User-Agent", "ROM2NAMUSIC/1.0")
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                Logs.add("audius HTTP $code")
                ""
            } else body
        } finally {
            conn.disconnect()
        }
    }

    private fun parse(body: String): List<Track> {
        if (body.isBlank()) return emptyList()
        val arr = JSONObject(body).optJSONArray("data") ?: return emptyList()
        val out = ArrayList<Track>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id")
            if (id.isEmpty()) continue
            val user = o.optJSONObject("user")
            val art = o.optJSONObject("artwork")
            out.add(
                Track(
                    id = id,
                    title = o.optString("title").ifEmpty { "بدون عنوان" },
                    artist = user?.optString("name")?.ifEmpty { "فنان" } ?: "فنان",
                    duration = o.optInt("duration", 0),
                    thumb = art?.optString("480x480") ?: (art?.optString("150x150") ?: ""),
                    downloadable = o.optBoolean("is_downloadable", false),
                )
            )
        }
        return out
    }

    suspend fun search(query: String): List<Track> = withContext(Dispatchers.IO) {
        try {
            val body = get("$HOST/v1/tracks/search?query=${URLEncoder.encode(query, "UTF-8")}&app_name=$APP")
            val list = parse(body)
            Logs.add("audius بحث «$query» -> ${list.size}")
            list
        } catch (e: Exception) {
            Logs.add("audius بحث فشل: ${e.message}")
            emptyList()
        }
    }

    suspend fun trending(): List<Track> = withContext(Dispatchers.IO) {
        try {
            val body = get("$HOST/v1/tracks/trending?app_name=$APP&limit=20")
            val list = parse(body)
            Logs.add("audius مقترحة -> ${list.size}")
            list
        } catch (e: Exception) {
            Logs.add("audius مقترحة فشلت: ${e.message}")
            emptyList()
        }
    }

    fun streamUrl(id: String) = "$HOST/v1/tracks/$id/stream?app_name=$APP"

    /// غلاف جديد لو رابط الصورة القديم مات (Audius بيغيّر هوست الصور).
    suspend fun refreshArt(id: String): String? = withContext(Dispatchers.IO) {
        try {
            val body = get("$HOST/v1/tracks/$id?app_name=$APP")
            val o = JSONObject(body).optJSONObject("data") ?: return@withContext null
            val art = o.optJSONObject("artwork") ?: return@withContext null
            art.optString("480x480").ifEmpty { art.optString("150x150") }.ifEmpty { null }
        } catch (e: Exception) {
            null
        }
    }
}

/// تخزين محلي بسيط: مفضلة، سجل، تنزيلات (SharedPreferences + JSON).
object Store {
    private var prefs: android.content.SharedPreferences? = null

    fun init(ctx: Context) {
        if (prefs == null) prefs = ctx.applicationContext.getSharedPreferences("rom2na_music", Context.MODE_PRIVATE)
    }

    private fun read(key: String): MutableList<Track> {
        val raw = prefs?.getString(key, null) ?: return mutableListOf()
        val out = mutableListOf<Track>()
        try {
            val arr = org.json.JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    Track(
                        id = o.optString("id"),
                        title = o.optString("title"),
                        artist = o.optString("artist"),
                        duration = o.optInt("duration"),
                        thumb = o.optString("thumb"),
                        downloadable = o.optBoolean("downloadable", false),
                        localPath = o.optString("localPath"),
                        source = o.optString("source").ifEmpty { "audius" },
                        webUrl = o.optString("webUrl"),
                        video = o.optBoolean("video", false),
                        addedAt = o.optLong("addedAt", 0L),
                    )
                )
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun write(key: String, list: List<Track>) {
        val arr = org.json.JSONArray()
        list.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("title", it.title)
                    .put("artist", it.artist)
                    .put("duration", it.duration)
                    .put("thumb", it.thumb)
                    .put("downloadable", it.downloadable)
                    .put("localPath", it.localPath)
                    .put("source", it.source)
                    .put("webUrl", it.webUrl)
                    .put("video", it.video)
                    .put("addedAt", it.addedAt)
            )
        }
        prefs?.edit()?.putString(key, arr.toString())?.apply()
    }

    fun favorites(): MutableList<Track> = read("fav")
    fun recent(): MutableList<Track> = read("recent")
    fun downloads(): MutableList<Track> = read("dl")

    fun isFavorite(id: String) = favorites().any { it.id == id }

    fun toggleFavorite(t: Track) {
        val list = favorites()
        if (list.any { it.id == t.id }) list.removeAll { it.id == t.id }
        else list.add(0, t.copy(addedAt = System.currentTimeMillis()))
        write("fav", list)
    }

    fun addRecent(t: Track) {
        val list = recent()
        list.removeAll { it.id == t.id }
        list.add(0, t.copy(addedAt = System.currentTimeMillis()))
        while (list.size > 30) list.removeAt(list.size - 1)
        write("recent", list)
    }

    fun setLocalPath(id: String, path: String) {
        val keys = listOf("dl", "fav", "recent")
        keys.forEach { k ->
            val list = read(k)
            var changed = false
            list.forEachIndexed { i, t ->
                if (t.id == id) { list[i] = t.copy(localPath = path); changed = true }
            }
            if (changed) write(k, list)
        }
    }

    fun removeDownload(id: String) {
        val list = downloads()
        list.removeAll { it.id == id }
        write("dl", list)
    }

    fun rawPlaylists(): String = prefs?.getString("playlists", "[]") ?: "[]"
    fun setRawPlaylists(v: String) {
        prefs?.edit()?.putString("playlists", v)?.apply()
    }

    fun ytdlUpdatedAt(): Long = prefs?.getLong("ytdlUpdatedAt", 0L) ?: 0L
    fun setYtdlUpdatedAt(v: Long) {
        prefs?.edit()?.putLong("ytdlUpdatedAt", v)?.apply()
    }

    fun lang(): String = prefs?.getString("lang", "ar") ?: "ar"
    fun setLang(v: String) {
        prefs?.edit()?.putString("lang", v)?.apply()
    }

    fun theme(): String = prefs?.getString("theme", "system") ?: "system"
    fun setTheme(v: String) {
        prefs?.edit()?.putString("theme", v)?.apply()
    }

    fun quality(): String = prefs?.getString("quality", "best") ?: "best"
    fun setQuality(v: String) {
        prefs?.edit()?.putString("quality", v)?.apply()
    }

    fun setThumb(id: String, url: String) {
        listOf("dl", "fav", "recent").forEach { k ->
            val list = read(k)
            var changed = false
            list.forEachIndexed { i, t -> if (t.id == id && t.thumb != url) { list[i] = t.copy(thumb = url); changed = true } }
            if (changed) write(k, list)
        }
    }

    fun wifiOnly(): Boolean = prefs?.getBoolean("wifiOnly", false) ?: false
    fun setWifiOnly(v: Boolean) {
        prefs?.edit()?.putBoolean("wifiOnly", v)?.apply()
    }

    fun addDownload(t: Track) {
        val list = downloads()
        list.removeAll { it.id == t.id }
        list.add(0, t.copy(addedAt = System.currentTimeMillis()))
        write("dl", list)
    }
}
