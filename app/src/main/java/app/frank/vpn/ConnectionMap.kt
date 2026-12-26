package app.frank.vpn

import android.content.res.Resources
import android.os.Build
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

// Equirectangular coordinates, in degrees. The marker is a region hint, not a GPS position.
private data class Region(val pattern: Regex, val point: Offset)
private fun region(aliases: String, lon: Float, lat: Float) =
    Region(Regex(aliases, RegexOption.IGNORE_CASE), Offset(lon, -lat))

private val regions = listOf(
    region("香港|港岛|Hong Kong|\\bHK|🇭🇰", 114f, 22f), region("东京|大阪|日本|Japan|Tokyo|\\bJP|🇯🇵", 139f, 36f),
    region("新加坡|狮城|Singapore|\\bSG|🇸🇬", 104f, 1f), region("台湾|台北|臺灣|Taiwan|\\bTW|🇹🇼", 121f, 24f),
    region("韩国|首尔|Korea|Seoul|\\bKR|🇰🇷", 127f, 37f), region("洛杉矶|西雅图|加州|San Jose|Los Angeles", -119f, 36f),
    region("美国|纽约|United States|\\bUS|🇺🇸", -79f, 40f), region("英国|伦敦|London|\\bUK|\\bGB|🇬🇧", 0f, 52f),
    region("德国|法兰克福|Germany|\\bDE|🇩🇪", 9f, 50f), region("法国|巴黎|France|\\bFR|🇫🇷", 2f, 49f),
    region("澳大利亚|澳洲|悉尼|Australia|\\bAU|🇦🇺", 151f, -34f), region("加拿大|Canada|\\bCA|🇨🇦", -106f, 54f),
    region("荷兰|Netherlands|\\bNL|🇳🇱", 5f, 52f), region("印度尼西亚|印尼|Indonesia|\\bID|🇮🇩", 107f, -6f),
    region("印度|India|\\bIN|🇮🇳", 78f, 21f), region("马来西亚|Malaysia|\\bMY|🇲🇾", 102f, 3f),
    region("泰国|Thailand|\\bTH|🇹🇭", 101f, 14f), region("越南|Vietnam|\\bVN|🇻🇳", 106f, 16f),
    region("俄罗斯|Russia|\\bRU|🇷🇺", 38f, 56f), region("巴西|Brazil|\\bBR|🇧🇷", -47f, -23f),
)

// Natural Earth 1:110m land, public domain. Never send a location to a map server.
private fun loadLand(resources: Resources): Path {
    val raw = resources.openRawResource(R.raw.land).bufferedReader().use { it.readText() }
    val features = JSONObject(raw).getJSONArray("features")
    val land = Path().apply { fillType = PathFillType.EvenOdd }
    fun ring(points: JSONArray) {
        for (k in 0 until points.length()) {
            val p = points.getJSONArray(k)
            val x = p.getDouble(0).toFloat()
            val y = -p.getDouble(1).toFloat()
            if (k == 0) land.moveTo(x, y) else land.lineTo(x, y)
        }
        land.close()
    }
    for (i in 0 until features.length()) {
        val feature = features.getJSONObject(i)
        val bbox = feature.optJSONArray("bbox")
        if (bbox != null && bbox.getDouble(1) < -60.0) continue // Antarctica crowds small screens.
        val geometry = feature.getJSONObject("geometry")
        val coordinates = geometry.getJSONArray("coordinates")
        if (geometry.getString("type") == "MultiPolygon") {
            for (p in 0 until coordinates.length()) {
                val polygon = coordinates.getJSONArray(p)
                for (r in 0 until polygon.length()) ring(polygon.getJSONArray(r))
            }
        } else {
            for (r in 0 until coordinates.length()) ring(coordinates.getJSONArray(r))
        }
    }
    return land
}

@Composable
internal fun ConnectionMap(name: String, phase: Phase, action: String, height: Dp, toggle: () -> Unit) {
    val resources = LocalContext.current.resources
    val land by produceState<Path?>(null, resources) {
        value = withContext(Dispatchers.Default) { loadLand(resources) }
    }
    val region = remember(name) { regions.firstOrNull { it.pattern.containsMatchIn(name) }?.point }
    val reduced = LocalReduceMotion.current
    val linked = phase == Phase.Protected
    val pending = phase == Phase.Starting || phase == Phase.Checking || phase == Phase.Permission
    val focus by animateFloatAsState(if (pending || linked) 1f else 0f,
        tween(if (reduced) 0 else 820, easing = FastOutSlowInEasing), label = "camera")
    val lock by animateFloatAsState(if (linked) 1f else 0f, tween(if (reduced || !linked) 0 else 480), label = "seal")
    val wave = if (pending && !reduced) {
        rememberInfiniteTransition(label = "route").animateFloat(0f, 1f,
            infiniteRepeatable(tween(1900, easing = LinearEasing)), label = "wave")
    } else null
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed && !reduced) .91f else 1f, tween(130), label = "press")
    val diameter = (110f * (1 - focus * .38f + lock * .21f)).dp
    Box(Modifier.fillMaxWidth().height(height).clip(RectangleShape), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val pixelsPerDegree = size.width / 360f * (1.03f + focus * if (region != null) 1.22f else .08f)
            val camera = Offset(0f, -12f) * (1 - focus) + (region ?: Offset(0f, -12f)) * focus
            val progress = if (pending && !reduced) wave?.value ?: .56f else .56f
            val unit = size.minDimension * .45f
            drawSoftGlow(center, unit * 1.45f, IceDeep, .13f + .12f * focus)
            fun map(lens: Float) {
                val s = pixelsPerDegree * lens
                withTransform({
                    translate(center.x, center.y)
                    scale(s, s, Offset.Zero)
                    translate(-camera.x, -camera.y)
                }) {
                    for (i in -1..1) translate(360f * i, 0f) {
                        land?.let {
                            drawPath(it, Ice.copy(alpha = .085f + .06f * focus))
                            drawPath(it, Ice.copy(alpha = .22f), style = Stroke(width = .65.dp.toPx() / s))
                        }
                        for (x in -180 until 180 step 30) drawLine(Ice.copy(alpha = .05f), Offset(x.toFloat(), -60f), Offset(x.toFloat(), 80f), .55.dp.toPx() / s)
                        for (y in -60..60 step 30) drawLine(Ice.copy(alpha = .05f), Offset(-180f, y.toFloat()), Offset(180f, y.toFloat()), .55.dp.toPx() / s)
                    }
                }
            }
            map(1f)
            val radius = 55.dp.toPx() * (1 - focus * .38f + lock * .21f)
            val glass = Path().apply { addOval(androidx.compose.ui.geometry.Rect(center, radius)) }
            clipPath(glass) { map(1.19f) }
            if (focus > 0f) {
                val start = center + Offset(-size.width * .52f, unit * .41f)
                val mid = center + Offset(-size.width * .27f, -unit * 1.26f)
                val arc = Path().apply {
                    moveTo(start.x, start.y)
                    quadraticBezierTo(mid.x, mid.y, center.x, center.y)
                }
                drawPath(arc, Ice.copy(alpha = .46f * focus), style = Stroke(1.25.dp.toPx()))
                if (pending && !reduced) {
                    repeat(22) { i ->
                        val t = (progress * 1.32f - i * .009f).coerceIn(0f, 1f)
                        val dot = start * ((1 - t) * (1 - t)) + mid * (2 * t * (1 - t)) + center * (t * t)
                        drawCircle(Snow.copy(alpha = (1 - i / 22f) * focus), (2.5f - i * .085f).dp.toPx(), dot)
                    }
                }
            }
            repeat(3) { i ->
                val p = (progress + i / 3f) % 1f
                val extent = if (pending) p else .28f + i * .32f
                val r = radius + (unit - radius) * extent * (1 - lock * .57f)
                val opacity = if (pending) .65f * (1 - p) else .21f - .046f * i
                drawCircle(Ice.copy(alpha = opacity), r, center, style = Stroke(1.dp.toPx()))
            }
        }
        if (Build.VERSION.SDK_INT >= 31) {
            Canvas(Modifier.size(diameter).clip(CircleShape).blur(12.dp)) {
                drawCircle(IceDeep.copy(alpha = .48f), size.width * .42f, center + Offset(0f, size.height * .15f))
                drawCircle(Snow.copy(alpha = .46f), size.width * .14f, center * .52f)
            }
        }
        GlassBox(Modifier.size(diameter).scale(press).clip(CircleShape)
            .clickable(interactionSource = interaction, indication = null, enabled = phase != Phase.Stopping,
                role = Role.Button, onClickLabel = action, onClick = toggle), CircleShape, .33f, strong = true, sheen = pending) {
            val glyph = when {
                linked -> Glyph.Shield
                pending -> Glyph.Close
                else -> Glyph.Power
            }
            Icon(glyph, action, Modifier.align(Alignment.Center).size(diameter * .5f), tint = if (linked) Color.Unspecified else Snow)
        }
    }
}
