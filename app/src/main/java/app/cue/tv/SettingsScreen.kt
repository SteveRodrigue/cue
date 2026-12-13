package app.cue.tv

import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.Canvas
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import kotlinx.coroutines.delay

private data class Opt(val key: String, val label: String)

/** A choice list shown in a dialog: single choice closes on pick, multiple choice is committed when the dialog closes. */
private class ChoiceSpec(
    val title: String,
    val options: List<Opt>,
    val multi: Boolean,
    val selected: Set<String>,
    /** Selection restored by the "Defaults" button (multiple choice only) */
    val defaults: Set<String>? = null,
    val note: String? = null,
    val onDone: (Set<String>) -> Unit,
)

private fun summary(labels: List<String>, none: String, max: Int = 3): String = when {
    labels.isEmpty() -> none
    labels.size <= max -> labels.joinToString(", ")
    else -> labels.take(max).joinToString(", ") + " +${labels.size - max}"
}

/** Settings page: every option is persisted by [Settings]; [AppVm] reacts to the change (re-filter or refresh the catalog). */
@Composable
fun SettingsScreen(c: Catalog, syncing: Pair<Int, String>?, error: String?) {
    val ver by Settings.version.collectAsState()
    var spec by remember { mutableStateOf<ChoiceSpec?>(null) }
    val firstRow = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(80); runCatching { firstRow.requestFocus() } }

    // Read after `ver` so every change recomposes the values below
    val country = remember(ver) { Settings.country }
    val selectable = remember(ver) { Settings.selectableProviders(country) }
    val enabled = remember(ver) { Settings.enabledCodes(country) }
    val hiddenGenres = remember(ver) { Settings.hiddenGenres }
    val hiddenCountries = remember(ver) { Settings.hiddenCountries }
    val mode = remember(ver) { Settings.langMode }
    val langs = remember(ver) { Settings.langs }
    val meta = remember(ver) { Settings.metaLanguage }

    LazyColumn(
        Modifier.fillMaxSize().padding(start = 48.dp),
        contentPadding = PaddingValues(top = 4.dp, bottom = 90.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text("Settings", style = K.t(26.sp, FontWeight.Bold, ls = (-0.5).sp))
            Spacer(Modifier.height(4.dp))
            Text(
                "Filters apply right away. A new country, service or metadata language refreshes the catalog.",
                style = K.t(14.sp, color = K.Text2), modifier = Modifier.width(560.dp),
            )
            Spacer(Modifier.height(10.dp))
        }
        item {
            SettingRow("Country", countryName(country), Modifier.focusRequester(firstRow)) {
                spec = ChoiceSpec(
                    "Country", Region.countries.map { Opt(it, countryName(it)) }.sortedBy { it.label }, multi = false, selected = setOf(country),
                ) { Settings.setCountry(it.first()) }
            }
        }
        item {
            val on = selectable.filter { it.code in enabled }
            SettingRow("Services", "${on.size} of ${selectable.size} · " + summary(on.map { it.label }, "None", 2)) {
                spec = ChoiceSpec(
                    "Services in ${countryName(country)}", selectable.map { Opt(it.code, it.label) }, multi = true, selected = enabled,
                    defaults = Providers.defaultsFor(country).map { it.code }.toSet(),
                    note = "Availability depends on JustWatch data for the country.",
                ) { Settings.setProviders(country, it) }
            }
        }
        item {
            SettingRow("Metadata language", languageName(meta)) {
                spec = ChoiceSpec("Metadata language", Settings.META_LANGUAGES.map { Opt(it, languageName(it)) }, multi = false, selected = setOf(meta)) {
                    Settings.setMetaLanguage(it.first())
                }
            }
        }
        item {
            SettingRow("Original language", mode.label) {
                spec = ChoiceSpec("Original language", LangMode.entries.map { Opt(it.name, it.label) }, multi = false, selected = setOf(mode.name)) {
                    Settings.setLangMode(LangMode.valueOf(it.first()))
                }
            }
        }
        if (mode != LangMode.OFF) item {
            SettingRow("Languages", summary(langs.map { languageName(it) }.sorted(), "None selected")) {
                val keys = (c.allLanguages + langs).distinct()
                spec = ChoiceSpec(
                    if (mode == LangMode.ONLY) "Show only these languages" else "Hide these languages",
                    keys.map { Opt(it, languageName(it)) }, multi = true, selected = langs,
                    note = "Original language comes from Wikidata, or from the main production country. Titles with an unknown language are never filtered out.",
                ) { Settings.setLangs(it) }
            }
        }
        item {
            SettingRow("Hidden genres", summary(hiddenGenres.sorted(), "None")) {
                val keys = (c.allGenres + hiddenGenres).distinct()
                spec = ChoiceSpec(
                    "Hidden genres", keys.map { Opt(it, it) }, multi = true, selected = hiddenGenres,
                    defaults = Settings.DEFAULT_HIDDEN_GENRES,
                ) { Settings.setHiddenGenres(it) }
            }
        }
        item {
            SettingRow("Hidden countries of origin", summary(hiddenCountries.map { countryName(it) }.sorted(), "None")) {
                val keys = (c.allCountries + hiddenCountries).distinct()
                spec = ChoiceSpec(
                    "Hidden countries of origin", keys.map { Opt(it, countryName(it)) }.sortedBy { it.label }, multi = true, selected = hiddenCountries,
                    defaults = emptySet(),
                ) { Settings.setHiddenCountries(it) }
            }
        }
        item {
            Spacer(Modifier.height(6.dp))
            val status = when {
                syncing != null -> "Updating the catalog · ${syncing.first}% · ${syncing.second}"
                error != null -> error
                else -> "${c.titles.size} titles shown · ${c.raw.size} in the catalog"
            }
            Text(status, style = K.t(13.sp, color = if (error != null && syncing == null) K.Tomato else K.Text3), modifier = Modifier.width(560.dp))
        }
    }

    spec?.let { s -> ChoiceDialog(s) { spec = null } }
}

@Composable
private fun SettingRow(name: String, value: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.width(560.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.06f), contentColor = K.Text,
            focusedContainerColor = K.Focus, focusedContentColor = Color.Black,
        ),
    ) {
        val cc = LocalContentColor.current
        Row(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, maxLines = 1, style = K.t(16.sp, FontWeight.SemiBold, cc), modifier = Modifier.weight(1f))
            Spacer(Modifier.width(16.dp))
            Text(value, maxLines = 1, overflow = TextOverflow.Ellipsis, style = K.t(14.sp, color = cc.copy(alpha = 0.7f)), modifier = Modifier.widthIn(max = 320.dp))
        }
    }
}

@Composable
private fun ChoiceDialog(spec: ChoiceSpec, close: () -> Unit) {
    var draft by remember { mutableStateOf(spec.selected) }
    val finish = { if (spec.multi && draft != spec.selected) spec.onDone(draft); close() }
    val selIndex = if (spec.multi) 0 else spec.options.indexOfFirst { it.key in spec.selected }.coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (selIndex - 3).coerceAtLeast(0))
    val focus = remember { FocusRequester() }
    val doneFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(60); runCatching { if (spec.options.isEmpty()) doneFocus.requestFocus() else focus.requestFocus() } }
    Dialog(onDismissRequest = finish) {
        Column(Modifier.width(420.dp).clip(RoundedCornerShape(16.dp)).background(K.Surface).border(1.dp, K.Line, RoundedCornerShape(16.dp)).padding(vertical = 18.dp)) {
            Text(spec.title, style = K.t(20.sp, FontWeight.SemiBold), modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 10.dp))
            if (spec.options.isEmpty()) {
                Text("Nothing to choose from yet. Refresh the catalog first.", style = K.t(14.sp, color = K.Text2), modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp))
            } else {
                LazyColumn(Modifier.height(380.dp), state = listState, contentPadding = PaddingValues(horizontal = 12.dp)) {
                    items(spec.options, key = { it.key }) { o ->
                        val on = o.key in draft
                        val idx = spec.options.indexOf(o)
                        OptionRow(
                            o.label, on, spec.multi,
                            if (idx == selIndex) Modifier.focusRequester(focus) else Modifier,
                        ) {
                            if (spec.multi) draft = if (on) draft - o.key else draft + o.key
                            else { spec.onDone(setOf(o.key)); close() }
                        }
                    }
                }
            }
            if (spec.note != null) {
                Text(spec.note, style = K.t(12.sp, color = K.Text3, lh = 17.sp), modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 10.dp))
            }
            if (spec.multi) {
                Row(Modifier.padding(start = 16.dp, top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Done", selected = true, size = 14, modifier = Modifier.focusRequester(doneFocus)) { finish() }
                    spec.defaults?.let { d -> Pill("Defaults", size = 14) { draft = d } }
                }
            }
        }
    }
}

@Composable
private fun OptionRow(label: String, on: Boolean, multi: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().padding(vertical = 2.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, contentColor = if (on) K.Text else K.Text2,
            focusedContainerColor = K.Focus, focusedContentColor = Color.Black,
        ),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = K.t(15.sp, if (on) FontWeight.SemiBold else FontWeight.Normal, LocalContentColor.current), modifier = Modifier.weight(1f))
            val cc = LocalContentColor.current
            if (multi) {
                Box(
                    Modifier.size(18.dp).clip(RoundedCornerShape(5.dp)).background(if (on) cc else Color.Transparent)
                        .border(1.5.dp, cc.copy(alpha = if (on) 1f else 0.5f), RoundedCornerShape(5.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (on) Canvas(Modifier.size(10.dp)) {
                        val p = Path().apply { moveTo(0f, size.height * 0.55f); lineTo(size.width * 0.38f, size.height * 0.9f); lineTo(size.width, size.height * 0.12f) }
                        drawPath(p, color = if (cc == Color.Black) Color.White else Color.Black, style = Stroke(width = size.width * 0.2f))
                    }
                }
            } else if (on) Box(Modifier.size(7.dp).clip(androidx.compose.foundation.shape.CircleShape).background(cc))
        }
    }
}
