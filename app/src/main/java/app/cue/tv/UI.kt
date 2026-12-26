package app.cue.tv

import androidx.compose.animation.animateContentSize
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import androidx.tv.material3.darkColorScheme
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.text.NumberFormat
import androidx.compose.material.icons.Icons
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import java.util.Locale

// ======================================================================
//  App shell
// ======================================================================

@Composable
fun App(vm: AppVm = viewModel()) {
    MaterialTheme(colorScheme = darkColorScheme(primary = K.Focus, background = K.Bg, surface = K.Surface)) {
        val quickOpen = vm.quick.collectAsState().let { st -> remember { androidx.compose.runtime.derivedStateOf { st.value != null } } }
        androidx.compose.runtime.CompositionLocalProvider(LocalQuick provides { t: Title -> vm.quick.value = t }, LocalQuickOpen provides quickOpen, LocalShown provides remember { mutableStateMapOf() }) {
        Surface(Modifier.fillMaxSize(), colors = SurfaceDefaults.colors(containerColor = K.Bg)) {
            val catalog by vm.catalog.collectAsState()
            val syncing by vm.syncing.collectAsState()
            val error by vm.error.collectAsState()
            var stack by remember { mutableStateOf(listOf<Title>()) }
            val c = catalog
            val needsSetup by vm.needsSetup.collectAsState()
            when {
                c == null && needsSetup -> SetupScreen { country, codes -> vm.finishSetup(country, codes) }
                c == null -> SyncScreen(syncing, error) { vm.refresh() }
                else -> {
                    // The home screen stays in composition, so focus and scroll position survive navigating back
                    val okHeld = remember { mutableStateOf(false) }
                    Box(Modifier.fillMaxSize().onPreviewKeyEvent { e ->
                        if (e.key in OK_KEYS) okHeld.value = e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown
                        false
                    }) {
                        val tonightOpen by vm.tonight.collectAsState()
                        val q by vm.question.collectAsState()
                        val qm by vm.quick.collectAsState()
                        // The question and the quick menu open on top of everything else
                        val covered = q != null || qm != null
                        HomeScreen(vm, c, syncing, error, active = stack.isEmpty() && !tonightOpen && !quickOpen.value) { stack = listOf(it) }
                        if (tonightOpen) TonightSheet(vm, c, active = stack.isEmpty() && !covered) { stack = listOf(it) }
                        stack.lastOrNull()?.let { top ->
                            BackHandler { stack = stack.dropLast(1) }
                            Box(Modifier.fillMaxSize().background(K.Bg).trapFocus(!covered)) {
                                androidx.compose.runtime.key(top.id) { DetailScreen(vm, c, top, active = !covered, back = { stack = stack.dropLast(1) }) { stack = stack + it } }
                            }
                        }
                        q?.let { WatchedQuestion(vm, it) }
                        qm?.let { QuickMenu(vm, it, okHeld) }
                    }
                }
            }
        }
    }
        }
}

@Composable
private fun SyncScreen(syncing: Pair<Int, String>?, error: String?, retry: () -> Unit) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Wordmark(44)
        Spacer(Modifier.height(26.dp))
        // Until the first sync starts (or fails) only the wordmark shows, so the first-run flow does not flash a "building" screen
        if (syncing != null || error != null) Text("Building your library", style = K.t(22.sp, FontWeight.SemiBold, K.Text2))
        Spacer(Modifier.height(22.dp))
        if (syncing != null) {
            Box(Modifier.width(420.dp).height(3.dp).clip(CircleShape).background(K.Surface2)) {
                Box(Modifier.fillMaxWidth(syncing.first / 100f).fillMaxHeight().background(K.Accent))
            }
            Spacer(Modifier.height(14.dp))
            Text(syncing.second, style = K.t(15.sp, color = K.Text2))
            Spacer(Modifier.height(4.dp))
            Text("First run takes a couple of minutes.", style = K.t(13.sp, color = K.Text3))
        }
        if (error != null) {
            Text(error, style = K.t(14.sp, color = K.Tomato)); Spacer(Modifier.height(14.dp))
            Pill("Try again", onClick = retry)
        }
    }
}

// ======================================================================
//  Building blocks
// ======================================================================

@Composable
fun Pill(
    label: String,
    selected: Boolean = false,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    size: Int = 15,
    focusedScale: Float = 1.06f,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusedScale),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Color.White.copy(alpha = 0.16f) else Color.Transparent,
            contentColor = if (selected) K.Text else K.Text2,
            focusedContainerColor = K.Focus,
            focusedContentColor = Color.Black,
        ),
    ) {
        Row(Modifier.padding(horizontal = 15.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Image(icon, null, Modifier.size((size + 3).dp), colorFilter = ColorFilter.tint(LocalContentColor.current))
                Spacer(Modifier.width(8.dp))
            }
            Text(label, maxLines = 1, softWrap = false, style = K.t(size.sp, FontWeight.Medium, LocalContentColor.current))
        }
    }
}

private val CARD_W = 128.dp
private const val CONTINUE = "Continue watching"

val LocalQuick = androidx.compose.runtime.staticCompositionLocalOf<(Title) -> Unit> { {} }
val LocalQuickOpen = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.runtime.State<Boolean>> { mutableStateOf(false) }

/** For each list on screen, the version of the marks it was built with. The quick menu waits for them before it gives up the focus. */
private val LocalShown = androidx.compose.runtime.staticCompositionLocalOf<MutableMap<Any, Int>> { mutableStateMapOf() }

/** For a list that marks can change: call the result with the version of the marks once the list is up to date. */
@Composable
private fun rememberShown(): (Int) -> Unit {
    val shown = LocalShown.current
    val list = remember { Any() }
    DisposableEffect(Unit) { onDispose { shown.remove(list) } }
    return { ver -> shown[list] = ver }
}

/** Opens the quick menu for a card, and gives focus back to the card ([self]) when the menu closes. */
@Composable
private fun rememberQuick(self: FocusRequester): (Title) -> Unit {
    val quick = LocalQuick.current
    val menuOpen by LocalQuickOpen.current
    var pressed by remember { mutableStateOf(false) }
    LaunchedEffect(menuOpen) { if (!menuOpen && pressed) { pressed = false; runCatching { self.requestFocus() }; delay(40); runCatching { self.requestFocus() } } }
    return { t -> pressed = true; quick(t) }
}

@Composable
fun PosterCard(
    t: Title,
    myRating: Int? = null,
    watched: Boolean = false,
    modifier: Modifier = Modifier,
    onFocus: (Title) -> Unit = {},
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val self = remember { FocusRequester() }
    val quick = rememberQuick(self)
    Column(Modifier.width(CARD_W)) {
        Surface(
            onClick = onClick,
            onLongClick = { quick(t) },
            modifier = modifier.focusRequester(self).width(CARD_W).aspectRatio(2f / 3f)
                .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus(t) },
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
            glow = ClickableSurfaceDefaults.glow(
                focusedGlow = androidx.tv.material3.Glow(elevationColor = Color.Black.copy(alpha = 0.85f), elevation = 18.dp),
            ),
            colors = ClickableSurfaceDefaults.colors(containerColor = K.Surface, focusedContainerColor = K.Surface),
        ) {
            Box(Modifier.fillMaxSize()) {
                if (t.poster != null) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current).data(t.poster).crossfade(120).size(272, 408).build(),
                        contentDescription = t.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(t.title, style = K.t(12.sp, FontWeight.Medium), modifier = Modifier.padding(10.dp))
                }
                if (focused) Row(Modifier.align(Alignment.BottomStart).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    val many = t.platforms.size > 1
                    t.platforms.forEach { p ->
                        Box(
                            Modifier.clip(RoundedCornerShape(4.dp)).background(Color.Black.copy(alpha = 0.72f)).padding(horizontal = 5.dp, vertical = 2.dp),
                        ) {
                            Text(if (many) p.tiny else p.short, maxLines = 1, softWrap = false, style = K.t(9.sp, FontWeight.Bold, p.color))
                        }
                    }
                }
                Row(Modifier.align(Alignment.TopEnd).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (watched) WatchedBadge()
                    if (myRating != null) CardBadge { Image(if (myRating < 0) ThumbDown else ThumbUp, null, Modifier.size(12.dp)) }
                }
            }
        }
        // Apple TV style: the area under the card only fills while focused; space is reserved so the layout does not jump
        Spacer(Modifier.height(12.dp))
        // The title is already on the poster: only the scores are shown below, while focused
        Box(Modifier.height(18.dp).alpha(if (focused) 1f else 0f)) { Scores(t) }
    }
}

/** A small round mark in the corner of a poster. */
@Composable
private fun CardBadge(content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.size(22.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.7f)), contentAlignment = Alignment.Center, content = content)
}

@Composable
private fun WatchedBadge() = CardBadge { Image(Icons.Outlined.Check, "Watched", Modifier.size(14.dp), colorFilter = ColorFilter.tint(K.Text)) }

/**
 * The focused title's backdrop fills the screen; the text side and bottom fade into the background.
 * The poster colour spreads from the bottom as a soft glow (ambilight feel).
 */
@Composable
private fun BoxScope.Backdrop(t: Title?, heightFraction: Float = 0.78f, dim: Float = 0f) {
    val url = t?.backdrop ?: t?.poster
    val amb = rememberAmbient(url)
    Crossfade(targetState = url, animationSpec = tween(420), label = "bd", modifier = Modifier.fillMaxSize()) { u ->
        if (u != null) {
            val s = remember { androidx.compose.animation.core.Animatable(1.045f) }
            LaunchedEffect(Unit) { s.animateTo(1f, tween(1800, easing = androidx.compose.animation.core.LinearOutSlowInEasing)) }
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(u).size(1280, 720).build(),
                contentDescription = null, contentScale = ContentScale.Crop, alpha = 1f - dim,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    scaleX = s.value; scaleY = s.value
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.75f, 0.25f)
                },
            )
        }
    }
    Box(
        Modifier.fillMaxSize().background(
            Brush.horizontalGradient(0f to K.Bg.copy(alpha = 0.97f), 0.32f to K.Bg.copy(alpha = 0.86f), 0.58f to K.Bg.copy(alpha = 0.32f), 0.8f to Color.Transparent),
        ),
    )
    val f = heightFraction.coerceIn(0.4f, 1f)
    val bottom = if (f >= 1f) Brush.verticalGradient(0.45f to Color.Transparent, 1f to K.Bg.copy(alpha = 0.8f))
    else Brush.verticalGradient(f * 0.5f to Color.Transparent, f to K.Bg.copy(alpha = 0.96f), 1f to K.Bg)
    Box(Modifier.fillMaxSize().background(bottom))
    Box(
        Modifier.fillMaxSize().drawWithContent {
            drawRect(
                Brush.radialGradient(
                    listOf(amb.copy(alpha = 0.32f), amb.copy(alpha = 0.10f), Color.Transparent),
                    center = androidx.compose.ui.geometry.Offset(size.width * 0.3f, size.height * 1.08f),
                    radius = size.width * 0.78f,
                ),
            )
        },
    )
}

private fun metaLine(t: Title, total: Boolean = false): String = listOfNotNull(
    t.year?.toString(),
    if (t.isShow) (t.seasons?.let { if (it == 1) "1 season" else "$it seasons" } ?: "Series") else t.runtime?.let { formatRuntime(it) },
    if (t.isShow) t.episodes?.let { "$it episodes" } else null,
    t.totalMinutes?.takeIf { total }?.let { m -> if (m >= 90) "~${(m + 30) / 60}h total" else "~${m}m total" },
    t.mainCountry?.let { countryName(it) },
).joinToString("   ·   ")

private fun formatRuntime(m: Int) = if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m"

/** Info block shown over the backdrop for the focused title. */
@Composable
private fun HeroInfo(t: Title?, watched: Boolean, compact: Boolean = false, width: androidx.compose.ui.unit.Dp? = null, titleWidth: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp.Unspecified) {
    if (t == null) return
    Column(Modifier.width(width ?: if (compact) 620.dp else 560.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { t.platforms.forEach { PlatformTag(it) } }
        Spacer(Modifier.height(6.dp))
        Text(
            t.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = K.t(if (compact) 24.sp else 30.sp, FontWeight.Bold, lh = if (compact) 28.sp else 34.sp, ls = (-0.6).sp),
            modifier = Modifier.widthIn(max = titleWidth),
        )
        Spacer(Modifier.height(6.dp))
        Text(metaLine(t), maxLines = 1, style = K.t(14.sp, FontWeight.Medium, K.Text2))
        if (t.genres.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(t.genres.take(3).joinToString("  ·  "), maxLines = 1, style = K.t(13.sp, color = K.Text3))
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Scores(t, big = true)
            if (watched) {
                Spacer(Modifier.width(18.dp))
                Text("Watched", style = K.t(13.sp, FontWeight.Medium, K.Text3))
            }
        }
        if (!compact) {
            Spacer(Modifier.height(8.dp))
            Text(
                t.description ?: t.genres.joinToString(" · "), maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = K.t(15.sp, color = K.Text2, lh = 21.sp), modifier = Modifier.width(480.dp),
            )
        }
    }
}

// ======================================================================
//  Home
// ======================================================================

private enum class Tab(val label: String, val kind: Kind = Kind.ALL) {
    FOR_YOU("For You"), SERIES("Series", Kind.SHOW), FILMS("Films", Kind.MOVIE), EXPLORE("Explore"), SEARCH("Search"),
    /** Reached from the bottom of the rail, not from the main tab list */
    SETTINGS("Settings")
}
private val Tab.isBrowse get() = this == Tab.FOR_YOU || this == Tab.SERIES || this == Tab.FILMS

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun HomeScreen(vm: AppVm, c: Catalog, syncing: Pair<Int, String>?, error: String?, active: Boolean, open: (Title) -> Unit) {
    var tab by rememberSaveable { mutableStateOf(Tab.FOR_YOU) }
    // Picking Settings in the menu while it is already shown opens it afresh, on its first row
    var settingsOpened by remember { mutableStateOf(0) }
    BackHandler(enabled = active && tab != Tab.FOR_YOU) { tab = Tab.FOR_YOU }
    var focusedTitle by remember { mutableStateOf<Title?>(null) }
    var hero by remember { mutableStateOf<Title?>(null) }
    LaunchedEffect(focusedTitle) { delay(180); hero = focusedTitle } // debounce while scrolling fast

    // When a layer above closes, the system hands the focus to the first item it finds, often the left menu.
    // Send it to the card the layer was opened from instead; without such a card the default applies.
    val restore = remember { FocusRequester() }
    Box(Modifier.fillMaxSize().focusProperties { onEnter = { runCatching { restore.requestFocus() } } }.focusGroup()) {
        if (tab != Tab.SEARCH && tab != Tab.SETTINGS) Backdrop(hero, heightFraction = if (tab.isBrowse) 0.72f else 0.5f, dim = if (tab == Tab.EXPLORE) 0.35f else 0f)
        var mode by remember { mutableStateOf(vm.taste.mode) }
        val showWatched by vm.showWatched.collectAsState()
        val setShowWatched = { on: Boolean -> vm.setShowWatched(on) }
        Column(Modifier.fillMaxSize().padding(start = 64.dp, top = 22.dp).clipToBounds()) {
            when (tab) {
                Tab.FOR_YOU, Tab.SERIES, Tab.FILMS -> androidx.compose.runtime.key(tab) {
                    ForYou(vm, c, hero, mode, { mode = it; vm.taste.mode = it }, showWatched, setShowWatched, tab.kind, active, restore, { focusedTitle = it }, open)
                }
                Tab.EXPLORE -> Explore(vm, c, hero, showWatched, setShowWatched, active, restore, { focusedTitle = it }, open)
                Tab.SEARCH -> SearchTab(vm, c, open)
                Tab.SETTINGS -> androidx.compose.runtime.key(settingsOpened) {
                    SettingsScreen(c, syncing, error, vm.langLookup.collectAsState().value)
                }
            }
        }
        // Left menu: opens on a left press from any row
        Rail(vm, c, tab, syncing, error, mode, { mode = it; vm.taste.mode = it }) { if (it == Tab.SETTINGS) settingsOpened++; tab = it }
    }
}

private val Tab.icon: ImageVector
    get() = when (this) {
        Tab.FOR_YOU -> Icons.Outlined.Home
        Tab.SERIES -> Icons.Outlined.Tv
        Tab.FILMS -> Icons.Outlined.Movie
        Tab.EXPLORE -> Icons.Outlined.Tune
        Tab.SEARCH -> Icons.Outlined.Search
        Tab.SETTINGS -> Icons.Outlined.Settings
    }

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Rail(
    vm: AppVm, c: Catalog, tab: Tab, syncing: Pair<Int, String>?, error: String?,
    mode: Mode, setMode: (Mode) -> Unit, select: (Tab) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val reqs = remember { Tab.entries.associateWith { FocusRequester() } }
    val fm = androidx.compose.ui.platform.LocalFocusManager.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // Close the menu when a tab is picked: focus moves into the new page's content
    val go: (Tab) -> Unit = { t ->
        select(t)
        scope.launch {
            repeat(6) {
                delay(120)
                if (!open) return@launch
                fm.moveFocus(androidx.compose.ui.focus.FocusDirection.Right)
            }
        }
    }
    val w by androidx.compose.animation.core.animateDpAsState(if (open) 250.dp else 64.dp, label = "rail")
    val shade by androidx.compose.animation.core.animateFloatAsState(if (open) 1f else 0f, label = "shade")
    // While open the content behind it dims; while closed only a thin shadow remains
    if (shade > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f * shade)))
    Box(
        Modifier.fillMaxHeight().width(w)
            .background(Brush.horizontalGradient(0f to K.Bg.copy(alpha = 0.55f + 0.43f * shade), 1f to K.Bg.copy(alpha = 0.92f * shade)))
            .onFocusChanged { open = it.hasFocus }
            .focusProperties { enter = { reqs[tab] ?: FocusRequester.Default } }
            .focusGroup(),
    ) {
        Column(Modifier.fillMaxHeight().padding(start = 10.dp, end = 10.dp, top = 18.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.height(40.dp).padding(start = 12.dp).alpha(shade), contentAlignment = Alignment.CenterStart) { if (shade > 0.01f) Wordmark(20) }
            Tab.entries.filter { it != Tab.SETTINGS }.forEach { t ->
                RailItem(t.icon, t.label, selected = tab == t, open = open, modifier = Modifier.focusRequester(reqs.getValue(t))) { go(t) }
            }
            Spacer(Modifier.height(14.dp))
            RailItem(Icons.Outlined.NightsStay, "Tonight?", selected = false, open = open) { vm.tonight.value = true }
            Spacer(Modifier.weight(1f))
            RailItem(Tab.SETTINGS.icon, Tab.SETTINGS.label, selected = tab == Tab.SETTINGS, open = open, dim = true, modifier = Modifier.focusRequester(reqs.getValue(Tab.SETTINGS))) { go(Tab.SETTINGS) }
            val status = when {
                syncing != null -> "Updating · ${syncing.first}%"
                error != null -> "Update failed · retry"
                else -> "Refresh"
            }
            RailItem(Icons.Outlined.Refresh, status, selected = false, open = open, dim = true) { if (syncing == null) vm.refresh() }
        }
    }
}

@Composable
private fun RailItem(icon: ImageVector, label: String, selected: Boolean, open: Boolean, modifier: Modifier = Modifier, dim: Boolean = false, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(44.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Color.White.copy(alpha = if (open) 0.10f else 0.14f) else Color.Transparent,
            contentColor = when { selected -> K.Text; dim -> K.Text3; else -> K.Text2 },
            focusedContainerColor = K.Focus, focusedContentColor = Color.Black,
        ),
    ) {
        Row(Modifier.fillMaxSize().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                Image(icon, label, Modifier.size(if (dim) 19.dp else 22.dp), colorFilter = ColorFilter.tint(LocalContentColor.current))
            }
            if (open) {
                Spacer(Modifier.width(16.dp))
                Text(label, maxLines = 1, softWrap = false, style = K.t(if (dim) 13.sp else 16.sp, if (selected) FontWeight.SemiBold else FontWeight.Medium, LocalContentColor.current))
            }
        }
    }
}

/**
 * How far from your taste the recommendations go. Collapsed it shows the current mode; OK opens the three choices,
 * with a checkbox at the end that also lists watched titles.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TasteSwitch(mode: Mode, setMode: (Mode) -> Unit, showWatched: Boolean, setShowWatched: (Boolean) -> Unit, onExpanded: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) { onExpanded(expanded) }
    val reqs = remember { Mode.entries.associateWith { FocusRequester() } }
    var onWatched by remember { mutableStateOf(false) }
    // The current mode is the only choice that stays: focus moves there first, so it does not get lost
    BackHandler(enabled = expanded) { runCatching { reqs.getValue(mode).requestFocus() }; expanded = false }
    Column(modifier, horizontalAlignment = Alignment.End) {
        Row(
            Modifier.onFocusChanged { if (!it.hasFocus) expanded = false }
                .focusProperties { enter = { reqs.getValue(mode) } }.focusGroup()
                .clip(CircleShape).background(Color.Black.copy(alpha = 0.45f))
                .border(1.dp, Color.White.copy(alpha = 0.10f), CircleShape).padding(4.dp)
                .animateContentSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(Icons.Outlined.AutoAwesome, null, Modifier.padding(start = 10.dp, end = 4.dp).size(16.dp), colorFilter = ColorFilter.tint(K.Text2))
            // The current mode stays in place when the choices open, so focus never jumps away
            Mode.entries.filter { expanded || it == mode }.forEach { m ->
                androidx.compose.runtime.key(m) {
                    // No growth on focus: the frame around the choices would cut it off
                    Pill(m.label, selected = expanded && m == mode, size = 14, focusedScale = 1f, modifier = Modifier.focusRequester(reqs.getValue(m))) {
                        if (!expanded) expanded = true else { setMode(m); expanded = false }
                    }
                }
            }
            if (expanded) {
                Box(Modifier.padding(horizontal = 6.dp).width(1.dp).height(18.dp).background(Color.White.copy(alpha = 0.2f)))
                WatchedPill(showWatched, setShowWatched, Modifier.onFocusChanged { onWatched = it.isFocused })
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(when { expanded && onWatched -> "Also list what you have watched"; expanded -> "How far from your taste?"; else -> mode.hint }, maxLines = 1,
            style = K.t(13.sp, FontWeight.Medium, K.Text).copy(shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.9f), blurRadius = 10f)),
            modifier = Modifier.padding(end = 14.dp))
    }
}

/** The card that last had focus. If its title leaves the list, the card that takes its place is used instead. */
private class Spot(val id: String, val index: Int, val row: String = "", val rowIndex: Int = 0) {
    fun rowIn(rows: List<Row>) = rows.indexOfFirst { it.title == row }.takeIf { it >= 0 } ?: minOf(rowIndex, rows.lastIndex)
    fun indexIn(items: List<Title>) = items.indexOfFirst { it.id == id }.takeIf { it >= 0 } ?: minOf(index, items.lastIndex)
}

/** Whether the lists also show watched titles; the choice is shared by For You, Series, Films, Explore and Tonight. */
@Composable
private fun WatchedPill(on: Boolean, set: (Boolean) -> Unit, modifier: Modifier = Modifier, size: Int = 14) =
    // No growth on focus: the frame around it would cut it off
    Pill("Watched", icon = if (on) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank, size = size, focusedScale = 1f, modifier = modifier) { set(!on) }

@OptIn(ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ForYou(vm: AppVm, c: Catalog, hero: Title?, mode: Mode, setMode: (Mode) -> Unit, showWatched: Boolean, setShowWatched: (Boolean) -> Unit, kind: Kind, active: Boolean, restore: FocusRequester, onFocus: (Title) -> Unit, open: (Title) -> Unit) {
    val ver by vm.ratingsVersion.collectAsState()
    val markShown = rememberShown()
    val rows by produceState<List<Row>?>(null, c, ver, mode, kind, showWatched) {
        val at = ver
        value = withContext(Dispatchers.Default) {
            val r = ArrayList<Row>()
            if (kind == Kind.ALL) {
                // For You: personal rows only
                val rec = vm.taste.recommendations(c, limit = 140, mode = mode, withWatched = showWatched)
                r += Row("Series for you", rec.filter { it.isShow }.take(30).sortedWith(rtOrder))
                r += Row("Films for you", rec.filter { !it.isShow }.take(30).sortedWith(rtOrder))
                r += vm.taste.genreBest(c, Kind.ALL, 4, mode, showWatched)
            } else {
                // Series / Films: catalog rows; the personal rows from For You are not repeated here
                r += c.homeRows(kind).map { row -> Row(row.title, row.items.filter { !vm.taste.isHidden(it, showWatched) }) }
                r += vm.taste.genreBest(c, kind, 5, mode, showWatched)
                r += vm.taste.collections(c, kind, showWatched)
            }
            val ofKind = { t: Title -> kind == Kind.ALL || (kind == Kind.SHOW) == t.isShow }
            val cont = if (kind == Kind.ALL) vm.taste.continueRow(c) else emptyList()
            val mine = if (kind == Kind.ALL) vm.taste.myList(c) else emptyList()
            val done = if (kind == Kind.ALL) vm.taste.watchedList(c).take(40) else emptyList()
            listOfNotNull(
                cont.takeIf { it.isNotEmpty() }?.let { Row(CONTINUE, it) },
                mine.takeIf { it.isNotEmpty() }?.let { Row("My list", it) },
            ) + r.filter { it.items.size >= 4 }.distinctBy { it.title } +
                listOfNotNull(done.takeIf { it.isNotEmpty() }?.let { Row("Marked as watched", it) })
        }
        markShown(at)
    }
    val firstCard = remember { FocusRequester() }
    var didFocus by remember { mutableStateOf(false) }
    // After a mark the card may leave its row; keep focus at the same spot
    val last = remember { arrayOfNulls<Spot>(1) }
    var spot by remember { mutableStateOf<Spot?>(null) }
    var handledVer by remember { mutableStateOf(ver) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val rowsGroup = remember { FocusRequester() }
    // The open taste switch reaches over the end of a long title, so the title gets shorter meanwhile
    var choosing by remember { mutableStateOf(false) }
    /** Rows may have come or gone above it: a row outside the screen would take the focus without scrolling into view. */
    suspend fun showSpot() {
        val row = spot?.rowIn(rows?.takeIf { it.isNotEmpty() } ?: return) ?: return
        val info = listState.layoutInfo
        if (info.visibleItemsInfo.none { it.index == row && it.offset + it.size <= info.viewportEndOffset }) listState.scrollToItem(row)
    }
    LaunchedEffect(rows) {
        val r = rows ?: return@LaunchedEffect
        if (!didFocus) { r.firstOrNull()?.items?.firstOrNull()?.let(onFocus); delay(60); runCatching { firstCard.requestFocus() }; didFocus = true }
        else if (ver != handledVer) {
            handledVer = ver
            spot = last[0]
            delay(120)
            showSpot()
            if (active) runCatching { restore.requestFocus() }
        }
    }
    // The card to return to when the details or Tonight close
    LaunchedEffect(active) { if (!active) spot = last[0] else if (didFocus) { showSpot(); runCatching { restore.requestFocus() } } }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    BackHandler(enabled = active && listState.firstVisibleItemIndex > 0) {
        scope.launch { listState.scrollToItem(0); delay(30); runCatching { firstCard.requestFocus() } }
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(200.dp).padding(start = 24.dp, top = 4.dp)) {
            HeroInfo(hero, hero?.let { vm.taste.isWatched(it) && !vm.taste.isWatching(c, it) } ?: false, width = 500.dp, titleWidth = if (choosing) 415.dp else 500.dp)
            TasteSwitch(
                mode, setMode, showWatched, setShowWatched, { choosing = it },
                // Right from the left menu goes to the posters. This fails while there are none; the switch then takes the focus itself
                Modifier.align(Alignment.TopEnd).padding(end = 40.dp).focusProperties {
                    onEnter = { if (requestedFocusDirection == androidx.compose.ui.focus.FocusDirection.Right) runCatching { rowsGroup.requestFocus() } }
                }.focusGroup(),
            )
        }
        val list = rows
        // Changes together with the rows: each row then starts at its first poster, instead of leaving new ones off screen
        val listedWatched = remember(list) { showWatched }
        if (list == null) {
            Spacer(Modifier.height(1.dp))
        } else if (list.isEmpty()) {
            EmptyNote(
                c, Modifier.padding(start = 24.dp, top = 24.dp),
                hint = if (Settings.minImdb > 0.0 || Settings.minRt > 0) "Try lowering the minimum scores in Settings." else "Try loosening a filter.",
            )
        } else {
            val rowSpec = androidx.compose.foundation.gestures.LocalBringIntoViewSpec.current
            // Scroll so the focused poster sits at the top of the list together with its row title
            val headPx = with(androidx.compose.ui.platform.LocalDensity.current) { 60.dp.toPx() }
            val topAlign = remember(headPx) {
                object : androidx.compose.foundation.gestures.BringIntoViewSpec {
                    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = offset - headPx
                }
            }
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides topAlign) {
            LazyColumn(
                modifier = Modifier.focusRequester(rowsGroup).topFade(12.dp),
                state = listState,
                contentPadding = PaddingValues(top = 4.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                val spotRow = spot?.rowIn(list)
                itemsIndexed(list, key = { _, r -> r.title }) { ri, row ->
                    val spotIndex = if (ri == spotRow) spot?.indexIn(row.items) else null
                    Column {
                        Text(
                            row.title.substringBefore("  ·  "), style = K.t(18.sp, FontWeight.SemiBold, K.Text, ls = (-0.2).sp),
                            modifier = Modifier.padding(start = 24.dp, bottom = 12.dp),
                        )
                        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides rowSpec) {
                        LazyRow(
                            state = androidx.compose.runtime.key(listedWatched) { androidx.compose.foundation.lazy.rememberLazyListState() },
                            modifier = Modifier.focusRestorer(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            contentPadding = PaddingValues(start = 24.dp, end = 48.dp),
                        ) {
                            val track = { ii: Int -> { t: Title -> last[0] = Spot(t.id, ii, row.title, ri); onFocus(t) } }
                            if (row.title == CONTINUE) itemsIndexed(row.items, key = { _, t -> t.id }) { ii, t ->
                                WatchingCard(
                                    t, vm.taste.lastNote(c, t), track(ii),
                                    Modifier.width(400.dp).height(132.dp).then(if (ri == 0 && ii == 0) Modifier.focusRequester(firstCard) else Modifier)
                                        .then(if (ii == spotIndex) Modifier.focusRequester(restore) else Modifier),
                                ) { open(t) }
                            } else itemsIndexed(row.items, key = { _, t -> t.id }) { ii, t ->
                                PosterCard(
                                    t, remember(ver) { vm.taste.rating(t) }, remember(ver) { vm.taste.isWatched(t) },
                                    modifier = (if (ri == 0 && ii == 0) Modifier.focusRequester(firstCard) else Modifier)
                                        .then(if (ii == spotIndex) Modifier.focusRequester(restore) else Modifier),
                                    onFocus = track(ii),
                                ) { open(t) }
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

/** Shown when the filters (or an empty catalog) leave nothing to display. */
@Composable
private fun EmptyNote(c: Catalog, modifier: Modifier = Modifier, lead: String = "Nothing to show.", hint: String = "Try loosening a filter.") {
    val why = when {
        c.raw.isEmpty() -> "The catalog is empty. Try Refresh from the menu."
        c.titles.isEmpty() -> "Your settings hide every title. Review services, hidden genres, countries and language in Settings."
        else -> hint
    }
    Column(modifier.width(520.dp)) {
        Text(lead, style = K.t(18.sp, FontWeight.SemiBold, K.Text2))
        Spacer(Modifier.height(6.dp))
        Text(why, style = K.t(14.sp, color = K.Text3, lh = 20.sp))
    }
}

// ======================================================================
//  Explore
// ======================================================================

private data class Choice(val label: String, val apply: (Filters) -> Filters, val isOn: (Filters) -> Boolean)

@OptIn(ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Explore(vm: AppVm, c: Catalog, hero: Title?, showWatched: Boolean, setShowWatched: (Boolean) -> Unit, active: Boolean, restore: FocusRequester, onFocus: (Title) -> Unit, open: (Title) -> Unit) {
    var f by remember { mutableStateOf(Filters()) }
    var dialog by remember { mutableStateOf<Pair<String, List<Choice>>?>(null) }
    val ver by vm.ratingsVersion.collectAsState()
    val markShown = rememberShown()
    val results by produceState<List<Title>?>(null, c, f, ver, showWatched) {
        val at = ver
        value = withContext(Dispatchers.Default) { c.apply(f).filter { !vm.taste.isHidden(it, showWatched) } }
        markShown(at)
    }
    // Same as in For You: focus returns to the card the details were opened from, or to the one that took its place
    val last = remember { arrayOfNulls<Spot>(1) }
    var spot by remember { mutableStateOf<Spot?>(null) }
    LaunchedEffect(active) {
        if (!active) spot = last[0] else if (spot != null) runCatching { restore.requestFocus() }
    }
    val shown = remember { arrayOf(Triple(f, showWatched, results)) }
    LaunchedEffect(results) {
        val (oldFilters, oldShowWatched, old) = shown[0]
        shown[0] = Triple(f, showWatched, results)
        val id = last[0]?.id
        // Only when a mark removed the focused title; changing a filter or "Show watched" must leave the focus there
        if (active && f == oldFilters && showWatched == oldShowWatched && old?.any { it.id == id } == true && results?.none { it.id == id } == true) {
            spot = last[0]; delay(120); runCatching { restore.requestFocus() }
        }
    }

    val groups: List<Pair<String, List<Choice>>> = remember(c) {
        listOf(
            "Service" to (listOf(Choice("All services", { it.copy(platform = null) }, { it.platform == null })) +
                c.providers.map { p -> Choice(p.label, { it.copy(platform = p) }, { it.platform == p }) }),
            "Type" to Kind.entries.map { k -> Choice(k.label, { it.copy(kind = k) }, { it.kind == k }) },
            "Genre" to (listOf(Choice("All genres", { it.copy(genre = null) }, { it.genre == null })) +
                c.genres.map { g -> Choice(g, { it.copy(genre = g) }, { it.genre == g }) }),
            "Released" to listOf(
                Choice("Any year", { it.copy(minYear = null, maxYear = null) }, { it.minYear == null && it.maxYear == null }),
                Choice("2024 and later", { it.copy(minYear = 2024, maxYear = null) }, { it.minYear == 2024 }),
                Choice("2020 and later", { it.copy(minYear = 2020, maxYear = null) }, { it.minYear == 2020 }),
                Choice("2010s", { it.copy(minYear = 2010, maxYear = 2019) }, { it.minYear == 2010 }),
                Choice("2000s", { it.copy(minYear = 2000, maxYear = 2009) }, { it.minYear == 2000 }),
                Choice("1990s", { it.copy(minYear = 1990, maxYear = 1999) }, { it.minYear == 1990 }),
                Choice("Before 1990", { it.copy(minYear = null, maxYear = 1989) }, { it.maxYear == 1989 }),
            ),
            "IMDb" to listOf(null, 6.0, 7.0, 7.5, 8.0, 8.5).map { v ->
                Choice(if (v == null) "Any" else "$v and up", { it.copy(minImdb = v) }, { it.minImdb == v })
            },
            "Rotten Tomatoes" to listOf(null, 60, 75, 85, 90, 95).map { v ->
                Choice(if (v == null) "Any" else "$v% and up", { it.copy(minRt = v) }, { it.minRt == v })
            },
            "Length" to listOf(
                Choice("Any length", { it.copy(minRuntime = null, maxRuntime = null) }, { it.minRuntime == null && it.maxRuntime == null }),
                Choice("Under 30 min", { it.copy(minRuntime = null, maxRuntime = 30) }, { it.maxRuntime == 30 }),
                Choice("Under 90 min", { it.copy(minRuntime = null, maxRuntime = 90) }, { it.maxRuntime == 90 }),
                Choice("90 – 120 min", { it.copy(minRuntime = 90, maxRuntime = 120) }, { it.minRuntime == 90 }),
                Choice("Over 2 hours", { it.copy(minRuntime = 121, maxRuntime = null) }, { it.minRuntime == 121 }),
            ),
            "Series length" to listOf(
                Choice("Any", { it.copy(minTotal = null, maxTotal = null) }, { it.minTotal == null && it.maxTotal == null }),
                Choice("One evening (under 5h)", { it.copy(minTotal = null, maxTotal = 300) }, { it.maxTotal == 300 }),
                Choice("A weekend (5 – 15h)", { it.copy(minTotal = 301, maxTotal = 900) }, { it.minTotal == 301 }),
                Choice("Long haul (over 15h)", { it.copy(minTotal = 901, maxTotal = null) }, { it.minTotal == 901 }),
            ),
            "Country" to (listOf(Choice("Any country", { it.copy(country = null) }, { it.country == null })) +
                c.countries.map { k -> Choice(countryName(k), { it.copy(country = k) }, { it.country == k }) }),
            "Sort by" to Sort.entries.map { s -> Choice(s.label, { it.copy(sort = s) }, { it.sort == s }) },
        )
    }

    Row(Modifier.fillMaxSize().padding(top = 10.dp)) {
        val gridGroup = remember { FocusRequester() }
        Column(Modifier.width(250.dp).fillMaxHeight().padding(start = 36.dp, end = 12.dp).verticalScroll(rememberScrollState())) {
            groups.forEach { (name, choices) ->
                val current = choices.firstOrNull { it.isOn(f) }?.label ?: choices.first().label
                val filtered = choices.firstOrNull()?.isOn(f) == false
                FilterRow(name, current, filtered, Modifier.focusProperties { right = gridGroup }) { dialog = name to choices }
            }
            Spacer(Modifier.height(6.dp))
            Pill("Reset filters", size = 13) { f = Filters() }
            Spacer(Modifier.height(40.dp))
        }
        Column(Modifier.weight(1f)) {
            Box(Modifier.fillMaxWidth().height(150.dp).padding(start = 8.dp)) {
                HeroInfo(hero, hero?.let { vm.taste.isWatched(it) && !vm.taste.isWatching(c, it) } ?: false, compact = true, width = 460.dp)
                Box(
                    Modifier.align(Alignment.TopEnd).padding(end = 44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f))
                        .border(1.dp, Color.White.copy(alpha = 0.10f), CircleShape).padding(4.dp),
                ) { WatchedPill(showWatched, setShowWatched) }
            }
            Text(
                results?.let { NumberFormat.getIntegerInstance(Locale.US).format(it.size) + " titles" } ?: "…",
                style = K.t(13.sp, color = K.Text3), modifier = Modifier.padding(start = 8.dp, bottom = 6.dp),
            )
            val list = results ?: emptyList()
            // As in For You: start at the top when watched titles come or go
            val listedWatched = remember(results) { showWatched }
            if (results?.isEmpty() == true) EmptyNote(c, Modifier.padding(start = 8.dp, top = 8.dp), "Nothing matches these filters.")
            val gap = with(androidx.compose.ui.platform.LocalDensity.current) { 12.dp.toPx() }
            val gridAlign = remember(gap) {
                object : androidx.compose.foundation.gestures.BringIntoViewSpec {
                    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = offset - gap
                }
            }
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides gridAlign) {
            LazyVerticalGrid(
                columns = GridCells.FixedSize(CARD_W),
                state = androidx.compose.runtime.key(listedWatched) { androidx.compose.foundation.lazy.grid.rememberLazyGridState() },
                modifier = Modifier.focusRequester(gridGroup).focusRestorer().topFade(16.dp),
                contentPadding = PaddingValues(start = 8.dp, end = 44.dp, bottom = 60.dp, top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                val spotIndex = spot?.indexIn(list)
                itemsIndexed(list, key = { _, t -> t.id }) { i, t ->
                    PosterCard(
                        t, remember(ver) { vm.taste.rating(t) }, remember(ver) { vm.taste.isWatched(t) },
                        modifier = if (i == spotIndex) Modifier.focusRequester(restore) else Modifier,
                        onFocus = { last[0] = Spot(it.id, i); onFocus(it) },
                    ) { open(t) }
                }
            }
            }
        }
    }

    dialog?.let { (name, choices) ->
        Dialog(onDismissRequest = { dialog = null }) {
            Column(Modifier.width(380.dp).clip(RoundedCornerShape(16.dp)).background(K.Surface).border(1.dp, K.Line, RoundedCornerShape(16.dp)).padding(vertical = 18.dp)) {
                Text(name, style = K.t(20.sp, FontWeight.SemiBold), modifier = Modifier.padding(start = 24.dp, bottom = 10.dp))
                val sel = remember { FocusRequester() }
                LazyColumn(Modifier.height(400.dp), contentPadding = PaddingValues(horizontal = 12.dp)) {
                    items(choices, key = { it.label }) { ch ->
                        val on = ch.isOn(f)
                        Surface(
                            onClick = { f = ch.apply(f); dialog = null },
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp).then(if (on) Modifier.focusRequester(sel) else Modifier),
                            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = Color.Transparent, contentColor = if (on) K.Text else K.Text2,
                                focusedContainerColor = K.Focus, focusedContentColor = Color.Black,
                            ),
                        ) {
                            Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(ch.label, style = K.t(15.sp, if (on) FontWeight.SemiBold else FontWeight.Normal, LocalContentColor.current), modifier = Modifier.weight(1f))
                                if (on) Box(Modifier.size(7.dp).clip(CircleShape).background(LocalContentColor.current))
                            }
                        }
                    }
                }
                LaunchedEffect(Unit) { delay(50); runCatching { sel.requestFocus() } }
            }
        }
    }
}

@Composable
private fun FilterRow(name: String, value: String, active: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().padding(vertical = 3.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (active) Color.White.copy(alpha = 0.10f) else Color.Transparent,
            focusedContainerColor = K.Focus, contentColor = K.Text, focusedContentColor = Color.Black,
        ),
    ) {
        val cc = LocalContentColor.current
        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            Text(name, style = K.t(11.sp, FontWeight.Medium, cc.copy(alpha = 0.6f)))
            Text(value, maxLines = 1, overflow = TextOverflow.Ellipsis, style = K.t(14.sp, if (active) FontWeight.SemiBold else FontWeight.Normal, cc))
        }
    }
}

// ======================================================================
//  Search
// ======================================================================

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun SearchTab(vm: AppVm, c: Catalog, open: (Title) -> Unit) {
    var q by rememberSaveable { mutableStateOf("") }
    val ver by vm.ratingsVersion.collectAsState()
    val popular = remember(c) { c.titles.filter { !vm.taste.isHidden(it) }.sortedBy { it.popularity }.take(40) }
    val searching = q.trim().length >= 2
    val results by produceState(popular, c, q) {
        if (!searching) { value = popular; return@produceState }
        delay(200)
        value = withContext(Dispatchers.Default) { c.search(q) }
    }
    val resultsGroup = remember { FocusRequester() }
    Column(Modifier.padding(start = 48.dp, top = 18.dp)) {
        BasicTextField(
            value = q, onValueChange = { q = it }, singleLine = true,
            textStyle = K.t(22.sp, FontWeight.Medium),
            cursorBrush = SolidColor(K.Focus),
            modifier = Modifier
                .onPreviewKeyEvent { e ->
                    // The text field swallows the down key: move focus to the results manually
                    if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown &&
                        e.key == androidx.compose.ui.input.key.Key.DirectionDown && results.isNotEmpty()
                    ) { runCatching { resultsGroup.requestFocus() }; true } else false
                }
                .width(620.dp).clip(RoundedCornerShape(14.dp)).background(K.Surface)
                .border(1.dp, K.Line, RoundedCornerShape(14.dp)).padding(horizontal = 20.dp, vertical = 16.dp),
            decorationBox = { inner ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(Icons.Outlined.Search, null, Modifier.size(24.dp), colorFilter = ColorFilter.tint(K.Text3))
                    Spacer(Modifier.width(14.dp))
                    Box { if (q.isEmpty()) Text("Titles, actors, directors", style = K.t(22.sp, color = K.Text3)); inner() }
                }
            },
        )
        Spacer(Modifier.height(24.dp))
        Text(
            when { !searching && results.isEmpty() -> "Nothing to show"; !searching -> "Popular right now"; results.isEmpty() -> "No matches"; else -> "${results.size} results" },
            style = K.t(18.sp, FontWeight.SemiBold, if (searching && results.isEmpty()) K.Text3 else K.Text, ls = (-0.2).sp),
        )
        LazyVerticalGrid(
            columns = GridCells.FixedSize(CARD_W),
            modifier = Modifier.focusRequester(resultsGroup).focusRestorer().topFade(16.dp),
            contentPadding = PaddingValues(end = 44.dp, bottom = 60.dp, top = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            itemsIndexed(results, key = { _, t -> t.id }) { _, t ->
                PosterCard(t, remember(ver) { vm.taste.rating(t) }, remember(ver) { vm.taste.isWatched(t) }) { open(t) }
            }
        }
    }
}

// ======================================================================
//  Detail
// ======================================================================

@Composable
private fun DetailScreen(vm: AppVm, c: Catalog, t: Title, active: Boolean, back: () -> Unit, open: (Title) -> Unit) {
    val ctx = LocalContext.current
    val ver by vm.ratingsVersion.collectAsState()
    val my = remember(ver, t.id) { vm.taste.rating(t) }
    val primary = remember { FocusRequester() }
    // Also after the "did you watch it?" question; after the quick menu the pressed card takes the focus back itself
    val menuOpen by LocalQuickOpen.current
    var afterMenu by remember { mutableStateOf(false) }
    LaunchedEffect(t.id, active) {
        if (!active) { afterMenu = menuOpen; return@LaunchedEffect }
        if (afterMenu) { afterMenu = false; return@LaunchedEffect }
        delay(60); runCatching { primary.requestFocus() }
    }

    val scroll = rememberScrollState()
    var onButtons by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val yt = c.yt[t.id]
    val ep = remember(ver, t.id) { vm.taste.episode(t) }
    // Releasing the OK press that opened the detail must not count as a click on the newly focused button
    var armed by remember { mutableStateOf(false) }
    LaunchedEffect(t.id) { delay(500); armed = true }
    Box(Modifier.fillMaxSize()) {
        Backdrop(t, heightFraction = 1f)
        Column(
            Modifier.fillMaxHeight().fillMaxWidth().topFade(28.dp).verticalScroll(scroll).padding(start = 56.dp, top = 22.dp, bottom = 32.dp),
        ) {
            Pill("Back", icon = Icons.AutoMirrored.Outlined.ArrowBack, size = 13, modifier = Modifier.offset(x = (-14).dp)) { if (armed) back() }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { t.platforms.forEach { PlatformTag(it) } }
            Spacer(Modifier.height(14.dp))
            Text(t.title, style = K.t(42.sp, FontWeight.Bold, lh = 46.sp, ls = (-0.8).sp))
            if (t.originalTitle != null && t.originalTitle != t.title) {
                Spacer(Modifier.height(4.dp)); Text(t.originalTitle, style = K.t(15.sp, color = K.Text3))
            }
            Spacer(Modifier.height(14.dp))
            Text(metaLine(t, total = true), style = K.t(14.sp, FontWeight.Medium, K.Text2))
            Spacer(Modifier.height(6.dp))
            Text(t.genres.take(4).joinToString("  ·  "), maxLines = 1, style = K.t(14.sp, color = K.Text3), modifier = Modifier.width(560.dp))
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Scores(t, big = true)
                if (vm.taste.inNetflixHistory(t)) { Spacer(Modifier.width(18.dp)); Text("In your Netflix history", style = K.t(13.sp, FontWeight.Medium, K.Text3)) }
            }
            Spacer(Modifier.height(26.dp))
            Row(
                Modifier.onFocusChanged {
                    onButtons = it.hasFocus
                    // Not when the focus only passes by, as it does when the quick menu closes
                    if (it.hasFocus) scope.launch { delay(90); if (onButtons) scroll.animateScrollTo(0) }
                },
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                if (yt != null) {
                    Surface(
                        onClick = { if (armed) { vm.ytEpisode(t, ep); Launcher.youtubeEpisode(ctx, yt, ep) } },
                        modifier = Modifier.focusRequester(primary),
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = Color.White.copy(alpha = 0.92f), contentColor = Color.Black,
                            focusedContainerColor = K.Focus, focusedContentColor = Color.Black,
                        ),
                    ) {
                        Row(Modifier.padding(horizontal = 22.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(Providers.YOUTUBE.color))
                            Spacer(Modifier.width(10.dp))
                            Text(if (ep <= 1) "Start · Episode 1" else "Continue · Episode $ep", style = K.t(16.sp, FontWeight.SemiBold, LocalContentColor.current))
                        }
                    }
                }
                if (yt == null) t.offers.forEachIndexed { i, o ->
                    Surface(
                        onClick = { if (armed) { vm.opened(t); Launcher.open(ctx, t, o) } },
                        modifier = if (i == 0) Modifier.focusRequester(primary) else Modifier,
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = if (i == 0) Color.White.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.12f),
                            contentColor = if (i == 0) Color.Black else K.Text,
                            focusedContainerColor = K.Focus, focusedContentColor = Color.Black,
                        ),
                    ) {
                        Row(Modifier.padding(horizontal = 22.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(o.platform.color))
                            Spacer(Modifier.width(10.dp))
                            Text("Open in ${o.platform.label}", style = K.t(16.sp, FontWeight.SemiBold, LocalContentColor.current))
                        }
                    }
                }
                Surface(
                    onClick = { if (armed) yt?.trailer?.let { Launcher.youtubeVideo(ctx, it) } ?: run { if (armed) Launcher.trailer(ctx, t) } },
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = Color.White.copy(alpha = 0.12f), contentColor = K.Text,
                        focusedContainerColor = K.Focus, focusedContentColor = Color.Black,
                    ),
                ) {
                    Row(Modifier.padding(horizontal = 22.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                        Canvas(Modifier.size(10.dp)) {
                            drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(0f, 0f); lineTo(size.width, size.height / 2); lineTo(0f, size.height); close() }, color = Color(0xFFFF3B30))
                        }
                        Spacer(Modifier.width(10.dp))
                        Text("Trailer", style = K.t(16.sp, FontWeight.SemiBold, LocalContentColor.current))
                    }
                }
            }
            val watchedNow = remember(ver, t.id) { vm.taste.isFinished(t) }
            val watchingNow = remember(ver, t.id) { vm.taste.isWatching(c, t) }
            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val listed = remember(ver, t.id) { vm.taste.isListed(t) }
                if (!watchedNow) MarkChip(if (listed) "In my list" else "+ My list", listed) { if (armed) vm.setListed(t, !listed) }
                MarkChip("Watched", watchedNow) { if (armed) vm.setWatched(t, !watchedNow) }
                if (t.isShow) MarkChip("Watching", watchingNow) { if (armed) vm.setWatching(t, !watchingNow) }
                Box(Modifier.padding(horizontal = 6.dp).width(1.dp).height(22.dp).background(K.Line))
                MarkChip("Loved it", my == 2) { if (armed) vm.rate(t, if (my == 2) null else 2) }
                MarkChip("Liked it", my == 1) { if (armed) vm.rate(t, if (my == 1) null else 1) }
                MarkChip("Not for me", my == -1) { if (armed) vm.rate(t, if (my == -1) null else -1) }
            }
            if (watchingNow) vm.taste.lastNote(c, t)?.let {
                Spacer(Modifier.height(12.dp))
                Text("Last watched  ·  $it", maxLines = 1, overflow = TextOverflow.Ellipsis, style = K.t(14.sp, FontWeight.Medium, K.Text2), modifier = Modifier.widthIn(max = 640.dp))
            }
            Spacer(Modifier.height(30.dp))
            t.description?.let { Text(it, style = K.t(16.sp, color = K.Text2, lh = 25.sp), modifier = Modifier.width(500.dp)) }
            Spacer(Modifier.height(20.dp))
            if (t.cast.isNotEmpty()) CreditLine("Starring", t.cast.distinct().take(4).joinToString(", "))
            if (t.directors.isNotEmpty()) CreditLine(if (t.directors.size > 1) "Directors" else "Director", t.directors.joinToString(", "))
            t.lastAdded?.takeIf { d -> (d.take(4).toIntOrNull() ?: 0) >= (t.year ?: 0) }?.let { CreditLine("Added", it) }
            if (yt != null) {
                Spacer(Modifier.height(30.dp))
                Text("Episodes  ·  ${yt.episodeCount}", style = K.t(16.sp, FontWeight.SemiBold))
                Spacer(Modifier.height(12.dp))
                val epState = androidx.compose.foundation.lazy.rememberLazyListState(initialFirstVisibleItemIndex = (ep - 3).coerceAtLeast(0))
                LazyRow(state = epState, horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(end = 40.dp)) {
                    items((1..yt.episodeCount).toList(), key = { it }) { n ->
                        val done = n < ep
                        Surface(
                            onClick = { vm.ytEpisode(t, n); Launcher.youtubeEpisode(ctx, yt, n) },
                            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = if (n == ep) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f),
                                contentColor = if (done) K.Text3 else K.Text,
                                focusedContainerColor = K.Focus, focusedContentColor = Color.Black,
                            ),
                        ) {
                            Text("$n", style = K.t(16.sp, FontWeight.SemiBold, LocalContentColor.current),
                                modifier = Modifier.width(56.dp).padding(vertical = 14.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    }
                }
            }
            val similar by produceState(emptyList<Title>(), t.id) { value = withContext(Dispatchers.Default) { vm.taste.moreLike(c, t) } }
            if (similar.isNotEmpty()) {
                Spacer(Modifier.height(30.dp))
                Text("More like this", style = K.t(16.sp, FontWeight.SemiBold))
                Spacer(Modifier.height(12.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(end = 40.dp)) {
                    items(similar, key = { it.id }) { s -> PosterCard(s, remember(ver) { vm.taste.rating(s) }, remember(ver) { vm.taste.isWatched(s) }) { open(s) } }
                }
            }
        }
    }
}

@Composable
private fun CreditLine(label: String, value: String) {
    Row(Modifier.padding(vertical = 3.dp)) {
        Text(label, style = K.t(13.sp, FontWeight.Medium, K.Text3), modifier = Modifier.width(84.dp))
        Text(value, style = K.t(13.sp, color = K.Text2), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(480.dp))
    }
}

@Composable
private fun RateButton(icon: ImageVector, double: Boolean, on: Boolean, label: String, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(contentAlignment = Alignment.TopCenter) {
        Surface(
            onClick = onClick,
            modifier = Modifier.size(48.dp).onFocusChanged { focused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(CircleShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.1f),
            border = ClickableSurfaceDefaults.border(border = Border(androidx.compose.foundation.BorderStroke(1.5.dp, Color.White.copy(alpha = 0.35f)), shape = CircleShape)),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = if (on) K.Focus else Color.Black.copy(alpha = 0.35f), contentColor = if (on) Color.Black else K.Text,
                focusedContainerColor = K.Focus, focusedContentColor = Color.Black,
            ),
        ) {
            val tint = ColorFilter.tint(LocalContentColor.current)
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (double) {
                    Image(icon, null, Modifier.size(17.dp).offset(x = (-4).dp, y = 2.dp), colorFilter = tint)
                    Image(icon, null, Modifier.size(17.dp).offset(x = 5.dp, y = (-3).dp), colorFilter = tint)
                } else Image(icon, null, Modifier.size(20.dp), colorFilter = tint)
            }
        }
        if (focused) Text(label, style = K.t(12.sp, FontWeight.Medium, K.Text2), modifier = Modifier.offset(y = 56.dp), maxLines = 1)
    }
}

/** Content fades softly into the background at the list's top edge; a half-visible row is hidden. */
private fun Modifier.topFade(h: androidx.compose.ui.unit.Dp) = this
    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            brush = Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, startY = 0f, endY = h.toPx()),
            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
            size = androidx.compose.ui.geometry.Size(size.width, h.toPx()),
        )
    }


/** On returning to a title opened from the catalog: did you watch it? The answer updates taste and lists. */
@Composable
private fun WatchedQuestion(vm: AppVm, t: Title) {
    val first = remember { FocusRequester() }
    LaunchedEffect(t.id) { delay(150); runCatching { first.requestFocus() } }
    BackHandler { vm.answer(t, finished = false, still = true, r = null) }
    val yt = vm.catalog.collectAsState().value?.yt?.get(t.id)
    val ep = remember(t.id) { vm.taste.episode(t) }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.78f)), contentAlignment = Alignment.Center) {
        Row(
            Modifier.clip(RoundedCornerShape(20.dp)).background(K.Surface).padding(28.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(t.poster).size(272, 408).build(),
                contentDescription = t.title, contentScale = ContentScale.Crop,
                modifier = Modifier.width(150.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(12.dp)),
            )
            Column(Modifier.width(420.dp)) {
                Text(if (yt != null) "Episode $ep" else if (t.isShow) "Did you finish it?" else "Did you watch it?", style = K.t(15.sp, color = K.Text2))
                Spacer(Modifier.height(6.dp))
                Text(t.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = K.t(28.sp, FontWeight.Bold))
                Spacer(Modifier.height(22.dp))
                if (yt != null) {
                    if (ep < yt.episodeCount) AnswerButton("Finished episode $ep · next is ${ep + 1}", Modifier.focusRequester(first)) { vm.ytAnswer(t, ep + 1) }
                    AnswerButton("Still on episode $ep", if (ep >= yt.episodeCount) Modifier.focusRequester(first) else Modifier) { vm.ytAnswer(t, null) }
                    AnswerButton("Finished the series · loved it") { vm.answer(t, finished = true, still = false, r = 2) }
                    AnswerButton("Stopped · not for me") { vm.answer(t, finished = true, still = false, r = -1) }
                    return@Column
                }
                val opts = listOf(
                    Triple("Finished · loved it", true, 2),
                    Triple("Finished · liked it", true, 1),
                    Triple("Finished · not for me", true, -1),
                )
                opts.forEachIndexed { i, (label, _, r) ->
                    AnswerButton(label, if (i == 0) Modifier.focusRequester(first) else Modifier) { vm.answer(t, finished = true, still = false, r = r) }
                }
                if (t.isShow) AnswerButton("Still watching") { vm.answer(t, finished = false, still = true, r = null) }
                AnswerButton("Didn't watch") { vm.answer(t, finished = false, still = false, r = null) }
            }
        }
    }
}

@Composable
private fun AnswerButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().padding(vertical = 4.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.08f), contentColor = K.Text,
            focusedContainerColor = K.Focus, focusedContentColor = Color.Black,
        ),
    ) {
        Text(label, style = K.t(16.sp, FontWeight.SemiBold, LocalContentColor.current), modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp))
    }
}


@Composable
private fun SmallAction(label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.08f), contentColor = K.Text2,
            focusedContainerColor = K.Focus, focusedContentColor = Color.Black,
        ),
    ) { Text(label, style = K.t(13.sp, FontWeight.SemiBold, LocalContentColor.current), modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) }
}

@Composable
private fun WatchingCard(t: Title, note: String?, onFocus: (Title) -> Unit, size: Modifier = Modifier.fillMaxWidth().height(150.dp), onClick: () -> Unit) {
    val self = remember { FocusRequester() }
    val quick = rememberQuick(self)
    Surface(
        onClick = onClick,
        onLongClick = { quick(t) },
        modifier = size.focusRequester(self).onFocusChanged { if (it.isFocused) onFocus(t) },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.05f), contentColor = K.Text,
            focusedContainerColor = Color.White.copy(alpha = 0.14f), focusedContentColor = K.Text,
        ),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = androidx.tv.material3.Glow(elevationColor = Color.Black.copy(alpha = 0.8f), elevation = 14.dp)),
    ) {
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(0.5f)) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current).data(t.backdrop ?: t.poster).size(480, 270).build(),
                    contentDescription = t.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                )
            }
            Column(Modifier.fillMaxHeight().padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.Center) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { t.platforms.take(2).forEach { PlatformTag(it) } }
                Spacer(Modifier.height(6.dp))
                Text(t.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = K.t(19.sp, FontWeight.Bold, lh = 23.sp))
                if (note != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(note, maxLines = 2, overflow = TextOverflow.Ellipsis, style = K.t(14.sp, color = K.Text2, lh = 19.sp))
                }
            }
        }
    }
}


@Composable
private fun MarkChip(label: String, on: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
        border = ClickableSurfaceDefaults.border(
            border = Border(androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = if (on) 0f else 0.28f)), shape = RoundedCornerShape(50)),
        ),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (on) Color.White.copy(alpha = 0.9f) else Color.Black.copy(alpha = 0.3f),
            contentColor = if (on) Color.Black else K.Text,
            focusedContainerColor = K.Focus, focusedContentColor = Color.Black,
        ),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            if (on) {
                Canvas(Modifier.size(11.dp)) {
                    val p = androidx.compose.ui.graphics.Path().apply { moveTo(0f, size.height * 0.55f); lineTo(size.width * 0.38f, size.height * 0.9f); lineTo(size.width, size.height * 0.12f) }
                    drawPath(p, color = Color.Black, style = androidx.compose.ui.graphics.drawscope.Stroke(width = size.width * 0.18f))
                }
                Spacer(Modifier.width(7.dp))
            }
            Text(label, style = K.t(14.sp, FontWeight.SemiBold, LocalContentColor.current))
        }
    }
}

private val OK_KEYS = setOf(
    androidx.compose.ui.input.key.Key.DirectionCenter,
    androidx.compose.ui.input.key.Key.Enter,
    androidx.compose.ui.input.key.Key.NumPadEnter,
)

/** Long-press on a card: watched / watching / liked / not for me. */
@Composable
private fun QuickMenu(vm: AppVm, t: Title, okHeld: androidx.compose.runtime.State<Boolean>) {
    // The choices stay as they were when the menu opened: it closes after the first one
    val ver = remember(t.id) { vm.ratingsVersion.value }
    val c = vm.catalog.collectAsState().value ?: return
    val my = remember(ver, t.id) { vm.taste.rating(t) }
    val watched = remember(ver, t.id) { vm.taste.isFinished(t) }
    val watching = remember(ver, t.id) { vm.taste.isWatching(c, t) }
    val first = remember { FocusRequester() }
    val close = { vm.quick.value = null }
    BackHandler { close() }
    val shown = LocalShown.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    // The menu disappears at once but keeps the focus until the lists behind it are up to date. Closing it earlier would
    // give the focus back to a card that is about to go, and then to whatever the system finds first, such as the left menu.
    val choose = { mark: () -> Unit ->
        if (!closing) {
            closing = true
            mark()
            scope.launch {
                kotlinx.coroutines.withTimeoutOrNull(1500) {
                    androidx.compose.runtime.snapshotFlow { shown.values.all { it >= vm.ratingsVersion.value } }.first { it }
                    repeat(2) { androidx.compose.runtime.withFrameNanos { } }
                }
                close()
            }
        }
    }
    // Focus stays on the card until OK is released: the release of the long press would otherwise click the first button
    LaunchedEffect(t.id) {
        androidx.compose.runtime.snapshotFlow { okHeld.value }.first { !it }
        delay(80); runCatching { first.requestFocus() }
    }
    Box(
        Modifier.fillMaxSize().alpha(if (closing) 0f else 1f)
            .onPreviewKeyEvent { closing && it.key != androidx.compose.ui.input.key.Key.Back }
            .background(Color.Black.copy(alpha = 0.72f)),
        contentAlignment = Alignment.Center,
    ) {
        Row(Modifier.clip(RoundedCornerShape(20.dp)).background(K.Surface).padding(28.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(t.poster).size(272, 408).build(),
                contentDescription = t.title, contentScale = ContentScale.Crop,
                modifier = Modifier.width(132.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(12.dp)),
            )
            Spacer(Modifier.width(28.dp))
            Column(Modifier.width(300.dp)) {
                Text(t.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = K.t(22.sp, FontWeight.Bold))
                Spacer(Modifier.height(12.dp))
                AnswerButton(if (watched) "✓  Watched" else "Watched", Modifier.focusRequester(first)) { choose { vm.setWatched(t, !watched) } }
                if (t.isShow && !watching) AnswerButton("Watching") { choose { vm.setWatching(t, true) } }
                val listed = remember(ver, t.id) { vm.taste.isListed(t) }
                if (!watched) AnswerButton(if (listed) "✓  In my list" else "Add to my list") { choose { vm.setListed(t, !listed) } }
                AnswerButton(if (my == 2) "✓  Loved it" else "Loved it") { choose { vm.rate(t, if (my == 2) null else 2) } }
                AnswerButton(if (my == -1) "✓  Not for me" else "Not for me") { choose { vm.rate(t, if (my == -1) null else -1) } }
                if (watching) AnswerButton("Remove from $CONTINUE") { choose { vm.drop(t) } }
            }
        }
    }
}

private const val TONIGHT_COLUMNS = 3

/** "Tonight?": pick a mood and length to get the best-fitting movies, [Settings.tonightPicks] at a time; Shuffle shows the next ones. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TonightSheet(vm: AppVm, c: Catalog, active: Boolean, open: (Title) -> Unit) {
    var mood by rememberSaveable { mutableStateOf(Mood.EDGE) }
    var len by rememberSaveable { mutableStateOf(0) } // 0 any, 1 ≤105, 2 ≤135
    var page by rememberSaveable { mutableStateOf(0) }
    val ver by vm.ratingsVersion.collectAsState()
    val showWatched by vm.showWatched.collectAsState()
    val markShown = rememberShown()
    val pool by produceState<List<Title>?>(null, mood, len, ver, showWatched) {
        val at = ver
        value = withContext(Dispatchers.Default) {
            vm.taste.tonight(c, mood, when (len) { 1 -> 105; 2 -> 135; else -> null }, showWatched)
        }
        markShown(at)
    }
    val count = Settings.tonightPicks
    val picks = pool?.let { p -> if (p.isEmpty()) emptyList() else (0 until minOf(count, p.size)).map { p[(page * count + it) % p.size] } } ?: emptyList()
    val first = remember { FocusRequester() }
    // The film that last had focus (null: one of the buttons), to return to it when the details or the quick menu close
    var pick by remember { mutableStateOf<Int?>(null) }
    val restore = remember { FocusRequester() }
    val refocus = { runCatching { (if (pick == null || picks.isEmpty()) first else restore).requestFocus() } }
    BackHandler(enabled = active) { vm.tonight.value = false }
    LaunchedEffect(active) { if (active) { refocus(); delay(80); refocus() } }
    // A mark can take the focused film away
    var handledVer by remember { mutableStateOf(ver) }
    LaunchedEffect(pool) { if (ver != handledVer) { handledVer = ver; if (active && pick != null) { delay(80); refocus() } } }
    Box(Modifier.fillMaxSize().background(K.Bg).trapFocus(active)) {
        Backdrop(picks.firstOrNull(), heightFraction = 1f, dim = 0.55f)
        Column(Modifier.fillMaxSize().padding(start = 48.dp, end = 48.dp, top = 26.dp)) {
            Pill("Back", icon = Icons.AutoMirrored.Outlined.ArrowBack, size = 13, modifier = Modifier.offset(x = (-14).dp)) { vm.tonight.value = false }
            Spacer(Modifier.height(8.dp))
            Text("What are we watching tonight?", style = K.t(26.sp, FontWeight.Bold, ls = (-0.5).sp))
            Spacer(Modifier.height(2.dp))
            Text("A film, picked for your taste. Choose a mood.", style = K.t(14.sp, color = K.Text2))
            Spacer(Modifier.height(12.dp))
            Row(Modifier.onFocusChanged { if (it.hasFocus) pick = null }.focusRestorer(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Mood.entries.forEachIndexed { i, m ->
                    Pill(m.label, selected = mood == m, size = 13, modifier = if (i == 0) Modifier.focusRequester(first) else Modifier) { mood = m; page = 0 }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.onFocusChanged { if (it.hasFocus) pick = null }.focusRestorer(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Any length", "Under 1h 45m", "Under 2h 15m").forEachIndexed { i, l -> Pill(l, selected = len == i, size = 13) { len = i; page = 0 } }
                Spacer(Modifier.width(18.dp))
                if ((pool?.size ?: 0) > count) Pill("Shuffle", size = 13) { page++ }
                Spacer(Modifier.weight(1f))
                WatchedPill(showWatched, { vm.setShowWatched(it); page = 0 }, size = 13)
            }
            Spacer(Modifier.height(16.dp))
            when {
                pool == null -> Text("Picking…", style = K.t(15.sp, color = K.Text3))
                picks.isEmpty() -> Text("Nothing fits this mood and length. Try another.", style = K.t(15.sp, color = K.Text2))
                else -> {
                    val spot = pick?.coerceAtMost(picks.lastIndex)
                    fun Modifier.card(i: Int) = leftEdge(i % TONIGHT_COLUMNS == 0).onFocusChanged { if (it.hasFocus) pick = i }.then(if (i == spot) Modifier.focusRequester(restore) else Modifier)
                    if (count == TONIGHT_COLUMNS) Row(Modifier.focusRestorer(), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                        picks.forEachIndexed { i, t -> androidx.compose.runtime.key(t.id) { TonightCard(t, remember(ver) { vm.taste.isWatched(t) }, Modifier.weight(1f).card(i)) { open(t) } } }
                    }
                    // Rows share the height that is left, so every film is visible without scrolling
                    else Column(Modifier.weight(1f).padding(bottom = 24.dp).focusRestorer(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        val rows = count / TONIGHT_COLUMNS
                        repeat(rows) { r ->
                            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                repeat(TONIGHT_COLUMNS) { col ->
                                    val i = r * TONIGHT_COLUMNS + col
                                    val t = picks.getOrNull(i)
                                    if (t == null) Spacer(Modifier.weight(1f))
                                    else androidx.compose.runtime.key(t.id) { TonightSmallCard(t, remember(ver) { vm.taste.isWatched(t) }, Modifier.weight(1f).fillMaxHeight().card(i), withDescription = rows == 2) { open(t) } }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Left stays on the first card of a row instead of jumping up to "Back". */
@OptIn(ExperimentalComposeUiApi::class)
private fun Modifier.leftEdge(first: Boolean): Modifier = if (first) this.focusProperties { left = FocusRequester.Cancel } else this

@Composable
private fun TonightCard(t: Title, watched: Boolean, modifier: Modifier, onClick: () -> Unit) {
    TonightSurface(t, modifier, onClick) {
        Column {
            Box {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current).data(t.backdrop ?: t.poster).size(640, 360).build(),
                    contentDescription = t.title, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(2.1f),
                )
                if (watched) Box(Modifier.align(Alignment.TopEnd).padding(8.dp)) { WatchedBadge() }
            }
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { t.platforms.take(2).forEach { PlatformTag(it) } }
                Spacer(Modifier.height(4.dp))
                Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = K.t(18.sp, FontWeight.Bold))
                Spacer(Modifier.height(2.dp))
                Text(metaLine(t), maxLines = 1, style = K.t(12.sp, color = K.Text2))
                Spacer(Modifier.height(6.dp))
                Scores(t)
                Spacer(Modifier.height(6.dp))
                Text(t.description ?: "", maxLines = 2, overflow = TextOverflow.Ellipsis, style = K.t(13.sp, color = K.Text2, lh = 19.sp))
            }
        }
    }
}

/** Tonight's card when more than one row is shown: the poster beside the text. */
@Composable
private fun TonightSmallCard(t: Title, watched: Boolean, modifier: Modifier, withDescription: Boolean, onClick: () -> Unit) {
    TonightSurface(t, modifier, onClick) {
        Row {
            Box {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current).data(t.poster ?: t.backdrop).size(240, 360).build(),
                    contentDescription = t.title, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxHeight().aspectRatio(2f / 3f),
                )
                if (watched) Box(Modifier.align(Alignment.TopEnd).padding(6.dp)) { WatchedBadge() }
            }
            Column(Modifier.fillMaxHeight().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)) {
                t.platforms.firstOrNull()?.let { PlatformTag(it) }
                Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = K.t(15.sp, FontWeight.Bold))
                Text(metaLine(t), maxLines = 1, overflow = TextOverflow.Ellipsis, style = K.t(11.sp, color = K.Text2))
                Scores(t)
                if (withDescription) Text(t.description ?: "", maxLines = 2, overflow = TextOverflow.Ellipsis, style = K.t(12.sp, color = K.Text2, lh = 16.sp))
            }
        }
    }
}

/** The focusable frame both Tonight cards share. */
@Composable
private fun TonightSurface(t: Title, modifier: Modifier, onClick: () -> Unit, content: @Composable () -> Unit) {
    val quick = LocalQuick.current
    Surface(
        onClick = onClick, onLongClick = { quick(t) }, modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(16.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Black.copy(alpha = 0.35f), contentColor = K.Text,
            focusedContainerColor = Color.White.copy(alpha = 0.16f), focusedContentColor = K.Text,
        ),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = androidx.tv.material3.Glow(elevationColor = Color.Black.copy(alpha = 0.8f), elevation = 16.dp)),
    ) {
        content()
    }
}

/**
 * Full-screen layers (details, Tonight) keep focus inside, so arrow keys never reach the hidden screen below.
 * Not [enabled] while another layer is on top, which could not take the focus otherwise.
 */
@OptIn(ExperimentalComposeUiApi::class)
private fun Modifier.trapFocus(enabled: Boolean): Modifier = this.focusProperties { exit = { if (enabled) FocusRequester.Cancel else FocusRequester.Default } }.focusGroup()
