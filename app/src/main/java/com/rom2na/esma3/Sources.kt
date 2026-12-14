package com.rom2na.esma3

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/// أدوات شبكة مشتركة.
object Net {
    fun get(url: String, headers: Map<String, String> = emptyMap(), timeout: Int = 15000): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = timeout
            readTimeout = timeout
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android) ROM2NAMUSIC/1.0")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) Logs.add("HTTP $code ${url.take(60)}")
            body
        } finally {
            conn.disconnect()
        }
    }

    fun postJson(url: String, body: String, headers: Map<String, String> = emptyMap()): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 20000
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android) ROM2NAMUSIC/1.0")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            conn.outputStream.use { it.write(body.toByteArray()) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            stream?.bufferedReader()?.use { it.readText() } ?: ""
        } finally {
            conn.disconnect()
        }
    }
}

/// يوتيوب: بحث عن طريق Piped (واجهة يوتيوب بدون مفاتيح)، والتشغيل/التنزيل بـyt-dlp على الجهاز.
object YouTube {
    val instances = listOf(
        "https://api.piped.private.coffee",
        "https://pipedapi.kavin.rocks",
        "https://pipedapi.adminforge.de",
        "https://pipedapi.reallyaweso.me",
    )

    fun watchUrl(videoId: String) = "https://www.youtube.com/watch?v=$videoId"

    /// احتياطي: رابط صوت من Piped لو yt-dlp فشل.
    fun streamUrl(videoId: String): String? {
        for (base in instances) {
            try {
                val body = Net.get("$base/streams/$videoId")
                val arr = JSONObject(body).optJSONArray("audioStreams") ?: continue
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val u = o.optString("url")
                    if (u.startsWith("http")) {
                        Logs.add("Piped: رابط صوت احتياطي اتجاب")
                        return u
                    }
                }
            } catch (t: Throwable) {
                Logs.add("Piped streams فشل: ${t.message}")
            }
        }
        return null
    }

    suspend fun search(query: String): List<Track> = withContext(Dispatchers.IO) {
        val enc = URLEncoder.encode(query, "UTF-8")
        for (base in instances) {
            try {
                val body = Net.get("$base/search?q=$enc&filter=all")
                val arr = JSONObject(body).optJSONArray("items") ?: continue
                val out = ArrayList<Track>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    if (o.optString("type") != "stream") continue
                    val url = o.optString("url")
                    val id = when {
                        url.contains("v=") -> url.substringAfter("v=").substringBefore("&")
                        url.contains("/") -> url.substringAfterLast("/")
                        else -> ""
                    }
                    if (id.isEmpty()) continue
                    out.add(
                        Track(
                            id = "yt:$id",
                            title = o.optString("title").ifEmpty { "بدون عنوان" },
                            artist = o.optString("uploaderName").ifEmpty { "YouTube" },
                            duration = o.optInt("duration", 0),
                            thumb = o.optString("thumbnail"),
                            downloadable = true,
                            source = "youtube",
                            webUrl = watchUrl(id),
                        )
                    )
                }
                if (out.isNotEmpty()) {
                    Logs.add("يوتيوب «$query» -> ${out.size} (${base.substringAfter("//")})")
                    return@withContext out
                }
            } catch (t: Throwable) {
                Logs.add("يوتيوب فشل على ${base.substringAfter("//")}: ${t.message}")
            }
        }
        emptyList()
    }
}

/// ساوند كلاود: بحث عام بدون مفتاح (بنجيب client_id من صفحة الموقع وبيتكاش).
object SoundCloud {
    @Volatile
    private var clientId: String? = null

    private fun grabClientId(): String? {
        return try {
            val html = Net.get("https://soundcloud.com/")
            val scripts = Regex("src=\"(https://a-v2\\.sndcdn\\.com/assets/[^\"]+\\.js)\"")
                .findAll(html).map { it.groupValues[1] }.take(12).toList()
            for (s in scripts) {
                val js = Net.get(s)
                val m = Regex("client_id:\"([A-Za-z0-9]{20,})\"").find(js)
                    ?: Regex("\"client_id\"\\s*:\\s*\"([A-Za-z0-9]{20,})\"").find(js)
                if (m != null) {
                    Logs.add("ساوند كلاود: client_id اتجاب")
                    return m.groupValues[1]
                }
            }
            null
        } catch (t: Throwable) {
            Logs.add("ساوند كلاود client_id فشل: ${t.message}")
            null
        }
    }

    fun clientIdPublic(): String? = cid()

    @Synchronized
    private fun cid(): String? {
        clientId?.let { return it }
        val fresh = grabClientId()
        clientId = fresh
        return fresh
    }

    fun streamUrl(id: String): String? {
        val c = cid() ?: return null
        return "https://api-v2.soundcloud.com/tracks/$id/stream?client_id=$c"
    }

    suspend fun search(query: String): List<Track> = withContext(Dispatchers.IO) {
        var c = cid()
        if (c == null) return@withContext emptyList()
        for (attempt in 0..1) {
            try {
                val enc = URLEncoder.encode(query, "UTF-8")
                val body = Net.get("https://api-v2.soundcloud.com/search/tracks?q=$enc&client_id=$c&limit=25")
                val arr = JSONObject(body).optJSONArray("collection") ?: JSONArray()
                val out = ArrayList<Track>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id")
                    if (id.isEmpty()) continue
                    val user = o.optJSONObject("user")
                    out.add(
                        Track(
                            id = "sc:$id",
                            title = o.optString("title").ifEmpty { "بدون عنوان" },
                            artist = user?.optString("username")?.ifEmpty { "SoundCloud" } ?: "SoundCloud",
                            duration = (o.optLong("duration") / 1000L).toInt(),
                            thumb = o.optString("artwork_url").replace("-large", "-t300x300"),
                            downloadable = true,
                            source = "soundcloud",
                            webUrl = o.optString("permalink_url"),
                        )
                    )
                }
                Logs.add("ساوند كلاود «$query» -> ${out.size}")
                return@withContext out
            } catch (t: Throwable) {
                Logs.add("ساوند كلاود فشل: ${t.message}")
                if (attempt == 0) {
                    clientId = null
                    c = cid()
                    if (c == null) return@withContext emptyList()
                }
            }
        }
        emptyList()
    }
}
