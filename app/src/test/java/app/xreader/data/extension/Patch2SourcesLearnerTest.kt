package app.xreader.data.extension

import app.xreader.core.error.AppResult
import app.xreader.data.FakeTransport
import app.xreader.extensionapi.SourceBook
import app.xreader.extensionapi.SourceChapter
import app.xreader.extensionapi.SourceException
import java.io.File
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Patch 2 (2026-12-23) sources + learner contracts.
 * Live evidence behind the recipes (few requests each,
 * 2026-12-23): Novgo, NovelLume and MTL Novel proved
 * catalogue/book/chapters/text/search; NovelArrow
 * redirects to NovelPing (backup host, no duplicate row);
 * WTR-LAB search unproven + text protected (deferred, no
 * visible row); NovelArchive .st homepage + .cc redirect
 * (API Cloudflare-challenged from the build machine —
 * phone proof owed); SuperNovaNovels all shapes live.
 * These tests pin the shipped definitions and the engine
 * mechanisms, offline.
 */
class Patch2SourcesLearnerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun spec(id: String) =
        BundledDefaults.SPECS.first { it.configId == id }

    private fun config(id: String): DeclarativeConfig =
        spec(id).build(id, spec(id).name)

    private fun sourceFor(
        config: DeclarativeConfig,
        transport: FakeTransport,
        vararg hosts: String
    ): DeclarativeSource = DeclarativeSource(
        config,
        testContext(
            transport, tmp.newFolder(),
            ExtensionPermissions(domains = hosts.toList())
        )
    )

    @Test
    fun `new sources ship, deferred ones do not`() {
        val ids = BundledDefaults.SPECS.map { it.configId }
        assertTrue("novgo" in ids)
        assertTrue("novellume" in ids)
        assertTrue("mtl-novel" in ids)
        assertFalse("wtr" in ids)
        assertFalse("wtr-lab" in ids)
        assertFalse("novelarrow" in ids)
        assertEquals(ids.size, ids.distinct().size)
        assertEquals(7, BundledDefaults.BUNDLED_DEFINITIONS_EPOCH)
    }

    @Test
    fun `novelarchive moved to st with cc as backup only`() {
        val c = config("novelarchive")
        assertEquals("https://novelarchive.st", c.baseUrl)
        assertEquals(listOf("novelarchive.cc"), c.backupHosts)
        assertFalse("novelarchive.cc" in c.extraDomains)
        assertTrue(c.popular!!.url.startsWith("https://novelarchive.st/"))
        assertTrue(
            c.details.chapters.jsonLinkTemplate!!
                .startsWith("https://novelarchive.st/")
        )
    }

    @Test
    fun `brightnovel moved to supernova with premium honesty`() {
        val c = config("brightnovel")
        assertEquals("https://supernovanovels.com", c.baseUrl)
        assertEquals(listOf("brightnovels.com"), c.backupHosts)
        assertFalse("brightnovels.com" in c.extraDomains)
        val chapters = c.details.chapters
        assertTrue(
            chapters.pagination!!.urlTemplate
                .contains("/chapters?loaded=0")
        )
        assertFalse(
            chapters.pagination.urlTemplate.contains("/free")
        )
        assertEquals("is_premium", chapters.jsonLockedField)
        assertEquals(
            "props.chapter.is_premium", c.chapter.lockedJsonPath
        )
        assertEquals("props.isUnlocked", c.chapter.unlockedJsonPath)
    }

    @Test
    fun `novelbin full covers on search details and listing`() {
        val c = config("novelbin")
        assertEquals("novel_id", c.search!!.cover)
        assertEquals(
            "https://images.novelping.com/novel/{value}.jpg",
            c.search.jsonCoverTemplate
        )
        assertEquals("div.book img@src", c.details.cover)
        assertEquals(
            "premium_content",
            c.details.chapters.jsonLockedField
        )
        assertEquals(
            listOf("novelarrow.com"), c.backupHosts
        )
    }

    @Test
    fun `novellume and novgo and mtl novel recipes`() {
        val lume = config("novellume")
        assertEquals("https://novellume.com", lume.baseUrl)
        assertEquals(
            "https://images.novellume.com/novel/{value}.jpg",
            lume.search!!.jsonCoverTemplate
        )
        assertTrue(
            lume.details.chapters.jsonLinkTemplate!!
                .startsWith("https://novellume.com/novel/")
        )

        val novgo = config("novgo")
        assertEquals("https://novgo.net", novgo.baseUrl)
        assertEquals(
            "https://novgo.net/hot-novel", novgo.popular!!.url
        )
        assertTrue(
            novgo.details.chapters.pagination!!.urlTemplate
                .contains("ajax-chapter-option?novelId={bookId}")
        )

        val mtl = config("mtl-novel")
        assertEquals("MTL Novel", mtl.name)
        assertEquals("https://mtl-novel.com", mtl.baseUrl)
        assertEquals(listOf("MTL"), mtl.tags)
        assertEquals("a.ch-link", mtl.details.chapters.list)
        assertEquals("div.post-content", mtl.chapter.content)
        assertTrue(mtl.search!!.url.contains("post_type=novel"))
    }

    @Test
    fun `woopread relearned shape`() {
        val c = config("woopread")
        assertEquals("cover", c.search!!.cover)
        assertEquals(null, c.details.author)
        assertEquals("3.chapters", c.details.chapters.jsonPath)
        assertTrue("imgcdn.woopread.com" in c.extraDomains)
    }

    @Test
    fun `cover resolution unwraps next image and thumbnails`() {
        val source = sourceFor(
            config("mtl-novel"),
            FakeTransport { FakeTransport.ok("") },
            "mtl-novel.com"
        )
        assertEquals(
            "https://imgcdn.woopread.com/cover/prince-rage.webp",
            source.resolveCoverUrl(
                "https://woopread.com/_next/image?url=" +
                    "https%3A%2F%2Fimgcdn.woopread.com%2Fcover" +
                    "%2Fprince-rage.webp&w=3840&q=75"
            )
        )
        assertEquals(
            "https://images.novelping.com/novel/empress.jpg",
            source.resolveCoverUrl(
                "https://images.novelping.com/novel_80_113/empress.jpg"
            )
        )
        assertEquals(
            "https://images.novellume.com/novel/empress.jpg",
            source.resolveCoverUrl(
                "https://images.novellume.com/novel_150_223/empress.jpg"
            )
        )
        // Declared WordPress size-suffix rewrite (MTL Novel).
        assertEquals(
            "https://mtl-novel.com/wp-content/uploads/cover.png",
            source.resolveCoverUrl(
                "https://mtl-novel.com/wp-content/uploads/cover-225x300.png"
            )
        )
        // A cover with no thumbnail shape stands untouched.
        assertEquals(
            "https://example.com/covers/plain.jpg",
            source.resolveCoverUrl(
                "https://example.com/covers/plain.jpg"
            )
        )
    }

    @Test
    fun `deep scan finds chapters when the tuple index moves`() {
        val root = Json.parseToJsonElement(
            """{"4":{"chapters":[
                {"title":"Chapter 1","slug":"chapter-1"},
                {"title":"Chapter 2","slug":"chapter-2"}]},
               "other":{"chapters":[{"name":"decoy"}]}}"""
        )
        val found = EmbeddedJson.findArrayByKey(
            root, "chapters", "slug"
        )
        assertEquals(2, found!!.size)
    }

    @Test
    fun `json locked rows carry the lock marker`() = runTest {
        val endpoint = """{"chapters":[
            {"name":"Chapter 1","slug":"chapter-1","is_premium":false},
            {"name":"Chapter 208","slug":"chapter-208","is_premium":true}],
            "total":2}"""
        val transport = FakeTransport { request ->
            if (request.url.contains("/chapters?")) {
                FakeTransport.ok(endpoint)
            } else {
                FakeTransport.ok(
                    "<html><body><div id=\"app\" " +
                        "data-page=\"{}\"></div></body></html>"
                )
            }
        }
        val source = sourceFor(
            config("brightnovel"), transport, "supernovanovels.com"
        )
        val book = SourceBook(
            id = "https://supernovanovels.com/series/the-saintess",
            title = "The Saintess"
        )
        val chapters = source.chapters(book)
        assertEquals(2, chapters.size)
        // reverse = true: reading order, free first.
        val free = chapters.first { it.name.contains("Chapter 1") }
        val premium = chapters.first {
            it.name.contains("Chapter 208")
        }
        assertFalse(free.name.contains("🔒"))
        assertTrue(premium.name.contains("🔒"))
        assertTrue(
            ChapterLocks.nameSuggestsLocked(premium.name)
        )
    }

    @Test
    fun `premium stub is refused, unlocked premium reads`() = runTest {
        fun page(premium: Boolean, unlocked: Boolean): String {
            val payload = "{&quot;props&quot;:{" +
                "&quot;chapter&quot;:{" +
                "&quot;is_premium&quot;:$premium," +
                "&quot;content&quot;:&quot;&lt;p&gt;" +
                "Real prose here. ".repeat(30) +
                "&lt;/p&gt;&quot;}," +
                "&quot;isUnlocked&quot;:$unlocked}}"
            return "<html><body><div id=\"app\" " +
                "data-page=\"$payload\"></div></body></html>"
        }
        val chapter = SourceChapter(
            id = "https://supernovanovels.com/series/x/chapter-208",
            name = "Chapter 208"
        )
        val locked = sourceFor(
            config("brightnovel"),
            FakeTransport { FakeTransport.ok(page(true, false)) },
            "supernovanovels.com"
        )
        try {
            locked.chapterContent(chapter)
            fail("premium stub must not be served as the chapter")
        } catch (expected: SourceException) {
            // typed locked failure — honest, not a stub
        }
        val unlocked = sourceFor(
            config("brightnovel"),
            FakeTransport { FakeTransport.ok(page(true, true)) },
            "supernovanovels.com"
        )
        val content = unlocked.chapterContent(chapter)
        assertTrue(content.html.contains("Real prose"))
        val free = sourceFor(
            config("brightnovel"),
            FakeTransport { FakeTransport.ok(page(false, false)) },
            "supernovanovels.com"
        )
        assertTrue(
            free.chapterContent(chapter).html.contains("Real prose")
        )
    }

    @Test
    fun `stored old host addresses heal to the new host`() {
        val archive = sourceFor(
            config("novelarchive"),
            FakeTransport { FakeTransport.ok("") },
            "novelarchive.st"
        )
        assertEquals(
            "https://novelarchive.st/api/novels/abc",
            archive.healedStoredBookUrl(
                "https://novelarchive.cc/api/novels/abc"
            )
        )
        val bright = sourceFor(
            config("brightnovel"),
            FakeTransport { FakeTransport.ok("") },
            "supernovanovels.com"
        )
        assertEquals(
            "https://supernovanovels.com/series/the-dullard",
            bright.healedStoredBookUrl(
                "https://brightnovels.com/series/the-dullard"
            )
        )
    }

    @Test
    fun `shipped pack is v3 lunox only`() {
        val fromModule = File("../packs/novels.json")
        val file = if (fromModule.exists()) {
            fromModule
        } else {
            File("packs/novels.json")
        }
        val parsed = ProviderPackCodec.parse(file.readText())
        if (parsed !is AppResult.Ok) {
            fail("shipped pack rejected: $parsed")
        }
        val pack = (parsed as AppResult.Ok).value
        assertEquals(3, pack.version)
        assertEquals(
            listOf("pack-lunoxscans"), pack.sources.map { it.id }
        )
        val lunox = pack.sources.single().config
        assertEquals("h5 || img@alt", lunox.popular!!.title)
        assertTrue(lunox.search!!.localFilter)
        assertEquals(
            "{bookUrl}/chapter-{n}",
            lunox.details.chapters.urlPattern
        )
    }

    @Test
    fun `bundled configs round trip storage encoding`() {
        for (id in listOf(
            "novgo", "novellume", "mtl-novel", "novelbin",
            "brightnovel", "novelarchive", "woopread"
        )) {
            val original = config(id)
            val json = Json { ignoreUnknownKeys = true }
            val encoded = json.encodeToString(
                DeclarativeConfig.serializer(), original
            )
            val decoded = json.decodeFromString(
                DeclarativeConfig.serializer(), encoded
            )
            assertEquals(id, original, decoded)
        }
    }
}
