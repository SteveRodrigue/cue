package app.cue.tv

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import kotlinx.coroutines.delay

/*
 * Shared two-pane building blocks for Settings and the first-run flow, in the same dark language as the rest of the app:
 * a calm context panel on the left, a list of rows on the right, the white pill as focus.
 */

/** How much a feature matters for privacy, shown with its description in Settings. */
internal enum class Privacy(val label: String) { NONE("None"), LOW("Low"), MEDIUM("Medium"), HIGH("High") }

/** What the left pane shows: a title, a short explanation, an optional privacy rating and the current value in large type. */
internal data class PaneInfo(val title: String, val body: String, val value: String? = null, val privacy: Privacy? = null)

/** One row of the right pane. [info] replaces the page-level text in the left pane while the row is focused. */
internal class PaneRowSpec(
    val key: String,
    val label: String,
    val value: String? = null,
    /** A small chevron: the row opens a sub-page */
    val chevron: Boolean = false,
    /** A checkmark on the right: the item is selected */
    val checked: Boolean = false,
    val info: PaneInfo? = null,
    /** Extra space above the row, to set action rows apart from the options */
    val gapBefore: Boolean = false,
    /** The page's main action: drawn as a button instead of an option row */
    val button: Boolean = false,
    /** Only for [button]: false draws it muted. It keeps focus, so the left pane can say what is missing */
    val ready: Boolean = true,
    val onClick: () -> Unit,
)

internal val PaneSlide = tween<Float>(250, easing = FastOutSlowInEasing)

/** Left pane (about 40%) and right pane (about 60%). */
@Composable
internal fun TwoPane(modifier: Modifier = Modifier, left: @Composable () -> Unit, right: @Composable () -> Unit) {
    Row(modifier.fillMaxSize()) {
        androidx.compose.foundation.layout.Box(Modifier.weight(0.4f).fillMaxSize()) { left() }
        androidx.compose.foundation.layout.Box(Modifier.weight(0.6f).fillMaxSize()) { right() }
    }
}

/**
 * The left pane's content. The text crossfades when the focused row changes; a changed value alone (a toggled
 * checkbox) updates in place.
 */
@Composable
internal fun ContextPanel(
    info: PaneInfo,
    modifier: Modifier = Modifier,
    header: (@Composable () -> Unit)? = null,
    status: String? = null,
    statusIsError: Boolean = false,
) {
    Column(modifier.fillMaxSize().padding(end = 36.dp)) {
        if (header != null) { header(); Spacer(Modifier.height(8.dp)) }
        Spacer(Modifier.weight(1f))
        AnimatedContent(
            targetState = info,
            contentKey = { it.title to it.body },
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
            label = "context",
        ) { i ->
            Column {
                Text(i.title, maxLines = 3, overflow = TextOverflow.Ellipsis, style = K.t(38.sp, FontWeight.Bold, ls = (-0.5).sp, lh = 44.sp).copy(lineBreak = LineBreak.Heading))
                Spacer(Modifier.height(14.dp))
                Text(i.body, style = K.t(20.sp, color = K.Text2, lh = 30.sp))
                if (i.privacy != null) {
                    Spacer(Modifier.height(14.dp))
                    Text("Privacy impact: ${i.privacy.label}", style = K.t(20.sp, FontWeight.SemiBold, lh = 30.sp))
                }
                if (i.value != null) {
                    Spacer(Modifier.height(30.dp))
                    Text(i.value, maxLines = 2, overflow = TextOverflow.Ellipsis, style = K.t(34.sp, FontWeight.SemiBold, lh = 40.sp).copy(lineBreak = LineBreak.Heading))
                }
            }
        }
        Spacer(Modifier.weight(1.2f))
        if (status != null) {
            Text(status, maxLines = 2, overflow = TextOverflow.Ellipsis, style = K.t(18.sp, color = if (statusIsError) K.Tomato else K.Text3, lh = 26.sp))
        }
    }
}

/**
 * The list of rows. The row for [focusKey] (default: the first) takes focus when the list appears, so a page never
 * starts without a visible focus. [onFocused] reports the key of the row that gains focus.
 */
@Composable
internal fun PaneList(rows: List<PaneRowSpec>, focusKey: String?, onFocused: (String) -> Unit, modifier: Modifier = Modifier) {
    val idx = rows.indexOfFirst { it.key == focusKey }.coerceAtLeast(0)
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (idx - 2).coerceAtLeast(0))
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(80); runCatching { first.requestFocus() } }
    val target = rows.getOrNull(idx)?.key
    LazyColumn(
        modifier.fillMaxSize()
            // Coming from the left menu: the row that last had focus, or the starting row, not the one nearest to the menu
            .focusRestorer(first)
            // Soft top and bottom edges instead of a hard cut where the list scrolls
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val fade = 56.dp.toPx() / size.height
                drawRect(
                    Brush.verticalGradient(0f to Color.Transparent, fade to Color.Black, 1f - fade to Color.Black, 1f to Color.Transparent),
                    blendMode = BlendMode.DstIn,
                )
            },
        state = state,
        contentPadding = PaddingValues(start = 16.dp, end = 40.dp, top = 40.dp, bottom = 90.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(rows, key = { it.key }) { r ->
            Column {
                if (r.gapBefore) Spacer(Modifier.height(22.dp))
                val m = Modifier.then(if (r.key == target) Modifier.focusRequester(first) else Modifier).onFocusChanged { if (it.hasFocus) onFocused(r.key) }
                if (r.button) PaneButton(r, m) else PaneRow(r, m)
            }
        }
    }
}

/** A filled pill as wide as its label, in the accent colour until it takes the white focus. */
@Composable
private fun PaneButton(r: PaneRowSpec, modifier: Modifier) {
    Surface(
        onClick = r.onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (r.ready) K.Accent else Color.White.copy(alpha = 0.06f),
            contentColor = if (r.ready) Color.Black else K.Text3,
            focusedContainerColor = if (r.ready) K.Focus else Color.White.copy(alpha = 0.24f),
            focusedContentColor = if (r.ready) Color.Black else K.Text,
        ),
    ) {
        Text(
            r.label, maxLines = 1, softWrap = false, style = K.t(20.sp, FontWeight.SemiBold, LocalContentColor.current),
            modifier = Modifier.padding(horizontal = 36.dp, vertical = 15.dp),
        )
    }
}

@Composable
private fun PaneRow(r: PaneRowSpec, modifier: Modifier) {
    Surface(
        onClick = r.onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.06f), contentColor = K.Text,
            focusedContainerColor = K.Focus, focusedContentColor = Color.Black,
        ),
    ) {
        val cc = LocalContentColor.current
        Row(Modifier.padding(horizontal = 22.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(r.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = K.t(20.sp, FontWeight.Medium, cc), modifier = Modifier.weight(1f))
            if (r.value != null) {
                Spacer(Modifier.width(16.dp))
                Text(r.value, maxLines = 1, overflow = TextOverflow.Ellipsis, style = K.t(18.sp, color = cc.copy(alpha = 0.65f)), modifier = Modifier.widthIn(max = 260.dp))
            }
            if (r.chevron) {
                Spacer(Modifier.width(14.dp))
                Canvas(Modifier.size(width = 9.dp, height = 15.dp)) {
                    val p = Path().apply { moveTo(size.width * 0.15f, size.height * 0.05f); lineTo(size.width * 0.9f, size.height * 0.5f); lineTo(size.width * 0.15f, size.height * 0.95f) }
                    drawPath(p, cc.copy(alpha = 0.55f), style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
            if (r.checked) {
                Spacer(Modifier.width(14.dp))
                Canvas(Modifier.size(20.dp)) {
                    val p = Path().apply { moveTo(size.width * 0.1f, size.height * 0.55f); lineTo(size.width * 0.4f, size.height * 0.85f); lineTo(size.width * 0.92f, size.height * 0.18f) }
                    drawPath(p, cc, style = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
        }
    }
}

/** "1 service" / "9 services" */
internal fun count(n: Int, one: String, many: String) = if (n == 1) "1 $one" else "$n $many"

/** Compact list of [labels] for a row value. */
internal fun summary(labels: List<String>, none: String, max: Int = 2): String = when {
    labels.isEmpty() -> none
    labels.size <= max -> labels.joinToString(", ")
    else -> labels.take(max).joinToString(", ") + " +${labels.size - max}"
}
