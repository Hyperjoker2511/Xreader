package app.xreader.data.foryou

import app.xreader.core.error.AppResult
import app.xreader.data.db.Book
import app.xreader.data.extension.ContentAccess
import app.xreader.data.extension.ContentVisibility
import app.xreader.data.extension.MediaKind
import app.xreader.data.extension.WorkMatcher
import app.xreader.data.library.ReadingStatus
import app.xreader.di.AppContainer
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** Code 140 (Item 2b): the AniList manga picks' state. */
sealed interface AniListPicksState {
    /** No refresh has run yet this process. */
    data object Idle : AniListPicksState

    /** A refresh is on the wire / matching right now. */
    data object Loading : AniListPicksState

    /** Picks are ready. [picks] are matched, openable
     * [PoolBook]s, NOT yet library-filtered — the library
     * exclusion is display-time, in SourcesViewModel. */
    data class Ready(val picks: List<PoolBook>) : AniListPicksState

    /** Retained for shape compatibility only: since code
     * 141 (2c) the empty-seed case runs a seedless fetch
     * instead (code 142: the AniList charts), so this state
     * is no longer emitted. */
    data object NoTaste : AniListPicksState

    /** AniList could not be reached (HTTP 429 included) or
     * a reply could not be read. The page falls back to the
     * source-pool manga area; nothing throws to the UI. */
    data object Failed : AniListPicksState
}

/** One aggregated AniList candidate, keyed by its AniList
 * media id (the stable identity — dedupe, seed exclusion
 * and aggregation all key on it, never on titles). */
private data class AniListCandidate(
    val mediaId: Long,
    val romaji: String?,
    val english: String?,
    val averageScore: Int?,
    val isAdult: Boolean,
    var seedCount: Int = 0,
    var ratingSum: Int = 0
) {
    /** The title live searches and display matching try:
     * the English form when AniList has one, else romaji. */
    val searchTitle: String?
        get() = english?.takeIf { it.isNotBlank() }
            ?: romaji?.takeIf { it.isNotBlank() }

    /** Every non-empty normalised title key this candidate
     * may match under. A candidate whose titles both
     * normalise to "" gets NO keys and so can never match
     * by title (the CJK residual, acknowledged in the plan). */
    val titleKeys: Set<String>
        get() = listOfNotNull(romaji, english)
            .map { WorkMatcher.normaliseTitle(it) }
            .filter { it.isNotEmpty() }
            .toSet()
}

/** The persisted cache shape (filesDir/anilist/manga-picks.json). */
@Serializable
private data class AniListPicksCache(
    /** Sorted seed BOOK ids, joined — never titles. */
    val seedKey: String,
    val fetchedAtMillis: Long,
    val picks: List<CachedPick> = emptyList()
)

@Serializable
private data class CachedPick(
    val extensionId: Long,
    val sourceId: String,
    val sourceName: String,
    val remoteId: String,
    val title: String,
    val author: String? = null,
    val coverUrl: String? = null,
    val kind: String? = null
) {
    fun toPoolBook(): PoolBook = PoolBook(
        extensionId = extensionId,
        sourceId = sourceId,
        sourceName = sourceName,
        remoteId = remoteId,
        title = title,
        author = author,
        coverUrl = coverUrl,
        kind = kind
    )

    companion object {
        fun of(book: PoolBook): CachedPick = CachedPick(
            extensionId = book.extensionId,
            sourceId = book.sourceId,
            sourceName = book.sourceName,
            remoteId = book.remoteId,
            title = book.title,
            author = book.author,
            coverUrl = book.coverUrl,
            kind = book.kind
        )
    }
}

/** The outcome of one seed's GraphQL call. */
private sealed interface SeedFetch {
    /** The seed media was found: its AniList id + its
     * recommendation nodes, already parsed. */
    data class Found(
        val mediaId: Long,
        val nodes: List<Pair<Int, AniListCandidate>>
    ) : SeedFetch

    /** AniList answered but has no such media (a miss is
     * not a failure — the seed simply seeds nothing). */
    data object NoMatch : SeedFetch

    /** Transport / HTTP / parse failure. */
    data object Failure : SeedFetch
}

/**
 * Code 140 (Item 2b): manga recommendations powered by
 * AniList's public GraphQL API (no auth, no account, no
 * token), matched onto the reader's own installed manga
 * sources so every shown pick is a real, openable book.
 *
 * Process-shared like [ForYouPoolService] (every dependency
 * comes from the one AppContainer). Seeds: up to
 * [MAX_SEEDS] library manga the reader is Reading or has
 * Completed, most recently updated first. One GraphQL query
 * per seed fetches that seed media's recommendations;
 * candidates aggregate by AniList media id. Matching runs
 * persisted pool snapshots first, then guarded live
 * searches; the result is cached in memory and in ONE file
 * under filesDir/anilist/ (NEVER filesDir/foryou —
 * ForYouStore.loadAll decodes every *.json there as a
 * SourceSnapshot). Library exclusion is NOT applied here:
 * SourcesViewModel filters these picks through
 * ForYouRanker.isInLibrary at display time, so a book added
 * to the library disappears without waiting for the cache.
 */
class AniListMangaService private constructor(
    private val container: AppContainer
) {

    private val cacheFile = File(
        File(container.applicationContext.filesDir, "anilist"),
        "manga-picks.json"
    )

    private val json = Json { ignoreUnknownKeys = true }

    /** The service's own scope: a refresh belongs to the
     * service, not to whichever screen asked first. */
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default
    )

    private val _state =
        MutableStateFlow<AniListPicksState>(AniListPicksState.Idle)
    val state: StateFlow<AniListPicksState> = _state.asStateFlow()

    private val refreshMutex = Mutex()

    // Code 143 (A1): phase timings of the current/last
    // refresh for the round instrument (the SourcesViewModel
    // reads them at round close): the seed pass's matching
    // time, the charts snapshot-match phase, the charts live
    // phase. Written only inside a refresh (the mutex keeps
    // refreshes serial), read via [takePhaseTimings].
    private var perfSeedMatchMs = 0L
    private var perfSnapshotMatchMs = 0L
    private var perfLiveMatchMs = 0L

    /** The phase timings since the last take:
     * (seed match ms, snapshot match ms, live match ms). */
    fun takePhaseTimings(): Triple<Long, Long, Long> {
        val taken = Triple(
            perfSeedMatchMs, perfSnapshotMatchMs, perfLiveMatchMs
        )
        perfSeedMatchMs = 0L
        perfSnapshotMatchMs = 0L
        perfLiveMatchMs = 0L
        return taken
    }

    /** The Recommend page's trigger (via
     * SourcesViewModel.onRecommendVisible). */
    fun start() = refreshIfNeeded()

    /** Refresh unless one is already running; a fresh cache
     * for the same seed set (< 24 h) is served instead of
     * any network call. Cheap to call on every visit. */
    fun refreshIfNeeded() {
        scope.launch {
            if (!refreshMutex.tryLock()) return@launch
            try {
                refresh()
            } finally {
                refreshMutex.unlock()
            }
        }
    }

    private suspend fun refresh() {
        try {
            // ── Seeds (real APIs only): library books,
            // kinds from the resolver, status from the
            // BookMeta sidecar — mirroring the taste
            // derivation in SourcesViewModel.
            val books = container.database.bookDao()
                .observeAllBooks().first()
            val library = books.filter {
                it.inLibrary && it.mergedIntoId == null
            }
            val kinds = container.bookKindResolver.kindsOf(library)
            val metas = container.bookMetaPrefs.all.first()
            val seeds = library
                .filter { kinds[it.id] == MediaKind.MANGA }
                .filter { book ->
                    metas[book.id]?.status == ReadingStatus.READING ||
                        metas[book.id]?.status == ReadingStatus.COMPLETED
                }
                .sortedByDescending { it.updatedAt }
                .take(MAX_SEEDS)
            // Code 142 (Item 4, correction 10): the merged
            // result (seed picks + chart picks) caches under
            // ONE key in the existing single-entry cache
            // file — (seedKey ?: "noseed") + "|charts". The
            // seed-set key is built from seed BOOK IDS
            // (sorted) — never titles (a CJK title normalises
            // to "" and would collapse distinct seed sets).
            // The cache file holds exactly one entry:
            // pre-142 seed-only / "trending" entries simply
            // miss once under the new key and are replaced —
            // format-compatible, not coexisting.
            val seedKey: String? = if (seeds.isEmpty()) {
                null
            } else {
                seeds.map { it.id }.sorted().joinToString(",")
            }
            val mergedKey = (seedKey ?: "noseed") + CHARTS_KEY_SUFFIX
            val now = System.currentTimeMillis()
            val cache = loadCache()
            if (cache != null && cache.seedKey == mergedKey &&
                now - cache.fetchedAtMillis < CACHE_FRESH_MS
            ) {
                _state.value = AniListPicksState.Ready(
                    cache.picks.map { it.toPoolBook() }
                )
                return
            }
            _state.value = AniListPicksState.Loading
            val visibility = container.sourcePrefs
                .contentVisibility.first()
            // One seen-set SHARED by both passes (correction
            // 9): a book matched by the seed pass is never
            // re-matched (or duplicated) by the charts pass.
            val seenSiteKeys = HashSet<String>()
            // ── Pass 1: seeds (existing pipeline, MAX_PICKS
            // applied, otherwise byte-for-byte the existing
            // behaviour). Code 142 (correction 9): a
            // seed-fetch Failure no longer aborts the whole
            // refresh — it degrades to charts-only, recorded
            // to DiagnosticLog.
            var seedPicks: List<PoolBook> = emptyList()
            if (seedKey != null) {
                // One GraphQL query per seed; aggregate by
                // AniList media id.
                val seedMediaIds = HashSet<Long>()
                val candidates =
                    LinkedHashMap<Long, AniListCandidate>()
                var seedFetchFailed = false
                for (seed in seeds) {
                    when (val fetched = fetchSeed(seed)) {
                        is SeedFetch.Failure -> {
                            seedFetchFailed = true
                            break
                        }
                        is SeedFetch.NoMatch -> Unit
                        is SeedFetch.Found -> {
                            seedMediaIds += fetched.mediaId
                            for ((rating, node) in fetched.nodes) {
                                val agg = candidates.getOrPut(node.mediaId) {
                                    AniListCandidate(
                                        mediaId = node.mediaId,
                                        romaji = node.romaji,
                                        english = node.english,
                                        averageScore = node.averageScore,
                                        isAdult = node.isAdult
                                    )
                                }
                                agg.seedCount++
                                agg.ratingSum += rating
                            }
                        }
                    }
                }
                if (seedFetchFailed) {
                    app.xreader.data.extension.DiagnosticLog.record(
                        "anilist-manga",
                        "a seed fetch failed — this refresh " +
                            "runs charts-only"
                    )
                } else {
                    val ranked = candidates.values
                        // A seed never recommends itself.
                        .filter { it.mediaId !in seedMediaIds }
                        // The per-item adult gate: AniList has no
                        // MIXED tier, so an adult candidate is
                        // dropped whenever adult content is not
                        // fully shown. (The pool's source-level
                        // ContentAccess gate applies separately,
                        // to matching sources, below.)
                        .filter {
                            !it.isAdult ||
                                visibility == ContentVisibility.SHOW_ALL
                        }
                        .sortedWith(
                            compareByDescending<AniListCandidate> { it.seedCount }
                                .thenByDescending { it.ratingSum }
                                .thenByDescending { it.averageScore ?: 0 }
                        )
                    val seedMatchStart =
                        System.currentTimeMillis()
                    seedPicks = matchToSources(
                        ranked, visibility,
                        seenSiteKeys = seenSiteKeys
                    )
                    perfSeedMatchMs +=
                        System.currentTimeMillis() - seedMatchStart
                }
            }
            var merged: List<PoolBook> = seedPicks
            if (seedPicks.isNotEmpty()) {
                _state.value = AniListPicksState.Ready(seedPicks)
            }
            // ── Pass 2: the AniList charts (corrections
            // 9/11/12) — Popular chart order, then Trending
            // chart order, deduped by media id BEFORE
            // matching, through the same pipeline with the
            // pick cap unbounded, a 120-attempt live-search
            // budget and a 300 s wall-clock deadline for the
            // live phase. Snapshot-matched picks publish as
            // soon as snapshot matching completes (only when
            // non-empty); live searches then extend the list
            // progressively. The charts run regardless of
            // seeds, so the side is long with no library
            // manga at all.
            val chartCandidates = fetchCharts(visibility)
            if (chartCandidates != null) {
                val basePicks = merged
                val chartPicks = matchToSources(
                    ranked = chartCandidates,
                    visibility = visibility,
                    maxPicks = Int.MAX_VALUE,
                    liveSearchBudget = CHART_LIVE_SEARCH_BUDGET,
                    liveSearchDeadlineMs =
                        CHART_LIVE_SEARCH_DEADLINE_MS,
                    seenSiteKeys = seenSiteKeys,
                    onSnapshotMatched = { snapshotPicks ->
                        if (snapshotPicks.isNotEmpty()) {
                            _state.value = AniListPicksState.Ready(
                                basePicks + snapshotPicks
                            )
                        }
                    },
                    onPicksGrown = { grownPicks ->
                        _state.value = AniListPicksState.Ready(
                            basePicks + grownPicks
                        )
                    }
                )
                merged = merged + chartPicks
            }
            // ── Completion (corrections 9/10/12): the merged
            // result is written ONCE, here, after the live
            // phase has ended. Failed only when neither pass
            // produced anything AND no usable cache exists —
            // a usable (stale) cache is served rather than
            // failing the side.
            when {
                merged.isNotEmpty() -> {
                    saveCache(
                        AniListPicksCache(
                            seedKey = mergedKey,
                            fetchedAtMillis =
                                System.currentTimeMillis(),
                            picks = merged.map { CachedPick.of(it) }
                        )
                    )
                    _state.value = AniListPicksState.Ready(merged)
                }
                cache != null -> {
                    _state.value = AniListPicksState.Ready(
                        cache.picks.map { it.toPoolBook() }
                    )
                }
                else -> {
                    _state.value = AniListPicksState.Failed
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Never a throw across to the UI — and never
            // Failed after a successful publish (correction
            // 12): if an intermediate Ready already went out,
            // it stands with the picks published so far.
            if (_state.value !is AniListPicksState.Ready) {
                _state.value = AniListPicksState.Failed
            }
        }
    }

    /**
     * Code 142 (Item 4): the AniList charts — TWO paged
     * GraphQL Page queries, `sort: POPULARITY_DESC`
     * (Popular) and `sort: TRENDING_DESC` (Latest/Trending),
     * each [CHART_PER_PAGE] per page for up to
     * [CHART_MAX_PAGES] pages, stopping on
     * `pageInfo.hasNextPage == false`, with the adult gate
     * exactly as the old trending query applied it (API-level
     * `isAdult: false` unless SHOW_ALL, plus the post-filter
     * below). Candidates merge into ONE ordered list —
     * Popular chart order first, then Trending chart order —
     * deduped by AniList media id BEFORE matching (a title
     * on both charts keeps its Popular position).
     *
     * Failure of one chart ≠ failure of the side: a chart
     * whose page 1 fails contributes nothing; a later page
     * failing keeps the pages already read. Null only when
     * NEITHER chart answered a single page. AniList request
     * count per refresh: ≤ 5 seed queries + ≤ 8 chart pages
     * = ≤ 13, sequential, no retries.
     */
    private suspend fun fetchCharts(
        visibility: ContentVisibility
    ): List<AniListCandidate>? {
        val byMediaId = LinkedHashMap<Long, AniListCandidate>()
        var anyPageAnswered = false
        for (sort in listOf("POPULARITY_DESC", "TRENDING_DESC")) {
            var page = 1
            var hasNextPage = true
            while (page <= CHART_MAX_PAGES && hasNextPage) {
                val result = fetchChartPage(sort, page, visibility)
                    ?: break
                anyPageAnswered = true
                for (candidate in result.first) {
                    byMediaId.putIfAbsent(candidate.mediaId, candidate)
                }
                hasNextPage = result.second
                page++
            }
        }
        if (!anyPageAnswered) return null
        // The per-item adult gate, as on the seed path (the
        // query's isAdult argument already applies it; this
        // keeps the invariant if AniList widens a reply).
        return byMediaId.values.filter {
            !it.isAdult ||
                visibility == ContentVisibility.SHOW_ALL
        }
    }

    /** One chart page: candidates in API order + the page's
     * hasNextPage. Null on any transport / HTTP / parse
     * failure (an empty Page is a successful empty list). */
    private suspend fun fetchChartPage(
        sort: String,
        page: Int,
        visibility: ContentVisibility
    ): Pair<List<AniListCandidate>, Boolean>? {
        val payload = buildJsonObject {
            put(
                "query",
                JsonPrimitive(chartQuery(sort, visibility))
            )
            put(
                "variables",
                buildJsonObject {
                    put("page", JsonPrimitive(page))
                    put("perPage", JsonPrimitive(CHART_PER_PAGE))
                }
            )
        }
        val request = Request.Builder()
            .url(ANILIST_URL)
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .post(payload.toString().toRequestBody(JSON_MEDIA))
            .build()
        val bodyText = withContext(Dispatchers.IO) {
            runCatching {
                container.anilistClient.newCall(request).execute()
                    .use { response ->
                        if (!response.isSuccessful) return@runCatching null
                        response.body?.string()
                    }
            }.getOrNull()
        } ?: return null
        val root = runCatching {
            Json.parseToJsonElement(bodyText).jsonObject
        }.getOrNull() ?: return null
        val pageObject = (root["data"] as? JsonObject)
            ?.get("Page") as? JsonObject ?: return null
        val media = pageObject["media"]?.jsonArray ?: return null
        val hasNextPage = (pageObject["pageInfo"] as? JsonObject)
            ?.get("hasNextPage")?.jsonPrimitive?.contentOrNull
            ?.toBoolean() ?: false
        val parsed = ArrayList<AniListCandidate>()
        for (element in media) {
            val item = element as? JsonObject ?: continue
            val mediaId = item["id"]?.jsonPrimitive?.intOrNull
                ?.toLong() ?: continue
            val title = item["title"] as? JsonObject
            parsed += AniListCandidate(
                mediaId = mediaId,
                romaji = title?.get("romaji")?.jsonPrimitive
                    ?.contentOrNull,
                english = title?.get("english")?.jsonPrimitive
                    ?.contentOrNull,
                averageScore = item["averageScore"]?.jsonPrimitive
                    ?.intOrNull,
                isAdult = item["isAdult"]?.jsonPrimitive
                    ?.contentOrNull?.toBoolean() ?: false
            )
        }
        return parsed to hasNextPage
    }

    /** One seed's GraphQL call on the plain
     * [AppContainer.anilistClient]. */
    private suspend fun fetchSeed(seed: Book): SeedFetch {
        val payload = buildJsonObject {
            put("query", JsonPrimitive(QUERY))
            put(
                "variables",
                buildJsonObject { put("search", JsonPrimitive(seed.title)) }
            )
        }
        val request = Request.Builder()
            .url(ANILIST_URL)
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .post(payload.toString().toRequestBody(JSON_MEDIA))
            .build()
        val bodyText = withContext(Dispatchers.IO) {
            runCatching {
                container.anilistClient.newCall(request).execute()
                    .use { response ->
                        if (!response.isSuccessful) return@runCatching null
                        response.body?.string()
                    }
            }.getOrNull()
        } ?: return SeedFetch.Failure
        val root = runCatching {
            Json.parseToJsonElement(bodyText).jsonObject
        }.getOrNull() ?: return SeedFetch.Failure
        val media = (root["data"] as? JsonObject)
            ?.get("Media") as? JsonObject
            ?: return SeedFetch.NoMatch
        val mediaId = media["id"]?.jsonPrimitive?.intOrNull?.toLong()
            ?: return SeedFetch.NoMatch
        val nodes = (media["recommendations"] as? JsonObject)
            ?.get("nodes")?.jsonArray.orEmpty()
        val parsed = ArrayList<Pair<Int, AniListCandidate>>()
        for (nodeElement in nodes) {
            val node = nodeElement as? JsonObject ?: continue
            val rec = node["mediaRecommendation"] as? JsonObject
                ?: continue
            val recId = rec["id"]?.jsonPrimitive?.intOrNull?.toLong()
                ?: continue
            val title = rec["title"] as? JsonObject
            parsed += (node["rating"]?.jsonPrimitive?.intOrNull ?: 0) to
                AniListCandidate(
                    mediaId = recId,
                    romaji = title?.get("romaji")?.jsonPrimitive
                        ?.contentOrNull,
                    english = title?.get("english")?.jsonPrimitive
                        ?.contentOrNull,
                    averageScore = rec["averageScore"]?.jsonPrimitive
                        ?.intOrNull,
                    isAdult = rec["isAdult"]?.jsonPrimitive
                        ?.contentOrNull?.toBoolean() ?: false
                )
        }
        return SeedFetch.Found(mediaId, parsed)
    }

    /**
     * Match ranked candidates onto installed manga sources:
     * persisted pool snapshots first (free), then guarded
     * live searches ([SEARCH_TIMEOUT_MS] each). Dedupe by
     * [PoolBook.siteKey] BEFORE the pick cap applies.
     *
     * Code 142 (Item 4, corrections 9/11/12): the cap and the
     * live-search budget are PARAMETERS. The seed pass calls
     * with the defaults ([MAX_PICKS], [MAX_LIVE_SEARCHES],
     * no deadline, no callbacks) and its behaviour is
     * otherwise byte-for-byte the existing one. The charts
     * pass calls with an unbounded cap, the 120-attempt
     * budget, the 300 s deadline, a seen-set SHARED with the
     * seed pass, and the progressive-publish callbacks: its
     * matching then runs in TWO phases — snapshot matching
     * over every candidate first ([onSnapshotMatched] fires
     * with the result), live searches afterwards
     * ([onPicksGrown] fires BATCHED — code 143, A1: the
     * first added pick publishes immediately, thereafter at
     * most once per 5 added picks or 500 ms, with a final
     * flush when the live phase ends; it used to fire per
     * single pick, and every republication re-ran the whole
     * Recommend transform). Snapshot matching precomputes each snapshot
     * book's normalised title ONCE per matching run (both
     * paths) — no per-candidate re-normalisation.
     */
    private suspend fun matchToSources(
        ranked: List<AniListCandidate>,
        visibility: ContentVisibility,
        maxPicks: Int = MAX_PICKS,
        liveSearchBudget: Int = MAX_LIVE_SEARCHES,
        liveSearchDeadlineMs: Long = Long.MAX_VALUE,
        seenSiteKeys: MutableSet<String> = HashSet(),
        onSnapshotMatched: (suspend (List<PoolBook>) -> Unit)? = null,
        onPicksGrown: (suspend (List<PoolBook>) -> Unit)? = null
    ): List<PoolBook> {
        if (ranked.isEmpty()) return emptyList()
        // The pool's persisted snapshots, freshest first —
        // read at matching time, after the GraphQL round,
        // so the pool's own disk load has landed.
        val snapshots = ForYouPoolService.shared(container)
            .snapshots.value
            .filter { it.mediaKind == MediaKind.MANGA.name }
            .sortedByDescending { it.fetchedAtMillis }
        val snapshotBooks = snapshots.flatMap { snapshot ->
            snapshot.books.map { entry ->
                PoolBook(
                    extensionId = snapshot.extensionId,
                    sourceId = snapshot.sourceId,
                    sourceName = snapshot.sourceName,
                    remoteId = entry.remoteId,
                    title = entry.title,
                    author = entry.author,
                    coverUrl = entry.coverUrl,
                    kind = entry.kind,
                    tagSlugs = entry.tagSlugs.toSet()
                )
            }
        }
        // Code 142 (correction 11): each snapshot book's
        // normalised title, computed ONCE for this run. A
        // book whose title normalises to "" can never match
        // (candidate title keys exclude ""), so it carries
        // no pair — the lookup below is exactly the old
        // per-comparison normalise-and-compare, precomputed.
        val snapshotByTitleKey: List<Pair<String, PoolBook>> =
            snapshotBooks.mapNotNull { book ->
                WorkMatcher.normaliseTitle(book.title)
                    .takeIf { it.isNotEmpty() }
                    ?.let { it to book }
            }
        // The live-search source set: enabled, MANGA, and
        // allowed by the reader's content preference —
        // snapshot-contributing sources first, then the rest.
        val snapshotSourceKeys = snapshots
            .map { it.extensionId to it.sourceId }.toSet()
        val handles = runCatching {
            container.extensionService.allSources()
        }.getOrDefault(emptyList())
            .filter { it.extension.enabled }
            .filter { handle ->
                container.extensionService.mediaKindOf(handle) ==
                    MediaKind.MANGA
            }
            .filter { handle ->
                ContentAccess.allows(
                    container.extensionService.contentRatingOf(handle),
                    visibility
                )
            }
            .sortedBy { handle ->
                if ((handle.extension.id to handle.source.id) in
                    snapshotSourceKeys
                ) {
                    0
                } else {
                    1
                }
            }
        val picks = ArrayList<PoolBook>()
        var liveSearches = 0
        // One live search against the source set, first
        // normalised-title match (romaji or english form)
        // wins; the attempt budget and the wall-clock
        // deadline are consulted per attempt by the callers
        // of this local helper through [liveSearches] and
        // the phase start they pass in.
        suspend fun liveMatch(
            candidate: AniListCandidate,
            phaseStartMillis: Long
        ): PoolBook? {
            val keys = candidate.titleKeys
            val title = candidate.searchTitle ?: return null
            for (handle in handles) {
                if (liveSearches >= liveSearchBudget) break
                if (System.currentTimeMillis() - phaseStartMillis >=
                    liveSearchDeadlineMs
                ) {
                    break
                }
                liveSearches++
                val page = withTimeoutOrNull(SEARCH_TIMEOUT_MS) {
                    container.extensionService.guarded(handle) {
                        it.search(title, 1)
                    }
                } ?: continue
                val books = when (page) {
                    is AppResult.Err -> continue
                    is AppResult.Ok -> page.value.books
                }
                val hit = books.firstOrNull { book ->
                    val key = WorkMatcher.normaliseTitle(book.title)
                    key.isNotEmpty() && key in keys
                } ?: continue
                return PoolBook(
                    extensionId = handle.extension.id,
                    sourceId = handle.source.id,
                    sourceName = handle.source.name,
                    remoteId = hit.id,
                    title = hit.title,
                    author = hit.author,
                    coverUrl = hit.coverUrl,
                    kind = hit.kind
                )
            }
            return null
        }
        if (onSnapshotMatched == null) {
            // ── The seed path: the existing single pass,
            // candidate by candidate (snapshot hit first,
            // live search otherwise), cap + budget applied
            // exactly as before.
            val phaseStart = System.currentTimeMillis()
            for (candidate in ranked) {
                if (picks.size >= maxPicks) break
                val keys = candidate.titleKeys
                if (keys.isEmpty()) continue
                // 1. Snapshot hit: the PoolBook is used as-is.
                val snapshotHit = snapshotByTitleKey
                    .firstOrNull { (key, _) -> key in keys }?.second
                if (snapshotHit != null) {
                    if (seenSiteKeys.add(snapshotHit.siteKey)) {
                        picks += snapshotHit
                    }
                    continue
                }
                // 2. Live search.
                val matched = liveMatch(candidate, phaseStart)
                if (matched != null &&
                    seenSiteKeys.add(matched.siteKey)
                ) {
                    picks += matched
                }
            }
            return picks.take(maxPicks)
        }
        // ── The charts path (correction 12): phase 1 matches
        // EVERY candidate against the snapshots (free) and
        // publishes before any live search runs; phase 2
        // live-searches the candidates the snapshots didn't
        // cover, bounded by the attempt budget AND the
        // wall-clock deadline — whichever ends first ends
        // the phase, and the picks matched so far are the
        // result.
        val liveCandidates = ArrayList<AniListCandidate>()
        val phaseOneStart = System.currentTimeMillis()
        for (candidate in ranked) {
            if (picks.size >= maxPicks) break
            val keys = candidate.titleKeys
            if (keys.isEmpty()) continue
            val snapshotHit = snapshotByTitleKey
                .firstOrNull { (key, _) -> key in keys }?.second
            if (snapshotHit != null) {
                if (seenSiteKeys.add(snapshotHit.siteKey)) {
                    picks += snapshotHit
                }
            } else {
                liveCandidates += candidate
            }
        }
        perfSnapshotMatchMs +=
            System.currentTimeMillis() - phaseOneStart
        onSnapshotMatched.invoke(picks.toList())
        val livePhaseStart = System.currentTimeMillis()
        // Code 143 (A1, C-A1-4): batched growth publishing —
        // first pick immediate (zero worst-case delay), then
        // at most one publish per BATCH_PICKS added picks or
        // BATCH_WINDOW_MS, and a flush when the phase ends.
        var growthPublishedSize = picks.size
        var growthPublishedAt = 0L
        var growthFirstDone = false
        for (candidate in liveCandidates) {
            if (picks.size >= maxPicks) break
            if (liveSearches >= liveSearchBudget) break
            if (System.currentTimeMillis() - livePhaseStart >=
                liveSearchDeadlineMs
            ) {
                break
            }
            val matched = liveMatch(candidate, livePhaseStart)
            if (matched != null &&
                seenSiteKeys.add(matched.siteKey)
            ) {
                picks += matched
                val nowMs = System.currentTimeMillis()
                if (!growthFirstDone ||
                    picks.size - growthPublishedSize >=
                    GROWTH_BATCH_PICKS ||
                    nowMs - growthPublishedAt >=
                    GROWTH_BATCH_WINDOW_MS
                ) {
                    onPicksGrown?.invoke(picks.toList())
                    growthFirstDone = true
                    growthPublishedSize = picks.size
                    growthPublishedAt = nowMs
                }
            }
        }
        if (growthFirstDone &&
            picks.size != growthPublishedSize
        ) {
            onPicksGrown?.invoke(picks.toList())
        }
        perfLiveMatchMs +=
            System.currentTimeMillis() - livePhaseStart
        return if (maxPicks == Int.MAX_VALUE) {
            picks
        } else {
            picks.take(maxPicks)
        }
    }

    private suspend fun loadCache(): AniListPicksCache? =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!cacheFile.isFile) {
                    null
                } else {
                    json.decodeFromString<AniListPicksCache>(
                        cacheFile.readText(Charsets.UTF_8)
                    )
                }
            }.getOrNull()
        }

    private suspend fun saveCache(cache: AniListPicksCache) {
        withContext(Dispatchers.IO) {
            runCatching {
                cacheFile.parentFile?.mkdirs()
                val tmp = File(cacheFile.parentFile, cacheFile.name + ".tmp")
                tmp.writeText(json.encodeToString(cache), Charsets.UTF_8)
                if (!tmp.renameTo(cacheFile)) {
                    tmp.copyTo(cacheFile, overwrite = true)
                    tmp.delete()
                }
            }
        }
    }

    companion object {
        const val ANILIST_URL = "https://graphql.anilist.co"

        /** Taste seeds per refresh (and so the AniList call
         * budget: one query per seed). */
        const val MAX_SEEDS = 5

        /** Recommendation nodes fetched per seed. */
        const val RECOMMENDATIONS_PER_PAGE = 25

        /** Live source searches per refresh — snapshot hits
         * are free and never counted. */
        const val MAX_LIVE_SEARCHES = 40

        /** Matched picks kept per refresh. */
        const val MAX_PICKS = 12

        /** Code 143 (A1, C-A1-4): the charts live phase's
         * growth-publish batching — after the first pick
         * (published immediately), at most one republication
         * per this many added picks or this many ms,
         * whichever comes first, plus a flush at phase end. */
        const val GROWTH_BATCH_PICKS = 5
        const val GROWTH_BATCH_WINDOW_MS = 500L

        /** One live search's timeout. */
        const val SEARCH_TIMEOUT_MS = 20_000L

        /** A cache younger than this, for the same seed set,
         * is served without any network call. */
        const val CACHE_FRESH_MS: Long = 24L * 60L * 60L * 1000L

        /** Code 142 (Item 4, correction 10): the merged
         * cache key's suffix — the merged seed+charts result
         * caches under (seedKey ?: "noseed") + this suffix in
         * the existing single-entry cache file. */
        const val CHARTS_KEY_SUFFIX = "|charts"

        /** Code 142 (Item 4): chart candidates per GraphQL
         * page. */
        const val CHART_PER_PAGE = 50

        /** Code 142 (Item 4): pages fetched per chart —
         * Popular and Trending each run up to this deep
         * (stopping on pageInfo.hasNextPage == false), so a
         * refresh issues at most 5 seed + 8 chart = 13
         * AniList requests. */
        const val CHART_MAX_PAGES = 4

        /** Code 142 (Item 4, correction 11): the chart
         * path's live-search budget — 120 attempts (one
         * attempt = one candidate × one source), counted
         * exactly as the seed path counts [MAX_LIVE_SEARCHES]. */
        const val CHART_LIVE_SEARCH_BUDGET = 120

        /** Code 142 (Item 4, correction 11): the chart
         * path's live-search wall-clock deadline — 300 s,
         * checked per candidate; whichever of this and
         * [CHART_LIVE_SEARCH_BUDGET] ends first ends the
         * live phase, and the picks matched so far are the
         * result. */
        const val CHART_LIVE_SEARCH_DEADLINE_MS = 300_000L

        /** Code 142 (Item 4): one chart page query — a Page
         * of manga by the given sort (POPULARITY_DESC or
         * TRENDING_DESC — internal constants only, never
         * user input), WITH pageInfo { hasNextPage } (the
         * old trending query never fetched it); adult titles
         * are excluded at the API unless the reader shows
         * all content — the old trending query's exact gate. */
        fun chartQuery(
            sort: String,
            visibility: ContentVisibility
        ): String {
            val adultClause = if (
                visibility == ContentVisibility.SHOW_ALL
            ) {
                ""
            } else {
                ", isAdult: false"
            }
            return "query (\$page: Int, \$perPage: Int) { " +
                "Page(page: \$page, perPage: \$perPage) { " +
                "pageInfo { hasNextPage } " +
                "media(type: MANGA, sort: $sort" +
                adultClause + ") { " +
                "id " +
                "title { romaji english } " +
                "averageScore " +
                "isAdult " +
                "} } }"
        }

        private val JSON_MEDIA = "application/json".toMediaType()

        /** The one GraphQL query per seed: the seed media's
         * own id (seed exclusion + aggregation identity)
         * plus its recommendation nodes. No coverImage, no
         * genres — display covers come from the matched
         * source's book, never from AniList. */
        const val QUERY: String =
            "query (\$search: String) { " +
                "Media(search: \$search, type: MANGA) { " +
                "id " +
                "recommendations(perPage: 25) { " +
                "nodes { " +
                "rating " +
                "mediaRecommendation { " +
                "id " +
                "title { romaji english } " +
                "averageScore " +
                "isAdult " +
                "} } } } }"

        @Volatile
        private var sharedInstance: AniListMangaService? = null

        /** The one service for the process. Every dependency
         * is an AppContainer singleton, so the first caller's
         * container is as good as any. */
        fun shared(container: AppContainer): AniListMangaService =
            sharedInstance ?: synchronized(this) {
                sharedInstance ?: AniListMangaService(container)
                    .also { sharedInstance = it }
            }
    }
}
