# Runiyomi feature list

Runiyomi is a free, open-source manga reader. It aims to cover what Tachiyomi, Mihon,
TachiyomiJ2K, TachiyomiSY, Komikku and Suwayomi offer, with two priorities of its own:
local files you fully control, and speed with very large libraries.

Status: `[ ]` planned, `[~]` in progress, `[x]` done and tested.

Since 0.2.0 the Android app is built on Mihon, so everything Mihon 0.21.3 has is included. The marks
below are for the earlier 0.1.0 app. What 0.2.0 adds to Mihon, not yet tested on a real phone:

- Continuous top-to-bottom reading by default
- Staggered grid, detailed list, and all categories on one page
- New chapters are checked twice a day and when the app opens, also for manga with unread chapters
- Any form of an extension repo's link works, including its GitHub page and outdated index links
- Several local folders at once, and images without a chapter folder
- Delete local manga, chapters and pages; rename chapters; edit details

Added in 0.3.0:

- Saved pages: a gallery in More, grouped by manga, with search, sorting, column and size options
- View with zoom and swiping, crop, rotate, rename, share and delete, one image or many at once
- Saved pages and covers go in one folder per manga by default

Added in 0.3.1:

- Local manga open much faster: folders are listed with one request, manga show 60 at a time, and covers
  and chapters without details are remembered until their folder changes

Added in 0.4.0:

- Videos in chapter folders, archives or on their own as episodes, with play, position and sound controls.
  They start without sound; reader settings can change that
- Animated GIF and WebP keep moving when wide pages are split or rotated
- Chapters with many pages and manga made of archives open faster

Added in 0.5.0:

- Local manga ordered by title, date changed, date added or size, in either direction, with a box to always
  use that order. Title stays the default
- Local manga filtered by when they were added, what they contain, cover and folder
- Page order: 1, 2, 3 as before; "More settings" in the reader settings can use date or size, or start with
  the last page. "Rearrange pages" on a local chapter sets an own order by dragging, without touching the files

Added in 0.6.0:

- Trash, under More: deleted local manga, chapters and pages and saved pictures, to restore or delete forever.
  Restoring brings back reading progress, categories and page order. Sorting and filtering by kind
- "Undo" right after deleting
- "More settings" in Data and storage: how long deleted files are kept (30 days unless changed), or no trash at all
- A folder added to the local manga folders shows its manga right away

Added in 0.7.0:

- Two pages side by side when reading left to right or right to left: off, when the phone is sideways, or always.
  Wide pages, videos and moving images stay on their own. A button shifts the pairs by one page, and the first page
  can always be on its own
- Join pages of a local chapter that belong together, one above the other or side by side, from the page menu or
  "Rearrange pages". The files stay as they are and the pages can be separated again

Added in 0.8.0:

- A player for videos: episodes open on the whole screen with previous, next and a list of episodes, and the next one can
  start by itself. The series shows how far each episode was watched. Season folders play one video after the other
- Position bar with preview pictures, speed from 0.25x to 3x, a button to skip the intro, repeat, sleep timer, lock,
  picture size, turning with the video, and a small window over other apps
- Gestures: double tap to skip, swipe up or down for volume and brightness, swipe sideways to move through the video, hold
  for double speed, pinch to fill the screen. Each one can be changed or turned off in the new Player settings
- Subtitles and soundtracks inside a video, and subtitle files with the same name next to it (SRT, VTT, ASS, SSA, TTML)
- Clips between pages have a button that opens them in the player

Added in 0.9.0:

- Pages inside CBZ and ZIP files can be deleted, in the reader or several at once under "Rearrange pages". They go to the
  trash and can be put back
- Convert chapters to CBZ or to a folder with images, from CBR, RAR, 7Z, CB7, TAR, CBT, ZIP and EPUB
- Pages in archives with Japanese file names from older computers are told apart, and the names can be read
- Merge chapters into one. Reading progress, page order and joined pages are kept
- Rearrange chapters by dragging, or by name or date. The files stay as they are
- Every new file is read back before the old one is touched, and old files go to the trash

Added in 0.10.0:

- A look of its own: the cube with る and に, black, white and purple, and the Archivo font. The new Runiyomi theme is
  the default, in light and dark. Tachiyomi's blue is still there under App theme, next to all the others
- A small box next to search switches between day and night, and ink runs down the screen. It can be hidden in Appearance
- The cube turns while something loads. When there is nothing to show its halves don't match, and tapping puts them right

Added in 0.11.0:

- The same manga from several sources as one entry: select them in the library and tap Combine. Each chapter is shown once,
  from the source you put first, and is read if you read any copy of it. Choose which one gives the title and cover, open
  one source on its own, or take them apart again at any time with all progress kept
- Eight layouts to choose from: Spotlight, which new users start with, Classic, as in Tachiyomi and Mihon, Panels, Shelf, Poster, Index, Deck and Glass. They change the
  library, a manga's page, Updates and the bar at the bottom. Tapping, holding, swiping and the reader stay the same. Pick
  one in the first setup or skip it, and switch at any time under Settings, Appearance or in the library's display sheet
- "Keep reading" at the top of the library, and several new chapters of a manga folded into one entry in Updates. Some
  layouts have them, and both can be turned on or off for any layout
- An A–Z bar at the edge of the library jumps to a letter while you slide a finger over it. It shows with ten or more
  titles sorted by name. On in Index and Glass, and it can be turned on or off for any layout
- Combined manga are in backups. Mihon skips that part when it restores one
- A library filter for video series, next to the other filters
- Fixed: local chapters named after a date, such as "1905-11-26", no longer count as chapter 1905.11
- Fixed: a cover you put in a manga's folder is no longer replaced by the first page when the manga comes from a backup
- Covers made from a video skip black frames, and the library of a new install starts at A

Added in 0.15.0:

- Spotlight, a new layout and the one new users start with. What you are reading comes first, on a card in the colours of
  its cover with a soft glow behind it: pale in the light theme, deep in the dark one. Swipe for the next one. Below it are the manga with new chapters, those you haven't
  started, and all your categories. Next to the floating bar is a button with the cover of what you read last, one tap
  away on every tab. Whoever used Runiyomi before keeps their layout
- Sorting by size, with the largest first and the smallest first with a second tap: for the local files, for "Folders", and
  for the chapters or videos of a manga (filter button, Sort). The sizes are then shown too. Reading still goes on with the
  next chapter, and nothing is sorted by size unless you choose it
- Quick filters above the library: On device, New chapters and Completed. They are the same as in the filter sheet, where
  "New chapters" is new, and can be turned off under Display
- A manga's page says how long the rest of it takes, from how long you took for its chapters before, or for those of other
  manga if it's new to you. Can be turned off under Settings, Appearance
- The cube falls asleep when the Internet connection is lost while the app is open, and tells when it's back
- Progress in the notifications, also while the app is minimized: updates with the names of the manga, reading the local
  folders, and converting or merging chapters. Tapping one opens the app, and reading and updates can be cancelled there
- If Android doesn't allow notifications, Runiyomi asks once, when there would have been something to see
- No extension store is included. Users add the ones they want by their link. New users don't see 18+ extensions until they turn them on under Settings, Browse
- When an extension store is removed, its extensions and manga show it: covers lose their colour and come apart in two halves
  like the cube, and the manga page and the extension list say why. Downloaded chapters still open, library updates skip
  these manga, and "Add it back" or adding the store by hand restores everything
- Every layout has its own side bar. Where the library or the local files are sorted by title, it has letters to jump to:
  a drop in Classic, slanted panels in Panels, a bookmark and leaning books in Shelf, a letter across the page in
  Poster, a ruler in Index, a fan of cards in Deck and floating glass in Glass. Everywhere else, and with the letters
  turned off under Settings, Appearance, there is a handle to drag, which also looks different in each of them
- Holding a folder in the local files selects it, like in the library. The selected ones can be added to the library or
  deleted from the phone with everything in them, first to the trash. "Folders" can delete a folder too
- Videos have a picture, their length and how much was watched in the list of episodes, so they can be told apart. It can be
  turned off under Settings, Player
- The three dots in the player show the video's name, size, length, resolution, type, folder and date. The real file can be
  moved to the trash, with undo, or deleted forever there, and the next video plays. For videos Android found on the phone,
  the phone's own trash is used and Android asks first, which needs Android 11
- Updates can be cleared, like History, and it can be undone. The chapters themselves stay as they are
- After about two weeks with a layout, Runiyomi asks once how you like it, with one to five cubes. It can be skipped or turned off, and changed later under Settings, Appearance
- The highest rated layout has a label where a layout is chosen. Nobody's layout changes by itself

Added in 1.0.0:

- Three new layouts, which makes eleven. Nobody's layout changes by itself
  - Bookcase: every category is a shelf with the spines of its books, in the colours of their covers and thicker the longer the
    series is. What you are reading shows its cover, with a button to go on. History is a pile of books
  - Mosaic: tiles of different sizes. The biggest one is what you are reading, next to it is how many new chapters there are, and
    the bar at the bottom is made of tiles too
  - Magazine: what you are reading is the cover story, and the rest is a list of contents with the number of chapters left to read
- Translation in the reader. Translate in the menu at the bottom gets an add-on once, "Transight for Runiyomi", and asks for the
  language. The words are then replaced in their place, and a tap on Translate shows the original again. It works on the phone, or
  with an own key for Claude, ChatGPT, Gemini or DeepSeek
- "Text" in the menu of a page shows its words to read and copy, with the translation
- Translation has its own settings: languages, the way of translating, and whether the button is in the reader
- The form for authors checks the code as soon as it's complete and says what is still missing. Its button always answers
- Runiyomi Originals has its own page on the website, with search, languages and genres. A manga there can be shared and opened in
  the browser
- "Support the developer" is always under More, and on the website. The ways to give are chosen on the admin page
- "Report a problem" under More, without an account: what it's about, what happened, and the error log if someone ticks it. The
  answer, and whether it's fixed, can be seen there. Each phone can send a few a day
- After a crash or a freeze, the app asks the next time it's opened (or right away, on the page after a crash) whether to send the
  log, with a message if someone wants to add one. Everything that would be sent can be read first. It can also always be sent, or
  never. A watchdog writes down what the app was busy with when its screen stops answering for five seconds, and Android's
  own word about the end is added from Android 11 on. Nothing says what was being read, other than names the log itself has
- Questions and answers: a page on the website with a search, in all eleven languages, that More, the settings' search, and
  every help button in the app lead to
- Settings, Messages and questions: messages can be turned off, after a warning, as well as the short questions and the logs
- Messages can look different: six designs, moving or plain. The app shows them in its own style

Added in 0.19.0:

- Runiyomi Originals, a source that's part of the app: manga that authors publish on Runiyomi, with search, languages, genres
  and sorting. Like any other source it can be added to the library, downloaded, pinned or hidden
- It opens in the direction that its author chose, and the reader can change that as always
- "Report this manga" in the menu of such a manga. It needs no account, and nobody sees who sent it
- Authors add manga and chapters in the app: pictures, or a CBZ, ZIP, CBR or 7Z file. Pages are made smaller on the phone. Sending goes
  on while the app is minimized, and after a bad connection it continues where it stopped
- Admins look at new chapters and reports in the app, and can take manga away or give them back
- 18+ manga stays hidden until someone turns it on in the settings and says that they are old enough. There is none until it's allowed
- The setup has a default folder for downloads, backups and local manga, which Runiyomi makes itself: Documents/Runiyomi. Any other
  folder can be chosen instead. After a reinstall the folder from before can be opened again
- "Show files I copied here" under Local manga folders, for files that the user put in that folder. Android hides them until then
- With the normal installer, Android asks before every extension update too, like when an extension is installed. The other
  installers under Settings, Advanced work as before

Changed in 0.18.1:

- No extension store comes with the app any more. Whoever has one keeps it

Added in 0.18.0:

- Continue opens the chapter that was opened last, whatever was skipped before it, or the next one if it was finished. That goes for
  every Continue button, in the library and on a manga's page
- Each category shows what was being read in it: as a row below its name where all categories are on one page, and otherwise at
  the top of its own page. It follows the setting "Show Keep reading in the library"
- The round button next to Spotlight's bar always has the last thing that was opened, also when it's finished or not in the library
- The language of the app is in the main list of settings
- Admins sign in at the bottom of the account's page

Added in 0.17.0:

- Someone new first chooses a language, each written in itself, with the one of the phone ticked. The pop-up changes with the
  choice, and the app goes on following the phone if its own language stays ticked
- Terms, short and in eleven languages, on the website and in the app. Someone new accepts them in the setup, and accounts
  with a tick, once. They and the privacy page can be read under More, About
- Authors: "Publish your manga" under More signs in to an account of its own, sends a request, and shows what an admin decided.
  Uploading isn't open yet
- Admins can do everything in the app that the website's admin page does, with nothing opening in a browser: requests of authors,
  analytics with charts, reports as PDF or CSV, surveys, messages, the schedule, settings, the activity of every admin, and
  who may do what, as far as someone was given the right to it
- Messages: an admin with the right for it can tell everyone something, in every language, with a first and a last day. It
  pops up once on each phone, within about a quarter of an hour if the app is open, otherwise the next time it's opened with
  internet. Nobody can see who read it
- Short questions now and then, asked once each. They can be skipped, or turned off under Settings, Appearance
- New users start with the layout that is set for them on the admin page
- More from Rubiks, under More: the other free tools and games

Added in 0.16.0:

- An account, if someone wants one (More, Account), that keeps the library the same on several phones. Signing in goes
  through Google, or with a code of six digits sent by email. There are no passwords, and the app keeps working without it
- Signing in and creating an account are two choices, in the app and on the website. Signing in with an address that has no
  account says so and offers to create one. Nobody else can find out whether an address has an account
- Emails in the look of the website, in all eleven languages: the code with a button to copy it, a welcome, and after every
  sign-in when, where and on which device it was. "Sign out everywhere" on the website ends every phone and browser at once
- Saved are the names, sources and addresses of manga, categories and their order, combined manga, the links of extension
  stores, the chapters read and where someone stopped. Never downloads, pages, covers, files, passwords, settings or
  searches. 1,000 manga take up about 40 KB
- It syncs when the app is opened and left, once an hour at most and only when something changed, or with "Sync now"
- Two phones: a chapter read on either counts as read on both, otherwise the newest change wins, and what was removed stays
  removed. If both already have a library, Runiyomi asks what to do. It makes a normal backup before the first change, and
  asks again before most of a library would go. One older copy can be brought back
- Signing out or deleting the account, in the app or on the website. A deleted account stays for 30 days: signing in again brings it back, and an email says so, in case someone else did it. After that everything in it is removed
- What authors delete, a chapter or a whole manga, stays for 30 days too: readers stop seeing it at once, and the author page has "Bring it back". A deleted manga is also told by email
- The server can't be overloaded: every save, sign-in and email has a limit for each person, each place and everyone
  together, and accounts that weren't used for two years are removed (site/accounts.js, with its tests in site/test)
- A privacy page on the website, in all eleven languages
- The pictures on the website are in the language of the page: real screenshots of the app in all eleven languages
- The page about a new version of the app now also comes when someone returns to the app after ten minutes or more, and a
  minute after the internet is back. "Not now" keeps it away for six hours, or until the app is started again

Added in 0.14.0:

- The cube shows what is going on, in small cards that don't get in the way: a page was saved, new chapters were found or
  not, a source was added, a layout was chosen, a backup is being restored, progress is being sent to a tracker, storage is
  full. It also moves while a chapter or video loads, in delete questions and on empty screens. One switch turns them off
- Everything Runiyomi adds to Mihon is translated into 10 languages besides English: Spanish, Portuguese, French, German,
  Indonesian, Russian, Arabic, Japanese, Korean and Chinese
- "Report a problem" under More, About opens the form on the Rubiks website with the version filled in
- Long names in the bar at the bottom get smaller before they are cut off

Added in 0.13.0:

- History looks different in every layout: comic panels, a shelf, large covers, a timeline, a deck or glass. Classic stays
  as it was
- Browse too: sources and extensions are tiles, cards or rows that fit the layout
- Glass floats: bars and buttons cast real shadows by day and night, the bar at the bottom rises under the finger, and its
  lens swells and glows where you touch it
- The scroll bar and its letter swell while held, and "Start reading" goes down when pressed
- How long each chapter was read is kept on the phone, not in incognito mode, and goes when the history is cleared
- Downloads of new versions are counted once per phone and version, with a random mark that says nothing about the person

Added in 0.12.0:

- Videos and CBZ files lying directly in a linked folder show together, under the folder's name. Link one inside Downloads
  and what's in it is there to watch. Pictures, ZIP files and documents next to them are left out
- Or turn on "Show videos from my phone" and every folder with videos shows, such as Downloads and the camera. It's off by
  default and asks only for the permission to read videos
- A Folders view under Browse, Local: a card for each folder with how much of it was watched or read. Hold one to hide it,
  and bring it back from the list at the bottom
- Local filters stay until you change them. A label says what is filtered, and tapping it shows everything again
- Local folders are read by themselves when the app opens, only those that changed, with a bar that shows how far it is
- Nothing is written in folders you link any more. Covers made for them are kept in the app
- The cube greets you when the app opens. It hops while the app loads, then turns. A tap skips it, and it can be long, short or off under Settings, Appearance. It
  also shows when there is no connection, a source doesn't answer or an update is on its way
- What's new, once after an update
- Updates: "Download in the app" comes first, the website second, and Runiyomi asks before using mobile data

## 1. Local source (top priority)

- [~] Pick one or more folders; Runiyomi reads and writes in them
- [~] Loose images are the main format: JPG, PNG, WebP, GIF, AVIF, HEIF, BMP where the platform can decode them
- [~] Archives also work: CBZ/ZIP read and write; CBR/RAR, CB7 and EPUB read, convert to CBZ to edit
- [~] A ZIP of a whole series opens as separate chapters, without unzipping
- [~] Animated GIF and WebP (Android first)
- [~] Video files as episodes or as clips between pages, silent until sound is turned on (Android first)
- [~] Flexible layout: `Manga/Chapter/pages`, `Manga/pages`, `Manga/archive`, or mixed. No required names or metadata files
- [~] Unreadable files are skipped and reported; they never hide the rest of the manga
- [~] Manga: delete, rename, edit details, change cover
- [~] Chapters: delete, rename, reorder, merge
- [~] Pages: delete one or many, reorder, set as cover
- [x] Every delete warns that the real file on the device will be deleted
- [x] Trash with restore, plus a permanent delete option
- [~] Archive edits write a new file, verify it, then swap it in
- [~] Indexed scanning: only changed folders are read again

## 2. Saved pages

- [~] Save a page from the reader
- [~] Gallery of all saved pages, grouped by manga
- [~] View, crop, rotate, rename, share and delete

## 3. Reader

- [~] Paged: left to right, right to left, top to bottom, bottom to top
- [~] Continuous scroll, with or without gaps (pages joined together)
- [ ] Two-page spreads, wide-page splitting, border cropping
- [~] Zoom, fit modes, rotation lock, tap zones, volume keys, keyboard and mouse
- [ ] Brightness, colour filter, background colour
- [~] Settings for the whole app, with per-manga overrides
- [ ] Preload the next chapter

## 4. Library

- [~] Stays smooth with 10,000 manga and 500,000 chapters
- [ ] Categories, search, filters, sorting, grid and list views
- [~] Bulk actions; merge the same manga from several sources
- [~] Remember the page in each chapter, and continue reading
- [ ] History, recents and reading statistics
- [ ] Automatic library updates with rules for schedule, network and charging

## 5. Extensions

- [ ] Compatible with Tachiyomi/Mihon extensions
- [x] Users add repositories by their link; none is included
- [ ] Install, update, trust and uninstall inside the app
- [ ] Browse, global search and source migration

## 6. Downloads, tracking and backup

- [ ] Download queue; saved as image folders by default, CBZ optional
- [ ] Automatic download of new chapters; delete after reading
- [ ] Trackers: AniList, MyAnimeList, Kitsu, MangaUpdates, Bangumi, Shikimori, Komga, Kavita
- [ ] Automatic backups; import from Tachiyomi/Mihon backups

## 7. Online publishing

Design: [PUBLISHING.md](PUBLISHING.md)

- [ ] Optional publisher accounts; reading never needs an account, and the app works fully offline
- [x] Creators upload their own manga; an admin looks at their first chapter before anyone else can see it
- [x] Rejections with reasons, reader reports and takedowns

## Platforms

| Platform | Architectures | Extensions |
|---|---|---|
| Android | arm64-v8a, armeabi-v7a (32-bit), x86_64, x86 (32-bit) | Direct |
| macOS | Apple silicon, Intel 64-bit | Through a JVM compatibility layer |
| Windows | x64, ARM64 | Through a JVM compatibility layer |
| Linux | x64, ARM64 | Through a JVM compatibility layer |
| iPhone / iPad | arm64 | Cannot run on the device; connect to Runiyomi on a computer |

macOS and iOS no longer run 32-bit apps. 32-bit Windows and Linux are not supported by the
UI toolkit (Compose Multiplatform), so they would need a separate client.
