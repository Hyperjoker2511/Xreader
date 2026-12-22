# Xreader architecture

Novels, EPUB and PDF all read through one document engine. There are
two designs, Material 3 (the default) and Nocturne, with the same
features in both. Only the look changes. The library is
explicit-only, and imported files open in place rather than being
copied.

## Modules

- `:app` is the app itself, in `app/src/main/java/app/xreader/`.
  - `ui/` holds screens by feature: `shell`, `library`, `book`,
    `reader`, `sources`, `more`, `downloads`, `sync`, `update`,
    `opds`, `start`, `localreader`, `migration`, `ai`, `profile`,
    `theme` and `common`. Both designs live here.
  - `data/` holds library, history, downloads and settings. Inside
    it, `extension/` is the declarative source engine and learner,
    `engine/` and `parse/` handle document, PDF and EPUB, and there
    are also `db`, `prefs`, `net`, `sync`, `download`, `importer`
    and `files`.
  - `domain/` has the content, reader, export and game types and
    logic.
  - `core/` has errors, motion and security plumbing.
  - `di/AppContainer.kt` wires everything together by hand (manual DI).
  - `komikku/` is the manga reader, with Apache-2.0 donor behaviour
    and our own chrome.
  - `widget/` is the home-screen widget.
- `:extension-api` is the host contract for source extensions.
- `:mihon-api` is the Mihon/Komikku host contract, used by Keiyoushi
  sources. Both of these are contracts rather than app code, and
  changing them can break installed sources.

## Rules that shape the code

- No R8/minification, because it crashed the app through Injekt
  reflection. MIT only, and no GPL/AGPL code.
- Nothing half-wired is shown to users, and there are no dead
  buttons. The UI uses plain words, bottom tabs stay labelled, the
  defaults should need no setup, and customisation lives in
  Customise.
- Reading comes first: books open fast, chapters load progressively,
  progress is never lost, downloads resume, and the app stays smooth
  on 2 GB devices and in Android 9 plain mode.
- The JVM test suite in `app/src/test/` is the gate, with 0 failures.
