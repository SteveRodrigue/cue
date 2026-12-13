# Architecture

Single-module Android app (`app/`), package `app.cue.tv`. Kotlin, Jetpack Compose for TV, no backend.

## Files

| File | Role |
| --- | --- |
| `App.kt` | `Application`; configures the Coil image loader (memory and disk cache). |
| `Region.kt` | Region values derived from the current country: Apple storefront id, Accept-Language, locale. |
| `Settings.kt` | Runtime settings in SharedPreferences (country, services, metadata language, genre/country/language filters) with a version `StateFlow`; build properties are the defaults. |
| `Providers.kt` | `Provider` data class, the provider registry and the per-country available/default service lists. |
| `SettingsScreen.kt` | The Settings page and its choice dialogs. |
| `Model.kt` | `Offer`, `Title` and JSON (de)serialisation; main-country heuristics. |
| `Sync.kt` | Fetches the catalog from JustWatch (GraphQL, per enabled provider) and Apple TV (web API), resolves countries of origin and original languages via Wikidata, builds the similarity data, writes `catalog.json`. |
| `YtSync.kt` | Builds the optional curated YouTube catalog from `assets/youtube.json` into `youtube_catalog.json`. |
| `Catalog.kt` | Loads `catalog.json` and the YouTube catalog; applies the Settings filters (a new `Catalog` view is built when they change); ordering, filtering, search, home rows; `Launcher` opens titles in the streaming apps. |
| `Taste.kt` | Taste model: optional `taste.json`, in-app ratings, watch state, similarity, scoring and personal rows. |
| `MediaWatch.kt` | Notification-listener service that reads YouTube's media session and advances the current episode. |
| `MainActivity.kt` | Activity and view model: sync scheduling, state, rating and watch actions. |
| `UI.kt`, `Theme.kt` | Compose screens (Home, Explore, Search, Detail) and the design system. |

## Data flow

```
JustWatch / Apple TV / Wikidata --> Sync --\
                                            +--> catalog.json --> Catalog --> Taste --> UI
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

`MediaWatch` is a `NotificationListenerService`. While the YouTube TV app plays, it reads the media session metadata and position, matches the video to a curated YouTube series, and advances the stored episode when playback nears the end. Data stays on the device.
