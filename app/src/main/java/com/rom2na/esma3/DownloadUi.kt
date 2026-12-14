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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/// تنزيل أي مصدر: Audius عن طريق DownloadManager، ويوتيوب/ساوند كلاود بـyt-dlp على الجهاز.
fun startDownloadAny(ctx: android.content.Context, t: Track, video: Boolean): Boolean {
    if (t.source == "audius") return Downloads.start(ctx, t)
    val main = android.os.Handler(android.os.Looper.getMainLooper())
    DlState.progress[t.id] = 0
    DlState.scope.launch {
        val name = t.artist + " - " + t.title
        val cb: (Int) -> Unit = { p -> main.post { DlState.progress[t.id] = p } }
        val uri = if (video) {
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

@Composable
fun DownloadChoiceDialog(t: Track, onDone: () -> Unit) {
    val ctx = LocalContext.current
    androidx.compose.ui.window.Dialog(
        onDismissRequest = { onDone() },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
    Box(
        Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0x99000000)).clickable { onDone() },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.fillMaxWidth(0.92f).clip(RoundedCornerShape(24.dp)).background(kCard).padding(16.dp)
                .clickable { },
            horizontalAlignment = Alignment.Start,
        ) {
            Text(
                t("نزّل إيه؟", "Download what?"),
                color = kInk, fontSize = 16.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                t("بيتحفظ في Music/ROM2NA MUSIC ويشتغل أوفلاين", "Saved to Music/ROM2NA MUSIC and plays offline"),
                color = kMuted, fontSize = 11.sp, fontFamily = Tajawal,
            )
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(kCard2)
                    .clickable { startDownloadAny(ctx, t, false); onDone() }
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            ) {
                Text(t("صوت (m4a)", "Audio (m4a)"), color = kInk, fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal)
            }
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(kCard2)
                    .clickable { startDownloadAny(ctx, t, true); onDone() }
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            ) {
                Text(t("فيديو (mp4)", "Video (mp4)"), color = kInk, fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal)
            }
        }
    }
    }
}
