package app.xreader.data.foryou

import app.xreader.core.error.AppResult
import app.xreader.data.db.Tag
import app.xreader.data.db.TagFollow
import app.xreader.data.extension.ContentAccess
import app.xreader.data.extension.ExtensionService
import app.xreader.data.extension.SourceHandle
import app.xreader.data.library.TagRegistry
import app.xreader.di.AppContainer
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** D1: how the pool fill-in is going — the Explore section's
 * "still filling in" label and its failed-source note read this. */
data class PoolProgress(
    /** start() has run at least once (snapshots read from disk). */
    val started: Boolean = false,
    /** A fetch round is on the wire right now (Q8's progressive
     * fill-in: the section renders from snapshots while this is
     * true and updates as each source lands). */
    val fillingIn: Boolean = false,
    /** Sources that failed this round AND have no snapshot to
     * fall back to — named in the pool note, never silent. */
    val failedSources: List<String> = emptyList()
)

/**
 * D1 (Dec-7 update, Goldfish C-18): the pool builder.
 *
 * One process-shared instance (every dependency comes from the
 * one AppContainer, so first-construction-wins is safe): the
 * Explore view model and the book-page view model observe the
 * SAME snapshots and the SAME fill-in, and a fetch round runs
 * at most once at a time however many surfaces ask.
 *
 * Fetch rule (C-18): on [start] — Explore open, or a book page
 * asking for its For You tab — snapshots load from disk FIRST
 * and publish immediately (cold Explore never waits on the
 * network), then each installed + shown source whose snapshot
 * is stale (absent or older than a day) is re-fetched in the
 * background, one at a time, publishing as each lands (Q8).
 * A failed fetch falls back to the source's last snapshot; a
 * source with no snapshot is skipped and named in
 * [PoolProgress.failedSources].
 *
 * Tag evidence: a Popular listing carries no tags, so each
 * book's tags are inferred on-device from its own description
 * (TagRegistry's synopsis rules — the app's existing INFERRED
 * evidence). Listings rarely carry descriptions, so the fetch
 * enriches a bounded number of books per source through the
 * source's own details() call. A book whose description can't
 * be read keeps empty tags: it counts in the pool but cannot
 * rank — nothing is invented for it.
 */
class ForYouPoolService private constructor(
    private val container: AppContainer
) {

    private val store = ForYouStore(
        File(container.applicationContext.filesDir, "foryou")
    )

    /** The builder's own scope: a fetch round belongs to the
     * pool, not to whichever screen asked first — leaving
     * Explore mid-fill must not cancel the fill. */
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default
    )

    private val _snapshots =
        MutableStateFlow<List<SourceSnapshot>>(emptyList())
    val snapshots: StateFlow<List<SourceSnapshot>> =
        _snapshots.asStateFlow()

    private val _progress = MutableStateFlow(PoolProgress())
    val progress: StateFlow<PoolProgress> = _progress.asStateFlow()

    @Volatile
    private var started = false

    /** Idempotent: read snapshots from disk, publish, then
     * refresh whatever is stale in the background. */
    fun start() {
        if (started) return
        started = true
        scope.launch {
            val onDisk = withContext(Dispatchers.IO) { store.loadAll() }
            _snapshots.value = onDisk
            _progress.value = _progress.value.copy(started = true)
            refreshStale()
        }
    }

    private suspend fun refreshStale() {
        val handles = runCatching {
            container.extensionService.allSources()
        }.getOrDefault(emptyList())
            .filter { it.extension.enabled }
        if (handles.isEmpty()) return
        val visibility = container.sourcePrefs
            .contentVisibility.first()
        val eligible = handles.filter { handle ->
            ContentAccess.allows(
                container.extensionService.contentRatingOf(handle),
                visibility
            )
        }
        val now = System.currentTimeMillis()
        val stale = eligible.filter { handle ->
            store.isStale(
                _snapshots.value.firstOrNull { snapshot ->
                    snapshot.extensionId == handle.extension.id &&
                        snapshot.sourceId == handle.source.id
                },
                now
            )
        }
        if (stale.isEmpty()) return
        _progress.value = _progress.value.copy(fillingIn = true)
        val failed = mutableListOf<String>()
        for (handle in stale) {
            val fetched = fetchSnapshot(handle)
            if (fetched != null) {
                store.save(fetched)
                _snapshots.value = _snapshots.value
                    .filterNot { snapshot ->
                        snapshot.extensionId == fetched.extensionId &&
                            snapshot.sourceId == fetched.sourceId
                    } + fetched
            } else {
                // Fall back to the last snapshot when one exists;
                // only a source with NOTHING on disk is named.
                val hasFallback = _snapshots.value.any { snapshot ->
                    snapshot.extensionId == handle.extension.id &&
                        snapshot.sourceId == handle.source.id
                }
                if (!hasFallback) failed += handle.source.name
            }
        }
        // Code 141 (C7/C8a): the failed list is born deduped
        // here, at its finalisation — and the deduped names
        // are recorded to DiagnosticLog (chunked) at this
        // same point, since per-source names never render
        // as page text anymore.
        val dedupedFailed = failed.distinct()
        recordFailedSources(dedupedFailed)
        _progress.value = _progress.value.copy(
            fillingIn = false,
            failedSources = dedupedFailed
        )
    }

    /** Code 141 (C7): record deduped failed-source names to
     * the tree's one recorder, joined and split into entries
     * of at most 330 chars, at most 5 entries, in order —
     * DiagnosticLog's own caps (5 entries, 340-char message)
     * stand unchanged. */
    private fun recordFailedSources(names: List<String>) {
        if (names.isEmpty()) return
        names.joinToString(", ")
            .chunked(330)
            .take(5)
            .forEach { chunk ->
                app.xreader.data.extension.DiagnosticLog.record(
                    "foryou-pool",
                    "sources that didn't answer: $chunk"
                )
            }
    }

    /** One source's fresh snapshot, or null on any failure
     * (timeout included — a wedged source costs its round,
     * never the pool's). */
    private suspend fun fetchSnapshot(
        handle: SourceHandle
    ): SourceSnapshot? {
        val page = withTimeoutOrNull(POPULAR_TIMEOUT_MS) {
            container.extensionService.guarded(handle) { source ->
                source.popular(1)
            }
        } ?: return null
        val books = when (page) {
            is AppResult.Err -> return null
            is AppResult.Ok -> page.value.books
        }
        var enrichBudget = MAX_DETAILS_PER_SOURCE
        val entries = books.map { book ->
            var tags = inferTags(book.description)
            if (tags.isEmpty() && enrichBudget > 0 &&
                book.description.isNullOrBlank()
            ) {
                enrichBudget--
                val detailed = withTimeoutOrNull(DETAILS_TIMEOUT_MS) {
                    container.extensionService.guarded(handle) { source ->
                        source.details(book)
                    }
                }
                if (detailed is AppResult.Ok) {
                    tags = inferTags(detailed.value.description)
                }
            }
            SnapshotBook(
                remoteId = book.id,
                title = book.title,
                author = book.author,
                coverUrl = book.coverUrl,
                kind = book.kind,
                tagSlugs = tags
            )
        }
        return SourceSnapshot(
            extensionId = handle.extension.id,
            sourceId = handle.source.id,
            sourceName = handle.source.name,
            mediaKind = container.extensionService
                .mediaKindOf(handle).name,
            fetchedAtMillis = System.currentTimeMillis(),
            books = entries
        )
    }

    private fun inferTags(description: String?): List<String> =
        description?.takeIf { it.isNotBlank() }
            ?.let { TagRegistry.extractFromSynopsis(it) }
            ?: emptyList()

    /** The follow-tags door (D1's honest empty state): follow
     * or unfollow a tag in place — the same writes TagPage
     * makes (the tag row is created on first follow). */
    fun setTagFollowed(slug: String, followed: Boolean) {
        scope.launch {
            val dao = container.database.tagDao()
            if (dao.tag(slug) == null) {
                dao.insertTag(
                    Tag(
                        slug = slug,
                        displayName = TagRegistry.displayFor(slug),
                        createdAt = System.currentTimeMillis()
                    )
                )
            }
            if (followed) {
                dao.follow(
                    TagFollow(
                        slug = slug,
                        followedAt = System.currentTimeMillis()
                    )
                )
            } else {
                dao.unfollow(slug)
            }
        }
    }

    companion object {
        const val POPULAR_TIMEOUT_MS = 60_000L
        const val DETAILS_TIMEOUT_MS = 20_000L

        /** Details() calls per source per round — the tag
         * evidence budget. Popular pages run 20–30 books; the
         * first ten carry the pool's ranking, the rest count
         * in the pool unranked until a later round. */
        const val MAX_DETAILS_PER_SOURCE = 10

        @Volatile
        private var sharedInstance: ForYouPoolService? = null

        /** The one pool for the process. Every dependency is
         * an AppContainer singleton, so the first caller's
         * container is as good as any. */
        fun shared(container: AppContainer): ForYouPoolService =
            sharedInstance ?: synchronized(this) {
                sharedInstance ?: ForYouPoolService(container)
                    .also { sharedInstance = it }
            }
    }
}
