package com.rom2na.esma3

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/* ===================== الثيم: نظام / داكن / فاتح ===================== */
object Theme {
    var mode by mutableStateOf("system")
    var systemDark by mutableStateOf(true)
    val dark: Boolean get() = when (mode) {
        "dark" -> true
        "light" -> false
        else -> systemDark
    }

    fun load() {
        mode = Store.theme()
    }

    fun set(m: String) {
        mode = m
        Store.setTheme(m)
    }
}

val kPage: Color get() = if (Theme.dark) Color(0xFF0F0F0F) else Color(0xFFF1F1F1)
val kCard: Color get() = if (Theme.dark) Color(0xFF161616) else Color(0xFFFFFFFF)
val kCard2: Color get() = if (Theme.dark) Color(0xFF1C1C1C) else Color(0xFFE8E8E8)
val kInk: Color get() = if (Theme.dark) Color(0xFFEFEFEF) else Color(0xFF111111)
val kMuted: Color get() = if (Theme.dark) Color(0xFF9A9A9A) else Color(0xFF6E6E6E)
val kPill: Color get() = if (Theme.dark) Color(0xFF272727) else Color(0xFFEFEFEF)
val kNav = Color(0xFF161616)
val kNavPill = Color(0xFF272727)
val kNavStroke = Color(0xFF8C8C8C)
val kNavStrokeOn = Color(0xFFEFEFEF)

val Tajawal = FontFamily(
    Font(R.font.tajawal_regular, FontWeight.Normal),
    Font(R.font.tajawal_medium, FontWeight.Medium),
    Font(R.font.tajawal_bold, FontWeight.Bold),
)

object Logs {
    private val lines = mutableListOf<String>()
    fun add(msg: String) {
        synchronized(lines) {
            val t = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())
            lines.add("$t  $msg")
            if (lines.size > 200) lines.removeAt(0)
        }
    }
    fun snapshot(): List<String> = synchronized(lines) { lines.toList() }
}

object PlayerConn {
    private var controller: MediaController? = null
    private var started = false
    val player: MediaController? get() = controller

    fun connect(ctx: Context) {
        if (started) return
        started = true
        try {
            val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
            val f = MediaController.Builder(ctx.applicationContext, token).buildAsync()
            f.addListener({
                try {
                    controller = f.get()
                    Logs.add("المشغل اتوصل")
                } catch (t: Throwable) {
                    Logs.add("المشغل مش متاح: ${t.message}")
                }
            }, ContextCompat.getMainExecutor(ctx))
        } catch (t: Throwable) {
            Logs.add("اتصال المشغل فشل: ${t.message}")
        }
    }

    @Volatile
    var isVideo = false
        private set

    @Volatile
    var currentTrack: Track? = null
        private set

    /// تشغيل أغنية واحدة: يوتيوب/ساوند كلاود بيتحلّوا بـyt-dlp على الجهاز.
    fun play(ctx: Context, t: Track, video: Boolean = false) {
        val c = controller
        if (c == null) {
            Logs.add("المشغل لسه مش جاهز")
            return
        }
        DlState.scope.launch {
            val url: String? = when {
                t.localPath.isNotEmpty() -> t.localPath
                t.source == "youtube" -> {
                    // NewPipeExtractor الأول (بيتعامل مع PO token)، وبعده yt-dlp، وأخيرًا Piped
                    val viaNp = Np.stream(t.webUrl, video)
                    viaNp
                        ?: YtDlp.mediaUrl(ctx.applicationContext, t.webUrl, video)
                        ?: YouTube.streamUrl(t.id.removePrefix("yt:"))
                }
                t.source == "soundcloud" -> {
                    val direct = if (video) null else SoundCloud.streamUrl(t.id.removePrefix("sc:"))
                    direct ?: YtDlp.mediaUrl(ctx.applicationContext, t.webUrl, video)
                }
                else -> Audius.streamUrl(t.id)
            }
            withContext(Dispatchers.Main) {
                if (url.isNullOrEmpty()) {
                    Logs.add("تعذّر تشغيل «${t.title}» — المصدر مردّش رابط")
                    isVideo = false
                    return@withContext
                }
                isVideo = video && t.source != "audius"
                currentTrack = t
                val item = MediaItem.Builder()
                    .setUri(Uri.parse(url))
                    .setMediaId(t.id)
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(t.title)
                            .setArtist(t.artist)
                            .setArtworkUri(if (t.thumb.isNotEmpty()) Uri.parse(t.thumb) else null)
                            .build()
                    )
                    .build()
                c.setMediaItem(item)
                c.prepare()
                c.play()
                Store.addRecent(t)
            }
        }
    }

    /// تشغيل من قائمة: لو الأغنية محتاجة استخراج بنشغّلها لوحدها، وإلا بنحط القائمة كلها.
    fun playList(ctx: Context, list: List<Track>, index: Int) {
        val c = controller
        if (c == null) {
            Logs.add("المشغل لسه مش جاهز")
            return
        }
        val tapped = list.getOrNull(index) ?: return
        val needsExtract = tapped.localPath.isEmpty() && (tapped.source == "youtube" || tapped.source == "soundcloud")
        if (needsExtract) {
            play(ctx, tapped, video = tapped.source == "youtube")
            return
        }
        val direct = list.filter { it.localPath.isNotEmpty() || it.source == "audius" }
        val idx = direct.indexOfFirst { it.id == tapped.id }.coerceAtLeast(0)
        if (direct.isEmpty()) {
            play(ctx, tapped)
            return
        }
        val items = direct.map { t ->
            MediaItem.Builder()
                .setUri(if (t.localPath.isNotEmpty()) Uri.parse(t.localPath) else Uri.parse(Audius.streamUrl(t.id)))
                .setMediaId(t.id)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(t.title)
                        .setArtist(t.artist)
                        .setArtworkUri(if (t.thumb.isNotEmpty()) Uri.parse(t.thumb) else null)
                        .build()
                )
                .build()
        }
        isVideo = false
        currentTrack = tapped
        c.setMediaItems(items, idx, 0L)
        c.prepare()
        c.play()
        Store.addRecent(tapped)
    }

    fun toggle() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else c.play()
    }

    fun next() { controller?.seekToNextMediaItem() }
    fun prev() { controller?.seekToPreviousMediaItem() }
    fun seekTo(ms: Long) { controller?.seekTo(ms) }
    fun setRepeat(mode: Int) { controller?.repeatMode = mode }
    fun setShuffle(on: Boolean) { controller?.shuffleModeEnabled = on }
}

class MainActivity : ComponentActivity() {
    /// إذن قراءة الصوت (للمكتبة والتنزيلات) — بنطلبه وقت الحاجة بس.
    fun askAudioPermission() {
        val perms = ArrayList<String>()
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            perms.add(android.Manifest.permission.READ_MEDIA_AUDIO)
            perms.add(android.Manifest.permission.POST_NOTIFICATIONS)
        } else {
            perms.add(android.Manifest.permission.READ_EXTERNAL_STORAGE)
            perms.add(android.Manifest.permission.POST_NOTIFICATIONS)
            if (android.os.Build.VERSION.SDK_INT < 29) perms.add(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        val missing = perms.filter { checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) {
            try {
                requestPermissions(missing.toTypedArray(), 77)
            } catch (t: Throwable) {
                Logs.add("طلب الإذن فشل: ${t.message}")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Logs.add("app start")
        Store.init(this)
        Shot.capsule = intent?.getStringExtra("shot") == "capsule"
        Lang.set(Store.lang())
        PlayerConn.connect(this)
        Thread { YtDlp.init(this) }.start()
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides if (Lang.isAr()) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                Box(Modifier.fillMaxSize().background(kPage)) { Rom2naApp() }
            }
        }
    }
}

@Composable
fun Rom2naApp() {
    val ctx = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    var overlay by remember { mutableIntStateOf(0) }
    var tick by remember { mutableIntStateOf(0) }
    var trending by remember { mutableStateOf<List<Track>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var openPlaylist by remember { mutableStateOf("") }
    var addTrack by remember { mutableStateOf<Track?>(null) }
    var presetQuery by remember { mutableStateOf("") }
    var openArtist by remember { mutableStateOf<Artist?>(null) }
    var artistFromPlayer by remember { mutableStateOf(false) }
    val sysDark = androidx.compose.foundation.isSystemInDarkTheme()
    SideEffect { Theme.systemDark = sysDark }
    LaunchedEffect(Unit) { Theme.load() }
    LaunchedEffect(Theme.dark) {
        (ctx as? android.app.Activity)?.window?.let { w ->
            w.statusBarColor = if (Theme.dark) 0xFF0F0F0F.toInt() else 0xFFF1F1F1.toInt()
            w.navigationBarColor = w.statusBarColor
            try {
                androidx.core.view.WindowCompat.getInsetsController(w, w.decorView).isAppearanceLightStatusBars = !Theme.dark
            } catch (_: Throwable) {
            }
        }
    }
    var lastBack by remember { mutableStateOf(0L) }

    BackHandler {
        when {
            addTrack != null -> addTrack = null
            overlay == 4 -> overlay = 3
            overlay == 5 -> overlay = if (artistFromPlayer) 1 else 0
            overlay != 0 -> overlay = 0
            tab != 0 -> tab = 0
            else -> {
                val now = System.currentTimeMillis()
                if (now - lastBack < 2000L) (ctx as? android.app.Activity)?.finish()
                else {
                    lastBack = now
                    Toast.makeText(ctx, t("اضغط تاني للخروج", "Press again to exit"), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        if (Shot.capsule) {
            presetQuery = "amr diab"
            tab = 1
        }
        trending = ArtistsApi.freshArabic()
        loading = false
    }

    val controller = PlayerConn.player
    var playing by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf<String?>(null) }
    var artist by remember { mutableStateOf("") }
    var art by remember { mutableStateOf("") }

    LaunchedEffect(controller, tick) {
        if (controller != null) {
            while (true) {
                playing = controller.isPlaying
                val md = controller.currentMediaItem?.mediaMetadata
                title = md?.title?.toString()
                artist = md?.artist?.toString() ?: ""
                art = md?.artworkUri?.toString() ?: ""
                delay(700)
            }
        }
    }

    when (overlay) {
        1 -> { PlayerScreen(onClose = { overlay = 0 }, onChanged = { tick++ }); return }
        2 -> { DownloadsScreen(onBack = { overlay = 0 }, onPlay = { l, i -> PlayerConn.playList(ctx, l, i); tick++ }); return }
        3 -> { LibraryScreen(onBack = { overlay = 0 }, onPlay = { l, i -> PlayerConn.playList(ctx, l, i); tick++ }, onOpenPlaylist = { n -> openPlaylist = n; overlay = 4 }); return }
        4 -> { PlaylistScreen(openPlaylist, onBack = { overlay = 3 }, onPlay = { l, i -> PlayerConn.playList(ctx, l, i); tick++ }); return }
        5 -> {
            val ar = openArtist
            if (ar != null) {
                ArtistScreen(ar, onBack = { overlay = 1 }, onPlay = { l, i -> PlayerConn.playList(ctx, l, i); tick++ }, onLong = { addTrack = it })
                return
            }
        }
    }

    val addT = addTrack
    if (addT != null) {
        AddToPlaylistDialog(addT) { addTrack = null }
        return
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> HomeScreen(trending, loading, onOpen = { overlay = it }, onPlay = { list, i -> PlayerConn.playList(ctx, list, i); tick++ }, onLong = { addTrack = it }, onCategory = { presetQuery = it; tab = 1 })
                1 -> SearchScreen(initialQuery = presetQuery, onPlay = { list, i -> PlayerConn.playList(ctx, list, i); tick++ }, onLong = { addTrack = it }, onOpenArtist = { openArtist = it; overlay = 5 })
                2 -> SettingsScreen()
                else -> AboutScreen()
            }
        }
        if (title != null) {
            MiniPlayer(title ?: "", artist, art, playing, onOpen = { overlay = 1 }, onToggle = { PlayerConn.toggle(); tick++ })
        }
        NavBar(tab) { tab = it }
    }
}

@Composable
fun HomeScreen(trending: List<Track>, loading: Boolean, onOpen: (Int) -> Unit, onPlay: (List<Track>, Int) -> Unit, onLong: (Track) -> Unit, onCategory: (String) -> Unit) {
    var favs by remember { mutableStateOf(Store.favorites()) }
    var recent by remember { mutableStateOf(Store.recent()) }
    var downloads by remember { mutableStateOf(Store.downloads()) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 24.dp),
    ) {
        item {
            Column(Modifier.fillMaxWidth()) {
                Text(
                    "ROM2NA MUSIC", color = kInk, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                    fontFamily = Tajawal, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Start, style = TextStyle(textDirection = TextDirection.Ltr),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    t("موسيقى مرخّصة، تشغيل على جهازك", "Licensed music, on your device"), color = kMuted, fontSize = 12.sp, fontFamily = Tajawal,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Start,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.clip(RoundedCornerShape(16.dp)).background(kCard2).clickable { onOpen(2) }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    ) { Text(t("التنزيلات", "Downloads"), color = kInk, fontSize = 12.sp, fontFamily = Tajawal) }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier.clip(RoundedCornerShape(16.dp)).background(kCard2).clickable { onOpen(3) }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    ) { Text(t("المكتبة", "Library"), color = kInk, fontSize = 12.sp, fontFamily = Tajawal) }
                }
                Spacer(Modifier.height(12.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(
                        t("مصري", "Egyptian"),
                        t("راب مصري", "Egyptian rap"),
                        t("مهرجانات", "Mahraganat"),
                        t("طرب", "Tarab"),
                        t("قرآن", "Quran"),
                        t("أذكار", "Adhkar"),
                        t("أطفال", "Kids"),
                    )) { cat ->
                        Box(
                            Modifier.clip(RoundedCornerShape(18.dp)).background(kCard2)
                                .clickable { onCategory(cat) }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(cat, color = kInk, fontSize = 12.sp, fontFamily = Tajawal)
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }
        if (recent.isNotEmpty()) {
            item { SectionTitle(t("اتشغلت مؤخرًا", "Recently played")) }
            items(recent.take(6)) { t ->
                TrackRow(t, onPlay = { onPlay(recent, recent.indexOf(t)) }, onFavChanged = { favs = Store.favorites() }, onLong = { onLong(t) })
                Spacer(Modifier.height(8.dp))
            }
        }
        item { SectionTitle(t("مقترحة — الأحدث أولاً", "Suggested - newest first")) }
        if (loading) {
            item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { Text(t("بنجيب الموسيقى...", "Loading music..."), color = kMuted, fontSize = 13.sp, fontFamily = Tajawal) } }
        } else if (trending.isEmpty()) {
            item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { Text(t("مفيش نتايج. اتأكد من النت وجرّب تاني.", "No results. Check your connection and try again."), color = kMuted, fontSize = 13.sp, fontFamily = Tajawal) } }
        } else {
            items(trending) { t ->
                TrackRow(t, onPlay = { onPlay(trending, trending.indexOf(t)) }, onFavChanged = { favs = Store.favorites() }, onLong = { onLong(t) })
                Spacer(Modifier.height(8.dp))
            }
        }
        if (favs.isNotEmpty()) {
            item { SectionTitle(t("المفضلة", "Favorites")) }
            items(favs.take(6)) { t ->
                TrackRow(t, onPlay = { onPlay(favs, favs.indexOf(t)) }, onFavChanged = { favs = Store.favorites() }, onLong = { onLong(t) })
                Spacer(Modifier.height(8.dp))
            }
        }
        if (downloads.isNotEmpty()) {
            item { SectionTitle(t("أحدث التنزيلات", "Latest downloads")) }
            items(downloads.take(6)) { t ->
                TrackRow(t, onPlay = { onPlay(downloads, downloads.indexOf(t)) }, onFavChanged = { favs = Store.favorites() }, onLong = { onLong(t) })
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text,
        color = kInk,
        fontSize = 16.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = Tajawal,
        modifier = Modifier.padding(top = 12.dp, bottom = 10.dp),
    )
}

@Composable
fun SearchScreenLegacy(onPlay: (List<Track>, Int) -> Unit, onLong: (Track) -> Unit) {
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Track>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current

    fun run() {
        val query = q.trim()
        if (query.length < 2) return
        loading = true
        scope.launch {
            results = Audius.search(query)
            loading = false
            searched = true
            if (results.isEmpty()) Toast.makeText(ctx, t("مفيش نتايج للبحث ده", "No results for that search"), Toast.LENGTH_SHORT).show()
        }
    }

    // بحث تلقائي بعد ما المستخدم يوقف كتابة
    LaunchedEffect(q) {
        val query = q.trim()
        if (query.length < 2) {
            results = emptyList()
            searched = false
            loading = false
            return@LaunchedEffect
        }
        delay(700)
        loading = true
        results = Audius.search(query)
        loading = false
        searched = true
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
                    if (q.isEmpty()) Text(t("اسم أغنية أو فنان أو ألبوم", "Song, artist or album"), color = kMuted, fontSize = 14.sp, fontFamily = Tajawal)
                    inner()
                },
            )
            Box(Modifier.size(36.dp).clip(CircleShape).background(kCard2).clickable { run() }, contentAlignment = Alignment.Center) { IconSearch(kInk) }
        }
        Spacer(Modifier.height(14.dp))
        Text(t("المصدر: Audius (موسيقى مفتوحة ومرخّصة)", "Source: Audius (open, licensed music)"), color = kMuted, fontSize = 11.sp, fontFamily = Tajawal)
        Spacer(Modifier.height(10.dp))
        when {
            loading -> Text(t("بيدوّر...", "Searching..."), color = kMuted, fontSize = 13.sp, fontFamily = Tajawal)
            searched && results.isEmpty() -> Text(t("مفيش نتايج. جرّب اسم تاني.", "No results. Try another name."), color = kMuted, fontSize = 13.sp, fontFamily = Tajawal)
            else -> LazyColumn {
                items(results) { t ->
                    TrackRow(t, onPlay = { onPlay(results, results.indexOf(t)) }, onFavChanged = {}, onLong = { onLong(t) })
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
fun PlayerScreen(onClose: () -> Unit, onChanged: () -> Unit) {
    val c = PlayerConn.player
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var artist by remember { mutableStateOf("") }
    var art by remember { mutableStateOf("") }

    LaunchedEffect(c) {
        if (c != null) {
            while (true) {
                pos = c.currentPosition.coerceAtLeast(0L)
                dur = c.duration.coerceAtLeast(0L)
                playing = c.isPlaying
                val md = c.currentMediaItem?.mediaMetadata
                title = md?.title?.toString() ?: ""
                artist = md?.artist?.toString() ?: ""
                art = md?.artworkUri?.toString() ?: ""
                delay(500)
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(kCard2).clickable { onClose() }, contentAlignment = Alignment.Center) { IconChevron(kInk) }
            Spacer(Modifier.weight(1f))
            Text(t("بيتشغّل الآن", "Now playing"), color = kMuted, fontSize = 12.sp, fontFamily = Tajawal)
        }
        Spacer(Modifier.height(24.dp))
        var videoOn by remember { mutableStateOf(true) }
        val isVideoNow = PlayerConn.isVideo
        if (isVideoNow && videoOn && c != null) {
            androidx.compose.ui.viewinterop.AndroidView(
                factory = { cx ->
                    androidx.media3.ui.PlayerView(cx).apply {
                        player = c
                        useController = false
                        setShowBuffering(androidx.media3.ui.PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    }
                },
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(20.dp)).background(kCard),
            )
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier.clip(RoundedCornerShape(16.dp)).background(kCard2).clickable { videoOn = false }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) { Text(t("صوت بس", "Audio only"), color = kInk, fontSize = 12.sp, fontFamily = Tajawal) }
        } else {
            AsyncImage(
                model = art,
                contentDescription = null,
                modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(28.dp)).background(kCard),
            )
            if (isVideoNow) {
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier.clip(RoundedCornerShape(16.dp)).background(kCard2).clickable { videoOn = true }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) { Text(t("عرض الفيديو", "Show video"), color = kInk, fontSize = 12.sp, fontFamily = Tajawal) }
            }
        }
        Spacer(Modifier.height(22.dp))
        Text(title, color = kInk, fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        Text(artist, color = kMuted, fontSize = 13.sp, fontFamily = Tajawal, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Slider(
            value = if (dur > 0) (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f) else 0f,
            onValueChange = { v -> if (dur > 0) { PlayerConn.seekTo((v * dur).toLong()); onChanged() } },
            colors = SliderDefaults.colors(thumbColor = kInk, activeTrackColor = kInk, inactiveTrackColor = Color(0xFF333333)),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(fmt(pos), color = kMuted, fontSize = 11.sp, fontFamily = Tajawal)
            Text(fmt(dur), color = kMuted, fontSize = 11.sp, fontFamily = Tajawal)
        }
        Spacer(Modifier.height(6.dp))
        VolumeRow()
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(34.dp)).background(kCard).padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(44.dp).clickable { PlayerConn.setShuffle(true); onChanged() }, contentAlignment = Alignment.Center) { IconShuffle(kMuted) }
            Box(Modifier.size(44.dp).clickable { PlayerConn.prev(); onChanged() }, contentAlignment = Alignment.Center) { IconPrev(kInk) }
            Box(Modifier.size(62.dp).clip(CircleShape).background(kPill).clickable { PlayerConn.toggle(); onChanged() }, contentAlignment = Alignment.Center) {
                if (playing) IconPause(kInk) else IconPlay(kInk, 26.dp)
            }
            Box(Modifier.size(44.dp).clickable { PlayerConn.next(); onChanged() }, contentAlignment = Alignment.Center) { IconNext(kInk) }
            Box(Modifier.size(44.dp).clickable { PlayerConn.setRepeat(androidx.media3.common.Player.REPEAT_MODE_ALL); onChanged() }, contentAlignment = Alignment.Center) { IconRepeat(kMuted) }
        }
    }
}

fun fmt(ms: Long): String {
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}

@Composable
fun VolumeRow() {
    val ctx = LocalContext.current
    val am = remember { ctx.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager }
    var vol by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        vol = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC).toFloat() / max
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconVolume(kMuted)
        Spacer(Modifier.width(8.dp))
        Slider(
            value = vol,
            onValueChange = { v ->
                vol = v
                val max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, (v * max).toInt().coerceIn(0, max), 0)
            },
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(thumbColor = kInk, activeTrackColor = kInk, inactiveTrackColor = Color(0xFF333333)),
        )
    }
}

@Composable
fun TrackArt(t: Track, size: Dp) {
    var url by remember(t.id) { mutableStateOf(t.thumb) }
    var tried by remember(t.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Box(Modifier.size(size).clip(CircleShape).background(kCard2), contentAlignment = Alignment.Center) {
        IconNote(kMuted, size * 0.38f)
        if (url.isNotEmpty()) {
            AsyncImage(
                model = url, contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                onState = { st ->
                    if (st is coil.compose.AsyncImagePainter.State.Error && !tried && t.source == "audius") {
                        tried = true
                        scope.launch {
                            val fresh = Audius.refreshArt(t.id)
                            if (!fresh.isNullOrEmpty()) {
                                url = fresh
                                Store.setThumb(t.id, fresh)
                            }
                        }
                    }
                },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackRow(t: Track, onPlay: () -> Unit, onFavChanged: () -> Unit, onLong: () -> Unit = {}) {
    val ctx = LocalContext.current
    var fav by remember { mutableStateOf(Store.isFavorite(t.id)) }
    val dl = DlState.progress[t.id]
    var askDl by remember { mutableStateOf(false) }
    val srcLabel = when (t.source) {
        "youtube" -> "YouTube"
        "soundcloud" -> "SoundCloud"
        "device" -> t("الجهاز", "Device")
        else -> "Audius"
    }
    Row(
        Modifier
            .fillMaxWidth()
            .height(76.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(kCard)
            .combinedClickable(onClick = { onPlay() }, onLongClick = { onLong() })
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrackArt(t, 48.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
            Text(
                t.title, color = kInk, fontSize = 15.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal,
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Start,
                style = TextStyle(textDirection = if (Lang.isAr()) TextDirection.Rtl else TextDirection.Ltr),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(3.dp))
            Text(
                t.artist + " · " + srcLabel, color = kMuted, fontSize = 11.sp, fontFamily = Tajawal,
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Start,
                style = TextStyle(textDirection = if (Lang.isAr()) TextDirection.Rtl else TextDirection.Ltr),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.width(6.dp))
        if (t.downloadable) {
            Row(
                Modifier
                    .height(30.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(kCard2)
                    .clickable { if (dl == null || dl == -1) askDl = true }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when {
                    dl == null -> {
                        Text(t("نزّل", "Get"), color = kInk, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal)
                        Spacer(Modifier.width(3.dp))
                        IconChevronDown(kMuted)
                    }
                    dl == -1 -> {
                        Text(t("نزّل", "Get"), color = Color(0xFFB00020), fontSize = 11.5.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal)
                        Spacer(Modifier.width(3.dp))
                        IconChevronDown(Color(0xFFB00020))
                    }
                    dl >= 100 -> IconCheck(kInk)
                    else -> Text("$dl%", color = kMuted, fontSize = 10.sp, fontFamily = Tajawal)
                }
                LaunchedEffect(Unit) {
                    if (Shot.capsule && !Shot.used) {
                        Shot.used = true
                        askDl = true
                    }
                }
                if (askDl) {
                    DownloadCapsule(
                        onAudio = {
                            askDl = false
                            startDownloadAny(ctx, t, false)
                        },
                        onVideo = {
                            askDl = false
                            startDownloadAny(ctx, t, true)
                        },
                        onDismiss = { askDl = false },
                    )
                }
            }
            Spacer(Modifier.width(4.dp))
        }
        Box(
            Modifier.size(32.dp).clip(CircleShape).background(kCard2).clickable {
                Store.toggleFavorite(t)
                fav = Store.isFavorite(t.id)
                onFavChanged()
                Toast.makeText(ctx, if (fav) t("اتضافت للمفضلة", "Added to favorites") else t("اتشالت من المفضلة", "Removed from favorites"), Toast.LENGTH_SHORT).show()
            },
            contentAlignment = Alignment.Center,
        ) { IconHeart(if (fav) kInk else kMuted) }
    }
}

@Composable
fun MiniPlayer(title: String, artist: String, art: String, playing: Boolean, onOpen: () -> Unit, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 18.dp, bottom = 10.dp)
            .height(64.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(kCard)
            .clickable { onOpen() }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(kCard2), contentAlignment = Alignment.Center) {
            IconNote(kMuted, 17.dp)
            if (art.isNotEmpty()) AsyncImage(
                model = art, contentDescription = null,
                modifier = Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
            Text(title, color = kInk, fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(textDirection = if (Lang.isAr()) TextDirection.Rtl else TextDirection.Ltr))
            Text(artist, color = kMuted, fontSize = 11.sp, fontFamily = Tajawal, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(10.dp))
        Box(Modifier.size(40.dp).clip(CircleShape).background(kCard2).clickable { onToggle() }, contentAlignment = Alignment.Center) {
            if (playing) IconPause(kInk) else IconPlay(kInk)
        }
    }
}

@Composable
fun SectionLabel(text: String) {
    Text(text, color = kMuted, fontSize = 13.sp, fontFamily = Tajawal, modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 8.dp))
}

@Composable
fun SettingRow(title: String, subtitle: String?, trailing: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(64.dp).padding(bottom = 10.dp).clip(RoundedCornerShape(24.dp)).background(kCard).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(kPill), contentAlignment = Alignment.Center) {
            Box(Modifier.size(16.dp).clip(CircleShape).background(kMuted))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
            Text(title, color = kInk, fontSize = 15.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal)
            if (subtitle != null) Text(subtitle, color = kMuted, fontSize = 11.sp, fontFamily = Tajawal)
        }
        Spacer(Modifier.width(10.dp))
        trailing()
    }
}

@Composable
fun SwitchPill(on: Boolean, onChange: (Boolean) -> Unit) {
    Box(
        Modifier
            .size(width = 46.dp, height = 26.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(if (on) Color(0xFFBDBDBD) else kPill)
            .clickable { onChange(!on) }
            .padding(3.dp),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.size(20.dp).clip(CircleShape).background(if (on) kInk else kMuted))
    }
}

@Composable
fun AboutScreen() {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        Spacer(Modifier.height(10.dp))
        Text(t("عني", "About"), color = kInk, fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal)
        Text("ROM2NA MUSIC", color = kMuted, fontSize = 13.sp, fontFamily = Tajawal)
        Spacer(Modifier.height(16.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(kCard).padding(16.dp)) {
            InfoRow(t("الإصدار", "Version"), "1.0.0")
            InfoRow(t("المصدر", "Source"), t("يوتيوب + ساوند كلاود + Audius", "YouTube + SoundCloud + Audius"))
            InfoRow(t("التشغيل", "Playback"), "Media3 / ExoPlayer")
        }
        Spacer(Modifier.height(16.dp))
        Text(t("سجل التشخيص", "Diagnostics log"), color = kMuted, fontSize = 13.sp, fontFamily = Tajawal)
        Spacer(Modifier.height(8.dp))
        val ctx = LocalContext.current
        Box(
            Modifier.clip(RoundedCornerShape(16.dp)).background(kCard2).clickable {
                try {
                    val text = Logs.snapshot().joinToString("\n")
                    val i = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(android.content.Intent.EXTRA_SUBJECT, "ROM2NA MUSIC log")
                        putExtra(android.content.Intent.EXTRA_TEXT, text)
                    }
                    ctx.startActivity(android.content.Intent.createChooser(i, t("شارك السجل", "Share log")))
                } catch (e: Exception) {
                    Logs.add("مشاركة السجل فشلت: ${e.message}")
                }
            }.padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Text(t("مشاركة السجل", "Share log"), color = kInk, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal)
        }
        Spacer(Modifier.height(8.dp))
        Spacer(Modifier.height(8.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(kCard).padding(12.dp)) {
            Logs.snapshot().takeLast(14).forEach {
                Text(it, color = kMuted, fontSize = 10.sp, fontFamily = Tajawal, modifier = Modifier.fillMaxWidth())
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Text(label, color = kInk, fontSize = 14.sp, fontFamily = Tajawal)
        Spacer(Modifier.weight(1f))
        Text(value, color = kMuted, fontSize = 13.sp, fontFamily = Tajawal)
    }
}
