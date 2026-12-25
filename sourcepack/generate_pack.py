#!/usr/bin/env python3
"""Generate assets/xreader-pack.json — the first source pack.

Configs are transcribed from the BundledSingles builders
(the inbuilt definitions) with ONLY the 1.9.6 fix fields
changed per source; defaults are omitted (kotlinx fills
them). A fresh reviewer compares this file against the
builders field by field before a pack ships. Bump the
pack version + sourcepack versionCode together.
"""
import copy
import json
import pathlib

def spec(url, results, title, link, **kw):
    d = {"url": url, "results": results, "title": title,
         "link": link}
    d.update(kw)
    return d

def source(id, name, base, config, definition_version=0):
    config = dict(config)
    config["id"] = id
    config["name"] = name
    config["baseUrl"] = base
    entry = {"id": id, "name": name, "lang": "en",
             "baseUrl": base, "config": config}
    if definition_version:
        entry["definitionVersion"] = definition_version
    return entry

SOURCES = []

# ── NovelDex (was inbuilt candidate; Popular hung loading
# on phone, Latest worked). Fix candidate: catalogue legs
# are plain JSON API answers — needsRendering forced every
# leg through the browser view, where the API page is a
# <pre> the render clock waits on. Only chapter TEXT needs
# rendering; the engine escalates a leg that shape-misses.
# So the pack config drops needsRendering (render hint and
# budget stay for the escalated text leg).
listing = spec(
    "https://noveldex.io/api/ai/series?page={page}"
    "&limit=20&sort=popular&type=novel&nsfw=exclude",
    "", "title", "slug", cover="cover_image",
    author="author", jsonPath="data",
    jsonLinkTemplate="https://noveldex.io/api/ai/series/"
    "{value}?chapters=none")
SOURCES.append(source(
    "bundled-noveldex", "NovelDex", "https://noveldex.io", {
        "extraDomains": ["media.noveldex.io"],
        "maintainerVerified": True,
        "contentRating": "MIXED",
        "renderWaitSelector":
            "[data-reader-prose], article, main, h1, pre",
        "renderBudgetMs": 20000,
        "search": dict(listing, url=
            "https://noveldex.io/api/ai/search?q={query}"
            "&limit=20&nsfw=exclude", jsonPath="results"),
        "popular": listing,
        "latest": dict(listing, url=
            "https://noveldex.io/api/ai/series?page={page}"
            "&limit=20&sort=latest&type=novel&nsfw=exclude"),
        "details": {
            "jsonCover": "cover_image",
            "chapters": {
                "list": "a", "name": "@text", "link": "@href",
                "pagination": {
                    "urlTemplate":
                        "https://noveldex.io/api/ai/series/"
                        "{bookSlug}/chapters?page={page}"
                        "&limit=100&order=asc",
                    "bookIdPattern": "",
                    "jsonArrayPath": "chapters",
                    "pageSize": 100},
                "jsonNameField": "title",
                "jsonLinkField": "url",
                "jsonDateField": "published_at",
                "jsonLockedField": "!is_free"}},
        "chapter": {
            "content": "article [data-reader-prose] || "
                       "article || main || body",
            "remove": ["script", "style", "nav", "header",
                       "footer"]}}))

# ── Cyrisia (not working on phone). Same render-road
# candidate as NovelDex is NOT safe here: /updates may be
# JS-built. Keep needsRendering, widen the wait hint to
# the updates list itself and keep the 60 s budget.
# 1.9.6 live check: /updates rows are built client-side
# as a.up-item > div.up-name + img.up-cover (the inbuilt
# generic series-anchor selector matched nothing rendered
# in time). Exact row shape now; still rendered + slow.
latest = spec("https://cyrisia.com/updates",
              "a.up-item", "div.up-name", "@href",
              cover="img.up-cover@src",
              linkPattern="/series/.+")
SOURCES.append(source(
    "bundled-cyrisia", "Cyrisia", "https://cyrisia.com", {
        "contentRating": "MIXED",
        "needsRendering": True,
        "maintainerVerified": True,
        "renderWaitSelector":
            "a.up-item, a[href*='/read/']",
        "renderBudgetMs": 20000,
        "search": dict(latest, localFilter=True),
        "latest": latest,
        "details": {
            "title": "h1",
            "description":
                "meta[property='og:description']@content",
            "cover": "meta[property='og:image']@content",
            "chapters": {
                "list": "a[href*='/read/']",
                "name": "@text", "link": "@href"}},
        "chapter": {
            "content": "body",
            "remove": ["script", "style", "nav", "header",
                       "footer"]}}))

# ── Bunkobon (only one, no posters on phone). Catalogue
# is a plain JSON file: needsRendering forced it through
# the browser view (a <pre> page), which is the likely
# one-row/no-poster shape. Drop needsRendering like
# NovelDex; volume text escalates if it shape-misses.
# Posters: catalogue records carry no cover field in the
# inbuilt recipe — details jsonCover heals per book.
catalogue = spec(
    "https://bunkobon.moe/data/catalog.json",
    "", "title", "ranobedbId", jsonPath="",
    jsonLinkTemplate=
        "https://bunkobon.moe/data/series/{value}.json")
SOURCES.append(source(
    "bundled-bunkobon", "Bunkobon", "https://bunkobon.moe", {
        "extraDomains": ["images.ranobedb.org"],
        "maintainerVerified": True,
        "renderBudgetMs": 20000,
        "search": dict(catalogue, localFilter=True),
        # 1.9.6: catalogue records carry date; Latest is
        # truly newest-first now (no Popular exists).
        "latest": dict(catalogue, jsonSortField="date"),
        "details": {
            "jsonCover": "books.0.image.filename",
            "jsonCoverTemplate":
                "https://images.ranobedb.org/{value}",
            "chapters": {
                "list": "a", "name": "@text", "link": "@href",
                "jsonEndpointPath": "books",
                "jsonNameField": "title",
                "jsonLinkField": "id",
                "jsonLinkTemplate":
                    "https://bunkobon.moe/book.html?id={value}"}},
        "chapter": {
            "content": "body",
            "remove": ["script", "style", "nav", "header",
                       "footer"]}}))

# ── Inbuilt overrides (same id, in place) ──────────────

# Chikari: no Popular signal exists on the site (live
# check 2026-12-24: sort params ignored, records carry
# views but only over the newest matches — a Popular tab
# would be fake). Pack carries the inbuilt Latest config
# unchanged; one honest tab.
listing = spec(
    "https://chikari.moe/api/novels/search?q=a&limit=50",
    "", "title", "slug", cover="cover_url", jsonPath="",
    jsonLinkTemplate="https://chikari.moe/api/novels/{value}")
SOURCES.append(source(
    "bundled-chikari", "Chikari", "https://chikari.moe", {
        "extraDomains": ["cdn.irakich.st", "cdn.chikari.moe"],
        "popular": dict(listing, url=
            "https://chikari.moe/api/novels/search"
            "?q=a&limit=20", jsonSortField="views"),
        "search": dict(listing, url=
            "https://chikari.moe/api/novels/search"
            "?q={query}&limit=20"),
        "latest": dict(listing, url=
            "https://chikari.moe/api/novels/search"
            "?q=a&limit={page}0"),
        "details": {
            "jsonCover": "cover_url",
            "chapters": {
                "list": "a", "name": "@text", "link": "@href",
                "pagination": {
                    "urlTemplate":
                        "https://chikari.moe/api/novels/"
                        "{bookSlug}/chapters?order=asc"
                        "&limit={limit}&offset={offset}",
                    "bookIdPattern": "",
                    "jsonArrayPath": "items",
                    "jsonTotalPath": "total",
                    "pageSize": 100},
                "jsonNameField": "title",
                "jsonLinkField": "number",
                "jsonDateField": "created_at",
                "jsonLinkTemplate":
                    "https://chikari.moe/novels/"
                    "{bookSlug}/{value}"}},
        "chapter": {
            "content": "body",
            "ajax": {
                "urlTemplate":
                    "https://chikari.moe/api/novels/{seg-2}"
                    "/chapters/{seg-1}/read",
                "jsonContentField": "body",
                "plainTextField": True,
                "jsonLockField": "locked"}}}))

# Empire Novel: was good, now loading. It was the only
# render-backed source with NO wait hint and NO budget —
# the render can settle on the challenge page. Candidate:
# grouped wait + 60 s, mirroring AsiaNovel/NovelFire.
grid = spec(
    "https://www.empirenovel.com/novels-list?page={page}",
    ".novellist_item, div.row div.col", "h2.fs-6.fw-bold",
    "a[href*='/novel/']@href",
    cover="img.lazyload@data-src || img@data-src || "
          "img.lazyload@src || img@src",
    nextPage="ul.pagination a.page-link")
SOURCES.append(source(
    "bundled-empirenovel", "Empire Novel",
    "https://www.empirenovel.com", {
        "needsRendering": True,
        "renderWaitSelector":
            "div.row div.col, .col_home, "
            "div.chapter-content",
        "renderBudgetMs": 20000,
        "popular": grid,
        "latest": spec(
            "https://www.empirenovel.com/?page={page}",
            ".home_release .col_home, div.col_home",
            "h4 a[href*='/novel/']",
            "a[href*='/novel/']@href",
            cover="img.lazyload@data-src || "
                  "img@data-src || img.lazyload@src || "
                  "img@src"),
        "search": dict(grid, url=
            "https://www.empirenovel.com/novels-list"
            "?search={query}&page={page}"),
        "details": {
            "title": "h1",
            "description":
                "div.novellist_item_description || #more || "
                "meta[property='og:description']@content",
            "cover": "meta[property='og:image']@content || "
                     "img.lazyload@data-src",
            "chapters": {
                "list": "a[href~=/novel/[-a-z0-9]+/[0-9]+]",
                "name": "", "link": "@href", "reverse": True,
                "pagination": {
                    "urlTemplate": "{bookUrl}?page={page}",
                    "bookIdPattern": "", "pageSize": 30}}},
        "chapter": {
            "content":
                "div.chapter-content || "
                "div.reading-content || #chapter-content || "
                "div.text-content || div.content || "
                "div.show_chapter || div.entry-content || "
                "#textToRead || .text-left",
            "remove": ["script", "style", "ins", "iframe"]}}))

# FaqWiki: no Popular signal (live check: comment_count
# returns chapter posts / REST rejects it). Real fix:
# some posters live on faqwiki.us and
# temp.vandytranslate.com, undeclared = refused.
SOURCES.append(source(
    "bundled-faqwiki", "FaqWiki", "https://faqwiki.xyz", {
        "extraDomains": ["my.faqwiki.xyz", "faqwiki.us",
                         "temp.vandytranslate.com", "www.faqwiki.us"],
        "search": spec(
            "https://faqwiki.xyz/?s={query}",
            "article.hitmag-post", "h3.entry-title a",
            "h3.entry-title a@href", cover="img@src"),
        "latest": spec(
            "https://faqwiki.xyz/", "div.plt-page-item",
            "h3.plt-title a", "h3.plt-title a@href",
            cover="img@src"),
        "details": {
            "title": "h1",
            "description": "div.entry-content > p",
            "chapters": {
                "list": "ul.lcp_catlist li a",
                "name": "@text", "link": "@href"}},
        "chapter": {"content": "main > article > div"}}))

# MtlNovel: Popular PROVEN live — the site's own home
# Recommendation rail (ajax/list?type=recommendation,
# 12 cards, same shape/posters). Latest unchanged.
cards = spec("https://mtlnovel.me/list/?page={page}",
             "div.novel-box", "h3.title a",
             "h3.title a@href", cover="img@src",
             nextPage=".pagination a")
SOURCES.append(source(
    "bundled-mtlnovel", "MtlNovel", "https://mtlnovel.me", {
        "search": dict(cards, url=
            "https://mtlnovel.me/search/?keyword={query}"),
        "popular": dict(cards, url=
            "https://mtlnovel.me/ajax/list/"
            "?type=recommendation"),
        "latest": cards,
        "details": {
            "title": "h5.m-card-header",
            "description": "div.m-card.text-break",
            "chapters": {
                "list": "p.update-box-chapter a",
                "name": "@text", "link": "@href",
                "pagination": {
                    "urlTemplate":
                        "https://mtlnovel.me/ajax/chapters/"
                        "?slug={bookSlug}",
                    "bookIdPattern": ""}}},
        "chapter": {"content": "div.content.text-break"}}))

# NovelFire: wall/render candidate. Latest takes the
# rank-row shape its twin Novel Phoenix proves working
# on phone (/latest-release-novels), instead of the
# unproven card route. Popular unchanged.
fire_cards = spec(
    "https://novelfire.net/genre-all/sort-popular/"
    "status-all/all-novel?page={page}",
    "ul.novel-list li.novel-item", "a@title", "a@href",
    cover="img@data-src || img@src")
fire_rank = spec(
    "https://novelfire.net/latest-release-novels"
    "?page={page}",
    "ul.novel-list li.novel-item, .rank-list li, "
    "li.novel-item, .novel-list .novel-item",
    "a@title || .novel-title a@text || h4 a@text || a@text",
    "a@href", cover="img@data-src || img@src")
SOURCES.append(source(
    "bundled-novelfire", "NovelFire",
    "https://novelfire.net", {
        "needsRendering": True,
        "renderWaitSelector":
            "ul.novel-list li.novel-item, .rank-list li, "
            "div.main-head h1.novel-title, "
            "ul.chapter-list li a, "
            "div#content, div.chapter-content",
        "renderBudgetMs": 20000,
        "search": dict(fire_rank, url=
            "https://novelfire.net/search?keyword={query}"
            "&type=both&page={page}"),
        "popular": fire_cards,
        "latest": dict(fire_cards, url=
            "https://novelfire.net/genre-all/"
            "sort-latest-release/status-all/"
            "all-novel?page={page}"),
        "details": {
            "title": "div.main-head h1.novel-title",
            "author": "span[itemprop='author']",
            "description":
                "meta[itemprop='description']@content",
            "cover": "figure.cover img@src",
            "chapters": {
                "list": "ul.chapter-list li a",
                "name": "@text", "link": "@href",
                "pagination": {
                    "urlTemplate":
                        "{bookUrl}/chapters?page={page}",
                    "bookIdPattern": ""}}},
        "chapter": {
            "content": "div#content || div.chapter-content"}}))

# BrightNovel: routes proven live plain (200, payload
# intact); failure is the phone render road. Fix:
# ?page={page} on both tabs (proven next_page_url shape,
# stops the identical page-2 refetch) and plain-first
# (needsRendering off; a shell/block still escalates).
bright = spec(
    "https://supernovanovels.com/series?page={page}",
    "", "title", "slug", cover="cover.url",
    jsonCoverTemplate="https://supernovanovels.com{value}",
    jsonPath="props.seriesList.data",
    jsonLinkTemplate="/series/{value}")
SOURCES.append(source(
    "bundled-brightnovel", "BrightNovel",
    "https://supernovanovels.com", {
        "backupHosts": ["brightnovels.com"],
        # 1.9.8: plain road (data-page/API live plain all legs);
        # zero-row plain escalates to render once in engine
        "renderWaitSelector": "div#app[data-page]",
        "renderBudgetMs": 20000,
        "search": spec(
            "https://supernovanovels.com/api/search"
            "?query={query}",
            "", "title", "slug", cover="cover.url",
            jsonCoverTemplate=
                "https://supernovanovels.com{value}",
            jsonPath="data.series",
            jsonLinkTemplate="/series/{value}"),
        "popular": bright,
        "latest": dict(bright, url=
            "https://supernovanovels.com/series"
            "?sort=updated&order=desc&page={page}"),
        "details": {
            "chapters": {
                "list": "a", "name": "@text", "link": "@href",
                "reverse": True, "totalCount": 1,
                "pagination": {
                    "urlTemplate":
                        "https://supernovanovels.com/series/"
                        "{bookSlug}/chapters?loaded=0"
                        "&sort_order=desc",
                    "bookIdPattern": "",
                    "jsonArrayPath": "chapters",
                    "pageSize": 1000},
                "jsonNameField": "name",
                "jsonLinkField": "slug",
                "jsonLinkTemplate":
                    "https://supernovanovels.com/series/"
                    "{bookSlug}/{value}",
                "jsonDateField": "updated_at",
                "jsonLockedField": "is_premium"}},
        "chapter": {
            "content": "props.chapter.content",
            "lockedJsonPath": "props.chapter.is_premium",
            "unlockedJsonPath": "props.isUnlocked"}}))

# AsiaNovel pack v4 (2026-12-25, owner video 1.9.10):
# Unlock WebView loads All Stories cards, Done session
# saved, native Popular retries empty in ~2 s. The site
# template no longer matches li.card._story alone and
# the render strike sends fetches to the bridge, whose
# HTML the old selector reads as zero rows. Fix, Asia
# only, definitionVersion 15: plain road first (saved
# session cookies + UA ride it; block/shell/zero-row
# still escalate to render/bridge), catalogue rows are
# the story anchors themselves with the old card shape
# first in the chain, wait hint names the anchors.
asia = spec(
    "https://www.asianovel.net/stories/page/{page}/"
    "?order=desc&orderby=comment_count",
    "li.card._story || a[href*='/story/']",
    ".card__title a || h3 || h2 || img@alt || @title || @text",
    ".card__title a@href || @href",
    cover="img@data-src || img@data-lazy-src || img@src",
    linkPattern="/story/[^/]+$")
SOURCES.append(source(
    "bundled-asianovel", "AsiaNovel",
    "https://www.asianovel.net", {
        "renderWaitSelector":
            "a[href*='/story/'], li.card._story, "
            ".story__summary, "
            "a.chapter-group__list-item-link, "
            "section#chapter-content",
        "renderBudgetMs": 20000,
        "search": dict(asia, url=
            "https://www.asianovel.net/?s={query}"
            "&post_type=fcn_story"),
        "popular": asia,
        "latest": dict(asia, url=
            "https://www.asianovel.net/stories/page/{page}/"
            "?order=desc&orderby=modified"),
        "details": {
            "title": "h1", "author": ".author",
            "description": ".story__summary",
            "chapters": {
                "list": "a.chapter-group__list-item-link || "
                        "a[href*='/chapter/']",
                "name": "@text", "link": "@href"}},
        "chapter": {"content": "section#chapter-content"}},
    definition_version=15))


# ── 1.9.7 pack v2 additions (full builder transcriptions) ──
lnt_cards = spec(
    "https://lightnovelstranslations.com/browse/?paged={page}",
    "article.read_list-story-item", "h3 a", "h3 a@href",
    cover="div.item_thumb img@src")
SOURCES.append(source(
    "bundled-lnt", "Light Novel Translations",
    "https://lightnovelstranslations.com", {
        "coverDenyPatterns": ["lnt-membership",
                              "lnt-banner-wordmark"],
        "search": dict(lnt_cards, url=
            "https://lightnovelstranslations.com/browse/"
            "?field-search={query}"),
        "popular": dict(lnt_cards, url=
            "https://lightnovelstranslations.com/browse/"
            "?sortby=most-liked&paged={page}"),
        "latest": dict(lnt_cards, url=
            "https://lightnovelstranslations.com/browse/"
            "?sortby=most-recent&paged={page}"),
        "details": {
            "description": "meta[name=description]@content",
            "cover": "div.novel-image img@src",
            "chapters": {
                "list": "ul.lnt-chapter-rows li.chapter-item",
                "name": "a@text", "link": "a@href",
                "panelSelector":
                    "a[href*='tab=table_contents']"
                    "[href*='lnt_volume=']"}},
        "chapter": {"content": "div.text_story"}}))

wt = spec("https://api.wetriedtls.com/series/all", "",
          "title", "series_slug", cover="thumbnail",
          jsonPath="",
          jsonLinkTemplate=
              "https://api.wetriedtls.com/series/{value}")
SOURCES.append(source(
    "bundled-wetriedtls", "WeTriedTLS",
    "https://wetriedtls.com", {
        "extraDomains": ["api.wetriedtls.com",
                         "media.reaperscans.net"],
        "search": dict(wt, url=
            "https://api.wetriedtls.com/series/search"
            "?q={query}&limit=20", jsonPath="data"),
        "popular": wt,
        "latest": dict(wt, url=
            "https://api.wetriedtls.com/series/all"
            "?sort=latest", jsonSortField="updated_at"),
        "details": {
            "jsonCover": "thumbnail",
            "chapters": {
                "list": "a", "name": "@text", "link": "@href",
                "pagination": {
                    "urlTemplate":
                        "https://api.wetriedtls.com/chapters/"
                        "{bookSlug}?page={page}&perPage=100"
                        "&order=asc",
                    "bookIdPattern": "",
                    "jsonArrayPath": "data",
                    "jsonTotalPath": "meta.total",
                    "pageSize": 100},
                "jsonNameField": "chapter_name",
                "jsonLinkField": "chapter_slug",
                "jsonDateField": "created_at",
                "jsonLinkTemplate":
                    "https://wetriedtls.com/series/"
                    "{bookSlug}/{value}"}},
        "chapter": {
            "content": "body",
            "ajax": {
                "urlTemplate":
                    "https://api.wetriedtls.com/chapter/"
                    "{seg-2}/{seg-1}",
                "jsonContentPath":
                    "chapter.chapter_content"}}}))

sh = spec("https://www.scribblehub.com/latest-series/",
          "div.search_main_box", "div.search_title a",
          "div.search_title a@href", cover="img@src")
SOURCES.append(source(
    "bundled-scribblehub", "Scribble Hub",
    "https://www.scribblehub.com", {
        "needsRendering": True,
        "renderWaitSelector":
            "div.search_main_box, .fic_title, li.toc_w, "
            "div#chp_raw",
        "renderBudgetMs": 20000,
        "extraDomains": ["cdn.scribblehub.com"],
        "coverDenyPatterns": ["noimagefound"],
        "search": dict(sh, url=
            "https://www.scribblehub.com/series-finder/"
            "?sf=1&sh={query}"),
        "latest": sh,
        "popular": dict(sh, url=
            "https://www.scribblehub.com/series-ranking/"),
        "details": {
            "title": ".fic_title", "author": ".auth_name_fic",
            "description": ".wi_fic_desc",
            "cover": "img[property=image]@src",
            "chapters": {
                "list": "li.toc_w", "name": "a.toc_a",
                "link": "a.toc_a@href", "reverse": True,
                "pagination": {
                    "urlTemplate":
                        "https://www.scribblehub.com/"
                        "wp-admin/admin-ajax.php",
                    "bookIdPattern":
                        'id="mypostid" value="(\\d+)"',
                    "method": "POST",
                    "body": "action=wi_getreleases_pagination"
                            "&pagenum={page}"
                            "&mypostid={bookId}"}}},
        "chapter": {"content": "div#chp_raw"}}))

lnori_listing = spec(
    "https://lnori.com/library", "article.card",
    "h2.card-title span", "figure.card-cover a@href",
    cover="figure.card-cover img@src", author="@data-a",
    linkPattern="^/series/\\d+/[^/]+$")
SOURCES.append(source(
    "bundled-lnori", "Lnori", "https://lnori.com", {
        "extraDomains": ["cdn.lnori.com", "img.lnori.com"],
        "contentRating": "MIXED",
        "search": dict(lnori_listing, localFilter=True),
        "popular": lnori_listing,
        "details": {
            "title": "h1.s-title",
            "author": ".hero-section p.author",
            "description": "section.desc-box p.description",
            "cover": ".cover-wrap img@src",
            "chapters": {
                "list": "section.vol-grid > article.card",
                "name": "h3.card-title",
                "link": "a.stretched-link@href"}},
        "chapter": {"content": "main > article",
                    "title": "h1#book-title"}}))

SOURCES.append(source(
    "bundled-readhive", "ReadHive", "https://readhive.org", {
        "search": spec(
            "https://readhive.org/ajax", "", "title", "url",
            cover="thumb", method="POST",
            body="action=search&query={query}",
            jsonPath="data",
            jsonCoverTemplate="https://readhive.org{value}"),
        "popular": spec(
            "https://readhive.org/#popular",
            "div.swiper-slide.w-32", "h6", "a@href",
            cover="img@src"),
        "latest": spec(
            "https://readhive.org/#latest",
            "div.flex.flex-col.px-2.mb-4", "a.text-lg",
            "a.text-lg@href", cover="img@src"),
        "details": {
            "title": "h1", "description": "h2 + div",
            "chapters": {
                "list": "a.bg-accent", "name": "span.ml-1",
                "link": "@href", "date": "span.text-xs",
                "reverse": True}},
        "chapter": {"content": "div.prose"}}))

SOURCES.append(source(
    "bundled-woopread", "WoopRead", "https://woopread.com", {
        "extraDomains": ["imgcdn.woopread.com"],
        "search": spec(
            "https://woopread.com/api/search?q={query}",
            "", "title", "slug", cover="cover",
            jsonPath="novels",
            jsonLinkTemplate=
                "https://woopread.com/series/{value}"),
        "popular": spec(
            "https://woopread.com/api/novels"
            "?page={page}&limit=100",
            "", "title", "slug", cover="cover",
            author="author", jsonPath="novels",
            jsonLinkTemplate=
                "https://woopread.com/series/{value}",
            jsonSortField="views"),
        "latest": spec(
            "https://woopread.com/updates?page={page}",
            "li.group",
            "a[href^='/series/']:not([aria-hidden])",
            "a[href^='/series/']:not([aria-hidden])@href",
            cover="img@src",
            linkPattern="/series/[^/]+$"),
        "details": {
            "title": "h1",
            "description": "#novel-description-content",
            "chapters": {
                "list": "a[href*='/chapter-']",
                "name": "@text", "link": "@href",
                "jsonPath": "3.chapters",
                "jsonNameField": "title",
                "jsonLinkField": "slug",
                "jsonLinkTemplate":
                    "https://woopread.com/series/"
                    "{bookSlug}/{value}"}},
        "chapter": {"content": "main"}}))


# ── 1.9.8 NovelArchive override: Popular hung loading
# (60s budget inflated plain road); Latest title selector
# hit empty cover link first. Plain API live 2026-12-24:
# Popular 24 rows, Search 24, home Latest 4 true rows.
archive_listing = spec(
    "https://novelarchive.st/api/novels?page={page}&limit=24",
    "", "title", "id", cover="cover_url", author="author",
    jsonPath="novels",
    jsonLinkTemplate="https://novelarchive.st/api/novels/{value}")
SOURCES.append(source(
    "bundled-novelarchive", "NovelArchive",
    "https://novelarchive.st", {
        "backupHosts": ["novelarchive.cc"],
        "renderBudgetMs": 20000,
        "search": dict(archive_listing, url=
            "https://novelarchive.st/api/novels"
            "?search={query}&page={page}"),
        "popular": archive_listing,
        "latest": spec(
            "https://novelarchive.st/",
            "#home-latest-updates > article",
            "a.font-bold@text", "a.font-bold@href",
            cover="img@src",
            linkRewritePattern=
                ".*/novel\\?id=([A-Za-z0-9]+).*",
            linkRewriteReplacement=
                "https://novelarchive.st/api/novels/$1"),
        "details": {
            "jsonCover": "cover_url",
            "chapters": {
                "list": "a", "name": "@text", "link": "@href",
                "jsonEndpointPath": "novel.chapter_names",
                "jsonLinkTemplate":
                    "https://novelarchive.st/api/novels/"
                    "{bookSlug}/chapters/{index}"}},
        "chapter": {
            "content": "body",
            "ajax": {
                "urlTemplate":
                    "https://novelarchive.st/api/novels/"
                    "{seg-3}/chapters/{seg-1}",
                "jsonContentPath": "chapter.content",
                "plainTextField": True}}}))


PACK = {
    "format": "xreader-provider-pack",
    "formatVersion": 2,
    "id": "xreader-sources",
    "version": 4,
    "baseEpoch": 14,
    "date": "2026-12-25",
    "sources": SOURCES,
}

if __name__ == "__main__":
    out = (pathlib.Path(__file__).parent
           / "src/main/assets/xreader-pack.json")
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(PACK, indent=1) + "\n")
    print(f"wrote {out} sources={len(SOURCES)}")
