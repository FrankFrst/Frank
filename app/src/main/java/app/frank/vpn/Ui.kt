package app.frank.vpn

import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Ink = Color(0xFF09090E)
val Snow = Color(0xFFF4F4FA)
val Mist = Color(0xFF9B9BB0)
val Faint = Color(0xFF66667C)
val Ice = Color(0xFFC9BCFF)
val IceDeep = Color(0xFF8E7CFF)
val LocalReduceMotion = compositionLocalOf { false }

@Composable
fun FrankTheme(reduceMotion: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalReduceMotion provides reduceMotion) {
        MaterialTheme(
            colorScheme = darkColorScheme(background = Ink, surface = Ink, primary = Ice, onBackground = Snow, onSurface = Snow),
            content = content,
        )
    }
}

fun Modifier.glassSurface(shape: RoundedCornerShape, tint: Float = 0.06f, strong: Boolean = false): Modifier {
    val base = this
        .shadow(16.dp, shape, clip = false, ambientColor = Color.Black.copy(alpha = .40f), spotColor = Color.Black.copy(alpha = .45f))
        .graphicsLayer { this.shape = shape; clip = true }
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val w = size.width
            val h = size.height
            val fill = Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = if (strong) .17f else .105f),
                    Color.White.copy(alpha = if (strong) .055f else .03f),
                ),
                start = Offset(0f, 0f), end = Offset(w, h),
            )
            val tintBrush = if (tint > 0f) Brush.radialGradient(
                listOf(Ice.copy(alpha = tint), Color.Transparent),
                center = Offset(w * .15f, 0f), radius = maxOf(w, h) * 1.15f,
            ) else null
            val rim = Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = .58f),
                    Color.White.copy(alpha = .08f),
                    Color.White.copy(alpha = .14f),
                    Ice.copy(alpha = .28f),
                ),
                start = Offset(0f, 0f), end = Offset(w, h),
            )
            val lower = Brush.verticalGradient(
                listOf(Color.Transparent, Ice.copy(alpha = .085f)),
                startY = h * .55f, endY = h,
            )
            onDrawBehind {
                drawRect(fill)
                tintBrush?.let { drawRect(it) }
                drawRect(lower)
                drawOutline(outline, rim, style = Stroke(width = 1.dp.toPx()))
            }
        }
    return base
}

@Composable
fun GlassBox(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(24.dp),
    tint: Float = 0.06f,
    strong: Boolean = false,
    sheen: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val motion = !LocalReduceMotion.current
    Box(modifier.glassSurface(shape, tint, strong), content = {
        if (sheen && motion) {
            val transition = rememberInfiniteTransition(label = "sheen")
            val phase by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(5200, easing = LinearEasing), RepeatMode.Restart), label = "sheenPhase")
            Canvas(Modifier.matchParentSize()) {
                val band = size.width * .38f
                val x = -band + (size.width + band * 2) * phase
                val path = Path().apply {
                    moveTo(x, 0f)
                    lineTo(x + band, 0f)
                    lineTo(x + band * .55f, size.height)
                    lineTo(x - band * .45f, size.height)
                    close()
                }
                drawPath(path, Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = .075f), Color.Transparent), start = Offset(x, 0f), end = Offset(x + band, 0f)))
            }
        }
        content()
    })
}

fun DrawScope.drawSoftGlow(center: Offset, radius: Float, color: Color, alpha: Float) {
    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = alpha), color.copy(alpha = alpha * .35f), Color.Transparent), center = center, radius = radius), radius = radius, center = center)
}

@Composable
fun Backdrop() {
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color(0xFF101019), Color(0xFF0A0A10), Color(0xFF07070B)))
        ).drawBehind {
            drawSoftGlow(Offset(size.width * .78f, size.height * .06f), size.width * .95f, IceDeep, .15f)
            drawSoftGlow(Offset(size.width * .08f, size.height * .52f), size.width * .75f, Ice, .05f)
            // Fine grain-free glass reflections: two very soft diagonal bands.
            drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = .025f), Color.Transparent), start = Offset(0f, size.height * .2f), end = Offset(size.width, size.height * .42f)))
        }
    )
}

// ---- Icons: thin monochrome strokes, drawn from simple geometry ----

private fun lineIcon(name: String, build: PathBuilder.() -> Unit): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.White), strokeLineWidth = 1.75f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathBuilder = build)
    }.build()

object Glyph {
    val Home: ImageVector = lineIcon("Home") {
        moveTo(4f, 11f); lineTo(12f, 4f); lineTo(20f, 11f)
        moveTo(6f, 9.6f); verticalLineTo(19.5f); horizontalLineTo(18f); verticalLineTo(9.6f)
        moveTo(10f, 19.5f); verticalLineTo(14f); horizontalLineTo(14f); verticalLineTo(19.5f)
    }
    val Servers: ImageVector = lineIcon("Servers") {
        moveTo(12f, 3f); lineTo(21f, 8f); lineTo(12f, 13f); lineTo(3f, 8f); close()
        moveTo(3f, 12f); lineTo(12f, 17f); lineTo(21f, 12f)
        moveTo(3f, 16f); lineTo(12f, 21f); lineTo(21f, 16f)
    }
    val Search: ImageVector = lineIcon("Search") {
        moveTo(10.5f, 3.5f); arcTo(7f, 7f, 0f, true, true, 10.5f, 17.5f)
        moveTo(15.8f, 15.8f); lineTo(21f, 21f)
    }
    val Star: ImageVector = lineIcon("Star") {
        moveTo(12f, 3f); lineTo(14.8f, 8.8f); lineTo(21.2f, 9.7f); lineTo(16.6f, 14.2f)
        lineTo(17.7f, 20.6f); lineTo(12f, 17.5f); lineTo(6.3f, 20.6f); lineTo(7.4f, 14.2f)
        lineTo(2.8f, 9.7f); lineTo(9.2f, 8.8f); close()
    }
    val Subscription: ImageVector = lineIcon("Subscription") {
        moveTo(4f, 6.5f); horizontalLineTo(20f); verticalLineTo(18.5f); horizontalLineTo(4f); close()
        moveTo(4f, 10.5f); horizontalLineTo(20f)
        moveTo(8f, 14.8f); horizontalLineTo(12f)
    }
    val Settings: ImageVector = lineIcon("Settings") {
        moveTo(4f, 7f); horizontalLineTo(20f)
        moveTo(4f, 12f); horizontalLineTo(20f)
        moveTo(4f, 17f); horizontalLineTo(20f)
        moveTo(9f, 4.8f); verticalLineTo(9.2f)
        moveTo(15f, 9.8f); verticalLineTo(14.2f)
        moveTo(7f, 14.8f); verticalLineTo(19.2f)
    }
    val Check: ImageVector = lineIcon("Check") {
        moveTo(5f, 12.6f); lineTo(10f, 17.6f); lineTo(19f, 7f)
    }
    val Close: ImageVector = lineIcon("Close") {
        moveTo(6f, 6f); lineTo(18f, 18f); moveTo(18f, 6f); lineTo(6f, 18f)
    }
    val Chevron: ImageVector = lineIcon("Chevron") {
        moveTo(9f, 5f); lineTo(16f, 12f); lineTo(9f, 19f)
    }
    val Power: ImageVector = lineIcon("Power") {
        moveTo(12f, 3.2f); verticalLineTo(11f)
        moveTo(6.6f, 6.8f)
        arcTo(7.6f, 7.6f, 0f, true, true, 17.4f, 6.8f)
    }
    val Shield: ImageVector = ImageVector.Builder("Shield", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.White), pathBuilder = {
            moveTo(12f, 2.5f); lineTo(20f, 5.6f); verticalLineTo(11.4f)
            curveTo(20f, 16.4f, 16.6f, 19.8f, 12f, 21.5f)
            curveTo(7.4f, 19.8f, 4f, 16.4f, 4f, 11.4f)
            verticalLineTo(5.6f); close()
        })
        path(stroke = SolidColor(Color(0xFF09090E)), strokeLineWidth = 2.1f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathBuilder = {
            moveTo(8.2f, 12f); lineTo(11f, 14.8f); lineTo(15.9f, 9.4f)
        })
    }.build()
}

@Composable
fun Icon(icon: ImageVector, contentDescription: String?, modifier: Modifier = Modifier, tint: Color = Snow) {
    androidx.compose.material3.Icon(icon, contentDescription, modifier, tint)
}

@Composable
fun FrankMark(size: Dp = 42.dp) {
    Canvas(Modifier.size(size)) {
        val r = this.size.minDimension / 2f
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        drawCircle(Brush.linearGradient(listOf(Ice, IceDeep), start = Offset(0f, 0f), end = Offset(this.size.width, this.size.height)), radius = r, center = c)
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .5f), Color.Transparent), center = Offset(r * .7f, r * .55f), radius = r * 1.2f), radius = r * .92f, center = c)
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .55f), Color.Transparent), center = Offset(r * .7f, r * .55f), radius = r), radius = r * .86f, center = c)
        val s = r / 15f
        // Minimal cat silhouette: ears + head.
        val white = Color(0xFFFBF9FF)
        val ears = Path().apply {
            moveTo(c.x - 9f * s, c.y - 2.5f * s); lineTo(c.x - 7f * s, c.y - 12.5f * s); lineTo(c.x, c.y - 6.5f * s)
            lineTo(c.x + 7f * s, c.y - 12.5f * s); lineTo(c.x + 9f * s, c.y - 2.5f * s); close()
        }
        drawPath(ears, white)
        drawCircle(white, radius = 9.4f * s, center = Offset(c.x, c.y + 1.4f * s))
        drawCircle(Color(0xFF4C3A8F), radius = 1.35f * s, center = Offset(c.x - 3.6f * s, c.y + .6f * s))
        drawCircle(Color(0xFF4C3A8F), radius = 1.35f * s, center = Offset(c.x + 3.6f * s, c.y + .6f * s))
        drawArc(Color(0xFF4C3A8F), startAngle = 25f, sweepAngle = 130f, useCenter = false, topLeft = Offset(c.x - 2.6f * s, c.y + 1.8f * s), size = Size(5.2f * s, 4.4f * s), style = Stroke(width = 1.1f * s, cap = StrokeCap.Round))
    }
}

@Composable
fun GlassButton(
    text: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(50)
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .height(52.dp)
            .glassSurface(shape, tint = if (accent) .26f else .05f, strong = accent)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (enabled) (if (accent) Snow else Snow.copy(alpha = .9f)) else Faint, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = .3.sp)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = Snow, fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = -.4.sp)
}

@Composable
fun Pill(text: String, modifier: Modifier = Modifier, active: Boolean = false) {
    Box(
        modifier
            .glassSurface(RoundedCornerShape(50), tint = if (active) .24f else .04f, strong = active)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (active) Snow else Mist, fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = .4.sp, textAlign = TextAlign.Center)
    }
}
