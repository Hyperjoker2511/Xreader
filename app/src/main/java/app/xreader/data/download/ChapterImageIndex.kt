package app.xreader.data.download

import app.xreader.data.db.Chapter
import app.xreader.data.db.DownloadState
import app.xreader.data.files.BookStorage
import app.xreader.domain.content.ChapterBlock
import app.xreader.domain.content.ChapterContent
import java.io.File
import kotlinx.serialization.json.Json

/**
 * Dec7 update (§A2, Goldfish corrections C-5…C-8): the ONE place
 * that knows which `img-*` files a book's stored chapter bodies
 * reference — the reference set every deletion decision in the
 * storage workstream (eviction, Clean cache, the reconciliation
 * sweep, automatic maintenance) is built from.
 *
 * C-5 — the referenced set of one chapter body is, exactly:
 *  - every [ChapterBlock.Image] file name, walked RECURSIVELY
 *    (images nest inside [ChapterBlock.FootnoteBox] entries, and
 *    a footnote box can itself sit inside a footnote entry),
 *  - plus [ChapterContent.pages] downloaded page file names
 *    (manga chapters carry pages, not blocks; a page's
 *    `localFile` is already the full on-disk `img-…` name),
 *  - plus the media-overlay audio asset name
 *    ([ChapterContent.mediaOverlay] — overlay audio is stored
 *    through the same `img-` prefix as images,
 *    `BookStorage.copyIntoContentDir`).
 * Image block names are base names; on disk they live as
 * `img-<fileName>` (BookStorage.chapterImageRelative, and the
 * reader's own resolution at ReaderViewModel/MainScaffold).
 * Anything outside this definition is NOT deletable on the
 * strength of a scan.
 *
 * C-6 — a chapter body file that EXISTS but fails to decode
 * freezes its book's whole `img-*` set for the pass: the scan
 * reports [BookScan.frozen] and every caller must leave the
 * book's images untouched (the chapter wins). A body file that
 * is simply missing contributes no references and no freeze —
 * its images are orphans, the sweep's ordinary prey.
 *
 * C-7 — scans are cached per book, keyed by a signature of the
 * book's stored body files (name + length + mtime of every
 * `.json` in the content dir, translations included). A content
 * write rewrites a body file, so the signature moves and the
 * next scan is fresh; an unchanged book is never re-parsed.
 * Callers additionally only scan when a pass actually needs the
 * set (eviction scans only once the measured total is over the
 * cap).
 *
 * Only `.json` body files are ever decoded: every production
 * chapter body is a `.json` written by
 * [BookStorage.writeChapterContent] /
 * [BookStorage.writeTranslatedContent]. A row pointing at any
 * other file contributes no references and cannot freeze.
 */
class ChapterImageIndex(private val storage: BookStorage) {

    /** One book's scan result. */
    data class BookScan(
        /** chapterId → on-disk `img-…` names that chapter's body
         * references. Only rows whose body decoded appear. */
        val referencedByChapter: Map<Long, Set<String>>,
        /** Names referenced by the book's stored translations
         * (`tr-<chapterId>.json` bodies ride beside the
         * originals and reference the same image pool). */
        val translationRefs: Set<String>,
        /** C-6: a stored body existed but would not decode. */
        val frozen: Boolean,
        /** Live chapter rows whose body file decoded — the
         * C-9 sweep fence counts these. */
        val decodableChapters: Int
    ) {
        /** Every on-disk name any live body of this book
         * references — the never-delete set for this book. */
        val allReferenced: Set<String> by lazy {
            val all = HashSet<String>(translationRefs)
            for (refs in referencedByChapter.values) all += refs
            all
        }

        fun refsOf(chapterId: Long): Set<String> =
            referencedByChapter[chapterId] ?: emptySet()
    }

    private val json = Json { ignoreUnknownKeys = true }

    private data class Cached(val signature: String, val scan: BookScan)

    private val cache =
        java.util.concurrent.ConcurrentHashMap<Long, Cached>()

    /** Drop one book's cached scan (explicit invalidation seam
     * for writers that bypass the body files' own mtimes). */
    fun invalidate(bookId: Long) {
        cache.remove(bookId)
    }

    fun invalidateAll() {
        cache.clear()
    }

    private fun contentDirFile(bookId: Long): File =
        storage.resolve("content/$bookId")

    /** The `.json` body files currently in the book's content
     * dir (chapter bodies + `tr-` translations), by name. */
    private fun bodyFiles(bookId: Long): List<File> =
        contentDirFile(bookId).listFiles()
            ?.filter { it.isFile && it.name.endsWith(".json") }
            ?.sortedBy { it.name }
            ?: emptyList()

    private fun signatureOf(files: List<File>): String =
        files.joinToString("|") { f ->
            "${f.name}:${f.length()}:${f.lastModified()}"
        }

    /**
     * Scan [bookId]'s live chapter bodies. [chapters] is the
     * book's full row list (any origin — USER downloads and
     * pinned chapters reference images too, and their references
     * protect those files exactly like a cached body's do, C-8).
     * Cached per C-7; the decode itself is plain file IO, so
     * callers run it on an IO dispatcher.
     */
    fun scan(bookId: Long, chapters: List<Chapter>): BookScan {
        val files = bodyFiles(bookId)
        val signature = signatureOf(files)
        cache[bookId]?.let { cached ->
            if (cached.signature == signature) return cached.scan
        }
        val byName = files.associateBy { it.name }
        val referencedByChapter = HashMap<Long, Set<String>>()
        var translationRefs: Set<String> = emptySet()
        var frozen = false
        var decodable = 0
        for (chapter in chapters) {
            val path = chapter.contentPath ?: continue
            val fileName = path.substringAfterLast('/')
            if (!fileName.endsWith(".json")) continue
            val file = byName[fileName] ?: continue // missing ≠ corrupt
            val content = decode(file)
            if (content == null) {
                frozen = true
                continue
            }
            decodable++
            referencedByChapter[chapter.id] = referencedNames(content)
        }
        // Translations: separate body files, same image pool. An
        // undecodable translation freezes the book too — it is a
        // live chapter body whose references cannot be known.
        val translations = HashSet<String>()
        for (file in files) {
            if (!file.name.startsWith("tr-")) continue
            val content = decode(file)
            if (content == null) {
                frozen = true
                continue
            }
            translations += referencedNames(content)
        }
        translationRefs = translations
        val scan = BookScan(
            referencedByChapter = referencedByChapter,
            translationRefs = translationRefs,
            frozen = frozen,
            decodableChapters = decodable
        )
        cache[bookId] = Cached(signature, scan)
        return scan
    }

    private fun decode(file: File): ChapterContent? = runCatching {
        json.decodeFromString(
            ChapterContent.serializer(), file.readText()
        )
    }.getOrNull()

    /** C-8's storage-side race rule: a book is BUSY — no eviction
     * or sweep pass may touch its images — while any of its
     * chapter rows is mid-download (QUEUED / DOWNLOADING /
     * PARTIAL page fill) or a write temp (`.tmp` / `.part`) sits
     * in its content dir (BookStorage.writeAtomic and the
     * download road both land through temp siblings). A book at
     * rest has neither, however recently it was written. */
    fun isBusy(bookId: Long, chapters: List<Chapter>): Boolean {
        for (chapter in chapters) {
            when (chapter.downloadState) {
                DownloadState.QUEUED,
                DownloadState.DOWNLOADING,
                DownloadState.PARTIAL -> return true
                else -> Unit
            }
        }
        val children = contentDirFile(bookId).listFiles() ?: return false
        return children.any {
            it.name.endsWith(".tmp") || it.name.endsWith(".part")
        }
    }

    /** The `img-*` files physically in the book's content dir,
     * name → bytes. A plain directory listing (no body parsing):
     * the cheap stage-1 measure eviction's over-cap trigger and
     * the sweep's orphan walk both ride on. */
    fun imageFileSizes(bookId: Long): Map<String, Long> {
        val dir = contentDirFile(bookId)
        val children = dir.listFiles() ?: return emptyMap()
        val sizes = HashMap<String, Long>()
        for (child in children) {
            if (child.isFile && child.name.startsWith("img-")) {
                sizes[child.name] = child.length()
            }
        }
        return sizes
    }

    /** Code 139 (B6/1c): one book's chapter-picture measure —
     * the `img-*` bytes physically in its content dir, split by
     * the same C-5 reference scan the reap consumes. This is a
     * SUB-MEASURE of the content dir's bytes (the pictures
     * already sit inside Storage's "Reading cache" figure via
     * the unowned remainder) — it is displayed as an "of which"
     * line and must never be added into a storage total. */
    data class PictureMeasure(
        val totalBytes: Long,
        val referencedBytes: Long,
        val orphanedBytes: Long
    )

    /** Measure [bookId]'s chapter pictures: [imageFileSizes]
     * for the total, [scan]'s `allReferenced` (C-5 semantics —
     * FootnoteBox recursion, manga pages, media-overlay audio)
     * for the split. A frozen book's references are unknowable,
     * so its whole total reports as referenced and nothing as
     * orphaned — the measure never calls a protected picture
     * an orphan. */
    fun measurePictures(bookId: Long, chapters: List<Chapter>): PictureMeasure {
        val sizes = imageFileSizes(bookId)
        if (sizes.isEmpty()) return PictureMeasure(0L, 0L, 0L)
        val total = sizes.values.sum()
        val scan = scan(bookId, chapters)
        if (scan.frozen) return PictureMeasure(total, total, 0L)
        var referenced = 0L
        for ((name, size) in sizes) {
            if (name in scan.allReferenced) referenced += size
        }
        return PictureMeasure(
            totalBytes = total,
            referencedBytes = referenced,
            orphanedBytes = total - referenced
        )
    }

    /** Delete one `img-*` file by on-disk name. Returns the bytes
     * actually freed (0 when the file was already gone or the
     * delete failed — a failed delete is the next pass's orphan,
     * never a crash). */
    fun deleteImage(bookId: Long, fileName: String): Long {
        val file = File(contentDirFile(bookId), fileName)
        if (!file.isFile) return 0L
        val size = file.length()
        return if (runCatching { file.delete() }.getOrDefault(false)) {
            storage.invalidateBookFilesSize(bookId)
            size
        } else {
            0L
        }
    }

    companion object {
        /** C-5: the on-disk names one decoded body references. */
        fun referencedNames(content: ChapterContent): Set<String> {
            val out = HashSet<String>()
            collectBlocks(content.blocks, out)
            content.pages?.pages?.forEach { page ->
                page.localFile?.let { out += it }
            }
            content.mediaOverlay?.audioFileName?.let {
                out += "img-$it"
            }
            return out
        }

        private fun collectBlocks(
            blocks: List<ChapterBlock>,
            out: MutableSet<String>
        ) {
            for (block in blocks) {
                when (block) {
                    is ChapterBlock.Image -> out += "img-${block.fileName}"
                    is ChapterBlock.FootnoteBox ->
                        for (entry in block.entries) {
                            collectBlocks(entry.blocks, out)
                        }
                    else -> Unit
                }
            }
        }
    }
}
