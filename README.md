# Cue

[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)
![Platform: Android TV](https://img.shields.io/badge/platform-Android%20TV-3ddc84)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF)

**Every streaming service you pay for, in one place, ranked by your taste, at the distance you choose.**

Most apps recommend more of the same. Cue lets you decide how far from your taste tonight's pick should be:

| Spot on | Nearby | Far out |
|---|---|---|
| ![Spot on](docs/screenshots/mode-spot.jpg) | ![Nearby](docs/screenshots/mode-nearby.jpg) | ![Far out](docs/screenshots/mode-far.jpg) |
| **What fits you best.** The genres, countries and kinds of story you keep coming back to. | **Loved by people who love what you love.** Built from the IMDb and JustWatch "more like this" lists of your favourites. | **Not your usual, but outstanding.** Highly rated titles outside your comfort zone, for the nights you want to be surprised. |

<sub>One taste profile, three distances. Titles you have watched stay out of the way until you turn on "Watched"; "Not for me" titles never come back.</sub>

![The taste switch: press OK to choose how far to go](docs/screenshots/mode-open.jpg)

The switch sits at the top right of For You, Series and Films. Collapsed, it shows the current distance; press OK to open the three choices. The rows made for you and every "Best in <genre>" row follow it.

The **Watched** checkbox at the end of the open switch, at the top of Explore and in Tonight, brings watched titles back, with a tick on their posters. It is off by default and remembered.

## How Cue learns your taste

- **Mark as you go.** *Loved it*, *Liked it* and *Not for me* on any title (hold OK on a poster, or on its detail page). Each mark reshapes the profile right away.
- **Or bring your history.** Optionally import a viewing history (see [Configuration](#configuration)) so Cue starts with a profile on day one.
- **Across every service.** The profile ranks Netflix, Prime Video, HBO Max, Apple TV+, Disney+ and local services together, so the best match wins wherever it streams.
- **Private.** The profile lives only on the TV. No account, no server.

## The rest of Cue

Cue builds one browsable catalog of what is available on the streaming services of your country, shows **IMDb and Rotten Tomatoes critic scores** on every title, and opens a title straight in its streaming app. Built with Kotlin and Jetpack Compose for TV; all catalog data is fetched at runtime.

![For You with IMDb and Rotten Tomatoes scores](docs/screenshots/home.jpg)

| | |
|---|---|
| ![Title details with deep links into each service](docs/screenshots/detail.jpg) | ![Tonight: pick a mood, get three films](docs/screenshots/tonight.jpg) |
| **Details.** Scores, cast, trailer and one button per service that opens the title in its app. | **Tonight.** Pick a mood and a length, get three films that fit your taste. |
| ![Explore with filters](docs/screenshots/explore.jpg) | ![Search across all services](docs/screenshots/search.jpg) |
| **Explore.** Filter by service, genre, year, scores, length and country; ranked by Rotten Tomatoes by default. | **Search.** Titles, actors and directors across every service you have. |
| ![First run: choose your services](docs/screenshots/setup-services.jpg) | ![Settings](docs/screenshots/settings.jpg) |
| **First run.** Pick your country and services; only that catalog is downloaded. | **Settings.** Country, services, metadata language, original-language filter, hidden genres and countries. |

<sub>Screenshots show the US catalog. Posters and artwork belong to their respective owners and are loaded at runtime from the data sources below.</sub>

## Features

- Unified catalog of the streaming services you pick (Netflix, Prime Video, HBO Max, Apple TV+, Disney+, Hulu and local services per country) for one country
- IMDb and Rotten Tomatoes scores on posters and detail pages, with a Rotten Tomatoes-first default ranking
- A taste profile with three distances (Spot on, Nearby, Far out), built from your in-app ratings and an optional imported history
- "More like this" on every title (IMDb and JustWatch similarity), "Best in <genre>" rows ordered by your taste, and genre collections
- Hold OK on any poster for quick marks (watched, watching, remove from Continue watching, my list, loved it, not for me)
- "Tonight": pick a mood and a length, get three fitting movies (or six or nine, see Settings)
- Explore with filters (platform, genre, country, year, runtime, minimum IMDb and Rotten Tomatoes score) and search by title, cast or director
- Continue watching, My list, "Not for me" and watched marks
- In-app Settings: country, services, metadata language, original-language filter, hidden genres and countries, switches for optional features
- Deep links into the streaming apps (Netflix, Prime Video, HBO Max, Apple TV and YouTube have dedicated handling)
- Optional YouTube episode tracker (off by default) that advances the current episode of curated YouTube series

## How it works

A background sync pulls the catalog, normalises it and writes `catalog.json` to the app's private storage. The UI reads that file; there is no server of our own. A taste model scores titles for personal rows. See [ARCHITECTURE.md](ARCHITECTURE.md) for files and data flow.

## Data sources

Catalog, availability and ratings are fetched at runtime from publicly reachable endpoints of JustWatch, IMDb, Apple TV and YouTube; Rotten Tomatoes scores reach the app through JustWatch. Original languages come from Wikidata's official query service (CC0 data), fetched only if you use the original-language filter. Cue is not affiliated with or endorsed by any of these services. Apart from Wikidata, the endpoints are unofficial and may change; use for personal, non-commercial purposes and respect each service's terms.

## Install

1. On the TV, turn on **Developer options** and **USB debugging** (on most TVs: Settings → System → About, press *Build* seven times).
2. Download **Cue-x.y.z.apk** from the [latest release](https://github.com/amercans/cue/releases/latest).
3. Install it from a computer on the same network:

   ```sh
   adb connect <tv-ip>:5555
   adb install Cue-1.0.0.apk
   ```

   Or copy the file to the TV and open it with a file manager that can install apps.
4. Open Cue, pick your country and services, and it builds your library in a couple of minutes.

### Which TVs

| Works | Not supported |
|---|---|
| Any **Android TV / Google TV** device on Android 9 or newer: Google TV Streamer, Chromecast with Google TV, Nvidia Shield, Xiaomi Mi Box and TV Stick, Sony Bravia, and Android TV models from TCL, Hisense, Philips and others | **Samsung** (Tizen), **LG** (webOS), **Apple TV**, Philips **Titan OS**, Roku: these are not Android, so they cannot run the app |

Amazon **Fire TV** is Android-based and the app installs, but it is untested there and "Open in…" may behave differently with Amazon's builds of the streaming apps.

Cue is not on Google Play. It relies on unofficial data endpoints and is meant for personal use, so it is shared here as source and as a sideloadable APK.

## Build from source

Requirements: JDK 17 and the Android SDK (set `sdk.dir` in `local.properties` or `ANDROID_HOME`).

```sh
./gradlew assembleDebug                          # debug build
./gradlew assembleRelease                        # release build
adb connect <tv-ip>:5555
adb install -r app/build/outputs/apk/release/app-release.apk
```

Release builds use your own key when `CUE_KEYSTORE` and `CUE_KEYSTORE_PASSWORD` are set (alias `cue`, or `CUE_KEY_ALIAS`); otherwise they are signed with the debug key so they can still be sideloaded. No key is included in this repository.

## Configuration

### Country and services

Cue builds its catalog for one country and a set of streaming services. **Nothing is downloaded until you choose them**: on first launch a two-step flow asks "Where do you watch?" (the device's country is preselected when supported, otherwise US) and "Which services do you have?" (the country's defaults are preselected); only then does the first download start, for exactly that country and those services. The metadata language preselects the device language when supported, otherwise English. Both choices can be changed later (see [In-app settings](#in-app-settings)).

The build properties below only preselect the first-run choice:

| Build property | Meaning | Default |
| --- | --- | --- |
| `-Pcue.country=US` | ISO 3166-1 alpha-2 country, exposed as `BuildConfig.COUNTRY`; preselected when the device country is not selectable | none (US) |
| `-Pcue.providers=nfx,dnp,hlu` | Comma separated service codes (exposed as `BuildConfig.PROVIDERS`); empty means the country's default list | empty |

```sh
./gradlew assembleRelease -Pcue.country=US
./gradlew assembleRelease -Pcue.country=US -Pcue.providers=nfx,dnp,hlu,pmp,atp
```

Selectable countries (those with an Apple TV storefront and language mapping in `Region.kt`): TR, US, GB, DE, FR, NL, ES, IT, CA, AU. Any other `cue.country` still works for the services JustWatch lists there; Apple TV+ then comes from JustWatch instead of Apple's own API.

Default services per country (codes are JustWatch package short names; the registry is `Providers.kt`):

| Country | Default services |
| --- | --- |
| TR | Netflix `nfx`, Prime Video `prv`, HBO Max `mxx`, Apple TV `atp`, Disney+ `dnp`, Exxen `exn`, tabii `tab`, TV+ `ttp`, TOD `tdt` |
| US | Netflix `nfx`, Prime Video `prv`, HBO Max `mxx`, Apple TV `atp`, Disney+ `dnp`, Hulu `hlu`, Paramount+ `pmp`, Peacock `pct` |
| GB | Netflix `nfx`, Prime Video `prv`, HBO Max `mxx`, Apple TV `atp`, Disney+ `dnp`, Paramount+ `pmp`, BBC iPlayer `bbc`, ITVX `itv`, Channel 4 `al4`, Channel 5 `myf`, NOW `ntv` |
| DE | Netflix `nfx`, Prime Video `prv`, HBO Max `mxx`, Apple TV `atp`, Disney+ `dnp`, Paramount+ `pmp`, RTL+ `rps`, Joyn `jyn`, WOW `sko` |
| FR | Netflix `nfx`, Prime Video `prv`, HBO Max `mxx`, Apple TV `atp`, Disney+ `dnp`, Paramount+ `pmp`, Canal+ `cpd`, TF1+ `tf1`, M6+ `sxp` |
| NL | Netflix `nfx`, Prime Video `prv`, HBO Max `mxx`, Apple TV `atp`, Disney+ `dnp`, Videoland `vil`, NPO Start `npo`, Viaplay `vip`, SkyShowtime `sst` |
| ES | Netflix `nfx`, Prime Video `prv`, HBO Max `mxx`, Apple TV `atp`, Disney+ `dnp`, SkyShowtime `sst`, Movistar Plus+ `mp9`, Filmin `fil`, Atres Player `atr` |
| IT | Netflix `nfx`, Prime Video `prv`, HBO Max `mxx`, Apple TV `atp`, Disney+ `dnp`, Paramount+ `pmp`, RaiPlay `rai`, Mediaset Infinity `msp`, TIMVISION `tvi`, NOW `ntv` |
| CA | Netflix `nfx`, Prime Video `prv`, Apple TV `atp`, Disney+ `dnp`, Paramount+ `pmp`, Crave `crv` |
| AU | Netflix `nfx`, Prime Video `prv`, HBO Max `mxx`, Apple TV `atp`, Disney+ `dnp`, Paramount+ `pmp`, Stan `stn`, Binge `bng` |

More services are available per country in the in-app Services list (Crunchyroll, MUBI, Starz, MGM+, AMC+, BritBox, ARD, ZDF, Discovery+, Foxtel and others). Prime Video and Paramount+ are one service each in Cue even though JustWatch uses different package names per country (for example `amp` for Prime Video in the US, GB and DE).

Notes:

- Availability depends on JustWatch's data for the country. Cue only queries packages that JustWatch lists for the country at sync time and skips the rest; a service can appear or disappear there without any change in Cue.
- Only some services have a known Android TV package id (Netflix, Prime Video, HBO Max, Apple TV, YouTube, Disney+, Hulu, Paramount+, Crunchyroll). When their app is installed but accepts none of a title's links, Cue opens the app itself. The others open through their web link (JustWatch deep link first, then the title's web page), which Android TV hands to the installed app or a browser if one handles it. Paramount+ has separate apps for the US (`com.cbs.ott`) and for Canada and other countries (`com.cbs.ca`); Cue uses the one that is installed.
- Apple TV+ is read from Apple's own web API when the country has a known storefront (all selectable countries); otherwise it is fetched from JustWatch like the other services.

### In-app settings

Open **Settings** from the left menu (gear icon, above Refresh). Values are stored on the device (SharedPreferences `settings`); the build properties above are only first-run preselections. Settings follows the Apple TV pattern: a context panel on the left explains the focused row and shows its current value; choices open as sub-pages on the right (Back returns to the row you came from). Single choices apply when picked, multiple choices when you leave the sub-page.

| Setting | Effect |
| --- | --- |
| Country | Downloads the new country's catalog and replaces the current one; no other country is kept or prefetched. Services reset to that country's defaults unless you chose some for it before. |
| Services | Toggles each service available in the selected country. Turning one off hides it at once; turning on a service that is not in the current catalog triggers a refresh. |
| Minimum IMDb rating | For You, Series, Films, Tonight and "More like this" only show titles rated at least this high; unrated titles are left out too. Explore, Search, My list and Continue watching are not affected. Default: any rating. |
| Minimum Rotten Tomatoes | The same for the Rotten Tomatoes score. When both minimums are set, titles must reach both. Titles without a Rotten Tomatoes score are left out, and many have none. Default: any score. |
| Metadata language | Language of titles and descriptions (`en`, `tr`, `de`, `fr`, `es`, `it`, `nl`). Changing it refreshes the catalog. Genres stay in English. |
| Original language | Show all, show only selected languages, or hide selected languages. JustWatch has no original-language field, so Cue looks it up on Wikidata (matched by IMDb id) **only when you turn this filter on** (and on later refreshes only while it is on), for titles whose language is not cached yet; Settings shows "Looking up languages…" while it runs. Without a cached language it falls back to the main language of the production country. Titles with an unknown language are never filtered out. A co-production made in several languages, such as an Italian-American film, stays as long as one of them is allowed. Only original languages count: a title that is available dubbed in your language can still be hidden, because JustWatch does not list the audio languages of every service. |
| Hidden genres | Genres removed everywhere (rows, Explore, Search, recommendations, Tonight). Default: Kids & Family, Animation, Music & Musical. |
| Hidden countries of origin | Titles produced only in these countries are removed everywhere; co-productions with another country stay. Empty by default. |
| Optional features | Switches and choices, each with a description and a privacy rating (below). |

| Optional feature | Default | Privacy impact | Effect |
| --- | --- | --- | --- |
| Look up similar titles | On | Medium | Opening a title asks IMDb and JustWatch for similar ones, sending the title's id. When off, opening a title contacts neither; "More like this" uses the lists already on the device and genre matching. |
| Keep likes on the TV | Off | Medium when off, low when on | When on, titles you liked or loved are not sent to JustWatch during the catalog refresh, and Nearby goes by genre instead of similar titles. Your marks still shape the suggestions, on the device. Opening a title is covered by the switch above, liked or not. The privacy gain is small: even when this is off, Cue never logs in to JustWatch, so likes reach it with your IP address but no name or account. After turning it off, similar titles are updated at the next refresh. |
| YouTube series | Off | High | Downloads and shows the series in `youtube.json` (contacts YouTube and IMDb) and lets the episode tracker run. When off, nothing is downloaded, the series are hidden and the tracker reads nothing, even with notification access. Rated high because notification access covers every app's notifications, although Cue only reads YouTube's media session. Your episodes are kept. Only listed when the app was built with a `youtube.json`. |
| Films on Tonight | 3 | None | How many films "Tonight" shows at once: 3, 6 or 9. With 6 or 9 the cards are smaller, so they all fit on one screen. |

If the filters hide every title, the screens say so and point back to Settings.

### Optional personal data

Both files are optional. Without them Cue starts with an empty taste profile and no YouTube series. The series show once **YouTube series** is on in Settings. Put them in `app/src/main/assets/` before building; they are git-ignored.

**`taste.json`** (JSON object, all keys optional)

| Key | Type | Meaning |
| --- | --- | --- |
| `watched` | array of strings | Titles already seen, hidden from lists. Names are normalised: lower case, letters and digits only (`"The Office"` becomes `"theoffice"`). |
| `genres` | object, genre to weight | Genre preference. Weights `<= -1` hide a genre when browsing; weights `> -0.3` can appear as preferred genre rows, ordered by weight. Genre names are JustWatch's English names (for example `"Drama"`, `"Mystery & Thriller"`). |
| `countries` | object, country code to weight | Country-of-origin preference, for example `{"KR": 1.0}`. |
| `seeds` | object, JustWatch id to weight | Liked titles that feed "Because you liked X" and the similarity sync, for example `{"tm12345": 2.0}`. |
| `ratings` | object, normalised title to integer | Your ratings: `-1` not for me, `1` liked, `2` loved. |
| `finished` | array of strings | Normalised names of series you finished; they stay out of Continue watching. |

**`youtube.json`** (array of curated YouTube series; see `youtube.example.json`)

| Key | Meaning |
| --- | --- |
| `title` | Display title (required) |
| `playlist` | YouTube playlist id with the episodes in order (required) |
| `imdb` | IMDb id, used for the poster and year (optional) |
| `year`, `seasons`, `description`, `genres`, `cast` | Metadata shown in the app (optional) |
| `trailerFirst` | `true` if the first playlist video is a trailer rather than episode 1 |
| `progress` | Episode number to start from if nothing is recorded yet |

An optional `watching.json` (array of `{"title", "last", "date"}`) can seed the Continue watching row with an in-progress note and an ISO date.

### YouTube episode tracker

The tracker follows which episode of a curated YouTube series is playing. Turn on **YouTube series** in Settings → Optional features first. It also needs notification-listener access, granted once over adb:

```sh
adb shell cmd notification allow_listener app.cue.tv/app.cue.tv.MediaWatch
```

It only reads YouTube's media session locally (title and playback position) to advance the current episode. Without this access everything else works; you just mark episodes yourself.

## Privacy

Cue has no analytics, no accounts and no telemetry. Nothing leaves the device except the catalog requests to the data sources above. Those requests carry title IDs (for example to look up similar titles for the ones you liked or open; in Settings, **Keep likes on the TV** stops the lookup for liked titles and **Look up similar titles** the one for opened titles), never account or personal data. Ratings, watch history and taste data are stored locally in the app's private storage.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md). Security issues: see [SECURITY.md](SECURITY.md). Release notes: [CHANGELOG.md](CHANGELOG.md).

## License

[MIT](LICENSE)

Made by Ahmet Mercan ([@amercans](https://github.com/amercans)).

The bundled Inter font is licensed under the SIL Open Font License 1.1, see [licenses/Inter-OFL.txt](licenses/Inter-OFL.txt).
