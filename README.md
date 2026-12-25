# Open browser

**[Product website and Android preview downloads](https://goodbyte-studio.github.io/Open-Browser/)** · [Verified 1.0 preview release](https://github.com/goodbyte-studio/Open-Browser/releases/tag/v1.0-preview.1)

The current preview is debug-signed and installs alongside the original application. Physical-device interaction testing is still pending. A disposable Android 30 emulator ran the local synthetic fixture: initial navigation, 900px content layout, wide viewport, local storage and a link to a second page passed. The subsequent Back action timed out waiting for the first page; its cause remains unresolved. Bookmark/tab/private-history and cookie-isolation runtime checks were not reached. See [native test evidence](https://github.com/goodbyte-studio/Open-Browser/actions/runs/51698524072).

A simple, lightweight, and reliable Android desktop-browser simulator built with Kotlin, Jetpack Compose, Material 3, Room, DataStore, and Android System WebView (`androidx.webkit`).

Open browser provides a familiar, clean interface inspired by modern mobile browsers so users can browse websites with desktop layouts by default, keep login sessions persistent where websites permit, and manage bookmarks and tabs effortlessly—with no affiliation to Google Chrome or third-party branding.

## Key Capabilities

- **Adaptive toolbar, omnibox & live suggestions**
  - On compact phones, the address/search bar, tab count and menu are on the first row. Back, Forward, Home, Refresh/Stop, Bookmark and the workspace-view switch appear on a second row; editing the address temporarily simplifies the toolbar.
  - Expanded screens place navigation and workspace controls inline as space permits.
  - **Live omnibox suggestions** rank direct URLs, default search queries, matching bookmarks (prioritized ahead of history), and recent history with deduplication and a quick-fill arrow on each row.
- **Familiar Three-Dot Menu**
  - Compact top quick-action icon row: **Back**, **Forward**, **Bookmark star**, **Share**, and **About**.
  - Menu items: **New tab**, **New Incognito tab**, **Bookmarks**, **History**, **Downloads**, **Desktop site** (checkbox toggle), **Find in page**, **Settings**, and **Clear browsing data**.
  - **Extensions** remains hidden from the main menu while keeping its database table and stored records intact.
- **Incognito Private Browsing Tabs**
  - Distinct violet-slate toolbar, omnibox badge, and privacy Start Page, separated from Regular tabs inside the Tab Switcher via a segmented toggle.
  - Strictly excluded from Room tab persistence, browsing history, Top Sites, stored sites, bookmark visit counts, and recently closed tabs.
  - Uses `androidx.webkit` `MULTI_PROFILE` (`ProfileStore` / `WebViewCompat.setProfile`) when supported by the device's System WebView, clearing the Incognito profile's cookies and storage when the last Incognito tab closes without disturbing regular login sessions.
- **Clean Start Page (New Tab)**
  - Centered pill search bar dynamically displaying the active search engine (**DuckDuckGo**, **Google**, **Bing**, or **Brave**), tappable **Desktop/Mobile mode** chip, and a **4-column circular shortcut grid** combining **pinned bookmarks** and **top visited sites** (deduplicated by domain, up to 8 items, zero news feeds or ads).
- **Pull-to-Refresh**
  - Lightweight top-of-page touch detector (`WebViewPullToRefreshLayout`) with pinch-zoom protection and a Material 3 circular indicator that reloads the active page on release (toggleable in Settings).
- **Multi-Tab Switcher with Live In-Memory Previews**
  - Responsive grid (2 columns on phones, 3–4 on tablets) with Regular/Incognito segmented switching, displaying each tab's favicon, title, close button, loading bar, and a lightweight **in-memory `RGB_565` thumbnail preview** stored in a bounded 4 MiB `TabThumbnailCache` (never written to disk; cleared on tab close, clear browsing data, or memory pressure).
  - Supports swipe-to-close, long-press actions (Duplicate, Reload, Copy URL, Close), Reopen closed tab, Close all tabs / Close all Incognito tabs with confirmation, and `+ New tab`.
- **Desktop Mode Default & Per-Site Switching**
  - Defaults to a wide desktop viewport for compatible sites. It is still Android System WebView, and sites may apply their own device and organizational policies.
  - Global default changes sync and reload active non-overridden tabs automatically; per-host overrides persist in DataStore.
- **Persistent Login Sessions**
  - Cookies, DOM storage, `localStorage`, and `IndexedDB` persist in app-private WebView storage (`android:allowBackup="false"`) across restarts when **Keep login sessions enabled** is ON (default).
  - Clearing cookies awaits asynchronous removal and flush completion before confirming.
- **Grouped Settings (Browsing & Display / Privacy & Data)**
  - **Browsing & Display**: Default browsing mode (Desktop default / Mobile), Search engine (DuckDuckGo, Google, Bing, Brave), **Appearance** (System default, Light, Dark), **Page text size** (90%, 100%, 110%, 125%, 150% with live preview), and **Pull to refresh** toggle.
  - **Privacy & Data**: Keep login sessions enabled, Clear cookies and website data (preserves bookmarks), Clear browsing data (cache, history, form data, cookies, website storage + optional override reset), and About Open browser.

## Data & Stability Highlights

- **Zero Schema Changes**: Room remains at **version 3** (`open_browser_local.db`, non-destructive migrations `MIGRATION_1_2` and `MIGRATION_2_3`). Existing bookmarks, folders, pinned shortcuts, tabs, history, downloads, and userscripts are preserved. New display/gesture settings are stored in existing DataStore preferences.
- **Bug Fixes & Polish**: Fixed Find-in-Page divider overlap and soft-keyboard focus, correlated `HistoryDao.observeTopSites` metadata (`url`, `title`, and favicon fallback) to the latest visit row per domain, added destroyed-state guards across WebView callbacks (`restoreScrollY`, `onReceivedError`, `onReceivedSslError`, find-in-page, scroll/navigation getters), cleared stale scroll targets on navigation, fixed cached-reload error recovery, synced **Appearance** theme across all screens, and harmonized `16.dp` card geometry and navigation-bar insets across Bookmarks, History, Downloads, and Error Page.

- **Visual Design, Typography & Motion**
  - Warm paper and pine Material 3 palette (Light `#24634D` on `#F9F8F2`, Dark `#A2D9BC` on `#111B16`, Incognito violet `#D4C6FF` on `#1D1B27`), keeping Room v3 and DataStore untouched.
  - Locally bundled **Plus Jakarta Sans** (display, headings, wordmark, top bar titles) paired with **Roboto** (body, omnibox, tabs, suggestions, controls) and **JetBrains Mono** (technical version strings, coordinates, IPs, pings, and page/match counters).
  - Soft pill and tonal card hierarchy (`28.dp` pill omnibox/search bars/FAB, `24.dp` dialogs/menus/sheets, `20.dp` tab cards & Settings groups, `18.dp` borderless library rows) and centralized spring-based transitions (`OpenBrowserMotion`) across Tab Switcher, sub-screens, omnibox expansion, Find-in-Page, pull-to-refresh, bookmark bounce, and swipe snap-back.

- **Offline Document Viewer (PDF & DOCX)**
  - Accessible via **Three-dot menu → Open document** (zero-permission `ActivityResultContracts.OpenDocument`) or by tapping **Open** on completed PDF/DOCX/DOC downloads.
  - Native **`PdfRenderer`** rendering on `Dispatchers.IO` with pinch-to-zoom, pan, floating `1 / N` pill controls, Share, Open externally, and safe descriptor cleanup.
  - Offline **`.docx` reader** (`ZipInputStream` + `XmlPullParser` with 8 MB XML inflation safety cap) supporting headings, bold text runs, bullets, and basic tables.
  - Legacy binary **`.doc`** files display a clear external-app hand-off card.

- **Verified 15-Location Proxy / VPN Switcher (Strict SOCKS5/HTTPS, No Manual Entry)**
  - Fetches live community nodes over HTTPS from **ProxyScrape v4** (`Proxy.NO_PROXY`), strictly rejects plain `HTTP` and `SOCKS4` entries, and verifies candidates end-to-end with a real strict-TLS HTTPS handshake + exit-IP probe (`api.ipify.org`, fallback `api64.ipify.org`) before showing up to **15 unique verified countries**.
  - Re-verifies the selected node live before activating Chromium `androidx.webkit.ProxyController` (`localhost` bypassed), only displays **Connected** alongside the **verified exit IP** once the probe passes, and resets to **Direct connection** on cold start. Zero fake hardcoded servers and zero manual server-entry UI. Includes an amber public-relay security notice, active country-code badge in the toolbar, Disconnect button, and links to trusted open-source VPN apps (**Proton VPN**, **Riseup VPN**, **Orbot**).

- **Mock Location (In-Browser Geolocation Override + Map & Pin-Code Picker)**
  - Choose coordinates by **typing a location/address or area pin code** (zero-key **OpenStreetMap Nominatim** search with Android `Geocoder` fallback), **selecting on an interactive OpenStreetMap map** (pure Compose slippy-tile canvas with pan, pinch-zoom, `+`/`−` controls, inline jump search, bounded LRU tile cache, and offline grid fallback), **capturing your current foreground location** (concurrent `FUSED`/`NETWORK`/`GPS` 5s race with `PASSIVE` last-known fallback), or **entering manual lat/lng**.
  - Save, edit, or delete named presets in DataStore (`org.json`, zero Room migration). An inline **Turn ON now** banner appears whenever a preset is selected while the master toggle is OFF.
  - Master toggle injects a hardened document-start JavaScript override patching **`Geolocation.prototype`**, `navigator.geolocation` (with `toJSON()` and live `watchPosition` updates), and **`navigator.permissions.query`** (`state: 'granted'` for geolocation while enabled, cleanly restored when disabled) across all open tabs. Answers `onGeolocationPermissionsShowPrompt` explicitly in both ON and OFF states so prompts never hang.

## Architecture Overview

- **`engine/`**: `BrowserEngine` / `AndroidWebViewEngine` (with optional `MULTI_PROFILE` Incognito isolation, `setTextZoom`, `canScrollUp`, document-start geolocation override & explicit prompt handling), `DesktopIdentityProvider`, `WebStorageSessionManager`, `BrowserDownloadManager`, `documents/` (`DocxParser`, `DocumentUriHelper`), `proxy/` (`ProxyRelayService`, `WebViewProxyManager`), `geolocation/` (`GeolocationOverrideProvider`, `DeviceLocationCapture`, `LocationGeocodingService`), and scoped userscript contracts.
- **`data/`**: Room v3 database (`OpenBrowserDatabase`), DataStore site/display/location/proxy preferences (`SitePreferencesRepository`), and repositories for bookmarks, tabs, history (incl. correlated `observeTopSites`), downloads, and userscripts.
- **`ui/`**: Adaptive Material 3 Compose UI across `browser/` (incl. `OmniboxSuggestionEngine`, `WebViewPullToRefreshLayout`, `TabThumbnailCache`, `TabEnginePool`, `IncognitoStartPage`), `documents/`, `proxy/`, `location/` (incl. `OsmMapPickerDialog`), `tabs/`, `bookmarks/`, `history/`, `downloads/`, `settings/`, and preserved `extensions/`.

## Known Limitations

- **Not a Genuine Windows Browser**: Open browser runs on **Android System WebView**. Some websites may detect Android/WebView (e.g., WebGL strings, TLS fingerprints) or enforce organizational/MDM policies that block embedded WebViews.
- **Public Proxy Relays**: Free community proxies are volunteer endpoints—they can be slow, go offline frequently, and observe destination hostnames (though HTTPS still encrypts page contents). They are **not** a replacement for an audited private VPN for banking or sensitive logins.
- **In-Browser Location Override Scope**: Overrides JavaScript `navigator.geolocation` inside Open browser only. It does **not** alter system-wide Android GPS, network IP location, Wi-Fi detection, or bypass employer attendance/MDM policies.
- **Incognito Cookie Isolation**: Full cookie/storage separation from regular tabs requires a System WebView supporting `MULTI_PROFILE`. On older builds without `MULTI_PROFILE`, history/tabs remain strictly in memory while the Incognito Start Page clearly notes the WebView limitation.
- **Session Expiration**: Websites control session lifetimes and may independently expire logins or require re-authentication.
- **WebView Runtime Version**: Reports the device's installed System WebView version (updated via Play Store on real devices).
- **Extensions**: Full Chrome Web Store extensions are not supported on Android System WebView.
- **Security Checks**: Untrusted SSL certificates are strictly blocked rather than bypassed.
- **In-Memory Tab Previews**: Live tab thumbnails are intentionally ephemeral in RAM and reset after process termination or low-memory trims until a tab is visited again.

## Verification

Automated checks run and passing in this workspace:
- Android preview APK compilation and signature verification in GitHub Actions; separate Android instrumentation APK also compiled.
- Local JVM & Robolectric test suite (`./gradlew :app:testDebugUnitTest`): URL resolution for all 4 search engines, desktop identity profile generation, error-page and Incognito visit exclusion, `OmniboxSuggestionEngine` ranking/deduplication/empty-query order, Start Page shortcut deduplication, correlated `HistoryDao.observeTopSites` aggregation and favicon fallback, `DataStoreSitePreferencesRepository` defaults/persistence/zoom snapping/location presets/proxy metadata, `DocxParser` headings/bold/bullets/tables & zip-bomb cap, `DocumentViewerRequest` MIME/extension detection, strict `SOCKS5`/`HTTPS`-only `ProxyRelayService` parsing, exit-IP JSON validation & 15-country deduplication, `LocationGeocodingService` Nominatim parsing, `WebMercatorMath` round-trip accuracy, `LocationPreset` validation & hardened `GeolocationOverrideProvider` JS generation, `TabThumbnailCache` LRU eviction/clearing, Room migrations `1→2` and `2→3`, tab persistence, history deduplication, download validation, and userscript origin validation.

All 58 JVM/Robolectric tests passed and both the debug and instrumentation APKs compiled in this review. Full native runtime acceptance is not complete: the local navigation attempt above passed its early assertions but timed out on Back. Remaining manual/device checks:
- Live ProxyScrape v4 `SOCKS5`/`HTTPS` relay availability, end-to-end HTTPS + exit-IP verification, and `ProxyController` WebView routing/disconnect behavior on the target network.
- OpenStreetMap tile loading, Nominatim/Geocoder pin-code & place lookups, foreground multi-provider location capture accuracy, and live JavaScript geolocation override on HTTPS test websites inside Open browser.
- PDF pinch-zoom/pan/page navigation via `PdfRenderer`, offline DOCX rendering on real files, and legacy `.doc` external app hand-off.
- Normal restart, force-stop, and device reboot login session persistence on live websites.
- Incognito `MULTI_PROFILE` cookie/session isolation and teardown on the target device's System WebView.
- Pull-to-refresh gesture feel, pinch-zoom interaction, and live page text zoom rendering.
- Desktop layout rendering, redirects, login flows, Find-in-Page keyboard ergonomics, omnibox suggestions/Copy/Share, and swipe-to-dismiss tab gestures.
- End-to-end verification of Clear cookies/website data vs. Clear browsing data.
