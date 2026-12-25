# Architecture

Single-module Android app (`app/`), package `app.cue.tv`. Kotlin, Jetpack Compose for TV, no backend.

## Files

| File | Role |
| --- | --- |
| `App.kt` | `Application`; configures the Coil image loader (memory and disk cache). |
| `Region.kt` | Region values derived from the current country: Apple storefront id, Accept-Language, locale. |
| `Settings.kt` | Runtime settings in SharedPreferences (country, services, metadata language, minimum IMDb rating and Rotten Tomatoes score, genre/country/language filters, optional features) with a version `StateFlow`; first-run state (`setupDone`) and preselection (device country/language; build properties are only fallbacks). |
| `Providers.kt` | `Provider` data class, the provider registry and the per-country available/default service lists. |
| `SettingsScreen.kt` | The Settings page: two-pane layout (context panel + rows) with sub-pages instead of dialogs. |
| `SetupScreen.kt` | First-run flow (country, services, "Build my library"); nothing is downloaded before it ends. |
| `Panes.kt` | Shared two-pane components: context panel, row list, row. |
| `Languages.kt` | On-demand original-language lookup (Wikidata) with a device cache (`languages.json`), applied to titles when the catalog loads. |
| `Model.kt` | `Offer`, `Title` and JSON (de)serialisation; main-country heuristics. |
| `Sync.kt` | Fetches the catalog from JustWatch (GraphQL, per enabled provider) and Apple TV (web API), looks up original languages via `Languages` only while an original-language filter is active, builds the similarity data for taste seeds (none on a fresh install or while "Keep likes on the TV" is on; the detail page fetches similar titles lazily, unless "Look up similar titles" is off, and caches them), writes `catalog.json`. |
| `YtSync.kt` | Builds the optional curated YouTube catalog from `assets/youtube.json` into `youtube_catalog.json`; does nothing while "YouTube series" is off. |
| `Catalog.kt` | Loads `catalog.json` and the YouTube catalog; applies the Settings filters (a new `Catalog` view is built when they change); ordering, filtering, search, home rows; `Launcher` opens titles in the streaming apps. |
| `Taste.kt` | Taste model: optional `taste.json`, in-app ratings, watch state, similarity, scoring and personal rows. |
| `MediaWatch.kt` | Notification-listener service that reads YouTube's media session and advances the current episode. |
| `MainActivity.kt` | Activity and view model: sync scheduling, state, rating and watch actions. |
| `UI.kt`, `Theme.kt` | Compose screens (Home, Explore, Search, Detail) and the design system. |

## Data flow

```
JustWatch / Apple TV --> Sync --\
                                 +--> catalog.json --> Catalog --> Taste --> UI
Wikidata (on demand) -> Languages -> languages.json --^ (applied when the catalog loads)
assets/youtube.json + YouTube/IMDb -> YtSync -> youtube_catalog.json -/        ^
                                                                               |
IMDb "More like this" + JustWatch similar --> similar*.json -------------------+
assets/taste.json + in-app ratings (SharedPreferences) -----------------------> Taste
```

1. `Sync` queries JustWatch per enabled provider (popular titles first, then release-year buckets to get past the per-list limit), matches Apple TV+ titles to JustWatch entries for scores and genres, and writes `catalog.json` atomically.
2. `Catalog` loads the file and merges the YouTube catalog. `Taste.prepare` precomputes watched ids and taste weights once per load.
3. `Taste` scores titles for the personal rows and similarity; the UI renders rows from `Catalog` and `Taste`.
4. The catalog refreshes at launch when it is older than about 20 hours or its format version is outdated.

## MediaWatch

`MediaWatch` is a `NotificationListenerService`. It runs only while "YouTube series" is on in Settings and otherwise unbinds itself. While the YouTube TV app plays, it reads the media session metadata and position, matches the video to a curated YouTube series, and advances the stored episode when playback nears the end. Data stays on the device.
