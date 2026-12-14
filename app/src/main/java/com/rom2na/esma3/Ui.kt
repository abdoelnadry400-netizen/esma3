package com.rom2na.esma3

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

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
fun IconPlay(color: Color, box: Dp = 18.dp) {
    Canvas(Modifier.size(box)) {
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

@Composable
fun IconPause(color: Color) {
    Canvas(Modifier.size(18.dp)) {
        val w = size.width * 0.16f
        drawRoundRect(color, topLeft = Offset(size.width * 0.28f, size.height * 0.2f), size = Size(w, size.height * 0.6f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.5f))
        drawRoundRect(color, topLeft = Offset(size.width * 0.56f, size.height * 0.2f), size = Size(w, size.height * 0.6f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.5f))
    }
}

@Composable
fun IconPrev(color: Color) {
    Canvas(Modifier.size(20.dp)) {
        val p = Path().apply {
            moveTo(size.width * 0.74f, size.height * 0.2f)
            lineTo(size.width * 0.32f, size.height * 0.5f)
            lineTo(size.width * 0.74f, size.height * 0.8f)
            close()
        }
        drawPath(p, color)
        drawLine(color, Offset(size.width * 0.24f, size.height * 0.2f), Offset(size.width * 0.24f, size.height * 0.8f), strokeWidth = size.width * 0.09f, cap = StrokeCap.Round)
    }
}

@Composable
fun IconNext(color: Color) {
    Canvas(Modifier.size(20.dp)) {
        val p = Path().apply {
            moveTo(size.width * 0.26f, size.height * 0.2f)
            lineTo(size.width * 0.68f, size.height * 0.5f)
            lineTo(size.width * 0.26f, size.height * 0.8f)
            close()
        }
        drawPath(p, color)
        drawLine(color, Offset(size.width * 0.76f, size.height * 0.2f), Offset(size.width * 0.76f, size.height * 0.8f), strokeWidth = size.width * 0.09f, cap = StrokeCap.Round)
    }
}

@Composable
fun IconShuffle(color: Color) {
    Canvas(Modifier.size(20.dp)) {
        val w = 1.9f
        drawLine(color, Offset(size.width * 0.14f, size.height * 0.28f), Offset(size.width * 0.42f, size.height * 0.28f), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.42f, size.height * 0.28f), Offset(size.width * 0.72f, size.height * 0.72f), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.14f, size.height * 0.72f), Offset(size.width * 0.42f, size.height * 0.72f), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.42f, size.height * 0.72f), Offset(size.width * 0.72f, size.height * 0.28f), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.62f, size.height * 0.28f), Offset(size.width * 0.80f, size.height * 0.28f), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.80f, size.height * 0.28f), Offset(size.width * 0.73f, size.height * 0.20f), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.62f, size.height * 0.72f), Offset(size.width * 0.80f, size.height * 0.72f), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.80f, size.height * 0.72f), Offset(size.width * 0.73f, size.height * 0.80f), strokeWidth = w, cap = StrokeCap.Round)
    }
}

@Composable
fun IconRepeat(color: Color) {
    Canvas(Modifier.size(20.dp)) {
        val w = 1.9f
        val r = size.width * 0.28f
        val c = Offset(size.width * 0.5f, size.height * 0.5f)
        drawArc(color, startAngle = 200f, sweepAngle = 250f, useCenter = false, topLeft = Offset(c.x - r, c.y - r), size = Size(r * 2, r * 2), style = Stroke(width = w, cap = StrokeCap.Round))
        drawLine(color, Offset(size.width * 0.62f, size.height * 0.14f), Offset(size.width * 0.80f, size.height * 0.24f), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.80f, size.height * 0.24f), Offset(size.width * 0.66f, size.height * 0.34f), strokeWidth = w, cap = StrokeCap.Round)
    }
}

@Composable
fun IconHeart(color: Color) {
    Canvas(Modifier.size(18.dp)) {
        val p = Path().apply {
            moveTo(size.width * 0.5f, size.height * 0.86f)
            cubicTo(size.width * 0.1f, size.height * 0.6f, size.width * 0.06f, size.height * 0.34f, size.width * 0.24f, size.height * 0.2f)
            cubicTo(size.width * 0.38f, size.height * 0.1f, size.width * 0.47f, size.height * 0.2f, size.width * 0.5f, size.height * 0.3f)
            cubicTo(size.width * 0.53f, size.height * 0.2f, size.width * 0.62f, size.height * 0.1f, size.width * 0.76f, size.height * 0.2f)
            cubicTo(size.width * 0.94f, size.height * 0.34f, size.width * 0.9f, size.height * 0.6f, size.width * 0.5f, size.height * 0.86f)
            close()
        }
        drawPath(p, color)
    }
}

@Composable
fun IconTrash(color: Color) {
    Canvas(Modifier.size(18.dp)) {
        val w = 1.8f
        drawLine(color, Offset(size.width * 0.18f, size.height * 0.28f), Offset(size.width * 0.82f, size.height * 0.28f), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.38f, size.height * 0.28f), Offset(size.width * 0.40f, size.height * 0.16f), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.62f, size.height * 0.28f), Offset(size.width * 0.60f, size.height * 0.16f), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.40f, size.height * 0.16f), Offset(size.width * 0.60f, size.height * 0.16f), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.26f, size.height * 0.32f), Offset(size.width * 0.32f, size.height * 0.84f), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.74f, size.height * 0.32f), Offset(size.width * 0.68f, size.height * 0.84f), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.32f, size.height * 0.84f), Offset(size.width * 0.68f, size.height * 0.84f), strokeWidth = w, cap = StrokeCap.Round)
    }
}

@Composable
fun IconChevronDown(color: Color, sz: Dp = 12.dp) {
    Canvas(Modifier.size(sz)) {
        drawLine(color, Offset(size.width * 0.22f, size.height * 0.36f), Offset(size.width * 0.5f, size.height * 0.66f), strokeWidth = 1.6f, cap = StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.5f, size.height * 0.66f), Offset(size.width * 0.78f, size.height * 0.36f), strokeWidth = 1.6f, cap = StrokeCap.Round)
    }
}

@Composable
fun IconCheck(color: Color) {
    Canvas(Modifier.size(18.dp)) {
        drawLine(color, Offset(size.width * 0.2f, size.height * 0.54f), Offset(size.width * 0.42f, size.height * 0.76f), strokeWidth = 2.0f, cap = StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.42f, size.height * 0.76f), Offset(size.width * 0.82f, size.height * 0.26f), strokeWidth = 2.0f, cap = StrokeCap.Round)
    }
}

@Composable
fun IconNote(color: Color, sz: Dp = 18.dp) {
    Canvas(Modifier.size(sz)) {
        val px = sz.toPx()
        val w = px * 0.1f
        drawCircle(color, radius = px * 0.1f, center = Offset(px * 0.3f, px * 0.74f))
        drawLine(color, Offset(px * 0.39f, px * 0.72f), Offset(px * 0.39f, px * 0.2f), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(color, Offset(px * 0.39f, px * 0.2f), Offset(px * 0.82f, px * 0.31f), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(color, Offset(px * 0.82f, px * 0.31f), Offset(px * 0.82f, px * 0.64f), strokeWidth = w, cap = StrokeCap.Round)
    }
}

@Composable
fun IconSort(color: Color) {
    Canvas(Modifier.size(16.dp)) {
        val w = 1.8f
        listOf(0.3f, 0.5f, 0.7f).forEachIndexed { i, y ->
            drawLine(color, Offset(size.width * 0.15f, size.height * y), Offset(size.width * (0.85f - i * 0.18f), size.height * y), strokeWidth = w, cap = StrokeCap.Round)
        }
    }
}

@Composable
fun IconVolume(color: Color) {
    Canvas(Modifier.size(18.dp)) {
        val w = 1.8f
        val p = Path().apply {
            moveTo(size.width * 0.12f, size.height * 0.38f)
            lineTo(size.width * 0.3f, size.height * 0.38f)
            lineTo(size.width * 0.5f, size.height * 0.2f)
            lineTo(size.width * 0.5f, size.height * 0.8f)
            lineTo(size.width * 0.3f, size.height * 0.62f)
            lineTo(size.width * 0.12f, size.height * 0.62f)
            close()
        }
        drawPath(p, color)
        drawArc(color, startAngle = -50f, sweepAngle = 100f, useCenter = false,
            topLeft = Offset(size.width * 0.45f, size.height * 0.28f),
            size = Size(size.width * 0.4f, size.height * 0.44f),
            style = Stroke(width = w, cap = StrokeCap.Round))
    }
}
