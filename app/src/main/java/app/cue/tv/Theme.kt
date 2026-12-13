package app.cue.tv

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import java.util.Locale

object K {
    val Bg = Color(0xFF0A0B0E)
    val Surface = Color(0xFF15171C)
    val Surface2 = Color(0xFF1E2128)
    val Line = Color(0x1FFFFFFF)
    val Text = Color(0xFFF2F3F5)
    val Text2 = Color(0xFFB4B9C3)
    val Text3 = Color(0xFF7D838F)
    val Focus = Color(0xFFFFFFFF)
    val Imdb = Color(0xFFF5C518)
    val Tomato = Color(0xFFFA4A2E)
    /** The brand's single accent colour (the dot in the icon); used sparingly and deliberately */
    val Accent = Color(0xFFFF5C39)

    val Inter = FontFamily(
        Font(R.font.inter_regular, FontWeight.Normal),
        Font(R.font.inter_medium, FontWeight.Medium),
        Font(R.font.inter_semibold, FontWeight.SemiBold),
        Font(R.font.inter_bold, FontWeight.Bold),
    )

    fun t(size: TextUnit, weight: FontWeight = FontWeight.Normal, color: Color = Text, ls: TextUnit = 0.sp, lh: TextUnit = TextUnit.Unspecified) =
        TextStyle(fontFamily = Inter, fontSize = size, fontWeight = weight, color = color, letterSpacing = ls, lineHeight = lh)
}

/** Material "thumb_up" path (Apache 2.0) */
private const val THUMB =
    "M1,21h4V9H1v12zM23,10c0,-1.1 -0.9,-2 -2,-2h-6.31l0.95,-4.57 0.03,-0.32c0,-0.41 -0.17,-0.79 -0.44,-1.06L14.17,1 7.59,7.59C7.22,7.95 7,8.45 7,9v10c0,1.1 0.9,2 2,2h9c0.83,0 1.54,-0.5 1.84,-1.22l3.02,-7.05c0.09,-0.23 0.14,-0.47 0.14,-0.73v-2z"

val ThumbUp: ImageVector by lazy {
    ImageVector.Builder("thumbUp", 24.dp, 24.dp, 24f, 24f)
        .addPath(PathParser().parsePathString(THUMB).toNodes(), fill = SolidColor(Color.White)).build()
}
val ThumbDown: ImageVector by lazy {
    ImageVector.Builder("thumbDown", 24.dp, 24.dp, 24f, 24f)
        .addGroup(rotate = 180f, pivotX = 12f, pivotY = 12f)
        .addPath(PathParser().parsePathString(THUMB).toNodes(), fill = SolidColor(Color.White))
        .clearGroup().build()
}

@Composable
fun ImdbBadge(score: Double, big: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.clip(RoundedCornerShape(3.dp)).background(K.Imdb)
                .padding(horizontal = if (big) 5.dp else 3.dp, vertical = 1.dp)
        ) { Text("IMDb", style = K.t(if (big) 11.sp else 8.sp, FontWeight.Bold, Color.Black)) }
        Spacer(Modifier.width(if (big) 7.dp else 3.dp))
        Text(String.format(Locale.US, "%.1f", score), style = K.t(if (big) 17.sp else 11.sp, FontWeight.SemiBold), maxLines = 1, softWrap = false)
    }
}

@Composable
fun TomatoBadge(score: Int, big: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val d: Dp = if (big) 14.dp else 8.dp
        Canvas(Modifier.size(d)) {
            drawCircle(if (score >= 60) K.Tomato else Color(0xFF7CB342))
        }
        Spacer(Modifier.width(if (big) 7.dp else 4.dp))
        Text("$score%", style = K.t(if (big) 17.sp else 11.sp, FontWeight.SemiBold), maxLines = 1, softWrap = false)
    }
}

@Composable
fun Scores(t: Title, big: Boolean = false) {
    Row(horizontalArrangement = Arrangement.spacedBy(if (big) 18.dp else 7.dp), verticalAlignment = Alignment.CenterVertically) {
        t.imdb?.let { ImdbBadge(it, big) }
        t.rt?.let { TomatoBadge(it, big) }
        if (t.imdb == null && t.rt == null && Providers.YOUTUBE !in t.platforms) Text("No ratings yet", style = K.t(if (big) 15.sp else 11.sp, color = K.Text3))
    }
}

/** "Cue" wordmark + orange dot (same as the icon) */
@Composable
fun Wordmark(size: Int = 22) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text("Cue", style = K.t(size.sp, FontWeight.Bold, ls = (-0.02 * size).sp))
        Spacer(Modifier.width((size * 0.12f).dp))
        Box(Modifier.padding(bottom = (size * 0.2f).dp).size((size * 0.26f).dp).clip(CircleShape).background(K.Accent))
    }
}

/**
 * Extracts the poster's dominant colour, spread behind the screen as "ambient light".
 * Computed on a tiny copy (32x18) as the average of the most saturated pixels.
 */
@Composable
fun rememberAmbient(url: String?): Color {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var target by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(K.Bg) }
    androidx.compose.runtime.LaunchedEffect(url) {
        if (url == null) return@LaunchedEffect
        val req = coil.request.ImageRequest.Builder(ctx).data(url).size(32, 18).allowHardware(false).build()
        val bmp = (coil.Coil.imageLoader(ctx).execute(req).drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap ?: return@LaunchedEffect
        target = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { ambientOf(bmp) }
    }
    return androidx.compose.animation.animateColorAsState(target, androidx.compose.animation.core.tween(900), label = "amb").value
}

private fun ambientOf(b: android.graphics.Bitmap): Color {
    val hsv = FloatArray(3)
    val px = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
    val scored = px.map { p -> android.graphics.Color.colorToHSV(p, hsv); Triple(p, hsv[1] * hsv[2], hsv[2]) }
        .filter { it.third > 0.12f }
        .sortedByDescending { it.second }
    val top = scored.take(maxOf(1, scored.size / 3))
    if (top.isEmpty()) return K.Bg
    var r = 0f; var g = 0f; var bl = 0f
    top.forEach { (p, _, _) -> r += android.graphics.Color.red(p); g += android.graphics.Color.green(p); bl += android.graphics.Color.blue(p) }
    val n = top.size.toFloat()
    android.graphics.Color.RGBToHSV((r / n).toInt(), (g / n).toInt(), (bl / n).toInt(), hsv)
    hsv[1] = hsv[1].coerceIn(0.25f, 0.75f)
    hsv[2] = 0.62f
    return Color(android.graphics.Color.HSVToColor(hsv))
}

@Composable
fun PlatformTag(p: Provider) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(p.color))
        Spacer(Modifier.width(7.dp))
        Text(p.label, style = K.t(14.sp, FontWeight.Medium, K.Text2))
    }
}
