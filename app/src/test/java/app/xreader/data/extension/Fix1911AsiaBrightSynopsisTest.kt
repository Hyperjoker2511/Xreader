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
 *    saved, native Popular retries empty. Pack v4 changes
 *    Asia only (definitionVersion 15, plain road first,
 *    story-anchor rows); every other pack source stays
 *    byte-identical to v3 (hash-checked at build time).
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
    fun packV4AsiaOnlyDefinitionVersion15PlainFirstAnchors() {
        val pack = shippedPack()
        assertEquals(4, pack.version)
        assertEquals(17, pack.sources.size)
        val asia = pack.sources.single {
            it.id == "bundled-asianovel"
        }
        assertEquals(15, asia.definitionVersion)
        assertFalse(
            "plain road first; escalation still renders",
            asia.config.needsRendering
        )
        val popular = asia.config.popular!!
        // Anchor rows only: chained selectors are
        // first-match-wins, one old card would block a
        // fallback chain (fresh-review catch).
        assertEquals("a[href*='/story/']", popular.results)
        assertEquals("/story/[^/]+$", popular.linkPattern)
        assertTrue(
            asia.config.renderWaitSelector!!
                .contains("a[href*='/story/']")
        )
        // Popular and Latest stay different lists.
        assertTrue(
            popular.url != asia.config.latest!!.url
        )
        // No other source declares a definition version:
        // Asia is the only changed definition in v4.
        assertTrue(
            pack.sources.filter { it.id != "bundled-asianovel" }
                .all { it.definitionVersion == 0 }
        )
        // BrightNovel definition untouched by the pack:
        // its synopsis fix is the app payload ladder.
        val bright = pack.sources.single {
            it.id == "bundled-brightnovel"
        }
        assertEquals(0, bright.definitionVersion)
    }

    @Test
    fun asiaAnchorRowsParseNewTemplateCards() = runBlocking {
        val pack = shippedPack()
        val asia = pack.sources.single {
            it.id == "bundled-asianovel"
        }.config
        val html = """
            <html><body>
            <h1>All Stories</h1><p>1,970 results</p>
            <a href="/story/3897/"><img src="/covers/a.jpg">
              <div>Red String Cage</div><span>17</span></a>
            <a href="/story/3862/"><img data-src="/covers/b.jpg">
              <div>The Widower Counterattack</div></a>
            <a href="/genre/romance/">Romance</a>
            <ul><li class="card _story">
              <a href="/story/1111/">Old Card Book</a>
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
        val page = DeclarativeSource(asia, context).popular(1)
        assertEquals(3, page.books.size)
        assertTrue(
            page.books.all { it.id.contains("/story/") }
        )
        assertTrue(page.books.all { it.title.isNotBlank() })
        assertEquals(
            2, page.books.count { it.coverUrl != null }
        )
        assertTrue(
            page.books.any { it.title.contains("Old Card") }
        )
    }

    @Test
    fun brightSynopsisReadFromDataPagePayload() = runBlocking {
        val pack = shippedPack()
        val bright = pack.sources.single {
            it.id == "bundled-brightnovel"
        }.config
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
