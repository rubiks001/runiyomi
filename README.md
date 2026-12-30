# Runiyomi

A free, open-source manga reader, in early development. It focuses on local files you can
read, edit and delete, and on staying fast with very large libraries.

- `core/`: library database and local source (Kotlin Multiplatform)
- `app/`: the app's screens (Compose Multiplatform), shared by every platform
- `androidApp/`: the Android app
- `website/`: the project website, plain HTML, CSS and JavaScript
- `docs/FEATURES.md`: planned features and platforms

## Run the app and the tests

Requires JDK 21, and the Android SDK (platform 37.1) with its path in `local.properties`.

    ./gradlew :app:run
    ./gradlew :core:jvmTest :app:jvmTest :androidApp:testDebugUnitTest

To install a full-speed test build on a connected Android phone:

    ./gradlew :androidApp:installPreview

## Publish a build on the website

Add `{ "label", "arch", "url" }` to the platform's `files` list in `website/releases.json`.
`arch` is `arm64` or `x8664`, and is only needed when a platform has more than one file.

## Release an Android version

Raise `versionCode` and `versionName` in `androidApp/build.gradle.kts`, then run
`./gradlew :androidApp:assembleRelease`. Signing uses `~/.runiyomi-signing/signing.properties`, which is
never part of this repository. Copy the APK to `website/downloads/` before running `npx wrangler deploy`.

## License

Apache License 2.0
