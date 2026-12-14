package com.rom2na.esma3

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/// فنانون/قنوات + أغاني الفنان + أحدث الأغاني العربية (يوتيوب وساوند كلاود وAudius).

private fun ytTrack(o: JSONObject): Track? {
    val url = o.optString("url")
    val id = when {
        url.contains("v=") -> url.substringAfter("v=").substringBefore("&")
        url.contains("/") -> url.substringAfterLast("/")
        else -> ""
    }
    if (id.isEmpty()) return null
    return Track(
        id = "yt:$id",
        title = o.optString("title").ifEmpty { "بدون عنوان" },
        artist = o.optString("uploaderName").ifEmpty { "YouTube" },
        duration = o.optInt("duration", 0),
        thumb = o.optString("thumbnail"),
        downloadable = true,
        source = "youtube",
        webUrl = "https://www.youtube.com/watch?v=$id",
    )
}

object ArtistsApi {

    /// قنوات يوتيوب المطابقة لاسم الفنان.
    suspend fun youtubeArtists(query: String): List<Artist> = withContext(Dispatchers.IO) {
        val out = ArrayList<Artist>()
        for (base in YouTube.instances) {
            try {
                val enc = java.net.URLEncoder.encode(query, "UTF-8")
                val body = Net.get("$base/search?q=$enc&filter=channels")
                val arr = JSONObject(body).optJSONArray("items") ?: continue
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    if (o.optString("type") != "channel") continue
                    val url = o.optString("url")
                    val id = url.substringAfterLast("/")
                    if (id.isEmpty()) continue
                    out.add(Artist(id, o.optString("name"), o.optString("thumbnail"), "youtube"))
                }
                if (out.isNotEmpty()) break
            } catch (t: Throwable) {
                Logs.add("فناني يوتيوب فشلوا: ${t.message}")
            }
        }
        Logs.add("يوتيوب فنانون «$query» -> ${out.size}")
        out
    }

    /// كل فيديوهات القناة (أول صفحة كاملة من Piped).
    suspend fun youtubeChannelTracks(channelId: String, name: String = ""): List<Track> = withContext(Dispatchers.IO) {
        for (base in YouTube.instances) {
            try {
                val body = Net.get("$base/channel/$channelId")
                val arr = JSONObject(body).optJSONArray("relatedStreams") ?: continue
                val pairs = ArrayList<Pair<Long, Track>>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    if (o.optString("type") != "stream") continue
                    val tr = ytTrack(o) ?: continue
                    pairs.add(o.optLong("uploaded", 0L) to tr)
                }
                if (pairs.isNotEmpty()) {
                    val out = pairs.sortedByDescending { it.first }.map { it.second }
                    Logs.add("قناة $channelId -> ${out.size} (الأحدث أولًا)")
                    return@withContext out
                }
            } catch (t: Throwable) {
                Logs.add("قناة فشلت: ${t.message}")
            }
        }
        // Piped بيرجّع قنوات فاضية كتير، فبنرجع لأغاني الفنان بالبحث
        if (name.isNotEmpty()) {
            Logs.add("قناة فاضية، بنجرّب بحث «$name»")
            for (base in YouTube.instances) {
                try {
                    val enc = java.net.URLEncoder.encode(name, "UTF-8")
                    val body = Net.get("$base/search?q=$enc&filter=videos")
                    val arr = JSONObject(body).optJSONArray("items") ?: continue
                    val pairs = ArrayList<Pair<Long, Track>>()
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        if (o.optString("type") != "stream") continue
                        val tr = ytTrack(o) ?: continue
                        pairs.add(o.optLong("uploaded", 0L) to tr)
                    }
                    if (pairs.isNotEmpty()) return@withContext pairs.sortedByDescending { it.first }.map { it.second }
                } catch (t: Throwable) {
                    Logs.add("بحث الفنان فشل: ${t.message}")
                }
            }
        }
        emptyList()
    }

    /// أحدث الأغاني العربية على يوتيوب (بدون أي محتوى أجنبي).
    suspend fun freshArabic(): List<Track> = withContext(Dispatchers.IO) {
        val queries = listOf(
            "أغنية جديدة 2026",
            "مهرجانات جديدة",
            "راب مصري جديد",
            "طرب عربي جديد",
            "أغاني مصرية جديدة",
        )
        val seen = HashSet<String>()
        val all = ArrayList<Pair<Long, Track>>()
        for (q in queries) {
            for (base in YouTube.instances.take(2)) {
                try {
                    val enc = java.net.URLEncoder.encode(q, "UTF-8")
                    val body = Net.get("$base/search?q=$enc&filter=videos")
                    val arr = JSONObject(body).optJSONArray("items") ?: continue
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        if (o.optString("type") != "stream") continue
                        val tr = ytTrack(o) ?: continue
                        if (!seen.add(tr.id)) continue
                        all.add(o.optLong("uploaded", 0L) to tr)
                    }
                    break
                } catch (t: Throwable) {
                    Logs.add("جديد عربي فشل ($q): ${t.message}")
                }
            }
        }
        val sorted = all.sortedByDescending { it.first }.map { it.second }
        Logs.add("جديد عربي -> ${sorted.size}")
        sorted.take(24)
    }

    /// مطربو ساوند كلاود.
    suspend fun soundcloudArtists(query: String): List<Artist> = withContext(Dispatchers.IO) {
        val c = SoundCloud.clientIdPublic() ?: return@withContext emptyList()
        try {
            val enc = java.net.URLEncoder.encode(query, "UTF-8")
            val body = Net.get("https://api-v2.soundcloud.com/search/users?q=$enc&client_id=$c&limit=10")
            val arr = JSONObject(body).optJSONArray("collection") ?: return@withContext emptyList()
            val out = ArrayList<Artist>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    Artist(
                        id = o.optString("id"),
                        name = o.optString("username"),
                        thumb = o.optString("avatar_url"),
                        source = "soundcloud",
                    )
                )
            }
            Logs.add("ساوند كلاود فنانون «$query» -> ${out.size}")
            out
        } catch (t: Throwable) {
            Logs.add("ساوند كلاود فنانون فشلوا: ${t.message}")
            emptyList()
        }
    }

    suspend fun soundcloudUserTracks(userId: String): List<Track> = withContext(Dispatchers.IO) {
        val c = SoundCloud.clientIdPublic() ?: return@withContext emptyList()
        try {
            val body = Net.get("https://api-v2.soundcloud.com/users/$userId/tracks?client_id=$c&limit=50")
            val arr = org.json.JSONArray(body)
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
                        artist = user?.optString("username") ?: "SoundCloud",
                        duration = (o.optLong("duration") / 1000L).toInt(),
                        thumb = o.optString("artwork_url").replace("-large", "-t300x300"),
                        downloadable = true,
                        source = "soundcloud",
                        webUrl = o.optString("permalink_url"),
                    )
                )
            }
            Logs.add("ساوند كلاود تراكات الفنان $userId -> ${out.size}")
            out
        } catch (t: Throwable) {
            Logs.add("ساوند كلاود تراكات فشلت: ${t.message}")
            emptyList()
        }
    }

    suspend fun audiusArtists(query: String): List<Artist> = withContext(Dispatchers.IO) {
        try {
            val enc = java.net.URLEncoder.encode(query, "UTF-8")
            val body = Net.get("https://discoveryprovider.audius.co/v1/users/search?query=$enc&app_name=ROM2NA")
            val arr = JSONObject(body).optJSONArray("data") ?: return@withContext emptyList()
            val out = ArrayList<Artist>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    Artist(
                        id = o.optString("id"),
                        name = o.optString("name"),
                        thumb = o.optString("profile_picture").replace("150x150", "480x480"),
                        source = "audius",
                    )
                )
            }
            out
        } catch (t: Throwable) {
            Logs.add("Audius فنانون فشلوا: ${t.message}")
            emptyList()
        }
    }

    suspend fun audiusUserTracks(userId: String): List<Track> = withContext(Dispatchers.IO) {
        try {
            val body = Net.get("https://discoveryprovider.audius.co/v1/users/$userId/tracks?app_name=ROM2NA&limit=50")
            val arr = JSONObject(body).optJSONArray("data") ?: return@withContext emptyList()
            val out = ArrayList<Track>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val user = o.optJSONObject("user")
                val art = o.optJSONObject("artwork")
                out.add(
                    Track(
                        id = o.optString("id"),
                        title = o.optString("title").ifEmpty { "بدون عنوان" },
                        artist = user?.optString("name") ?: "Audius",
                        duration = o.optInt("duration", 0),
                        thumb = art?.optString("480x480") ?: "",
                        downloadable = o.optBoolean("is_downloadable", false),
                        source = "audius",
                    )
                )
            }
            out
        } catch (t: Throwable) {
            Logs.add("Audius تراكات فشلت: ${t.message}")
            emptyList()
        }
    }
}
