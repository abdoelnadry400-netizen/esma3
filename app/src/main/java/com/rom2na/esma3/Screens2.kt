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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.window.Dialog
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
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DATE_ADDED,
        )
        val sel = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        ctx.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, proj, sel, null,
            "${MediaStore.Audio.Media.DATE_ADDED} DESC",
        )?.use { c ->
            while (c.moveToNext() && out.size < 300) {
                val id = c.getLong(0)
                val title = c.getString(1) ?: continue
                val artist = c.getString(2) ?: "فنان"
                val dur = c.getInt(3)
                val albumId = c.getLong(4)
                val addedAt = c.getLong(5) * 1000L
                out.add(
                    Track(
                        id = "dev:$id",
                        title = title,
                        artist = artist,
                        duration = dur / 1000,
                        thumb = if (albumId > 0L) "content://media/external/audio/albumart/$albumId" else "",
                        downloadable = false,
                        localPath = "content://media/external/audio/media/$id",
                        source = "device",
                        addedAt = addedAt,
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
    var sortField by remember { mutableIntStateOf(2) }
    var asc by remember { mutableStateOf(false) }
    var showSort by remember { mutableStateOf(false) }
    var createOpen by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    var renameFor by remember { mutableStateOf<String?>(null) }
    var deleteFor by remember { mutableStateOf<String?>(null) }
    var favs by remember { mutableStateOf(Store.favorites()) }
    var hist by remember { mutableStateOf(Store.recent()) }
    var dls by remember { mutableStateOf(Store.downloads()) }
    var device by remember { mutableStateOf<List<Track>>(emptyList()) }
    var playlists by remember { mutableStateOf(Playlists.all()) }

    LaunchedEffect(Unit) {
        (ctx as? MainActivity)?.askAudioPermission()
        device = withContext(Dispatchers.IO) { deviceSongs(ctx) }
    }

    fun sorted(src: List<Track>): List<Track> {
        val pos = HashMap<String, Int>()
        src.forEachIndexed { i, t -> pos[t.id] = i }
        val primary = when (sortField) {
            0 -> compareBy<Track> { it.title.trim() }
            1 -> compareBy<Track> { it.artist.trim() }
            else -> compareBy<Track> { it.addedAt }
        }
        val p = if (asc) primary else primary.reversed()
        return src.sortedWith(p.thenBy { pos[it.id] ?: 0 })
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        TopBar(t("المكتبة", "Library"), onBack)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.clip(RoundedCornerShape(16.dp)).background(kCard2).clickable { showSort = true }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconSort(kMuted)
                Spacer(Modifier.width(6.dp))
                Text(
                    t("ترتيب: ", "Sort: ") + sortName(sortField, asc),
                    color = kInk, fontSize = 12.sp, fontFamily = Tajawal,
                )
            }
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.clip(RoundedCornerShape(16.dp)).background(kCard2).clickable { asc = !asc }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(if (asc) t("تصاعدي", "Ascending") else t("تنازلي", "Descending"), color = kInk, fontSize = 12.sp, fontFamily = Tajawal)
            }
        }
        Spacer(Modifier.height(12.dp))
        if (showSort) SortDialog(sortField, asc, onPick = { f, a -> sortField = f; asc = a; showSort = false }, onClose = { showSort = false })
        LazyColumn {
            item { SectionTitle(t("قوائم التشغيل", "Playlists") + " (${playlists.size})") }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Box(
                        Modifier.clip(RoundedCornerShape(16.dp)).background(kPill).clickable {
                            createOpen = true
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
                        Modifier.clip(RoundedCornerShape(14.dp)).background(kCard2).clickable {
                            menuFor = p.first
                        }.padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(t("تعديل", "Edit"), color = kInk, fontSize = 11.sp, fontFamily = Tajawal)
                    }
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
        if (createOpen) {
            NameDialog(
                title = t("قائمة جديدة", "New playlist"),
                initial = "",
                confirmLabel = t("إنشاء", "Create"),
                suggestion = Playlists.nextName(),
                onCancel = { createOpen = false },
                onConfirm = { n -> Playlists.create(n); playlists = Playlists.all(); createOpen = false },
            )
        }
        val mf = menuFor
        if (mf != null) {
            Dialog(onDismissRequest = { menuFor = null }) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(kCard).padding(16.dp)) {
                    Text(mf, color = kInk, fontSize = 16.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(12.dp))
                    Box(
                        Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(14.dp)).background(kCard2)
                            .clickable { renameFor = mf; menuFor = null },
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(t("إعادة تسمية", "Rename"), color = kInk, fontSize = 14.sp, fontFamily = Tajawal, modifier = Modifier.padding(horizontal = 12.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(14.dp)).background(kCard2)
                            .clickable { deleteFor = mf; menuFor = null },
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(t("حذف القائمة", "Delete playlist"), color = Color(0xFFB00020), fontSize = 14.sp, fontFamily = Tajawal, modifier = Modifier.padding(horizontal = 12.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(14.dp)).background(kPill)
                            .clickable { menuFor = null },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(t("إلغاء", "Cancel"), color = kMuted, fontSize = 14.sp, fontFamily = Tajawal)
                    }
                }
            }
        }
        val rf = renameFor
        if (rf != null) {
            NameDialog(
                title = t("إعادة تسمية", "Rename"),
                initial = rf,
                confirmLabel = t("حفظ", "Save"),
                onCancel = { renameFor = null },
                onConfirm = { n -> Playlists.rename(rf, n); playlists = Playlists.all(); renameFor = null },
            )
        }
        val df = deleteFor
        if (df != null) {
            ConfirmDialog(
                title = t("حذف القائمة", "Delete playlist"),
                message = t("هتتشال القائمة من المكتبة، والأغاني نفسها مش هتتمسح.", "The playlist is removed from the library. The songs themselves are not deleted."),
                confirmLabel = t("حذف", "Delete"),
                onCancel = { deleteFor = null },
                onConfirm = { Playlists.delete(df); playlists = Playlists.all(); deleteFor = null },
            )
        }
    }
}

fun sortName(field: Int, asc: Boolean): String = when (field) {
    0 -> t("الاسم", "Name")
    1 -> t("الفنان", "Artist")
    else -> if (asc) t("التاريخ", "Date") else t("الأحدث إضافة", "Recently added")
}

@Composable
fun SortDialog(field: Int, asc: Boolean, onPick: (Int, Boolean) -> Unit, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(kCard).padding(16.dp)) {
            Text(t("ترتيب المكتبة", "Sort library"), color = kInk, fontSize = 16.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal)
            Spacer(Modifier.height(10.dp))
            val opts = listOf(t("الاسم", "Name"), t("الفنان", "Artist"), t("التاريخ", "Date"), t("الأحدث إضافة", "Recently added"))
            opts.forEachIndexed { i, label ->
                val selected = if (i == 3) field == 2 && !asc else field == i
                Row(
                    Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(14.dp))
                        .background(if (selected) kCard2 else Color.Transparent)
                        .clickable { if (i == 3) onPick(2, false) else onPick(i, asc) }
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(label, color = if (selected) kInk else kMuted, fontSize = 14.sp, fontFamily = Tajawal, modifier = Modifier.weight(1f))
                    if (selected) IconCheck(kInk)
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(14.dp)).background(kCard2)
                    .clickable { onPick(field, !asc) }.padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (asc) t("تصاعدي", "Ascending") else t("تنازلي", "Descending"),
                    color = kInk, fontSize = 13.sp, fontFamily = Tajawal, modifier = Modifier.weight(1f),
                )
                IconSort(kMuted)
            }
        }
    }
}
