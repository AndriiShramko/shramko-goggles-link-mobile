# Shramko Goggles Link Mobile: the prototype UI

**Status: prototype. It does not stream yet**, and every screen says so. It shows what the phone apps
("Shramko Goggles Link for Android", "Shramko Goggles Link for iPhone") are meant to look like, so people and their
AI agents can build the apps around it. Plan and tasks: [AndriiShramko/shramko-goggles-link-mobile#1](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/1).

The goal: start a game on your phone and see it in your DJI goggles (Goggles 3, Integra; Goggles 2 experimental;
N3 is not supported yet, not on a PC either). Two ways are planned:

- **A. Cable to the goggles** (Android): the phone itself talks to the goggles over USB-C. Research: [AndriiShramko/shramko-goggles-link-mobile#5](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/5).
  iPhone: a direct cable is being researched; Apple may not allow it ([AndriiShramko/shramko-goggles-link-mobile#13](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/13)).
- **B. Through a computer** (Android, iPhone): the phone's screen is shown on a PC or Mac (Android: scrcpy;
  iPhone: an AirPlay receiver app) and Shramko Goggles Link streams that screen to the goggles. Maybe possible today
  with no new code; not tested by us yet: [AndriiShramko/shramko-goggles-link-mobile#2](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/2).

## Open it

Plain HTML + CSS + JS: no framework, no build step, no npm, nothing loaded from the network.

```
cd ui
python -m http.server 8000
```

Then open http://localhost:8000/ in any browser, best with the phone view of the browser's developer tools
(360-430 px wide). Opened straight from disk (file://), browsers block reading the JSON files: the English text of
`index.html` still shows, the project list does not.

URL options: `?lang=en|pl|uk|ru|zh`, `?theme=system`, `?audit=1` (a layout self-check: elements wider than the screen,
cut text, touch targets under 48 px, buttons without a name, missing translations; the result is in
`<meta name="ggl-audit">`).

## Files

| File | What it holds |
|---|---|
| `index.html` | All six screens and the English fallback text (every `data-i18n` element) |
| `styles.css` | The look: the same colour tokens as the Windows window (`gui/ui/shell.html` of the main project), dark by default |
| `app.js` | Hash routes, language, the project list from `ecosystem.json`, the `?audit=1` check |
| `manifest.webmanifest` | Makes the page installable ("Add to Home screen"); its icon is `app-icon.svg` next to it |
| `app-icon.svg` | The app icon inside `ui/`, so the manifest finds it when only `ui/` is served; written by `brand/make_brand.py`, the same as `brand/app-icon.svg` |
| `sw.js` | The service worker: caches only the files of `ui/` so the page opens offline after the first visit; the page comes from the network first, the other files from the cache and are refreshed behind it. Add a new file of `ui/` to its list and bump `GGL_SW_VERSION` |
| `i18n/<lang>.json` | Texts in en, pl, uk, ru, zh (same keys in every file) |
| `ecosystem.json` | Our projects for DJI goggles, one list for every app of the family |

Screens (hash routes, a tab bar at the bottom, About from the top right):
`#/connect` (way A or B, the goggles, a status card), `#/stream` (source, picture preset in words, a disabled Start),
`#/projects` (cards from `ecosystem.json`), `#/build` (the four contributor levels with their tasks),
`#/help` (what the app is meant to do to the goggles, how to report a problem), `#/about` (language, theme, version,
licence).

Links written `ISSUE:<slug>` are tasks not posted yet; the prototype shows a short note instead of opening them.

## Add a language

Copy `i18n/en.json` to `i18n/<code>.json`, translate the values (keep the keys), add `<option value="<code>">` to
`#lang-pick` in `index.html` and the code to `LANGS` in `app.js`, then run `python tools/check_ui.py` (the same check
runs on every pull request) and `python -m pytest -q tests`.

## ecosystem.json

One list of our projects that every app is meant to read (Windows, Mac, Android, iPhone), later published on the
`update-feed` branch next to `community.json`. Format (`schema: 1`):

| Field | Meaning |
|---|---|
| `id` | Stable id, lowercase with dashes |
| `name` | A string, or `{"en": ..., "pl": ...}` when the name is translated |
| `line` | One line per language, `en` required; other languages fall back to `en` |
| `status` | `released` (shown as "Available"), `beta`, `alpha`, `experimental`, `community`, `in_development`, `research`, `prototype`, `not_supported`, `open` |
| `platforms` | `[{"id": "windows", "status": "beta"}]`; ids: `windows`, `mac`, `linux`, `android`, `iphone`, `goggles3`, `web` |
| `features` | Optional list of short lines, each per language |
| `url` | The project's page (https only) |
| `join` | Optional `{"url": ..., "text": {per language}}`: where to start helping |
| `author` | Optional GitHub login of a community project's author |
| `self` | `true` only for the app that shows the list |

Each app translates the status and platform codes itself (`status.*`, `platform.*` in `i18n/`).

## Wrapping it in a native app

The same folder is meant to be the UI of both apps (tasks [AndriiShramko/shramko-goggles-link-mobile#7](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/7), [AndriiShramko/shramko-goggles-link-mobile#8](https://github.com/AndriiShramko/shramko-goggles-link-mobile/issues/8)):

- **Android**: a WebView that serves this folder from the app's assets through `WebViewAssetLoader` (so `fetch` of
  the JSON files works), or Capacitor.
- **iPhone**: a `WKWebView` that loads `index.html` with read access to the folder, or Capacitor.

The native side will add what a web page cannot do (find the goggles, capture the screen, stream). How the page
talks to it is part of those tasks; until then nothing in this folder touches USB or the goggles.

## Rules for texts

The same as for the PC program: no latency or frame-rate numbers until they are measured on goggles, no dates,
nothing called "works" before a live check on real goggles; new things are labelled prototype / research /
experimental. The banner "Prototype: does not stream yet" stays until the app really streams.
`tools/check_ui.py` (CI) and `tests/test_ui.py` check the texts, the keys, `ecosystem.json` and the banner.

## Brand

SVG masters in `../brand/` (app icon, Android adaptive icon layers, Discord icon and banner, announcement image,
social card), written by `python brand/make_brand.py`. The goggles are the program's own goggles icon, not a
DJI shape or logo: this is an independent project, not made or endorsed by DJI.

Part of the Shramko Goggles Link family ([main project](https://github.com/AndriiShramko/shramko-goggles-link)),
AGPL-3.0-or-later.
