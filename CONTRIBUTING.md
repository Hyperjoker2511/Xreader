# Contributing to Xreader

Thanks for taking a look at Xreader. This page covers what you need
to build it, where the code lives, how to run the tests, and what we
ask of a pull request.

**Read [`CONSTRAINTS.md`](CONSTRAINTS.md) before writing code.** It is
the short list of hard rules (no R8, MIT only, no source ships
unproven, no test weakened to get green). Do not weaken it to make a
change pass.

If you are new to the project, read
[`docs/DEVELOPER-GUIDE.md`](docs/DEVELOPER-GUIDE.md) first, then
[`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) and
[`docs/SOURCE-EXTENSION-GUIDE.md`](docs/SOURCE-EXTENSION-GUIDE.md).
[Good first contributions](#good-first-contributions) further down
lists small places to start. You do not need to write code to help:
a clear bug report using the issue templates is useful on its own.

## Requirements

- JDK 17
- Android SDK: platform 37.1 to compile, target 36. Install whichever
  platform the build asks for. A recent stable Android Studio works,
  and so does the command line on its own, since the Gradle wrapper
  is in the repo.
- A phone running Android 8.0 (API 26) or newer. Testing on an older
  phone with little memory helps a lot, because Xreader has to stay
  smooth on 2 GB devices, in the plain (glass-free) mode below API 31.

## Build from source

```sh
git clone https://github.com/Hyperjoker2511/Xreader.git
cd Xreader
./gradlew assembleDebug
```

There is no signing config set up for contributors, so release builds
come out unsigned. Sign one with your own keystore if you want to
install it, or add a local signing config of your own. Either way,
never commit it. The same goes for any keystore, password, token or
API key. A leaked signing key has to be rotated, and upgrades need
to keep the same key or users lose their library.

## Project structure

All app code is under `app/src/main/java/app/xreader/`:

- `ui/` has the screens and the two designs, Material 3 (the default)
  and Nocturne. Every feature exists in both designs and only the
  look changes, so a feature added to one face only is unfinished.
- `data/` holds library, history, downloads, backup/sync and settings.
- `domain/` is the reading engine: one document engine for novels,
  EPUB and PDF, plus chapter loading, progress and read-aloud.
- `core/` is shared plumbing for network, storage and sessions.
- `komikku/` is the manga reader. The behaviour comes from Komikku
  (Apache-2.0); the reader chrome around it is ours, per design.
- `extension-api/` and `mihon-api/` are host contracts for source
  extensions. Please treat them as contracts rather than app code,
  because changing them can break sources people already have
  installed.
- `app/src/test/` has the JVM tests. The full suite is the gate.

When you comment, explain why the code does something rather than
restating what a line obviously does. If you split a big file, put a
header on the new file saying what it owns and what it must never
break.

## Hard rules (from CONSTRAINTS.md, in short)

- **No R8/minification or resource shrinking** in release builds.
  It crashed the app through Injekt reflection, so leaving it off is
  deliberate.
- **MIT only.** No GPL/AGPL code enters the app. Behaviour ideas from
  other readers are welcome in your own code; their code is not.
  Apache-2.0 donor code keeps its notices.
- **No test skipped, deleted or made easier to get green.** If a test
  passes on a re-run with no code change, that is flakiness. It does
  not count as a fix.
- **No half-wired surface ships visible.** A feature that is not
  finished is not visible.
- **No source ships unproven:** catalogue, book page, chapter list,
  chapter text and search all proven live before a built-in source
  is added. A login/check gate is a solvable state, never a dead end.
- **Library is explicit-only:** reading adds History, not Library.
  Imported book files open in place, never copied.

## Adding a feature

1. For anything users will see, open an issue first so we can agree
   on the design for both faces before you write code.
2. Keep the change in the section that owns it, and add a test when
   the logic is pure.
3. Both designs get the same features. An update never switches the
   design the user chose.
4. No dead buttons. Every row and button either works or shows a
   plain message explaining why not. Failures should not be silent,
   an empty result should not be faked, and scrambled text should
   never be dressed up as a chapter. When a source fails, name the
   source and the reason, with Retry beside it.
5. Use plain words in the UI. Easy to understand comes first,
   beautiful second, and clutter does not belong at all. Bottom tabs
   stay labelled, and primary features are never buried in overflow
   menus or deep settings. The defaults should need no setup;
   customisation lives in its one dedicated space, Customise.
6. Protect reading itself: a book opens fast, chapters load
   progressively, progress is never lost, and downloads resume.

## Adding or fixing a source

Built-in sources are novels only. Manga comes through extension
repositories. Before you add a built-in, check whether the site
already works through Add-by-link (the learner) or an existing
repository, so we do not rebuild something that exists. A new
built-in has to prove catalogue, search, book, chapters and text
live, and it has to handle its sign-in/check gate honestly: the
site's own login page once, then the session reused securely
afterwards. The user's password never goes into the app. While
testing, go easy on the site. Make few requests and stop on
HTTP 429.

## Testing and proof

```sh
./gradlew testDebugUnitTest
```

- The full suite must pass with 0 failures. Add tests for the logic
  you touch.
- Anything user-visible needs a test on a real phone. In the PR, say
  what you actually tested and what is still unproven, including the
  device, Android version and which design face you used. Saying
  "unproven" is fine. Claiming something works when you did not check
  it is not.
- Check that previous behaviour still works: library, progress,
  downloads, both designs, and an existing source end to end.

## Good first contributions

- Reproduce an open issue and add the missing details (version,
  phone, Android version, exact steps, screenshot).
- Fix a confusing label, a cramped row, or a button that does
  nothing. Small fixes like these genuinely help.
- Add a test for pure logic that has none.
- Improve docs: README screenshots, this guide.

Look for the `good first issue` label. There is a seed list in
[`docs/GOOD-FIRST-ISSUES.md`](docs/GOOD-FIRST-ISSUES.md). If none of
them is open, ask in the Telegram group (https://t.me/xreader_xanyme)
before starting something big, so two people do not build the same
thing.

## Pull requests

- Keep each PR to one topic. Small PRs are much easier to review
  than big ones that mix several changes.
- If a refactor is meant to preserve behaviour, do not slip a
  behaviour change into it. Name any behaviour change separately.
- Say what changed, why, how you tested it (device, both faces),
  and anything you deferred or left unproven. The PR template asks
  for exactly this.
- No secrets, keystores, API keys, personal documents, or copied
  GPL/AGPL code. Xreader is MIT.

## Reporting bugs

Please use the issue templates (app bug, source not working, source
request, feature request). They ask for the details a fix needs. For
a source problem, include the source name exactly as shown, one
example book, which legs are broken
(catalogue/book/chapters/text/search), whether the site works in
your phone browser right now, and whether it asks for sign-in or a
check. Never post passwords, tokens, or your own book files.

## Licence

MIT. See [`LICENSE`](LICENSE). Fork freely and keep the licence
notice. By contributing, you agree your contribution is licensed
under MIT.
