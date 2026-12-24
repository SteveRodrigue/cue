package app.cue.tv

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * First-run flow, full screen and in the same two-pane language as Settings. Nothing is downloaded before the last row:
 * first the country (the device's country is preselected), then the services (that country's defaults are preselected).
 */
@Composable
fun SetupScreen(build: (country: String, codes: Set<String>) -> Unit) {
    var step by remember { mutableIntStateOf(0) }
    var country by remember { mutableStateOf(Settings.suggestedCountry()) }
    var codes by remember { mutableStateOf(Settings.enabledCodes(country)) }
    var focusedKey by remember { mutableStateOf<String?>(null) }
    BackHandler(enabled = step == 1) { step = 0; focusedKey = null }

    val countryInfo = PaneInfo("Where do you watch?", "Cue only downloads the catalog for the country you choose. You can change it later in Settings.", countryName(country))
    val servicesInfo = PaneInfo(
        "Which services do you have?", "Cue only downloads titles from the services you pick. You can change them later in Settings.",
        count(codes.size, "service", "services") + " in " + countryName(country),
    )

    fun rowsFor(s: Int): List<PaneRowSpec> =
        if (s == 0) Region.countries.map { it to countryName(it) }.sortedBy { it.second }.map { (code, name) ->
            PaneRowSpec(code, name, checked = code == country, info = countryInfo.copy(value = name)) {
                if (code != country) codes = Settings.enabledCodes(code)
                country = code; focusedKey = null; step = 1
            }
        } else Settings.selectableProviders(country).map { pr ->
            PaneRowSpec(pr.code, pr.label, checked = pr.code in codes) { codes = if (pr.code in codes) codes - pr.code else codes + pr.code }
        } + PaneRowSpec(
            "build", "Build my library", gapBefore = true, button = true, ready = codes.isNotEmpty(),
            info = if (codes.isEmpty()) PaneInfo("Pick a service", "Choose at least one service to build your library from.")
            else PaneInfo("Ready when you are", "Cue will download ${countryName(country)}'s catalog for ${count(codes.size, "service", "services")}. This takes a couple of minutes."),
        ) { if (codes.isNotEmpty()) build(country, codes) }

    val info = rowsFor(step).firstOrNull { it.key == focusedKey }?.info ?: if (step == 0) countryInfo else servicesInfo

    TwoPane(
        Modifier.padding(start = 72.dp, top = 36.dp, bottom = 12.dp),
        left = { ContextPanel(info, Modifier.padding(bottom = 36.dp), header = { Wordmark(40) }) },
        right = {
            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    val dx: (Int) -> Int = { w -> if (targetState > initialState) w / 8 else -w / 8 }
                    (slideInHorizontally(tween(250, easing = FastOutSlowInEasing), dx) + fadeIn(tween(250))) togetherWith
                        (slideOutHorizontally(tween(250, easing = FastOutSlowInEasing)) { -dx(it) } + fadeOut(tween(200)))
                },
                modifier = Modifier.fillMaxSize(),
                label = "step",
            ) { s -> PaneList(rowsFor(s), if (s == 0) country else null, onFocused = { focusedKey = it }) }
        },
    )
}
