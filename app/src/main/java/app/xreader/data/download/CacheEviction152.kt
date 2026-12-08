package app.xreader.data.download

import app.xreader.data.db.BookDao
import app.xreader.data.db.ChapterDao
import app.xreader.data.db.InstalledExtensionDao
import app.xreader.data.files.BookStorage

/**
 * v1.5.2 fix (FIX-6b, §12.2/§12.7): the PRODUCTION eviction caller
 * for [BodyOrigin152.evictionPlan] — before this class the plan was
 * caller-less and reading accumulated AUTOMATIC bodies unbounded.
 *
 * Enforcement is a row+file transaction per victim: the body file
 * is deleted AND the chapter row's content path/state/origin are
 * cleared together, so eviction never manufactures a zombie
 * ("can't open this chapter"). Bodies of books whose provider is
 * absent or needs-repair are EXEMPT (§8.3/§12.7) until the user
 * deletes the book. The open book's current+next chapters are
 * pinned. USER downloads are never in the plan (AUTOMATIC only).
 *
 * Dec7 update (§A2): a chapter's weight is now its body PLUS the
 * `img-*` files its content references ([ChapterImageIndex],
 * C-5's recursive definition), and evicting a chapter unlinks
 * its images in the same act — a shared image dies only with
 * its last referencing chapter (the remaining set is computed
 * from every live body of the book: USER, pinned, exempt and
 * surviving chapters all protect what they reference). Before
 * this fix the images were never counted and never deleted:
 * the leak the storage audit convicted.
 *
 * C-7: the reference scan runs ONLY when the measured total
 * (body bytes + the content dirs' `img-*` bytes, a plain
 * listing) exceeds the cap, and scans are cached per book
 * until a body write moves their signature — a chapter landing
 * under the cap pays no re-scan.
 *
 * C-6/C-8: a book whose stored body will not decode (frozen) or
 * that has a download/prepare write in flight (busy) stands
 * outside the pass entirely — never a victim, and its bytes do
 * not count toward the cap total this pass, exactly like an
 * exempt book. A freeze is reported to Diagnostics.
 */
class CacheEviction152(
    private val bookDao: BookDao,
    private val chapterDao: ChapterDao,
    private val extensionDao: InstalledExtensionDao,
    private val storage: BookStorage,
    private val imageIndex: ChapterImageIndex = ChapterImageIndex(storage)
) {
    data class Result(val evictedChapterIds: List<Long>, val bytesFreed: Long)

    suspend fun enforce(openBookId: Long? = null, openChapterId: Long? = null): Result {
        val books = bookDao.allBooks()
        val exemptBookIds = HashSet<Long>()
        for (book in books) {
            val extId = book.extensionId
            if (book.sourceType == app.xreader.data.db.SourceType.EXTENSION) {
                val row = extId?.let { extensionDao.getById(it) }
                if (row == null || row.needsRepair) exemptBookIds += book.id
            }
        }
        // Pinned: the open book's current + next chapter.
        val pinned = HashSet<Long>()
        if (openBookId != null && openChapterId != null) {
            val chapters = chapterDao.forBook(openBookId)
            val idx = chapters.indexOfFirst { it.id == openChapterId }
            if (idx >= 0) {
                pinned += chapters[idx].id
                chapters.getOrNull(idx + 1)?.let { pinned += it.id }
            }
        }
        var freed = 0L
        val evicted = mutableListOf<Long>()
        // Per-kind caps: a book is image-kind when its stored kind is
        // MANGA; everything else rides the text cap. (Per-book
        // grouping keeps the accounting honest without a join.)
        val byKind = books.groupBy { it.kind == "MANGA" }
        for ((isImage, kindBooks) in byKind) {
            val cap = if (isImage) BodyOrigin152.IMAGE_CAP_BYTES
                else BodyOrigin152.TEXT_CAP_BYTES
            // Stage 1 (C-7): measure WITHOUT parsing any body —
            // body file lengths plus each book's `img-*` listing.
            // Books with a write in flight stand outside the pass
            // (C-8), as do exempt books (their bytes never counted
            // toward the cap, FIX-6e).
            val chaptersByBook = HashMap<Long, List<app.xreader.data.db.Chapter>>()
            val bodyBytes = HashMap<Long, Long>()
            val imageSizesByBook = HashMap<Long, Map<String, Long>>()
            val standingOutside = HashSet<Long>()
            var measuredTotal = 0L
            for (book in kindBooks) {
                val chapters = chapterDao.forBook(book.id)
                chaptersByBook[book.id] = chapters
                if (book.id in exemptBookIds ||
                    imageIndex.isBusy(book.id, chapters)
                ) {
                    standingOutside += book.id
                }
                var bookMeasured = 0L
                for (chapter in chapters) {
                    if (!BodyOrigin152.isCachedBody(chapter)) continue
                    val path = chapter.contentPath ?: continue
                    val bytes = runCatching { storage.resolve(path).length() }
                        .getOrDefault(0L)
                    bodyBytes[chapter.id] = bytes
                    if (book.id !in standingOutside) bookMeasured += bytes
                }
                val imageSizes = imageIndex.imageFileSizes(book.id)
                imageSizesByBook[book.id] = imageSizes
                if (book.id !in standingOutside) {
                    bookMeasured += imageSizes.values.sum()
                }
                measuredTotal += bookMeasured
            }
            if (measuredTotal <= cap) continue
            // Stage 2: the cap is actually exceeded — now the
            // reference scans (cached per book, C-7) price each
            // chapter exactly: body + its referenced images, a
            // shared image priced into the FIRST chapter (in
            // reading order) that references it so the kind total
            // counts every file once.
            val entries = mutableListOf<BodyOrigin152.BodyEntry>()
            val chapterById = HashMap<Long, app.xreader.data.db.Chapter>()
            val scans = HashMap<Long, ChapterImageIndex.BookScan>()
            for (book in kindBooks) {
                val chapters = chaptersByBook[book.id] ?: continue
                val outside = book.id in standingOutside
                var scan: ChapterImageIndex.BookScan? = null
                var frozen = false
                if (!outside) {
                    scan = imageIndex.scan(book.id, chapters)
                    scans[book.id] = scan
                    if (scan.frozen) {
                        frozen = true
                        app.xreader.data.extension.DiagnosticLog.record(
                            tag = "eviction",
                            message = "A stored chapter of \"${book.title}\" " +
                                "could not be read back, so this book's " +
                                "pictures were left untouched by cache " +
                                "eviction this pass.",
                            detail = "bookId=${book.id}"
                        )
                    }
                }
                val imageSizes = imageSizesByBook[book.id] ?: emptyMap()
                // Price shared files into the first referencing
                // chapter in reading order — USER and exempt
                // chapters take part in the walk (their files are
                // priced to them and so never inflate a cached
                // chapter's weight), they just never become
                // entries themselves.
                val priced = HashSet<String>()
                val weights = HashMap<Long, Long>()
                if (scan != null && !frozen) {
                    for (chapter in chapters) {
                        var weight = bodyBytes[chapter.id] ?: 0L
                        for (name in scan.refsOf(chapter.id)) {
                            if (priced.add(name)) {
                                weight += imageSizes[name] ?: 0L
                            }
                        }
                        weights[chapter.id] = weight
                    }
                }
                for (chapter in chapters) {
                    if (!BodyOrigin152.isCachedBody(chapter)) continue
                    chapterById[chapter.id] = chapter
                    val weight = weights[chapter.id]
                        ?: (bodyBytes[chapter.id] ?: 0L)
                    entries += BodyOrigin152.BodyEntry(
                        chapterId = chapter.id,
                        bytes = weight,
                        lastReadAt = chapter.updatedAt,
                        pinned = chapter.id in pinned,
                        evictionExempt = outside || frozen ||
                            book.id in exemptBookIds
                    )
                }
            }
            val plan = BodyOrigin152.evictionPlan(entries, cap)
            if (plan.isEmpty()) continue
            val planSet = plan.toSet()
            // The surviving reference set per book, computed once
            // per book that actually loses a chapter: every live
            // body NOT in the plan (USER, pinned, exempt, frozen
            // and surviving chapters alike) protects its images.
            val survivingRefs = HashMap<Long, Set<String>>()
            for (victimId in plan) {
                val chapter = chapterById[victimId] ?: continue
                val file = chapter.contentPath?.let { storage.resolve(it) }
                val size = file?.length() ?: 0L
                runCatching { file?.delete() }
                chapterDao.clearBody(victimId)
                evicted += victimId
                freed += size
                // Unlink the victim's images in the same act —
                // only those no surviving body references.
                val scan = scans[chapter.bookId] ?: continue
                val keep = survivingRefs.getOrPut(chapter.bookId) {
                    val refs = HashSet<String>(scan.translationRefs)
                    for ((otherId, otherRefs) in scan.referencedByChapter) {
                        if (otherId !in planSet) refs += otherRefs
                    }
                    refs
                }
                for (name in scan.refsOf(victimId)) {
                    if (name !in keep) {
                        freed += imageIndex.deleteImage(chapter.bookId, name)
                    }
                }
            }
        }
        return Result(evicted, freed)
    }
}
