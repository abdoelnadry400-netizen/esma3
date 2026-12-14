package com.rom2na.esma3

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/// خطاف لقطات الشاشة في الاختبار الآلي — مش بيشتغل في التشغيل العادي.
object Shot {
    var capsule = false
    var used = false
}

/// تنزيل أي مصدر: Audius عن طريق DownloadManager، ويوتيوب/ساوند كلاود بـyt-dlp على الجهاز.
fun startDownloadAny(ctx: android.content.Context, t: Track, video: Boolean): Boolean {
    if (t.source == "audius") return Downloads.start(ctx, t)
    val main = android.os.Handler(android.os.Looper.getMainLooper())
    DlState.progress[t.id] = 0
    DlState.scope.launch {
        val name = t.artist + " - " + t.title
        val cb: (Int) -> Unit = { p -> main.post { DlState.progress[t.id] = p } }
        val uri = if (t.source == "youtube") {
            // يوتيوب: NewPipeExtractor الأول، وyt-dlp احتياطي
            Np.download(ctx.applicationContext, t, video, cb)
                ?: if (video) YtDlp.downloadVideo(ctx.applicationContext, t.webUrl, name, cb)
                else YtDlp.downloadAudio(ctx.applicationContext, t.webUrl, name, cb)
        } else if (video) {
            YtDlp.downloadVideo(ctx.applicationContext, t.webUrl, name, cb)
        } else {
            YtDlp.downloadAudio(ctx.applicationContext, t.webUrl, name, cb)
        }
        main.post {
            if (uri == null) {
                DlState.progress[t.id] = -1
                Logs.add("تنزيل فشل: ${t.title}")
            } else {
                Store.setLocalPath(t.id, uri)
                Store.addDownload(t.copy(localPath = uri, video = video))
                DlState.progress[t.id] = 100
                Logs.add("تنزيل تمام: ${t.title}")
            }
        }
    }
    return true
}


/// كبسولة صغيرة فوق زرار التنزيل: صوت m4a / فيديو mp4 — بتفضل جوه حدود الشاشة.
private class CapsulePos(private val gapPx: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val maxX = (windowSize.width - popupContentSize.width - 8).coerceAtLeast(8)
        val x = (anchorBounds.center.x - popupContentSize.width / 2).coerceIn(8, maxX)
        var y = anchorBounds.top - popupContentSize.height - gapPx
        if (y < 8) y = anchorBounds.bottom + gapPx
        val maxY = (windowSize.height - popupContentSize.height - 8).coerceAtLeast(8)
        return IntOffset(x, y.coerceIn(8, maxY))
    }
}

@Composable
fun DownloadCapsule(onAudio: () -> Unit, onVideo: () -> Unit, onDismiss: () -> Unit) {
    val gap = with(LocalDensity.current) { 8.dp.roundToPx() }
    Popup(
        popupPositionProvider = CapsulePos(gap),
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        Row(
            Modifier
                .shadow(14.dp, RoundedCornerShape(percent = 50))
                .clip(RoundedCornerShape(percent = 50))
                .background(kCard)
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CapsuleOption(t("صوت m4a", "Audio m4a"), true, onAudio)
            CapsuleOption(t("فيديو mp4", "Video mp4"), false, onVideo)
        }
    }
}

@Composable
private fun CapsuleOption(label: String, filled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(if (filled) Color(0xFFEFEFEF) else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(
            label,
            color = if (filled) Color(0xFF0F0F0F) else kMuted,
            fontSize = 12.5.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal,
        )
    }
}
