package app.xreader

import app.xreader.core.motion.OpaquePageMotion
import app.xreader.data.extension.BundledDefaults
import app.xreader.data.extension.DeclarativeSource
import app.xreader.data.extension.MtlMigration
import app.xreader.data.files.BookStorage
import app.xreader.data.foryou.TaizenService
import app.xreader.data.prefs.PosterBackgroundChoice
import app.xreader.data.prefs.PosterBackgroundKind
import app.xreader.domain.reader.SessionTracker
import app.xreader.ui.book.ChapterLoadingLine
import app.xreader.ui.sources.GlobalSearchContract
import app.xreader.ui.sources.GlobalSearchUiState
import app.xreader.ui.sources.RepoCheckPolicy
import app.xreader.data.db.ExtensionRepo
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** 1.9.1 fix build contracts (owner verdicts on 1.9.0). */
class Fix191Test {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `ghosting instant opaque swap`() {
        assertFalse(OpaquePageMotion.INSTANT_SWAP)
        assertFalse(OpaquePageMotion.USES_ALPHA)
        assertEquals(1f, OpaquePageMotion.enterAlpha(0.5f))
        assertEquals(1f, OpaquePageMotion.exitAlpha(0.5f))
    }

    @Test
    fun `explore pull refresh checks repos only`() {
        fun repo(url: String) = ExtensionRepo(
            name = url, indexUrl = url,
            indexSha256 = null, lastFetchedAt = null,
            enabled = true
        )
        val checkable = RepoCheckPolicy.checkable(
            listOf(
                repo("xreader://bundled-sources"),
                repo("xreader://provider-packs"),
                repo("xreader://link-sources"),
                repo("https://example.com/index.min.json")
            )
        )
        assertEquals(1, checkable.size)
        assertTrue(
            checkable[0].indexUrl.startsWith("https://")
        )
    }

    @Test
    fun `blank search notice only after empty search`() {
        val blank = GlobalSearchContract.blank(
            GlobalSearchUiState()
        )
        assertEquals(
            GlobalSearchContract.BLANK_NOTICE, blank.notice
        )
        assertFalse(blank.searched)
    }

    @Test
    fun `no fake popular or latest in bundled definitions`() {
        for (config in BundledDefaults.configs()) {
            val pop = config.popular?.url
            val lat = config.latest?.url
            if (pop != null && lat != null) {
                assertTrue(
                    "${config.id} popular==latest $pop",
                    pop != lat
                )
            }
        }
        val ids = BundledDefaults.SPECS.map { it.configId }
        // Duplicate MTL Novel retired, original stays.
        assertFalse("mtl-novel" in ids)
        assertTrue("mtlnovel" in ids)
        assertTrue(
            "bundled.bundled-mtl-novel" in
                BundledDefaults.RETIRED_BUNDLED_PACKAGE_IDS
        )
        assertEquals(15, BundledDefaults.BUNDLED_DEFINITIONS_EPOCH)
    }

    @Test
    fun `woopread catalogue rides its json api`() {
        val config = BundledDefaults.configs()
            .first { it.id == "bundled-woopread" }
        assertEquals(
            "https://woopread.com/api/novels?page={page}&limit=100",
            config.popular?.url
        )
        assertEquals("novels", config.popular?.jsonPath)
        // 1.9.4: Latest is the home page's newest sections
        // (the API has no date field) — no longer absent.
        assertEquals(
            "https://woopread.com/updates?page={page}", config.latest?.url
        )
    }

    @Test
    fun `novgo bundle range rows are not chapters`() {
        assertTrue(
            DeclarativeSource.isBundleRangeName("C.1 - C.50")
        )
        assertTrue(
            DeclarativeSource.isBundleRangeName("C.51-C.100")
        )
        assertTrue(
            DeclarativeSource.isBundleRangeName("Chapter 1 - 50")
        )
        assertFalse(
            DeclarativeSource.isBundleRangeName(
                "Chapter 12 - The Fall"
            )
        )
        assertFalse(
            DeclarativeSource.isBundleRangeName("C.12")
        )
        // ReadHive doubled real names survive.
        assertFalse(
            DeclarativeSource.isBundleRangeName(
                "Chapter 25 - Chapter 25"
            )
        )
    }

    @Test
    fun `mtl migration moves host keeps path`() {
        assertTrue(
            MtlMigration.isRetiredAddress(
                "https://mtl-novel.com/novel/x/"
            )
        )
        assertEquals(
            "https://mtlnovel.me/novel/x/",
            MtlMigration.migratedAddress(
                "https://mtl-novel.com/novel/x/"
            )
        )
        assertEquals(
            "https://example.com/a",
            MtlMigration.migratedAddress(
                "https://example.com/a"
            )
        )
    }

    @Test
    fun `chapter loading line never climbs`() {
        assertEquals(
            "Loading chapters…",
            ChapterLoadingLine.line(true, false, 50, 50)
        )
        assertEquals(
            "Loading chapters… 770 total",
            ChapterLoadingLine.line(true, false, 50, 770)
        )
        assertEquals(
            "770 chapters",
            ChapterLoadingLine.line(false, true, 770, 770)
        )
        assertTrue(
            ChapterLoadingLine.shouldPublish(0, 0, true, false)
        )
        assertFalse(
            ChapterLoadingLine.shouldPublish(
                100, 0, false, false
            )
        )
        assertTrue(
            ChapterLoadingLine.shouldPublish(
                900, 0, false, false
            )
        )
    }

    @Test
    fun `stored covers delete and trim`() {
        val storage = BookStorage(tmp.root)
        val covers = storage.coversDir()
        val a = File(covers, "1.jpg").apply {
            writeBytes(ByteArray(100))
            setLastModified(1000)
        }
        val b = File(covers, "2.jpg").apply {
            writeBytes(ByteArray(100))
            setLastModified(2000)
        }
        val keep = File(covers, "3.jpg").apply {
            writeBytes(ByteArray(100))
        }
        val (freed, deleted) = storage.trimStoredCovers(
            capBytes = 150,
            deletablePaths = setOf("covers/1.jpg", "covers/2.jpg")
        )
        assertEquals(200L, freed)
        assertEquals(
            listOf("covers/1.jpg", "covers/2.jpg"), deleted
        )
        assertFalse(a.exists())
        assertFalse(b.exists())
        assertTrue(keep.exists())
        assertEquals(
            100L, storage.coversDirSizeBytes()
        )
        assertEquals(
            100L,
            storage.deleteStoredCovers(listOf("covers/3.jpg"))
        )
        assertEquals(0L, storage.coversDirSizeBytes())
    }

    @Test
    fun `poster background rich kinds round trip`() {
        for (kind in PosterBackgroundKind.entries) {
            val choice = if (
                kind == PosterBackgroundKind.PHOTO
            ) {
                PosterBackgroundChoice(kind, "a.jpg")
            } else {
                PosterBackgroundChoice(kind)
            }
            assertEquals(
                choice,
                PosterBackgroundChoice.decode(choice.encode())
            )
        }
        assertEquals(
            "Poster blur",
            PosterBackgroundChoice(
                PosterBackgroundKind.POSTER_BLUR
            ).label
        )
    }

    @Test
    fun `taizen parse novels and manga`() {
        val body = """
            {"data":{
              "novels":{"media":[{"id":1,
                "title":{"english":"Novel One","romaji":"N1"},
                "coverImage":{"large":"https://x/1.jpg"},
                "averageScore":80}]},
              "manga":{"media":[{"id":2,
                "title":{"english":null,"romaji":"Manga Two"},
                "coverImage":{"large":"https://x/2.jpg"},
                "averageScore":90}]}
            }}
        """.trimIndent()
        val parsed = TaizenService.parse(body)
        assertEquals(1, parsed?.novels?.size)
        assertEquals("Novel One", parsed?.novels?.get(0)?.title)
        assertEquals("Manga Two", parsed?.manga?.get(0)?.title)
        assertNull(TaizenService.parse("""{"errors":[{}]}"""))
        assertEquals("Data from Taizen", TaizenService.CREDIT)
    }

    @Test
    fun `idle reader earns only short tail`() {
        var now = 0L
        val tracker = SessionTracker({ now })
        tracker.begin()
        now = 10 * 60_000L
        // 60 s cap, not 10 minutes of false reading.
        assertEquals(60_000L, tracker.activeMillis(now))
        assertEquals(1, tracker.activeMinutes(now))
    }
}
