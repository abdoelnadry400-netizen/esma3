package com.rom2na.esma3

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object DlState {
    val progress = mutableStateMapOf<String, Int>()
    val ids = HashMap<String, Long>()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
}

object Downloads {
    private const val SUB = "ROM2NA MUSIC"

    fun start(ctx: Context, t: Track): Boolean {
        if (!t.downloadable) {
            Logs.add("تنزيل مرفوض: ${t.title} مش مسموح تنزيلها من المصدر")
            return false
        }
        val cur = DlState.progress[t.id] ?: 0
        if (cur in 1..99) {
            Logs.add("تنزيل شغال بالفعل: ${t.title}")
            return false
        }
        return try {
            val name = safe("${t.artist} - ${t.title}") + ".mp3"
            val req = DownloadManager.Request(Uri.parse(Audius.streamUrl(t.id)))
                .setTitle(t.title)
                .setDescription(t.artist)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_MUSIC, "$SUB/$name")
                .setAllowedOverMetered(!Store.wifiOnly())
            val dm = ctx.applicationContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val id = dm.enqueue(req)
            DlState.ids[t.id] = id
            DlState.progress[t.id] = 0
            Logs.add("بدأ تنزيل «${t.title}» id=$id")
            watch(ctx.applicationContext, t, id)
            true
        } catch (e: Exception) {
            Logs.add("فشل بدء التنزيل: ${e.message}")
            false
        }
    }

    private fun watch(ctx: Context, t: Track, id: Long) {
        DlState.scope.launch {
            val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            var last = 0
            while (true) {
                delay(700)
                var done = false
                var failed = false
                var pct = last
                var uri = ""
                dm.query(DownloadManager.Query().setFilterById(id))?.use { c ->
                    if (c.moveToFirst()) {
                        val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                        val so = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                        val st = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                        if (st > 0) pct = (so * 100 / st).coerceIn(0, 100)
                        if (status == DownloadManager.STATUS_SUCCESSFUL) {
                            done = true
                            pct = 100
                            uri = c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI)) ?: ""
                        } else if (status == DownloadManager.STATUS_FAILED) {
                            failed = true
                        }
                    }
                }
                last = pct
                withContext(Dispatchers.Main) { DlState.progress[t.id] = pct }
                if (done) {
                    withContext(Dispatchers.Main) {
                        if (uri.isNotEmpty()) {
                            Store.setLocalPath(t.id, uri)
                            Store.addDownload(t.copy(localPath = uri))
                        }
                        Logs.add("خلص تنزيل «${t.title}» -> $uri")
                    }
                    break
                }
                if (failed) {
                    withContext(Dispatchers.Main) {
                        DlState.progress[t.id] = -1
                        Logs.add("تنزيل «${t.title}» فشل")
                    }
                    break
                }
            }
        }
    }

    fun delete(ctx: Context, t: Track) {
        try {
            DlState.ids[t.id]?.let { id ->
                val dm = ctx.applicationContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                dm.remove(id)
            }
            if (t.localPath.startsWith("file://")) {
                val f = java.io.File(Uri.parse(t.localPath).path ?: "")
                if (f.exists()) f.delete()
            }
            Store.removeDownload(t.id)
            Store.setLocalPath(t.id, "")
            DlState.ids.remove(t.id)
            DlState.progress.remove(t.id)
            Logs.add("اتحذف «${t.title}»")
        } catch (e: Exception) {
            Logs.add("حذف فشل: ${e.message}")
        }
    }

    private fun safe(s: String): String =
        s.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(90).trim().ifEmpty { "track" }
}

fun deviceSongs(ctx: Context): List<Track> {
    val out = ArrayList<Track>()
    try {
        val proj = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.DURATION,
        )
        val sel = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        ctx.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, proj, sel, null,
            "${MediaStore.Audio.Media.TITLE} ASC",
        )?.use { c ->
            while (c.moveToNext() && out.size < 300) {
                val id = c.getLong(0)
                val title = c.getString(1) ?: continue
                val artist = c.getString(2) ?: "فنان"
                val dur = c.getInt(3)
                out.add(
                    Track(
                        id = "dev:$id",
                        title = title,
                        artist = artist,
                        duration = dur / 1000,
                        thumb = "",
                        downloadable = false,
                        localPath = "content://media/external/audio/media/$id",
                    )
                )
            }
        }
    } catch (e: Exception) {
        Logs.add("قراءة أغاني الجهاز فشلت: ${e.message}")
    }
    return out
}

@Composable
fun TopBar(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(kCard2).clickable { onBack() }, contentAlignment = Alignment.Center) {
            IconChevron(kInk)
        }
        Spacer(Modifier.weight(1f))
        Text(title, color = kInk, fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal)
    }
}

@Composable
fun DownloadsScreen(onBack: () -> Unit, onPlay: (List<Track>, Int) -> Unit) {
    val ctx = LocalContext.current
    var list by remember { mutableStateOf(Store.downloads()) }
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        TopBar(t("التنزيلات", "Downloads"), onBack)
        if (list.isEmpty()) {
            Text(
                t("مفيش تنزيلات لسه. من الرئيسية أو البحث دوس علامة التنزيل على أي أغنية المصدر بيسمح بتنزيلها.", "No downloads yet. Tap the download icon on any track the source allows."),
                color = kMuted, fontSize = 13.sp, fontFamily = Tajawal,
            )
        } else {
            Text("${list.size} " + t("أغنية محفوظة في مجلد الموسيقى", "saved in your Music folder"), color = kMuted, fontSize = 11.sp, fontFamily = Tajawal)
            Spacer(Modifier.height(10.dp))
            LazyColumn {
                items(list) { t ->
                    Row(
                        Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(26.dp)).background(kCard)
                            .clickable { onPlay(list, list.indexOf(t)) }.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AsyncImage(model = t.thumb, contentDescription = null, modifier = Modifier.size(52.dp).clip(CircleShape).background(kCard2))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                            Text(t.title, color = kInk, fontSize = 15.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
                            Text(t.artist, color = kMuted, fontSize = 12.sp, fontFamily = Tajawal, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
                        }
                        Spacer(Modifier.width(8.dp))
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).background(kCard2).clickable {
                                Downloads.delete(ctx, t)
                                list = Store.downloads()
                            },
                            contentAlignment = Alignment.Center,
                        ) { IconTrash(kMuted) }
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.size(42.dp).clip(CircleShape).background(kCard2).clickable { onPlay(list, list.indexOf(t)) }, contentAlignment = Alignment.Center) {
                            IconPlay(kInk)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
fun LibraryScreen(onBack: () -> Unit, onPlay: (List<Track>, Int) -> Unit, onOpenPlaylist: (String) -> Unit) {
    val ctx = LocalContext.current
    var sort by remember { mutableIntStateOf(0) }
    var favs by remember { mutableStateOf(Store.favorites()) }
    var hist by remember { mutableStateOf(Store.recent()) }
    var dls by remember { mutableStateOf(Store.downloads()) }
    var device by remember { mutableStateOf<List<Track>>(emptyList()) }
    var playlists by remember { mutableStateOf(Playlists.all()) }

    LaunchedEffect(sort) {
        (ctx as? MainActivity)?.askAudioPermission()
        device = withContext(Dispatchers.IO) { deviceSongs(ctx) }
    }

    fun sorted(src: List<Track>): List<Track> = when (sort) {
        0 -> src.sortedBy { it.title }
        1 -> src.sortedBy { it.artist }
        else -> src
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        TopBar(t("المكتبة", "Library"), onBack)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(t("الاسم", "Name"), t("الفنان", "Artist"), t("التاريخ", "Date")).forEachIndexed { i, label ->
                Box(
                    Modifier.clip(RoundedCornerShape(16.dp))
                        .background(if (sort == i) kInk else kCard2)
                        .clickable { sort = i }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                ) {
                    Text(label, color = if (sort == i) kPage else kMuted, fontSize = 12.sp, fontFamily = Tajawal)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        LazyColumn {
            item { SectionTitle(t("قوائم التشغيل", "Playlists") + " (${playlists.size})") }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Box(
                        Modifier.clip(RoundedCornerShape(16.dp)).background(kPill).clickable {
                            Playlists.create(Playlists.nextName())
                            playlists = Playlists.all()
                        }.padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        Text(t("+ جديدة", "+ New"), color = kInk, fontSize = 12.sp, fontFamily = Tajawal)
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            items(playlists) { p ->
                Row(
                    Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(20.dp)).background(kCard)
                        .clickable { onOpenPlaylist(p.first) }.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(p.first, color = kInk, fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text("${p.second.size}", color = kMuted, fontSize = 12.sp, fontFamily = Tajawal)
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier.size(30.dp).clip(CircleShape).background(kCard2).clickable {
                            Playlists.delete(p.first)
                            playlists = Playlists.all()
                        },
                        contentAlignment = Alignment.Center,
                    ) { IconTrash(kMuted) }
                }
                Spacer(Modifier.height(8.dp))
            }
            if (favs.isNotEmpty()) {
                item { SectionTitle(t("المفضلة", "Favorites") + " (${favs.size})") }
                items(sorted(favs)) { t ->
                    val s = sorted(favs)
                    TrackRow(t, onPlay = { onPlay(s, s.indexOf(t)) }, onFavChanged = { favs = Store.favorites() })
                    Spacer(Modifier.height(8.dp))
                }
            }
            if (hist.isNotEmpty()) {
                item { SectionTitle(t("سجل التشغيل", "History") + " (${hist.size})") }
                items(sorted(hist)) { t ->
                    val s = sorted(hist)
                    TrackRow(t, onPlay = { onPlay(s, s.indexOf(t)) }, onFavChanged = { favs = Store.favorites() })
                    Spacer(Modifier.height(8.dp))
                }
            }
            if (dls.isNotEmpty()) {
                item { SectionTitle(t("التنزيلات", "Downloads") + " (${dls.size})") }
                items(sorted(dls)) { t ->
                    val s = sorted(dls)
                    TrackRow(t, onPlay = { onPlay(s, s.indexOf(t)) }, onFavChanged = { favs = Store.favorites() })
                    Spacer(Modifier.height(8.dp))
                }
            }
            item { SectionTitle(t("أغاني الجهاز", "Device songs") + " (${device.size})") }
            if (device.isEmpty()) {
                item {
                    Text(
                        t("مفيش أغاني ظاهرة على الجهاز، أو محتاج إذن الوصول للملفات الصوتية.", "No songs found on this device, or the audio permission is not granted."),
                        color = kMuted, fontSize = 12.sp, fontFamily = Tajawal,
                    )
                }
            } else {
                items(sorted(device)) { t ->
                    val s = sorted(device)
                    TrackRow(t, onPlay = { onPlay(s, s.indexOf(t)) }, onFavChanged = {})
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}
