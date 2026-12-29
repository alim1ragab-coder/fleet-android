# webapp — the published web app in an APK

A thin Android shell around the real web build of
[fleet-tagaddod.ai.studio](https://fleet-tagaddod.ai.studio). It is a second Gradle
module next to the native app (`:app`), with its own application id so both install
side by side. It shares the native app's upload key and its versionCode scheme.

## How the files get in

`web-assets.txt` pins every file of the published build: `<url> <path inside assets/web>`.
The `downloadWebAssets` Gradle task fetches them from the live site into
`build/webassets/web`, and that directory is an assets source set, so the files land in
the APK at `assets/web/...`. The APK therefore carries the running site exactly as
published, and the app needs no network to start.

Three files the page loads from other servers are fetched into the APK too, so the
design and the Excel export do not need a connection:

| requested from | served from |
| --- | --- |
| `fonts.googleapis.com/css2` | `hosted/fonts.css` |
| `fonts.gstatic.com/s/...` | `hosted/gstatic/` |
| `cdn.jsdelivr.net/.../xlsx.bundle.js` | `hosted/xlsx.bundle.js` |

Note: an asset folder whose name starts with `_` is dropped by aapt2, which is why the
folder is `hosted` and not `_hosted`.

To ship a newer site build, refresh `web-assets.txt` from the new published bundle
(42 entries; the entry points are `index.html`, `assets/index-*.js`, `assets/index-*.css`).

## How it runs

`MainActivity` loads `https://fleet-tagaddod.ai.studio/index.html` and a
`WebViewAssetLoader` answers every request for that host from `assets/web`.
The origin is the site's own, so the session, the drafts, the offline queue and the
bascule ledger stay on the same origin and are never orphaned.

`/sw.js` is refused on purpose: a service worker inside the WebView would take over
the network for the origin and its fetches do not pass through the asset loader, so
the app would stop loading from the APK.

The rest is the phone plumbing the page expects: the file chooser for proof photos
(gallery or camera), geolocation, the microphone for the dictation button, external
links opening in the browser, and the share buttons' `blob:` downloads being saved
and handed to the share sheet.

## Told apart on the phone

Package `com.tagaddod.fleet.web`, label "مشغلي الحركة (ويب)", and the site's own logo
as the launcher icon, next to the native app's "مشغلي الحركة" with the map-pin icon.
