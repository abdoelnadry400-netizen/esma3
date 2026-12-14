package com.rom2na.esma3

import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

// ===== الألوان من تصميم المستخدم =====
val kPage = Color(0xFF0F0F0F)
val kCard = Color(0xFF161616)
val kCard2 = Color(0xFF1C1C1C)
val kInk = Color(0xFFF5F5F5)
val kMuted = Color(0xFF9A9A9A)
val kPill = Color(0xFF2A2A2A)
val kNav = Color(0xFF161616)
val kNavPill = Color(0xFF272727)
val kNavStroke = Color(0xFF8C8C8C)
val kNavStrokeOn = Color(0xFFEFEFEF)

val Tajawal = FontFamily(
    Font(R.font.tajawal_regular, FontWeight.Normal),
    Font(R.font.tajawal_medium, FontWeight.Medium),
    Font(R.font.tajawal_bold, FontWeight.Bold),
)

/// سجل بسيط داخل التطبيق (بيتعرض في شاشة «عني»).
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

/// مشغل الصوت (Media3/ExoPlayer).
object Playback {
    private var player: ExoPlayer? = null

    fun init(ctx: Context) {
        if (player == null) {
            try {
                player = ExoPlayer.Builder(ctx.applicationContext).build()
                Logs.add("exoplayer جاهز")
            } catch (t: Throwable) {
                Logs.add("exoplayer فشل: ${t.message}")
            }
        }
    }

    fun play(url: String): Boolean {
        val p = player ?: return false
        return try {
            p.setMediaItem(MediaItem.fromUri(url))
            p.prepare()
            p.play()
            true
        } catch (t: Throwable) {
            Logs.add("تشغيل فشل: ${t.message}")
            false
        }
    }
}

/// استخراج رابط الصوت على الجهاز بـyt-dlp (youtubedl-android).
object YtDlp {
    private var ready = false

    private fun ensure(ctx: Context): Boolean {
        if (ready) return true
        return try {
            YoutubeDL.getInstance().init(ctx.applicationContext)
            ready = true
            Logs.add("yt-dlp جاهز")
            true
        } catch (t: Throwable) {
            Logs.add("yt-dlp تهيئة فشلت: ${t.message}")
            false
        }
    }

    suspend fun extract(ctx: Context, id: String): String? = withContext(Dispatchers.IO) {
        if (!ensure(ctx)) return@withContext null
        try {
            val req = YoutubeDLRequest("https://www.youtube.com/watch?v=$id")
            req.addOption("-f", "bestaudio[ext=m4a]/bestaudio")
            req.addOption("-g")
            req.addOption("--no-playlist")
            req.addOption("--no-warnings")
            req.addOption("--extractor-args", "youtube:player_client=android,ios,tv,web_safari")
            val res = YoutubeDL.getInstance().execute(req) { _, _, _ -> }
            var url = ""
            res.out?.lineSequence()?.forEach { line ->
                val l = line.trim()
                if (l.startsWith("http")) url = l
            }
            if (url.isEmpty()) {
                Logs.add("yt-dlp: مفيش رابط. " + ((res.err ?: "").trim().take(160)))
                null
            } else {
                Logs.add("yt-dlp: رابط صوت تمام")
                url
            }
        } catch (t: Throwable) {
            Logs.add("yt-dlp استخراج فشل: ${t.message}")
            null
        }
    }
}

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val duration: Int,
    val thumb: String,
)

/// مصدر البيانات: Piped API عام (اختُبر بـcurl ورجّع نتايج حقيقية).
object Piped {
    private val hosts = listOf(
        "https://api.piped.private.coffee",
        "https://pipedapi.kavin.rocks",
    )

    suspend fun search(query: String, limit: Int = 20): List<Track> = withContext(Dispatchers.IO) {
        for (host in hosts) {
            try {
                val url = URL("$host/search?q=" + URLEncoder.encode(query, "UTF-8") + "&filter=music_songs")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 12000
                    readTimeout = 12000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "esma3/1.0")
                }
                val code = conn.responseCode
                val body = if (code in 200..299) {
                    conn.inputStream.bufferedReader().use { it.readText() }
                } else {
                    conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                }
                conn.disconnect()
                if (code !in 200..299) {
                    Logs.add("piped $host HTTP $code")
                    continue
                }
                val items = JSONObject(body).optJSONArray("items") ?: continue
                val out = ArrayList<Track>()
                for (i in 0 until items.length()) {
                    val o = items.optJSONObject(i) ?: continue
                    if (o.optString("type") != "stream") continue
                    val u = o.optString("url")
                    val id = if (u.contains("v=")) u.substringAfter("v=") else ""
                    if (id.length != 11) continue
                    out.add(
                        Track(
                            id = id,
                            title = o.optString("title"),
                            artist = o.optString("uploaderName"),
                            duration = o.optInt("duration", 0),
                            thumb = o.optString("thumbnail"),
                        )
                    )
                    if (out.size >= limit) break
                }
                Logs.add("piped $host -> ${out.size} نتايج")
                if (out.isNotEmpty()) return@withContext out
            } catch (e: Exception) {
                Logs.add("piped $host فشل: ${e.message}")
            }
        }
        emptyList()
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Logs.add("app start")
        Playback.init(this)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Box(Modifier.fillMaxSize().background(kPage)) {
                    Esma3App()
                }
            }
        }
    }
}

@Composable
fun Esma3App() {
    var tab by remember { mutableIntStateOf(0) }
    var tracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    var cat by remember { mutableStateOf("الكل") }
    var loading by remember { mutableStateOf(true) }
    var err by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun load(c: String) {
        cat = c
        loading = true
        err = null
        scope.launch {
            val res = Piped.search(c)
            tracks = res
            loading = false
            if (res.isEmpty()) err = "مفيش نتايج. اتأكد من النت وجرّب تاني."
        }
    }

    LaunchedEffect(Unit) { load("الكل") }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> HomeScreen(tracks, loading, err, cat, ::load) { tab = 1 }
                1 -> SearchScreen()
                2 -> SettingsScreen()
                else -> AboutScreen()
            }
        }
        NavBar(tab) { tab = it }
    }
}

/* ===================== الرئيسية ===================== */
@Composable
fun HomeScreen(
    tracks: List<Track>,
    loading: Boolean,
    err: String?,
    cat: String,
    onCat: (String) -> Unit,
    onSearchTab: () -> Unit,
) {
    val cats = listOf("الكل", "هادي", "طرب", "بوب", "تركيز")
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 24.dp),
    ) {
        item {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
                Text("صباح الخير", color = kInk, fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal)
                Text("تحب تسمع إيه النهارده؟", color = kMuted, fontSize = 13.sp, fontFamily = Tajawal)
            }
            Spacer(Modifier.height(12.dp))
            SearchPill(onSearchTab)
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                cats.forEach { c ->
                    val on = c == cat
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(21.dp))
                            .background(if (on) Color(0xFF1F1F1F) else Color.Transparent)
                            .clickable { onCat(c) }
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(
                            c,
                            color = if (on) kInk else kMuted,
                            fontSize = 14.sp,
                            fontFamily = Tajawal,
                            fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }

        val featured = tracks.firstOrNull()
        if (featured != null) {
            item {
                FeaturedCard(featured)
                Spacer(Modifier.height(14.dp))
            }
        }
        if (loading) {
            item {
                Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) {
                    Text("بيدوّر...", color = kMuted, fontSize = 13.sp, fontFamily = Tajawal)
                }
            }
        } else if (err != null) {
            item {
                Box(Modifier.fillMaxWidth().padding(vertical = 30.dp), contentAlignment = Alignment.Center) {
                    Text(err, color = kMuted, fontSize = 13.sp, textAlign = TextAlign.Center, fontFamily = Tajawal)
                }
            }
        } else {
            items(tracks) { t ->
                TrackRow(t)
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
fun SearchPill(onTap: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(RoundedCornerShape(27.dp))
            .background(kCard)
            .clickable { onTap() }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(kCard2), contentAlignment = Alignment.Center) {
            IconSearch(kInk)
        }
        Spacer(Modifier.width(12.dp))
        Text("دوّر على أغنية أو فنان", color = kMuted, fontSize = 14.sp, fontFamily = Tajawal, modifier = Modifier.weight(1f))
    }
}

@Composable
fun FeaturedCard(t: Track) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(140.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(kCard)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VinylDisc(104.dp)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.Center) {
            Text("ألبوم جديد", color = kMuted, fontSize = 11.sp, fontFamily = Tajawal)
            Spacer(Modifier.height(4.dp))
            Text(t.title, color = kInk, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(t.artist, color = kMuted, fontSize = 12.sp, fontFamily = Tajawal, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(12.dp))
        Box(Modifier.size(48.dp).clip(CircleShape).background(kCard2), contentAlignment = Alignment.Center) {
            IconPlay(kInk)
        }
    }
}

@Composable
fun VinylDisc(size: androidx.compose.ui.unit.Dp) {
    Canvas(Modifier.size(size)) {
        val r = this.size.minDimension / 2f
        drawCircle(kCard2, radius = r)
        for (i in 0..3) {
            drawCircle(color = Color(0xFF2C2C2C), radius = r * (0.62f + 0.075f * i), style = Stroke(width = 1f))
        }
        drawCircle(kInk, radius = r * 0.46f)
        drawCircle(kCard, radius = r * 0.11f)
    }
}

@Composable
fun TrackRow(t: Track) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    Row(
        Modifier
            .fillMaxWidth()
            .height(72.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(kCard)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = t.thumb,
            contentDescription = null,
            modifier = Modifier.size(52.dp).clip(CircleShape).background(kCard2),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
            Text(t.title, color = kInk, fontSize = 15.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(t.artist, color = kMuted, fontSize = 12.sp, fontFamily = Tajawal, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(12.dp))
        Box(Modifier.size(42.dp).clip(CircleShape).background(kCard2), contentAlignment = Alignment.Center) { IconDownload(kInk) }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(kCard2)
                .clickable {
                    scope.launch {
                        Toast.makeText(ctx, "بنجهّز الأغنية...", Toast.LENGTH_SHORT).show()
                        val url = YtDlp.extract(ctx, t.id)
                        if (url == null) {
                            Toast.makeText(ctx, "التشغيل مش متاح دلوقتي", Toast.LENGTH_SHORT).show()
                        } else if (!Playback.play(url)) {
                            Toast.makeText(ctx, "التشغيل مش متاح دلوقتي", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) { IconPlay(kInk) }
    }
}

/* ===================== البحث ===================== */
@Composable
fun SearchScreen() {
    var q by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("الكل") }
    var results by remember { mutableStateOf<List<Track>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val filters = listOf("الكل", "أغاني", "ألبومات", "فنانين")

    fun run() {
        if (q.trim().length < 2) return
        loading = true
        err = null
        scope.launch {
            val res = Piped.search(q.trim())
            results = res
            loading = false
            if (res.isEmpty()) err = "مفيش نتايج للبحث ده."
        }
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
                    if (q.isEmpty()) Text("دوّر على أغنية أو فنان", color = kMuted, fontSize = 14.sp, fontFamily = Tajawal)
                    inner()
                },
            )
            Box(Modifier.size(36.dp).clip(CircleShape).background(kCard2).clickable { run() }, contentAlignment = Alignment.Center) { IconSearch(kInk) }
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            filters.forEach { f ->
                val on = f == filter
                Box(
                    Modifier
                        .clip(RoundedCornerShape(21.dp))
                        .background(if (on) Color(0xFF1F1F1F) else Color.Transparent)
                        .clickable { filter = f }
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(f, color = if (on) kInk else kMuted, fontSize = 14.sp, fontFamily = Tajawal, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        if (loading) {
            Text("بيدوّر...", color = kMuted, fontSize = 13.sp, fontFamily = Tajawal)
        } else if (err != null) {
            Text(err!!, color = kMuted, fontSize = 13.sp, fontFamily = Tajawal)
        } else {
            LazyColumn {
                items(results) { t ->
                    TrackRow(t)
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

/* ===================== الإعدادات ===================== */
@Composable
fun SettingsScreen() {
    var hq by remember { mutableStateOf(true) }
    var wifi by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
        horizontalAlignment = Alignment.End,
    ) {
        Spacer(Modifier.height(10.dp))
        Text("الإعدادات", color = kInk, fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal)
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier.fillMaxWidth().height(84.dp).clip(RoundedCornerShape(24.dp)).background(kCard).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(kPill), contentAlignment = Alignment.Center) { IconPerson(kInk) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                Text("عبدالرحمن", color = kInk, fontSize = 16.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal)
                Text("عرض الحساب", color = kMuted, fontSize = 12.sp, fontFamily = Tajawal)
            }
            IconChevron(kMuted)
        }
        Spacer(Modifier.height(16.dp))
        SectionLabel("الصوت والتنزيل")
        SettingRow("جودة صوت عالية", null) { SwitchPill(hq) { hq = it } }
        SettingRow("التنزيل على الواي فاي بس", null) { SwitchPill(wifi) { wifi = it } }
        SettingRow("مساحة التخزين", "0.0 ميجا مستخدمة") { IconChevron(kMuted) }
        Spacer(Modifier.height(8.dp))
        SectionLabel("التطبيق")
        SettingRow("المظهر", "داكن") { IconChevron(kMuted) }
        SettingRow("الإشعارات", null) { IconChevron(kMuted) }
        SettingRow("عن التطبيق", null) { IconChevron(kMuted) }
        Spacer(Modifier.height(20.dp))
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
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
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

/* ===================== عني ===================== */
@Composable
fun AboutScreen() {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
        horizontalAlignment = Alignment.End,
    ) {
        Spacer(Modifier.height(10.dp))
        Text("عني", color = kInk, fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal)
        Text("esma3 — مشغل موسيقى عربي", color = kMuted, fontSize = 13.sp, fontFamily = Tajawal)
        Spacer(Modifier.height(16.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(kCard).padding(16.dp)) {
            InfoRow("الإصدار", "1.0.0")
            InfoRow("المصدر", "Piped / يوتيوب")
            InfoRow("التشغيل", "على الجهاز")
        }
        Spacer(Modifier.height(16.dp))
        Text("سجل التشخيص", color = kMuted, fontSize = 13.sp, fontFamily = Tajawal)
        Spacer(Modifier.height(8.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(kCard).padding(12.dp)) {
            Logs.snapshot().takeLast(12).forEach {
                Text(it, color = kMuted, fontSize = 10.sp, fontFamily = Tajawal, textAlign = TextAlign.Start, modifier = Modifier.fillMaxWidth())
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

/* ===================== التاب بار (من ملف المستخدم) ===================== */
private const val D_HOME = "M4 10.8Q4 9.8 4.8 9.1L10.6 4.2Q12 3.1 13.4 4.2L19.2 9.1Q20 9.8 20 10.8V17.5Q20 20.5 17 20.5H7Q4 20.5 4 17.5Z"
private const val D_DOOR = "M10 16.5h4"
private const val D_HANDLE = "M15.8 15.8L20 20"
private const val D_FACE = "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18Z"
private const val D_EYE1 = "M9 9.5h.01"
private const val D_EYE2 = "M15 9.5h.01"
private const val D_SMILE = "M8.5 14q3.5 3.5 7 0"

private fun gearPathData(): String {
    val sb = StringBuilder()
    val pts = listOf(-26.0 to 7.2, -13.0 to 9.4, 13.0 to 9.4, 26.0 to 7.2)
    var first = true
    for (i in 0 until 6) {
        for (p in pts) {
            val a = Math.toRadians(i * 60 + p.first - 90)
            val x = 12 + p.second * Math.cos(a)
            val y = 12 + p.second * Math.sin(a)
            sb.append(if (first) "M" else "L")
            first = false
            sb.append(String.format(java.util.Locale.US, "%.2f %.2f", x, y))
        }
    }
    sb.append("Z")
    return sb.toString()
}

private val pHome = PathParser().parsePathString(D_HOME).toPath()
private val pDoor = PathParser().parsePathString(D_DOOR).toPath()
private val pHandle = PathParser().parsePathString(D_HANDLE).toPath()
private val pFace = PathParser().parsePathString(D_FACE).toPath()
private val pEye1 = PathParser().parsePathString(D_EYE1).toPath()
private val pEye2 = PathParser().parsePathString(D_EYE2).toPath()
private val pSmile = PathParser().parsePathString(D_SMILE).toPath()
private val pGear = PathParser().parsePathString(gearPathData()).toPath()

private val easeOut = CubicBezierEasing(0f, 0f, 0.58f, 1f)
private val easeInOut = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)
private val gearEase = CubicBezierEasing(0.3f, 1.3f, 0.5f, 1f)
private val pillEase = CubicBezierEasing(0.3f, 1.4f, 0.5f, 1f)

@Composable
fun NavBar(selected: Int, onSelect: (Int) -> Unit) {
    // ملف المستخدم فيه direction:ltr للشريط، فالترتيب من الشمال لليمين زي الملف بالحرف.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            .background(kNav)
            .navigationBarsPadding()
            .padding(start = 8.dp, end = 8.dp, top = 14.dp, bottom = 18.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0..3) {
            TabItem(index = i, active = selected == i) { onSelect(i) }
        }
    }
    }
}

@Composable
fun TabItem(index: Int, active: Boolean, onTap: () -> Unit) {
    val dur = when (index) { 2 -> 600; 0 -> 450; else -> 550 }
    val easing = when (index) { 2 -> gearEase; 0 -> easeOut; else -> easeInOut }
    val p by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(durationMillis = dur, easing = easing),
        label = "tab$index",
    )
    val pillScale by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(durationMillis = 300, easing = pillEase),
        label = "pill$index",
    )
    Box(Modifier.size(width = 64.dp, height = 48.dp).clickable { onTap() }) {
        if (pillScale > 0.01f) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(width = (56 * (0.6f + 0.4f * pillScale)).dp, height = (38 * (0.6f + 0.4f * pillScale)).dp)
                    .clip(RoundedCornerShape(19.dp))
                    .background(kNavPill.copy(alpha = pillScale))
            )
        }
        Canvas(Modifier.align(Alignment.TopStart).offset(x = 19.dp, y = 11.dp).size(26.dp)) {
            val k = size.width / 24f
            scale(k, k, pivot = Offset.Zero) {
                val strokeColor = if (active) kNavStrokeOn else kNavStroke
                val cutColor = if (active) kNavPill else kNavStroke
                val stroke = Stroke(width = 1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                val cut = Stroke(width = if (active) 2.2f else 1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                translate(12f, 12f) {
                    when (index) {
                        0 -> {
                            val s = kf(p, listOf(0f to 1f, 0.35f to 0.86f, 0.70f to 1.07f, 1f to 1f))
                            scale(s, s, pivot = Offset.Zero) {
                                translate(-12f, -12f) {
                                    if (active) drawPath(pHome, kNavStrokeOn)
                                    drawPath(pHome, strokeColor, style = stroke)
                                    val dy = kf(p, listOf(0f to 0f, 0.45f to -2f, 1f to 0f))
                                    translate(0f, dy) { drawPath(pDoor, cutColor, style = cut) }
                                }
                            }
                        }
                        1 -> {
                            val tx = kf(p, listOf(0f to 0f, 0.25f to -2f, 0.55f to 2f, 0.80f to 0f, 1f to 0f))
                            val ty = kf(p, listOf(0f to 0f, 0.25f to -1f, 0.55f to 1f, 0.80f to 0f, 1f to 0f))
                            val rot = kf(p, listOf(0f to 0f, 0.25f to -12f, 0.55f to 10f, 0.80f to -3f, 1f to 0f))
                            translate(tx, ty) {
                                rotate(rot, pivot = Offset.Zero) {
                                    translate(-12f, -12f) {
                                        if (active) drawCircle(kNavStrokeOn, radius = 6.5f, center = Offset(10.5f, 10.5f))
                                        drawCircle(strokeColor, radius = 6.5f, center = Offset(10.5f, 10.5f), style = stroke)
                                        drawPath(pHandle, strokeColor, style = Stroke(width = 2.6f, cap = StrokeCap.Round))
                                    }
                                }
                            }
                        }
                        2 -> {
                            rotate(-120f * (1f - p), pivot = Offset.Zero) {
                                translate(-12f, -12f) {
                                    if (active) drawPath(pGear, kNavStrokeOn)
                                    drawPath(pGear, strokeColor, style = stroke)
                                    drawCircle(cutColor, radius = 3f, center = Offset(12f, 12f), style = cut)
                                }
                            }
                        }
                        else -> {
                            val rot = kf(p, listOf(0f to 0f, 0.35f to -12f, 0.70f to 5f, 1f to 0f))
                            val s = kf(p, listOf(0f to 1f, 0.35f to 1.07f, 1f to 1f))
                            rotate(rot, pivot = Offset.Zero) {
                                scale(s, s, pivot = Offset.Zero) {
                                    translate(-12f, -12f) {
                                        if (active) drawPath(pFace, kNavStrokeOn)
                                        drawPath(pFace, strokeColor, style = stroke)
                                        drawPath(pEye1, cutColor, style = Stroke(width = 2.8f, cap = StrokeCap.Round))
                                        val sy = kf(p, listOf(0f to 1f, 0.35f to 0.15f, 0.55f to 0.15f, 1f to 1f))
                                        translate(15f, 9.5f) {
                                            scale(1f, sy, pivot = Offset.Zero) {
                                                translate(-15f, -9.5f) {
                                                    drawPath(pEye2, cutColor, style = Stroke(width = 2.8f, cap = StrokeCap.Round))
                                                }
                                            }
                                        }
                                        drawPath(pSmile, cutColor, style = cut)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun kf(p: Float, frames: List<Pair<Float, Float>>): Float {
    for (i in 1 until frames.size) {
        if (p <= frames[i].first) {
            val t0 = frames[i - 1].first
            val v0 = frames[i - 1].second
            val t1 = frames[i].first
            val v1 = frames[i].second
            if (t1 == t0) return v1
            return v0 + (v1 - v0) * ((p - t0) / (t1 - t0))
        }
    }
    return frames.last().second
}

/* ===================== أيقونات صغيرة (رسم) ===================== */
@Composable
fun IconSearch(color: Color) {
    Canvas(Modifier.size(20.dp)) {
        val s = Stroke(width = 1.8f, cap = StrokeCap.Round)
        drawCircle(color, radius = size.minDimension * 0.30f, center = Offset(size.width * 0.42f, size.height * 0.42f), style = s)
        drawLine(color, Offset(size.width * 0.64f, size.height * 0.64f), Offset(size.width * 0.85f, size.height * 0.85f), strokeWidth = 2.2f, cap = StrokeCap.Round)
    }
}

@Composable
fun IconPlay(color: Color) {
    Canvas(Modifier.size(18.dp)) {
        val path = Path().apply {
            moveTo(size.width * 0.28f, size.height * 0.16f)
            lineTo(size.width * 0.84f, size.height * 0.5f)
            lineTo(size.width * 0.28f, size.height * 0.84f)
            close()
        }
        drawPath(path, color)
    }
}

@Composable
fun IconDownload(color: Color) {
    Canvas(Modifier.size(18.dp)) {
        val w = 2.0f
        drawLine(color, Offset(size.width * 0.5f, size.height * 0.14f), Offset(size.width * 0.5f, size.height * 0.66f), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.26f, size.height * 0.44f), Offset(size.width * 0.5f, size.height * 0.68f), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.74f, size.height * 0.44f), Offset(size.width * 0.5f, size.height * 0.68f), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.22f, size.height * 0.86f), Offset(size.width * 0.78f, size.height * 0.86f), strokeWidth = w, cap = StrokeCap.Round)
    }
}

@Composable
fun IconPerson(color: Color) {
    Canvas(Modifier.size(22.dp)) {
        drawCircle(color, radius = size.minDimension * 0.16f, center = Offset(size.width * 0.5f, size.height * 0.32f))
        drawArc(
            color = color,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = true,
            topLeft = Offset(size.width * 0.2f, size.height * 0.55f),
            size = androidx.compose.ui.geometry.Size(size.width * 0.6f, size.height * 0.6f),
        )
    }
}

@Composable
fun IconChevron(color: Color) {
    Canvas(Modifier.size(18.dp)) {
        drawLine(color, Offset(size.width * 0.62f, size.height * 0.24f), Offset(size.width * 0.36f, size.height * 0.5f), strokeWidth = 1.8f, cap = StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.36f, size.height * 0.5f), Offset(size.width * 0.62f, size.height * 0.76f), strokeWidth = 1.8f, cap = StrokeCap.Round)
    }
}
