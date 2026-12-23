package app.xreader.data.migration

import app.xreader.core.error.AppResult
import app.xreader.data.db.Book
import app.xreader.data.db.BookDao
import app.xreader.data.db.Chapter
import app.xreader.data.db.ChapterDao
import app.xreader.data.db.InstalledExtension
import app.xreader.data.db.HistoryRecord
import app.xreader.data.db.HistoryRecordDao
import app.xreader.data.db.InstalledExtensionDao
import app.xreader.data.db.ReadingProgress
import app.xreader.data.db.Shelf
import app.xreader.data.db.ShelfBook
import app.xreader.data.db.ShelfDao
import app.xreader.data.db.ReadingProgressDao
import app.xreader.data.db.SourceType
import app.xreader.data.sync.SyncKeys

/**
 * Applies a parsed backup to the library (PLAN §8). The rules, in
 * plain words:
 *
 *  - A book whose title+author already exists here is NOT duplicated
 *    — its chapters' read marks are merged in by chapter address.
 *  - A new book arrives with its metadata and its full chapter list
 *    (read marks included); chapter *text* is not in any backup —
 *    chapters download on demand like any source book's.
 *  - The book's source is matched BY NAME against the sources
 *    installed here. Matched books link to that source. Unmatched
 *    books still arrive — unlinked, listed by name in the report —
 *    for the reader to re-link from Browse / Add-from-link.
 *  - Reading position is restored to the last read chapter.
 *    Progress only ever ADVANCES: an import never moves a
 *    reader backwards or overwrites their own place.
 *  - Patch 3: categories become real shelves (created by
 *    name, membership merged) when a shelf store is wired;
 *    history entries are written where matchable; a reading
 *    status is applied only where Xreader has none; and only
 *    allowlisted settings (MigrationSettings) are applied,
 *    named in the preview first. Nothing overwrites silently.
 */
class MigrationService(
    private val bookDao: BookDao,
    private val chapterDao: ChapterDao,
    private val progressDao: ReadingProgressDao,
    private val extensionDao: InstalledExtensionDao,
    private val clock: () -> Long = System::currentTimeMillis,
    /** Patch 3 seams, optional so older callers/tests keep
     * their exact behaviour (categories noted, not applied). */
    private val shelfDao: ShelfDao? = null,
    private val historyDao: HistoryRecordDao? = null,
    /** Apply a reading status only if none is set; returns
     * true when it was applied. */
    private val statusApplier:
        (suspend (bookId: Long, status: String) -> Boolean)? = null,
    /** Apply allowlisted settings; returns applied labels. */
    private val settingsApplier:
        (suspend (Map<String, String>) -> List<String>)? = null
) {

    data class Preview(
        val totalBooks: Int,
        val matchedBooks: Int,
        val unmatchedTitles: List<String>,
        val totalChapters: Int,
        val readChapters: Int,
        val alreadyPresent: Int,
        /** Patch 3 preview facts, named before Import. */
        val historyCount: Int = 0,
        val shelfNames: List<String> = emptyList(),
        val settingLabels: List<String> = emptyList(),
        val progressCount: Int = 0
    )

    data class Report(
        val formatName: String,
        val addedBooks: Int,
        val alreadyPresent: Int,
        val chaptersImported: Int,
        val chaptersRead: Int,
        val matchedBooks: Int,
        val unmatchedTitles: List<String>,
        val categoriesNoted: List<String>,
        val shelvesApplied: List<String> = emptyList(),
        val historyWritten: Int = 0,
        val settingsApplied: List<String> = emptyList(),
        val progressRestored: Int = 0
    ) {
        /** The plain-words result the studio shows, line by line. */
        fun lines(): List<String> = buildList {
            add("From a $formatName:")
            add("$addedBooks new book(s) added to your library.")
            if (alreadyPresent > 0) {
                add("$alreadyPresent book(s) were already here — their read marks were merged in.")
            }
            add("$chaptersImported chapter(s) arrived, $chaptersRead of them marked read.")
            if (matchedBooks > 0) {
                add("$matchedBooks book(s) were linked to a source you have installed.")
            }
            if (unmatchedTitles.isNotEmpty()) {
                add(
                    "${unmatchedTitles.size} book(s) couldn't be linked to a source " +
                        "— they're in your library; add their site from Browse or " +
                        "\"Add from link\" to download their chapters."
                )
            }
            if (shelvesApplied.isNotEmpty()) {
                add(
                    "Shelves arrived: ${shelvesApplied.joinToString(", ")}."
                )
            }
            if (categoriesNoted.isNotEmpty()) {
                add(
                    "The backup had categories (${categoriesNoted.joinToString(", ")}) " +
                        "that couldn't be turned into shelves here."
                )
            }
            if (historyWritten > 0) {
                add("$historyWritten book(s) were added to your History.")
            }
            if (progressRestored > 0) {
                add(
                    "Reading place restored for $progressRestored book(s) " +
                        "(only ever moved forward, never back)."
                )
            }
            if (settingsApplied.isNotEmpty()) {
                add(
                    "Settings carried over: " +
                        settingsApplied.joinToString(", ") + "."
                )
            }
            add(
                "Tracking and ratings from the old app aren't carried " +
                    "over, and only the settings named above were."
            )
        }
    }

    /** What an import WOULD do — the studio's preview step. */
    suspend fun preview(library: MigratedLibrary): Preview {
        val extensions = extensionDao.allNow()
        val existing = existingKeys()
        var matched = 0
        val unmatched = mutableListOf<String>()
        var already = 0
        for (book in library.books) {
            if (bookKey(book) in existing) already++
            if (matchExtension(book, extensions) != null) {
                matched++
            } else if (book.sourceName.isNotBlank() || book.url.isNotBlank()) {
                unmatched += book.title
            }
        }
        return Preview(
            totalBooks = library.books.size,
            matchedBooks = matched,
            unmatchedTitles = unmatched,
            totalChapters = library.books.sumOf {
                maxOf(it.chapters.size, it.totalChapters)
            },
            readChapters = library.books.sumOf { b ->
                maxOf(
                    b.chapters.count { it.read },
                    (b.lastReadChapterIndex ?: -1) + 1
                )
            },
            alreadyPresent = already,
            historyCount = library.historyTitles.size,
            shelfNames = library.categories,
            settingLabels = MigrationSettings.labels(library.settings),
            progressCount = library.books.count {
                it.lastReadChapterIndex != null ||
                    it.chapters.any { chapter -> chapter.read }
            }
        )
    }

    suspend fun apply(library: MigratedLibrary): AppResult<Report> {
        val extensions = extensionDao.allNow()
        val now = clock()
        var added = 0
        var already = 0
        var chaptersImported = 0
        var chaptersRead = 0
        var matched = 0
        var historyWritten = 0
        var progressRestored = 0
        val unmatched = mutableListOf<String>()
        val historyTitleSet = library.historyTitles
            .map { SyncKeys.normalise(it) }.toSet()

        // Patch 3 performance: the existing library is read
        // ONCE into a map. The old per-book full scan made a
        // big backup import quadratic in library size.
        val existingByKey = bookDao.allBooks().associateBy { book ->
            SyncKeys.normalise(book.title) + "|" +
                SyncKeys.normalise(book.author)
        }
        // Shelves by normalised name, created on first use.
        val shelfByName = HashMap<String, Shelf>()
        if (shelfDao != null) {
            for (shelf in shelfDao?.all().orEmpty()) {
                shelfByName[SyncKeys.normalise(shelf.name)] = shelf
            }
        }
        val shelvesApplied = mutableListOf<String>()

        suspend fun applyShelves(bookId: Long, migrated: MigratedBook) {
            val dao = shelfDao ?: return
            for (name in migrated.categoryNames) {
                val clean = name.trim()
                if (clean.isBlank()) continue
                val key = SyncKeys.normalise(clean)
                val shelf = shelfByName[key] ?: run {
                    val id = dao.insert(
                        Shelf(
                            name = clean,
                            sortOrder = shelfByName.size,
                            createdAt = now,
                            updatedAt = now
                        )
                    )
                    Shelf(
                        id = id, name = clean,
                        createdAt = now, updatedAt = now
                    ).also { shelfByName[key] = it }
                }
                dao.addBook(
                    ShelfBook(
                        shelfId = shelf.id,
                        bookId = bookId,
                        addedAt = now
                    )
                )
                if (shelf.name !in shelvesApplied) {
                    shelvesApplied += shelf.name
                }
            }
        }

        suspend fun applyHistory(
            book: Book,
            migrated: MigratedBook,
            extension: InstalledExtension?
        ) {
            val dao = historyDao ?: return
            if (SyncKeys.normalise(migrated.title) !in historyTitleSet) {
                return
            }
            val key = SyncKeys.bookKey(book, extension?.packageId)
            // Never overwrite a newer History record.
            val existingRecord = dao.getByKey(key)
            val recordedAt = migrated.lastRecordedAt
                .takeIf { it > 0 } ?: now
            if (existingRecord != null &&
                existingRecord.recordedAt >= recordedAt
            ) {
                return
            }
            dao.upsert(
                HistoryRecord(
                    bookKey = key,
                    bookId = book.id,
                    title = book.title,
                    bookUrl = migrated.url,
                    sourceName = migrated.sourceName,
                    coverUrl = migrated.thumbnailUrl ?: book.coverUrl,
                    author = book.author,
                    tags = migrated.tags.joinToString(", "),
                    synopsis = migrated.description,
                    totalChapters = maxOf(
                        book.totalChapters, migrated.totalChapters
                    ),
                    recordedAt = recordedAt
                )
            )
            historyWritten++
        }

        suspend fun applyStatus(bookId: Long, migrated: MigratedBook) {
            val status = migrated.readingStatus ?: return
            statusApplier?.invoke(bookId, status)
        }

        for (migrated in library.books) {
            val existing = existingByKey[bookKey(migrated)]
            if (existing != null) {
                already++
                chaptersRead += mergeReadState(existing, migrated)
                if (advanceProgress(existing.id, migrated, now)) {
                    progressRestored++
                }
                applyShelves(existing.id, migrated)
                val extension = extensions.firstOrNull {
                    it.id == existing.extensionId
                } ?: matchExtension(migrated, extensions)
                applyHistory(existing, migrated, extension)
                applyStatus(existing.id, migrated)
                continue
            }
            val extension = matchExtension(migrated, extensions)
            if (extension != null) {
                matched++
            } else if (migrated.sourceName.isNotBlank() || migrated.url.isNotBlank()) {
                unmatched += migrated.title
            }
            val orderedChapters = orderChapters(migrated.chapters)
            val totalChapters = maxOf(
                orderedChapters.size, migrated.totalChapters
            )
            val bookId = bookDao.insert(
                Book(
                    title = migrated.title,
                    author = migrated.author,
                    coverUrl = migrated.thumbnailUrl,
                    description = migrated.description,
                    sourceType = SourceType.EXTENSION,
                    extensionId = extension?.id,
                    remoteId = migrated.url.takeIf { it.isNotBlank() },
                    totalChapters = totalChapters,
                    addedAt = now,
                    updatedAt = now,
                    lastOpenedAt = migrated.lastRecordedAt
                        .takeIf { it > 0 },
                    finished = migrated.readingStatus == "COMPLETED" ||
                        (orderedChapters.isNotEmpty() &&
                            orderedChapters.all { it.read }),
                    // History-only entries are not Library
                    // members (explicit-only library).
                    inLibrary = migrated.inLibrary,
                    // No chapter list in the backup = the list
                    // is incomplete until the source syncs it.
                    chapterListComplete = orderedChapters.isNotEmpty()
                )
            )
            added++
            var lastReadIndex = -1
            val chapterIds = ArrayList<Long>(orderedChapters.size)
            orderedChapters.forEachIndexed { index, chapter ->
                chapterIds += chapterDao.insert(
                    Chapter(
                        bookId = bookId,
                        index = index,
                        title = chapter.name.ifBlank { "Chapter ${index + 1}" },
                        remoteId = chapter.url.takeIf { it.isNotBlank() },
                        read = chapter.read,
                        updatedAt = now
                    )
                )
                chaptersImported++
                if (chapter.read) {
                    chaptersRead++
                    lastReadIndex = index
                }
            }
            // A recorded position with no chapter list still
            // restores the place (index-keyed progress).
            val positionIndex = maxOf(
                lastReadIndex, migrated.lastReadChapterIndex ?: -1
            )
            if (positionIndex >= 0) {
                progressDao.upsert(
                    ReadingProgress(
                        bookId = bookId,
                        chapterId = chapterIds
                            .getOrNull(positionIndex) ?: 0L,
                        chapterIndex = positionIndex,
                        charOffset = 0,
                        fraction = if (totalChapters <= 0) {
                            0f
                        } else {
                            (positionIndex + 1).toFloat() /
                                totalChapters
                        },
                        scrollFraction = 0f,
                        updatedAt = migrated.lastRecordedAt
                            .takeIf { it > 0 } ?: now,
                        deviceId = ""
                    )
                )
                progressRestored++
                if (orderedChapters.isEmpty()) {
                    chaptersRead += positionIndex + 1
                }
            }
            val inserted = Book(
                id = bookId,
                title = migrated.title,
                author = migrated.author,
                coverUrl = migrated.thumbnailUrl,
                sourceType = SourceType.EXTENSION,
                extensionId = extension?.id,
                remoteId = migrated.url.takeIf { it.isNotBlank() },
                totalChapters = totalChapters,
                addedAt = now,
                updatedAt = now,
                inLibrary = migrated.inLibrary
            )
            applyShelves(bookId, migrated)
            applyHistory(inserted, migrated, extension)
            applyStatus(bookId, migrated)
        }

        val settingsApplied = if (library.settings.isEmpty()) {
            emptyList()
        } else {
            settingsApplier?.invoke(library.settings) ?: emptyList()
        }

        return AppResult.Ok(
            Report(
                formatName = library.formatName,
                addedBooks = added,
                alreadyPresent = already,
                chaptersImported = chaptersImported,
                chaptersRead = chaptersRead,
                matchedBooks = matched,
                unmatchedTitles = unmatched,
                categoriesNoted = if (shelfDao == null) {
                    library.categories
                } else {
                    library.categories.filter { category ->
                        shelvesApplied.none {
                            SyncKeys.normalise(it) ==
                                SyncKeys.normalise(category)
                        }
                    }
                },
                shelvesApplied = shelvesApplied,
                historyWritten = historyWritten,
                settingsApplied = settingsApplied,
                progressRestored = progressRestored
            )
        )
    }

    /** Move an existing book's progress FORWARD to the
     * backup's position, never back. True when it moved. */
    private suspend fun advanceProgress(
        bookId: Long,
        migrated: MigratedBook,
        now: Long
    ): Boolean {
        val target = maxOf(
            migrated.lastReadChapterIndex ?: -1,
            migrated.chapters.indexOfLast { it.read }
        )
        if (target < 0) return false
        val current = progressDao.getForBook(bookId)
        if (current != null && current.chapterIndex >= target) {
            return false
        }
        val total = maxOf(
            migrated.totalChapters, migrated.chapters.size
        )
        progressDao.upsert(
            ReadingProgress(
                bookId = bookId,
                chapterId = current?.chapterId ?: 0L,
                chapterIndex = target,
                charOffset = 0,
                fraction = if (total <= 0) {
                    current?.fraction ?: 0f
                } else {
                    (target + 1).toFloat() / total
                },
                scrollFraction = 0f,
                updatedAt = now,
                deviceId = current?.deviceId ?: ""
            )
        )
        return true
    }

    // -- matching -----------------------------------------------------------------

    /** Name matching, honestly heuristic: the backup's source name
     * against the installed extension's display name or package id,
     * normalised the same way book keys are. */
    fun matchExtension(
        book: MigratedBook,
        extensions: List<InstalledExtension>
    ): InstalledExtension? {
        if (book.sourceName.isBlank()) return null
        val wanted = SyncKeys.normalise(book.sourceName)
        return extensions.firstOrNull { extension ->
            SyncKeys.normalise(extension.displayName) == wanted ||
                SyncKeys.normalise(extension.packageId).contains(wanted) ||
                wanted.contains(SyncKeys.normalise(extension.displayName))
        }
    }

    private fun bookKey(book: MigratedBook): String =
        SyncKeys.normalise(book.title) + "|" + SyncKeys.normalise(book.author)

    private suspend fun existingKeys(): Set<String> =
        bookDao.allBooks().map { book ->
            SyncKeys.normalise(book.title) + "|" + SyncKeys.normalise(book.author)
        }.toSet()

    /** Merges a backup's read marks into an existing book's chapters
     * (matched by chapter address, falling back to position).
     * Returns how many chapters were newly marked read. */
    private suspend fun mergeReadState(book: Book, migrated: MigratedBook): Int {
        val position = migrated.lastReadChapterIndex ?: -1
        if (migrated.chapters.none { it.read } && position < 0) return 0
        val local = chapterDao.forBook(book.id)
        if (local.isEmpty()) return 0
        var positionRead = 0
        if (position >= 0) {
            // Chapters up to the recorded position were read.
            for (chapter in local) {
                if (chapter.index <= position && !chapter.read) {
                    chapterDao.setRead(chapter.id, true)
                    positionRead++
                }
            }
        }
        val ordered = orderChapters(migrated.chapters)
        var newlyRead = 0
        ordered.forEachIndexed { position, migratedChapter ->
            if (!migratedChapter.read) return@forEachIndexed
            val target = local.firstOrNull {
                !migratedChapter.url.isBlank() && it.remoteId == migratedChapter.url
            } ?: local.getOrNull(position)
            if (target != null && !target.read) {
                chapterDao.setRead(target.id, true)
                newlyRead++
            }
        }
        return newlyRead + positionRead
    }

    /** Reading order: by chapter number when the backup has them,
     * else by the source's own order, else the file's order. */
    private fun orderChapters(chapters: List<MigratedChapter>): List<MigratedChapter> =
        when {
            chapters.all { it.number != null } -> chapters.sortedBy { it.number }
            chapters.all { it.sourceOrder != null } ->
                chapters.sortedBy { it.sourceOrder }
            else -> chapters
        }
}
