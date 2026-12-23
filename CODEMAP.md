# Xreader code map

This is a simple map for contributors and anyone forking the app.
Read `CONSTRAINTS.md` first, then `CONTRIBUTING.md` and
`docs/DEVELOPER-GUIDE.md`. Cleanup here should preserve behaviour:
comments, file headers and splits must never change how reading
works.

## Where things live

All the app code is in `app/src/main/java/app/xreader/` (562 Kotlin files).

- `MainActivity.kt` and `XreaderApp.kt` are where the app starts.
- `ui/` holds the screens. There are two designs, Material 3 (the
  default) and Nocturne. Every feature exists in both and only the
  look changes.
  - `ui/shell/` has the bottom tabs and navigation scaffold.
  - `ui/library/` and `ui/book/` cover the library and book details.
  - `ui/reader/` has the reader screen, view model, PDF surface and
    sheets.
  - `ui/sources/` is where sources are browsed and managed.
  - `ui/more/` holds Customise and the settings sections.
  - `ui/theme/` and `ui/common/` hold design tokens and shared pieces.
  - `ui/ai/`, `ui/profile/`, `ui/downloads/`, `ui/sync/`,
    `ui/update/`, `ui/opds/`, `ui/start/`, `ui/localreader/` and
    `ui/migration/` are one folder per feature area.
- `data/` holds library, history, downloads and settings, plus the
  engines.
  - `data/extension/` is the declarative source engine and learner.
    `DeclarativeSource.kt` and `LinkProber.kt` are the biggest files.
  - `data/engine/` and `data/parse/` handle document, PDF and EPUB
    parsing.
  - `data/db/`, `data/prefs/`, `data/net/`, `data/sync/`,
    `data/download/`, `data/importer/` and `data/files/` cover
    storage, network, backup/sync, downloads and import-in-place.
- Poster backgrounds (Patch 3): the choice model and scopes
  (set-for-all, per-book, Profile header) live in
  `data/prefs/PosterBackground.kt`; the shared layer, picker
  and long-press Change/Cancel dialog in
  `ui/common/PosterBackgroundUi.kt`; the Customise-home
  section in `ui/more/PosterBackgroundSection.kt`. Long-press
  a Details/Profile background → Change → Customise scoped
  to that book/profile (`customise?bookId=`).
- Backup import from other readers is `data/migration/`:
  Mihon, generic JSON/CSV, and NeoQN/QuickNovel
  (`QuickNovelBackupParser.kt`, facts-only format reading).
  It is an import, never a restore over the library:
  progress only advances, shelves/history/status merge
  without overwriting, and only the allowlisted settings in
  `MigrationSettings.kt` may cross.
- `domain/` has the content, reader, export and game types and logic.
- `core/` has error types, motion and security plumbing.
- `di/` is where `AppContainer.kt` wires everything together.
- `komikku/` is the manga reader. The behaviour comes from Komikku
  (Apache-2.0); the chrome is ours, per design.
- `widget/` is the home-screen widget.
- `extension-api/` and `mihon-api/` are host contracts for source
  extensions. Treat them as contracts rather than app code, because
  changing them can break installed sources.
- `app/src/test/` has the JVM tests. The full suite is the gate.

## Biggest files (split candidates, one at a time)

`DeclarativeSource.kt` ~6,400 lines, `ReaderViewModel.kt` ~5,400,
`BookDetailScreen.kt` ~5,400, `PdfPagesSurface.kt` ~4,900,
`LinkProber.kt` ~4,500, `ReaderScreen.kt` ~3,900,
`EditorialBookDetail.kt` ~3,900, `CustomiseScreen.kt` ~3,800.
Split them by section and give each new file a header saying what it
owns and what it must never break. Compile and run the full test
gate after each split, and do not batch splits together with
behaviour changes.

These splits were done on 2026-12-22. They were verbatim moves in
the same package, with only `private` changed to `internal` where the
two halves call each other. The compile and test gate is still owed
before any build:
`StorageScreen.kt` out of `CustomiseScreen.kt`,
`NavBars.kt` out of `MainScaffold.kt`,
`EditorialProfile.kt` out of `ProfileScreen.kt`,
`BookDetailM3.kt` out of `BookDetailScreen.kt`,
`LibraryFaces.kt` out of `LibraryScreen.kt`,
`EditorialSources.kt` out of `SourcesScreen.kt`.
Later the same day, the giant files got the same treatment, one at a
time, each move script-verified verbatim before the next:
`ChapterNumbers.kt` (chapter-number and chapter-order objects) out of
`DeclarativeSource.kt`, `ReaderUiTypes.kt` and `RelinkResolution.kt`
out of `ReaderViewModel.kt`, `PdfFilmstrip.kt` and `PdfSelection.kt`
out of `PdfPagesSurface.kt`. `LinkProber.kt` was left whole: it is one
class whose nested types would need dedenting and visibility changes,
which is not a verbatim move, so it waits for a session with a compile
gate. The remaining class bodies of `DeclarativeSource`,
`ReaderViewModel` and `PdfPagesSurface` need the same gated treatment
for member-level extraction.

## Rules that protect reading

- The library is explicit-only. Reading adds History, not Library.
- Imported files open in place and are never copied.
- Novels, EPUB and PDF all use one document engine. Both designs
  have the same features, and an update never switches the user's
  design.
- No R8/minification. MIT only, no GPL/AGPL code. See CONSTRAINTS.
