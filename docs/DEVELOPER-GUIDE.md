# Xreader developer guide

Start here if you want to build, fork or contribute to Xreader.
Read [`../CONSTRAINTS.md`](../CONSTRAINTS.md) first. It is short, and
the rules in it are hard rules. After that, read
[`../CONTRIBUTING.md`](../CONTRIBUTING.md) and
[`../CODEMAP.md`](../CODEMAP.md).

## Setup (5 minutes)

- JDK 17, Android SDK platform 37.1 to compile, target 36, minSdk 26.
- A recent stable Android Studio, or just the command line. The
  wrapper is in the repo.

```sh
git clone https://github.com/Hyperjoker2511/Xreader.git
cd Xreader
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

Release builds are unsigned for contributors. Sign one with your own
keystore locally if you need to install it, and never commit that
keystore or any secret, password or token.

## First change, safely

1. Pick a `good first issue`, or a small docs, test or honesty fix.
   [`GOOD-FIRST-ISSUES.md`](GOOD-FIRST-ISSUES.md) has ideas.
2. Keep each PR to one topic. If a cleanup is meant to preserve
   behaviour, do not slip a behaviour change into it. Name behaviour
   changes separately.
3. Pure logic gets a JVM test in `app/src/test/`.
4. If users will see the change, check both designs (Material 3 and
   Nocturne) on a real phone, and check previous behaviour too:
   library, progress, downloads and an existing source.
5. Say what is unproven. That is always better than claiming
   something works when you did not check it.

## Where to look

- For how the app is put together, see
  [`ARCHITECTURE.md`](ARCHITECTURE.md).
- For sources and extensions, see
  [`SOURCE-EXTENSION-GUIDE.md`](SOURCE-EXTENSION-GUIDE.md).
- For the big files, split one at a time, give the new file a header
  saying what it owns and what it must never break, and run the full
  test gate after each split. `CODEMAP.md` has the order.
