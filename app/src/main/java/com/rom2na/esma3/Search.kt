package com.rom2na.esma3

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/// البحث في كل المصادر: يوتيوب + ساوند كلاود + Audius، مع فلتر لكل مصدر.
@Composable
fun SearchScreen(initialQuery: String = "", onPlay: (List<Track>, Int) -> Unit, onLong: (Track) -> Unit, onOpenArtist: (Artist) -> Unit = {}) {
    var q by remember { mutableStateOf("") }
    var filter by remember { mutableIntStateOf(0) }
    var results by remember { mutableStateOf<List<Track>>(emptyList()) }
    var artists by remember { mutableStateOf<List<Artist>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }

    LaunchedEffect(initialQuery) {
        if (initialQuery.isNotEmpty() && initialQuery != q) q = initialQuery
    }

    LaunchedEffect(q, filter) {
        val query = q.trim()
        if (query.length < 2) {
            results = emptyList()
            artists = emptyList()
            searched = false
            loading = false
            return@LaunchedEffect
        }
        delay(650)
        loading = true
        val art = ArrayList<Artist>()
        if (filter == 0 || filter == 1) art.addAll(ArtistsApi.youtubeArtists(query))
        if (filter == 0 || filter == 2) art.addAll(ArtistsApi.soundcloudArtists(query))
        if (filter == 0 || filter == 3) art.addAll(ArtistsApi.audiusArtists(query))
        artists = art
        val out = ArrayList<Track>()
        if (filter == 0 || filter == 1) out.addAll(YouTube.search(query))
        if (filter == 0 || filter == 2) out.addAll(SoundCloud.search(query))
        if (filter == 0 || filter == 3) out.addAll(Audius.search(query))
        results = out
        loading = false
        searched = true
        Logs.add("بحث «$query» (فلتر=$filter) -> ${out.size}")
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(27.dp)).background(kCard).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(kCard2), contentAlignment = Alignment.Center) { IconSearch(kInk) }
            Spacer(Modifier.width(12.dp))
            BasicTextField(
                value = q,
                onValueChange = { q = it },
                singleLine = true,
                textStyle = TextStyle(color = kInk, fontSize = 14.sp, fontFamily = Tajawal),
                cursorBrush = SolidColor(kInk),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    if (q.isEmpty()) {
                        Text(t("اسم أغنية أو فنان", "Song or artist"), color = kMuted, fontSize = 14.sp, fontFamily = Tajawal)
                    }
                    inner()
                },
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(t("الكل", "All"), "YouTube", "SoundCloud", "Audius").forEachIndexed { i, label ->
                Box(
                    Modifier.clip(RoundedCornerShape(16.dp))
                        .background(if (filter == i) kInk else kCard2)
                        .clickable { filter = i }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    Text(label, color = if (filter == i) kPage else kMuted, fontSize = 12.sp, fontFamily = Tajawal)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        when {
            loading -> Text(t("بيدوّر...", "Searching..."), color = kMuted, fontSize = 13.sp, fontFamily = Tajawal)
            searched && results.isEmpty() -> Text(t("مفيش نتايج. جرّب اسم تاني.", "No results. Try another name."), color = kMuted, fontSize = 13.sp, fontFamily = Tajawal)
            else -> LazyColumn {
                if (artists.isNotEmpty()) {
                    item { ArtistRow(artists) { onOpenArtist(it) } }
                }
                items(results) { tr ->
                    TrackRow(
                        tr,
                        onPlay = { onPlay(results, results.indexOf(tr)) },
                        onFavChanged = {},
                        onLong = { onLong(tr) },
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}
