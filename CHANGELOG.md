# Changelog

## Unreleased

- Settings: "Optional features" page with an on/off switch, a description and a privacy rating per feature
- "Look up similar titles" can be turned off: opening a title then contacts neither IMDb nor JustWatch
- YouTube series and the episode tracker are now off until "YouTube series" is turned on, also for builds with a `youtube.json`
- "Films on Tonight": Tonight can show 6 or 9 films at once instead of 3

## 1.0.0

Initial release.

- First launch asks for country and services before anything is downloaded; the device's country and language are preselected. Changing the country later downloads only the new country
- Original languages are looked up on demand, only while an original-language filter is on; a fresh install never contacts Wikidata
- Settings and the first-run flow use a tvOS-style two-pane layout with sub-pages instead of dialogs

- Catalog of the streaming services of a configurable country (`cue.country`) with per-country default service lists (`cue.providers` overrides them): Netflix, Prime Video, HBO Max, Apple TV+, Disney+, Hulu, Paramount+, Peacock and local services
- In-app Settings: country, services, metadata language, original-language filter, hidden genres and hidden countries of origin
- IMDb and Rotten Tomatoes scores, taste-based recommendations, "More like this", Explore filters and search
- Deep links into the streaming apps, with a generic fallback (JustWatch link, web link, app launcher) for services without special handling
- Optional curated YouTube series with an episode tracker
- Optional `taste.json` and `youtube.json` assets
