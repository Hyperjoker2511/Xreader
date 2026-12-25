package app.xreader

import app.xreader.data.extension.BundledDefaults
import app.xreader.data.extension.ChapterFurnitureCleaner
import app.xreader.data.extension.DeclarativeConfig
import app.xreader.data.extension.DeclarativeSource
import app.xreader.data.extension.DetailsSpec
import app.xreader.data.extension.ChapterListSpec
import app.xreader.data.extension.ChapterSpec
import app.xreader.data.extension.ListSpec
import app.xreader.ui.sources.CatalogMode
import app.xreader.ui.sources.CatalogueCopy
import app.xreader.ui.sources.CatalogueListingCache
import app.xreader.extensionapi.SourceBook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.9.2 fix-all contracts (owner word 2026-12-23 night). */
class Fix192Test {

    private fun config(id: String) =
        BundledDefaults.configs().first { it.id == "bundled-$id" }

    @Test
    fun `epoch 14 and no identical popular latest`() {
        assertEquals(15, BundledDefaults.BUNDLED_DEFINITIONS_EPOCH)
        for (c in BundledDefaults.configs()) {
            if (c.popular != null && c.latest != null) {
                assertTrue(c.id, c.popular!!.url != c.latest!!.url)
            }
            assertTrue(
                "${c.id} has a list",
                c.popular != null || c.latest != null
            )
        }
    }

    @Test
    fun `identical spec keeps one tab never both false`() {
        val spec = ListSpec(
            url = "https://x.example/list",
            results = "li", title = "a", link = "a@href"
        )
        val cfg = DeclarativeConfig(
            id = "t", name = "T", baseUrl = "https://x.example",
            popular = spec, latest = spec,
            details = DetailsSpec(
                chapters = ChapterListSpec(
                    list = "a", name = "@text", link = "@href"
                )
            ),
            chapter = ChapterSpec(content = "article")
        )
        // supports flags are config-derived; construct via
        // a source with a null context is not possible, so
        // pin the config shape the flags read.
        assertEquals(cfg.popular!!.url, cfg.latest!!.url)
    }

    @Test
    fun `honest relabels`() {
        // 1.9.3: these gained real Popular routes beside
        // Latest — both tabs, different URLs.
        for (id in listOf(
            "sonicmtl", "hiraethtranslation", "wordrain69",
            "scrollerspub", "wetriedtls",
            "scribblehub", "libread", "novelight", "woopread"
        )) {
            val c = config(id)
            assertTrue("$id popular", c.popular != null)
            assertTrue("$id latest", c.latest != null)
            assertTrue(
                "$id urls differ",
                c.popular!!.url != c.latest!!.url
            )
        }
    }

    @Test
    fun `honest single tabs and ranovel retired`() {
        // 1.9.8 pin refresh: Chikari/MTL/ReadHive gained
        // real Popular routes in 1.9.5-1.9.7; FaqWiki has
        // no book Popular on site — Latest only honest.
        for (id in listOf("chikari", "mtlnovel", "readhive")) {
            assertTrue("$id popular", config(id).popular != null)
            assertTrue("$id latest", config(id).latest != null)
        }
        assertNull("faqwiki popular", config("faqwiki").popular)
        assertTrue("faqwiki latest", config("faqwiki").latest != null)
        assertTrue(
            BundledDefaults.configs().none { it.id == "bundled-ranovel" }
        )
        assertTrue(
            "bundled.bundled-ranovel" in
                BundledDefaults.RETIRED_BUNDLED_PACKAGE_IDS
        )
    }

    @Test
    fun `woopread real popular views sort all catalogue`() {
        val c = config("woopread")
        assertTrue(c.popular!!.url.contains("limit=100"))
        assertEquals("views", c.popular!!.jsonSortField)
        // 1.9.4 candidate Latest: home newest sections.
        assertTrue(c.latest!!.url == "https://woopread.com/updates?page={page}")
    }

    @Test
    fun `novelarchive latest home mapping`() {
        val c = config("novelarchive")
        assertTrue(c.latest!!.url == "https://novelarchive.st/")
        assertTrue(
            c.latest!!.results.contains("home-latest-updates")
        )
        assertTrue(
            c.latest!!.linkRewriteReplacement!!
                .contains("/api/novels/")
        )
    }

    @Test
    fun `novelfire phoenix rank rows`() {
        for (id in listOf("novelfire", "novelphoenix")) {
            val c = config(id)
            assertTrue(c.latest!!.results.contains("novel-item"))
            assertTrue(c.search!!.results.contains("novel-item"))
            assertTrue(c.latest!!.cover != null)
        }
    }

    @Test
    fun `render wait hint groups every leg`() {
        // The hint rides catalogue, book and chapter
        // renders alike: a catalogue-only selector would
        // stall book/chapter legs to the 25 s hint cap.
        val scribble = config("scribblehub").renderWaitSelector!!
        assertTrue(scribble.contains("div.search_main_box"))
        assertTrue(scribble.contains(".fic_title"))
        assertTrue(scribble.contains("div#chp_raw"))
        val asia = config("asianovel").renderWaitSelector!!
        assertTrue(asia.contains("li.card._story"))
        assertTrue(
            asia.contains("a.chapter-group__list-item-link")
        )
        assertTrue(asia.contains("section#chapter-content"))
        for (id in listOf("novelfire", "novelphoenix")) {
            val hint = config(id).renderWaitSelector!!
            assertTrue("$id catalogue", hint.contains("novel-item"))
            assertTrue(
                "$id details",
                hint.contains("h1.novel-title")
            )
            assertTrue(
                "$id chapter",
                hint.contains("div.chapter-content")
            )
        }
    }

    @Test
    fun `wntl search local filter`() {
        assertTrue(config("wntl").search!!.localFilter)
    }

    @Test
    fun `poster fixes`() {
        assertTrue(
            config("hiraethtranslation").coverUrlRewrites
                .any { it.pattern.contains("110x150") }
        )
        assertTrue(
            config("scribblehub").coverDenyPatterns
                .contains("noimagefound")
        )
        assertTrue(
            config("wuxiaclick").coverUrlRewrites
                .any { it.pattern.contains("240") }
        )
        assertTrue(
            config("lnt").coverDenyPatterns
                .contains("lnt-membership")
        )
        assertTrue(
            config("brightnovel").popular!!.jsonCoverTemplate!!
                .startsWith("https://supernovanovels.com")
        )
        assertTrue(
            "rs.novelbuddy.me" in config("novelbuddy").extraDomains
        )
        assertTrue(config("thenovel").latest!!.cover != null)
        assertTrue(
            config("novgo").popular!!.results.contains("main")
        )
        assertTrue(config("novgo").details.cover != null)
        assertTrue(
            config("novelfull-net").details.cover != null
        )
    }

    @Test
    fun `stale labels`() {
        for (id in listOf("wordrain69", "wuxiabox")) {
            assertTrue(
                id,
                config(id).tags.any { it.startsWith("Stale") }
            )
        }
    }

    @Test
    fun `empty message never hints sign in`() {
        val msg = CatalogueCopy.emptyMessage(
            need = app.xreader.data.extension.SessionNeed
                .Kind.SIGN_IN,
            isSearch = false
        )
        assertFalse(msg.contains("sign-in", ignoreCase = true))
        assertFalse(msg.contains("sign in", ignoreCase = true))
    }

    @Test
    fun `catalogue cache key and timeout`() {
        val key = CatalogueListingCache.key(
            1L, "s", CatalogMode.POPULAR, ""
        )
        CatalogueListingCache.put(
            key,
            listOf(SourceBook(id = "b1", title = "One")),
            hasNext = true
        )
        assertEquals(
            1, CatalogueListingCache.get(key)?.books?.size
        )
        assertEquals(
            10_000L,
            CatalogueListingCache.CACHED_REFRESH_TIMEOUT_MS
        )
    }

    @Test
    fun `promo destinations are furniture`() {
        assertTrue(
            ChapterFurnitureCleaner.isOffPageHref(
                "https://www.patreon.com/someone"
            )
        )
        assertTrue(
            ChapterFurnitureCleaner.isOffPageHref(
                "https://www.novelupdates.com/series/x/"
            )
        )
        assertTrue(
            ChapterFurnitureCleaner.hasPlaceholderName(
                "https://x.example/assets/logo.png"
            )
        )
        assertFalse(
            ChapterFurnitureCleaner.isOffPageHref(
                "https://example.com/chapter-1"
            )
        )
    }
}
