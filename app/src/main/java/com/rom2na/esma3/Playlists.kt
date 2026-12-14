package com.rom2na.esma3

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject

/// قوائم التشغيل: محفوظة محليًا (اسم + أغاني) في SharedPreferences.
object Playlists {
    fun all(): MutableList<Pair<String, MutableList<Track>>> {
        val out = mutableListOf<Pair<String, MutableList<Track>>>()
        try {
            val arr = JSONArray(Store.rawPlaylists())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val name = o.optString("name")
                if (name.isEmpty()) continue
                val tracks = mutableListOf<Track>()
                val ta = o.optJSONArray("tracks") ?: JSONArray()
                for (j in 0 until ta.length()) {
                    val x = ta.getJSONObject(j)
                    tracks.add(
                        Track(
                            id = x.optString("id"),
                            title = x.optString("title"),
                            artist = x.optString("artist"),
                            duration = x.optInt("duration"),
                            thumb = x.optString("thumb"),
                            downloadable = x.optBoolean("downloadable", false),
                            localPath = x.optString("localPath"),
                            source = x.optString("source").ifEmpty { "audius" },
                            webUrl = x.optString("webUrl"),
                            video = x.optBoolean("video", false),
                        )
                    )
                }
                out.add(name to tracks)
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun save(list: List<Pair<String, List<Track>>>) {
        val arr = JSONArray()
        list.forEach { p ->
            val ta = JSONArray()
            p.second.forEach { t ->
                ta.put(
                    JSONObject().put("id", t.id).put("title", t.title).put("artist", t.artist)
                        .put("duration", t.duration).put("thumb", t.thumb)
                        .put("downloadable", t.downloadable).put("localPath", t.localPath)
                        .put("source", t.source).put("webUrl", t.webUrl).put("video", t.video)
                )
            }
            arr.put(JSONObject().put("name", p.first).put("tracks", ta))
        }
        Store.setRawPlaylists(arr.toString())
    }

    fun create(name: String): Boolean {
        val clean = name.trim()
        if (clean.isEmpty()) return false
        val list = all()
        if (list.any { it.first == clean }) return false
        list.add(clean to mutableListOf())
        save(list)
        return true
    }

    fun rename(old: String, new: String): Boolean {
        val clean = new.trim()
        if (clean.isEmpty()) return false
        val list = all()
        val idx = list.indexOfFirst { it.first == old }
        if (idx < 0) return false
        if (list.any { it.first == clean && it.first != old }) return false
        list[idx] = clean to list[idx].second
        save(list)
        return true
    }

    fun add(name: String, t: Track) {
        val list = all()
        val idx = list.indexOfFirst { it.first == name }
        if (idx < 0) {
            list.add(name to mutableListOf(t))
        } else {
            val tracks = list[idx].second
            if (tracks.none { it.id == t.id }) tracks.add(t)
            list[idx] = name to tracks
        }
        save(list)
    }

    fun remove(name: String, id: String) {
        val list = all()
        val idx = list.indexOfFirst { it.first == name }
        if (idx < 0) return
        val tracks = list[idx].second
        tracks.removeAll { it.id == id }
        list[idx] = name to tracks
        save(list)
    }

    fun delete(name: String) {
        val list = all()
        list.removeAll { it.first == name }
        save(list)
    }

    fun nextName(): String {
        val list = all()
        var n = list.size + 1
        val base = t("قائمة", "Playlist")
        while (list.any { it.first == "$base $n" }) n++
        return "$base $n"
    }
}

@Composable
fun PlaylistScreen(name: String, onBack: () -> Unit, onPlay: (List<Track>, Int) -> Unit) {
    var tracks by remember { mutableStateOf(Playlists.all().firstOrNull { it.first == name }?.second ?: mutableListOf()) }
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        TopBar(name, onBack)
        if (tracks.isEmpty()) {
            Text(
                t("القائمة فاضية. اضغط مطوّل على أي أغنية واختار «أضف لقائمة».", "This playlist is empty. Long-press a track and choose \"Add to playlist\"."),
                color = kMuted, fontSize = 13.sp, fontFamily = Tajawal,
            )
        } else {
            Text(
                t("اضغط مطوّل على أغنية عشان تشيلها من القائمة", "Long-press a track to remove it from this playlist"),
                color = kMuted, fontSize = 11.sp, fontFamily = Tajawal,
            )
            Spacer(Modifier.height(10.dp))
            LazyColumn {
                items(tracks) { tr ->
                    TrackRow(
                        tr,
                        onPlay = { onPlay(tracks, tracks.indexOf(tr)) },
                        onFavChanged = {},
                        onLong = {
                            Playlists.remove(name, tr.id)
                            tracks = Playlists.all().firstOrNull { it.first == name }?.second ?: mutableListOf()
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
fun AddToPlaylistDialog(track: Track, onDone: () -> Unit) {
    val lists = remember { Playlists.all() }
    var askName by remember { mutableStateOf(false) }
    if (askName) {
        NameDialog(
            title = t("اسم القائمة الجديدة", "New playlist name"),
            initial = "",
            confirmLabel = t("إنشاء", "Create"),
            suggestion = Playlists.nextName(),
            onCancel = { onDone() },
            onConfirm = { n ->
                if (Playlists.create(n)) Playlists.add(n.trim(), track)
                onDone()
            },
        )
        return
    }
    Box(
        Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xCC000000)).clickable { onDone() },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.fillMaxWidth(0.88f).clip(RoundedCornerShape(24.dp)).background(kCard).padding(16.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            Text(
                t("أضف إلى قائمة", "Add to playlist"),
                color = kInk, fontSize = 16.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal,
            )
            Spacer(Modifier.height(10.dp))
            lists.forEach { p ->
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(kCard2)
                        .clickable { Playlists.add(p.first, track); onDone() }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                ) {
                    Text(
                        p.first + " (" + p.second.size + ")",
                        color = kInk, fontSize = 14.sp, fontFamily = Tajawal, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(kPill)
                    .clickable { askName = true }
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            ) {
                Text(
                    t("+ قائمة جديدة", "+ New playlist"),
                    color = kInk, fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal,
                )
            }
        }
    }
}

/// نافذة إدخال الاسم (قائمة جديدة / إعادة تسمية) — الكيبورد مفتوح والزرار معطّل لو الاسم فاضي.
@Composable
fun NameDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    suggestion: String = "",
    onCancel: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    val ok = text.trim().isNotEmpty()
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(150)
        try { focus.requestFocus() } catch (_: Exception) {}
    }
    Dialog(onDismissRequest = onCancel) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(kCard).padding(16.dp)) {
            Text(title, color = kInk, fontSize = 16.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal)
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(kCard2)
                    .padding(horizontal = 12.dp, vertical = 14.dp),
            ) {
                if (text.isEmpty()) {
                    Text(t("اكتب اسم القائمة", "Playlist name"), color = kMuted, fontSize = 15.sp, fontFamily = Tajawal)
                }
                BasicTextField(
                    value = text,
                    onValueChange = { text = it.take(40) },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(
                        color = kInk, fontSize = 15.sp, fontFamily = Tajawal,
                        textDirection = androidx.compose.ui.text.style.TextDirection.Rtl,
                    ),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(kInk),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
            if (suggestion.isNotEmpty() && text.isEmpty()) {
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier.clip(RoundedCornerShape(14.dp)).background(kPill)
                        .clickable { text = suggestion }.padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        t("استخدم الاسم المقترح: ", "Use suggested: ") + suggestion,
                        color = kMuted, fontSize = 12.sp, fontFamily = Tajawal,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Box(
                    Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(16.dp)).background(kCard2)
                        .clickable { onCancel() },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(t("إلغاء", "Cancel"), color = kMuted, fontSize = 14.sp, fontFamily = Tajawal)
                }
                Box(
                    Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(16.dp))
                        .background(if (ok) kInk else kPill)
                        .clickable(enabled = ok) { if (ok) onConfirm(text.trim()) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(confirmLabel, color = if (ok) kPage else kMuted, fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal)
                }
            }
        }
    }
}

/// تأكيد حذف قائمة.
@Composable
fun ConfirmDialog(title: String, message: String, confirmLabel: String, onCancel: () -> Unit, onConfirm: () -> Unit) {
    Dialog(onDismissRequest = onCancel) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(kCard).padding(16.dp)) {
            Text(title, color = kInk, fontSize = 16.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal)
            Spacer(Modifier.height(8.dp))
            Text(message, color = kMuted, fontSize = 13.sp, fontFamily = Tajawal)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Box(
                    Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(16.dp)).background(kCard2).clickable { onCancel() },
                    contentAlignment = Alignment.Center,
                ) { Text(t("إلغاء", "Cancel"), color = kMuted, fontSize = 14.sp, fontFamily = Tajawal) }
                Box(
                    Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(16.dp)).background(androidx.compose.ui.graphics.Color(0xFFB00020)).clickable { onConfirm() },
                    contentAlignment = Alignment.Center,
                ) { Text(confirmLabel, color = androidx.compose.ui.graphics.Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal) }
            }
        }
    }
}
