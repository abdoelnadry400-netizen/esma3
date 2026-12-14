package com.rom2na.esma3

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.VideoStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/// يوتيوب عن طريق NewPipeExtractor: بحث + استخراج روابط الصوت/الفيديو.
/// بديل yt-dlp لأن يوتيوب بقى بيفرض PO token على عملاء yt-dlp.
object Np {
    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:153.0) Gecko/20100101 Firefox/153.0"

    @Volatile
    private var ready = false

    private class Dl : Downloader() {
        override fun execute(request: Request): Response {
            val conn = URL(request.url()).openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = 15000
                conn.readTimeout = 20000
                conn.instanceFollowRedirects = true
                conn.requestMethod = request.httpMethod()
                for ((k, vs) in request.headers()) for (v in vs) conn.addRequestProperty(k, v)
                val data = request.dataToSend()
                if (data != null && data.isNotEmpty()) {
                    conn.doOutput = true
                    conn.outputStream.use { it.write(data) }
                }
                val code = conn.responseCode
                val stream = if (code >= 400) conn.errorStream else conn.inputStream
                val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
                val headers = LinkedHashMap<String, List<String>>()
                for ((k, v) in conn.headerFields) if (k != null) headers[k] = v
                return Response(code, conn.responseMessage ?: "", headers, body, request.url())
            } finally {
                conn.disconnect()
            }
        }
    }

    @Synchronized
    fun init() {
        if (ready) return
        try {
            NewPipe.init(Dl(), Localization("ar", "EG"))
            ready = true
            Logs.add("NewPipeExtractor جاهز")
        } catch (t: Throwable) {
            Logs.add("NewPipe init فشل: " + err(t))
        }
    }

    /// نص خطأ مختصر ومفيد في سجل التشخيص (اسم الكلاس + الرسالة).
    fun err(t: Throwable): String {
        val m = (t.message ?: "").replace("\n", " ").trim()
        val head = t.javaClass.simpleName
        return (if (m.isEmpty()) head else "$head: $m").take(220)
    }

    private fun videoIdOf(url: String): String? {
        val v = url.substringAfter("v=", "").substringBefore("&")
        if (v.isNotEmpty()) return v
        val tail = url.substringAfterLast("/", "")
        return if (tail.length in 6..20) tail else null
    }

    private fun thumbOf(item: StreamInfoItem): String {
        val list = try { item.thumbnails } catch (t: Throwable) { emptyList() }
        return list.maxByOrNull { it.height }?.url ?: ""
    }

    /// بحث يوتيوب. لو NewPipe فشل بنرجع لمصدر Piped كاحتياطي.
    suspend fun search(query: String): List<Track> = withContext(Dispatchers.IO) {
        init()
        try {
            val svc = ServiceList.YouTube
            val qh = svc.searchQHFactory.fromQuery(query, emptyList(), "")
            val ex = svc.getSearchExtractor(qh)
            ex.fetchPage()
            val out = ArrayList<Track>()
            for (item in ex.initialPage.items) {
                val s = item as? StreamInfoItem ?: continue
                val id = videoIdOf(s.url) ?: continue
                out.add(
                    Track(
                        id = "yt:$id",
                        title = s.name.ifEmpty { "بدون عنوان" },
                        artist = s.uploaderName.ifEmpty { "YouTube" },
                        duration = s.duration.toInt(),
                        thumb = thumbOf(s),
                        downloadable = true,
                        source = "youtube",
                        webUrl = "https://www.youtube.com/watch?v=$id",
                    )
                )
                if (out.size >= 30) break
            }
            Logs.add("يوتيوب (NewPipe) «$query» -> ${out.size}")
            if (out.isNotEmpty()) return@withContext out
            Logs.add("يوتيوب (NewPipe): مفيش نتايج — بنجرب Piped")
            YouTube.search(query)
        } catch (t: Throwable) {
            Logs.add("يوتيوب NewPipe بحث فشل: " + err(t))
            YouTube.search(query)
        }
    }

    /// رابط مباشر: صوت (m4a) أو فيديو (mp4 مدمج).
    suspend fun stream(webUrl: String, video: Boolean): String? = withContext(Dispatchers.IO) {
        init()
        try {
            val ex = ServiceList.YouTube.getStreamExtractor(webUrl)
            ex.fetchPage()
            if (video) {
                val muxed = ex.videoStreams.filter { !it.isVideoOnly }
                val mp4 = muxed.filter { it.format == MediaFormat.MPEG_4 }
                val pool = if (mp4.isNotEmpty()) mp4 else muxed
                val pick: VideoStream? =
                    pool.filter { it.height in 1..720 }.maxByOrNull { it.height } ?: pool.minByOrNull { it.height }
                if (pick == null) {
                    Logs.add("يوتيوب: مفيش فيديو مدمج (مسارات فيديو بس) — هستخدم yt-dlp")
                    return@withContext null
                }
                Logs.add("يوتيوب فيديو: ${pick.height}p ${pick.format?.name}")
                pick.url
            } else {
                val auds = ex.audioStreams
                if (auds.isEmpty()) {
                    Logs.add("يوتيوب: مفيش مسارات صوت")
                    return@withContext null
                }
                val m4a = auds.filter { it.format == MediaFormat.M4A }
                val pool: List<AudioStream> = if (m4a.isNotEmpty()) m4a else auds
                val pick: AudioStream = if (Store.quality() == "saver")
                    (pool.minByOrNull { it.averageBitrate } ?: pool.first())
                else
                    (pool.maxByOrNull { it.averageBitrate } ?: pool.first())
                Logs.add("يوتيوب صوت: ${pick.format?.name} ${pick.averageBitrate}kbps")
                pick.url
            }
        } catch (t: Throwable) {
            Logs.add("يوتيوب استخراج فشل: " + err(t))
            null
        }
    }

    /// تنزيل على الجهاز من الرابط المباشر (بدون yt-dlp).
    suspend fun download(ctx: Context, t: Track, video: Boolean, onProgress: (Int) -> Unit): String? =
        withContext(Dispatchers.IO) {
            val url = stream(t.webUrl, video) ?: return@withContext null
            val ext = if (video) "mp4" else "m4a"
            val base = (t.artist + " - " + t.title).take(80).ifEmpty { "track" }
            val tmp = File(ctx.cacheDir, "np_" + System.currentTimeMillis() + "." + ext)
            try {
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.connectTimeout = 15000
                conn.readTimeout = 30000
                conn.setRequestProperty("User-Agent", UA)
                conn.setRequestProperty("Accept", "*/*")
                val total = conn.contentLengthLong
                var read = 0L
                var lastPct = -1
                conn.inputStream.use { ins ->
                    tmp.outputStream().use { outs ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = ins.read(buf)
                            if (n <= 0) break
                            outs.write(buf, 0, n)
                            read += n
                            if (total > 0) {
                                val pct = (read * 100 / total).toInt().coerceIn(1, 99)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    onProgress(pct)
                                }
                            }
                        }
                    }
                }
                if (tmp.length() < 20_000) {
                    Logs.add("تنزيل يوتيوب: الملف صغير (${tmp.length()} بايت)")
                    tmp.delete()
                    return@withContext null
                }
                val uri = save(ctx, tmp, base + "." + ext, if (video) "video/mp4" else "audio/mp4", video)
                Logs.add("تنزيل يوتيوب تمام: ${tmp.length()} بايت -> ${uri ?: "فشل الحفظ"}")
                tmp.delete()
                uri
            } catch (t2: Throwable) {
                Logs.add("تنزيل يوتيوب فشل: " + err(t2))
                tmp.delete()
                null
            }
        }

    private fun save(ctx: Context, src: File, fileName: String, mime: String, video: Boolean): String? {
        return try {
            val sub = "ROM2NA MUSIC"
            if (Build.VERSION.SDK_INT >= 29) {
                val collection =
                    if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                val rel = if (video) "${Environment.DIRECTORY_MOVIES}/$sub" else "${Environment.DIRECTORY_MUSIC}/$sub"
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mime)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, rel)
                }
                val uri = ctx.contentResolver.insert(collection, values) ?: return null
                ctx.contentResolver.openOutputStream(uri)?.use { os -> src.inputStream().use { it.copyTo(os) } }
                uri.toString()
            } else {
                val root = if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_MUSIC
                val dir = File(Environment.getExternalStoragePublicDirectory(root), sub)
                if (!dir.exists()) dir.mkdirs()
                val dest = File(dir, fileName)
                src.inputStream().use { input -> dest.outputStream().use { input.copyTo(it) } }
                Uri.fromFile(dest).toString()
            }
        } catch (t: Throwable) {
            Logs.add("حفظ الملف فشل: " + err(t))
            null
        }
    }
}
