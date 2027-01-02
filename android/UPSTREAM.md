# Where this code comes from

The Android app is built on [Mihon](https://github.com/mihonapp/mihon) v0.21.3,
commit `feadad5e1e2bf638be6e2ca317d11657b09d4596`, which continues Tachiyomi.
Mihon and Tachiyomi are licensed under Apache 2.0 (see `LICENSE`). Runiyomi is
independent and is not affiliated with the Mihon team.

## What was changed for the fork

- Name, app ID (`website.rubiks.runiyomi`), icon and splash.
- Mihon's donation prompts, support screen and social links are removed.
- Tracker requests identify the app as Runiyomi.
- Mihon's updater and analytics stay off. They are only enabled by the
  `-Pdist=...`, `-Penable-updater` or `-Pinclude-telemetry` build flags. Do not use them.
- Continuous top-to-bottom reading ("Long strip") is the default.

## What was added

New code lives in `runiyomi` packages where it can, to keep merging newer Mihon versions simple.

- Library: staggered grid, detailed list, all categories on one page.
- Local source: several folders (`LocalMangaUrl` explains how their manga are told apart), images
  without a chapter folder, deleting and renaming real files, editing details.
- Updates: on by default every 12 hours, also when the app opens, and no longer skipping manga
  that are unread or not started.
- Saved pages (`runiyomi.saved`): a gallery of what `ImageSaver` saved. From Android 10 it goes
  through the media library, where images from before a reinstall need the user's permission; before
  that they are plain files. Saving in one folder per manga is on by default.
- Saving a page on Android 8 and 9 asks for the storage permission first, as it always failed without it.
- Storage location (`AppFolder`): the app makes Documents/Runiyomi itself during the setup, by its plain path and without a
 permission. Android 11 and newer hide files in it that others put there, or that are from before a reinstall, until the
 folder is opened in the picker once (`FolderAccess.kt`). Up to Android 10 the storage permission is asked for instead.
- Extension updates always need the user's OK: `PackageInstallerInstaller` asks for it and the permission to update without it is
 gone from the manifest. Keep it that way when merging (`InstallsAskTest`).
- Translation (`runiyomi.translate`): the work is done by a separate app without an icon, Transight for Runiyomi, which only
  answers apps with Runiyomi's key. The page holders hand their picture to `ReaderViewModel.translation`, which shows the page
  first and then the translated one. `ExtensionInstaller` exists once (`@SingleIn`), or the answer of an install gets lost.
- Extension stores: any form of a repo's link is accepted (`ExtensionStoreLinks`), and a store that
  moved to the newer index is followed if the same key signs it.
- Local source: folders are listed through `LocalFile` with one request instead of several per file, results come
  in pages, and `LocalFolderIndex` remembers covers and chapters without a ComicInfo.xml by their folder's date.
- Videos are pages (`runiyomi.video`, `ReaderPage.video`) shown by `VideoPageView` inside `ReaderPageImageView`, played
  with media3. A video in a manga's own folder is a chapter of its own unless there are images next to it.
- Player (`runiyomi.player`): chapters that only have videos open in `PlayerActivity` instead of the reader, see
  `chapterIntent`. A folder of videos is one chapter; `Episodes` lists what's in it, and the reader hands it over once it
  has seen its files (`ReaderViewModel.isToWatch`). For a video that is a chapter itself `lastPageRead` holds seconds. For
  a folder it's the number of the video, and `EpisodePositions` keeps the seconds in the app's `episode-positions.json`.
- Changing chapter files (`runiyomi.local.ChapterEditor`): converts and merges chapters and takes pages out of archives.
  New files are written under a hidden name, read back and compared, and only then replace the old one (`FileSwap`), which
  `LocalSource` finishes or takes back if the app was stopped halfway. `ChapterOrders` keeps the user's order of chapters.
- Sorting and filtering local manga (`OrderBy`, `LocalFilters`): `LocalContents` adds up sizes and remembers them,
  `LocalAddedDates` keeps when a manga was first seen, as Android has no date for that. Title stays the default.
- Chapters sorted by size: `Manga.CHAPTER_SORTING_SIZE` uses a bit that Mihon doesn't, so its sorting mask is wider here.
  It only orders the list; `getChapterSort` treats it like the source's order, so reading goes on with the next chapter.
- Page order (`runiyomi.pages`): `PageArranger` sorts the pages when a chapter loads. Orders set by hand are kept in the
  app's `page-orders.json`; files are never renamed.
- Two pages side by side: `PagerViewerAdapter` puts pages in a `PagePair`, which is one item of the pager. Whether a page
  is too wide for that is only known once it's loaded, so `PagerViewer.onWidePagesFound` pairs them again.
- Joined pages (`PageJoin`): `ChapterLoader` turns them into one `ReaderPage` whose image `PageJoiner` puts together when
  it's shown. Kept in the app's `page-joins.json`.
- File names in archives that aren't UTF-8 are read as Shift JIS, or with a letter for every byte (`decodeEntryName` in
  `core/archive`). Mihon's put the same sign for all of them, so different pages could have the same name.
- `ChapterSanitizer` leaves a chapter that's called like its manga its name.
- `ArchiveInputStream` (`core/archive`) reads no more than it was asked for. Mihon's fills the whole array, which
  crashes Android's own image decoder.
- Trash (`runiyomi.trash`): deleted local files are moved with one request to a hidden `.runiyomi-trash` folder in the
  same manga folder (`TrashBox`), next to an `info.json` with what the library knew about them. Saved pictures are copied
  to the app's `noBackupFilesDir` instead, as Android decides where those are.
- Notifications tapped while Android restores the closed app are kept until the screens are there (`MainActivity`).

- Brand (`runiyomi.brand` in `presentation-core`, `runiyomi.theme` in the app): `AppTheme.DEFAULT` is now Runiyomi's own
  theme and the default on every phone, also where Mihon starts with the wallpaper's colours. Mihon's default is
  `AppTheme.TACHIYOMI`. `RuniyomiColorScheme` and `colors_runiyomi.xml` hold the same colours. `LoadingScreen` and
  `EmptyScreen` show the cube. `ThemeBox` in the library switches light and dark; Android starts the activity again for
  that, so `InkTransition` lays a picture of the old screen on top and lets the ink take it away.
- Combined manga (`runiyomi.combine` in `domain`): every source's manga stays a library entry of its own, and the app's
  `combined-manga.json` holds which ones are shown as one. `CombinedEntries` puts their chapters together for the library,
  the manga screen, the reader and `GetNextChapters`. A chapter keeps the `mangaId` of its own manga, so anything about
  files, downloads or the source must use `MangaEntry.ownerOf`. In backups it's field 7300 of `Backup`.
- Video series in the library's filters: `LocalSource.hasEpisodes`. `LocalContents` remembers it in the app's
  `local-contents-2.jsonl`.
- Layouts (`runiyomi.layout`): `AppLayout` comes with the theme as `LocalAppLayout`, together with its corner shapes.
  `CLASSIC` runs Mihon's own code everywhere, so check that one first after merging. The others branch off in
  `LibrarySections` (cells, shelf and deck), `LibraryToolbar`, `HomeScreen` (bar at the bottom), `MangaInfoBox`,
  `sharedChapterItems` and `UpdatesScreen`. Glass draws its bar over the screens: `HomeScreen` records them for the blur
  and `Scaffold` adds the bar's height through `LocalBarOverContent`. The A–Z bar is set up in `LibrarySections`. Tablets keep Mihon's rail and two-pane manga page in every layout.
- Local videos and folders: `LocalMangaUrl.LOOSE_FILES` stands for what lies directly in a folder. That folder is the
  user's own, so it's never deleted, renamed or written to, and `LocalSourceFileSystem.getOwnDirectory` is where covers and
  details for it go. `PhoneVideos` finds folders through MediaStore. They aren't in `getRoots()`, as files there can only be
  read. `LocalReader` reads what changed when the app opens and remembers it in `local-read.jsonl`.
- Cube animations (`runiyomi.brand` in `presentation-core`): a `CubeScene` is a function from the time to a `CubePose`.
  `MainActivity` puts `OpeningAnimation` over the app, which starts with the same picture as Android's splash screen.
  That one hops too (`ic_runiyomi_splash_moving`), and `hop()` goes on from the same moment.
- Small animations (`runiyomi.moment.CubeMoments`): `show` puts a card with a cube scene over the app or the reader, whichever
  is open, and `showOrToast` uses Android's own message when they are turned off or the app isn't visible.
- Texts: Runiyomi's own come after the `<!-- Runiyomi -->` line of each `strings.xml` and `plurals.xml`, in English and in
  `ar de es fr in ja ko pt ru zh-rCN`. A new English text needs all ten. Keep these parts when merging Mihon's translations.
- History and Browse per layout (`LayoutHistory.kt`, `LayoutBrowse.kt`): Classic goes through Mihon's own rows, every
  other layout through these.
- Reading log (`runiyomi.stats.ReadingLog`): how long each chapter was read, in `reading/<year>.txt` on the phone. Nothing
  is written in incognito mode, clearing the history clears it, and it's never sent anywhere.
- Counted downloads (`runiyomi.update.CountedDownload`): an update is asked for with a random mark, new for every version,
  so that the website counts it once.
- Accounts (`runiyomi.account`): `mergeLibraries` in `domain` decides what two phones and the saved library become, without
  touching anything, so its tests can go through hundreds of histories. `LibrarySync` is the order of things: load, back
  up, merge, change the phone, save. `PhoneLibraryStore` reads and writes Mihon's database. Chapters read elsewhere that the
  phone doesn't know yet are marked as they come in, by `SyncedFile.missing` in `SyncChaptersWithSource`. The saved form
  has a number (`FORMAT` in `Library.kt`): raise it only for a change that older versions would spoil, as they then stop
  syncing. The links `runiyomi://account/…` bring people back from Google.
- What's new (`runiyomi.update.WhatsNew`): with a new version, change its notes and `VERSION_CODE`. It must not depend on
  `BuildConfig.VERSION_CODE` alone, so that a small fix doesn't show old notes again.

Mihon ties its data migrations to `versionCode`. Runiyomi started at 40, just
above Mihon's 39, 0.3.0 is 41, 0.3.1 is 42, 0.4.0 is 43,
0.5.0 is 44, 0.6.0 is 45, 0.7.0 is 46, 0.8.0 is 47, 0.9.0 is 48, 0.10.0 is 49,
0.11.0 is 50, 0.12.0 is 51, 0.13.0 is 52, 0.14.0 is 53, 0.15.0 is 54, 0.16.0 is 55, 0.17.0 is 56, 0.18.0 is 57, 0.18.1 is 58, 0.19.0 is 60 (59 was never published) and 1.0.0 is 61. When merging a newer Mihon, check
`mihon/core/migration` before choosing the next number.
