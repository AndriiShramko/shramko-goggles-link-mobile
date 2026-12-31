# Shramko Goggles Link for Android — the app shell

This is the Android app shell from issue #7 (stage M2 of the route in
[`docs/plan.md`](../docs/plan.md)). It is the frame the later phone tasks fill:
it shows the shared UI from [`ui/`](../ui) in a full-screen WebView, names the
goggles on the USB cable and records a 10-second test of the phone's own screen.
It sends **nothing** to the goggles.

> **Prototype: does not stream yet.** The banner lives in `ui/` and stays until
> the app really streams (tasks #9, #10, #11).

## What it does

- Serves the shared `ui/` folder from the app's assets through
  `androidx.webkit.WebViewAssetLoader`, on the reserved
  `appassets.androidplatform.net` domain, so the page's `fetch()` of the i18n and
  `ecosystem.json` files works exactly as it does in a browser.
- Opens external links (the ones a person presses) in the phone's browser through
  an `ACTION_VIEW` intent — they never open inside the app.
- Has **no** `INTERNET` permission: the UI is offline from the assets, and the
  browser handles the outside links.
- Reads Android's list of USB devices and shows which DJI goggles are plugged in,
  by the name they give themselves, with the serial masked (#10). It asks for
  Android's USB permission but opens nothing. Goggles 3 call themselves
  `Goggles3-...`; Integra can show up as `e3t-...` and Goggles 2 as
  `DJI Goggles 2-...`, and the app does not pick those yet.
- Records a 10-second H.264 test of the phone's screen, after Android's own consent
  dialog, into the app's folder on the phone (#9). The app does not send the file
  anywhere, and the app is left out of Android's cloud backup.

## What it does not do (yet)

- No `openDevice`, no `claimInterface`, no USB transfers (#11, #12).
- No stream: the test recording is a file for `tools/check_h264.py`, not a picture in
  the goggles.
- No signing keys, no binaries from other projects, nothing written to the
  goggles.

The `ui/` folder is the single source of truth for the interface: it is copied
into the build output at build time (the `copyUiAssets` Gradle task in
`app/build.gradle.kts`) and is **not** duplicated in git.

## Building it locally

There is no Gradle wrapper jar committed (issue #7 forbids committed binaries),
so the build uses a matching Gradle you provide. The versions are pinned in
`build.gradle.kts`: Android Gradle Plugin **8.5.2**, Kotlin **1.9.24**, which
need Gradle **8.7+** and JDK **17**.

1. Point the build at your Android SDK (API 34) — either set `ANDROID_HOME`, or
   create `android/local.properties` (git-ignored) with:

   ```
   sdk.dir=/path/to/your/android-sdk
   ```

2. From this `android/` folder, run (with Gradle 8.7+ on your path, or via its
   full path):

   ```
   gradle :app:assembleDebug
   ```

   The debug APK lands in `app/build/outputs/apk/debug/app-debug.apk`.

## Installing it on a phone

With [ADB](https://developer.android.com/tools/adb) and USB debugging on:

```
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Then open **Shramko Goggles Link for Android** from the launcher. You should see
the six screens of the prototype (Connect, Stream, Projects, Build, Help, About)
with the "Prototype: does not stream yet" banner.

## The CI workflow (deferred)

Issue #7 also asks for `.github/workflows/android.yml` that builds the debug APK
in CI. That file is **not** in this PR on purpose: this repository's pull-request
rule keeps `.github/` changes in a separate PR, and pushing a workflow file needs
the GitHub `workflow` token scope, which the contributor token does not have yet
(one `gh auth refresh -s workflow`). The workflow follows as its own PR; the
shell above is what it would build.