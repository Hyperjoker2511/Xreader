package app.xreader.data.extension

import app.xreader.core.error.AppResult
import app.xreader.data.prefs.PerfTier
import app.xreader.extensionapi.HostHttp
import app.xreader.extensionapi.HostLog
import app.xreader.extensionapi.HostResponse
import app.xreader.extensionapi.HostStore
import app.xreader.extensionapi.SourceContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.9.8 engine contracts: pack base-epoch precedence
 * documents, the zero-row catalogue render rescue, and
 * the wall/plain budget caps. Offline fakes only.
 */
class Fix198EngineTest {

    private fun config(
        renderWaitSelector: String? = "div.card"
    ): DeclarativeConfig {
        val cards = ListSpec(
            url = "https://novels.example/latest",
            results = "div.card",
            title = "a.t",
            link = "a.t@href",
            cover = "img@src"
        )
        return DeclarativeConfig(
            id = "fix198",
            name = "Fix198",
            baseUrl = "https://novels.example",
            renderWaitSelector = renderWaitSelector,
            renderBudgetMs = 60_000,
            search = cards.copy(
                url = "https://novels.example/search?q={query}"
            ),
            popular = cards.copy(
                url = "https://novels.example/popular"
            ),
            latest = cards,
            details = DetailsSpec(
                title = "h1",
                chapters = ChapterListSpec(
                    list = "li.ch a",
                    name = "@text",
                    link = "@href"
                )
            ),
            chapter = ChapterSpec(content = "div.text")
        )
    }

    private val botVariantPage = """
        <html><head><title>Latest</title></head><body>
        <nav><a href="/">Home</a><a href="/a">A</a>
        <a href="/b">B</a><a href="/c">C</a>
        <a href="/d">D</a><a href="/e">E</a></nav>
        <p>${"Catalogue furniture with plenty of plain text. ".repeat(8)}</p>
        </body></html>
    """.trimIndent()

    private val rowsPage = """
        <html><head><title>Latest</title></head><body>
        <div class="card"><a class="t" href="/book/one">One</a>
        <img src="/covers/one.jpg"/></div>
        <div class="card"><a class="t" href="/book/two">Two</a>
        <img src="/covers/two.jpg"/></div>
        </body></html>
    """.trimIndent()

    private class CountingHttp(
        private val plainBody: String,
        private val renderedBody: String
    ) : HostHttp {
        var plainCalls = 0
        var renderedCalls = 0

        override fun get(
            url: String,
            headers: Map<String, String>
        ): HostResponse {
            return if (RenderOnceRoad.isActive()) {
                renderedCalls++
                HostResponse(200, renderedBody, finalUrl = url)
            } else {
                plainCalls++
                HostResponse(200, plainBody, finalUrl = url)
            }
        }

        override fun post(
            url: String,
            body: String,
            contentType: String,
            headers: Map<String, String>
        ): HostResponse = get(url, headers)
    }

    private fun source(
        http: HostHttp,
        renderWaitSelector: String? = "div.card"
    ): DeclarativeSource {
        val context = object : SourceContext {
            override val http: HostHttp = http
            override val html = HostHtmlImpl()
            override val store = object : HostStore {
                private val map = mutableMapOf<String, String>()
                override fun get(key: String): String? = map[key]
                override fun put(key: String, value: String) {
                    map[key] = value
                }
                override fun remove(key: String) {
                    map.remove(key)
                }
            }
            override val log = object : HostLog {
                override fun log(message: String) = Unit
            }
        }
        return DeclarativeSource(config(renderWaitSelector), context)
    }

    @Test
    fun `zero row plain catalogue escalates to one render`() {
        val http = CountingHttp(botVariantPage, rowsPage)
        val page = source(http).latest(1)
        assertEquals(listOf("One", "Two"), page.books.map { it.title })
        assertEquals(1, http.plainCalls)
        assertEquals(1, http.renderedCalls)
    }

    @Test
    fun `rows on the plain road never render`() {
        val http = CountingHttp(rowsPage, botVariantPage)
        val page = source(http).latest(1)
        assertEquals(2, page.books.size)
        assertEquals(0, http.renderedCalls)
    }

    @Test
    fun `zero row search never renders`() {
        val http = CountingHttp(botVariantPage, rowsPage)
        val page = source(http).search("nothing-matches", 1)
        assertTrue(page.books.isEmpty())
        assertEquals(0, http.renderedCalls)
    }

    @Test
    fun `no render hint means no zero row rescue`() {
        val http = CountingHttp(botVariantPage, rowsPage)
        val page = source(http, renderWaitSelector = null).latest(1)
        assertTrue(page.books.isEmpty())
        assertEquals(0, http.renderedCalls)
    }

    @Test
    fun `overlay document carries base epoch, legacy reads zero`() {
        val raw = SourcePackCodec.encodeDocument(
            config(), baseEpoch = 14
        )
        val parsed = SourcePackCodec.parseDocument(raw, "fix198")
        assertEquals(14, parsed!!.baseEpoch)
        assertEquals("fix198", parsed.config.id)

        val legacy = DeclarativeFingerprints.encode(
            listOf(config())
        ).removeSurrounding("[", "]")
        val legacyParsed =
            SourcePackCodec.parseDocument(legacy, "fix198")
        assertEquals(0, legacyParsed!!.baseEpoch)

        val quoted = raw.replace(
            "\"baseEpoch\":14", "\"baseEpoch\":\"14\""
        )
        assertNull(SourcePackCodec.parseDocument(quoted, "fix198"))
    }

    @Test
    fun `pack codec reads base epoch and rejects quoted`() {
        val pack = """
            {"format":"xreader-provider-pack","formatVersion":2,
             "id":"xreader-sources","version":3,
             "date":"2026-12-24","baseEpoch":14,"sources":[]}
        """.trimIndent()
        val parsed = ProviderPackCodec.parse(pack)
        assertTrue(parsed is AppResult.Ok)
        assertEquals(
            14, (parsed as AppResult.Ok).value.baseEpoch
        )
        val quoted = pack.replace(
            "\"baseEpoch\":14", "\"baseEpoch\":\"14\""
        )
        assertTrue(ProviderPackCodec.parse(quoted) is AppResult.Err)
        val legacy = pack.replace(",\"baseEpoch\":14", "")
        val legacyParsed = ProviderPackCodec.parse(legacy)
        assertTrue(legacyParsed is AppResult.Ok)
        assertEquals(
            0, (legacyParsed as AppResult.Ok).value.baseEpoch
        )
    }

    private class RecordingRenderer : RenderedPageFetcher {
        val budgets = mutableListOf<Long?>()

        override suspend fun fetchRendered(
            url: String,
            sessionKey: String,
            permissions: ExtensionPermissions,
            waitForSelector: String?
        ): AppResult<HostResponse> = fetchRendered(
            url, sessionKey, permissions, waitForSelector, null
        )

        override suspend fun fetchRendered(
            url: String,
            sessionKey: String,
            permissions: ExtensionPermissions,
            waitForSelector: String?,
            renderBudgetMs: Long?
        ): AppResult<HostResponse> {
            budgets += renderBudgetMs
            return AppResult.Ok(
                HostResponse(
                    200,
                    "<html><body><p>rendered catalogue</p></body></html>",
                    finalUrl = url
                )
            )
        }
    }

    private fun escalating(
        static: PageFetcher,
        renderer: RecordingRenderer,
        needsRendering: Boolean,
        budgetMs: Long
    ) = EscalatingPageFetcher(
        staticFetcher = static,
        renderedFetcher = renderer,
        sessionKey = "fix198",
        purpose = RenderPurpose.SOURCE,
        needsRendering = { needsRendering },
        permissions = {
            ExtensionPermissions(domains = listOf("novels.example"))
        },
        rateLimiter = RateLimiter(minIntervalMs = 0),
        gate = RenderGate(
            masterEnabled = { true },
            tier = { PerfTier.FULL },
            userDriven = { true },
            backgroundWork = { false }
        ),
        renderBudgetMs = { 60_000L },
        shellHosts = ShellHostMemory(),
        budgetMs = { budgetMs }
    )

    @Test
    fun `wall render budget is capped near twenty seconds`() =
        runBlocking {
            val renderer = RecordingRenderer()
            val static = object : PageFetcher {
                override suspend fun get(
                    url: String,
                    headers: Map<String, String>
                ): AppResult<HostResponse> = AppResult.Ok(
                    HostResponse(200, rowsPage, finalUrl = url)
                )

                override suspend fun post(
                    url: String,
                    body: String,
                    contentType: String,
                    headers: Map<String, String>
                ): AppResult<HostResponse> = get(url, headers)
            }
            val result = escalating(
                static, renderer,
                needsRendering = true, budgetMs = 105_000
            ).get("https://novels.example/latest")
            assertTrue(result is AppResult.Ok)
            assertEquals(
                listOf(WALL_RENDER_BUDGET_CAP_MS), renderer.budgets
            )
            assertEquals(25_000L, WALL_RENDER_BUDGET_CAP_MS)
        }

    @Test
    fun `declared render budget does not inflate plain road`() =
        runBlocking {
            val renderer = RecordingRenderer()
            val slowStatic = object : PageFetcher {
                override suspend fun get(
                    url: String,
                    headers: Map<String, String>
                ): AppResult<HostResponse> {
                    delay(400)
                    return AppResult.Ok(
                        HostResponse(200, rowsPage, finalUrl = url)
                    )
                }

                override suspend fun post(
                    url: String,
                    body: String,
                    contentType: String,
                    headers: Map<String, String>
                ): AppResult<HostResponse> = get(url, headers)
            }
            // Ordinary budget 150 ms; the declared 60 s render
            // budget must not stretch the plain attempt.
            val result = escalating(
                slowStatic, renderer,
                needsRendering = false, budgetMs = 150
            ).get("https://novels.example/latest")
            assertTrue(result is AppResult.Err)
            assertTrue(renderer.budgets.isEmpty())
        }
}
