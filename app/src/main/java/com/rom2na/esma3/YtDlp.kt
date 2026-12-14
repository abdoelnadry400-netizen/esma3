package com.rom2na.esma3

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/// yt-dlp + ffmpeg جوه التطبيق: استخراج رابط صوت من يوتيوب/ساوند كلاود، وتنزيل الصوت على الجهاز.
object YtDlp {
    @Volatile
    private var ready = false

    @Synchronized
    fun init(ctx: Context): Boolean {
        if (ready) return true
        return try {
            YoutubeDL.getInstance().init(ctx.applicationContext)
            ready = true
            val v = try { YoutubeDL.getInstance().version(ctx.applicationContext) } catch (t: Throwable) { null }
            Logs.add("yt-dlp اتجهّز — النسخة: " + (v ?: "?"))
            true
        } catch (t: Throwable) {
            Logs.add("yt-dlp init فشل: ${t.message}")
            false
        }
    }

    @Synchronized
    fun update(ctx: Context, force: Boolean = false): Boolean {
        val last: Long = Store.ytdlUpdatedAt()
        val fresh = System.currentTimeMillis() - last < 6 * 3600_000L
        if (!force && fresh) return false
        return try {
            if (!init(ctx)) return false
            val st = YoutubeDL.getInstance().updateYoutubeDL(ctx.applicationContext, YoutubeDL.UpdateChannel._STABLE)
            Logs.add("تحديث yt-dlp: " + (st?.name ?: "?"))
            if (st == YoutubeDL.UpdateStatus.DONE || st == YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE) {
                Store.setYtdlUpdatedAt(System.currentTimeMillis())
                true
            } else false
        } catch (t: Throwable) {
            Logs.add("تحديث yt-dlp فشل: " + (t.message ?: ""))
            false
        }
    }

    /// بيرجع رابط صوت (أو فيديو mp4) مباشر يشتغل على ExoPlayer.
    suspend fun mediaUrl(ctx: Context, webUrl: String, video: Boolean = false): String? = withContext(Dispatchers.IO) {
        if (!init(ctx)) return@withContext null
        val formats = if (video) {
            listOf("best[ext=mp4][height<=720]/best", "best", "18/best")
        } else if (Store.quality() == "saver") {
            listOf("worstaudio/best", "bestaudio/best", "best")
        } else {
            listOf("bestaudio/best", "140/best", "best")
        }
        var triedUpdate = false
        for (f in formats) {
            try {
                val req = YoutubeDLRequest(webUrl)
                req.addOption("-g")
                req.addOption("-f", f)
                req.addOption("--no-playlist")
                req.addOption("--no-warnings")
                req.addOption("--no-check-certificates")
                req.addOption("--extractor-args", "youtube:player_client=android,ios,web_safari,tv")
                val res = YoutubeDL.getInstance().execute(req)
                val url = (res.out ?: "").lineSequence().map { it.trim() }.firstOrNull { it.startsWith("http") }
                if (!url.isNullOrEmpty()) {
                    Logs.add("yt-dlp: رابط جاهز (-f " + f + ")")
                    return@withContext url
                }
                Logs.add("yt-dlp: مفيش رابط مع -f " + f)
            } catch (t: Throwable) {
                Logs.add("yt-dlp -f " + f + " فشل: " + (t.message ?: "").take(140))
            }
        }
        if (!triedUpdate) {
            Logs.add("كل الصيغ فشلت — بنحدّث yt-dlp ونحاول تاني")
            if (update(ctx, force = true)) {
                for (f in formats) {
                    try {
                        val req = YoutubeDLRequest(webUrl)
                        req.addOption("-g")
                        req.addOption("-f", f)
                        req.addOption("--no-playlist")
                        req.addOption("--no-warnings")
                        req.addOption("--no-check-certificates")
                        req.addOption("--extractor-args", "youtube:player_client=android,ios,web_safari,tv")
                        val res = YoutubeDL.getInstance().execute(req)
                        val url = (res.out ?: "").lineSequence().map { it.trim() }.firstOrNull { it.startsWith("http") }
                        if (!url.isNullOrEmpty()) {
                            Logs.add("yt-dlp بعد التحديث: رابط جاهز (-f " + f + ")")
                            return@withContext url
                        }
                    } catch (t: Throwable) {
                        Logs.add("بعد التحديث -f " + f + " فشل: " + (t.message ?: "").take(120))
                    }
                }
            }
        }
        null
    }

    suspend fun downloadVideo(
        ctx: Context,
        webUrl: String,
        safeName: String,
        onProgress: (Int) -> Unit,
    ): String? = withContext(Dispatchers.IO) {
        if (!init(ctx)) return@withContext null
        val tmpDir = File(ctx.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: ctx.filesDir, "dl")
        if (!tmpDir.exists()) tmpDir.mkdirs()
        val base = safeName.take(80).ifEmpty { "video" }
        val out = File(tmpDir, "$base.mp4")
        try {
            val req = YoutubeDLRequest(webUrl)
            req.addOption("-f", "best[ext=mp4][height<=720]/best[ext=mp4]/best")
            req.addOption("-o", out.absolutePath)
            req.addOption("--no-playlist")
            req.addOption("--no-mtime")
            req.addOption("--force-overwrites")
            val pid = "dlv-" + System.currentTimeMillis()
            YoutubeDL.getInstance().execute(req, pid) { progress, _eta, _line ->
                if (progress > 0) onProgress(progress.toInt().coerceIn(1, 99))
            }
            if (!out.exists() || out.length() < 50_000) {
                Logs.add("yt-dlp: ملف الفيديو مش سليم")
                return@withContext null
            }
            val uri = copyToMusic(ctx, out, "$base.mp4")
            Logs.add("yt-dlp: فيديو اتنزل (${out.length()} بايت)")
            out.delete()
            uri
        } catch (t: Throwable) {
            Logs.add("yt-dlp فشل تنزيل الفيديو: ${t.message}")
            null
        }
    }

    suspend fun downloadAudio(
        ctx: Context,
        webUrl: String,
        safeName: String,
        onProgress: (Int) -> Unit,
    ): String? = withContext(Dispatchers.IO) {
        if (!init(ctx)) return@withContext null
        val tmpDir = File(ctx.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: ctx.filesDir, "dl")
        if (!tmpDir.exists()) tmpDir.mkdirs()
        val base = safeName.take(80).ifEmpty { "track" }
        val out = File(tmpDir, "$base.m4a")
        try {
            val req = YoutubeDLRequest(webUrl)
            req.addOption("-f", if (Store.quality() == "saver") "worstaudio/best" else "bestaudio/best")
            req.addOption("-x")
            req.addOption("--audio-format", "m4a")
            req.addOption("--audio-quality", if (Store.quality() == "saver") "7" else "0")
            req.addOption("-o", out.absolutePath)
            req.addOption("--no-playlist")
            req.addOption("--no-mtime")
            req.addOption("--force-overwrites")
            val pid = "dl-" + System.currentTimeMillis()
            YoutubeDL.getInstance().execute(req, pid) { progress, _eta, _line ->
                if (progress > 0) onProgress(progress.toInt().coerceIn(1, 99))
            }
            if (!out.exists() || out.length() < 10_000) {
                Logs.add("yt-dlp: ملف التنزيل مش سليم (${if (out.exists()) out.length() else 0} بايت)")
                return@withContext null
            }
            val uri = copyToMusic(ctx, out, "$base.m4a")
            Logs.add("yt-dlp: نزل وحفظ (${out.length()} بايت) -> ${uri ?: "فشل الحفظ"}")
            out.delete()
            uri
        } catch (t: Throwable) {
            Logs.add("yt-dlp فشل في التنزيل: ${t.message}")
            null
        }
    }

    private fun copyToMusic(ctx: Context, src: File, fileName: String): String? {
        return try {
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
                    put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/ROM2NA MUSIC")
                    put(MediaStore.Audio.Media.IS_MUSIC, 1)
                }
                val uri = ctx.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return null
                ctx.contentResolver.openOutputStream(uri)?.use { os ->
                    src.inputStream().use { it.copyTo(os) }
                }
                uri.toString()
            } else {
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "ROM2NA MUSIC")
                if (!dir.exists()) dir.mkdirs()
                val dest = File(dir, fileName)
                src.inputStream().use { input -> dest.outputStream().use { input.copyTo(it) } }
                Uri.fromFile(dest).toString()
            }
        } catch (t: Throwable) {
            Logs.add("حفظ الملف فشل: ${t.message}")
            null
        }
    }
}
