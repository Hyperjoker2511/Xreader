package app.xreader.data

import app.xreader.core.error.AppResult
import app.xreader.data.db.Book
import app.xreader.data.db.HistoryRecord
import app.xreader.data.db.HistoryRecordDao
import app.xreader.data.db.InstalledExtension
import app.xreader.data.db.ReadingProgress
import app.xreader.data.db.Shelf
import app.xreader.data.db.ShelfBook
import app.xreader.data.db.ShelfDao
import app.xreader.data.migration.MigrationParsers
import app.xreader.data.migration.MigrationService
import app.xreader.data.migration.MigrationSettings
import app.xreader.data.prefs.PosterBackgroundChoice
import app.xreader.data.prefs.PosterBackgroundKind
import app.xreader.data.prefs.PosterBackgroundLogic
import app.xreader.domain.reader.ReaderConfig
import app.xreader.ui.common.PosterDecodeSize
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Patch 3 contracts (2026-12-23): poster background scopes,
 * NeoQN/QuickNovel backup import (library/progress/history/
 * shelves, unmatched reported, nothing overwritten silently,
 * allowlisted settings only), and sized poster decoding.
 */
class Patch3PosterAndImportTest {

    // -- poster background ------------------------------------

    @Test
    fun `per-book override wins and default follows set-for-all`() {
        val global = PosterBackgroundChoice(
            PosterBackgroundKind.AMOLED_BLACK
        )
        val perBook = PosterBackgroundChoice(
            PosterBackgroundKind.WHITE
        )
        assertEquals(
            perBook, PosterBackgroundLogic.resolve(perBook, global)
        )
        assertEquals(
            global, PosterBackgroundLogic.resolve(null, global)
        )
        assertEquals(
            global,
            PosterBackgroundLogic.resolve(
                PosterBackgroundChoice.DEFAULT, global
            )
        )
    }

    @Test
    fun `poster choice encode decode round-trips and stays safe`() {
        val photo = PosterBackgroundChoice(
            PosterBackgroundKind.PHOTO, "poster-book-7.jpg"
        )
        assertEquals(photo, PosterBackgroundChoice.decode(photo.encode()))
        // A stored path can never escape the backgrounds folder.
        assertEquals(
            "evil.jpg",
            PosterBackgroundChoice.decode("PHOTO|../../evil.jpg")
                .photoName
        )
        assertEquals(
            PosterBackgroundChoice.DEFAULT,
            PosterBackgroundChoice.decode("PHOTO|")
        )
        assertEquals(
            PosterBackgroundChoice.DEFAULT,
            PosterBackgroundChoice.decode("nonsense")
        )
        val map = mapOf(
            3L to PosterBackgroundChoice(PosterBackgroundKind.WHITE),
            7L to photo,
            9L to PosterBackgroundChoice.DEFAULT
        )
        val decoded = PosterBackgroundLogic.decodePerBook(
            PosterBackgroundLogic.encodePerBook(map)
        )
        assertEquals(setOf(3L, 7L), decoded.keys)
        assertEquals(photo, decoded[7L])
        assertTrue(
            PosterBackgroundLogic.decodePerBook("garbage;;x=y")
                .isEmpty()
        )
    }

    @Test
    fun `customise scope picks the right current choice`() {
        val global = PosterBackgroundChoice(
            PosterBackgroundKind.MATERIAL3
        )
        val profile = PosterBackgroundChoice(
            PosterBackgroundKind.WHITE
        )
        val perBook = mapOf(
            5L to PosterBackgroundChoice(
                PosterBackgroundKind.AMOLED_BLACK
            )
        )
        assertEquals(
            global,
            PosterBackgroundLogic.currentForScope(
                PosterBackgroundLogic.NO_SCOPE_ID,
                global, perBook, profile
            )
        )
        assertEquals(
            profile,
            PosterBackgroundLogic.currentForScope(
                PosterBackgroundLogic.PROFILE_SCOPE_ID,
                global, perBook, profile
            )
        )
        assertEquals(
            PosterBackgroundKind.AMOLED_BLACK,
            PosterBackgroundLogic.currentForScope(
                5L, global, perBook, profile
            ).kind
        )
        // A book with no override shows the set-for-all choice.
        assertEquals(
            global,
            PosterBackgroundLogic.currentForScope(
                6L, global, perBook, profile
            )
        )
    }

    // -- sized poster decoding ---------------------------------

    @Test
    fun `poster decode size is drawn size in px or null`() {
        assertEquals(288 to 416, PosterDecodeSize.px(144, 208, 2f))
        assertNull(PosterDecodeSize.px(0, 208, 2f))
        assertNull(PosterDecodeSize.px(144, 208, 0f))
        assertNull(PosterDecodeSize.px(144, 208, Float.NaN))
    }

    // -- NeoQN / QuickNovel backup ------------------------------

    private fun quickNovelFixture(): String {
        fun bookJson(
            name: String,
            api: String,
            total: Int,
            id: Int
        ): String =
            """{"source":"https://example.test/$id","name":"$name",""" +
                """"apiName":"$api","id":$id,"author":"Author $id",""" +
                """"poster":"https://example.test/$id.jpg",""" +
                """"tags":["Fantasy"],"rating":80,""" +
                """"totalChapters":$total,"cachedTime":1700000000000,""" +
                """"synopsis":"About $name"}"""
        fun esc(raw: String): String = raw.replace("\"", "\\\"")
        return """
        {
          "datastore": {
            "_String": {
              "result_bookmarked/11": "${esc(bookJson("Alpha Novel", "NovelSite", 120, 11))}",
              "result_bookmarked/12": "${esc(bookJson("Orphan Book", "MissingSite", 40, 12))}",
              "result_history/11": "${esc(bookJson("Alpha Novel", "NovelSite", 120, 11))}",
              "result_history/13": "${esc(bookJson("History Only", "NovelSite", 9, 13))}",
              "shelves": "{\"Favourites\":[\"11\"],\"Later\":[\"Orphan Book\"]}",
              "some_token": "must-never-be-read"
            },
            "_Int": {
              "result_bookmarked_state/11": 5,
              "result_bookmarked_state/12": 1,
              "reader_epub_position/Alpha Novel": 41,
              "reader_epub_text_size": 21
            },
            "_Bool": {
              "reader_epub_bionic_reading": true,
              "reader_epub_keep_screen_active": false
            },
            "_Float": { "reader_epub_tts_speed": 1.5 },
            "_Long": {
              "reader_epub_position_read/Alpha Novel": 1700000100000
            }
          },
          "settings": {
            "_Bool": { "reader_epub_scroll_volume": true },
            "_String": { "account_email": "never@example.test" }
          }
        }
        """.trimIndent()
    }

    @Test
    fun `quicknovel backup parses library history progress shelves`() {
        val result = MigrationParsers.parse(
            quickNovelFixture().toByteArray(Charsets.UTF_8)
        )
        assertTrue(result is AppResult.Ok)
        val library = (result as AppResult.Ok).value
        assertEquals("NeoQN / QuickNovel backup", library.formatName)
        assertEquals(3, library.books.size)
        val alpha = library.books.first { it.title == "Alpha Novel" }
        assertTrue(alpha.inLibrary)
        assertEquals("NovelSite", alpha.sourceName)
        assertEquals(120, alpha.totalChapters)
        assertEquals(41, alpha.lastReadChapterIndex)
        assertEquals("READING", alpha.readingStatus)
        assertEquals(listOf("Favourites"), alpha.categoryNames)
        val orphan = library.books.first { it.title == "Orphan Book" }
        assertEquals("PLAN_TO_READ", orphan.readingStatus)
        assertEquals(listOf("Later"), orphan.categoryNames)
        val historyOnly = library.books.first {
            it.title == "History Only"
        }
        assertFalse(historyOnly.inLibrary)
        assertEquals(
            setOf("Alpha Novel", "History Only"),
            library.historyTitles.toSet()
        )
        assertEquals(
            setOf("Favourites", "Later"), library.categories.toSet()
        )
        // Allowlist only: no token, no account data.
        assertEquals(
            setOf(
                MigrationSettings.KEY_TEXT_SIZE,
                MigrationSettings.KEY_BIONIC,
                MigrationSettings.KEY_KEEP_SCREEN,
                MigrationSettings.KEY_TTS_SPEED,
                MigrationSettings.KEY_VOLUME_KEYS
            ),
            library.settings.keys
        )
    }

    @Test
    fun `allowlisted settings apply clamped and nothing else`() {
        val (next, applied) = MigrationSettings.applyTo(
            ReaderConfig(),
            mapOf(
                MigrationSettings.KEY_TEXT_SIZE to "99",
                MigrationSettings.KEY_BIONIC to "true",
                "account_token" to "secret",
                "reader_epub_bg_color" to "-16777216"
            )
        )
        assertEquals(32f, next.fontSizeSp)
        assertTrue(next.bionicReading)
        assertEquals(2, applied.size)
    }

    // -- apply: merge rules --------------------------------------

    private class FakeShelfDao : ShelfDao {
        val shelves = mutableListOf<Shelf>()
        val memberships = mutableListOf<ShelfBook>()
        private var nextId = 1L
        override suspend fun insert(shelf: Shelf): Long {
            val id = nextId++
            shelves += shelf.copy(id = id)
            return id
        }
        override suspend fun update(shelf: Shelf) = Unit
        override suspend fun delete(shelf: Shelf) = Unit
        override fun observeAll(): Flow<List<Shelf>> =
            MutableStateFlow(shelves)
        override suspend fun all(): List<Shelf> = shelves.toList()
        override suspend fun getById(id: Long): Shelf? =
            shelves.firstOrNull { it.id == id }
        override suspend fun addBook(entry: ShelfBook) {
            if (entry !in memberships) memberships += entry
        }
        override suspend fun removeBook(shelfId: Long, bookId: Long) =
            Unit
        override fun observeMemberships(): Flow<List<ShelfBook>> =
            MutableStateFlow(memberships)
        override suspend fun bookIdsOn(shelfId: Long): List<Long> =
            memberships.filter { it.shelfId == shelfId }
                .map { it.bookId }
    }

    private class FakeHistoryDao : HistoryRecordDao {
        val records = mutableMapOf<String, HistoryRecord>()
        override suspend fun upsert(record: HistoryRecord) {
            records[record.bookKey] = record
        }
        override fun observeAll(): Flow<List<HistoryRecord>> =
            MutableStateFlow(records.values.toList())
        override suspend fun allNow(): List<HistoryRecord> =
            records.values.toList()
        override suspend fun getByKey(bookKey: String): HistoryRecord? =
            records[bookKey]
        override suspend fun deleteByKey(bookKey: String) {
            records.remove(bookKey)
        }
        override suspend fun clearAll() = records.clear()
        override suspend fun count(): Int = records.size
    }

    @Test
    fun `import brings shelves history progress and reports unmatched`() =
        runTest {
            val bookDao = FakeBookDao()
            val chapterDao = FakeChapterDao()
            val progressDao = FakeReadingProgressDao()
            val extensionDao = FakeInstalledExtensionDao()
            val shelfDao = FakeShelfDao()
            val historyDao = FakeHistoryDao()
            extensionDao.insert(
                InstalledExtension(
                    repoId = 1, displayName = "NovelSite",
                    packageId = "site.novel", versionName = "1",
                    versionCode = 1, sha256 = "x", apiLevel = 1,
                    installedAt = 1, updatedAt = 1
                )
            )
            val statuses = mutableMapOf<Long, String>()
            var settingsSeen: Map<String, String> = emptyMap()
            val service = MigrationService(
                bookDao, chapterDao, progressDao, extensionDao,
                clock = { 2_000L },
                shelfDao = shelfDao,
                historyDao = historyDao,
                statusApplier = { bookId, status ->
                    statuses[bookId] = status
                    true
                },
                settingsApplier = { settings ->
                    settingsSeen = settings
                    MigrationSettings.labels(settings)
                }
            )
            val library = (MigrationParsers.parse(
                quickNovelFixture().toByteArray(Charsets.UTF_8)
            ) as AppResult.Ok).value

            val preview = service.preview(library)
            assertEquals(3, preview.totalBooks)
            assertEquals(listOf("Orphan Book"), preview.unmatchedTitles)
            assertEquals(2, preview.historyCount)
            assertEquals(5, preview.settingLabels.size)

            val report = (service.apply(library) as AppResult.Ok).value
            assertEquals(3, report.addedBooks)
            assertEquals(listOf("Orphan Book"), report.unmatchedTitles)
            assertEquals(
                setOf("Favourites", "Later"),
                report.shelvesApplied.toSet()
            )
            assertTrue(report.categoriesNoted.isEmpty())
            assertEquals(2, report.historyWritten)
            assertEquals(5, report.settingsApplied.size)
            assertTrue(settingsSeen.isNotEmpty())
            assertTrue(report.lines().any { it.contains("Shelves arrived") })

            val books = bookDao.allBooks()
            val alpha = books.first { it.title == "Alpha Novel" }
            assertTrue(alpha.inLibrary)
            assertTrue(alpha.extensionId != null)
            assertEquals(120, alpha.totalChapters)
            assertFalse(alpha.chapterListComplete)
            assertEquals(
                41, progressDao.getForBook(alpha.id)?.chapterIndex
            )
            val historyOnly = books.first { it.title == "History Only" }
            assertFalse(historyOnly.inLibrary)
            assertEquals(2, shelfDao.memberships.size)
            assertEquals(2, historyDao.records.size)
            assertTrue(statuses.values.contains("READING"))

            // Re-import: no duplicates, progress never goes back.
            progressDao.upsert(
                ReadingProgress(
                    bookId = alpha.id, chapterId = 0,
                    chapterIndex = 80, updatedAt = 3_000L
                )
            )
            val again = (service.apply(library) as AppResult.Ok).value
            assertEquals(0, again.addedBooks)
            assertEquals(3, again.alreadyPresent)
            assertEquals(3, bookDao.allBooks().size)
            assertEquals(
                80, progressDao.getForBook(alpha.id)?.chapterIndex
            )
        }

    @Test
    fun `existing book progress advances but never retreats`() = runTest {
        val bookDao = FakeBookDao()
        val chapterDao = FakeChapterDao()
        val progressDao = FakeReadingProgressDao()
        val extensionDao = FakeInstalledExtensionDao()
        val existingId = bookDao.insert(
            Book(
                title = "Alpha Novel", author = "Author 11",
                addedAt = 1, updatedAt = 1, totalChapters = 120
            )
        )
        progressDao.upsert(
            ReadingProgress(
                bookId = existingId, chapterId = 0,
                chapterIndex = 10, updatedAt = 1
            )
        )
        val service = MigrationService(
            bookDao, chapterDao, progressDao, extensionDao,
            clock = { 2_000L }
        )
        val library = (MigrationParsers.parse(
            quickNovelFixture().toByteArray(Charsets.UTF_8)
        ) as AppResult.Ok).value
        val report = (service.apply(library) as AppResult.Ok).value
        assertEquals(1, report.alreadyPresent)
        assertEquals(
            41, progressDao.getForBook(existingId)?.chapterIndex
        )
        // Without a shelf store, categories are noted, not lost.
        assertEquals(
            setOf("Favourites", "Later"),
            report.categoriesNoted.toSet()
        )
    }
}
