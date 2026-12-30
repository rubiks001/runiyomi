# Runiyomi

A free, open-source manga reader for Android, built on [Mihon](https://github.com/mihonapp/mihon)
and Tachiyomi. It keeps what they do and adds more control over local files, more library
layouts and automatic updates that work from the start. It is not run by the Mihon team.

- `android/`: the Android app. `android/UPSTREAM.md` says which Mihon version it is built on and what changed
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

## License

Apache License 2.0
