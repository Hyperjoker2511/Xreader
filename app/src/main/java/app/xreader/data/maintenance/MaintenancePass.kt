package app.xreader.data.maintenance

import android.content.Context
import app.xreader.data.db.BookDao
import app.xreader.data.db.BookFormat
import app.xreader.data.db.ChapterDao
import app.xreader.data.db.DownloadQueueDao
import app.xreader.data.db.InstalledExtensionDao
import app.xreader.data.db.QueueState
import app.xreader.data.db.SourceType
import app.xreader.data.download.BodyOrigin152
import app.xreader.data.download.CacheEviction152
import app.xreader.data.download.ChapterImageIndex
import app.xreader.data.extension.DiagnosticLog
import app.xreader.data.files.BookStorage
import app.xreader.data.files.StorageMeter
import java.io.File
import kotlinx.coroutines.flow.first

/**
 * Dec7 update (§A2 Amendment 1 + §A4, Goldfish C-26): THE
 * maintenance pass — one implementation, one name, three doors:
 * the at-start threshold pass (which is also §A2.4(c)'s startup
 * eviction, merged here per C-26), the 24 h periodic worker,
 * and Customise → Storage's "Run maintenance now". The FIRST
 * pass an updated install ever runs is the Amendment-1
 * reconciliation sweep, and its reclaimed files + bytes are
 * recorded separately ([MaintenancePrefs.recordSweep]) so the
 * Storage screen can show the headline once, in plain words.
 *
 * What a pass cleans — the safe classes only:
 *  - orphaned `img-*` files (the §A2 reconciliation logic, run
 *    routinely): files no live chapter body references, under
 *    the C-9 fence below;
 *  - over-cap read cache, through [CacheEviction152] (which
 *    itself only acts when a cap is actually exceeded);
 *  - stale temp files (downloads-temp, import staging) and the
 *    generic cache dir, age-guarded;
 *  - stale updater APKs, through the updater's own
 *    phase-guarded sweep;
 *  - whole file trees of book ids whose rows are gone, through
 *    [BookStorage.sweepOrphanedBookFiles] — the no-row case the
 *    C-9 fence defers to it.
 *
 * What it NEVER touches: library books and their files, reading
 * progress / bookmarks / highlights (database state, never
 * storage prey), USER downloads, stored covers, and any image
 * a live chapter references. Anything doubtful is left alone.
 *
 * The C-9 fence (binding on the sweep and on every routine
 * pass), as widened by code 139 (Goldfish B3+B4): in-place
 * books (`documentUri != null`) and prepare-landed books
 * (local EPUB/PDF) are out; a book on the active download
 * queue is out; a book whose provider row is absent or
 * `needsRepair` is out (the §8.3/§12.7 exemption, carried
 * over explicitly from CacheEviction152 — B3); a book with a
 * download/prepare write in flight (C-8) or an undecodable
 * body (C-6, reported to Diagnostics) is out for this pass.
 * Code 139 REMOVED the one remaining gate — "at least one
 * decodable chapter body" — so a fully-evicted book (every
 * body cleared, its pictures left behind) is reapable: that
 * exclusion was exactly the deepest leak case. Books with NO
 * chapter rows at all stay out of the image reap; their trees
 * are Phase 2's business. References stay ChapterImageIndex's
 * per-book C-5 set (`scan.allReferenced`): an image any live
 * body of the book references — USER downloads included — is
 * never an orphan.
 *
 * Code 139 (plan 1a): [reapOrphanedImages] is THE one
 * orphan-reaping road. Its three doors are this pass (the
 * one-time sweep, the widened re-sweep and the routine
 * automatic pass) and AppContainer.cleanCache (Clear caches),
 * which calls it after its own body deletion with a fresh
 * re-scan. No door carries its own copy of the logic.
 */
class MaintenancePass(
    context: Context,
    private val bookDao: BookDao,
    private val chapterDao: ChapterDao,
    private val downloadQueueDao: DownloadQueueDao,
    private val extensionDao: InstalledExtensionDao,
    private val storage: BookStorage,
    private val imageIndex: ChapterImageIndex,
    private val eviction: CacheEviction152,
    private val prefs: MaintenancePrefs,
    /** The updater's own orphan-APK sweep (phase-guarded inside
     * UpdateDownloadManager: a ready or in-flight download is
     * untouchable there). Injected so this pass never reaches
     * into the updater's state itself. */
    private val sweepStaleUpdaterApks: () -> Unit
) {

    private val appContext: Context = context.applicationContext
    private val cacheDir: File get() = appContext.cacheDir
    private val notifier = MaintenanceNotifier(appContext)

    enum class Trigger { START, PERIODIC, MANUAL }

    data class PassResult(
        val bytesFreed: Long,
        val filesDeleted: Int,
        /** True when this pass was the one-time sweep. */
        val wasSweep: Boolean,
        val sweepBytes: Long,
        val sweepFiles: Int,
        /** Code 139 (B1): true when this pass was the WIDENED
         * re-sweep owed to an install that already ran an older
         * sweep version; [resweepBytes]/[resweepFiles] are then
         * the orphan reap's reclaim, also recorded on
         * MaintenanceSettings as the re-sweep's own report line.
         * (On a re-sweep pass [sweepBytes]/[sweepFiles] carry
         * the same orphan figures, for existing readers.) */
        val wasResweep: Boolean = false,
        val resweepBytes: Long = 0L,
        val resweepFiles: Int = 0
    )

    /**
     * The at-start door (C-26): the one-time sweep runs on the
     * first start of the updated build whatever the switch says
     * (it is the update's own reconciliation, not a recurring
     * job); after that, an at-start pass runs only when storage
     * has crossed the threshold AND automatic maintenance is on.
     *
     * Code 139 (B1): an install whose stored sweep version is
     * below [MaintenancePrefs.CURRENT_SWEEP_VERSION] — every
     * install that ran 138's narrower sweep — is owed the
     * widened re-sweep, and it runs on the first start of the
     * new build on the same unconditional terms as the original
     * sweep (NOT gated by the 120 MB threshold or the switch).
     */
    suspend fun runAtStart() {
        val settings = prefs.settings.first()
        if (!settings.sweepDone ||
            settings.sweepVersion < MaintenancePrefs.CURRENT_SWEEP_VERSION
        ) {
            runPass(Trigger.START, notify = false)
            return
        }
        if (!settings.autoEnabled) return
        val contentBytes = StorageMeter.dirSize(File(storage.filesDir, "content"))
        val cacheBytes = StorageMeter.dirSize(cacheDir)
        if (contentBytes > BodyOrigin152.TEXT_CAP_BYTES +
            BodyOrigin152.IMAGE_CAP_BYTES ||
            cacheBytes > CACHE_THRESHOLD_BYTES
        ) {
            runPass(Trigger.START, notify = false)
        }
    }

    /** One full pass. Every phase is contained: a failure in one
     * class is recorded and the rest still run. */
    suspend fun runPass(trigger: Trigger, notify: Boolean): PassResult {
        val settings = prefs.settings.first()
        // B1: a pass is the first sweep when no sweep has run,
        // and the widened RE-sweep when an older-version sweep
        // has. Either way the orphan reap's reclaim is recorded
        // separately (under its own report line) exactly once.
        val isFirstSweep = !settings.sweepDone
        val isResweep = settings.sweepDone &&
            settings.sweepVersion < MaintenancePrefs.CURRENT_SWEEP_VERSION
        val isSweep = isFirstSweep || isResweep
        var bytes = 0L
        var files = 0
        var sweepBytes = 0L
        var sweepFiles = 0

        // Phase 1: orphaned img-* reaping under the C-9 fence.
        val orphan = runCatching { reapOrphanedImages() }
            .onFailure { recordFailure("orphan-images", it) }
            .getOrDefault(0L to 0)
        bytes += orphan.first
        files += orphan.second
        if (isSweep) {
            sweepBytes = orphan.first
            sweepFiles = orphan.second
        }

        // Phase 2: whole trees of row-less book ids (the C-9
        // deferral target), measured before the reap so the
        // pass can report them.
        val rowless = runCatching { reapRowlessBookFiles() }
            .onFailure { recordFailure("rowless-books", it) }
            .getOrDefault(0L to 0)
        bytes += rowless.first
        files += rowless.second

        // Phase 3: over-cap read cache (§A2.4(c), inside the
        // same pass per C-26). Eviction is a no-op under cap.
        val evicted = runCatching { eviction.enforce() }
            .onFailure { recordFailure("eviction", it) }
            .getOrNull()
        if (evicted != null) bytes += evicted.bytesFreed

        // Phase 4: temp classes, age- and in-flight-guarded.
        val temp = runCatching { cleanTempClasses() }
            .onFailure { recordFailure("temp", it) }
            .getOrDefault(0L to 0)
        bytes += temp.first
        files += temp.second

        // Phase 5: stale updater APKs (the updater's own
        // phase-guarded sweep; its bytes are not counted here —
        // the updater reports its own state).
        runCatching { sweepStaleUpdaterApks() }
            .onFailure { recordFailure("updater-apks", it) }

        if (isFirstSweep) {
            prefs.recordSweep(sweepFiles, sweepBytes)
        } else if (isResweep) {
            // B1: the re-sweep gets its OWN record (bytes + file
            // count) for its own Storage report line — the 138
            // sweep's headline and shown-flag stay untouched.
            prefs.recordResweep(sweepFiles, sweepBytes)
        }
        prefs.recordPass(System.currentTimeMillis(), bytes, files)
        if (notify && bytes >= MaintenanceNotifier.NOTIFY_THRESHOLD_BYTES) {
            notifier.showCleanedUp(bytes, files)
        }
        return PassResult(
            bytesFreed = bytes,
            filesDeleted = files,
            wasSweep = isSweep,
            sweepBytes = sweepBytes,
            sweepFiles = sweepFiles,
            wasResweep = isResweep,
            resweepBytes = if (isResweep) sweepBytes else 0L,
            resweepFiles = if (isResweep) sweepFiles else 0
        )
    }

    /**
     * Code 139 (plan 1a): THE one orphan-reaping road —
     * (bytes, files) reclaimed by deleting every `img-*` in a
     * book's content dir that no living chapter row of that
     * book references (per-book C-5 semantics:
     * [ChapterImageIndex.BookScan.allReferenced], which covers
     * USER chapters exactly like cached ones, so a USER
     * chapter's referenced pictures are never orphans by
     * construction). Called by this pass (sweep, re-sweep and
     * routine doors) and by AppContainer.cleanCache after its
     * body deletion. `internal` so the container can reach the
     * same road; there is no second implementation.
     *
     * The fence (B3+B4 — every C-9 gate carried, ONE removed):
     * documentUri in-place books out; LOCAL_FILE EPUB/PDF
     * prepare-landed books out; active download queue out;
     * absent/`needsRepair` provider out (B3 — the explicit
     * CacheEviction152 §8.3/§12.7 predicate, which this pass
     * lacked in 138); C-8 busy out; C-6 frozen out. REMOVED in
     * 139: the `decodableChapters < 1` exclusion — a
     * fully-evicted book's scan simply references nothing
     * (missing bodies are not corrupt, C-6), so all its
     * leftover pictures are orphans. A book with NO chapter
     * rows is still skipped: row-less trees are
     * [reapRowlessBookFiles]' business, never this road's.
     */
    internal suspend fun reapOrphanedImages(): Pair<Long, Int> {
        var bytes = 0L
        var files = 0
        val activeQueueBookIds = runCatching {
            downloadQueueDao.active().map { it.bookId }.toSet()
        }.getOrDefault(emptySet())
        for (book in bookDao.allBooks()) {
            // C-9 fence, cheap gates first.
            if (book.documentUri != null) continue
            if (book.sourceType == SourceType.LOCAL_FILE &&
                (book.localFormat == BookFormat.EPUB ||
                    book.localFormat == BookFormat.PDF)
            ) {
                continue // prepare-landed: out of the sweep
            }
            if (book.id in activeQueueBookIds) continue
            // B3: the needs-repair / absent-provider exemption —
            // the same predicate CacheEviction152.enforce()
            // applies (its §8.3/§12.7 exempt set): an EXTENSION
            // book whose provider row is missing or flagged
            // needsRepair cannot re-fetch anything, so its
            // pictures are never reaped.
            if (book.sourceType == SourceType.EXTENSION) {
                val providerRow = book.extensionId?.let {
                    runCatching { extensionDao.getById(it) }.getOrNull()
                }
                if (providerRow == null || providerRow.needsRepair) continue
            }
            val chapters = chapterDao.forBook(book.id)
            if (chapters.isEmpty()) continue // row-less: Phase 2's road
            if (imageIndex.isBusy(book.id, chapters)) continue // C-8
            val scan = imageIndex.scan(book.id, chapters)
            if (scan.frozen) { // C-6
                DiagnosticLog.record(
                    tag = "maintenance",
                    message = "A stored chapter of \"${book.title}\" " +
                        "could not be read back, so this book's " +
                        "pictures were left untouched by maintenance.",
                    detail = "bookId=${book.id}"
                )
                continue
            }
            // Code 139 (B4/1b): NO decodableChapters gate here —
            // fully-evicted books (scan.decodableChapters == 0)
            // fall through and are reaped of every picture no
            // living row references.
            val onDisk = imageIndex.imageFileSizes(book.id)
            for ((name, size) in onDisk) {
                if (name in scan.allReferenced) continue
                val freed = imageIndex.deleteImage(book.id, name)
                if (freed > 0L || !File(
                        storage.resolve("content/${book.id}"), name
                    ).exists()
                ) {
                    bytes += size
                    files++
                }
            }
        }
        return bytes to files
    }

    /** (bytes, files) reclaimed from book ids with no row —
     * measured first, then reaped by BookStorage's own sweep. */
    private suspend fun reapRowlessBookFiles(): Pair<Long, Int> {
        val validIds = bookDao.allBooks().map { it.id }.toSet()
        val orphans =
            (storage.bookIdsOnDisk() + storage.coverBookIdsOnDisk()) - validIds
        if (orphans.isEmpty()) return 0L to 0
        var bytes = 0L
        var files = 0
        for (id in orphans) {
            for (root in listOf("content", "books", "lore-art")) {
                val dir = File(storage.filesDir, "$root/$id")
                dir.walkTopDown().forEach { f ->
                    if (f.isFile) {
                        bytes += f.length()
                        files++
                    }
                }
            }
            storage.coversDir().listFiles()?.forEach { child ->
                if (child.isFile &&
                    child.name.substringBefore('.').toLongOrNull() == id
                ) {
                    bytes += child.length()
                    files++
                }
            }
        }
        storage.sweepOrphanedBookFiles(validIds)
        return bytes to files
    }

    /** (bytes, files) reclaimed from the temp classes. */
    private suspend fun cleanTempClasses(): Pair<Long, Int> {
        var bytes = 0L
        var files = 0
        val now = System.currentTimeMillis()

        // downloads-temp: never an in-flight download's part file
        // (the same guard Clean cache uses), and nothing fresh.
        val inFlightIds = runCatching {
            downloadQueueDao.observeAll().first()
                .filter {
                    it.state != QueueState.DONE &&
                        it.state != QueueState.FAILED &&
                        it.state != QueueState.CANCELLED
                }
                .map { it.id }.toSet()
        }.getOrDefault(emptySet())
        storage.downloadsTempDir().listFiles()?.forEach { child ->
            val itemId = child.name.removePrefix("queue-")
                .removeSuffix(".part").toLongOrNull()
            if (itemId != null && itemId in inFlightIds) {
                return@forEach // in flight — not maintenance prey
            }
            if (now - child.lastModified() < TEMP_FRESH_MS) return@forEach
            val size = StorageMeter.dirSize(child)
            if (runCatching { child.deleteRecursively() }
                    .getOrDefault(false)
            ) {
                bytes += size
                files++
            }
        }

        // Import staging: a live import's staging is fresh; only
        // day-old leftovers of crashed imports are prey.
        storage.importStagingRoot().listFiles()?.forEach { child ->
            if (now - child.lastModified() < STALE_MS) return@forEach
            val size = StorageMeter.dirSize(child)
            if (runCatching { child.deleteRecursively() }
                    .getOrDefault(false)
            ) {
                bytes += size
                files++
            }
        }

        // The generic cache dir: everything rebuildable, but the
        // named live caches keep their own house rules — Coil's
        // image cache trims itself by its cap, the listening
        // cache has its own clear on the Storage screen, and the
        // updater's directory is phase 5's business.
        cacheDir.listFiles()?.forEach { child ->
            if (child.name in SPARED_CACHE_DIRS) return@forEach
            if (now - child.lastModified() < STALE_MS) return@forEach
            val size = StorageMeter.dirSize(child)
            if (runCatching { child.deleteRecursively() }
                    .getOrDefault(false)
            ) {
                bytes += size
                files++
            }
        }
        return bytes to files
    }

    private fun recordFailure(phase: String, error: Throwable) {
        DiagnosticLog.record(
            tag = "maintenance",
            message = "One part of maintenance ($phase) could not " +
                "finish: ${error.javaClass.simpleName}. The rest " +
                "of the pass still ran.",
            detail = error.message?.take(120) ?: ""
        )
    }

    companion object {
        /** At-start threshold for the cache dir (the content side
         * uses the §A2 caps themselves). */
        private const val CACHE_THRESHOLD_BYTES: Long = 100L * 1024 * 1024

        /** A downloads-temp entry younger than this may belong
         * to work that just landed; leave it for the next pass. */
        private const val TEMP_FRESH_MS: Long = 60L * 60 * 1000

        /** Staging / cache entries younger than a day are never
         * maintenance prey. */
        private const val STALE_MS: Long = 24L * 60 * 60 * 1000

        /** Cache-dir children with their own house rules. */
        private val SPARED_CACHE_DIRS =
            setOf("image_cache", "voice", "updates")
    }
}
