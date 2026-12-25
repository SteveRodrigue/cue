# Changelog

## Unreleased

- Settings: a minimum IMDb rating and a minimum Rotten Tomatoes score for For You, Series, Films, Tonight and "More like this", used alone or together. Off by default; Explore and Search still show everything
- Paramount+: the app used in Canada and other countries outside the US (`com.cbs.ca`) is recognised too, and Canadian titles open in it instead of showing "no app can perform this action"
- When a title's link is not accepted by its installed app, Cue opens the app itself instead of handing the link to a browser
- "Watched" checkbox at the end of the open taste switch on For You, Series and Films, at the top of Explore and in Tonight: brings watched titles back. Off by default and remembered. Watched titles have a tick on their poster
- "Keep likes on the TV" stops sending liked titles to JustWatch; suggestions then rely on genre. Off by default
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
