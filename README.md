# Runiyomi

Runiyomi is a free, open-source manga reader for Android 8 and later. It is
based on [Mihon](https://github.com/mihonapp/mihon), which continues Tachiyomi,
so it feels familiar from the start while adding more control.

> Runiyomi is an early test version. Local manga you delete go to a trash for
> 30 days, then the real files are gone. Try it with a copy first.

## Features

- Read manga stored on your phone or from extensions
- Rename or delete local chapters and pages, rearrange pages, and edit manga details
- Join pages that belong together, or read two pages side by side
- Bring back deleted manga, chapters and pages from the trash
- Watch videos next to your manga as episodes, with gestures, subtitles and a small window
- Keep every page you save in a gallery sorted by manga, and crop, rotate or share it
- Sort and filter local manga
- Get told when a new version is out, and install it from the app

[docs/FEATURES.md](docs/FEATURES.md) lists what each version added and what is planned.

## Download

Get the latest version at [runiyomi.rubiks.website](https://runiyomi.rubiks.website).
Most phones need the 64-bit file.

## What is in this repository

- `android/`: the Android app. [android/UPSTREAM.md](android/UPSTREAM.md) says which Mihon
  version it is built on and what changed
- `website/`: the project website, plain HTML, CSS and JavaScript
- `docs/`: feature list and plans
- `core/`, `app/`, `androidApp/`: the earlier 0.1.0 app, kept as a base for computers and iPhone

## Build the Android app

Requires JDK 21 and Android SDK platform 37.2, with the SDK's path in `android/local.properties`.

    cd android
    ./gradlew testDebugUnitTest
    ./gradlew :app:assembleRelease

Raise `versionCode` and `versionName` in `android/app/build.gradle.kts` for each release. Signing uses
`~/.runiyomi-signing/signing.properties`, which is never part of this repository.

## Publish a version on the website

Copy the APK to `website/downloads/`, update `website/releases.json`, then run `npx wrangler deploy`.

## Credits and license

Runiyomi is built on the work of the Mihon and Tachiyomi contributors. It is a
separate project and is not affiliated with either of them.

Apache License 2.0, see [LICENSE](LICENSE).
