# Changelog

## Unreleased

- Paramount+: the app used in Canada and other countries outside the US (`com.cbs.ca`) is recognised too, so plain web links and the launcher fallback reach it
- Settings: a minimum IMDb rating for For You, Series, Films and Tonight, remembered between launches. Off by default; Explore and Search still show everything
- Settings: a minimum Rotten Tomatoes score for the same tabs; when both minimums are set, titles must reach both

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
