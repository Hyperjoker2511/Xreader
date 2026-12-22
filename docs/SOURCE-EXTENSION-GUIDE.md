# Xreader source and extension guide

Built-in sources are novels only. Manga comes through extension
repositories, using the Keiyoushi/Mihon contract in `:mihon-api`.

## Before building anything

First check whether the site already works through Add-by-link (the
learner, in `data/extension/LinkProber.kt` and
`DeclarativeSource.kt`) or through an existing repository. There is
no point rebuilding something that already works.

## A source is done only when all legs prove live

Catalogue, search, book page, chapter list and chapter text all need
to work on a real phone, and the PR should name the source and give
an example book. A source you can browse but cannot read does not
ship. A login or check gate is something to solve, not a dead end:
show the site's own login page once, then reuse the session
securely. The user's password never goes into the app.

## Etiquette

Go easy on sites while testing. Make few requests, use the cache,
stop on HTTP 429, and never hammer a site. Errors should be plain
and name the source and the reason, with Retry beside them. Do not
fake an empty result, pass scrambled text off as a chapter, or fail
silently.

## Contracts

`:extension-api` (`ExtensionApi.kt`) and `:mihon-api`
(`eu.kanade.tachiyomi.source.*`) are host contracts. Treat any
change to them as breaking until an installed source proves
otherwise, end to end.
