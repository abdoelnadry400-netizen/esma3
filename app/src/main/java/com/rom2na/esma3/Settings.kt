package com.rom2na.esma3

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

/* ===================== أيقونات لاين (24×24) ===================== */
private const val P_SUN =
    "M12 7.8a4.2 4.2 0 1 0 0 8.4a4.2 4.2 0 1 0 0-8.4Z M12 3.2v1.8 M12 19v1.8 M3.2 12H5 M19 12h1.8 " +
        "M5.8 5.8l1.3 1.3 M16.9 16.9l1.3 1.3 M18.2 5.8l-1.3 1.3 M7.1 16.9l-1.3 1.3"
private const val P_WIFI = "M3.5 9.2a13 13 0 0 1 17 0 M6.6 12.5a8.6 8.6 0 0 1 10.8 0 M9.6 15.8a4.2 4.2 0 0 1 4.8 0"
private const val P_DB = "M5 6c0-1.7 3.1-3 7-3s7 1.3 7 3s-3.1 3-7 3s-7-1.3-7-3Z M5 6v6c0 1.7 3.1 3 7 3s7-1.3 7-3V6 M5 12v6c0 1.7 3.1 3 7 3s7-1.3 7-3v-6"
private const val P_BARS = "M5 14.5v4 M9.6 10.5v8 M14.2 6.5v12 M18.8 12.5v6"
private const val P_LANG = "M4 6.4h8.6 M8.3 4.2v2.2 M10.6 6.4c0 3.6-2.6 6.6-6.2 7.6 M6.4 10.2c.9 2 2.6 3.5 4.8 4.3 M13 20l3.9-9l3.9 9 M14.6 17h4.6"
private const val P_DOC = "M7 3.8h6.5L19 9.3v10.9H7Z M13.2 3.8v5.6h5.6 M9.6 13h6 M9.6 16.2h4"
private const val P_INFO = "M12 3.8a8.2 8.2 0 1 0 0 16.4a8.2 8.2 0 1 0 0-16.4Z M12 11v5.2 M12 8.1v.1"
private const val P_CHEV = "M14.2 6.5L8.7 12l5.5 5.5"
private const val P_SHARE = "M12 15.5V4.2 M8.4 7.6L12 4l3.6 3.6 M5.5 13.5v5.2c0 .7.6 1.3 1.3 1.3h10.4c.7 0 1.3-.6 1.3-1.3v-5.2"

@Composable
fun PathIcon(data: String, color: Color, size: Dp = 19.dp, stroke: Float = 1.6f) {
    Canvas(Modifier.size(size)) {
        val k = size.toPx() / 24f
        val p = PathParser().parsePathString(data).toPath()
        scale(k, k, pivot = Offset.Zero) {
            drawPath(p, color, style = Stroke(width = stroke, cap = StrokeCap.Round))
        }
    }
}

/* ===================== شاشة الإعدادات (كبسولة واحدة) ===================== */
@Composable
fun SettingsScreen() {
    val ctx = LocalContext.current
    var mode by remember { mutableStateOf(Theme.mode) }
    var wifi by remember { mutableStateOf(Store.wifiOnly()) }
    var quality by remember { mutableStateOf(Store.quality()) }
    var askQuality by remember { mutableStateOf(false) }
    val version = remember {
        try {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
        } catch (e: Exception) {
            ""
        }
    }
    val dlCount = Store.downloads().size

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        Spacer(Modifier.height(12.dp))
        Text(t("الإعدادات", "Settings"), color = kInk, fontSize = 28.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal)
        Text(
            t("المظهر، التنزيل، اللغة — كله في كبسولة واحدة", "Appearance, downloads, language — all in one capsule"),
            color = kMuted, fontSize = 12.sp, fontFamily = Tajawal,
        )
        Spacer(Modifier.height(14.dp))

        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(kCard).padding(horizontal = 14.dp, vertical = 4.dp),
        ) {
            GroupLabel(t("المظهر", "Appearance"))
            SetRow(P_SUN, t("الأوضاع", "Theme mode"), t("زي النظام، داكن، أو فاتح", "System, dark or light"))
            ThemeSeg(mode) { m ->
                mode = m
                Theme.set(m)
            }
            HLine()
            GroupLabel(t("الصوت والتنزيل", "Audio and downloads"))
            SetRow(P_WIFI, t("التنزيل على الواي فاي بس", "Download on Wi-Fi only"), t("يمنع التنزيل على بيانات الموبايل", "Blocks downloads on mobile data")) {
                SwitchPill(wifi) {
                    wifi = it
                    Store.setWifiOnly(it)
                }
            }
            SetRow(
                P_BARS,
                t("جودة التنزيل", "Download quality"),
                if (quality == "saver") t("توفير البيانات", "Data saver") else t("أفضل جودة متاحة", "Best available"),
                onClick = { askQuality = true },
            ) { PathIcon(P_CHEV, kMuted, 18.dp) }
            SetRow(P_DB, t("مساحة التخزين", "Storage"), "$dlCount " + t("أغنية محفوظة", "saved songs"))
            HLine()
            GroupLabel(t("التطبيق", "App"))
            SetRow(P_LANG, t("اللغة", "Language"), if (Lang.isAr()) "العربية" else "English") {
                Box(
                    Modifier.clip(RoundedCornerShape(14.dp)).background(kPill).clickable {
                        val next = if (Lang.isAr()) "en" else "ar"
                        Lang.set(next)
                        Store.setLang(next)
                    }.padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    Text(if (Lang.isAr()) "English" else "عربي", color = kInk, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal)
                }
            }
            SetRow(P_DOC, t("سجل التشخيص", "Diagnostics log"), t("لو حصل خطأ، ابعتهولنا من هنا", "Send it to us if something fails"), onClick = {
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
            }) { PathIcon(P_SHARE, kMuted, 18.dp) }
            SetRow(P_INFO, t("عن التطبيق", "About"), "ROM2NA MUSIC $version")
        }

        Spacer(Modifier.height(14.dp))
        Text(
            "ROM2NA MUSIC · " + t("الإصدار ", "v") + version,
            color = kMuted, fontSize = 11.sp, fontFamily = Tajawal,
            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(18.dp))
    }

    if (askQuality) {
        QualityDialog(
            current = quality,
            onPick = { q ->
                quality = q
                Store.setQuality(q)
                askQuality = false
            },
            onClose = { askQuality = false },
        )
    }
}

@Composable
fun GroupLabel(text: String) {
    Text(
        text, color = if (Theme.dark) Color(0xFFA8A8A8) else Color(0xFF6E6E6E),
        fontSize = 11.5.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal,
        modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 12.dp, bottom = 6.dp),
    )
}

@Composable
fun HLine() {
    Box(Modifier.fillMaxWidth().padding(start = 50.dp, top = 6.dp, bottom = 2.dp).height(1.dp).background(kCard2))
}

@Composable
fun SetRow(
    icon: String,
    title: String,
    subtitle: String,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(13.dp)).background(kPill), contentAlignment = Alignment.Center) {
            PathIcon(icon, kInk, 19.dp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
            Text(title, color = kInk, fontSize = 15.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal, maxLines = 1)
            Text(subtitle, color = kMuted, fontSize = 11.5.sp, fontFamily = Tajawal, maxLines = 1)
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

@Composable
fun ThemeSeg(current: String, onPick: (String) -> Unit) {
    val opts = listOf(
        "system" to t("نظام", "System"),
        "dark" to t("داكن", "Dark"),
        "light" to t("فاتح", "Light"),
    )
    Row(
        Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(15.dp)).background(kPill).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        opts.forEach { (key, label) ->
            val on = current == key
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(11.dp))
                    .background(if (on) kInk else Color.Transparent)
                    .clickable { onPick(key) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label, color = if (on) kPage else kMuted, fontSize = 13.sp,
                    fontWeight = FontWeight.Bold, fontFamily = Tajawal,
                )
            }
        }
    }
}

@Composable
fun QualityDialog(current: String, onPick: (String) -> Unit, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(kCard).padding(16.dp)) {
            Text(t("جودة التنزيل", "Download quality"), color = kInk, fontSize = 16.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal)
            Spacer(Modifier.height(10.dp))
            listOf(
                "best" to (t("أفضل جودة متاحة", "Best available") to t("ملفات أكبر، صوت أوضح", "Bigger files, better sound")),
                "saver" to (t("توفير البيانات", "Data saver") to t("ملفات أصغر، مساحة أقل", "Smaller files, less space")),
            ).forEach { (key, pair) ->
                val on = current == key
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(if (on) kCard2 else Color.Transparent)
                        .clickable { onPick(key) }.padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                        Text(pair.first, color = if (on) kInk else kMuted, fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFamily = Tajawal)
                        Text(pair.second, color = kMuted, fontSize = 11.sp, fontFamily = Tajawal)
                    }
                    if (on) IconCheck(kInk)
                }
            }
            Spacer(Modifier.height(6.dp))
            Box(
                Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(14.dp)).background(kPill).clickable { onClose() },
                contentAlignment = Alignment.Center,
            ) {
                Text(t("إلغاء", "Cancel"), color = kMuted, fontSize = 13.sp, fontFamily = Tajawal)
            }
        }
    }
}
