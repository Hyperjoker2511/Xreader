package app.xreader.data.extension

import app.xreader.core.error.AppResult
import app.xreader.data.FakeTransport
import app.xreader.data.db.SourceType
import app.xreader.extensionapi.SourceBook
import app.xreader.ui.book.SynopsisHealPolicy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * 1.9.11 — owner proof round 2026-12-25:
 *  - AsiaNovel: Unlock WebView loads All Stories, session
 *    saved, native Popular retries empty. Owner
 *    correction: app build, not pack — Asia fix and the
 *    new sources (NovelDex/Cyrisia/Bunkobon back inbuilt,
 *    Xnovel back, MVLEMPYR new) ship inbuilt at
 *    definition version 15; Source Pack stays v3
 *    byte-identical and cannot overlay them.
 *  - BrightNovel: no synopsis on any details page. Its
 *    Inertia payload rides div#app[data-page]; the
 *    synopsis ladder scanned script tags only.
 *  - Details UI: Editorial face hid the synopsis section
 *    entirely when blank (no option); blank stored
 *    synopses now heal once per process on open.
 */
class Fix1911AsiaBrightSynopsisTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun shippedPack(): ProviderPack {
        val candidates = listOf(
            "../sourcepack/src/main/assets/xreader-pack.json",
            "sourcepack/src/main/assets/xreader-pack.json"
        )
        val file = candidates.map { java.io.File(it) }
            .first { it.isFile }
        val parsed = ProviderPackCodec.parse(file.readText())
        assertTrue(parsed is AppResult.Ok)
        return (parsed as AppResult.Ok).value
    }

    @Test
    fun appOnlyAsiaAndNewSourcesInbuiltPackV3Unchanged() {
        // Owner correction: fixes/new sources in the APP
        // build, no pack delivery. Pack stays v3 exactly;
        // legacy pack cannot overlay version-15 inbuilt.
        val pack = shippedPack()
        assertEquals(3, pack.version)
        assertEquals(17, pack.sources.size)
        assertTrue(
            pack.sources.all { it.definitionVersion == 0 }
        )
        val inbuilt = BundledDefaults.configs()
            .associateBy { it.id }
        for (id in listOf(
            "bundled-asianovel", "bundled-noveldex",
            "bundled-cyrisia", "bundled-bunkobon",
            "bundled-xnovel", "bundled-mvlempyr",
            "bundled-brightnovel", "bundled-novelfire"
        )) {
            val config = inbuilt[id]
                ?: error("$id must be inbuilt")
            assertTrue(
                "$id contract: " +
                    SourceIsolation.contractViolations(config),
                SourceIsolation.contractViolations(config)
                    .isEmpty()
            )
        }
        // Versions as promoted since (1.9.12 seven,
        // 1.9.13 Cyrisia/MV): each at least the 1.9.11
        // version-15 floor, legacy pack v3 still cannot
        // overlay any of them.
        for (id in listOf(
            "asianovel", "noveldex", "cyrisia",
            "bunkobon", "xnovel", "mvlempyr"
        )) {
            assertTrue(
                "$id version at least 15",
                (SourceIsolation.inbuiltDefinitionVersion(id)
                    ?: 0) >= 15
            )
            assertFalse(
                "legacy pack v3 must not overlay $id",
                SourceIsolation.packOverrideApplies(id, 0, 14)
            )
        }
        val asia = inbuilt.getValue("bundled-asianovel")
        // 1.9.12: render-first (clearance bound to the
        // WebView TLS/UA), chained card/anchor rows.
        assertTrue(
            "render-first since 1.9.12",
            asia.needsRendering
        )
        assertTrue(
            "a[href*='/story/']" in asia.popular!!.results
        )
        assertEquals(
            "/story/[^/]+$", asia.popular!!.linkPattern
        )
        assertTrue(asia.popular!!.url != asia.latest!!.url)
        // NovelFire checked: still inbuilt, not removed.
        assertTrue(inbuilt.containsKey("bundled-novelfire"))
        assertFalse(
            BundledDefaults.RETIRED_BUNDLED_PACKAGE_IDS
                .contains("bundled.bundled-novelfire")
        )
    }

    @Test
    fun asiaAnchorRowsParseNewTemplateCards() = runBlocking {
        val asia = BundledDefaults.configs().single {
            it.id == "bundled-asianovel"
        }
        val html = """
            <html><body>
            <h1>All Stories</h1><p>1,970 results</p>
            <a href="/story/3897/"><img src="/covers/a.jpg">
              <div>Red String Cage</div><span>17</span></a>
            <a href="/story/3862/"><img data-src="/covers/b.jpg">
              <div>The Widower Counterattack</div></a>
            <a href="/genre/romance/">Romance</a>
            <ul><li class="card _story">
              <h3 class="card__title"><a href="/story/1111/">Old Card Book</a></h3>
              <img src="/covers/old.jpg">
            </li></ul>
            </body></html>
        """.trimIndent()
        val transport = FakeTransport { FakeTransport.ok(html) }
        val context = testContext(
            transport, tmp.newFolder(),
            permissions = ExtensionPermissions(
                domains = listOf("www.asianovel.net")
            )
        )
        // 1.9.12 chained rows are first-match-wins: the
        // li.card._story arm matches first, so the old
        // template card is the row read (anchor arm is
        // the fallback when no card exists). Read rows
        // directly — the render road is device-only.
        val doc = org.jsoup.Jsoup.parse(
            html, "https://www.asianovel.net/stories/"
        )
        val page = DeclarativeSource(asia, context)
            .readListingRows(
                doc, asia.popular!!,
                "https://www.asianovel.net/stories/"
            )
        assertEquals(1, page.books.size)
        assertTrue(page.books[0].id.contains("/story/1111"))
        assertTrue(page.books[0].title.contains("Old Card"))
    }

    @Test
    fun brightSynopsisReadFromDataPagePayload() = runBlocking {
        val bright = BundledDefaults.configs().single {
            it.id == "bundled-brightnovel"
        }
        val synopsis = "Gu Wenyue was the youngest son of the " +
            "prestigious Gu family, an elegant and refined " +
            "young gentleman who transmigrated into a modern " +
            "fictional novel and became a cannon-fodder fake " +
            "young master sharing his name."
        val longer = "A recommended book with a much longer " +
            "description that must never win over the opened " +
            "series own synopsis, however long and detailed " +
            "and tempting it is for a longest-candidate scan."
        val payload = """{"component":"Series/Show","props":{"series":{"title":"Salted Fish","description":"$synopsis"},"recommended":[{"title":"Other","description":"$longer$longer"}]}}"""
        val escaped = payload.replace("\"", "&quot;")
        val html = "<html><head><title>Salted Fish</title>" +
            "<meta name=\"description\" content=\"Read Salted " +
            "Fish online free, updated chapters daily here.\">" +
            "</head><body><div id=\"app\" data-page=\"$escaped\">" +
            "</div></body></html>"
        val transport = FakeTransport { FakeTransport.ok(html) }
        val context = testContext(
            transport, tmp.newFolder(),
            permissions = ExtensionPermissions(
                domains = listOf("supernovanovels.com")
            )
        )
        val details = DeclarativeSource(bright, context).details(
            SourceBook(
                id = "https://supernovanovels.com/series/salted-fish",
                title = "Salted Fish"
            )
        )
        assertEquals(synopsis, details.description)
    }

    @Test
    fun synopsisHealPolicyOncePerBook() {
        SynopsisHealPolicy.resetForTest()
        assertTrue(
            SynopsisHealPolicy.shouldHeal(
                SourceType.EXTENSION, "", 12
            )
        )
        assertFalse(
            SynopsisHealPolicy.shouldHeal(
                SourceType.EXTENSION, "A real synopsis.", 12
            )
        )
        assertFalse(
            SynopsisHealPolicy.shouldHeal(
                SourceType.EXTENSION, "", 0
            )
        )
        assertFalse(
            SynopsisHealPolicy.shouldHeal(
                SourceType.LOCAL_FILE, "", 12
            )
        )
        assertTrue(SynopsisHealPolicy.claim(42L))
        assertFalse(SynopsisHealPolicy.claim(42L))
        assertTrue(SynopsisHealPolicy.claim(43L))
        SynopsisHealPolicy.resetForTest()
    }
}
