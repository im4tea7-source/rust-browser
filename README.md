# 🦀 RRF Browser — Expert Android Web Browser in Rust (with Chrome Extension Support)

[![Android CI](https://github.com/im4tea7-source/rust-browser/actions/workflows/android.yml/badge.svg)](https://github.com/im4tea7-source/rust-browser/actions/workflows/android.yml)
[![Latest APK](https://img.shields.io/badge/download-APK-brightgreen)](https://github.com/im4tea7-source/rust-browser/releases/latest)
[![Rust](https://img.shields.io/badge/core-Rust-orange)](rust/src)
[![MV3](https://img.shields.io/badge/extensions-Chrome%20MV3-blue)](extensions)
[![License: MIT](https://img.shields.io/badge/license-MIT-lightgrey)](LICENSE)

A fast, private, fully-customizable Android browser whose **policy engine is written in Rust**
and whose renderer is Android's **Chromium System WebView** — plus a real **Chrome Extensions
Manifest V3 (MV3) engine** so you can install `.zip` extensions from the Chrome Web Store
(or any MV3 source) and have their content scripts, styles, popups and `chrome.*` APIs work.

> **Architecture in one line:** Rust decides everything (URL, blocking, security, MV3 matching,
> tabs/history rules) → Kotlin/Compose renders it → Chromium WebView displays the web.
> This is the same proven pattern as the Rust+WebView browsers on GitHub
> ([Veyra-Browser](https://github.com/XclassicgRBLX1/Veyra-Browser),
> [Orbit](https://github.com/egeeuzun/orbit) with Brave `adblock-rust`,
> [ducklingWeb](https://github.com/The-duckling-Group/ducklingWeb),
> [Webview-Rust](https://github.com/uzumaki2204/Webview-Rust)) and Servo's
> "Rust core + platform renderer" philosophy — but with a complete MV3 extension engine
> and an expert feature set.

---

## 📲 Install the app (no Android Studio needed)

1. Go to **[Releases](https://github.com/im4tea7-source/rust-browser/releases/latest)**
2. Download `RRF-Browser-<version>-arm64-v8a.apk` (1.8 MB, signed release build)
3. On your phone: allow *"Install unknown apps"* for your browser/file manager, then tap the APK
4. Open **RRF Browser** 🦀

Every push to `main` also builds a fresh APK under
[Actions → Android CI & Release](https://github.com/im4tea7-source/rust-browser/actions)
(artifact: `Ferris-Browser-debug-apk`, kept 30 days).

---

## ✨ Features

### Rust core (`rust/` — `ferris_core.so`, JNI)
| Module | What it does |
|---|---|
| `url_engine.rs` | Omnibox resolution (URL vs search), HTTPS-First upgrade, search-engine templates (DuckDuckGo, Google, Brave, Bing, Startpage, Ecosia, Mojeek, custom `%s`), favicon/host extraction |
| `blocker.rs` | Network ad/tracker blocker (suffix-list classifier for DoubleClick, GA, Meta, Criteo, Taboola, fingerprinting, miners…) + cosmetic CSS |
| `security.rs` | Dangerous-download guard (`.apk/.exe/.sh/…`), homograph/typosquat detection, cleartext-HTTP warnings |
| `extension.rs` | **Chrome MV3 engine**: `manifest.json` parser, Chrome match patterns (`*://*.example.com/*`, `<all_urls>`), content-script injection decisions, host-permission checks |
| `tab_manager.rs` | Tabs: private, pin, mute, duplicate, recently-closed restore, idle hibernation |
| `history.rs` | History ranking/suggestions, bookmarks HTML export |
| `settings.rs` | Typed settings model (mirrored in DataStore) |
| `palette.rs` | Dominant-color extraction for adaptive chrome |

### Android app (`android/` — Kotlin + Jetpack Compose + Material 3)
- **Omnibox** with live history/bookmark autocomplete, lock/cleartext indicators
- **Multi-tab**: grid switcher with favicons, private tabs, duplicate, undo-close, per-tab WebView pool
- **History, bookmarks, downloads** (DownloadManager + dangerous-file block), **reader mode**, **find in page**, **share**, **desktop UA per settings**, **fullscreen video**, **hardware-keyboard shortcuts** (`Ctrl+T/W/L/R/D/F`, `F5`, `Back`)
- **Material You** dynamic color, light/dark/system themes, edge-to-edge
- **Safe Browsing** (WebView) + Rust homograph/cleartext banners
- **Room** DB (history/bookmarks/extensions) + **DataStore** settings

### 🧩 Chrome Extension Support (MV3)
1. **Import** any MV3 `.zip` via the system file picker (SAF) → unzipped to app-private storage (zip-slip guarded).
2. **Parse & validate** `manifest.json` in Rust (MV3 only; MV2 rejected with a clear error).
3. **Permissions UI** shows `permissions` + `host_permissions` before you enable.
4. **Inject** matching `content_scripts` (JS + CSS, `run_at`, `all_frames`) on every page commit — Rust decides *what*, Kotlin injects *how*.
5. **`chrome.*` polyfill** (injected before content scripts): `chrome.storage.local/sync`, `chrome.runtime.getURL/sendMessage/onMessage/getManifest`, `chrome.tabs.query/getCurrent`, `chrome.scripting.executeScript`, `chrome.action`, plus `browser.*` alias.
6. **Popup**: `action.default_popup` opens in a bottom-sheet WebView with the same bridge.
7. **Web-accessible resources** served via the `ferris-extension://<id>/<path>` scheme.
8. **Manage**: enable/disable/remove extensions in Settings → Extensions.

> **Honest scope:** MV3 *content scripts, CSS, popups, storage and messaging* are fully supported.
> `background.service_worker` is parsed and stored (shown in the manager); running a full
> service-worker runtime inside WebView is the documented next step (see Roadmap).
> This matches how VibeBrowser and other WebView browsers implement MV3 on Android.

### ⚙️ MV3 `background.service_worker` runtime

MV3 moved all background logic into a service worker. RRF Browser runs one per
extension in a hidden WebView (`assets/mv3/worker.html`), pre-loaded with a
`chrome.*` shim, and wires a real message bus between page contexts and workers:

```
page  ──runtime.sendMessage──▶  Kotlin ──__rrfWorkerDispatch──▶  worker
page  ◀──__rrfChromeResolve──   Kotlin ◀──── reply (post)  ────  worker
worker ──tabs.sendMessage──▶    Kotlin ──__rrfChromeDispatch──▶  page
worker ◀──__rrfWorkerResolve──  Kotlin ◀──── tabs.reply  ──────  page
```

| API | Status |
| --- | --- |
| `runtime.onInstalled` / `onStartup` / `sendMessage` / `onMessage` / `getManifest` / `getURL` | ✅ |
| `storage.local` / `.sync` (promise + callback, `onChanged`, JSON values, per-extension) | ✅ |
| `tabs.query` / `get` / `getCurrent` / `sendMessage` / `create` / `update` / `onUpdated` / `onActivated` | ✅ |
| `alarms.create` / `clear` / `onAlarm` (minute granularity, foreground) | ✅ |
| `action.setBadgeText` / `setTitle` (badge shown in Settings → Extensions) | ✅ |
| `scripting.executeScript({func})` | ✅ basic |
| `runtime.connect` ports, `notifications`, `declarativeNetRequest` rule sets | ⚠️ stubs |

Workers are reconciled against the installed-extension list (`sync()`), keep one
warm WebView each while the app is running, and every request is guarded by a
timeout so a dead worker can never hang a page.

Protocol tests run in Node — no device needed:
```bash
node tools/test-shims.mjs     # 14 assertions across both shims
```

### 🧱 Tech-debt pass + storage areas (v2.7.0)

**`MainActivity.kt`: 2,597 → 847 lines.** The activity now holds only lifecycle, state and
tab/webview plumbing:

| File | Lines | What moved there |
| --- | --- | --- |
| `ui/screens/BrowserScreen.kt` | 555 | the whole Compose tree (was one 1,495-line function) |
| `ui/panels/ExtensionsPanel.kt` | 263 | extension manager UI |
| `ui/panels/SettingsPanel.kt` | 119 | settings sheet |
| `ui/panels/DownloadsPanel.kt` | 108 | downloads list |
| `ui/panels/PalettePanel.kt` | 93 | Ctrl+K palette host |
| `ui/panels/MenuPanel.kt` | 91 | main menu |
| `ui/panels/{SiteSettings,Themes,TabSwitcher,History,Bookmarks}Panel.kt` | 71 / 63 / 65 / 35 / 31 | per-panel sheets |
| `web/WebViewClients.kt` | 220 | `WebViewClient`/`WebChromeClient` wiring |
| `BrowserTab.kt` | 37 | `BrowserTab` / `TabGroup` models |

Panels are `internal fun MainActivity.XPanel()` extensions in `com.ferris.browser.ui.panels`,
so they keep direct access to browser state without a 40-parameter callback surface, and the
activity body reads as a list of panels. The carve-out is scripted
(`tools/extract_panels.py`, `tools/move_member.py`) and every block was brace-verified.

**`chrome.storage` areas are real.** `local`, `sync` and `session` used to be the same
bucket (and `session` was an alias of `local`). Now:

| Area | Storage | Lifetime |
| --- | --- | --- |
| `local` | `<extId>.json` | until the extension is removed |
| `sync` | `<extId>.sync.json` | until the extension is removed (no cloud sync) |
| `session` | memory only | until the process dies, as in Chrome |

`chrome.storage.onChanged` now fires globally with the area name as the second argument, and
`remove`/`clear` report `oldValue` exactly like Chrome. Bridge calls carry the area, so page
contexts (`storage.sync.get`, …) and service workers share one implementation
(`ExtensionStorage` + `ChromeBridge.storageCall`).

Tests: 45 shim assertions (was 40) and 8 new JVM tests for area semantics
(separate namespaces, session never touching disk, restart isolation, remove/clear scoping,
key filtering, `drop`) — 36 JVM tests total.

### ⌘ Ctrl+K command palette + theme-matched launcher icon (v2.6.0)

**Command palette** — *Ctrl+K* (or *Ctrl+P*) opens a keyboard-first surface for the whole
browser. Actions first (new tab / private tab / tab group, phone↔desktop mode, reader mode,
find in page, reload, bookmark, share, reduce motion), then panels (tabs & groups, history,
bookmarks, downloads, extensions, themes, site settings, settings), then every open tab with
its group name and group colour. Matching is offline and token-based: all tokens must appear
in title, subtitle or keywords, and title-prefix hits outrank substrings, so `the` surfaces
**Themes** before `themeforest.net`. Enter runs the top hit, an unmatched query leaves a
*Search the web for “…”* row, `Esc`/Back closes. Ranking logic is pure Kotlin and covered by
5 JVM tests (`CommandRankTest`) — 28 JVM tests total.

**Theme-matched launcher icon** — 13 adaptive icons ship in the APK, one per theme, each an
`<activity-alias>` disabled by default. Turn on *Settings → Match icon to theme* and the
launcher entry follows the active theme:

| Theme | Background | Theme | Background |
| --- | --- | --- | --- |
| Aero Glass | `#6FD3F2` | Wii | `#BFE9F7` |
| Dark Aero | `#0E2E3C` | Xbox 360 | `#6DBE45` |
| Windows XP | `#245EDC` | Xbox Original | `#3E9B2E` |
| Windows Vista | `#1B6E8C` | PlayStation 2 | `#0B1F52` |
| Windows 98 | `#008080` | Xbox Series X | `#101418` |
| Older Brother | `#1B1408` | Command Prompt | `#0C0C0C` |
| Graffiti | `#7A3FA8` | | |

**Icon switching detail (v2.6.1)** — every launcher entry is an `<activity-alias>`
(`LauncherDefault` + one per theme) and `MainActivity` keeps no MAIN/LAUNCHER filter, so an
icon switch only enables/disables aliases. Disabling an alias' *target* activity (the first
2.6.0 build did exactly that) can make the alias unlaunchable on some launchers.

`engine/LauncherIcon.kt` enables exactly one alias with
`setComponentEnabledSetting(..., DONT_KILL_APP)`, keeps the plain activity as the fallback,
and `FerrisApplication.onCreate()` calls `ensureLaunchable()` so a half-applied switch can
never leave the app without a launcher entry. Icons are `<adaptive-icon>` XML with a
`<monochrome>` layer (Android 13+ themed icons tint correctly) and add ~10 KB to the APK.

### 🎛️ Per-site controls · reduce motion · custom accent (v2.5.0)

**Per-site controls** — Menu → *Site settings* for the current host. Each toggle
is tri-state: unset means "follow the global setting", and the row shows a
`custom` marker when you have overridden it.

| Site toggle | Effect |
| --- | --- |
| JavaScript | applied to the WebView before the next load |
| Desktop mode | per-host UA + viewport, independent of the global switch |
| Block ads & trackers | skips the DNR engine, filter lists, heuristics *and* cosmetic CSS for that host |
| HTTPS only | upgrades `http://` to `https://` on that host |
| Clear cookies | expires every cookie the host stored |
| Reset | drops all overrides for the host |

Hosts are normalised (`www.` stripped, lowercased) so one entry covers the site.
Stored in `filesDir/site-prefs.json`; only non-default values are written.

**HTTPS-First actually works now** — the setting existed but was never applied.
It is wired in `navigate()` (and per-site overrides win).

**Reduce motion** — Settings → *Reduce motion* snaps the tab-change flip instead
of animating it and never registers the accelerometer parallax.

**Custom accent colour** — Themes → *Accent colour*, eight presets that recolour
the palette's accent slots while keeping the theme's glass; "ferris" restores the
theme's own colours.

### 🚫 EasyList / EasyPrivacy compiled in Rust (v2.4.0)

Real Adblock-Plus filter lists now drive the blocker. `rust/src/easylist.rs`
translates list text into the *same* rule objects the extension API produces, so
there is one matcher (`dnr::evaluate`) and one set of semantics to test.

| | |
| --- | --- |
| Filters | `\|\|domain^`, `^` separators, `*` wildcards, `\|` anchors, `@@` exceptions |
| Options | `script` `image` `stylesheet` `object` `xmlhttprequest` `subdocument` `document` `font` `media` `websocket` `ping` `other` `domain=a\|~b` `important` `popup` `redirect=` `csp=` `removeparam` |
| Cosmetic | `##.ad-slot` generic element hiding → one stylesheet per page (`#@#` exceptions honoured) |
| Layers | extension rules first (an extension `allow` overrides the lists), lists second |
| Bundled | `assets/filters/easylist-mini.txt` — 124 network + 39 cosmetic rules derived from real EasyList patterns |
| Full list | Settings → **Update filter lists** fetches `easylist.to`, caches it in `filesDir/filters/`, parses and installs |
| Toggle | Settings → **EasyList ad blocking** (reloads the page when flipped) |

Approximations, stated honestly: `third-party` / `~third-party` are ignored
(WebView exposes no per-request initiator trust), domain-scoped cosmetic rules
`example.com##.x` are skipped (they need per-page evaluation), and regex filters
outside the literal/wildcard subset are counted as unsupported rather than
mis-matched.

### 🗂️ Tab groups (v2.3.0)

Named, coloured groups in the tab switcher:

* **Group header** — colour dot, name, tab count, collapse/expand, `+` for a new
  tab inside the group, pencil to rename/recolour/delete inline
* **Assign** — the label icon on any tab card opens a chips row: pick a group,
  create a new one, or remove the tab from its group
* **Open in new group** — long-press a link; the page opens in a freshly created
  colour-coded group
* Collapsing a group hides its tabs but keeps them loaded; deleting a group
  leaves its tabs open (they become ungrouped)
* Groups and membership persist through session restore (`SavedGroup`), and old
  sessions without groups still load

### 💾 Session restore · downloads list · long-press menu (v2.2.0)

**Session / tab restore** — the tab list is written to `filesDir/session.json` on
pause/stop and after every tab change, and replayed on the next launch. Only the
tab you were on is loaded; the rest come back hibernated and load when you switch
to them, so cold starts stay fast. Private tabs are never persisted. Toggle:
Settings → *Restore tabs on startup*.

**Downloads list** — `DownloadStore` indexes every request we hand to
DownloadManager, so Menu → **Downloads** shows file name, live progress, size and
date, with open / share / delete per row. Completed files open through the
system handler; failed ones tell you the download failed and let you copy the
link.

**Long-press fixed** — holding a link produced no menu. `View.setOnLongClickListener`
is unreliable on WebView: Chromium's gesture detector consumes the press for text
selection first. `RRFWebView.performLongClick()` is the hook that actually fires,
so the menu now opens on a link or image with:

* Open link in new tab · **Open link in background** · Open link in private tab
* Copy link · Share link
* Open image in new tab · Copy image address · **Download image**
* any `chrome.contextMenus` items from installed extensions

Menu → **Page actions** opens the same sheet without needing a hit-test.

### 🔌 Ports · document_start scripts · extension manager (v2.1.0)

| Piece | Notes |
| --- | --- |
| `chrome.runtime.connect` | content script / popup → worker, duplex, long-lived; id issued synchronously by Kotlin |
| `chrome.runtime.onConnect` | worker side gets a port with `name`, `sender.url`, `onMessage`, `onDisconnect` |
| `port.postMessage` / `disconnect` | routed both ways; ports are dropped when their worker dies |
| Worker-initiated `connect` | returns a port synchronously, fans out to the extension's page contexts |
| `run_at: document_start` | content scripts + CSS now run **before HTML parses**, via `WebViewCompat.addDocumentStartJavaScript` |
| `run_at: document_end` / `document_idle` | gated on DOMContentLoaded / load inside the same bundle |
| match patterns | manifest `matches` are translated to regex once and tested per document |
| Manager | permission chips, ⚠ full-access warning, per-extension DNR rule count, restart-worker and remove buttons |

The bundle is rebuilt and re-registered whenever the enabled-extension set
changes; WebViews older than Chromium's `DOCUMENT_START_SCRIPT` feature fall back
to the previous inject-on-finish path.

`extensions/sample-port-ping/` demonstrates both: a `document_start` content
script that opens a port and prints the round-trip time in a floating chip.

### 🛡️ declarativeNetRequest — real blocking, matched in Rust (v2.0.0)

Extension rules are now compiled by the Rust core (`rust/src/dnr.rs`) and
enforced on every request in `WebViewClient.shouldInterceptRequest`.

| Piece | Notes |
| --- | --- |
| `chrome.declarativeNetRequest` | `updateDynamicRules`, `updateSessionRules`, `getDynamicRules`, `getSessionRules`, `isRegexSupported`, all Chrome constants |
| Actions | `block`, `redirect`, `upgradeScheme`, `allow`, `allowAllRequests` |
| `urlFilter` | `\|\|domain^` anchors, `*` wildcard, `^` separator, `\|` start/end anchors |
| `regexFilter` | literal/wildcard subset (real regex constructs are reported as unsupported) |
| Conditions | `resourceTypes`, `requestDomains`, `excludedRequestDomains`, `initiatorDomains`, `excludedInitiatorDomains`, legacy `domains` |
| Priority | highest wins; `allow` beats `block` at equal priority |
| Static rulesets | `declarative_net_request.rule_resources` JSON files load automatically (what uBO Lite / AdGuard MV3 ship) |
| Persistence | dynamic rules → `filesDir/dnr-rules/<id>.json`; session rules are memory-only |
| `chrome.webRequest` | observational `onBeforeRequest` / `onCompleted` (MV3 semantics), including an `rrfBlocked` flag |

Blocked top-level navigations get a readable "Blocked by an extension" page
instead of a white screen; blocked subresources return `204`. The Extensions
sheet shows the live rule count and how many requests were stopped.

`extensions/sample-shield/` is the demo: 6 session rules, an on/off switch, an
`upgradeScheme` rule and a blocked counter driven by `chrome.webRequest`.

### 🖱️ contextMenus · tab actions · webNavigation (v1.9.0)

| API | Status |
| --- | --- |
| `contextMenus.create` / `update` / `remove` / `removeAll` + `onClicked` | ✅ long-press a link or the page |
| `tabs.remove` / `reload` / `duplicate` / `update({url, active})` | ✅ native tab actions |
| `webNavigation.onBeforeNavigate` / `onCommitted` / `onDOMContentLoaded` / `onCompleted` | ✅ fired from `WebViewClient` |
| `webNavigation.getFrame` / `getAllFrames` | ✅ single-frame approximation |

Long-pressing a link or image opens the **Page actions** sheet: built-ins (open in
new tab, copy link, share, open image) plus every `chrome.contextMenus` item the
installed extensions registered for that hit-test context. Text long-press keeps
the native selection bar.

`extensions/sample-tab-tools/` is a background-only demo: it registers five menu
items, drives tab duplicate/reload/close through `chrome.tabs`, and counts
navigations with `webNavigation` into a badge.

### 🧩 Tabs, rendering modes and popups (v1.8.0)

* **Tabs** — the start-page flag is per tab, so tapping a tab in the switcher
  shows its page immediately (previously a global flag kept the WebView at
  `alpha = 0` until you navigated again).
* **Phone / desktop switch** — menu toggle: phone uses the mobile UA with pages
  fitted to the screen; desktop uses a desktop UA with full-width layout. Applies
  to every open tab and reloads the current one.
* **Themes** — their own section (menu → Themes) instead of being buried at the
  bottom of Settings.
* **Extension popups** — served over
  `https://appassets.androidplatform.net/ext/<id>/<popup>` so relative CSS, JS
  and images load, with the `chrome.*` shim injected at document start; the
  sheet measures the popup and sizes itself, and links open as real tabs.

### 🛒 Install straight from the Chrome Web Store

Settings → Extensions → **Install from Chrome Web Store**: paste a store link
(`https://chromewebstore.google.com/detail/<slug>/<id>`) or a bare 32-character
id and RRF fetches the signed package itself.

The store hands out **CRX3** files, so the install path is a real verification
pipeline, not a rename:

| Step | Where | What it does |
| --- | --- | --- |
| 1 | `rust/src/webstore.rs` | Recognises store URLs (new + legacy shapes), validates the id alphabet `a–p`, builds the update-check URL |
| 2 | `WebStoreInstaller` | Downloads the CRX with a Chrome UA, tries several store endpoint profiles |
| 3 | `Crx3.parse` | Splits magic/version/header/payload, reads the protobuf `CrxFileHeader` |
| 4 | `Crx3.verify` | **identity**: `SHA-256(publicKey)[0..16] → a–p` must equal the requested id (and the `crx_id` inside `SignedData`); **integrity**: `SHA256withRSA` over `"CRX3 SignedData\0" \| len \| signed_header_data \| zip` |
| 5 | `ExtensionEngine` | Only then is the zip payload extracted and the MV3 manifest parsed by Rust |

**Browsing the store works too.** Google refuses to offer installation to a
WebView ("available on desktop"), so store pages get three treatments:

1. a **desktop Chrome UA** plus a `WebViewFeature.DOCUMENT_START_SCRIPT` that
   pins `navigator.userAgent`, `navigator.platform` and `navigator.userAgentData`
   *before* Google's JS runs,
2. an injected **"Add to RRF Browser"** glass button on every detail page
   (`assets/mv3/webstore.js`) that calls the native CRX3 pipeline and shows
   *Added · verified* when done,
3. navigation interception — if Google's own button falls back to
   `clients2.google.com/service/update2/crx`, the request is captured and
   installed natively instead of downloading a file.

A package that fails either check is never unpacked. `Install .zip / .crx file`
uses the same verifier for side-loaded CRX files.

> **Network caveat:** some networks/regions get an empty `HTTP 204` from
> `clients2.google.com` (Google declines to serve the package). RRF reports that
> clearly and suggests downloading the `.crx` on a PC and importing it — same
> verified pipeline, no store request.

### 📦 Bundled sample extensions (`extensions/`)
- **Ferris Dark Reader** — CSS+JS injection, `chrome.storage`
- **Ferris AdBlock** — CSS-only cosmetic blocking
- **Page Analyzer** — JS + popup + `chrome.storage`/`chrome.tabs`

Zip them with `scripts/package-extensions.sh` and import the zips in the app.

---

## 🏗️ Build

**Requirements:** JDK 17, Android SDK (Platform 35, Build-Tools 35), NDK r27+, Rust 1.80+, `cargo-ndk`.

```bash
# 1) Rust core only (host tests — no Android SDK needed)
cargo test --manifest-path rust/Cargo.toml
#    # Use a tmpfs target dir on slow filesystems for fast linking:
#    CARGO_TARGET_DIR=/tmp/ferris-target cargo test --manifest-path rust/Cargo.toml

# 2) Rust core for Android (arm64-v8a, armeabi-v7a, x86_64)
./scripts/build-rust.sh
#    -> android/app/src/main/jniLibs/<abi>/libferris_core.so

# 3) Full APK
./scripts/build-apk.sh
#    -> android/app/build/outputs/apk/debug/app-debug.apk

# 4) Install
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
```

**CI:** `.github/workflows/android.yml` runs `cargo test` + builds a debug APK artifact
(`Ferris-Browser-debug-apk`) on every push — no local SDK needed to get an installable APK.

**Workspace budget:** the Rust core has only 3 dependencies (`jni`, `serde`, `serde_json`) —
no `url`/`icu` chain — so `cargo test` and the `.so` stay small (fits the 800 MB workspace).

---

## 📁 Layout

```
ferris-browser/
├── Cargo.toml                  # workspace
├── rust/                       # Rust core (cdylib ferris_core)
│   ├── Cargo.toml
│   └── src/
│       ├── lib.rs              # JNI exports (com.ferris.browser.rust.FerrisNative)
│       ├── url_engine.rs  blocker.rs  security.rs
│       ├── extension.rs        # MV3 manifest + match patterns
│       ├── tab_manager.rs history.rs settings.rs palette.rs
├── android/                    # Kotlin + Compose app
│   ├── build.gradle.kts  settings.gradle.kts
│   └── app/src/main/
│       ├── AndroidManifest.xml
│       └── java/com/ferris/browser/
│           ├── MainActivity.kt          # browser chrome + WebView clients
│           ├── FerrisApplication.kt     # DI container
│           ├── rust/FerrisNative.kt     # JNI facade
│           ├── engine/                  # WebViewPool, ExtensionEngine, ChromeBridge,
│           │                            # DownloadHandler, ReaderMode
│           ├── data/                    # Room DB + DataStore settings
│           └── ui/theme/Theme.kt        # Material You theme
├── extensions/                 # 4 sample MV3 extensions (one uses a service worker)
├── tools/test-shims.mjs        # Node protocol tests for the chrome.* shims
├── scripts/                    # build-rust.sh, build-apk.sh, package-extensions.sh
└── .github/workflows/android.yml
```

## 🔌 How MV3 injection works (detail)

```
Page commit (WebViewClient.onPageFinished)
  → ExtensionEngine.manifestsJson(enabled extensions)   // [{id, manifest}, …]
  → FerrisNative.nativeInjectionsForUrl(manifests, url) // Rust: match_pattern per content_script
  → [{extension_id, js_files, css_files, run_at, all_frames}]
  → for each: read files from filesDir/extensions/<id>/, inject CSS via <style>,
    JS via evaluateJavascript (wrapped with __ferrisExtId), after CHROME_POLYFILL
```

Match patterns follow Chrome's spec: `*` scheme/host wildcards, `*.example.com` matches the
apex + subdomains, `<all_urls>` = http/https, path globs, `exclude_matches`.

## 🗺️ Roadmap
- [ ] Full `background.service_worker` runtime (hidden WebView worker)
- [ ] `declarativeNetRequest` rule lists (compile EasyList in Rust, like Orbit's adblock-rust)
- [ ] Sync (Bookmarks/History via account), tab groups, session restore
- [ ] Per-site settings (JS/UA/blocker per host), translate, screenshot/share tab
- [ ] F-Droid metadata + signed release APKs

## 🙏 Credits
Rust+WebView browser architecture inspired by Veyra-Browser, Orbit (Brave adblock-rust),
ducklingWeb and Webview-Rust; MV3 semantics per [Chrome Extensions docs](https://developer.chrome.com/docs/extensions/mv3/).
Renderer: Chromium System WebView (Android). License: MIT.
