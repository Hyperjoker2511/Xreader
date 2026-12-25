package app.xreader.data.extension

import app.xreader.core.error.AppResult
import app.xreader.data.FakeTransport
import app.xreader.data.net.HttpTransport
import app.xreader.data.net.MainSafeBodyStream
import app.xreader.extensionapi.SourceBook
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * 1.9.16 — owner proof failures on 1.9.15 (2026-12-25):
 *
 * 1. Chapters unavailable on every paginated source while
 *    catalogue lists load. Root: ChapterListPagination
 *    .expand() built a Regex with a bare closing brace for
 *    the MVLEMPYR {powmod:…} placeholder; Android ICU
 *    rejects a bare `}` (the 1.9.15 WoopRead crash class)
 *    while JVM regex accepts it, so the gate stayed green
 *    and every paginated chapter walk died on the phone.
 *    The placeholder is expanded by hand now, and a
 *    source-scan guard below keeps any bare-`}` Regex
 *    literal out of main sources.
 * 2. Chapter names collapsed to number/EN rows and text
 *    would not open. Fixtures below drive the real engine
 *    over the live shapes probed 2026-12-25 (Boti,
 *    Chikari, BrightNovel, Bunkobon) and assert real
 *    titles plus real prose.
 * 3. Empire Popular posterless while Latest had posters:
 *    placeholder fallthrough + duplicate-row merge.
 * 4. NetworkOnMainThreadException (SSL write in okio):
 *    request roads own IO dispatchers and the transport
 *    body stream is main-thread safe; thread-recording
 *    guards below prove execute/read/close never run on
 *    the caller thread.
 */
class Fix1916Test {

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

    // ── 1. powmod expansion without Regex ──────────────

    @Test
    fun powmodPlaceholderExpandsByHand() {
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
        // Ordinary paginated templates (the universal
        // chapter road) expand untouched.
        val plain = ChapterListPagination(
            urlTemplate = "https://example.test/api" +
                "/chapters?bookId={bookSlug}&page={page}",
            bookIdPattern = "",
            jsonArrayPath = "data.list",
            pageSize = 100
        )
        assertEquals(
            "https://example.test/api/chapters" +
                "?bookId=12884&page=1",
            plain.endpointFor("", 1, bookSlug = "12884")
        )
        // Non-numeric id: placeholder stands, never a guess.
        assertTrue(
            "{powmod:" in pagination.endpointFor("abc", 1)
        )
    }

    /**
     * Android ICU rejects a bare `}` in a regex; JVM regex
     * accepts it. Two phone-only chapter-killing crashes
     * came from exactly that gap (1.9.15 expandJsonTemplate,
     * 1.9.16 powmod), so main sources are scanned for
     * Regex(...) string literals carrying an unescaped `}`
     * outside a character class and outside a {n,m}
     * quantifier.
     */
    @Test
    fun noBareBraceRegexLiteralInMainSources() {
        val root = listOf(
            File("src/main/java"),
            File("app/src/main/java")
        ).firstOrNull { it.isDirectory }
            ?: throw AssertionError("main source root not found")
        val offenders = mutableListOf<String>()
        root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val text = file.readText()
                var from = 0
                while (true) {
                    val at = text.indexOf("Regex(", from)
                    if (at < 0) break
                    val literal = regexLiteralAt(text, at)
                    if (literal != null &&
                        hasBareClosingBrace(literal)
                    ) {
                        offenders +=
                            "${file.name}: $literal"
                    }
                    from = at + 6
                }
            }
        assertTrue(
            "bare-} Regex literals (ICU crash): $offenders",
            offenders.isEmpty()
        )
    }

    /** The string literal after `Regex(` at [at] — raw,
     * quoted, or a `+` concatenation of those (every
     * segment judged, joined) — or null when the pattern
     * is not a literal. */
    private fun regexLiteralAt(text: String, at: Int): String? {
        var i = at + "Regex(".length
        val out = StringBuilder()
        var segments = 0
        while (true) {
            while (i < text.length && text[i].isWhitespace()) i++
            if (text.startsWith("\"\"\"", i)) {
                val end = text.indexOf("\"\"\"", i + 3)
                if (end < 0) return null
                out.append(text.substring(i + 3, end))
                i = end + 3
                segments++
            } else if (i < text.length && text[i] == '"') {
                i++
                var closed = false
                while (i < text.length) {
                    val c = text[i]
                    if (c == '\\' && i + 1 < text.length) {
                        // Decode the Kotlin escape so the
                        // judged text is the pattern itself:
                        // "\\{" in source is the escaped
                        // brace \{, legal in ICU, not a
                        // bare brace.
                        when (val next = text[i + 1]) {
                            'n' -> out.append('\n')
                            't' -> out.append('\t')
                            'r' -> out.append('\r')
                            else -> out.append(next)
                        }
                        i += 2
                        continue
                    }
                    if (c == '"') {
                        closed = true
                        i++
                        break
                    }
                    out.append(c)
                    i++
                }
                if (!closed) return null
                segments++
            } else {
                return if (segments == 0) null else out.toString()
            }
            while (i < text.length && text[i].isWhitespace()) i++
            if (i < text.length && text[i] == '+') {
                i++
                continue
            }
            return out.toString()
        }
    }

    private fun hasBareClosingBrace(pattern: String): Boolean {
        var inClass = false
        var i = 0
        while (i < pattern.length) {
            val c = pattern[i]
            when {
                c == '\\' -> i += 2
                c == '[' -> { inClass = true; i++ }
                c == ']' -> { inClass = false; i++ }
                c == '}' && !inClass -> {
                    // Legal only as a quantifier close:
                    // {n}, {n,}, {n,m} immediately before.
                    val open = pattern.lastIndexOf('{', i)
                    val quantifier = open >= 0 &&
                        pattern.substring(open + 1, i)
                            .matches(Regex("\\d+(,\\d*)?"))
                    if (!quantifier) return true
                    i++
                }
                else -> i++
            }
        }
        return false
    }

    // ── 2. chapter names + text, live shapes ───────────

    @Test
    fun botiChaptersCarryRealTitlesAndTextOpens() {
        val api = "https://api.mystorywave.com" +
            "/story-wave-backend/api/v1/content"
        val transport = FakeTransport { request ->
            when {
                "/chapters/page" in request.url ->
                    FakeTransport.ok(
                        """{"data":{"totalCount":2,"list":[
                        {"id":1435392,"title":"BOOK 1/VOL 1/CH 1: AN INTRIGUING ORDER","chapterOrder":1},
                        {"id":1435393,"title":"BOOK 1/VOL 1/CH 2: THE SECOND ORDER","chapterOrder":2}
                        ]}}"""
                    )
                "/chapters/1435392" in request.url ->
                    FakeTransport.ok(
                        """{"data":{"content":"<p>In this world of fantasy and magic, Seven Kingdoms stood tall above the rest.</p><p>The second paragraph carries the story onward.</p>"}}"""
                    )
                else -> FakeTransport.ok(
                    """{"data":{"id":12884,"title":"SON OF THE HERO KING","coverImgUrl":"https://example.test/cover.jpg"}}"""
                )
            }
        }
        val src = source(
            config("bundled-botitranslation"), transport,
            listOf("botitranslation.com", "api.mystorywave.com")
        )
        val chapters = src.chapters(
            SourceBook(
                id = "$api/books/12884",
                title = "SON OF THE HERO KING"
            )
        )
        assertEquals(2, chapters.size)
        assertTrue(
            "real title kept: ${chapters.map { it.name }}",
            chapters[0].name.contains("AN INTRIGUING ORDER")
        )
        assertFalse(
            chapters[0].name.matches(Regex("\\d+\\s*EN"))
        )
        val content = src.chapterContent(chapters[0])
        assertTrue(
            "prose opens: ${content.html.take(120)}",
            content.html.contains("Seven Kingdoms stood tall")
        )
    }

    @Test
    fun chikariChaptersKeepTitlesBesideLangAndTextOpens() {
        val transport = FakeTransport { request ->
            when {
                "/read" in request.url ->
                    FakeTransport.ok(
                        """{"title":"Chapter 1 - 1: Nightmare Begins","locked":false,"body":"A frail-looking young man with pale skin and dark circles under his eyes appeared particularly weak.\n\nHe was sitting on a bench in a park."}"""
                    )
                "/chapters?" in request.url ->
                    FakeTransport.ok(
                        """{"total":2,"limit":100,"offset":0,"items":[
                        {"number":1.0,"title":"Chapter 1 - 1: Nightmare Begins","lang":"en","created_at":"2023-02-22"},
                        {"number":2.0,"title":"Chapter 2 - 2: Slave Caravan","lang":"en","created_at":"2023-02-22"}
                        ]}"""
                    )
                else -> FakeTransport.ok(
                    """{"slug":"shadow-slave","title":"Shadow Slave","cover_url":"https://example.test/ss.jpg"}"""
                )
            }
        }
        val src = source(
            config("bundled-chikari"), transport,
            listOf("chikari.moe")
        )
        val chapters = src.chapters(
            SourceBook(
                id = "https://chikari.moe/api/novels/shadow-slave",
                title = "Shadow Slave"
            )
        )
        assertEquals(2, chapters.size)
        assertTrue(
            "title not collapsed to number/EN: " +
                chapters.map { it.name },
            chapters[0].name.contains("Nightmare Begins")
        )
        val content = src.chapterContent(chapters[0])
        assertTrue(
            content.html.contains("frail-looking young man")
        )
    }

    @Test
    fun brightChaptersAndFreeTextOpen() {
        val chapterPage = """
            <html><body>
            <div id="app" data-page="{&quot;props&quot;:{&quot;chapter&quot;:{&quot;content&quot;:&quot;Chapter 1. Prologue. The rain had not stopped for three days, and the city below the hill was drowning in grey water.&quot;,&quot;is_premium&quot;:false},&quot;isUnlocked&quot;:true}}"></div>
            </body></html>
        """.trimIndent()
        val transport = FakeTransport { request ->
            when {
                "/chapters?" in request.url ->
                    FakeTransport.ok(
                        """{"chapters":[
                        {"slug":"2","name":"Chapter 2","number":2,"is_premium":false,"updated_at":"2026-12-20"},
                        {"slug":"1","name":"Chapter 1","number":1,"is_premium":false,"updated_at":"2026-12-19"}
                        ]}"""
                    )
                request.url.endsWith("/1") ->
                    FakeTransport.ok(chapterPage)
                else -> FakeTransport.ok(
                    "<html><body><h1>All of It Belongs to Me!</h1></body></html>"
                )
            }
        }
        val src = source(
            config("bundled-brightnovel"), transport,
            listOf("supernovanovels.com", "brightnovels.com")
        )
        val chapters = src.chapters(
            SourceBook(
                id = "https://supernovanovels.com" +
                    "/series/all-of-it-belongs-to-me",
                title = "All of It Belongs to Me!"
            )
        )
        assertEquals(2, chapters.size)
        assertTrue(
            "names: ${chapters.map { it.name }}",
            chapters.any { it.name.contains("Chapter 1") }
        )
        val first = chapters.first {
            it.id.endsWith("/1")
        }
        val content = src.chapterContent(first)
        assertTrue(
            "prose: ${content.html.take(160)}",
            content.html.contains("rain had not stopped")
        )
    }

    @Test
    fun bunkobonVolumesCarryRealTitles() {
        val series = """
            {"title":"The Apothecary Diaries","books":[
            {"id":13125,"title":"The Apothecary Diaries: Volume 1","image":{"filename":"covers/apothecary-1.jpg"}},
            {"id":13126,"title":"The Apothecary Diaries: Volume 2","image":{"filename":"covers/apothecary-2.jpg"}}
            ]}
        """.trimIndent()
        val transport = FakeTransport {
            FakeTransport.ok(series)
        }
        val src = source(
            config("bundled-bunkobon"), transport,
            listOf("bunkobon.moe", "images.ranobedb.org")
        )
        val chapters = src.chapters(
            SourceBook(
                id = "https://bunkobon.moe/data/series/3768.json",
                title = "The Apothecary Diaries"
            )
        )
        assertEquals(2, chapters.size)
        assertEquals(
            "The Apothecary Diaries: Volume 1",
            chapters[0].name
        )
        // Bunkobon TEXT stays candidate-labelled: the book
        // page is a JS shell and no text endpoint is proven
        // (live probe 2026-12-25) — no fake proof here.
    }

    // ── 3. Empire Popular posters ──────────────────────

    @Test
    fun empirePopularPlaceholderAndDuplicatesKeepPoster() {
        // Card 1: placeholder file in src, real cover in
        // data-src. Card 2 (same book, overlapping
        // container): data-src consumed/blank, placeholder
        // in src, real cover in data-lazy-src. Card 3: a
        // posterless first copy of a book whose duplicate
        // carries the cover — the merge must keep it.
        val html = """
            <html><body><div class="row">
            <div class="col"><div class="novellist_item">
              <a href="/novel/shadow-slave">
                <img class="rounded-3 lazyload"
                     src="https://www.empirenovel.com/images/loading.gif"
                     data-src="https://www.empirenovel.com/covers/shadow.jpg">
                <h2 class="fs-6 fw-bold">Shadow Slave</h2>
              </a>
            </div></div>
            <div class="col">
              <a href="/novel/overgeared">
                <img class="rounded-3 lazyload"
                     src="https://www.empirenovel.com/images/blank.png"
                     data-src=""
                     data-lazy-src="https://www.empirenovel.com/covers/overgeared.jpg">
                <h2 class="fs-6 fw-bold">Overgeared</h2>
              </a>
            </div>
            <div class="col">
              <a href="/novel/second-life">
                <img class="rounded-3 lazyload"
                     src="https://www.empirenovel.com/images/no-image.png">
                <h2 class="fs-6 fw-bold">Second Life</h2>
              </a>
            </div>
            <div class="col"><div class="novellist_item">
              <a href="/novel/second-life">
                <img class="rounded-3 lazyload"
                     data-src="https://www.empirenovel.com/covers/second.jpg">
                <h2 class="fs-6 fw-bold">Second Life</h2>
              </a>
            </div></div>
            </div></body></html>
        """.trimIndent()
        val transport = FakeTransport {
            FakeTransport.ok(html)
        }
        val src = source(
            config("bundled-empirenovel"), transport,
            listOf("www.empirenovel.com", "empirenovel.com")
        )
        val page = src.popular(1)
        val byTitle = page.books.associateBy { it.title }
        assertEquals(
            "https://www.empirenovel.com/covers/shadow.jpg",
            byTitle["Shadow Slave"]?.coverUrl
        )
        assertEquals(
            "https://www.empirenovel.com/covers/overgeared.jpg",
            byTitle["Overgeared"]?.coverUrl
        )
        assertEquals(
            "https://www.empirenovel.com/covers/second.jpg",
            byTitle["Second Life"]?.coverUrl
        )
    }

    @Test
    fun cyrisiaPopularStaysHonestLatestKeepsCover() {
        // Live probe 2026-12-25: trending-month carries
        // only series_name + views; /api/cover without the
        // exact v= filename 404s, and no light endpoint
        // carries that filename (bookshelf is 13 MB).
        // Popular therefore serves NO half-built cover;
        // Latest (recent, cover_volume) is untouched.
        val transport = FakeTransport { request ->
            when {
                "trending-month" in request.url ->
                    FakeTransport.ok(
                        """{"ok":true,"trending":[{"series_name":"Shadow Slave","views":45875}]}"""
                    )
                "recent" in request.url ->
                    FakeTransport.ok(
                        """{"ok":true,"series":[{"name":"Shadow Slave","cover_volume":"00001 - Chapter 1: Nightmare Begins.txt"}]}"""
                    )
                else -> FakeTransport.ok("{}")
            }
        }
        val src = source(
            config("bundled-cyrisia"), transport,
            listOf("cyrisia.com")
        )
        val popular = src.popular(1)
        assertEquals(1, popular.books.size)
        assertNull(popular.books[0].coverUrl)
        val latest = src.latest(1)
        val cover = latest.books[0].coverUrl ?: ""
        assertTrue(cover.startsWith("https://cyrisia.com/api/cover?"))
        assertTrue("series=Shadow%20Slave" in cover)
        assertTrue("&v=00001%20-%20Chapter%201" in cover)
    }

    // ── 4. network never on the caller thread ──────────

    @Test
    fun extensionHttpRunsExecuteAndBodyReadOffCaller() =
        runBlocking {
            val caller = Thread.currentThread()
            val executeThread = AtomicReference<Thread>()
            val readThread = AtomicReference<Thread>()
            val body = object : InputStream() {
                private val inner =
                    ByteArrayInputStream("hello".toByteArray())
                override fun read(): Int {
                    readThread.set(Thread.currentThread())
                    return inner.read()
                }
                override fun read(
                    b: ByteArray, off: Int, len: Int
                ): Int {
                    readThread.set(Thread.currentThread())
                    return inner.read(b, off, len)
                }
            }
            val transport = FakeTransport {
                executeThread.set(Thread.currentThread())
                AppResult.Ok(
                    HttpTransport.Response(
                        code = 200,
                        headers = mapOf(
                            "Content-Length" to "5"
                        ),
                        body = body,
                        isPartialContent = false
                    )
                )
            }
            val client = ExtensionHttpClient(
                transport = transport,
                sessionStore = testSessionStore(),
                sessionKey = "test-session",
                label = "Test Source",
                whitelist = {
                    ExtensionPermissions(
                        domains = listOf("novels.example")
                    )
                },
                rateLimiter = RateLimiter(minIntervalMs = 0)
            )
            val result = client.getBytes(
                "https://novels.example/cover.jpg"
            )
            assertTrue(result is AppResult.Ok)
            assertEquals(
                "hello",
                String((result as AppResult.Ok).value)
            )
            assertTrue(
                "execute on caller thread",
                executeThread.get() != null &&
                    executeThread.get() !== caller
            )
            assertTrue(
                "body read on caller thread",
                readThread.get() != null &&
                    readThread.get() !== caller
            )
        }

    @Test
    fun mainSafeBodyStreamDelegatesReadAndCloseOffMain() {
        val caller = Thread.currentThread()
        val readThread = AtomicReference<Thread>()
        val closeThread = AtomicReference<Thread>()
        val delegate = object : InputStream() {
            private val inner =
                ByteArrayInputStream("xy".toByteArray())
            override fun read(): Int {
                readThread.set(Thread.currentThread())
                return inner.read()
            }
            override fun close() {
                closeThread.set(Thread.currentThread())
                inner.close()
            }
        }
        // Force the "caller is Android main" branch.
        val stream = MainSafeBodyStream(delegate) { true }
        assertEquals('x'.code, stream.read())
        assertTrue(
            "read delegated off caller",
            readThread.get() != null &&
                readThread.get() !== caller
        )
        stream.close()
        // Close is handed off asynchronously; wait for it.
        val deadline = System.currentTimeMillis() + 5_000
        while (closeThread.get() == null &&
            System.currentTimeMillis() < deadline
        ) {
            Thread.sleep(10)
        }
        assertTrue(
            "close delegated off caller",
            closeThread.get() != null &&
                closeThread.get() !== caller
        )
        // Off-main callers touch the delegate directly.
        val directThread = AtomicReference<Thread>()
        val direct = MainSafeBodyStream(
            object : InputStream() {
                override fun read(): Int {
                    directThread.set(Thread.currentThread())
                    return -1
                }
            }
        ) { false }
        assertEquals(-1, direct.read())
        assertTrue(directThread.get() === caller)
    }
}
