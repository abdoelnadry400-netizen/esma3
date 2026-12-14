package com.rom2na.esma3

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

/// فنان/قناة من أي مصدر.
data class Artist(
    val id: String,
    val name: String,
    val thumb: String,
    val source: String,
)

@Composable
fun ArtistRow(artists: List<Artist>, onOpen: (Artist) -> Unit) {
    if (artists.isEmpty()) return
    Column(Modifier.fillMaxWidth()) {
        Text(
            t("فنانون وقنوات", "Artists and channels"),
            color = kInk, fontSize = 15.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal,
            modifier = Modifier.padding(top = 6.dp, bottom = 8.dp),
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(artists) { a ->
                Column(
                    Modifier.width(84.dp).clickable { onOpen(a) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    AsyncImage(
                        model = a.thumb,
                        contentDescription = null,
                        modifier = Modifier.size(72.dp).clip(CircleShape).background(kCard2),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        a.name, color = kInk, fontSize = 11.sp, fontFamily = Tajawal,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
fun ArtistScreen(artist: Artist, onBack: () -> Unit, onPlay: (List<Track>, Int) -> Unit, onLong: (Track) -> Unit) {
    var tracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(artist.id) {
        loading = true
        tracks = when (artist.source) {
            "youtube" -> ArtistsApi.youtubeChannelTracks(artist.id, artist.name)
            "soundcloud" -> ArtistsApi.soundcloudUserTracks(artist.id)
            else -> ArtistsApi.audiusUserTracks(artist.id)
        }
        loading = false
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        TopBar(artist.name, onBack)
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = artist.thumb,
                contentDescription = null,
                modifier = Modifier.size(56.dp).clip(CircleShape).background(kCard2),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(artist.name, color = kInk, fontSize = 16.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    when (artist.source) {
                        "youtube" -> "YouTube"
                        "soundcloud" -> "SoundCloud"
                        else -> "Audius"
                    },
                    color = kMuted, fontSize = 11.sp, fontFamily = Tajawal,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(t("الأحدث أولاً", "Newest first"), color = kMuted, fontSize = 11.sp, fontFamily = Tajawal)
        Spacer(Modifier.height(8.dp))
        when {
            loading -> Text(t("بنجيب أغانيه...", "Loading tracks..."), color = kMuted, fontSize = 13.sp, fontFamily = Tajawal)
            tracks.isEmpty() -> Text(t("مفيش أغاني ظاهرة للفنان ده.", "No tracks found for this artist."), color = kMuted, fontSize = 13.sp, fontFamily = Tajawal)
            else -> androidx.compose.foundation.lazy.LazyColumn {
                items(tracks) { tr ->
                    TrackRow(
                        tr,
                        onPlay = { onPlay(tracks, tracks.indexOf(tr)) },
                        onFavChanged = {},
                        onLong = { onLong(tr) },
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}
