package app.xreader.data.files

import java.io.File

/**
 * Storage accounting (v1.0.2, R07/G16): the user must be able to
 * tell valuable data (downloaded chapters, book files) from
 * rebuildable cache (covers, temp files) BEFORE deleting anything.
 * The categories map to BookStorage's real directories; "Other" is
 * whatever else lives under filesDir, computed as the remainder so
 * the rows always add up to the true total.
 */
data class StorageBreakdown(
    val downloadedTextBytes: Long,
    val bookFilesBytes: Long,
    val coverCacheBytes: Long,
    val tempBytes: Long,
    val otherBytes: Long,
    /** v1.5.2 fix (Track B, §12.9/§12.11): read-cache bodies
     * (AUTOMATIC origin) inside content/ — split out of
     * [downloadedTextBytes] by the DB-aware storage accounting
     * (CustomiseViewModel) so the storage screen's "Downloaded"
     * row means the ONE predicate, never the whole content dir.
     * The pure directory meter cannot know origins and leaves
     * this 0; the screen never reads the meter's raw split. */
    val cacheBodyBytes: Long = 0,
    /** Code 139 (B6/1c): the measured bytes of chapter pictures
     * (`img-*` files under content/) — a SUB-MEASURE of the
     * content figure above (those bytes already sit inside
     * [downloadedTextBytes]/[cacheBodyBytes] via the content
     * total and its unowned remainder). It is deliberately NOT
     * a summand of [totalBytes]: the Storage screen shows it
     * as an "of which: chapter pictures" line only. Measured
     * by walking the content dir for `img-*` files, never
     * derived by subtraction. The referenced/orphaned split of
     * the same figure lives on
     * ChapterImageIndex.PictureMeasure (it needs the chapter
     * rows and body scans the pure meter cannot see). */
    val chapterPicturesBytes: Long = 0
) {
    val totalBytes: Long
        get() = downloadedTextBytes + bookFilesBytes + coverCacheBytes +
            tempBytes + otherBytes + cacheBodyBytes
}

object StorageMeter {

    fun measure(filesDir: File): StorageBreakdown {
        val content = dirSize(File(filesDir, "content"))
        val books = dirSize(File(filesDir, "books"))
        val covers = dirSize(File(filesDir, "covers"))
        val temp = dirSize(File(filesDir, "downloads-temp"))
        // v1.0.6.2 (Gemini fix round, G6): import staging is temp
        // too — a crashed import used to strand its staged book
        // file in the unaccountable "Other" remainder, where the
        // cleanup flow could neither see nor clear it.
        val staging = dirSize(File(filesDir, "import-staging"))
        val total = dirSize(filesDir)
        val known = content + books + covers + temp + staging
        return StorageBreakdown(
            downloadedTextBytes = content,
            bookFilesBytes = books,
            coverCacheBytes = covers,
            tempBytes = temp + staging,
            otherBytes = (total - known).coerceAtLeast(0),
            chapterPicturesBytes = chapterPictureBytes(filesDir)
        )
    }

    /**
     * Code 139 (B6/1c): the total bytes of chapter pictures —
     * every `img-*` file under content/ (they live one level
     * down, in content/<bookId>/). A direct walk of the real
     * files, so the Storage screen's "Chapter pictures" line is
     * measured from disk like every other row.
     */
    fun chapterPictureBytes(filesDir: File): Long {
        val contentDir = File(filesDir, "content")
        if (!contentDir.exists()) return 0
        var sum = 0L
        val stack = ArrayDeque<File>()
        stack.add(contentDir)
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            val children = current.listFiles() ?: continue
            for (child in children) {
                if (child.isFile) {
                    if (child.name.startsWith("img-")) sum += child.length()
                } else {
                    stack.add(child)
                }
            }
        }
        return sum
    }

    /**
     * v1.3.1 (item 57): delete every child of [dir] (files and
     * sub-trees) while keeping [dir] itself — the exact
     * counterpart of [dirSize] for the cache directories:
     * measure with dirSize, clean with clearContents, and the
     * same measure must read ~0 afterwards. Missing dirs are a
     * no-op. Pure file IO — unit-tested on a seeded temp tree.
     */
    fun clearContents(dir: File) {
        if (!dir.exists()) return
        dir.listFiles()?.forEach { child ->
            runCatching { child.deleteRecursively() }
        }
    }

    fun dirSize(file: File): Long {
        if (!file.exists()) return 0
        if (file.isFile) return file.length()
        var sum = 0L
        val stack = ArrayDeque<File>()
        stack.add(file)
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            val children = current.listFiles() ?: continue
            for (child in children) {
                if (child.isFile) sum += child.length() else stack.add(child)
            }
        }
        return sum
    }

    /** Plain sizes: "812 KB", "1.4 MB", "2.31 GB". */
    fun formatBytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val units = listOf("KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unit = -1
        while (value >= 1024 && unit < units.lastIndex) {
            value /= 1024
            unit++
        }
        return if (value >= 100) "%.0f %s".format(value, units[unit])
        else "%.1f %s".format(value, units[unit])
    }
}
