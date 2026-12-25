package app.xreader.data.extension

import app.xreader.core.error.AppResult
import app.xreader.data.FakeExtensionRepoDao
import app.xreader.data.FakeInstalledExtensionDao
import app.xreader.data.FakeTransport
import app.xreader.di.DeclarativeCoverClaim
import app.xreader.extensionapi.SourceBook
import app.xreader.ui.sources.CatalogMode
import app.xreader.ui.sources.CatalogueCopy
import app.xreader.ui.sources.CatalogueListingCache
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * 1.9.13 — diagnosis order 2026-12-25, one by one:
 * 1 engine supportsLatest identity + stale honesty,
 * 2 BrightNovel plain-first trending/updated,
 * 3 Cyrisia lighter roads + cover v= + ch-data,
 * 4 MVLEMPYR local-filter search + powmod tag,
 * 5 Empire cover claim (challenge-capable route),
 * 6 Xnovel stored-row refresh self-heal,
 * 7 AsiaNovel page-shape classification evidence.
 * Fixtures are the live shapes probed 2026-12-25.
 */
class Fix1913DiagOrderTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun config(id: String): DeclarativeConfig =
        BundledDefaults.configs().single { it.id == id }

    private fun source(
        config: DeclarativeConfig,
        transport: FakeTransport,
        domains: List<String>
    ): DeclarativeSource = DeclarativeSource(
        config,
        testContext(
            transport, tmp.newFolder(),
            permissions = ExtensionPermissions(domains = domains)
        )
    )

    // ── 1. engine identity + stale honesty ─────────────

    @Test
    fun supportsLatestUsesSortAndLocalFilterIdentity() {
        val cyrisia = config("bundled-cyrisia")
        val shelf = cyrisia.popular!!
        val transport = FakeTransport { FakeTransport.ok("{}") }
        // Same URL, different sort = two real tabs.
        val sorted = cyrisia.copy(
            popular = shelf,
            latest = shelf.copy(jsonSortField = "updated")
        )
        assertTrue(
            source(sorted, transport, listOf("cyrisia.com"))
                .supportsLatest
        )
        assertTrue(
            SourceIsolation.contractViolations(sorted).isEmpty()
        )
        // Same URL, local-filter reading differs = two tabs.
        val filtered = cyrisia.copy(
            popular = shelf,
            latest = shelf.copy(localFilter = true)
        )
        assertTrue(
            source(filtered, transport, listOf("cyrisia.com"))
                .supportsLatest
        )
        // Truly identical = one honest tab, contract flags it.
        val twin = cyrisia.copy(popular = shelf, latest = shelf)
        assertFalse(
            source(twin, transport, listOf("cyrisia.com"))
                .supportsLatest
        )
        assertTrue(
            SourceIsolation.contractViolations(twin)
                .any { "same list" in it }
        )
    }

    @Test
    fun staleNoticeIsPlainAndCacheKeyKeepsModesApart() {
        val latest = CatalogueCopy.staleNotice(CatalogMode.LATEST)
        assertTrue("last Latest list" in latest)
        assertTrue("may not be the newest" in latest)
        val popularKey = CatalogueListingCache.key(
            7L, "bundled-xnovel", CatalogMode.POPULAR, ""
        )
        val latestKey = CatalogueListingCache.key(
            7L, "bundled-xnovel", CatalogMode.LATEST, ""
        )
        assertTrue(popularKey != latestKey)
    }

    @Test
    fun novelArchiveDropsSixtySecondBudget() {
        val archive = config("bundled-novelarchive")
        assertNull(archive.renderBudgetMs)
        assertEquals(
            15,
            SourceIsolation.inbuiltDefinitionVersion("novelarchive")
        )
        assertTrue(archive.latest!!.url == "https://novelarchive.st/")
    }

    // ── 2. BrightNovel plain-first ─────────────────────

    @Test
    fun brightNovelPlainFirstTrendingUpdatedNoSignIn() {
        val bright = config("bundled-brightnovel")
        assertFalse(bright.needsRendering)
        assertNull(bright.renderBudgetMs)
        assertFalse(bright.signInNeeded)
        assertTrue("sort=trending" in bright.popular!!.url)
        assertTrue("sort=updated" in bright.latest!!.url)
        assertEquals(
            15,
            SourceIsolation.inbuiltDefinitionVersion("brightnovel")
        )
    }

    // ── 3. Cyrisia lighter roads ───────────────────────

    @Test
    fun cyrisiaPopularLatestSearchAndCoverV() = runBlocking {
        val cyrisia = config("bundled-cyrisia")
        assertEquals(
            17, SourceIsolation.inbuiltDefinitionVersion("cyrisia")
        )
        assertTrue("trending-month" in cyrisia.popular!!.url)
        assertTrue("recent?type=webnovel" in cyrisia.latest!!.url)
        assertTrue(cyrisia.search!!.localFilter)
        assertTrue("/api/titles" in cyrisia.search!!.url)
        val transport = FakeTransport { request ->
            when {
                "trending-month" in request.url -> FakeTransport.ok(
                    """{"ok":true,"trending":[{"series_name":"Shadow Slave","views":45483},{"series_name":"Overgeared","views":10}]}"""
                )
                "recent" in request.url -> FakeTransport.ok(
                    """{"ok":true,"series":[{"name":"Warhammer 40K: The Weight of Gold","cover_volume":"00001 - Chapter 1: The Weight of Gold I.txt"}]}"""
                )
                "titles" in request.url -> FakeTransport.ok(
                    """[["Shadow Slave",0],["Overgeared (Web Novel)",0]]"""
                )
                else -> FakeTransport.ok("{}")
            }
        }
        val src = source(cyrisia, transport, listOf("cyrisia.com"))
        assertTrue(src.supportsPopular)
        assertTrue(src.supportsLatest)
        val popular = src.popular(1)
        assertEquals(2, popular.books.size)
        assertEquals("Shadow Slave", popular.books[0].title)
        // Trending carries no cover_volume: no half-built
        // cover URL (it would 404 without v=).
        assertNull(popular.books[0].coverUrl)
        val latest = src.latest(1)
        assertEquals(1, latest.books.size)
        val cover = latest.books[0].coverUrl ?: ""
        assertTrue(cover.startsWith("https://cyrisia.com/api/cover?"))
        assertTrue("series=Warhammer%2040K" in cover)
        assertTrue("&v=00001%20-%20Chapter%201" in cover)
        val hits = src.search("shadow", 1)
        assertEquals(1, hits.books.size)
        assertEquals("Shadow Slave", hits.books[0].title)
    }

    @Test
    fun cyrisiaChaptersFromChDataTuples() = runBlocking {
        val cyrisia = config("bundled-cyrisia")
        val html = """
            <html><head>
            <meta property="og:description" content="A synopsis.">
            <meta property="og:image" content="https://cyrisia.com/api/cover?series=Shadow%20Slave&amp;v=00001.txt">
            </head><body><h1>Shadow Slave</h1>
            <a href="/read/Shadow%20Slave/00001%20-%20Chapter%201%3A%20Nightmare%20Begins.txt">First</a>
            <a href="/read/Shadow%20Slave/00003%20-%20Chapter%203%3A%20Third.txt">Last</a>
            <script id="ch-data" type="application/json">
            {"series":"Shadow Slave","rows":[["00001 - Chapter 1: Nightmare Begins.txt","Chapter 1: Nightmare Begins","Feb 22, 2023"],["00002 - Chapter 2: Slave Caravan.txt","Chapter 2: Slave Caravan","Feb 22, 2023"],["00003 - Chapter 3: Third.txt","Chapter 3: Third","Feb 23, 2023"]]}
            </script>
            </body></html>
        """.trimIndent()
        val transport = FakeTransport { FakeTransport.ok(html) }
        val src = source(cyrisia, transport, listOf("cyrisia.com"))
        val chapters = src.chapters(
            SourceBook(
                id = "https://cyrisia.com/series/Shadow%20Slave",
                title = "Shadow Slave"
            )
        )
        assertEquals(
            listOf(
                "Chapter 1: Nightmare Begins",
                "Chapter 2: Slave Caravan",
                "Chapter 3: Third"
            ),
            chapters.map { it.name }
        )
        assertTrue(
            chapters[1].id ==
                "https://cyrisia.com/read/Shadow%20Slave/" +
                "00002%20-%20Chapter%202%3A%20Slave%20Caravan.txt"
        )
        assertEquals("Feb 22, 2023", chapters[0].dateText)
    }

    // ── 4. MVLEMPYR search + powmod chapters ───────────

    @Test
    fun mvlempyrPowmodPlaceholderExpands() {
        val pagination = ChapterListPagination(
            urlTemplate = "https://example.test/posts" +
                "?tags={powmod:7:bookId:1999999997}&page={page}",
            bookIdPattern = "(\\d+)",
            jsonArrayPath = "",
            pageSize = 500
        )
        assertEquals(
            "https://example.test/posts?tags=1515971392&page=2",
            pagination.endpointFor("5001", 2)
        )
        // Non-numeric id: placeholder stands, never a guess.
        assertTrue(
            "{powmod:" in pagination.endpointFor("abc", 1)
        )
    }

    @Test
    fun mvlempyrLocalFilterSearchAndPowmodChapters() = runBlocking {
        val mv = config("bundled-mvlempyr")
        assertEquals(
            17, SourceIsolation.inbuiltDefinitionVersion("mvlempyr")
        )
        assertTrue("localFilter", mv.search!!.localFilter)
        assertTrue("per_page", "per_page=15000" in mv.search!!.url)
        assertFalse("search=" in mv.search!!.url)
        val catalogue = """
            [{"name":"Shadow Slave","slug":"shadow-slave","novel-code":5001},
             {"name":"The Game Became Reality","slug":"the-game","novel-code":14970}]
        """.trimIndent()
        val bookPage = """
            <html><body><h1 class="novel-title">Shadow Slave</h1>
            <div class="synopsis">Synopsis.</div>
            <div id="novel-code">5001</div>
            <a href="/chapter/5001-1">Chapter 1</a>
            </body></html>
        """.trimIndent()
        val posts = """
            [{"date":"2025-06-26T03:05:43","link":"https://chap.heliosarchive.online/chapter/5001-1","acf":{"novel_code":5001,"chapter_number":1,"ch_name":"Chapter 1: Nightmare Begins"}},
             {"date":"2025-06-26T03:05:53","link":"https://chap.heliosarchive.online/chapter/5001-2","acf":{"novel_code":5001,"chapter_number":2,"ch_name":"Chapter 2: Slave Caravan"}}]
        """.trimIndent()
        val transport = FakeTransport { request ->
            when {
                "mvl-novels" in request.url ->
                    FakeTransport.ok(catalogue)
                "/wp-json/wp/v2/posts" in request.url ->
                    if ("page=1" in request.url) {
                        FakeTransport.ok(posts)
                    } else {
                        FakeTransport.ok("[]")
                    }
                else -> FakeTransport.ok(bookPage)
            }
        }
        val src = source(
            mv, transport,
            listOf(
                "www.mvlempyr.com", "chap.heliosarchive.online",
                "assets.mvlempyr.app"
            )
        )
        val hits = src.search("shadow", 1)
        assertEquals(1, hits.books.size)
        assertEquals("Shadow Slave", hits.books[0].title)
        val pagination = mv.details.chapters.pagination
        assertTrue("pagination declared", pagination != null)
        assertEquals(
            "5001", pagination!!.bookIdIn(bookPage)
        )
        // The walk runs the pattern over Jsoup's
        // pretty-printed outerHtml, not the raw page.
        assertEquals(
            "5001",
            pagination.bookIdIn(
                org.jsoup.Jsoup.parse(bookPage).outerHtml()
            )
        )
        val chapters = src.chapters(
            SourceBook(
                id = "https://www.mvlempyr.com/novel/shadow-slave",
                title = "Shadow Slave"
            )
        )
        assertTrue(
            "chapters read: " + chapters.map { it.name },
            chapters.isNotEmpty()
        )
        assertTrue(
            "powmod posts request; saw " +
                transport.requests.map { it.url },
            transport.requests.any {
                "tags=1515971392" in it.url
            }
        )
        assertEquals(
            listOf(
                "Chapter 1: Nightmare Begins",
                "Chapter 2: Slave Caravan"
            ),
            chapters.map { it.name }
        )
        assertEquals(
            "https://www.mvlempyr.com/chapter/5001-2",
            chapters[1].id
        )
    }

    // ── 5. Empire cover claim ──────────────────────────

    @Test
    fun empireCoversClaimChallengeRouteBareAndWww() {
        DeclarativeImageBridge.clearForTest()
        try {
            val empire = config("bundled-empirenovel")
            assertTrue(empire.needsRendering)
            DeclarativeImageBridge.registerWalledHost(empire.baseUrl)
            empire.extraDomains.forEach {
                DeclarativeImageBridge.registerWalledHost(it)
            }
            assertTrue(
                DeclarativeCoverClaim.claims(
                    "https://www.empirenovel.com/covers/a.jpg"
                )
            )
            assertTrue(
                DeclarativeCoverClaim.claims(
                    "https://empirenovel.com/covers/a.jpg"
                )
            )
            // A registered exact URL claims even on a CDN host.
            DeclarativeImageBridge.register(
                "https://cdn.example.test/empire/a.jpg"
            )
            assertTrue(
                DeclarativeCoverClaim.claims(
                    "https://cdn.example.test/empire/a.jpg"
                )
            )
            assertFalse(
                DeclarativeCoverClaim.claims(
                    "https://cdn.example.test/other/b.jpg"
                )
            )
        } finally {
            DeclarativeImageBridge.clearForTest()
        }
    }

    // ── 6. Xnovel stored-row self-heal ─────────────────

    @Test
    fun xnovelStaleStoredRowHealsDespiteCurrentStamp() = runBlocking {
        val store = ExtensionStore(tmp.newFolder())
        val extDao = FakeInstalledExtensionDao()
        val repoDao = FakeExtensionRepoDao()
        val sessionStore = SessionStore(testVault())
        val transport = FakeTransport {
            AppResult.Ok(FakeTransport.response(404, ""))
        }
        val service = ExtensionService(
            extDao, store,
            HostContextFactory(store, sessionStore, transport),
            FakeDexLoader()
        ) { FakeJsRuntime() }
        val manager = RepoManager(
            repoDao, extDao, store, transport, service, sessionStore
        )
        manager.installBundledDefaults()
        val shipped = config("bundled-xnovel")
        val shippedFingerprint =
            DeclarativeFingerprints.of(listOf(shipped))
        val row = extDao.getByPackageId("bundled.bundled-xnovel")
            ?: throw AssertionError("no xnovel row")
        assertEquals(shippedFingerprint, row.sha256)
        // The stale shape: definition file + row fingerprint
        // carry an OLD definition, stamp stays current.
        val stale = shipped.copy(
            popular = shipped.latest,
            latest = shipped.latest
        )
        val staleFingerprint =
            DeclarativeFingerprints.of(listOf(stale))
        store.writeText(
            store.definitionFile("bundled.bundled-xnovel"),
            DeclarativeFingerprints.encode(listOf(stale))
        )
        extDao.update(row.copy(sha256 = staleFingerprint))
        manager.installBundledDefaults()
        val healed = extDao.getByPackageId("bundled.bundled-xnovel")
            ?: throw AssertionError("xnovel row gone")
        assertEquals(shippedFingerprint, healed.sha256)
        val storedText = store.readText(
            store.definitionFile("bundled.bundled-xnovel")
        ) ?: throw AssertionError("definition file gone")
        assertEquals(
            shippedFingerprint,
            DeclarativeFingerprints.of(
                DeclarativeFingerprints.decode(storedText)
            )
        )
        // Xnovel definition itself untouched this round.
        assertEquals(
            15, SourceIsolation.inbuiltDefinitionVersion("xnovel")
        )
        assertEquals(
            15, SourceIsolation.inbuiltDefinitionVersion("noveldex")
        )
    }

    // ── 7. Asia page-shape classification ──────────────

    @Test
    fun pageShapeClassificationNamesTheWallClass() {
        assertEquals(
            "challenge",
            PageShape(
                sessionKey = "k", status = 403,
                markers = listOf("just a moment"), rows = 0,
                bodyBytes = 5_000, anchorCount = 2,
                // 1.9.14: structural proof, not markers.
                structuralChallenge = true
            ).classification()
        )
        assertEquals(
            "content-zero-rows",
            PageShape(
                sessionKey = "k", status = 200, rows = 0,
                bodyBytes = 250_000, anchorCount = 120
            ).classification()
        )
        assertEquals(
            "shell-or-empty",
            PageShape(
                sessionKey = "k", status = 200, rows = 0,
                bodyBytes = 3_000, anchorCount = 1
            ).classification()
        )
        assertEquals(
            "content",
            PageShape(
                sessionKey = "k", status = 200, rows = 20,
                bodyBytes = 250_000, anchorCount = 120
            ).classification()
        )
        assertEquals(
            3,
            PageShapeLog.anchorCountIn(
                "<a href=\"/x\">1</a><A HREF=\"/y\">2</A>" +
                    "<a href=\"/z\">3</a>"
            )
        )
        // Asia definition untouched: evidence only.
        val asia = config("bundled-asianovel")
        assertTrue(asia.needsRendering)
        assertEquals(
            16, SourceIsolation.inbuiltDefinitionVersion("asianovel")
        )
    }
}
