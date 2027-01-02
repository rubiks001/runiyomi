<h1>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/brand/lockup-dark.svg">
    <img src="docs/brand/lockup-light.svg" alt="Runiyomi" width="330">
  </picture>
</h1>

Runiyomi is a free, open-source manga reader for Android 8 and later. It is
based on [Mihon](https://github.com/mihonapp/mihon), which continues Tachiyomi,
so it feels familiar from the start while adding more control.

> Runiyomi is an early test version. Local manga you delete go to a trash for
> 30 days, then the real files are gone. Try it with a copy first.

## Features

- Read manga stored on your phone or from extensions. No extension store is included: you add the ones you
  want by their link
- Rename or delete local chapters and pages, rearrange pages, and edit manga details
- Join pages that belong together, or read two pages side by side
- Bring back deleted manga, chapters and pages from the trash
- Watch videos next to your manga as episodes, with gestures, subtitles and a small window
- Combine the same manga from several sources into one entry
- Choose from eleven layouts, from one that puts what you are reading first to the classic grid and frosted glass
- Keep every page you save in a gallery sorted by manga, and crop, rotate or share it
- Sort and filter local manga
- Keep the same library on all your phones, if you sign in. Everything works without an account too
- Read Runiyomi Originals, manga that authors publish here themselves, with nothing to install
- Publish your own manga, in the app or on the website, once an admin has confirmed you as an author
- Translate the pages you read, right in their place, with a small add-on that works on the phone or with your own
  AI key
- Get told when a new version is out, and install it from the app

[docs/FEATURES.md](docs/FEATURES.md) lists what each version added and what is planned.

## Download

Get the latest version at [runiyomi.rubiks.website](https://runiyomi.rubiks.website).
Most phones need the 64-bit file.

## What is in this repository

- `android/`: the Android app. [android/UPSTREAM.md](android/UPSTREAM.md) says which Mihon
  version it is built on and what changed
- `website/`: the project website, plain HTML, CSS and JavaScript
- `site/`: the website's texts in 11 languages, the script that writes its pages from them, and the small server behind
  it, which also keeps the libraries of people who sign in, and has the pages for authors and admins
- `docs/`: feature list, plans and the logo files (`docs/brand/`)
- `core/`, `app/`, `androidApp/`: the earlier 0.1.0 app, kept as a base for computers and iPhone

## Build the Android app

Requires JDK 21 and Android SDK platform 37.2, with the SDK's path in `android/local.properties`.

    cd android
    ./gradlew testDebugUnitTest
    ./gradlew :app:assembleRelease

Raise `versionCode` and `versionName` in `android/app/build.gradle.kts` for each release. Signing uses
`~/.runiyomi-signing/signing.properties`, which is never part of this repository.

## Publish a version on the website

Copy the APKs to `website/downloads/` and write the version, its notes and its files in `website/updates.json`. Add the translated notes and the version to the files in `site/words/`, run `python3 site/build.py`, then `npx wrangler deploy`.

To correct a translation, edit its file in `site/words/` and run the build again.

## Change the server

`node --test site/test/*.test.js` runs its tests, also those that try to overload it. To try the app with a server on your
own computer, start it as [site/test/local.js](site/test/local.js) says: Google and the mail service are pretended there.
Debug builds use the address in the file `account-server.txt` in the app's own folder, if there is one.

## Credits and license

Runiyomi is built on the work of the Mihon and Tachiyomi contributors. It is a
separate project and is not affiliated with either of them.

The code is free to use, change and pass on, also in apps that cost money, under the Apache License 2.0, see
[LICENSE](LICENSE). One condition of it: keep the credit in [NOTICE](NOTICE), which names Rubiks and links
[rubiks.website](https://rubiks.website) and [runiyomi.rubiks.website](https://runiyomi.rubiks.website). For example:

> Based on [Runiyomi](https://runiyomi.rubiks.website) by [Rubiks](https://rubiks.website)

## Logo and fonts

The Runiyomi name and logo stand for this project. If you publish your own version of the app, give it another
name and icon. The fonts Archivo, JetBrains Mono, Dela Gothic One and Zen Maru Gothic are under the
[SIL Open Font License](docs/brand/FONTS-LICENSE.txt).

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="website/brand/rubiks-light.png">
    <img src="website/brand/rubiks.png" alt="" width="56">
  </picture><br>
  <code>MADE BY RUBIKS</code>
</p>
