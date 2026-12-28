package com.prosperity.soundtrack.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import localisedsoundtrack.composeapp.generated.resources.Res
import localisedsoundtrack.composeapp.generated.resources.cintarini
import org.jetbrains.compose.resources.Font
import kotlin.math.pow

object AppColors {
    var isDarkTheme by mutableStateOf(true)

    val BgBase: Color get() = if (isDarkTheme) Color(0xFF0C0E17) else Color(0xFFF4F5F9)
    val Card: Color get() = if (isDarkTheme) Color(0xCC161826) else Color(0xEBFDFDFE)
    val Card2: Color get() = if (isDarkTheme) Color(0xEB1D2033) else Color(0xFFFFFFFF)
    val SidebarBg: Color get() = if (isDarkTheme) Color(0xE6141624) else Color(0xF0FFFFFF)
    val ModalBg: Color get() = if (isDarkTheme) Color(0xF5121420) else Color(0xF8F8F9FC)
    val SurfaceDark: Color get() = if (isDarkTheme) Color(0xFF161826) else Color(0xFFFFFFFF)
    val Border: Color get() = if (isDarkTheme) Color(0x1FFFFFFF) else Color(0x1F0F172A)
    val BorderSoft: Color get() = if (isDarkTheme) Color(0x14FFFFFF) else Color(0x140F172A)
    val Text: Color get() = if (isDarkTheme) Color(0xFFF8F9FC) else Color(0xFF0F172A)
    val Muted: Color get() = if (isDarkTheme) Color(0xFFA2A7C0) else Color(0xFF475569)
    val Accent = Color(0xFFFF4D6D)
    val Accent2 = Color(0xFFFF4D6D)
    val DangerBg: Color get() = if (isDarkTheme) Color(0x2EEF4444) else Color(0x1AEF4444)
    val DangerText: Color get() = if (isDarkTheme) Color(0xFFFCA5A5) else Color(0xFFDC2626)
    val Success: Color get() = if (isDarkTheme) Color(0xFF4ADE80) else Color(0xFF16A34A)
}

@Composable
fun rememberCintariniFont(): FontFamily {
    return FontFamily(Font(Res.font.cintarini))
}

@Composable
fun MeshBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val dark = AppColors.isDarkTheme
    val bg1 by animateColorAsState(if (dark) Color(0xFF0B0C14) else Color(0xFFF2F4F8), tween(280))
    val bg2 by animateColorAsState(if (dark) Color(0xFF111320) else Color(0xFFEAEEF6), tween(280))
    val bg3 by animateColorAsState(if (dark) Color(0xFF0E101A) else Color(0xFFF6F7FB), tween(280))
    val glowTop = if (dark) Color(0x1EFF4D6D) else Color(0x14FF4D6D)
    val glowBottom = if (dark) Color(0x262B3254) else Color(0x1A94A3B8)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.linearGradient(colors = listOf(bg1, bg2, bg3)))
    ) {
        Canvas(Modifier.fillMaxSize()) {
            // Subtle warm cinema-crimson ambient glow at top-left
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(glowTop, Color.Transparent),
                    center = Offset(size.width * 0.14f, size.height * 0.12f),
                    radius = size.maxDimension * 0.55f,
                ),
                center = Offset(size.width * 0.14f, size.height * 0.12f),
                radius = size.maxDimension * 0.55f,
            )
            // Cool slate depth wash at bottom-right
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(glowBottom, Color.Transparent),
                    center = Offset(size.width * 0.86f, size.height * 0.86f),
                    radius = size.maxDimension * 0.55f,
                ),
                center = Offset(size.width * 0.86f, size.height * 0.86f),
                radius = size.maxDimension * 0.55f,
            )
        }
        content()
    }
}

@Composable
fun ProsperityGlassLogo(modifier: Modifier = Modifier) {
    val b1 = remember {
        arrayOf(
            24f to 25f, 24f to 18.4f, 29.4f to 13f, 36f to 13f, 42.6f to 13f, 48f to 18.4f, 48f to 25f,
            48f to 55f, 48f to 85f, 48f to 85f, 48f to 91.6f, 42.6f to 97f, 36f to 97f, 29.4f to 97f,
            24f to 91.6f, 24f to 85f, 24f to 55f, 24f to 25f, 24f to 25f,
        )
    }
    val b2 = remember {
        arrayOf(
            18f to 25f, 18f to 17.6f, 26f to 13f, 32.4f to 16.7f, 58.8f to 31.8f, 85.2f to 47f, 85.2f to 47f,
            91.6f to 50.7f, 91.6f to 59.3f, 85.2f to 63f, 58.8f to 78.2f, 32.4f to 93.3f, 32.4f to 93.3f,
            26f to 97f, 18f to 92.4f, 18f to 85f, 18f to 55f, 18f to 25f, 18f to 25f,
        )
    }
    val f1 = remember {
        arrayOf(
            55f to 31.5f, 55f to 25.3f, 61.7f to 21.4f, 67.1f to 24.5f, 87.4f to 36.2f, 107.7f to 47.9f, 107.7f to 47.9f,
            113.1f to 51f, 113.1f to 59f, 107.7f to 62.1f, 87.4f to 73.8f, 67.1f to 85.5f, 67.1f to 85.5f,
            61.7f to 88.6f, 55f to 84.7f, 55f to 78.5f, 55f to 55f, 55f to 31.5f, 55f to 31.5f,
        )
    }
    val f2 = remember {
        arrayOf(
            48f to 25f, 48f to 17.6f, 56f to 13f, 62.4f to 16.7f, 88.8f to 31.8f, 115.2f to 47f, 115.2f to 47f,
            121.6f to 50.7f, 121.6f to 59.3f, 115.2f to 63f, 88.8f to 78.2f, 62.4f to 93.3f, 62.4f to 93.3f,
            56f to 97f, 48f to 92.4f, 48f to 85f, 48f to 55f, 48f to 25f, 48f to 25f,
        )
    }

    var t by remember { mutableStateOf(0f) }
    LaunchedEffect(Unit) {
        fun ease(x: Float): Float = if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).pow(3) / 2f
        while (true) {
            withInfiniteAnimationFrameMillis { ms ->
                val m = ms % 4850L
                t = when {
                    m < 1150L -> 0f
                    m < 2350L -> ease((m - 1150L) / 1200f)
                    m < 3650L -> 1f
                    else -> 1f - ease((m - 3650L) / 1200f)
                }
            }
        }
    }

    Canvas(modifier) {
        val sx = size.width / 138f
        val sy = size.height / 112f

        fun buildMorphPath(a: Array<Pair<Float, Float>>, b: Array<Pair<Float, Float>>): Path {
            fun px(i: Int) = (a[i].first + (b[i].first - a[i].first) * t) * sx
            fun py(i: Int) = (a[i].second + (b[i].second - a[i].second) * t) * sy
            return Path().apply {
                moveTo(px(0), py(0))
                cubicTo(px(1), py(1), px(2), py(2), px(3), py(3))
                cubicTo(px(4), py(4), px(5), py(5), px(6), py(6))
                cubicTo(px(7), py(7), px(8), py(8), px(9), py(9))
                cubicTo(px(10), py(10), px(11), py(11), px(12), py(12))
                cubicTo(px(13), py(13), px(14), py(14), px(15), py(15))
                cubicTo(px(16), py(16), px(17), py(17), px(18), py(18))
                close()
            }
        }

        val back = buildMorphPath(b1, b2)
        drawPath(
            path = back,
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF38BDF8), Color(0xFF3B82F6), Color(0xFF4F46E5)),
                start = Offset(20f * sx, 13f * sy),
                end = Offset(78f * sx, 97f * sy),
            ),
        )

        val front = buildMorphPath(f1, f2)
        drawPath(
            path = front,
            brush = Brush.linearGradient(
                colors = listOf(Color(0x6660A5FA), Color(0xB8FFFFFF), Color(0xEBFFFFFF)),
                start = Offset(48f * sx, 22f * sy),
                end = Offset(120f * sx, 88f * sy),
            ),
        )
        drawPath(
            path = front,
            color = Color(0xE6FFFFFF),
            style = Stroke(width = 2.2f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}
