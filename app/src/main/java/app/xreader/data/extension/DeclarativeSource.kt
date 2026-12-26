package app.xreader.data.extension

// Code map: Declarative source engine. Owns: learned/declared source catalogue, search, book, chapters, text. Must never break: honest errors, no fake empty/scrambled chapter, login gate solvable.

import app.xreader.core.error.AppResult
import app.xreader.domain.content.ChapterContent
import app.xreader.domain.content.ChapterPage
import app.xreader.domain.content.ChapterPages
import app.xreader.extensionapi.Source
import app.xreader.extensionapi.SourceBook
import app.xreader.extensionapi.SourceBookPage
import app.xreader.extensionapi.SourceChapter
import app.xreader.extensionapi.SourceChapterContent
import app.xreader.extensionapi.SourceContext
import app.xreader.extensionapi.SourceException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.net.URI
import java.net.URLEncoder

/**
 * The declarative engine (PLAN §5): interprets a [DeclarativeConfig] —
 * pure selector data, no code — as a [Source]. It fetches through the
 * context's host HTTP (so the whitelist/session/rate-limit apply) and
 * parses with jsoup directly (it IS host code; the API's parsed-
 * document facade exists for sandboxed kinds).
 *
 * Chapter HTML is converted to the app's [ChapterContent] model via
 * [HtmlToContent] and stashed in [lastChapterContent] /
 * [contentOf] — the extension API returns HTML strings, but the host's
 * own fetch path wants the normalised model; the service uses the
 * model when this source produced it.
 */
/**
 * v1.5.8 (D2 rule 3): WHICH ROAD supplied a declarative
 * chapter harvest — the provenance the sync seam stamps
 * completeness from. [ENDPOINT]: the declared JSON endpoint
 * road (or a direct JSON payload) answered, and its rows
 * passed provenance validation. [DOM]: the declared DOM
 * spec — the chapter road this source declares — answered
 * and validated. [FALLBACK]: the item-85 DOM substitution
 * supplied the rows after the declared endpoint road
 * answered nothing (only possible where the DOM spec is
 * scoped — see parseAllChaptersWalk). [UNPROVEN]: the
 * harvest lost (nearly) all its rows to provenance
 * validation, or otherwise cannot testify to its own
 * origin. FALLBACK and UNPROVEN results are stored as NO
 * chapters / a failed load by the sync seam — never
 * drop-reconciled, never stamped complete.
 */
enum class ChapterSuppliedBy { ENDPOINT, DOM, FALLBACK, UNPROVEN }

class DeclarativeSource(
    /** The rules this source runs on (exposed so the host can apply
     * the source's own cleaner rules in the fetch path). */
    val config: DeclarativeConfig,
    private val context: SourceContext,
    /** v1.3.4 (T1): the encrypted store the read-token
     * coordinator persists through (the app's SessionStore in
     * production; null in probes/tests that stay memory-only). */
    private val readTokenStore: SessionStore? = null,
    /** v1.5.5 (§2/§3): this source's rendered-session access —
     * the seam the render-backed endpoint fetch and the
     * post-solve in-WebView mint ride. Null whenever the host
     * built this source without a renderer (probes, JVM
     * tests); every road that needs it degrades to the plain
     * HTTP path it replaces, never to a guess. */
    private val sessionAccess: RenderedSessionAccess? = null
) : Source {

    /** v1.5.5 (§2/§3): how a [DeclarativeSource] reaches its
     * source's rendered session: the fetcher, the session key
     * its cookies live under, the permissions its hosts are
     * judged by, and the solved-at probe the mint order reads
     * (the [SessionSolvedRegistry] window). Built by
     * ExtensionService for installed sources; faked in tests. */
    data class RenderedSessionAccess(
        val fetcher: RenderedPageFetcher,
        val sessionKey: String,
        val permissions: ExtensionPermissions,
        val hasRecentSolve: () -> Boolean = { false }
    )

    /** The coordinator's in-WebView mint provider over
     * [sessionAccess] (null without one). Capability-scoped
     * by construction: it is only ever handed to the
     * coordinator for sources declaring a read-token endpoint
     * (see SessionCapabilityRouting). */
    private val webViewMintProvider: ReadTokenCoordinator.WebViewMintProvider? =
        sessionAccess?.let { access ->
            object : ReadTokenCoordinator.WebViewMintProvider {
                override suspend fun harvestToken(
                    parkUrl: String
                ): TokenHarvestResult? =
                    access.fetcher.harvestTokenInContext(
                        parkUrl, access.sessionKey, access.permissions
                    )

                override suspend fun mintInContext(
                    spec: OperationTokenSpec,
                    mintChapterId: String?,
                    parkUrl: String
                ): InContextFetchResult? {
                    // The transport switch copies the source's
                    // declared custom headers into the fetch —
                    // for a read-token source that is the
                    // JSON content type the mint endpoint
                    // demands (header bindings ride OkHttp on
                    // their own sources and are never routed
                    // here — the BOTI law).
                    val result = access.fetcher.fetchInContext(
                        url = spec.mintUrl,
                        parkUrl = parkUrl,
                        sessionKey = access.sessionKey,
                        permissions = access.permissions,
                        method = "POST",
                        body = spec.mintBody(mintChapterId),
                        headers = mapOf(
                            "Content-Type" to "application/json",
                            "Accept" to "application/json",
                            "X-Requested-With" to "XMLHttpRequest"
                        )
                    )
                    return when (result) {
                        is AppResult.Ok -> InContextFetchResult(
                            result.value.status, result.value.body
                        )
                        else -> null
                    }
                }
            }
        }

    /** True when this source's session was solved/saved
     * inside the §3 routing window. */
    private fun recentSolveNow(): Boolean =
        sessionAccess?.hasRecentSolve?.invoke() == true

    /** v1.5.5 (§2): the per-source walk lock — a render-backed
     * endpoint walk holds its source's WebView for the WHOLE
     * walk, so two walks of one source can never interleave
     * pages on the shared view. Reentrant: chaptersFirst's
     * single-shot leg nests parseAllChapters. Only render-
     * backed JSON-endpoint sources pay for a lock at all. */
    private inline fun <T> withEndpointWalkLock(block: () -> T): T {
        val pagination = config.details.chapters.pagination
        if (!config.needsRendering || pagination?.jsonArrayPath == null) {
            return block()
        }
        val lock = ENDPOINT_WALK_LOCKS.computeIfAbsent(config.id) {
            java.util.concurrent.locks.ReentrantLock()
        }
        lock.lock()
        try {
            return block()
        } finally {
            lock.unlock()
        }
    }

    override val id: String get() = config.id
    override val name: String get() = config.name
    override val lang: String get() = config.lang
    override val baseUrl: String get() = config.baseUrl

    /** One cached chapter: its normalised content AND the
     * parsed document it was converted from (v1.2.0, C2 — the
     * host's image pass reads image URLs from the document
     * instead of re-parsing the returned HTML). */
    private class CachedChapter(
        val content: ChapterContent,
        val document: Document
    )

    /** Normalised content of recent chapterContent() calls,
     * keyed by chapter id — the host's fetch path reads this.
     * v1.2.0 (audit #4): BOUNDED access-ordered LRU — the old
     * plain map held every chapter read for the process
     * lifetime (~100 chapters ≈ tens of MB that could never be
     * reclaimed, on a 2 GB tablet the app elsewhere caps at
     * 96 MB). A miss costs nothing but a re-read: callers
     * already treat null as "convert it yourself". */
    private val contentCache =
        object : LinkedHashMap<String, CachedChapter>(16, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, CachedChapter>
            ): Boolean = size > MAX_CONTENT_CACHE_ENTRIES
        }

    /** v1.5.3 (finding #4, item 15): gallery illustration
     * leads — chapter id → the gallery image URLs that open
     * that chapter, harvested ONCE per book when its chapter
     * list is resolved (see [harvestGalleryLeads]) and
     * prepended to the chapter's HTML by [chapterContent], so
     * the existing per-book image pipeline downloads them and
     * they land as leading image blocks. Only books whose
     * config declares [DeclarativeConfig.illustrations] ever
     * populate this. */
    private val galleryLeads =
        java.util.concurrent.ConcurrentHashMap<String, List<String>>()

    /** Book page URLs whose gallery harvest has already run
     * (successfully or not) on this instance — a failed or
     * empty gallery is never re-fetched once per chapter. */
    private val galleryHarvested =
        java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun contentOf(chapterId: String): ChapterContent? =
        synchronized(contentCache) { contentCache[chapterId]?.content }

    /** v1.2.0 (C2): the parsed document of a cached chapter, or
     * null when the chapter isn't cached (evicted / never read
     * through this instance) — callers fall back to parsing the
     * returned HTML themselves, exactly as before. */
    fun documentOf(chapterId: String): Document? =
        synchronized(contentCache) { contentCache[chapterId]?.document }

    private fun cacheChapter(chapterId: String, document: Document) {
        cacheChapter(
            chapterId,
            HtmlToContent.fromDocument(document, chapterId),
            document
        )
    }

    /** Manga programme (M1): cache a chapter whose normalised
     * content was built directly (an image chapter's page
     * list) rather than converted from its document. */
    private fun cacheChapter(
        chapterId: String,
        content: ChapterContent,
        document: Document
    ) {
        val cached = CachedChapter(content = content, document = document)
        synchronized(contentCache) { contentCache[chapterId] = cached }
    }

    /** Manga programme (M1): the ordered page list of a manga
     * chapter read through this instance, or null when the
     * chapter isn't cached (evicted / never read / not a
     * manga chapter) — the fetch path treats null as "no
     * page record", exactly like a [contentOf] miss. */
    fun pagesOf(chapterId: String): ChapterPages? =
        synchronized(contentCache) { contentCache[chapterId]?.content?.pages }

    // ── v1.3.3 (V132-CHECK 21): the chapter-walk budget ─────
    // One walk — however many pages it chains — gets a hard
    // wall-clock budget, so a list fetch on a stalling road
    // degrades instead of spinning forever: the progressive
    // road ends its chunk resumable, the full road reports
    // what it gathered with [lastWalkTruncated] set (the
    // sync layer then refuses to call the list complete).
    // Injectable so the gate can shrink it.
    internal var walkBudgetMs: Long = WALK_BUDGET_MS

    /** Wall-clock deadline of the walk in flight (0 = none). */
    private var walkDeadlineMs: Long = 0L

    /** True when the last full/progressive walk was cut by
     * the budget before its natural end. */
    var lastWalkTruncated: Boolean = false
        private set

    /** v1.5.8 (D2 rule 3): which road supplied the last
     * full walk's rows (parseAllChapters) — the refresh
     * road's provenance, read by the sync seam beside
     * [lastWalkTruncated]. Progressive chunks carry their
     * own copy on [ChapterChunk.suppliedBy]. */
    var lastWalkSuppliedBy: ChapterSuppliedBy = ChapterSuppliedBy.DOM
        private set

    private fun beginWalk() {
        walkDeadlineMs = System.currentTimeMillis() + walkBudgetMs
        lastWalkTruncated = false
    }

    /** True once the walk's budget is spent — the walk stops
     * at this page boundary and marks itself truncated. */
    private fun walkBudgetSpent(): Boolean {
        if (walkDeadlineMs > 0 &&
            System.currentTimeMillis() > walkDeadlineMs
        ) {
            lastWalkTruncated = true
            return true
        }
        return false
    }

    // ── listings ────────────────────────────────────────────────────

    override fun search(query: String, page: Int): SourceBookPage {
        val spec = config.search
            ?: throw SourceException("“$name” doesn't support search")
        if (spec.localFilter) return localFilterSearch(spec, query)
        return fetchListing(spec, query, page)
    }

    /** Memoised catalogue rows for local-filter search (one
     * fetch per source instance — see [ListSpec.localFilter]). */
    @Volatile
    private var localFilterCatalogue: List<app.xreader.extensionapi.SourceBook>? =
        null

    /**
     * v1.5.2 (FIX-14, gap G1): client-side search over the
     * source's own catalogue — the site's own search semantics
     * (Lnori's service worker, replicated): normalise the
     * query (trim + lowercase); a row matches when its
     * normalised TITLE or AUTHOR contains it; an empty query
     * matches the whole catalogue (the site's filter with an
     * empty string). The catalogue spec is fetched through the
     * ordinary listing road (its own selectors read the rows),
     * once per source instance. Results keep catalogue order
     * and never paginate (hasNextPage = false).
     */
    private fun localFilterSearch(
        spec: ListSpec,
        query: String
    ): SourceBookPage {
        // 1.9.14 microfix: cache only a NON-EMPTY catalogue
        // — an empty first answer (wall/transient) used to
        // poison every later search on this instance.
        val catalogue = localFilterCatalogue ?: synchronized(this) {
            localFilterCatalogue ?: fetchListing(spec, "", 1).books
                .also {
                    if (it.isNotEmpty()) localFilterCatalogue = it
                }
        }
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) {
            return SourceBookPage(catalogue, hasNextPage = false)
        }
        val hits = catalogue.filter { book ->
            book.title.lowercase().contains(needle) ||
                (book.author?.lowercase()?.contains(needle) == true)
        }
        return SourceBookPage(hits, hasNextPage = false)
    }

    /** 1.9.1 honest tabs: Popular exists only when the
     * config declares a popular list that is not the
     * latest list in disguise (same URL = same list). */
    // 1.9.2: identical Popular/Latest spec = ONE list.
    // Keep it as Popular, drop the Latest twin — never
    // both false (that hid the catalogue entirely).
    override val supportsPopular: Boolean
        get() = config.popular != null

    override val supportsLatest: Boolean
        get() {
            val latest = config.latest ?: return false
            val popular = config.popular ?: return true
            // 1.9.13: identity is URL + sort/localFilter/
            // row reading (SourceIsolation's one rule), not
            // URL alone — same-URL shelves sorted
            // differently are two real tabs (Cyrisia).
            return !SourceIsolation.sameCatalogueList(
                popular, latest
            )
        }

    override fun popular(page: Int): SourceBookPage =
        popular(page, prefetched = null)

    /** v1.2.1 (Defect 4): the popular read, handed a document
     * the CALLER just fetched for the listing URL (a Live
     * Source's derivation fetch) — the A2 threading pattern
     * applied to listings: on a rendered site the page is not
     * RENDERED twice for one catalogue open. The document is
     * used only when its own URL is the listing's URL;
     * anything else is ignored and the page is fetched
     * normally. */
    fun popular(page: Int, prefetched: Document?): SourceBookPage {
        // No fake Popular: never serve Latest/Search as it.
        val spec = config.popular
            ?: throw SourceException("“$name” has no popular list")
        return fetchListing(spec, "", page, prefetched)
    }

    override fun latest(page: Int): SourceBookPage {
        // No fake Latest: never serve Popular/Search as it.
        val spec = config.latest
            ?: throw SourceException("“$name” has no latest list")
        return fetchListing(spec, "", page)
    }

    /** 1.9.2: the source's first REAL list — Popular
     * when it has one, else Latest. Drives, sample
     * picking and shape judging use this instead of
     * assuming Popular exists. */
    fun firstList(page: Int): SourceBookPage =
        if (supportsPopular) popular(page) else latest(page)

    /** v1.0.2 (R24): the signed-in account's bookshelf page. Runs
     * through the same session-aware HTTP context as every other
     * call, so the user's assisted-login session applies. */
    fun bookshelf(page: Int): SourceBookPage {
        val spec = config.bookshelf
            ?: throw SourceException("“$name” doesn't know its account bookshelf")
        return fetchListing(spec, "", page)
    }

    private fun fetchListing(
        spec: ListSpec,
        query: String,
        page: Int,
        prefetched: Document? = null
    ): SourceBookPage {
        val url = resolveUrl(
            spec.url
                .replace("{query}", URLEncoder.encode(query, "UTF-8"))
                .replace("{page}", page.toString())
                .replace("{page0}", (page - 1).coerceAtLeast(0).toString())
        )
        val doc = if (spec.method.equals("POST", ignoreCase = true) && spec.body != null) {
            val body = spec.body
                .replace("{query}", URLEncoder.encode(query, "UTF-8"))
                .replace("{page}", page.toString())
            val response = context.http.post(url, body)
            if (response.status !in 200..299) {
                // 1.9.14: preserve challenge evidence — a
                // structural wall body is not a bare status.
                if (SiteCheck.isChallengePage(response.body)) {
                    throw app.xreader.extensionapi.SourceException(
                        SiteCheck.challengeDetail() +
                            " (HTTP ${response.status})"
                    )
                }
                throw app.xreader.extensionapi.SourceException(
                    "the site answered HTTP ${response.status}"
                )
            }
            Jsoup.parse(response.body, response.finalUrl.ifBlank { url })
        } else if (prefetched != null && documentUrl(prefetched) == url) {
            // v1.2.1 (Defect 4): the caller's just-fetched
            // document for this exact listing URL — no second
            // fetch (see popular(page, prefetched)).
            prefetched
        } else {
            fetchDoc(url)
        }
        var listing = readListingRows(doc, spec, url)
        // 1.9.8 (Scribble class): a plain answer with ZERO
        // catalogue rows from a source that declares a
        // render road escalates to ONE rendered fetch of
        // the same URL. A bot-variant plain page (200, no
        // rows, not a shell, not a challenge) used to end
        // as shape-miss/empty with no render retry, because
        // escalation triggers were shell/block only.
        // Bounded: first catalogue page only, never search
        // (a no-hit search is legitimately empty), never a
        // JSON listing (zero is data there), never a
        // needsRendering source (already rendered), never
        // a POST/prefetched document. If the render also
        // yields zero rows or fails, the plain answer's
        // verdict below stands exactly as before.
        if (listing.books.isEmpty() &&
            query.isBlank() && page == 1 &&
            spec.jsonPath == null &&
            !spec.method.equals("POST", ignoreCase = true) &&
            prefetched == null &&
            !config.needsRendering &&
            config.renderWaitSelector != null &&
            !LinkInference.isJsShell(doc) &&
            !SiteCheck.isChallengePage(doc.outerHtml())
        ) {
            val renderedListing = runCatching {
                val renderedDoc = RenderOnceRoad.runOnce {
                    fetchDoc(url)
                }
                readListingRows(renderedDoc, spec, url)
            }.getOrNull()
            if (renderedListing != null &&
                renderedListing.books.isNotEmpty()
            ) {
                listing = renderedListing
            }
        }
        // v1.0.9.1: an empty listing read from a page that is
        // still a JavaScript shell is not an empty catalogue —
        // the page never built itself (the browser view was
        // unavailable, switched off, or gave up upstream), and
        // returning an empty page would present "nothing here
        // yet" for a source that simply never loaded. Fail
        // loudly so the caller offers a retry instead. A built
        // page with no results (a search with no hits, a list
        // beyond its end) is not a shell and still returns its
        // honest empty page.
        if (listing.books.isEmpty() && spec.jsonPath == null &&
            LinkInference.isJsShell(doc)
        ) {
            throw SourceException(
                "the site's page never finished loading — try again"
            )
        }
        // v1.3.3 (V132-CHECK 1, scope S1): WALL-EMPTY = CHECK
        // NEEDED. A gated source whose page extracted ZERO rows
        // while carrying a challenge's shape is not an empty
        // catalogue — the wall ate the list (BrightNovel: the
        // rendered road received Cloudflare's "Attention
        // Required" block page, which extracts to nothing and
        // was reported as "catalogue came back empty" with no
        // solve offered). Fail with the challenge detail so the
        // catalogue classifies Check needed and offers the
        // one-time solve screen. An ungated source, or a gated
        // page with no challenge shape, keeps the honest empty.
        if (listing.books.isEmpty() && config.needsRendering &&
            SiteCheck.isChallengePage(doc.outerHtml())
        ) {
            throw SourceException(SiteCheck.challengeDetail())
        }
        // v1.5.3 (finding #2, item 6): SHAPE-MISS. Zero rows
        // while the fetched page carried an embedded-JSON
        // payload that NOTHING consumed is a different fact
        // from an empty catalogue: the data was THERE, the
        // app's declared shape just doesn't reach it (the
        // pre-fix BrightNovel state — signed in, page full of
        // series data, catalogue "came back empty"). Fail
        // with the shape-miss detail so the catalogue shows
        // its own words instead of the signed-in-but-empty
        // copy. A genuinely empty page (no payload, or a
        // payload the reads consumed) keeps the honest empty.
        // Search is exempt: a no-hit search page legitimately
        // carries its app payload with zero result rows.
        if (listing.books.isEmpty() && query.isBlank() &&
            listingShapeMissed(doc, spec, page)
        ) {
            throw SourceException(shapeMissDetail())
        }
        return listing
    }

    /**
     * v1.5.3 (item 6): did this listing document carry an
     * embedded-JSON root that no read consumed? A root is
     * consumed when the spec's declared [ListSpec.jsonPath]
     * resolves to an array in it, or the envelope-drift scan
     * finds its record array. A DOM spec consumes no root, so
     * on a first catalogue page any payload beside zero DOM
     * rows is a miss; a JSON spec's payload that neither its
     * path nor the scan can reach is a miss on any page.
     *
     * v1.5.4 (item 14): a confirmed miss is RECORDED before
     * it is reported — the payload's key names (never its
     * values) go into [DiagnosticLog], the log the shareable
     * problem report already surfaces, so the next drift is
     * diagnosable from the owner's own report instead of a
     * fresh capture hunt (the BrightNovel class: three
     * candidate causes, one of them unverifiable from off
     * the device, precisely because nothing recorded the
     * payload's shape).
     */
    private fun listingShapeMissed(
        doc: Document,
        spec: ListSpec,
        page: Int
    ): Boolean {
        val roots = EmbeddedJson.rootsForRead(doc)
        if (roots.isEmpty()) return false
        val path = spec.jsonPath
        if (path == null) {
            val missed = page == 1
            if (missed) logShapeMissKeys(doc)
            return missed
        }
        val consumed = roots.any { root ->
            val resolved = EmbeddedJson.resolve(root, path)
            resolved is kotlinx.serialization.json.JsonArray ||
                EmbeddedJson.scanForArray(root) != null
        }
        if (!consumed) logShapeMissKeys(doc)
        return !consumed
    }

    /** v1.5.4 (item 14): the shape-miss diagnostics record —
     * the payload's top-level key set and each root's props
     * key set, KEY NAMES ONLY (see
     * [EmbeddedJson.keyNamesSummary]). Recorded into
     * [DiagnosticLog] directly: that is the log
     * ProblemDetails copies into the owner's shareable
     * problem report. */
    private fun logShapeMissKeys(doc: Document) {
        DiagnosticLog.record(
            "shape-miss",
            "listing shape-miss on ${config.id} — payload keys: " +
                EmbeddedJson.keyNamesSummary(doc),
            config.id
        )
    }

    /**
     * v1.2.3: the row read of one listing document — the half
     * of [fetchListing] that turns a fetched page into books.
     * Split out so the probe can VERIFY a derived spec against
     * the very document it was derived from (no second fetch,
     * no render repeated), and so DOM specs and embedded-JSON
     * specs share one hygiene path (title cleaning, the
     * Book-Shape link pattern, cover resolution).
     */
    fun readListingRows(
        doc: Document,
        spec: ListSpec,
        pageUrl: String
    ): SourceBookPage {
        if (spec.jsonPath != null) {
            return readJsonListingRows(doc, spec, pageUrl)
        }
        val books = selectChained(doc, spec.results).mapNotNull { el ->
            val rawTitle = readSpec(el, spec.title)?.trim().orEmpty()
            val link = readSpec(el, spec.link)?.trim().orEmpty()
            if (rawTitle.isEmpty() || link.isEmpty()) return@mapNotNull null
            // v1.1.0 (design §6.0/§6.1, Shape B): the shared
            // Book-Shape Rule — when the spec declares a link
            // pattern, an item whose link path doesn't end at
            // the book slug is a chapter or a comment target,
            // never a book, however book-like its card looks
            // (comment cards carry avatar images, so neither
            // title nor cover can separate them).
            if (!linkShapeAllows(spec, absolute(link, pageUrl))) {
                return@mapNotNull null
            }
            // v1.0.5 (A7): listing titles get the shared hygiene —
            // trailing date stamps stripped, and a date-only title
            // (the extractor read the date element) falls back to
            // the book's URL slug instead of naming the book after
            // a calendar day (D25).
            val cleaned = TitleCleaner.clean(rawTitle)
            val title = when {
                cleaned.isBlank() -> rawTitle
                TitleCleaner.isDateOnly(cleaned) ->
                    TitleCleaner.slugTitle(absolute(link, pageUrl))
                        ?: return@mapNotNull null
                else -> cleaned
            }
            SourceBook(
                id = rewriteListingLink(
                    spec, absolute(link, pageUrl)
                ),
                title = title,
                author = spec.author?.let { readSpec(el, it)?.trim()?.ifEmpty { null } },
                coverUrl = spec.cover?.let { readSpec(el, it)?.trim()?.ifEmpty { null } }
                    ?.let { deniedCover(absolute(it, pageUrl)) }
                    ?.also { cover ->
                        // Code 134 (item 3): a walled source's
                        // covers register with the image
                        // bridge, so the loader routes them
                        // through the protected fetch instead
                        // of the plain road its origin refuses
                        // (see DeclarativeImageBridge). A no-op
                        // for every other source.
                        if (config.needsRendering) {
                            DeclarativeImageBridge.register(cover)
                            DeclarativeImageBridge.registerWalledHost(
                                config.baseUrl
                            )
                        }
                    },
                // v1.5.2 (§7 tier 1): the row's own kind field.
                // v1.5.8 (B5): an unmapped value is recorded,
                // not silently dropped (see tier1Kind).
                kind = tier1Kind(
                    spec.kindValueMap.takeIf { spec.kindField != null },
                    spec.kindField?.let { readSpec(el, it)?.trim()?.ifEmpty { null } }
                )
            )
        }
        val hasNext = spec.nextPage?.let { sel ->
            selectChained(doc, sel).isNotEmpty()
        } ?: false
        // 1.9.2: one row per book — sites that repeat a
        // card (WuxiaClick) never show it twice.
        // 1.9.16: duplicates MERGE richest-wins (the
        // chapter-identity rule): a repeated card whose
        // first copy carries no cover/author must not
        // shadow the copy that does (Empire Popular:
        // overlapping card containers, one posterless).
        val merged = LinkedHashMap<String, SourceBook>()
        for (book in books) {
            val existing = merged[book.id]
            merged[book.id] = if (existing == null) {
                book
            } else {
                existing.copy(
                    coverUrl = existing.coverUrl ?: book.coverUrl,
                    author = existing.author ?: book.author,
                    description = existing.description
                        ?: book.description
                )
            }
        }
        return SourceBookPage(merged.values.toList(), hasNext)
    }

    private fun rewriteListingLink(
        spec: ListSpec, absoluteLink: String
    ): String {
        val pattern = spec.linkRewritePattern ?: return absoluteLink
        val replacement = spec.linkRewriteReplacement
            ?: return absoluteLink
        return runCatching {
            Regex(pattern).replace(absoluteLink, replacement)
        }.getOrDefault(absoluteLink)
    }

    /**
     * 1.9.13: ONE JSON-template expansion for listing
     * link/cover and chapter links. Placeholders:
     * {value} / {valueEncoded} (the row's link/cover
     * field), {field:<dot.path>} /
     * {fieldEncoded:<dot.path>} (ANOTHER field of the
     * same record — Cyrisia's cover needs series name
     * AND cover_volume: /api/cover?series=X&v=Y, 404
     * without v=), {index}, {bookSlug}, {bookId}.
     * Returns null when a {field:…} placeholder names a
     * field the record doesn't carry — a half-built URL
     * is never served (the cover falls back honestly,
     * the row drops). Templates without field
     * placeholders expand exactly as before.
     */
    private fun expandJsonTemplate(
        template: String,
        record: kotlinx.serialization.json.JsonElement?,
        value: String,
        index: Int? = null,
        bookSlug: String? = null,
        bookId: String? = null
    ): String? {
        var out = template
        // 1.9.15: trailing brace MUST stay escaped —
        // Android ICU rejects a bare } (WoopRead phone
        // crash, syntax error index 31) though JVM accepts.
        val fieldPattern =
            Regex("""\{(fieldEncoded|field):([^}]+)\}""")
        for (match in fieldPattern.findAll(template)) {
            val fieldValue = record?.let {
                EmbeddedJson.stringAt(it, match.groupValues[2])
            }?.trim()?.ifEmpty { null } ?: return null
            val replacement =
                if (match.groupValues[1] == "fieldEncoded") {
                    java.net.URLEncoder.encode(fieldValue, "UTF-8")
                        .replace("+", "%20")
                } else {
                    fieldValue
                }
            out = out.replace(match.value, replacement)
        }
        out = out.replace(
            "{valueEncoded}",
            java.net.URLEncoder.encode(value, "UTF-8")
                .replace("+", "%20")
        ).replace("{value}", value)
        if (index != null) {
            out = out.replace("{index}", index.toString())
        }
        if (bookSlug != null) {
            out = out.replace("{bookSlug}", bookSlug)
        }
        if (bookId != null) {
            out = out.replace("{bookId}", bookId)
        }
        return out
    }

    /**
     * v1.2.3: the embedded-JSON row read — the records of the
     * array at [ListSpec.jsonPath] in the page's embedded
     * payload become the listing's books, through the same
     * title hygiene and Book-Shape pattern as DOM rows. A page
     * whose payload is absent or whose array is misshapen
     * reads as an EMPTY listing here; the fetch-level checks
     * (and the health drive) decide what an empty read means —
     * the read itself never invents rows from a DOM that was
     * never the data.
     */
    private fun readJsonListingRows(
        doc: Document,
        spec: ListSpec,
        pageUrl: String
    ): SourceBookPage {
        val path = spec.jsonPath ?: return SourceBookPage(emptyList(), false)
        var array: kotlinx.serialization.json.JsonArray? = null
        var parent: kotlinx.serialization.json.JsonObject? = null
        val roots = EmbeddedJson.rootsForRead(doc)
        for (root in roots) {
            val found = EmbeddedJson.resolve(root, path)
                as? kotlinx.serialization.json.JsonArray
            if (found != null) {
                array = found
                val parentPath = path.substringBeforeLast('.', "")
                parent = if (parentPath.isEmpty()) {
                    root as? kotlinx.serialization.json.JsonObject
                } else {
                    EmbeddedJson.resolve(root, parentPath)
                        as? kotlinx.serialization.json.JsonObject
                }
                break
            }
        }
        if (array == null) {
            // v1.5.0 (steer A2): the declared path missed —
            // the envelope drifted (the Chikari class). The
            // polymorphic scan finds the record array under
            // whichever standard envelope key the payload
            // actually used; pagination evidence then reads
            // off the payload root as before.
            for (root in roots) {
                val scanned = EmbeddedJson.scanForArray(root)
                if (scanned != null) {
                    array = scanned
                    parent = root as? kotlinx.serialization.json.JsonObject
                    break
                }
            }
        }
        if (array == null) {
            // Patch 2 (relearning repair): still nothing —
            // the payload gained a wrapper level or an RSC
            // index moved. Deep-scan under the declared
            // path's last segment for records carrying the
            // declared link field (the chapter road's twin).
            val key = path.substringAfterLast('.')
            for (root in roots) {
                val found = EmbeddedJson.findArrayByKey(
                    root, key, spec.link
                )
                if (found != null) {
                    array = found
                    parent = root as? kotlinx.serialization.json.JsonObject
                    break
                }
            }
        }
        val rawRecords = array ?: return SourceBookPage(emptyList(), false)
        val records = if (spec.jsonSortField != null) {
            rawRecords.sortedByDescending { element ->
                val record = element as?
                    kotlinx.serialization.json.JsonObject
                record?.let {
                    val raw = EmbeddedJson.stringAt(
                        it, spec.jsonSortField
                    )?.replace(",", "")
                    // Numeric (views) or date string
                    // (2026-10-30 15:56:22 / ISO): digits in
                    // order compare correctly for both.
                    raw?.toDoubleOrNull()
                        ?: raw?.filter { ch -> ch.isDigit() }
                            ?.toDoubleOrNull()
                } ?: 0.0
            }
        } else {
            rawRecords
        }
        val books = records.mapNotNull { element ->
            // 1.9.13: tuple records ([name, kind]) read
            // through numeric field paths; object records
            // exactly as before. Bare primitives are not
            // book rows on this road.
            val record = element.takeIf {
                it is kotlinx.serialization.json.JsonObject ||
                    it is kotlinx.serialization.json.JsonArray
            } ?: return@mapNotNull null
            val rawTitle = EmbeddedJson.stringAt(record, spec.title)
                ?.trim().orEmpty()
            val rawLink = EmbeddedJson.stringAt(record, spec.link)
                ?.trim().orEmpty()
            if (rawTitle.isEmpty() || rawLink.isEmpty()) {
                return@mapNotNull null
            }
            // 1.9.12: {valueEncoded} for records keyed by a
            // human name with spaces (Cyrisia series names) —
            // {value} stays raw for path-shaped values.
            // 1.9.13: {field:…} multi-field templates; an
            // unresolved field drops the row, never a
            // half-built link.
            val link = spec.jsonLinkTemplate?.let { template ->
                expandJsonTemplate(template, record, rawLink)
            } ?: rawLink
            if (link == null) return@mapNotNull null
            if (!linkShapeAllows(spec, absolute(link, pageUrl))) {
                return@mapNotNull null
            }
            val cleaned = TitleCleaner.clean(rawTitle)
            val title = when {
                cleaned.isBlank() -> rawTitle
                TitleCleaner.isDateOnly(cleaned) ->
                    TitleCleaner.slugTitle(absolute(link, pageUrl))
                        ?: return@mapNotNull null
                else -> cleaned
            }
            SourceBook(
                id = absolute(link, pageUrl),
                title = title,
                author = spec.author?.let {
                    EmbeddedJson.stringAt(record, it)?.trim()?.ifEmpty { null }
                },
                coverUrl = spec.cover?.let {
                    EmbeddedJson.stringAt(record, it)?.trim()?.ifEmpty { null }
                }?.let { raw ->
                    // v1.3.2: a cover template expands a bare
                    // storage path into its serving URL first
                    // (fenrirealm's "storage/…" covers).
                    val coverTemplate = spec.jsonCoverTemplate
                    val expanded = when {
                        // 1.9.13: a multi-field cover
                        // template (Cyrisia series+v=) is
                        // the declared road; a missing
                        // field means NO cover, never a
                        // half-built 404 URL.
                        coverTemplate != null &&
                            "{field" in coverTemplate ->
                            expandJsonTemplate(
                                coverTemplate, record, raw
                            )
                        raw.startsWith("http://") ||
                            raw.startsWith("https://") -> raw
                        coverTemplate != null ->
                            expandJsonTemplate(
                                coverTemplate, record, raw
                            )
                        else -> raw
                    }
                    expanded?.let {
                        deniedCover(absolute(it, pageUrl))
                    }?.also { cover ->
                        // 1.9.13: JSON-listing covers of a
                        // walled source register exactly as
                        // DOM rows do — before, only DOM +
                        // details covers claimed the
                        // challenge-capable route, so a
                        // JSON catalogue's posters went out
                        // as strangers.
                        if (config.needsRendering) {
                            DeclarativeImageBridge.register(cover)
                            DeclarativeImageBridge
                                .registerWalledHost(config.baseUrl)
                        }
                    }
                },
                // v1.5.2 (§7 tier 1): the record's own kind field.
                // v1.5.8 (B5): an unmapped value is recorded,
                // not silently dropped (see tier1Kind).
                kind = tier1Kind(
                    spec.kindValueMap.takeIf { spec.kindField != null },
                    spec.kindField?.let { EmbeddedJson.stringAt(record, it) }
                )
            )
        }
        // Paging evidence, when the payload states it: the
        // object holding the array often carries a pagination
        // block beside it (novelbuddy: total_pages / has_next).
        val pagination = parent?.get("pagination")
            as? kotlinx.serialization.json.JsonObject
        val hasNext = pagination?.let { block ->
            (block["has_next"] as? kotlinx.serialization.json.JsonPrimitive)
                ?.contentOrNull?.toBoolean()
        } ?: false
        return SourceBookPage(books, hasNext)
    }

    // ── details + chapters ──────────────────────────────────────────

    override fun details(book: SourceBook): SourceBook {
        val url = bookPageUrl(book)
        val doc = fetchDoc(url)
        val spec = config.details
        return book.copy(
            // v1.5.9 (Finding 2 §5.1): a healed walk reports
            // the healed remote id (see healedBookId).
            id = healedBookId(book, url),
            title = readTitle(doc, spec.title) ?: book.title,
            author = spec.author?.let { readDocSpec(doc, it) }?.ifBlank { null } ?: book.author,
            description = readDescription(doc, spec) ?: book.description,
            coverUrl = deniedCover(
                spec.cover?.let { readDocSpec(doc, it) }?.ifBlank { null }
                    ?.let { absolute(it, url) }
                    ?: jsonDetailsCover(doc, url)
                    ?: metaCoverUrl(doc, url)
                    ?: book.coverUrl
            )?.also { cover ->
                // Code 134 (item 3): the details cover
                // registers with the image bridge exactly as
                // the listing cover does — a walled source's
                // book-page poster rides the protected route
                // (see DeclarativeImageBridge).
                if (config.needsRendering) {
                    DeclarativeImageBridge.register(cover)
                    DeclarativeImageBridge.registerWalledHost(
                        config.baseUrl
                    )
                }
            },
            // v1.5.8 (B1): kind from the book's own document.
            kind = detailsKind(doc) ?: book.kind
        )
    }

    /**
     * v1.5.8 (B1 + B5): the ONE tier-1 kind read every parse
     * site (both listings, details) runs through. A mapped
     * value files the book; a BLANK value is no evidence; a
     * NON-BLANK value the map doesn't know is recorded in
     * [DiagnosticLog] ONCE per value per source (B5) instead
     * of silently returning null — the next unmapped type
     * string becomes visible on its first occurrence instead
     * of fatal-invisible, and B2/B3's chapter-shape net is
     * what re-files the book meanwhile.
     */
    private fun tier1Kind(
        map: Map<String, String>?,
        rawValue: String?
    ): String? {
        val verdict = BookKind152.tier1(map, rawValue)
        if (verdict == null && map != null && !rawValue.isNullOrBlank()) {
            // v1.5.8 gate (coordinator): ONE once-per-value
            // mechanism — BookKind152.UnmappedKindLog owns the
            // discipline; this site only calls it. (An inline
            // duplicate set lived here briefly during the
            // parallel build; collapsed so the seam B1's
            // coverage test proves is the seam production runs.)
            UnmappedKindLog.record(config.id, rawValue)
        }
        return verdict
    }

    /**
     * v1.5.8 (B1 / F3 Fix 1): tier-1 kind from the DETAILS
     * document — the book's OWN document, fetched on every
     * book-page refresh. JSON documents (a bare API answer or
     * an embedded payload root that IS the series record)
     * read the declared field via [EmbeddedJson.stringAt],
     * the listing pattern; DOM documents read it as a spec
     * via [readDocSpec]. Null when the spec declares no kind
     * field, the document carries none, or the value is
     * unmapped — the stored kind then stands, exactly as
     * `applyTier1` downstream already treats a null.
     */
    private fun detailsKind(doc: Document): String? {
        val spec = config.details
        val field = spec.kindField?.takeIf { it.isNotBlank() }
            ?: return null
        if (spec.kindValueMap.isEmpty()) return null
        for (root in EmbeddedJson.rootsForRead(doc)) {
            val record = root as? JsonObject ?: continue
            val raw = EmbeddedJson.stringAt(record, field)
            if (raw != null) return tier1Kind(spec.kindValueMap, raw)
        }
        val body = EmbeddedJson.bodyJson(doc) as? JsonObject
        if (body != null) {
            val raw = EmbeddedJson.stringAt(body, field)
            if (raw != null) return tier1Kind(spec.kindValueMap, raw)
        }
        return tier1Kind(
            spec.kindValueMap,
            readDocSpec(doc, field)?.trim()?.ifEmpty { null }
        )
    }

    /**
     * v1.3.3 (V132-CHECK 14, scope S6): the book page's own
     * declared cover — og:image / twitter:image — read when
     * the spec names no cover field (or its read came back
     * blank). Plenty of configs take their covers from the
     * LISTING payload and declare no details cover at all
     * (NovelBuddy among them); a book whose stored cover was
     * lost could then never heal from its book page, even
     * though the page declares the cover in its meta for
     * exactly this purpose.
     */
    private fun metaCoverUrl(doc: Document, base: String): String? {
        val raw = doc.selectFirst(
            "meta[property=og:image], meta[name=twitter:image]"
        )?.attr("content")?.trim()?.ifEmpty { null } ?: return null
        return absolute(raw, base)
    }

    override fun chapters(book: SourceBook): List<SourceChapter> {
        val doc = fetchDoc(bookPageUrl(book))
        return parseAllChapters(doc, bookPageUrl(book))
    }

    // ── v1.0.1 enrichment ─────────────────────────────────────────

    override fun reviews(book: SourceBook): List<app.xreader.extensionapi.SourceReview>? {
        val spec = config.reviews ?: return null
        val doc = fetchDoc(bookPageUrl(book))
        return selectChained(doc, spec.list).mapNotNull { el ->
            val text = readSpec(el, spec.text)?.trim().orEmpty()
            if (text.isEmpty()) return@mapNotNull null
            app.xreader.extensionapi.SourceReview(
                author = readSpec(el, spec.author)?.trim()?.ifEmpty { "Reader" } ?: "Reader",
                rating = spec.rating?.let { readSpec(el, it) }
                    ?.replace(Regex("[^0-9.]"), "")?.toFloatOrNull(),
                text = text,
                dateText = spec.date?.let { readSpec(el, it)?.trim()?.ifEmpty { null } }
            )
        }
    }

    override fun comments(book: SourceBook): List<app.xreader.extensionapi.SourceComment>? {
        val spec = config.comments ?: return null
        val doc = fetchDoc(bookPageUrl(book))
        return selectChained(doc, spec.list).mapNotNull { el ->
            val text = readSpec(el, spec.text)?.trim().orEmpty()
            if (text.isEmpty()) return@mapNotNull null
            app.xreader.extensionapi.SourceComment(
                author = readSpec(el, spec.author)?.trim()?.ifEmpty { "Reader" } ?: "Reader",
                text = text,
                dateText = spec.date?.let { readSpec(el, it)?.trim()?.ifEmpty { null } }
            )
        }
    }

    override fun related(book: SourceBook): List<SourceBook>? {
        val spec = config.related ?: return null
        val url = bookPageUrl(book)
        val doc = fetchDoc(url)
        return selectChained(doc, spec.results).mapNotNull { el ->
            val rawTitle = readSpec(el, spec.title)?.trim().orEmpty()
            val link = readSpec(el, spec.link)?.trim().orEmpty()
            if (rawTitle.isEmpty() || link.isEmpty()) return@mapNotNull null
            // v1.1.0: the Book-Shape Rule binds related() too —
            // it is the fetchListing loop's twin (design §6.1).
            if (!linkShapeAllows(spec, absolute(link, url))) {
                return@mapNotNull null
            }
            // v1.0.5 (A7): same title hygiene as listings.
            val cleaned = TitleCleaner.clean(rawTitle)
            val title = when {
                cleaned.isBlank() -> rawTitle
                TitleCleaner.isDateOnly(cleaned) ->
                    TitleCleaner.slugTitle(absolute(link, url)) ?: return@mapNotNull null
                else -> cleaned
            }
            SourceBook(
                id = absolute(link, url),
                title = title,
                author = spec.author?.let { readSpec(el, it)?.trim()?.ifEmpty { null } },
                coverUrl = spec.cover?.let { readSpec(el, it)?.trim()?.ifEmpty { null } }
                    ?.let { absolute(it, url) }
            )
        }
    }

    /** Details + chapters from ONE book-page fetch — book pages
     * carry both (plus the F1 pagination walk when declared). */
    fun detailsAndChapters(book: SourceBook): Pair<SourceBook, List<SourceChapter>> =
        detailsAndChapters(book, prefetched = null)

    /** v1.2.0 (A2): the same one-fetch read, handed a document
     * the CALLER just fetched for this exact book page (a Live
     * Source's derivation fetch) so the page isn't fetched —
     * on a rendered site, RENDERED — twice for one open. The
     * prefetched document is used ONLY when its own URL is the
     * book page's URL; anything else is ignored and the page is
     * fetched normally. No other behaviour changes. */
    fun detailsAndChapters(
        book: SourceBook,
        prefetched: Document?
    ): Pair<SourceBook, List<SourceChapter>> {
        val url = bookPageUrl(book)
        val doc = prefetched?.takeIf { documentUrl(it) == url }
            ?: fetchDoc(url)
        return readDetails(book, doc, url) to parseAllChapters(doc, url)
    }

    /** The product of a head-check fetch (v1.5.37, S3). */
    data class HeadSnapshot(
        val details: SourceBook,
        /** The book page's own chapter rows — the list's
         * HEAD slice — finished, conformed, in reading
         * order. */
        val seed: List<SourceChapter>,
        /** An exact chapter total the book page itself
         * states, when it states one (never the spec's
         * floor — a floor is a minimum claim, not a count). */
        val statedTotal: Int?,
        /** The pagination capacity (declared pages × page
         * size) the book page states — an upper bound on
         * the count, never the count itself. */
        val statedCapacity: Int?
    )

    /**
     * v1.5.37 (combined build, S3): ONE book-page fetch read
     * as a head snapshot — details, the page's own chapter
     * rows (the head seed), and the totals the page states —
     * WITHOUT the pagination walk. SourceBookSync's refresh
     * compares it against the store: an unchanged head
     * settles the refresh in this one request, and head-only
     * growth merges from the seed. Null when the page
     * exposes no usable seed (a road whose rows don't ride
     * the book page, a conformance near-total loss) — the
     * caller falls back to the full walk, so a head-check
     * miss costs nothing but this fetch. The seed passes
     * the same row finishing and provenance conformance
     * the full road's harvest passes.
     */
    fun headSnapshot(book: SourceBook): HeadSnapshot? =
        withEndpointWalkLock { headSnapshotWalk(book) }

    private fun headSnapshotWalk(book: SourceBook): HeadSnapshot? {
        val url = bookPageUrl(book)
        val doc = fetchDoc(url)
        val details = readDetails(book, doc, url)
        val spec = config.details.chapters
        // The seed assembly mirrors parseAllChaptersWalk's
        // pre-walk rows exactly: DOM/panel rows unless the
        // endpoint is the road, embedded-JSON rows merged
        // in, a direct endpoint payload replacing all.
        val endpointIsTheRoad = spec.pagination?.jsonArrayPath != null
        val panelled = spec.panelSelector != null
        val seed = mutableListOf<SourceChapter>()
        if (!endpointIsTheRoad) {
            seed += if (panelled) {
                panelledChapterRows(doc, url)
            } else {
                parseChapterRows(doc, url)
            }
        }
        if (spec.jsonPath != null) {
            seed += jsonChapterRows(doc, url)
        }
        val endpointPath = spec.jsonEndpointPath
        if (endpointPath != null) {
            val endpointRows = directJsonChapterRows(doc, url, endpointPath)
            if (endpointRows.isNotEmpty()) {
                seed.clear()
                seed += endpointRows
            }
        }
        if (seed.isEmpty()) return null
        val finished = finishChapterRows(seed, url)
        val (conformed, nearTotalLoss) =
            provenanceConformance(finished, url)
        if (nearTotalLoss || conformed.isEmpty()) return null
        val hint = chapterCountHintDetailed(doc, null)
        val pagination = spec.pagination
        return HeadSnapshot(
            details = details,
            seed = conformed,
            statedTotal = hint.value.takeIf {
                it > 0 && hint.source == "book-page stated total"
            },
            statedCapacity = pagination?.let { p ->
                p.totalPagesIn(doc)?.let { pages -> pages * p.pageSize }
            }
        )
    }

    /** A document's own URL (its parse-time base), for the
     * prefetched-document identity checks. */
    private fun documentUrl(doc: Document): String =
        doc.location().ifBlank { doc.baseUri() }

    private fun readDetails(
        book: SourceBook,
        doc: Document,
        url: String
    ): SourceBook {
        val spec = config.details
        return book.copy(
            // v1.5.9 (Finding 2 §5.1): a healed walk reports
            // the healed remote id (see healedBookId).
            id = healedBookId(book, url),
            title = readTitle(doc, spec.title) ?: book.title,
            author = spec.author?.let { readDocSpec(doc, it) }?.ifBlank { null } ?: book.author,
            description = readDescription(doc, spec) ?: book.description,
            coverUrl = deniedCover(
                spec.cover?.let { readDocSpec(doc, it) }?.ifBlank { null }
                    ?.let { absolute(it, url) }
                    ?: jsonDetailsCover(doc, url)
                    ?: metaCoverUrl(doc, url)
                    ?: book.coverUrl
            ),
            // v1.5.8 (B1): kind from the book's own document —
            // the heal road SourceBookSync's applyTier1 sites
            // have always consumed; until now no declarative
            // details parse ever wrote this field.
            kind = detailsKind(doc) ?: book.kind
        )
    }

    /**
     * v1.5.3 (finding #3, item 17 mechanism): the config's
     * declared NON-covers — a resolved cover URL containing
     * any of [DeclarativeConfig.coverDenyPatterns] is no
     * cover at all (a site's own no-cover filler — a logo
     * banner every coverless series shares — must never bind
     * as the book's cover; the app's placeholder shows
     * instead). Plain substring match on the final absolutised
     * URL, applied at every cover ingestion point (DOM
     * listing, JSON listing, details/meta). Returns the URL
     * untouched when no pattern matches.
     */
    private fun deniedCover(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val resolved = resolveCoverUrl(url)
        val patterns = config.coverDenyPatterns
        if (patterns.isEmpty()) return resolved
        return if (patterns.any { it.isNotBlank() && resolved.contains(it) }) {
            null
        } else {
            resolved
        }
    }

    /**
     * Patch 2 (2026-12-23): the cover-URL resolution every
     * ingestion point shares — thumbnail → full cover.
     *  1. A Next.js image-optimizer URL (`/_next/image?url=…`)
     *     unwraps to the real cover it proxies (WoopRead and
     *     Lunox serve covers this way; the proxy URL also
     *     pins a huge `w=` the loader then re-downloads).
     *  2. The NovelPing-family thumbnail path
     *     (`/novel_80_113/`, `/novel_150_223/`) rewrites to
     *     the full cover at `/novel/` — proven live on
     *     NovelBin and NovelLume, whose listings serve the
     *     small thumb while the book page serves `/novel/`.
     *     This runs for learned sources too, so a pasted
     *     NovelBin-family link learns full covers.
     *  3. The config's declared [DeclarativeConfig
     *     .coverUrlRewrites] (WordPress size suffixes and
     *     kin), in order; a broken pattern is skipped.
     */
    internal fun resolveCoverUrl(url: String): String {
        var out = url
        val nextImage = NEXT_IMAGE_URL.find(out)
        if (nextImage != null) {
            val inner = runCatching {
                java.net.URLDecoder.decode(
                    nextImage.groupValues[1], Charsets.UTF_8.name()
                )
            }.getOrNull()
            if (!inner.isNullOrBlank() &&
                (inner.startsWith("http://") ||
                    inner.startsWith("https://"))
            ) {
                out = inner
            }
        }
        out = NOVEL_THUMB_PATH.replace(out, "/novel/")
        for (rewrite in config.coverUrlRewrites) {
            out = runCatching {
                Regex(rewrite.pattern).replace(out, rewrite.replacement)
            }.getOrDefault(out)
        }
        return out
    }

    /**
     * v1.5.3 (finding #3, item 9 mechanism): the DETAILS cover
     * of a JSON-endpoint source — the class of source whose
     * book "page" is a bare API answer (the heal-never class:
     * their details document carries no DOM and no meta tags,
     * so the DOM/meta cover chain could never heal a cover
     * for them). Consulted only when the details document IS
     * a JSON payload (a bare-JSON body root exists): the
     * [DetailsSpec.jsonCover] dot path resolves over that
     * root, the [DetailsSpec.jsonCoverTemplate] expands the
     * raw value (the FenrirRealm storage-path shape), and the
     * result absolutises exactly as the JSON listing road
     * absolutises its covers. Precedence: after the DOM read,
     * before the meta read (a JSON document has neither, so
     * working configs are untouched).
     */
    private fun jsonDetailsCover(doc: Document, url: String): String? {
        val path = config.details.jsonCover?.takeIf { it.isNotBlank() }
            ?: return null
        val body = EmbeddedJson.bodyJson(doc) ?: return null
        val raw = (EmbeddedJson.resolve(body, path)
            as? JsonPrimitive)?.contentOrNull
            ?.trim()?.ifEmpty { null } ?: return null
        val expanded = config.details.jsonCoverTemplate
            ?.replace("{value}", raw) ?: raw
        return absolute(expanded, url)
    }

    // ── v1.0.8: progressive chapter loading ─────────────────────

    /** The resumable position of a progressive chapter-list
     * walk, persisted on the Book row between calls.
     * [nextPage] is the next SITE page to fetch — ascending
     * for normal lists, descending for reversed ones; 0 = no
     * walk in progress. [totalPages] is the site's own page
     * count when the book page declares one. [pageSize] is
     * the row count of a full endpoint page, learned from the
     * walk's first fetched page: the ascending short-page =
     * last-page rule needs it across resumes, or a resumed
     * walk could never recognise its final page. */
    data class ChapterWalk(
        val nextPage: Int = 0,
        val totalPages: Int = 0,
        val pageSize: Int = 0
    )

    /** One slice of a progressive load: the book's details
     * (first call only), the cumulative READING-order chapter
     * prefix known so far, the walk's new position, and
     * whether the list is now complete. A chunk that ends on
     * a FAILED page reports complete = false with the cursor
     * still on that page, so a later call retries it — a
     * failure is never mistaken for the end of the book. */
    data class ChapterChunk(
        val details: SourceBook?,
        val chapters: List<SourceChapter>,
        val walk: ChapterWalk,
        val complete: Boolean,
        /** v1.5.8 (D2 rule 3): which road supplied this
         * chunk's rows, copied from the walk that produced
         * them — the chunk is the only object that crosses
         * into SourceBookSync.applyChunk, so provenance
         * rides it. Defaulted DOM so older constructions
         * keep their meaning. */
        val suppliedBy: ChapterSuppliedBy = ChapterSuppliedBy.DOM
    )

    /** True when this source's chapter list can grow a chunk
     * at a time: it paginates, and — for reversed lists —
     * the book page declares its page count, because the
     * walk must start from the LAST page to hand back
     * reading chapter 1 first. Everything else keeps the
     * complete-on-open walk. */
    fun supportsProgressiveChapters(): Boolean {
        val spec = config.details.chapters
        val pagination = spec.pagination ?: return false
        // v1.3.0 delta (V120-CHECK 49): a single-shot endpoint
        // (its URL never varies by page — NovelBuddy's whole
        // chapter list in one answer) is progressive too: the
        // payload may arrive whole, but only the first slice
        // is persisted on the open path; the rest lands on
        // the first demand past the slice.
        if (pagination.isSingleShot()) return true
        return !spec.reverse || pagination.totalPagesSelector != null
    }

    /** The first slice a single-shot list opens with. The
     * spec (item 49): a book opens after its first chunk —
     * never gated on ingesting the whole list. */
    private fun singleShotSlice(minCount: Int): Int =
        maxOf(minCount, config.details.chapters.pagination?.pageSize?.takeIf { it > 0 } ?: 500)

    /** The first chunk of a book: details + at least
     * [minCount] chapters (one site page is the natural
     * unit — slicing a fetched page's rows would not save
     * a single request). */
    fun chaptersFirst(book: SourceBook, minCount: Int): ChapterChunk =
        // v1.5.5 (§2): the whole first walk holds the source's
        // WebView when its endpoint is render-backed.
        withEndpointWalkLock { chaptersFirstWalk(book, minCount) }

    private fun chaptersFirstWalk(book: SourceBook, minCount: Int): ChapterChunk {
        beginWalk()
        val url = bookPageUrl(book)
        val doc = fetchDoc(url)
        val filled = readDetails(book, doc, url)
        if (config.details.chapters.pagination?.isSingleShot() == true) {
            // One fetch carries the whole list; persist only
            // the first slice now (item 49) and let the first
            // chaptersMore complete it from a re-fetch.
            val all = parseAllChapters(doc, url)
            val slice = singleShotSlice(minCount)
            val complete = all.size <= slice
            return ChapterChunk(
                filled,
                if (complete) all else all.take(slice),
                ChapterWalk(
                    nextPage = if (complete) 0 else 2,
                    totalPages = 1,
                    pageSize = all.size
                ),
                complete,
                suppliedBy = lastWalkSuppliedBy
            )
        }
        val session = WalkSession(doc, url)
        session.startFresh()
        session.growTo(minCount)
        // v1.3.3 (scope S3): the progressive road's proof —
        // a first chunk that starts past chapter 1 follows
        // the TOC's own first-page link before it paints
        // (the NovelFire window disease, on the road the
        // book actually opens through).
        session.proveFirstPage()
        val chunk = ChapterChunk(
            filled, session.readingRows(), session.walk(), session.complete,
            suppliedBy = session.suppliedBy()
        )
        // v1.4.3: the zero-chapter rule on the progressive
        // road too — a COMPLETE walk that found nothing on a
        // page linking chapters is a failed read, not an
        // empty book (an incomplete walk may legitimately
        // still be empty-handed mid-flight).
        if (chunk.complete && chunk.chapters.isEmpty()) {
            guardChapterList(
                chunk.chapters, doc, url,
                endpointRoad =
                    config.details.chapters.pagination?.jsonArrayPath != null
            )
        }
        return chunk
    }

    /** Grow a previously started walk to at least [minTotal]
     * chapters. [haveReading] is the stored reading-order
     * prefix; [walk] is the persisted cursor. */
    fun chaptersMore(
        book: SourceBook,
        haveReading: List<SourceChapter>,
        minTotal: Int,
        walk: ChapterWalk
    ): ChapterChunk =
        // v1.5.5 (§2): a resumed walk holds the WebView too.
        withEndpointWalkLock {
            chaptersMoreWalk(book, haveReading, minTotal, walk)
        }

    private fun chaptersMoreWalk(
        book: SourceBook,
        haveReading: List<SourceChapter>,
        minTotal: Int,
        walk: ChapterWalk
    ): ChapterChunk {
        beginWalk()
        val url = bookPageUrl(book)
        if (config.details.chapters.pagination?.isSingleShot() == true &&
            walk.pageSize > 0
        ) {
            // The completing re-fetch: the endpoint returns
            // the whole list again; the caller's reconcile
            // keeps the stored prefix and appends the rest.
            val all = parseAllChapters(fetchDoc(url), url)
            return ChapterChunk(
                null, all,
                ChapterWalk(nextPage = 0, totalPages = 1, pageSize = all.size),
                complete = true,
                suppliedBy = lastWalkSuppliedBy
            )
        }
        val doc = fetchDoc(url)
        val session = WalkSession(doc, url)
        session.resume(haveReading, walk)
        session.growTo(minTotal)
        return ChapterChunk(
            null, session.readingRows(), session.walk(), session.complete,
            suppliedBy = session.suppliedBy()
        )
    }

    /** One resumable pass over a paginated chapter list.
     * Accumulates rows in SITE order; [readingRows] applies
     * the shared dedupe + reverse finishing, so the caller
     * always receives a reading-order PREFIX — for reversed
     * lists each newly fetched (older) page PREPENDS in site
     * order, which extends the reading prefix at its end and
     * never moves a stored chapter's position. */
    private inner class WalkSession(
        private val bookDoc: Document,
        private val pageUrl: String
    ) {
        private val pagination: ChapterListPagination? =
            config.details.chapters.pagination
        private val reversed: Boolean = config.details.chapters.reverse
        private val bookPageRows: List<SourceChapter> =
            parseChapterRows(bookDoc, pageUrl)
        private val rows = mutableListOf<SourceChapter>()
        private val seen = HashSet<String>()
        private var bookId: String? = null
        private var nextPage = 0
        private var totalPages = 0
        private var firstPageSize = -1
        private var fetchedPages = 0
        /** v1.3.2 (scope A4): the v1.3.1 seed-and-start-at-2
         * behaviour, armed as the fallback when this walk's
         * page-1 fetch fails on a DOM/fragment road. */
        private var seedFallbackArmed = false
        /** v1.5.8 (D2): the seed fallback actually supplied
         * rows in this session — the chunk's provenance. */
        private var usedSeedFallback = false
        /** v1.5.8 (D2 rule 2): this session's harvest lost
         * (nearly) all its rows to provenance conformance. */
        private var sessionUnproven = false

        /** v1.5.8 (D2 rule 3): which road supplied this
         * session's rows: UNPROVEN when conformance gutted
         * the harvest, the seed fallback when it fired, the
         * JSON endpoint when the walk is an endpoint walk,
         * the declared DOM/fragment road otherwise. A resumed
         * session (rows carried in) reports the road its
         * pagination declares — the stored prefix's own
         * provenance was stamped when it landed. */
        fun suppliedBy(): ChapterSuppliedBy = when {
            sessionUnproven -> ChapterSuppliedBy.UNPROVEN
            usedSeedFallback -> ChapterSuppliedBy.FALLBACK
            pagination?.jsonArrayPath != null ->
                ChapterSuppliedBy.ENDPOINT
            else -> ChapterSuppliedBy.DOM
        }
        /** v1.3.0 (E1): the chapter total a JSON endpoint
         * states; 0 = not stated. Ends the walk exactly. */
        private var knownTotal = 0
        private var failed = false
        var complete = false
            private set

        /** v1.5.6 (§1.4, fact vii): every direct page fetch
         * this walk attempted (prefetch batch pages count —
         * each is a real request), the first terminal stop
         * reason [step] reached, and the once-guard for the
         * walk-summary line. Diagnostic only: no stop
         * condition reads these. */
        private var pagesAttempted = 0
        private var walkStopReason: String? = null
        private var walkSummaryLogged = false

        private fun noteWalkStop(reason: String) {
            if (walkStopReason == null) walkStopReason = reason
        }

        /** v1.5.6 (§1.4, fact vii): the walk-summary line —
         * pages attempted, stop reason, rows accumulated,
         * stated total seen. JSON-endpoint walks only, and
         * only once the walk actually attempted a page or
         * reached a stop (a no-id/no-pagination settle is not
         * an endpoint walk and logs nothing). */
        private fun logWalkSummary() {
            if (walkSummaryLogged) return
            if (pagination?.jsonArrayPath == null) return
            if (pagesAttempted == 0 && walkStopReason == null) return
            walkSummaryLogged = true
            DiagnosticLog.record(
                "endpoint-walk",
                "walk summary: pages attempted=$pagesAttempted, " +
                    "stop=${walkStopReason ?: "walk ended"}, " +
                    "rows=${rows.size}, stated total=" +
                    (if (knownTotal > 0) knownTotal.toString() else "none"),
                config.id
            )
        }

        /** v1.3.3 (scope S5): prefetched pages of a JSON
         * list endpoint, fetched in one bounded parallel
         * batch and consumed in page order by [fetchListPage]
         * — page/offset endpoints are independent, so the
         * walk stops paying full serial latency per page. */
        private val prefetched =
            ArrayDeque<Pair<Int, PageFetch?>>()

        /** v1.5.5 (§2): strict-law failures of SPECULATIVE
         * batch pages, keyed by page. A batch fetches pages
         * the serial walk may never consume (a short page can
         * end the list first), so a failure is parked here
         * and thrown only when the walk actually ASKS for
         * that page — the law binds every page the walk
         * fetches, never a page it didn't. */
        private val prefetchErrors =
            HashMap<Int, SourceException>()

        /** v1.3.3 (scope S3): the book page's own first-page
         * link, captured before any walking (the proof's
         * target). */
        private val tocFirstUrl: String? =
            tocFirstPageUrl(bookDoc, pageUrl)

        fun startFresh() {
            val p = pagination
            if (p == null) {
                completeWithBookPageRows()
                return
            }
            bookId = p.bookIdIn(bookIdHaystack(bookDoc))
            if (bookId == null) {
                // The pre-F1 behaviour: no id, no walk — the
                // book page's rows are the whole list.
                completeWithBookPageRows()
                return
            }
            if (reversed) {
                totalPages = p.totalPagesIn(bookDoc) ?: 0
                if (totalPages <= 0) {
                    // The selector stopped answering (the site
                    // changed shape): degrade to today's full
                    // walk rather than a list that can never
                    // finish loading.
                    legacyFullWalk(p)
                    return
                }
                nextPage = totalPages
            } else if (p.jsonArrayPath != null) {
                // v1.3.0 delta (V120-CHECK 46): a JSON-RECORDS
                // endpoint (chikari's limit/offset API and its
                // kin) owns page 1 — the "book page" is an API
                // document carrying none of the list's rows.
                // Seeding from it and starting at page 2
                // silently DROPPED the first page: chikari
                // lost chapters 1–500 (of 1,923), so position
                // 1 wore chapter 501's text under a "Chapter 1"
                // label. No seeding; the walk starts at page 1
                // like the full walk does.
                nextPage = 1
            } else {
                // v1.3.2 (items 71/80, scope A4): DOM/fragment
                // pagination starts at PAGE 1 too. v1.3.1
                // seeded the book page's slice and fetched
                // from page 2, assuming the slice WAS page 1 —
                // on the NovelFire family the book page's slice
                // is a later page, so the list opened at
                // chapter 101 and page 1 was never fetched.
                // The walk now fetches page 1 itself; when it
                // turns out to BE the book slice, its rows
                // dedupe in step() and the walk walks on. If
                // the page-1 fetch FAILS, step() falls back to
                // the seeded slice and continues from page 2 —
                // the pre-v1.3.2 behaviour — rather than
                // failing a list that used to work.
                seedFallbackArmed = bookPageRows.isNotEmpty()
                nextPage = 1
            }
        }

        fun resume(haveReading: List<SourceChapter>, walk: ChapterWalk) {
            val p = pagination
            if (p == null) {
                completeWithBookPageRows()
                return
            }
            bookId = p.bookIdIn(bookIdHaystack(bookDoc))
            if (bookId == null) {
                // Can't walk right now; hand back what is
                // stored and stay incomplete so a later call
                // can retry. The stored reading prefix flipped
                // (reversed) or as-is (normal) is exactly the
                // accumulated site-order rows.
                val siteRows =
                    if (reversed) haveReading.asReversed() else haveReading
                rows += siteRows
                seen += rows.map { it.id }
                nextPage = walk.nextPage
                totalPages = walk.totalPages
                if (walk.pageSize > 0) firstPageSize = walk.pageSize
                failed = true
                return
            }
            val siteRows =
                if (reversed) haveReading.asReversed() else haveReading
            rows += siteRows
            seen += rows.map { it.id }
            nextPage = walk.nextPage
            totalPages = walk.totalPages
            if (walk.pageSize > 0) firstPageSize = walk.pageSize
            if (nextPage <= 0) complete = true
        }

        fun growTo(minCount: Int) {
            var guard = 0
            try {
                while (!complete && !failed &&
                    readingRows().size < minCount && guard < MAX_LIST_PAGES
                ) {
                    if (!step()) break
                    guard++
                }
            } catch (error: SourceException) {
                // v1.5.6 (§1.4, fact vii): a strict-tier page
                // error ends the walk by exception — the
                // summary still names it before the throw
                // propagates. Cancellation is not a
                // SourceException and never lands here.
                noteWalkStop("page error")
                logWalkSummary()
                throw error
            }
            if (complete || failed) logWalkSummary()
        }

        fun readingRows(): List<SourceChapter> {
            // v1.5.8 (D2 rule 2): the progressive road's
            // harvest passes the same provenance conformance
            // as the full walk — a near-total loss marks the
            // session UNPROVEN and shows nothing.
            val (conformed, nearTotalLoss) =
                provenanceConformance(rows, pageUrl)
            if (nearTotalLoss) {
                sessionUnproven = true
                return finishChapterRows(emptyList(), pageUrl)
            }
            return finishChapterRows(conformed, pageUrl)
        }

        fun walk(): ChapterWalk = ChapterWalk(
            nextPage = if (complete) 0 else nextPage,
            totalPages = totalPages,
            pageSize = if (firstPageSize > 0) firstPageSize else 0
        )

        private fun completeWithBookPageRows() {
            rows += bookPageRows
            seen += bookPageRows.map { it.id }
            nextPage = 0
            complete = true
        }

        private fun legacyFullWalk(p: ChapterListPagination) {
            val merged = bookPageRows.toMutableList()
            walkChapterPages(bookDoc, pageUrl, p, merged)
            rows += merged
            seen += rows.map { it.id }
            nextPage = 0
            // v1.5.37 (combined build, S2): the inner walk's
            // own verdict governs — it used to stamp complete
            // UNCONDITIONALLY, so a truncated fallback walk
            // (budget, failed page) was believed whole
            // (BIG-BOOK-REFRESH-FORENSICS Q5).
            complete = !lastWalkTruncated
        }

        /** Fetch exactly one more page in the walk's
         * direction. False = no progress was possible (the
         * walk ended, or the page failed). */
        /** v1.3.3 (scope S3): the progressive proof — when
         * the accumulated rows still start past chapter 1,
         * fetch the TOC's own first page and prepend its
         * rows, so the chunk the book opens with begins at
         * the book's first chapter. Ascending roads only:
         * a descending walk starts from the declared last
         * page, which is its own proof. */
        fun proveFirstPage() {
            if (reversed) return
            val current = readingRows()
            if (current.isEmpty()) return
            val earliest = earliestChapterNumber(current) ?: return
            if (earliest <= 1.0f) return
            val candidate = tocFirstUrl ?: return
            val firstDoc = runCatching { fetchDoc(candidate) }
                .getOrNull() ?: return
            val firstRows = parseChapterRows(firstDoc, candidate)
                .filter { it.id !in seen }
            if (firstRows.isEmpty()) return
            rows.addAll(0, firstRows)
            seen += firstRows.map { it.id }
        }

        private fun step(): Boolean {
            if (complete || failed) return false
            // v1.3.3 (V132-CHECK 21): the walk's budget — a
            // spent budget ends the chunk resumable, never
            // complete, never a hang.
            if (walkBudgetSpent()) {
                noteWalkStop("budget spent")
                failed = true
                return false
            }
            val p = pagination ?: run {
                complete = true
                return false
            }
            val id = bookId ?: run {
                complete = true
                return false
            }
            if (reversed) return stepDescending(p, id)
            // Ascending: the F1 walk's stop conditions, one
            // page at a time.
            if (fetchedPages >= MAX_LIST_PAGES) {
                noteWalkStop("MAX_LIST_PAGES")
                complete = true
                return false
            }
            val fetchedPage = fetchListPage(p, id, nextPage)
            if (fetchedPage == null) {
                // v1.3.2 (scope A4): a failed PAGE-1 fetch on a
                // DOM/fragment road with a book-page slice in
                // hand degrades to the pre-v1.3.2 behaviour —
                // seed the slice, walk from page 2 — instead of
                // failing a list that used to work. Any other
                // failed page ends the chunk here, resumable.
                if (seedFallbackArmed && nextPage == 1) {
                    seedFallbackArmed = false
                    usedSeedFallback = true
                    rows += bookPageRows
                    seen += bookPageRows.map { it.id }
                    nextPage = 2
                    return true
                }
                noteWalkStop("page error")
                failed = true
                return false
            }
            fetchedPage.total?.let { if (it > 0) knownTotal = it }
            val fragmentRows = fetchedPage.rows
            fetchedPages++
            if (fragmentRows.isEmpty()) {
                // v1.3.2: an empty page 1 with a slice in hand
                // is the same degradation — the endpoint's
                // first page is not where this site keeps its
                // rows; seed and walk on from page 2.
                if (seedFallbackArmed && nextPage == 1) {
                    seedFallbackArmed = false
                    usedSeedFallback = true
                    rows += bookPageRows
                    seen += bookPageRows.map { it.id }
                    nextPage = 2
                    return true
                }
                noteWalkStop("empty page")
                complete = true
                return false
            }
            seedFallbackArmed = false
            val fresh = fragmentRows.filter { it.id !in seen }
            if (fresh.isEmpty()) {
                noteWalkStop("all-duplicate page")
                complete = true
                return false
            }
            rows += fresh
            seen += fresh.map { it.id }
            // v1.3.0 (E1): an endpoint that states its total
            // ends the walk the moment the rows reach it —
            // exact, no short-page guessing.
            if (knownTotal > 0 && seen.size >= knownTotal) {
                noteWalkStop("stated total reached")
                nextPage = 0
                complete = true
                return true
            }
            if (firstPageSize < 0) {
                firstPageSize = fragmentRows.size
            } else if (fragmentRows.size < firstPageSize) {
                noteWalkStop("short page")
                nextPage = 0
                complete = true
                return true
            }
            nextPage++
            return true
        }

        private fun stepDescending(
            p: ChapterListPagination,
            id: String
        ): Boolean {
            if (walkBudgetSpent()) {
                noteWalkStop("budget spent")
                failed = true
                return false
            }
            if (nextPage <= 0) {
                noteWalkStop("descending walk exhausted")
                complete = true
                return false
            }
            if (nextPage == 1) {
                // Site page 1 is the book page itself — its
                // rows are the newest slice, prepended last.
                noteWalkStop("descending: book-page slice settled")
                prependFresh(bookPageRows)
                nextPage = 0
                complete = true
                return true
            }
            val fetchedPage = fetchListPage(p, id, nextPage)
            if (fetchedPage == null) {
                noteWalkStop("page error")
                failed = true
                return false
            }
            fetchedPage.total?.let { if (it > 0) knownTotal = it }
            val fragmentRows = fetchedPage.rows
            if (fragmentRows.isEmpty()) {
                // v1.5.37 (combined build, S2): an empty page
                // mid-descent used to settle COMPLETE on the
                // theory that the declared total overshot —
                // leaving a hole in the list stamped whole.
                // Settle only when the next step is the
                // page-1 settle anyway (nextPage == 2: the
                // empty page was the last declared one);
                // anywhere else the page is a FAILURE —
                // resumable, cursor kept, exactly like a
                // failed fetch above.
                if (nextPage == 2) {
                    noteWalkStop("empty page (last declared)")
                    prependFresh(bookPageRows)
                    nextPage = 0
                    complete = true
                    return true
                }
                noteWalkStop("empty page (mid-walk)")
                failed = true
                return false
            }
            prependFresh(fragmentRows.filter { it.id !in seen })
            nextPage--
            return true
        }

        private fun prependFresh(fresh: List<SourceChapter>) {
            if (fresh.isEmpty()) return
            rows.addAll(0, fresh)
            seen += fresh.map { it.id }
        }

        /** One pagination-endpoint page, or null when the
         * fetch failed (HTTP error, unparseable body) — the
         * resumable walk's failure signal, distinct from an
         * empty page's end-of-list.
         *
         * v1.3.3 (scope S5): on a JSON endpoint road the page
         * may already be in hand — pages are fetched in small
         * parallel batches ([prefetchJsonBatch]) and consumed
         * strictly in page order, so every stop condition the
         * serial walk enforced still fires on the same page. */
        private fun fetchListPage(
            p: ChapterListPagination,
            id: String,
            page: Int
        ): PageFetch? {
            // v1.5.5 (§2): a parked strict failure for THIS
            // page fires the moment the walk consumes it.
            prefetchErrors.remove(page)?.let { throw it }
            if (prefetched.isNotEmpty() &&
                prefetched.first().first == page
            ) {
                return prefetched.removeFirst().second
            }
            // Never batch the FIRST page: until a page has
            // landed, nothing proves the list continues past
            // it — a 3-chapter book must never cost a page-2
            // fetch (the v1.3.1 pin). Batching starts once the
            // walk is under way, and never reaches past the
            // endpoint's own stated total.
            if (p.jsonArrayPath != null && !reversed && page > 1) {
                prefetchJsonBatch(p, id)
                if (prefetched.isNotEmpty() &&
                    prefetched.first().first == page
                ) {
                    return prefetched.removeFirst().second
                }
            }
            return fetchListPageDirect(p, id, page)
        }

        /** Fill the prefetch queue with the next
         * [LIST_BATCH_PAGES] pages of a JSON endpoint, fetched
         * concurrently (the fetches are independent; the
         * per-extension rate limiter still paces their starts,
         * and the batch is capped for the 2 GB tier). */
        private fun prefetchJsonBatch(
            p: ChapterListPagination,
            id: String
        ) {
            if (prefetched.isNotEmpty()) return
            val maxPage = if (knownTotal > 0 && p.pageSize > 0) {
                (knownTotal + p.pageSize - 1) / p.pageSize
            } else {
                Int.MAX_VALUE
            }
            val pages = (0 until LIST_BATCH_PAGES)
                .map { nextPage + it }
                .filter { it >= 1 && it <= maxPage }
            if (pages.isEmpty()) return
            val results = kotlinx.coroutines.runBlocking {
                pages.map { page ->
                    async(kotlinx.coroutines.Dispatchers.IO) {
                        page to runCatching {
                            fetchListPageDirect(p, id, page)
                        }
                    }
                }.awaitAll()
            }
            for ((page, result) in results) {
                result.fold(
                    onSuccess = { prefetched.addLast(page to it) },
                    onFailure = { error ->
                        // Cancellation is the caller's business,
                        // never a page outcome.
                        if (error is kotlinx.coroutines.CancellationException) {
                            throw error
                        }
                        // v1.5.5 (§2): strict failures park
                        // (see prefetchErrors); anything else
                        // keeps the old null-page signal.
                        if (error is SourceException) {
                            prefetchErrors[page] = error
                        } else {
                            prefetched.addLast(page to null)
                        }
                    }
                )
            }
        }

        /** The serial page fetch the prefetch queue wraps. */
        private fun fetchListPageDirect(
            p: ChapterListPagination,
            id: String,
            page: Int
        ): PageFetch? {
            // v1.5.6 (§1.4, fact vii): one more attempted
            // page for the walk summary (serial and prefetch
            // batch fetches both land here).
            pagesAttempted++
            val slug = ChapterListPagination.bookSlugOf(pageUrl)
            val url = resolveUrl(p.endpointFor(id, page, slug, pageUrl))
            // v1.5.0 (A1 audit, mechanism): a browser's XHR
            // carries the page it was fired from as the
            // Referer — and some endpoints refuse the call
            // without it (Novelight's chapter pagination
            // answers 403 to a referer-less request, 200
            // with one; proven live 2026-11-02). The spec's
            // own headers always win; the book page fills
            // the gap, exactly as the site's own scripts
            // experience it.
            val headers = LinkedHashMap(p.headers)
            if (headers.keys.none {
                    it.equals("Referer", ignoreCase = true)
                }
            ) {
                headers["Referer"] = pageUrl
            }

            // v1.5.5 (§2): the JSON-endpoint road leaves the
            // nullable-page world here — every failure tier is
            // a thrown SourceException under the three-tier
            // law (see fetchJsonEndpointPageStrict). The
            // DOM/fragment road below keeps its exact old
            // semantics (null page = resumable failure).
            if (p.jsonArrayPath != null) {
                return fetchJsonEndpointPageStrict(
                    p, id, page, pageUrl,
                    bookDoc = bookDoc,
                    isFirstFetchedPage = fetchedPages == 0
                )
            }

            // The last attempt's raw body — the hand-off
            // below reads the shape off the answer already
            // fetched, never off a second probe request.
            var lastBody: String? = null

            fun attempt(): PageFetch? = runCatching {
                val response = if (
                    p.method.equals("POST", ignoreCase = true) &&
                    p.body != null
                ) {
                    context.http.post(
                        url, p.bodyFor(id, page, slug, pageUrl) ?: "",
                        headers = headers
                    )
                } else {
                    context.http.get(url, headers)
                }
                lastBody = response.body
                if (response.status !in 200..299) return@runCatching null
                if (p.jsonArrayPath != null) {
                    val root = runCatching {
                        ajaxJson.parseToJsonElement(response.body)
                    }.getOrNull() ?: return@runCatching null
                    val rows = jsonEndpointRows(root, pageUrl, id)
                    val total = p.jsonTotalPath?.let { path ->
                        (EmbeddedJson.resolve(root, path)
                            as? kotlinx.serialization.json.JsonPrimitive)
                            ?.contentOrNull?.toIntOrNull()
                    }
                    PageFetch(rows, total)
                } else {
                    val html = paginationFragmentHtml(response.body, p)
                        ?: return@runCatching null
                    val fragment = Jsoup.parseBodyFragment(html, pageUrl)
                    // Patch A (code 131): the fragment road
                    // honours the endpoint's STATED total too —
                    // the response body is the same JSON
                    // envelope the fragment was extracted from,
                    // so its declared total (jsonTotalPath)
                    // ends the walk exactly, like the
                    // jsonArrayPath branch above.
                    PageFetch(
                        rowsFromElements(selectFragmentRows(fragment), pageUrl),
                        fragmentRoadStatedTotal(response.body, p)
                    )
                }
            }.getOrElse { error ->
                if (error is kotlinx.coroutines.CancellationException) {
                    throw error
                }
                null
            }

            var first = attempt()
            if (first == null) {
                kotlinx.coroutines.runBlocking { kotlinx.coroutines.delay(600L) }
                first = attempt()
            }
            // v1.5.0 (A7ii/A3 hand-off, mechanism): a POST
            // endpoint can never itself be rendered — but on a
            // render-backed source an interstitial-walled POST
            // (Ranovel's "One moment, please…" answered its
            // ajax/chapters with a check page holding zero
            // chapter rows; live-proven 2026-11-02) passes once
            // the hidden engine has rendered the BOOK page and
            // deposited the check's cookies into the session
            // (the render fetcher merges them back). So: empty
            // page + challenge-shaped answer + render-backed
            // source → render the book page once, retry once.
            // Bounded (one render + one retry), invisible, and
            // never a loop.
            if (first != null && first.rows.isEmpty() &&
                config.needsRendering &&
                lastBody?.let { SiteCheck.isChallengePage(it) } == true
            ) {
                runCatching { context.http.get(pageUrl, headers) }
                val second = attempt()
                if (second != null && second.rows.isNotEmpty()) {
                    return second
                }
            }
            return first
        }
    }

    /** One endpoint page of a chapter-list walk: its rows, and
     * the response's stated chapter total when the endpoint
     * declares one (v1.3.0, E1 — API chapter lists). */
    private data class PageFetch(
        val rows: List<SourceChapter>,
        val total: Int?
    )

    // ── v1.5.5 (§2): the strict JSON-endpoint road ──────────

    /**
     * v1.5.5 (§2): ONE page of the JSON chapters endpoint,
     * judged by the three-tier law. Returns the page's rows
     * (possibly none — a VALID empty page) or throws a
     * [SourceException]; there is no third outcome. The
     * pre-v1.5.5 road converted every failure — a 403 refusal
     * page, a drifted envelope, records that stopped
     * validating — into the same empty list that means
     * "end of the book", and the walks stamped the truncated
     * list COMPLETE (diagnosis §2: BrightNovel's chapters
     * endpoint answered invisibly while the sync recorded
     * success). The tiers:
     *
     *  1. transport failure / non-2xx / unparseable body on
     *     ANY page → hard error (a page N>1 failure errors
     *     too — never a silent truncate-commit);
     *  2. page 1 answering 2xx JSON whose declared array path
     *     no longer resolves → [ENDPOINT_SHAPE_MISS_MARKER];
     *  3. rows present at the path but ZERO surviving record
     *     validation → [ENDPOINT_RECORD_SHAPE_MISS_MARKER];
     *  4. a literal [] → a valid empty page, UNLESS the book
     *     declares a chapter total above zero (the details
     *     spec's stated total, the book page's own stated
     *     total, or the endpoint's stated total) →
     *     [ENDPOINT_SUSPICIOUS_EMPTY_MARKER].
     *
     * Zero-row first pages also leave an item-14-style
     * diagnostic: the HTTP status + the body's top-level key
     * names (names only, never values).
     *
     * v1.5.6 (§1.4): zero-row pages on ANY page leave the
     * seven-fact diagnostic set — request line + answering
     * transport (own entry), byte size, array provenance +
     * length, the drop split, and the hint + its source —
     * and each walk leaves a walk-summary line. Diagnostic
     * only: no tier verdict reads any of it.
     */
    private fun fetchJsonEndpointPageStrict(
        p: ChapterListPagination,
        bookId: String,
        page: Int,
        pageUrl: String,
        bookDoc: Document?,
        isFirstFetchedPage: Boolean
    ): PageFetch {
        val slug = ChapterListPagination.bookSlugOf(pageUrl)
        val url = resolveUrl(p.endpointFor(bookId, page, slug, pageUrl))
        // The A1 rule, shared with the lenient road: a
        // browser's XHR carries the page it was fired from as
        // Referer; the spec's own headers always win.
        val headers = LinkedHashMap(p.headers)
        if (headers.keys.none { it.equals("Referer", ignoreCase = true) }) {
            headers["Referer"] = pageUrl
        }
        val isPost = p.method.equals("POST", ignoreCase = true) &&
            p.body != null
        val requestBody = if (isPost) {
            p.bodyFor(bookId, page, slug, pageUrl)
        } else {
            null
        }
        val outcome = fetchEndpointResponse(
            url, headers, pageUrl, isPost, requestBody
        )
        val response = outcome.response
        // v1.5.6 (§1.4, facts i + ii): the request line and
        // the answering transport, assembled now and emitted
        // with any zero-row verdict below — NAMES ONLY for
        // body fields and headers (values could carry session
        // data; the logEndpointZeroPage discipline). On the
        // in-context leg the fetcher adds its two constant XHR
        // header names to the spec's set (fetchInContextOrNull).
        val bodyBytes = response.body.toByteArray(Charsets.UTF_8).size
        val sentHeaderNames = LinkedHashSet<String>()
        if (outcome.transport == TRANSPORT_IN_CONTEXT) {
            sentHeaderNames += "Accept"
            sentHeaderNames += "X-Requested-With"
        }
        sentHeaderNames += headers.keys
        val requestLine =
            "${if (isPost) "POST" else "GET"} $url" +
                " | body fields: ${postBodyFieldNames(requestBody)}" +
                " | headers: " +
                sentHeaderNames.joinToString(", ", "[", "]")
        val transportLine =
            "transport: ${outcome.transport}" +
                " (in-context attempted: " +
                "${if (outcome.inContextAttempted) "yes" else "no"}," +
                " fell back: " +
                "${if (outcome.inContextFellBack) "yes" else "no"})"
        if (response.status !in 200..299) {
            logEndpointRequestLine(requestLine, transportLine)
            DiagnosticLog.record(
                "endpoint-walk",
                "zero-row page (http-error, " +
                    "first=$isFirstFetchedPage): " +
                    "HTTP ${response.status}, bytes=$bodyBytes",
                config.id
            )
            throw SourceException(
                "the chapters endpoint answered HTTP " +
                    "${response.status} — the chapter list " +
                    "couldn't be read"
            )
        }
        val root = runCatching {
            ajaxJson.parseToJsonElement(response.body)
        }.getOrElse {
            logEndpointRequestLine(requestLine, transportLine)
            DiagnosticLog.record(
                "endpoint-walk",
                "zero-row page (unparseable, " +
                    "first=$isFirstFetchedPage): " +
                    "HTTP ${response.status}, bytes=$bodyBytes",
                config.id
            )
            throw SourceException(
                "the chapters endpoint answered something " +
                    "that isn't readable data — the chapter " +
                    "list couldn't be read"
            )
        }
        val path = p.jsonArrayPath.orEmpty()
        // v1.5.6 (§1.4, fact iv): array provenance — the
        // declared path is resolved on its own first so the
        // log can say whether the array came from it or from
        // the envelope fallback scan.
        val declaredArray = EmbeddedJson.resolve(root, path)
            as? kotlinx.serialization.json.JsonArray
        val array = declaredArray ?: EmbeddedJson.scanForArray(root)
        val provenance = when {
            declaredArray != null -> "declared path '$path'"
            array != null ->
                "envelope fallback scan (declared path '$path' missed)"
            else ->
                "none (declared path '$path' missed, scan found none)"
        }
        val total = p.jsonTotalPath?.let { totalPath ->
            (EmbeddedJson.resolve(root, totalPath)
                as? kotlinx.serialization.json.JsonPrimitive)
                ?.contentOrNull?.toIntOrNull()
        }
        // v1.5.6 (§1.4, fact vi): the hint AND its source —
        // computed before the verdicts so the empty and
        // shape-miss lines carry both.
        val hintDetail = chapterCountHintDetailed(bookDoc, total)
        if (array == null) {
            logEndpointRequestLine(requestLine, transportLine)
            logEndpointZeroPage(
                response.status, root, "shape-miss", isFirstFetchedPage,
                bodyBytes = bodyBytes, provenance = provenance,
                arrayLength = null, drops = null, hint = hintDetail
            )
            throw SourceException(
                "$ENDPOINT_SHAPE_MISS_MARKER: the chapters " +
                    "endpoint answered, but its reply no longer " +
                    "carries the chapter list where this source " +
                    "expects it"
            )
        }
        if (array.isEmpty()) {
            logEndpointRequestLine(requestLine, transportLine)
            logEndpointZeroPage(
                response.status, root, "empty", isFirstFetchedPage,
                bodyBytes = bodyBytes, provenance = provenance,
                arrayLength = 0, drops = null, hint = hintDetail
            )
            val hint = hintDetail.value
            if (hint > 0) {
                // v1.5.37 (combined build, item 4): when the
                // hint's ONLY source is the spec's own floor,
                // the "the book declares N chapters" claim is
                // the config talking about itself — the site
                // declares nothing (BrightNovel publishes
                // series shells before any chapter exists;
                // BRIGHTNOVEL-EMPTY-CHAPTERS-CHECK). Throw
                // the no-chapters-yet flavour so the book
                // page can word it as exactly that.
                if (hintDetail.source == "spec totalCount") {
                    throw SourceException(
                        "$ENDPOINT_NO_CHAPTERS_YET_MARKER: the " +
                            "chapters endpoint answered an " +
                            "empty list, and nothing on the " +
                            "site declares chapters for this " +
                            "book — it has no chapters on the " +
                            "site yet"
                    )
                }
                throw SourceException(
                    "$ENDPOINT_SUSPICIOUS_EMPTY_MARKER: the " +
                        "chapters endpoint answered an empty " +
                        "list, but the book declares $hint " +
                        "chapters — the list couldn't be read"
                )
            }
            return PageFetch(emptyList(), total)
        }
        val (rows, drops) = mapJsonEndpointRecordsWithStats(
            array, pageUrl, bookId
        )
        if (rows.isEmpty()) {
            logEndpointRequestLine(requestLine, transportLine)
            logEndpointZeroPage(
                response.status, root, "records-dropped",
                isFirstFetchedPage,
                bodyBytes = bodyBytes, provenance = provenance,
                arrayLength = array.size, drops = drops, hint = null
            )
            throw SourceException(
                "$ENDPOINT_RECORD_SHAPE_MISS_MARKER: the " +
                    "chapters endpoint listed ${array.size} " +
                    "entries, but none of them reads as a " +
                    "chapter any more — the site's chapter " +
                    "records changed shape"
            )
        }
        return PageFetch(rows, total)
    }

    /** The endpoint array at the declared path, with the
     * v1.5.0 envelope scan as the drift fallback — null when
     * neither resolves (the shape-miss tier). */
    private fun resolveEndpointArray(
        root: kotlinx.serialization.json.JsonElement,
        path: String
    ): kotlinx.serialization.json.JsonArray? =
        (EmbeddedJson.resolve(root, path)
            as? kotlinx.serialization.json.JsonArray)
            ?: EmbeddedJson.scanForArray(root)

    /** The chapter total the BOOK declares, for the
     * suspicious-empty tier: the chapter spec's stated total
     * for this book page (a count field, a "N chapters"
     * pattern), or the endpoint's own stated total. 0 = the
     * book declares nothing, and an empty answer stands. */
    private fun chapterCountHint(
        bookDoc: Document?,
        endpointTotal: Int?
    ): Int = chapterCountHintDetailed(bookDoc, endpointTotal).value

    /** v1.5.6 (§1.4, fact vi): a chapter-count hint and the
     * source that supplied it — "endpoint total" (the
     * response's own stated total), "spec totalCount" (the
     * chapter spec's declared number), "book-page stated
     * total" (the totalCountPattern over the book page), or
     * "none". The value is exactly [chapterCountHint]'s:
     * the largest positive candidate wins, earlier sources
     * keep a tie. */
    private data class ChapterCountHint(val value: Int, val source: String)

    private fun chapterCountHintDetailed(
        bookDoc: Document?,
        endpointTotal: Int?
    ): ChapterCountHint {
        var best = ChapterCountHint(0, "none")
        endpointTotal?.takeIf { it > 0 }?.let {
            best = ChapterCountHint(it, "endpoint total")
        }
        val spec = config.details.chapters
        spec.totalCount?.takeIf { it > best.value }?.let {
            best = ChapterCountHint(it, "spec totalCount")
        }
        if (bookDoc != null) {
            spec.statedTotalIn(bookDoc.body()?.text().orEmpty())
                ?.takeIf { it > best.value }
                ?.let {
                    best = ChapterCountHint(it, "book-page stated total")
                }
        }
        return best
    }

    /** Item-14 style: a zero-row page leaves its HTTP status
     * + the body's top-level key NAMES in the diagnostics
     * (names only — the same discipline as
     * [logShapeMissKeys]).
     *
     * v1.5.6 (§1.4): the line also carries the enrichment
     * facts — response body byte size (iii), array
     * provenance + length (iv), the drop split (v, non-empty
     * arrays only) and the chapter-count hint + its source
     * (vi). Facts a tier doesn't have are omitted, never
     * faked. */
    private fun logEndpointZeroPage(
        status: Int,
        root: kotlinx.serialization.json.JsonElement,
        tier: String,
        isFirstFetchedPage: Boolean = true,
        bodyBytes: Int = -1,
        provenance: String? = null,
        arrayLength: Int? = null,
        drops: EndpointDropStats? = null,
        hint: ChapterCountHint? = null
    ) {
        val facts = StringBuilder()
        if (bodyBytes >= 0) facts.append(", bytes=$bodyBytes")
        if (provenance != null) {
            facts.append(" | array: $provenance")
            if (arrayLength != null) facts.append(" len=$arrayLength")
        }
        if (drops != null) {
            facts.append(
                " | drops: non-object=${drops.nonObject}" +
                    " empty-link=${drops.emptyLink}" +
                    " cross-host=${drops.crossHost}"
            )
        }
        if (hint != null) {
            facts.append(" | hint: ${hint.value} (${hint.source})")
        }
        DiagnosticLog.record(
            "endpoint-walk",
            "zero-row page ($tier, first=$isFirstFetchedPage): " +
                "HTTP $status, payload keys: " +
                EmbeddedJson.keyNamesSummary(root) + facts,
            config.id
        )
    }

    /** v1.5.6 (§1.4, facts i + ii): the request line of a
     * zero-row endpoint page — method + the fully resolved
     * request URL as built + POST body field NAMES + header
     * names sent, and which transport answered (with whether
     * the in-context leg was attempted and fell back). Its
     * own entry: the enriched zero-row line above has no
     * room for a full URL under the log's message cap.
     * NAMES ONLY throughout — no body or header VALUE is
     * ever recorded (the logEndpointZeroPage discipline). */
    private fun logEndpointRequestLine(
        requestLine: String,
        transportLine: String
    ) {
        DiagnosticLog.record(
            "endpoint-walk",
            "endpoint request: $requestLine | $transportLine",
            config.id
        )
    }

    /** The NAMES of a POST body's fields — JSON object keys
     * or form field names — never a value (v1.5.6 §1.4,
     * fact i). "-" when there is no body; "(unparsed body)"
     * when the body is neither shape. */
    private fun postBodyFieldNames(body: String?): String {
        if (body.isNullOrBlank()) return "-"
        val trimmed = body.trim()
        if (trimmed.startsWith("{")) {
            val obj = runCatching {
                ajaxJson.parseToJsonElement(trimmed)
            }.getOrNull() as? JsonObject
            if (obj != null) {
                return obj.keys.sorted()
                    .joinToString(", ", "[", "]")
            }
        }
        if (trimmed.contains('=')) {
            val names = trimmed.split('&')
                .map { it.substringBefore('=').trim() }
                .filter { it.isNotEmpty() }
            if (names.isNotEmpty()) {
                return names.joinToString(", ", "[", "]")
            }
        }
        return "(unparsed body)"
    }

    /**
     * v1.5.5 (§2): the endpoint's transport. Render-backed
     * sources (needsRendering) go STRAIGHT to the rendered
     * session — deliberately no plain-GET first attempt: the
     * diagnosis is that the plain road is precisely what the
     * site refuses for these sources (BrightNovel's endpoint
     * needs the app's own session context), so a plain
     * attempt would only add a refused request before the
     * real one. The WebView parks on the book's details page
     * (never about:blank) and the fetch runs in its context
     * with the XHR headers + the spec's declared headers.
     * When the in-context road cannot run at all (no
     * renderer, background, bridge unavailable), the plain
     * HTTP road answers instead and the strict law judges
     * ITS answer. Non-render sources keep the plain road,
     * with one escalation: a non-2xx / non-JSON plain answer
     * on a source that HAS a rendered session retries once
     * in-context before any error is declared.
     */
    /** v1.5.6 (§1.4, fact ii): what [fetchEndpointResponse]
     * hands back — the response plus the transport facts the
     * zero-row log needs: which leg answered
     * ([TRANSPORT_IN_CONTEXT] / [TRANSPORT_PLAIN]), whether
     * the in-context leg was attempted at all, and whether it
     * was attempted and fell back (attempted, could not run,
     * and the plain road answered instead). */
    private data class EndpointTransportOutcome(
        val response: app.xreader.extensionapi.HostResponse,
        val transport: String,
        val inContextAttempted: Boolean,
        val inContextFellBack: Boolean
    )

    private fun fetchEndpointResponse(
        url: String,
        headers: Map<String, String>,
        pageUrl: String,
        isPost: Boolean,
        requestBody: String?
    ): EndpointTransportOutcome {
        val access = sessionAccess
        if (config.needsRendering && access != null) {
            fetchInContextOrNull(
                access, url, pageUrl, isPost, requestBody, headers
            )?.let {
                return EndpointTransportOutcome(
                    it, TRANSPORT_IN_CONTEXT,
                    inContextAttempted = true, inContextFellBack = false
                )
            }
            // The rendered session couldn't run — the plain
            // road answers and the law judges it.
            return EndpointTransportOutcome(
                plainEndpointFetch(url, isPost, requestBody, headers),
                TRANSPORT_PLAIN,
                inContextAttempted = true, inContextFellBack = true
            )
        }
        val plain = runCatching {
            plainEndpointFetch(url, isPost, requestBody, headers)
        }
        var inContextAttempted = false
        if (access != null) {
            val plainFailed = plain.isFailure ||
                plain.getOrNull()?.let {
                    it.status !in 200..299 || !looksLikeJson(it.body)
                } == true
            if (plainFailed) {
                inContextAttempted = true
                fetchInContextOrNull(
                    access, url, pageUrl, isPost, requestBody, headers
                )?.let {
                    return EndpointTransportOutcome(
                        it, TRANSPORT_IN_CONTEXT,
                        inContextAttempted = true,
                        inContextFellBack = false
                    )
                }
            }
        }
        val response = plain.getOrElse { error ->
            if (error is kotlinx.coroutines.CancellationException) {
                throw error
            }
            throw SourceException(
                "the chapters endpoint couldn't be reached: " +
                    (error.message ?: "the request failed")
            )
        }
        return EndpointTransportOutcome(
            response, TRANSPORT_PLAIN,
            inContextAttempted = inContextAttempted,
            inContextFellBack = false
        )
    }

    /** The plain HTTP leg of the endpoint transport (throws
     * the transport's own SourceException on a wire failure —
     * the strict law's tier 1 reads it as-is). */
    private fun plainEndpointFetch(
        url: String,
        isPost: Boolean,
        requestBody: String?,
        headers: Map<String, String>
    ): app.xreader.extensionapi.HostResponse {
        return if (isPost) {
            context.http.post(url, requestBody ?: "", headers = headers)
        } else {
            context.http.get(url, headers)
        }
    }

    /** The in-context leg: sequential fetch() calls on the
     * ONE parked WebView (the fetcher parks, never reloads
     * per page). Null when the bridge road cannot run.
     * Blocking wrapper over [fetchInContextSuspend] — the
     * endpoint-walk callers are blocking host code. */
    private fun fetchInContextOrNull(
        access: RenderedSessionAccess,
        url: String,
        pageUrl: String,
        isPost: Boolean,
        requestBody: String?,
        headers: Map<String, String>
    ): app.xreader.extensionapi.HostResponse? =
        kotlinx.coroutines.runBlocking {
            fetchInContextSuspend(
                access, url, pageUrl, isPost, requestBody, headers
            )
        }

    /** v1.5.12 (Front 1, S4): the suspend-native in-context
     * leg — identical wire shape to [fetchInContextOrNull]
     * with no runBlocking, for the (coroutine) token road's
     * in-context chapter fetch. */
    private suspend fun fetchInContextSuspend(
        access: RenderedSessionAccess,
        url: String,
        pageUrl: String,
        isPost: Boolean,
        requestBody: String?,
        headers: Map<String, String>
    ): app.xreader.extensionapi.HostResponse? {
        // The XHR markers the endpoints demand ride on every
        // in-context call; the spec's declared headers (already
        // in [headers]) win on a clash.
        val merged = LinkedHashMap<String, String>()
        merged["Accept"] = "application/json"
        merged["X-Requested-With"] = "XMLHttpRequest"
        for ((name, value) in headers) merged[name] = value
        val result = access.fetcher.fetchInContext(
            url = url,
            parkUrl = pageUrl,
            sessionKey = access.sessionKey,
            permissions = access.permissions,
            method = if (isPost) "POST" else "GET",
            body = requestBody,
            headers = merged
        ) ?: return null
        return when (result) {
            is AppResult.Ok -> result.value
            is AppResult.Err -> null
        }
    }

    private fun looksLikeJson(body: String): Boolean {
        val trimmed = body.trimStart()
        return trimmed.startsWith("{") || trimmed.startsWith("[")
    }

    /**
     * v1.3.0 (E1): chapter rows from a JSON endpoint response —
     * the chapter array at the pagination spec's
     * [ChapterListPagination.jsonArrayPath], read with the
     * chapter spec's JSON record fields. A record's link may be
     * a full URL, a site path, or a bare id/slug the spec's
     * link template expands into the chapter URL. Same
     * admission rule as every other row source: the chapter
     * must live on the site's own host.
     */
    private fun jsonEndpointRows(
        root: kotlinx.serialization.json.JsonElement,
        pageUrl: String,
        bookId: String
    ): List<SourceChapter> {
        val spec = config.details.chapters
        val pagination = spec.pagination ?: return emptyList()
        val path = pagination.jsonArrayPath ?: return emptyList()
        // v1.5.0 (steer A2): declared path first; on a miss,
        // the envelope scan (a drifted envelope must not read
        // as an empty chapter list).
        val array = resolveEndpointArray(root, path)
            ?: return emptyList()
        return mapJsonEndpointRecords(array, pageUrl, bookId)
    }

    /** v1.5.5 (§2): the per-record mapping half of
     * [jsonEndpointRows], split out so the strict road can
     * compare the raw row count against the survivors (the
     * record-shape tier fires when K>0 raw rows yield zero). */
    private fun mapJsonEndpointRecords(
        array: kotlinx.serialization.json.JsonArray,
        pageUrl: String,
        bookId: String
    ): List<SourceChapter> =
        mapJsonEndpointRecordsWithStats(array, pageUrl, bookId).first

    /** v1.5.6 (§1.4, fact v): how many records the mapper
     * dropped at each of its three rejection points —
     * non-object element, empty link field, cross-host link.
     * Diagnostic only: the counts never steer a verdict. */
    private data class EndpointDropStats(
        val nonObject: Int,
        val emptyLink: Int,
        val crossHost: Int
    )

    /**
     * v1.5.36 (F1): the endpoint-record unwrap, shared by
     * both JSON chapter mappers. Some JSON APIs wrap every
     * record one level deep — `{id, data: {…the record's
     * own fields…}}` (xnovel's /n2/ chapter endpoint: the
     * spec's own mapping table reads `items[].data`, and the
     * shipped field reads pointed at the wrapper, so every
     * record failed the link admission and the strict road
     * threw the records-shape tier). When the spec's link
     * field reads blank at the record's top level AND the
     * record carries a `data` member that is a JsonObject,
     * the record's fields are read from that object. Flat
     * records — the q-data seed, BOTI's and every other
     * endpoint's rows — never take the branch: it fires only
     * where the top-level link read already failed, so their
     * mapping is byte-identical to before.
     */
    private fun unwrapEndpointRecord(
        record: kotlinx.serialization.json.JsonObject
    ): kotlinx.serialization.json.JsonObject {
        val top = EmbeddedJson.stringAt(
            record, config.details.chapters.jsonLinkField
        )
        if (!top.isNullOrBlank()) return record
        return record["data"]
            as? kotlinx.serialization.json.JsonObject ?: record
    }

    /** [mapJsonEndpointRecords] with its drop accounting —
     * the same mapping, the same admission rule, plus the
     * per-point counts the strict road's zero-row log
     * splits by. */
    private fun mapJsonEndpointRecordsWithStats(
        array: kotlinx.serialization.json.JsonArray,
        pageUrl: String,
        bookId: String
    ): Pair<List<SourceChapter>, EndpointDropStats> {
        val spec = config.details.chapters
        var nonObject = 0
        var emptyLink = 0
        var crossHost = 0
        val rows = array.mapIndexedNotNull { index, element ->
            val record = element as? kotlinx.serialization.json.JsonObject
                ?: run {
                    nonObject++
                    return@mapIndexedNotNull null
                }
            // v1.5.36 (F1): a `{id, data}`-wrapped record
            // reads its fields from the wrapper's data object.
            val effective = unwrapEndpointRecord(record)
            val rawLink = EmbeddedJson.stringAt(effective, spec.jsonLinkField)
                ?.trim().orEmpty()
            if (rawLink.isEmpty()) {
                emptyLink++
                return@mapIndexedNotNull null
            }
            // 1.9.13: one expansion ({valueEncoded}/
            // {field:…} included — MVLEMPYR chapter links
            // are built from acf.novel_code +
            // acf.chapter_number). Unresolved field =
            // dropped row, counted with the empty links.
            val link = spec.jsonLinkTemplate?.let { template ->
                expandJsonTemplate(
                    template, effective, rawLink,
                    index = index + 1,
                    bookSlug =
                        ChapterListPagination.bookSlugOf(pageUrl),
                    bookId = bookId
                )
            } ?: rawLink
            if (link == null) {
                emptyLink++
                return@mapIndexedNotNull null
            }
            val absoluteLink = absolute(link, pageUrl)
            val sameSite = LinkInference.isSameSiteHost(pageUrl, absoluteLink) ||
                LinkInference.isSameSiteHost(config.baseUrl, absoluteLink) ||
                config.extraDomains.any { domain ->
                    LinkInference.isSameSiteHost("https://$domain/", absoluteLink)
                }
            if (!sameSite) {
                crossHost++
                return@mapIndexedNotNull null
            }
            val rawName = jsonRecordName(effective, spec, index)
            // v1.3.2 (item 78): JSON roads de-glue too — name
            // and date are separate fields on every road.
            val (cleanName, gluedDate) = cleanChapterName(rawName)
            val name = cleanName + lockedSuffix(effective, spec)
            SourceChapter(
                id = absoluteLink,
                name = name,
                number = ChapterNumbers.parse(cleanName)
                    ?: recordNumber(effective, spec),
                dateText = spec.jsonDateField?.let { field ->
                    EmbeddedJson.stringAt(effective, field)
                        ?.trim()?.ifEmpty { null }
                } ?: gluedDate
            )
        }
        return rows to EndpointDropStats(nonObject, emptyLink, crossHost)
    }

    /**
     * A JSON chapter record's display name: its name field,
     * prefixed with its own stated number when the name is a
     * bare title (chikari's records: number 1 + title
     * "Nightmare Begins" — the site shows "Chapter 1:
     * Nightmare Begins"). A name that already carries its
     * number (novelbuddy's "Chapter 3229 …") stands as-is;
     * a record with neither falls back to its position.
     */
    /** Patch 2: the 🔒 marker for a JSON chapter record the
     * site marks paid/premium ([ChapterListSpec
     * .jsonLockedField] true) — the same marker DOM lock
     * detection reads ([ChapterLocks.nameSuggestsLocked]),
     * so the list, the probe and the contract tester all
     * see one honest lock state. Empty otherwise. */
    private fun lockedSuffix(
        record: kotlinx.serialization.json.JsonObject,
        spec: ChapterListSpec
    ): String {
        val field = spec.jsonLockedField ?: return ""
        // 1.9.5: a "!field" declaration names the INVERSE
        // flag (NovelDex records carry is_free, not a
        // locked flag): locked exactly when the field is
        // explicitly false — a missing field never locks.
        val inverse = field.startsWith("!")
        val value = (EmbeddedJson.resolve(
            record, field.removePrefix("!")
        ) as? JsonPrimitive)?.booleanOrNull
        val locked = if (inverse) value == false else value == true
        return if (locked) " 🔒" else ""
    }

    private fun jsonRecordName(
        record: kotlinx.serialization.json.JsonObject,
        spec: ChapterListSpec,
        index: Int
    ): String {
        val raw = EmbeddedJson.stringAt(record, spec.jsonNameField)
            ?.trim()?.ifEmpty { null }
        val number = recordNumber(record, spec)
        if (raw == null) {
            return recordNumberName(record, spec) ?: "Chapter ${index + 1}"
        }
        if (number != null && ChapterNumbers.parse(raw) == null) {
            val label = recordNumberName(record, spec) ?: return raw
            return "$label: $raw"
        }
        return raw
    }

    /** A JSON chapter record's own number, when it carries one
     * in a recognised number field — API lists state it even
     * when the row's name is a bare title (chikari). */
    private fun recordNumber(
        record: kotlinx.serialization.json.JsonObject,
        spec: ChapterListSpec
    ): Float? {
        for (field in listOf(
            "number", "chapterNumber", "chapter_number",
            // v1.5.7 (BOTI): the story-wave backend names the
            // same fact chapterOrder — a record carrying it
            // states its number as plainly as the others.
            "chapterOrder"
        )) {
            val value = (EmbeddedJson.resolve(record, field)
                as? kotlinx.serialization.json.JsonPrimitive)
                ?.contentOrNull?.toFloatOrNull()
            if (value != null) return value
        }
        return null
    }

    /** "Chapter n" from a record's number field, for records
     * whose name field holds a bare chapter title — the list
     * shows the number AND the title, as the sites do. */
    private fun recordNumberName(
        record: kotlinx.serialization.json.JsonObject,
        spec: ChapterListSpec
    ): String? {
        val number = recordNumber(record, spec) ?: return null
        val asInt = number.toInt()
        return if (number == asInt.toFloat()) "Chapter $asInt" else "Chapter $number"
    }

    /** The COMPLETE chapter list (v1.0.6.2, F1): the book page's
     * own rows, then — when the chapter spec declares a
     * [ChapterListPagination] and the page yields its book id —
     * the pagination walk appends every remaining page in site
     * order. Dedupe + reading-order finishing happen ONCE, over
     * the merged set, exactly as the single-page parse did. */
    private fun parseAllChapters(doc: Document, pageUrl: String): List<SourceChapter> =
        // v1.5.5 (§2): the full walk holds the WebView too
        // (reentrant with the chaptersFirst/More wrappers).
        withEndpointWalkLock { parseAllChaptersWalk(doc, pageUrl) }

    private fun parseAllChaptersWalk(doc: Document, pageUrl: String): List<SourceChapter> {
        beginWalk()
        val spec = config.details.chapters
        // v1.3.2 (item 85): when the spec declares a JSON
        // chapters ENDPOINT (pagination.jsonArrayPath), that
        // endpoint is the road — the book page's DOM rows do
        // NOT seed the list. NovelBin's book pages carry a
        // loose `a` chapter selector (the chapter anchors
        // share the page with the site's nav and genre menu);
        // seeding from it put ~49 menu rows ahead of the API's
        // real list. The DOM rows return only as the fallback
        // when the endpoint answers nothing at all.
        val endpointIsTheRoad = spec.pagination?.jsonArrayPath != null
        // v1.5.2 (FIX-17): the PANELLED chapter-list mode —
        // when the spec declares panel links, the rows come
        // from the panels (each fetched and parsed with the
        // same row spec, concatenated in panel order); the
        // book page's inline rows are one panel's rendering
        // and are NOT seeded (the first panel covers them).
        val panelled = spec.panelSelector != null
        val domRows = if (panelled) {
            panelledChapterRows(doc, pageUrl)
        } else {
            parseChapterRows(doc, pageUrl)
        }
        val rows = if (endpointIsTheRoad) {
            mutableListOf()
        } else {
            domRows.toMutableList()
        }
        // v1.2.3: the embedded-JSON chapter rows merge in —
        // the payload's list runs longer than the rendered
        // window on Next.js book pages (novelbuddy: latest 50
        // in JSON vs ~21 anchors). One entry per chapter URL
        // is enforced downstream (finishChapterRows), DOM rows
        // first so their richer data (dates) wins a duplicate.
        if (spec.jsonPath != null) {
            rows += jsonChapterRows(doc, pageUrl)
        }
        // v1.3.0 (E1): a DIRECT JSON endpoint page — the book
        // page's whole payload is an API answer whose chapter
        // array the spec names; when it yields rows they ARE
        // the list (the DOM of such a page is a shell of the
        // payload, never a second source of rows).
        val endpointPath = spec.jsonEndpointPath
        var seededFromEndpoint = false
        if (endpointPath != null) {
            val endpointRows = directJsonChapterRows(doc, pageUrl, endpointPath)
            if (endpointRows.isNotEmpty()) {
                rows.clear()
                rows += endpointRows
                seededFromEndpoint = true
            }
        }
        val pagination = spec.pagination
        if (pagination != null && !panelled) {
            walkChapterPages(
                doc, pageUrl, pagination, rows,
                seededFromEndpoint = seededFromEndpoint
            )
        }
        // v1.5.8 (D2 rule 3): the walk's provenance — which
        // road supplied the rows — tracked from here to the
        // returns below and published on [lastWalkSuppliedBy]
        // (the refresh seam) / the chunk (the progressive
        // seam). Completeness at the sync seam requires a
        // provenance-validated road, never mere non-emptiness.
        var suppliedBy = when {
            endpointIsTheRoad || seededFromEndpoint ->
                ChapterSuppliedBy.ENDPOINT
            else -> ChapterSuppliedBy.DOM
        }
        // v1.3.2 (item 85): the endpoint road answered
        // nothing — only then do the book page's DOM rows
        // stand as the list (the pre-v1.3.2 degradation).
        // v1.5.8 (D2 rule 1): that substitution now survives
        // ONLY where the DOM spec is itself a declared,
        // SCOPED road (a real container selector). A bare
        // "a" sweep over a whole app-shell page is NOT a
        // chapter road: when the declared JSON endpoint
        // answers a valid empty, the honest result is the
        // empty list ("no chapters / couldn't be read"),
        // never the page's furniture (the BrightNovel
        // conviction, Finding 6). Where the substitution
        // does survive, D3: it LOGS itself — road declared,
        // rows substituted, source page — inside this branch.
        if (endpointIsTheRoad && rows.isEmpty()) {
            if (domRows.isNotEmpty() &&
                isScopedChapterList(spec.list)
            ) {
                DiagnosticLog.record(
                    "chapter-fallback",
                    "endpoint road declared " +
                        "(jsonArrayPath=" +
                        (spec.pagination?.jsonArrayPath ?: "") +
                        ") answered no rows; DOM fallback " +
                        "substituted ${domRows.size} rows " +
                        "from $pageUrl",
                    config.id
                )
                rows += domRows
                suppliedBy = ChapterSuppliedBy.FALLBACK
            }
        }
        // v1.3.3 (V132-CHECK 3, scope S3): FIRST-CHAPTER
        // PROOF. A list whose earliest chapter is later than
        // chapter 1 has not proven it begins at the book's
        // first chapter — the landing page's embedded window
        // is not page 1 just because it arrived first (the
        // NovelFire family kept opening at chapter ~101: the
        // walk's page-1 answer WAS the window again). Follow
        // the table of contents' own first-page link and
        // merge what it serves before the list is accepted.
        proveFirstChapter(doc, pageUrl, rows)?.let { proven ->
            rows.clear()
            rows += proven
        }
        // v1.5.8 (D2 rule 2): PROVENANCE CONFORMANCE at the
        // shared chapter seam — every declarative harvest
        // (DOM or JSON) must live under the declared chapter
        // link template when the spec declares one (the
        // bookPrefix idea patternCompletedRows applies to
        // its extras, generalised; the D2-fix round narrowed
        // the landed book-URL-subtree fallback — see
        // chapterLinkPrefix for why it zeroed proven
        // harvests). Rows
        // outside it are another book's cards, nav and genre
        // chips — rejected. A harvest losing (nearly) all
        // its rows to conformance is judged UNPROVEN, not
        // trimmed-and-shown: it testifies nothing about this
        // book, and the sync seam stores it as no chapters /
        // a failed load rather than stamping it complete.
        val (conformed, nearTotalLoss) =
            provenanceConformance(rows, pageUrl)
        if (nearTotalLoss) {
            rows.clear()
            suppliedBy = ChapterSuppliedBy.UNPROVEN
        } else if (conformed.size != rows.size) {
            rows.clear()
            rows += conformed
        }
        lastWalkSuppliedBy = suppliedBy
        // v1.0.8.1: a pattern-completed list is already in
        // reading order — it must NOT pass through the reverse
        // finishing the parsed-rows path uses.
        val patterned = patternCompletedRows(doc, pageUrl, rows)
        if (patterned != null) {
            return withGalleryLeads(
                guardChapterList(
                    ChapterIdentity.merge(patterned), doc, pageUrl,
                    endpointRoad = endpointIsTheRoad
                ),
                pageUrl
            )
        }
        return withGalleryLeads(
            guardChapterList(
                finishChapterRows(rows, pageUrl, authoritative = panelled),
                doc, pageUrl,
                endpointRoad = endpointIsTheRoad
            ),
            pageUrl
        )
    }

    /**
     * v1.5.8 (D2 rule 1): is this chapter-list selector a
     * SCOPED road — a real container selector — rather than
     * a bare element sweep? A bare tag (`a`, `li`) or the
     * universal selector over a whole page is unscoped: it
     * names no chapter container, so its rows can never
     * substitute for a declared endpoint road. Any candidate
     * in a fallback chain that carries a class, id,
     * attribute, combinator or pseudo-class is scoped.
     */
    private fun isScopedChapterList(rawList: String): Boolean =
        SelectorChains.split(rawList).any { candidate ->
            val css = SelectorSpec.parse(candidate).css.trim()
            css.isNotEmpty() && css != "*" &&
                !css.matches(BARE_TAG_SELECTOR)
        }

    /**
     * v1.5.8 (D2 rule 2): the URL prefix this book's chapter
     * links must live under — the declared chapter link
     * template's static head (with `{bookSlug}` expanded and
     * the URL absolutised). Null when the spec declares NO
     * chapter link template: without a declared template
     * there is no provenance base to conform against.
     *
     * D2-fix round (coordinator gate): the landed code fell
     * back to the book page's own URL subtree
     * (`pageUrl + "/"`), and that fallback is empirically
     * false as a hard filter — real chapter links are
     * SIBLING-shaped, not subtree-shaped: novelight's live
     * capture links `/book/chapter/{id}` from a book at
     * `/book/{slug}`; endpoint rows link `/book/{slug}/{n}`
     * from books addressed at `/api/books/{slug}` or
     * `/novel/{slug}`; ranged rows link `/r/{n}`. The
     * subtree fallback rejected (nearly) every row of
     * those proven harvests and judged them UNPROVEN —
     * the regression the gate caught. The precedent the
     * rule cited, [patternCompletedRows]' `bookPrefix`,
     * never zeroed a harvest either: it only selects
     * extras alongside a generated list. Conformance
     * therefore binds exactly where provenance is
     * DECLARED — a [ChapterListSpec.jsonLinkTemplate] —
     * which is the BrightNovel conviction's shape (its
     * template is declared, and its furniture dies
     * against it / against rule 1's scoped-road test).
     * Undeclared-template harvests keep the older nets
     * (same-host admission, `isChapterShaped`,
     * ChapterShape consistency) exactly as before D2.
     */
    private fun chapterLinkPrefix(pageUrl: String): String? {
        val template = config.details.chapters.jsonLinkTemplate
            ?.takeIf { it.isNotBlank() } ?: return null
        var head = template.replace(
            "{bookSlug}",
            ChapterListPagination.bookSlugOf(pageUrl)
        )
        val brace = head.indexOf('{')
        if (brace >= 0) head = head.substring(0, brace)
        if (head.isBlank()) return null
        val abs = absolute(head, pageUrl)
        return abs.takeIf { it.startsWith("http") }
    }

    /**
     * v1.5.8 (D2 rule 2): split [rows] into the rows that
     * conform to [chapterLinkPrefix] and the near-total-loss
     * verdict: true when conformance leaves nothing, or
     * under a tenth of the harvest — the harvest then
     * testifies nothing about this book (UNPROVEN), instead
     * of a trimmed list being shown as its chapters. When
     * no link template is declared there is no conformance
     * base (see [chapterLinkPrefix]) and the harvest stands
     * as harvested.
     */
    private fun provenanceConformance(
        rows: List<SourceChapter>,
        pageUrl: String
    ): Pair<List<SourceChapter>, Boolean> {
        if (rows.isEmpty()) return rows to false
        val prefix = chapterLinkPrefix(pageUrl) ?: return rows to false
        val kept = rows.filter { it.id.startsWith(prefix) }
        if (kept.size == rows.size) return rows to false
        val nearTotalLoss = kept.isEmpty() || kept.size * 10 < rows.size
        return kept to nearTotalLoss
    }

    /**
     * v1.4.3 — the ZERO-CHAPTER RULE (the field diagnosis's
     * Asura case): a chapter-list parse that returns ZERO
     * chapters from a page that visibly LINKS to chapters is
     * a failed read, never an empty list marked complete.
     * The living example: a site moved its series URLs and
     * the stored book URL's page kept linking chapters under
     * the new shape while the learned rule matched none of
     * them — the engine stored "0 chapters, complete" and the
     * book looked empty instead of broken. Throwing here
     * means the sync fails honestly (nothing is stored), the
     * book page shows its broken/repair wording, and Repair
     * re-walks from the book page. A page with NO chapter
     * links at all keeps the honest empty list (a book that
     * genuinely has no chapters yet is not an error).
     */
    private fun guardChapterList(
        chapters: List<SourceChapter>,
        doc: Document,
        pageUrl: String,
        endpointRoad: Boolean = false
    ): List<SourceChapter> {
        // v1.5.8 (D2 rule 1, D2-fix round): when the spec
        // declares a JSON endpoint road, that road is the
        // chapter source of truth and its VALID EMPTY is
        // testimony, not a parse failure — the strict road
        // already throws for every non-valid outcome (shape
        // miss, record-shape miss, suspicious empty against
        // a stated total), so an empty list that reaches
        // this guard from the endpoint road is the honest
        // "no chapters" surface D2 names. The DOM page was
        // never the road, and its links are not evidence
        // against the endpoint's verdict: a "Latest Chapter"
        // nav anchor below the book URL is furniture-shaped
        // (the Finding-6 shape) yet satisfies
        // pageHasChapterShapedLinks, so the guard — written
        // for a DOM parse that matched none of the page's
        // links — must not re-litigate it. The DOM road's
        // guard is unchanged (endpointRoad = false there).
        if (!endpointRoad && chapters.isEmpty() &&
            pageHasChapterShapedLinks(doc, pageUrl)
        ) {
            throw SourceException(
                "the chapter list couldn't be read — this page " +
                    "links to chapters but none of them matched. " +
                    "The site may have changed; try Repair on the " +
                    "source's Details page."
            )
        }
        return chapters
    }

    /**
     * Does this book page carry chapter-shaped links — anchors
     * pointing BELOW the book page's own URL whose address
     * mentions "chapter"? The below-the-book prefix requirement
     * keeps site navigation and "latest chapters" widgets (which
     * link elsewhere on the site) from counting.
     */
    internal fun pageHasChapterShapedLinks(
        doc: Document,
        bookPageUrl: String
    ): Boolean {
        val prefix = bookPageUrl.trimEnd('/') + "/"
        return doc.select("a[href]").any { anchor ->
            val href = anchor.attr("abs:href")
            href.startsWith(prefix) &&
                href.contains("chapter", ignoreCase = true)
        }
    }

    /** The earliest chapter number a row set carries, or
     * null when no row's number parses anywhere. */
    private fun earliestChapterNumber(
        rows: List<SourceChapter>
    ): Float? = rows.mapNotNull {
        ChapterNumbers.parseAny(it.name, it.id)
    }.minOrNull()

    /**
     * v1.3.3 (scope S3): the first-chapter proof. When [rows]'
     * earliest parsed number is past chapter 1, fetch the
     * table of contents' own first page — the link the BOOK
     * PAGE itself offers ([tocFirstPageUrl]) or, failing that,
     * the pagination template's page 1 — and merge its rows.
     * Returns the re-settled list when the proof brought
     * earlier chapters, else null (the list stands as it is:
     * the proof is an attempt with evidence, never a second
     * failure stacked on a working list). One extra fetch at
     * most, and only when the list hasn't already proven
     * itself.
     */
    private fun proveFirstChapter(
        doc: Document,
        pageUrl: String,
        rows: List<SourceChapter>
    ): List<SourceChapter>? {
        if (rows.isEmpty()) return null
        val earliest = earliestChapterNumber(rows) ?: return null
        if (earliest <= 1.0f) return null
        // ONLY the table of contents' own first-page link is
        // followed — never a speculative template page-1
        // fetch. The walk itself already starts at page 1 on
        // every road (v1.3.2 A4); re-asking the endpoint for
        // its first page from here would duplicate the walk's
        // own requests (and break its pinned request shape),
        // while the disease this proof treats — a landing
        // window that starts late — is a site that DOES link
        // its first page in its pager.
        val candidate = tocFirstPageUrl(doc, pageUrl)
            ?: return null
        val firstDoc = runCatching { fetchDoc(candidate) }
            .getOrElse { error ->
                if (error is kotlinx.coroutines.CancellationException) {
                    throw error
                }
                return null
            }
        val firstRows = parseChapterRows(firstDoc, candidate)
        if (firstRows.isEmpty()) return null
        val merged = finishChapterRows(firstRows + rows, pageUrl)
        val newEarliest = earliestChapterNumber(merged) ?: return null
        return if (newEarliest < earliest) merged else null
    }

    /**
     * The table of contents' own first-page link, read off
     * the book page: a pager anchor that points at the
     * chapters road with the first/oldest page — labelled
     * ("First", "Oldest", "1") or carrying the smallest page
     * number the pager offers. The site's own link is
     * followed rather than a guessed URL: families differ in
     * where page 1 lives (a /chapters endpoint, the book URL
     * with ?page=1, an /oldest path), and the pager is the
     * one witness that knows.
     */
    private fun tocFirstPageUrl(
        doc: Document,
        pageUrl: String
    ): String? {
        val bookSlug = ChapterListPagination.bookSlugOf(pageUrl)
        var labelled: String? = null
        var smallest: Pair<Int, String>? = null
        for (anchor in doc.select("a[href]")) {
            val href = anchor.absUrl("href").ifBlank { null } ?: continue
            if (href == pageUrl) continue
            if (!LinkInference.isSameSiteHost(pageUrl, href)) continue
            val path = runCatching { java.net.URI(href).path }
                .getOrNull() ?: continue
            // The chapters road only: the link must stay on
            // the book's own subtree (its slug in the path) —
            // site nav never qualifies.
            if (bookSlug.isNotBlank() && !path.contains(bookSlug)) {
                continue
            }
            val text = anchor.text().trim().lowercase()
            val rel = anchor.attr("rel").lowercase()
            val pageParam = Regex("[?&]page=(\\d+)")
                .find(href)?.groupValues?.get(1)?.toIntOrNull()
            val isFirstLabel = text in FIRST_PAGE_LABELS ||
                "first" in rel || "oldest" in rel
            val looksLikeToc = pageParam != null ||
                path.endsWith("/chapters") || isFirstLabel
            if (!looksLikeToc) continue
            if (isFirstLabel) {
                if (labelled == null) labelled = href
            } else if (pageParam != null) {
                val current = smallest
                if (current == null || pageParam < current.first) {
                    smallest = pageParam to href
                }
            } else if (labelled == null && smallest == null) {
                labelled = href
            }
        }
        return labelled ?: smallest?.second
    }

    /**
     * v1.0.8.1: pattern completion — when the chapter spec
     * declares a URL pattern + a stated-total pattern and the
     * book page states MORE chapters than it renders, the full
     * list is generated 1..total in reading order. The rendered
     * rows do NOT lend their names: on the verified site their
     * text carries list chrome (relative dates, button labels),
     * so generated "Chapter n" names keep the list uniform —
     * the parsed rows remain the fallback for a page whose
     * stated total can't be read. Rendered rows under the
     * book's own URL that the pattern doesn't know (a prologue,
     * a special) keep their place at the end rather than being
     * lost; foreign rows (another book's links) never enter.
     * Returns null when the pattern doesn't apply or adds
     * nothing — the parsed rows then stand as the list,
     * exactly as before.
     */
    private fun patternCompletedRows(
        doc: Document,
        pageUrl: String,
        parsedRows: List<SourceChapter>
    ): List<SourceChapter>? {
        val spec = config.details.chapters
        if (spec.urlPattern == null) {
            return null
        }
        // WS3 (class D): the total comes from the stated-total
        // text pattern when the spec declares one (the chikari
        // lane), or from the learner's numeric total (a strict-
        // pattern window completed from the page's own links).
        val total = spec.statedTotalIn(doc.body()?.text().orEmpty())
            ?: spec.totalCount?.takeIf { it > 0 }
            ?: return null
        if (total <= parsedRows.size || total > MAX_PATTERN_CHAPTERS) {
            return null
        }
        val generated = (1..total).map { n ->
            val url = spec.patternUrl(pageUrl, n) ?: return null
            SourceChapter(
                id = absolute(url, pageUrl),
                name = "Chapter $n",
                number = n.toFloat()
            )
        }
        val generatedIds = generated.mapTo(HashSet()) { it.id }
        val bookPrefix = pageUrl.trimEnd('/') + "/"
        val extras = parsedRows.filter {
            it.id !in generatedIds && it.id.startsWith(bookPrefix)
        }
        return generated + extras
    }

    /**
     * v1.3.0 (E1): chapter rows from a DIRECT JSON payload —
     * the array at [ChapterListSpec.jsonEndpointPath] in the
     * page's own JSON (bare body or embedded), read with the
     * spec's JSON record fields and link template.
     */
    private fun directJsonChapterRows(
        doc: Document,
        pageUrl: String,
        path: String
    ): List<SourceChapter> {
        val spec = config.details.chapters
        for (root in EmbeddedJson.rootsForRead(doc)) {
            val array = EmbeddedJson.resolve(root, path)
                as? kotlinx.serialization.json.JsonArray ?: continue
            val bookId = spec.pagination
                ?.bookIdIn(bookIdHaystack(doc)) ?: ""
            return array.mapIndexedNotNull { index, element ->
                // v1.3.0: a NAME-LIST endpoint (novelarchive: the
                // book payload's chapter_names) — the array's
                // items are bare strings, each the chapter's
                // name; its link is built from the row's 1-based
                // position via the template's {index}.
                if (element is kotlinx.serialization.json.JsonPrimitive) {
                    val stringName = element.contentOrNull
                        ?.trim().orEmpty()
                    val template = spec.jsonLinkTemplate
                    if (stringName.isEmpty() || template == null) {
                        return@mapIndexedNotNull null
                    }
                    val link = template
                        .replace("{index}", (index + 1).toString())
                        .replace("{value}", stringName)
                        .replace(
                            "{bookSlug}",
                            ChapterListPagination.bookSlugOf(pageUrl)
                        )
                        .replace("{bookId}", bookId)
                    val absoluteLink = absolute(link, pageUrl)
                    if (!LinkInference.isSameSiteHost(
                            pageUrl, absoluteLink
                        )
                    ) {
                        return@mapIndexedNotNull null
                    }
                    return@mapIndexedNotNull SourceChapter(
                        id = absoluteLink,
                        name = stringName,
                        number = (index + 1).toFloat()
                    )
                }
                val record = element as? kotlinx.serialization.json.JsonObject
                    ?: return@mapIndexedNotNull null
                // v1.5.36 (F1): the same unwrap as the endpoint
                // mapper — one admission rule for both shapes.
                val effective = unwrapEndpointRecord(record)
                val rawLink = EmbeddedJson.stringAt(effective, spec.jsonLinkField)
                    ?.trim().orEmpty()
                if (rawLink.isEmpty()) return@mapIndexedNotNull null
                val link = spec.jsonLinkTemplate?.let { template ->
                    template
                        .replace("{value}", rawLink)
                        .replace("{index}", (index + 1).toString())
                        .replace(
                            "{bookSlug}",
                            ChapterListPagination.bookSlugOf(pageUrl)
                        )
                        .replace("{bookId}", bookId)
                } ?: rawLink
                val absoluteLink = absolute(link, pageUrl)
                if (!LinkInference.isSameSiteHost(pageUrl, absoluteLink)) {
                    return@mapIndexedNotNull null
                }
                val rawName = jsonRecordName(effective, spec, index)
                // v1.3.2 (item 78): de-glue on this road too.
                val (name, gluedDate) = cleanChapterName(rawName)
                SourceChapter(
                    id = absoluteLink,
                    name = name,
                    number = ChapterNumbers.parse(name)
                        ?: recordNumber(effective, spec),
                    dateText = spec.jsonDateField?.let { field ->
                        EmbeddedJson.stringAt(effective, field)
                            ?.trim()?.ifEmpty { null }
                    } ?: gluedDate
                )
            }
        }
        return emptyList()
    }

    private fun parseChapterRows(doc: Document, pageUrl: String): List<SourceChapter> =
        rowsFromElements(selectChained(doc, config.details.chapters.list), pageUrl)

    /**
     * v1.5.2 (FIX-17): the panelled chapter list — the book page
     * links each volume panel ([ChapterListSpec.panelSelector]
     * anchors); every panel page is fetched and parsed with the
     * SAME row spec, and the rows concatenate in panel order.
     * A panel that fails to fetch contributes nothing rather
     * than taking the whole list down; duplicate panel links
     * are followed once. The book page's own inline rows are
     * deliberately NOT read here (the first panel covers them —
     * see the call site in [parseAllChapters]).
     */
    private fun panelledChapterRows(doc: Document, pageUrl: String): List<SourceChapter> {
        val spec = config.details.chapters
        val selector = spec.panelSelector ?: return parseChapterRows(doc, pageUrl)
        val panelUrls = LinkedHashSet<String>()
        for (anchor in selectChained(doc, selector)) {
            val href = anchor.attr("href").trim()
            if (href.isNotEmpty()) panelUrls += absolute(href, pageUrl)
        }
        if (panelUrls.isEmpty()) return parseChapterRows(doc, pageUrl)
        val rows = mutableListOf<SourceChapter>()
        for (panelUrl in panelUrls) {
            val panelDoc = runCatching { fetchDoc(panelUrl) }.getOrNull() ?: continue
            rows += parseChapterRows(panelDoc, panelUrl)
        }
        return rows
    }

    /**
     * v1.2.3: chapter rows from the book page's embedded JSON
     * (see [ChapterListSpec.jsonPath]). Same admission rules
     * as DOM rows: the link must exist and stay on the site's
     * own host (WS3 class G — a foreign row inside the data
     * is an ad, not a chapter).
     */
    private fun jsonChapterRows(
        doc: Document,
        pageUrl: String
    ): List<SourceChapter> {
        val spec = config.details.chapters
        val declaredPath = spec.jsonPath ?: return emptyList()
        // 1.9.13: `script:<id>:<dot.path>` — the array
        // rides a named JSON script block (Cyrisia
        // ch-data); that payload is the ONLY root, so a
        // same-named array elsewhere can never stand in.
        val scriptId = declaredPath
            .takeIf { it.startsWith("script:") }
            ?.removePrefix("script:")
            ?.substringBefore(':')
            ?.takeIf { it.isNotBlank() }
        val path = if (scriptId != null) {
            declaredPath.removePrefix("script:$scriptId:")
        } else {
            declaredPath
        }
        var array: kotlinx.serialization.json.JsonArray? = null
        val roots = if (scriptId != null) {
            listOfNotNull(EmbeddedJson.scriptJson(doc, scriptId))
        } else {
            EmbeddedJson.rootsForRead(doc)
        }
        for (root in roots) {
            val found = EmbeddedJson.resolve(root, path)
                as? kotlinx.serialization.json.JsonArray
            if (found != null) {
                array = found
                break
            }
        }
        if (array == null) {
            // Patch 2 (relearning repair): the declared path
            // missed — the page shape moved (an RSC tuple
            // index shifting under `3.chapters`, the WoopRead
            // class). Deep-scan for the largest array under
            // the path's last segment whose records carry the
            // declared link field, instead of serving the
            // DOM window as if it were the whole list.
            val key = path.substringAfterLast('.')
            for (root in roots) {
                val found = EmbeddedJson.findArrayByKey(
                    root, key, spec.jsonLinkField
                )
                if (found != null) {
                    array = found
                    break
                }
            }
        }
        val records = array ?: return emptyList()
        val bookId = spec.pagination
            ?.bookIdIn(bookIdHaystack(doc)) ?: ""
        return records.mapIndexedNotNull { index, element ->
            // 1.9.13: tuple rows ([file, title, date])
            // read through numeric field paths.
            val record = element.takeIf {
                it is kotlinx.serialization.json.JsonObject ||
                    it is kotlinx.serialization.json.JsonArray
            } ?: return@mapIndexedNotNull null
            val rawLink = EmbeddedJson.stringAt(record, spec.jsonLinkField)
                ?.trim().orEmpty()
            if (rawLink.isEmpty()) return@mapIndexedNotNull null
            // v1.5.2 (FIX-16): the declared link template
            // applies on this road too — the listing road and
            // the direct-endpoint road already honour it, and
            // without it a bare-number link field was
            // absolutised against the book URL, minting
            // phantom rows (…/novel/1, …/novel/2, …) beside
            // the real chapters (the WuxiaClick shape).
            // 1.9.13: {valueEncoded}/{field:…} ride the
            // one expansion; unresolved field drops row.
            val link = spec.jsonLinkTemplate?.let { template ->
                expandJsonTemplate(
                    template, record, rawLink,
                    index = index + 1,
                    bookSlug =
                        ChapterListPagination.bookSlugOf(pageUrl),
                    bookId = bookId
                )
            } ?: rawLink
            if (link == null) return@mapIndexedNotNull null
            if (!LinkInference.isSameSiteHost(pageUrl, absolute(link, pageUrl))) {
                return@mapIndexedNotNull null
            }
            val rawName = EmbeddedJson.stringAt(record, spec.jsonNameField)
                ?.trim()?.ifEmpty { null } ?: "Chapter ${index + 1}"
            // v1.3.2 (item 78): de-glue on this road too.
            val (cleanName, gluedDate) = cleanChapterName(rawName)
            val name = cleanName + (
                (record as?
                    kotlinx.serialization.json.JsonObject)
                    ?.let { lockedSuffix(it, spec) } ?: ""
                )
            SourceChapter(
                id = absolute(link, pageUrl),
                name = name,
                number = ChapterNumbers.parse(cleanName),
                dateText = spec.jsonDateField?.let { field ->
                    EmbeddedJson.stringAt(record, field)
                        ?.trim()?.ifEmpty { null }
                } ?: gluedDate
            )
        }
    }

    private fun rowsFromElements(
        elements: List<Element>,
        pageUrl: String
    ): List<SourceChapter> {
        val spec = config.details.chapters
        return elements.mapIndexedNotNull { index, el ->
            val link = readSpec(el, spec.link)?.trim().orEmpty()
            if (link.isEmpty()) return@mapIndexedNotNull null
            // WS3 (class G): chapter rows admit only the site's
            // own host — a foreign-host ad row inside the list
            // markup must never become a chapter of this book
            // (it became "chapter 1" on one batch site and the
            // whitelist then killed the whole probe).
            if (!LinkInference.isSameSiteHost(pageUrl, absolute(link, pageUrl))) {
                return@mapIndexedNotNull null
            }
            val rawName = readSpec(el, spec.name)?.trim()
                ?.ifEmpty { null } ?: "Chapter ${index + 1}"
            // v1.3.2 (items 71/78): name and date are separate
            // fields — a row whose text glues them together
            // ("Chapter 156: Totally Awful 3 days ago", the
            // NovelFire family's "101Chapter 101 – Unexpected
            // Clue5 years ago") is split here, at the builder
            // every DOM road shares.
            val (chapterName, gluedDate) = cleanChapterName(rawName)
            SourceChapter(
                id = absolute(link, pageUrl),
                name = chapterName,
                number = ChapterNumbers.parse(chapterName),
                // v1.0.6.3: the row's release date when the spec
                // declares one (novelight's ".date@text"); rides
                // the pagination walk too — it shares this builder.
                dateText = spec.date?.let {
                    readSpec(el, it)?.trim()?.ifEmpty { null }
                } ?: gluedDate
            )
        }
    }

    /**
     * v1.3.2 (items 71/78): the shared chapter-name hygiene
     * for every row builder — split a glued trailing date
     * into its own field ([ChapterDateText.splitGluedDate])
     * and drop a duplicated leading number ("101Chapter 101
     * – …" — the site's row index glued onto the chapter's
     * own label). Returns (clean name, split-off date text).
     */
    private fun cleanChapterName(raw: String): Pair<String, String?> {
        val (split, date) =
            app.xreader.domain.reader.ChapterDateText.splitGluedDate(raw)
        val deduped = DUPLICATE_NUMBER_PREFIX.find(split)?.let { match ->
            if (match.groupValues[1] == match.groupValues[2]) {
                // Drop only the glued prefix number, keeping
                // the chapter's own label: "101Chapter 101 – X"
                // → "Chapter 101 – X".
                val rest = split.substring(
                    match.groups[2]?.range?.last?.plus(1) ?: match.range.last + 1
                )
                "Chapter ${match.groupValues[2]}$rest"
            } else {
                split
            }
        } ?: split
        return deduped to date
    }

    /** The chapter-shape gate (item 50): can this row be a
     * chapter at all? Call-to-action labels ("Start Reading"
     * and kin) carry no chapter number; tag/genre/category
     * links point at book collections. Either shape in a
     * chapter list is page furniture, not a chapter. */
    private fun isChapterShaped(row: SourceChapter): Boolean {
        if (row.number == null &&
            row.name.trim().lowercase() in CHAPTER_CTA_LABELS
        ) {
            return false
        }
        // 1.9.1 Novgo/NovelFull family: the chapter
        // <option> list carries BUNDLE range rows
        // ("C.1 - C.50", "Chapter 1 - 50") beside the real
        // chapters — they are a jump menu, not chapters,
        // and they inflated the count. A name that is
        // ONLY a range is furniture; a real chapter title
        // mentioning a range keeps its words and passes.
        if (isBundleRangeName(row.name)) {
            return false
        }
        val uri = runCatching { java.net.URI(row.id) }.getOrNull()
            ?: return true
        val path = uri.path ?: return true
        val segments = path.split('/').filter { it.isNotBlank() }
        if (segments.any { it.lowercase() in LISTING_PATH_SEGMENTS }) {
            return false
        }
        // v1.5.8 (D2 rule 2): the listing-segment law extends
        // to QUERY-PARAM listing links — a genre chip whose
        // href routes through ?genre=… (or whose query value
        // itself carries a listing path) is a collection link
        // whatever its path looks like (the BrightNovel genre
        // chips survived the path-only gate, Finding 6 §2.1).
        val query = uri.rawQuery
        if (!query.isNullOrBlank()) {
            for (pair in query.split('&')) {
                val name = pair.substringBefore('=').trim().lowercase()
                if (name in LISTING_PATH_SEGMENTS) return false
                val value = runCatching {
                    java.net.URLDecoder.decode(
                        pair.substringAfter('=', ""), "UTF-8"
                    )
                }.getOrDefault(pair.substringAfter('=', ""))
                val valueSegments = value.split('/')
                    .filter { it.isNotBlank() }
                if (valueSegments.any {
                        it.lowercase() in LISTING_PATH_SEGMENTS
                    }
                ) {
                    return false
                }
            }
        }
        return true
    }

    private fun finishChapterRows(
        rows: List<SourceChapter>,
        pageUrl: String,
        authoritative: Boolean = false
    ): List<SourceChapter> {
        val spec = config.details.chapters
        // v1.3.0 delta (V120-CHECK 50): the chapter-shape gate.
        // A book page's furniture — the "Start Reading" call to
        // action, the book's own tag chips (Magic, Action,
        // Transmigration…) — matches loose chapter selectors
        // on DOM roads and renders as chapter rows (with
        // download buttons) ahead of the real list. Two
        // road-independent shapes can never be chapters: a
        // call-to-action label carrying no chapter number, and
        // a link into a listing path (tag / genre / category
        // collections list BOOKS, never chapters). API roads
        // never produce either shape, so the gate is free for
        // them; DOM roads stop leaking furniture here, at the
        // one choke point every declarative list passes.
        // v1.3.2 (item 85): the shape-consistency gate runs
        // over the CTA/tag survivors — a row with no chapter
        // number anywhere survives only when its URL wears
        // the book's own chapter-URL shape (nav and genre
        // menu anchors never do).
        // v1.5.2 (FIX-17): a PANELLED harvest is authoritative —
        // its rows come from the site's own table-of-contents
        // panels, each parsed with the chapter row spec, not
        // from a loose selector swept over a whole page. The
        // shape-consistency gate exists for that loose sweep;
        // judged against a panelled list it kills real
        // unnumbered chapters (Light Novel Translations'
        // "Intro to Magic" — an unnumbered slug among numbered
        // chapter-N slugs, verified live 2026-11-03). The
        // CTA/listing gates above it still apply.
        val shaped = if (authoritative) {
            rows.filter { isChapterShaped(it) }
        } else {
            ChapterShape.filterConsistent(
                rows.filter { isChapterShaped(it) }, pageUrl
            )
        }
        // v1.3.2 (items 64/80/82, scope B/R3): the fragments a
        // list arrives in — book-page slice, embedded JSON,
        // pagination pages, an API answer — MERGE by canonical
        // chapter identity (the richest record wins a
        // duplicate: the dated API row beats the dateless DOM
        // row for the same chapter) and, when the list's
        // numbers are unique and near-complete, ORDER BY
        // NUMBER: a newest-first fragment stitched onto an
        // ascending one (WoopRead, LibRead) settles into
        // reading order here instead of reaching the store
        // stitched. Lists whose numbers can't carry the order
        // fall through to the site-order finishing below,
        // unchanged.
        return ChapterIdentity.settle(shaped) { merged ->
            settleSiteOrder(merged, spec)
        }
    }

    /** The pre-v1.3.2 finishing, kept as the fallback for
     * lists whose numbers cannot carry their order: the
     * config's reverse flag, then the reading-order
     * invariant flip. */
    private fun settleSiteOrder(
        unique: List<SourceChapter>,
        spec: ChapterListSpec
    ): List<SourceChapter> {
        val ordered = if (spec.reverse) unique.asReversed() else unique
        // v1.1.2: the reading-order invariant. Everything
        // downstream — the stored Chapter.index the reconciler
        // assigns from list position, saved progress, the
        // Library hero, the Continue pill — treats position as
        // reading order. A list that is still strongly
        // descending in its chapter numbers after the config's
        // own reverse handling is a list whose order was
        // misread (a derived config whose newest-first
        // detection missed, a lane whose flag is wrong): flip
        // it here, at the one choke point every declarative
        // list passes through, so no stored book can be upside
        // down. ChapterOrder's bar is deliberately high (see
        // its doc) — an ordinary list is never touched.
        return if (ChapterOrder.isStronglyDescending(ordered)) {
            ordered.asReversed()
        } else {
            ordered
        }
    }

    /**
     * The F1 pagination walk: fetch pages 2, 3, … of the declared
     * endpoint through the source's own HTTP context (declared
     * headers ride along; whitelist/session/rate limit apply),
     * appending each page's NEW rows to [rows] in site order.
     * Stops on: a page that fails to load or parse (the rows
     * gathered so far are kept — a broken page 14 must not lose
     * chapters 1–700), an empty page, a page whose rows were all
     * already seen, a page shorter than the first paginated page
     * (a short page is the last), or the hard page cap.
     */
    private fun walkChapterPages(
        bookDoc: Document,
        pageUrl: String,
        pagination: ChapterListPagination,
        rows: MutableList<SourceChapter>,
        seededFromEndpoint: Boolean = false
    ) {
        val bookId = pagination.bookIdIn(bookIdHaystack(bookDoc)) ?: return
        val seen = rows.mapTo(HashSet()) { it.id }
        var firstPageSize = -1
        var fetched = 0
        // v1.3.0 (E1): page 1 of a slug/id-addressed endpoint is
        // NOT the book page — API chapter lists start at page 1
        // (chikari's paged list, novelping's JSON chapters).
        // The book page's rows are already in [rows]/[seen], so
        // a page-1 fetch simply dedupes against them. EXCEPT
        // when the book page IS the endpoint's first page —
        // [seededFromEndpoint]: the spec's jsonEndpointPath
        // seeded page 1's payload as the book rows — where
        // the walk starts at page 2 as it always did.
        //
        // v1.3.2 (items 71/80, scope A4): where the walk
        // starts depends on what the endpoint IS:
        //  - a JSON API road (jsonArrayPath): the book page
        //    is not a page of the endpoint at all — start at
        //    page 1 (the E1 rule above).
        //  - a {bookUrl} TOC pager (the NovelFire family):
        //    the book page embeds only a WINDOW of the table
        //    of contents — on device it was the pager's page 2
        //    (the list opened at chapter 101 and page 1 was
        //    never fetched) — start at page 1; when page 1
        //    does equal the book slice, its rows dedupe
        //    against the seeds and the walk walks on (the
        //    loop's first-page tolerance below).
        //  - a {bookId} AJAX continuation (Novelight, the F1
        //    road): the book page IS page 1 and the endpoint
        //    serves the REST — its page 1 may not even exist —
        //    start at page 2, as the road always did.
        var page = when {
            seededFromEndpoint -> 2
            pagination.jsonArrayPath != null -> 1
            pagination.urlTemplate.contains("{bookUrl}") -> 1
            else -> 2
        }
        val startPage = page
        // v1.3.0 (E1): the chapter total a JSON endpoint states.
        var knownTotal = 0
        val slug = ChapterListPagination.bookSlugOf(pageUrl)
        // v1.3.0 delta: a single-shot endpoint (NovelBuddy)
        // answers EVERY page with the same payload — fetching
        // page 2 only to watch it dedupe to nothing doubles a
        // ~800 KB download on slow networks. When the next
        // page's request is byte-identical to the previous
        // one, the list is already whole: stop before fetching.
        var prevRequest: Pair<String, String?>? = null
        // v1.5.6 (§1.4, fact vii): the walk-summary line for
        // THIS walk too (the full-list walk — the road a
        // reversed endpoint book, BrightNovel included, takes
        // through legacyFullWalk). Same facts as WalkSession's
        // summary; emitted once, at the walk's exit.
        // v1.5.37 (combined build, S1): the fragment/DOM road
        // logs too — the old jsonArrayPath gate meant a
        // fragment truncation left NO diagnostic trace at all
        // (the owner's 950-chapter Novelight list died at
        // page 20 invisibly; BIG-BOOK-REFRESH-FORENSICS Q5).
        var walkSummaryLogged = false
        fun emitWalkSummary(reason: String) {
            if (walkSummaryLogged) return
            walkSummaryLogged = true
            DiagnosticLog.record(
                "endpoint-walk",
                "walk summary: pages attempted=$fetched, " +
                    "stop=$reason, rows=${rows.size}, " +
                    "stated total=" +
                    (if (knownTotal > 0) knownTotal.toString() else "none"),
                config.id
            )
        }
        var loopStop = "MAX_LIST_PAGES"
        while (fetched < MAX_LIST_PAGES) {
            // v1.3.3 (V132-CHECK 21): the walk's hard budget —
            // a stalling road ends the walk here with the
            // rows gathered so far (and the truncated mark)
            // instead of chaining page renders forever.
            if (walkBudgetSpent()) {
                emitWalkSummary("budget spent")
                return
            }
            val url = resolveUrl(
                pagination.endpointFor(bookId, page, slug, pageUrl)
            )
            val requestKey = url to pagination.bodyFor(
                bookId, page, slug, pageUrl
            )
            if (requestKey == prevRequest) {
                loopStop = "identical request repeated (single-shot)"
                break
            }
            prevRequest = requestKey
            // v1.5.5 (§2): on the JSON-endpoint road the page
            // fetch is STRICT — a failure throws out of the
            // whole walk (the sync records an error, never a
            // truncated "complete" list); only a valid empty
            // page ends the walk below. The DOM/fragment road
            // keeps its nullable page semantics untouched.
            if (pagination.jsonArrayPath != null) {
                val strictPage = try {
                    fetchJsonEndpointPageStrict(
                        pagination, bookId, page, pageUrl,
                        bookDoc = bookDoc,
                        isFirstFetchedPage = fetched == 0
                    )
                } catch (error: SourceException) {
                    // v1.5.6 (§1.4, fact vii): the summary
                    // names the page error before the strict
                    // throw ends the walk.
                    emitWalkSummary("page error")
                    throw error
                }
                strictPage.total?.let { if (it > 0) knownTotal = it }
                val strictRows = strictPage.rows
                fetched++
                if (strictRows.isEmpty()) {
                    emitWalkSummary("empty page")
                    return
                }
                val strictFresh = strictRows.filter { it.id !in seen }
                if (strictFresh.isEmpty()) {
                    if (fetched > 1 || startPage != 1) {
                        emitWalkSummary("all-duplicate page")
                        return
                    }
                } else {
                    rows += strictFresh
                    seen += strictFresh.map { it.id }
                    if (knownTotal > 0 && seen.size >= knownTotal) {
                        emitWalkSummary("stated total reached")
                        return
                    }
                    if (firstPageSize < 0) {
                        firstPageSize = strictRows.size
                    } else if (strictRows.size < firstPageSize) {
                        emitWalkSummary("short page")
                        return
                    }
                }
                page++
                continue
            }
            val fetchedPage: PageFetch = run {
                var attemptResult: PageFetch? = null
                val backoffsMs = longArrayOf(0L, 600L, 1500L)
                for (waitMs in backoffsMs) {
                    if (waitMs > 0L) {
                        kotlinx.coroutines.runBlocking {
                            kotlinx.coroutines.delay(waitMs)
                        }
                    }
                    attemptResult = runCatching {
                        val response = if (
                            pagination.method.equals("POST", ignoreCase = true) &&
                            pagination.body != null
                        ) {
                            context.http.post(
                                url,
                                pagination.bodyFor(bookId, page, slug, pageUrl)
                                    ?: "",
                                headers = pagination.headers
                            )
                        } else {
                            context.http.get(url, pagination.headers)
                        }
                        if (response.status !in 200..299) return@runCatching null
                        if (pagination.jsonArrayPath != null) {
                            val root = runCatching {
                                ajaxJson.parseToJsonElement(response.body)
                            }.getOrNull() ?: return@runCatching null
                            val total = pagination.jsonTotalPath?.let { path ->
                                (EmbeddedJson.resolve(root, path)
                                    as? kotlinx.serialization.json.JsonPrimitive)
                                    ?.contentOrNull?.toIntOrNull()
                            }
                            PageFetch(jsonEndpointRows(root, pageUrl, bookId), total)
                        } else {
                            val html = paginationFragmentHtml(response.body, pagination)
                                ?: return@runCatching null
                            val fragment = Jsoup.parseBodyFragment(html, pageUrl)
                            // Patch A (code 131): the fragment road
                            // honours the endpoint's STATED total too —
                            // resolved from the same JSON envelope the
                            // fragment was extracted from, so the walk
                            // ends exactly at the declared total.
                            PageFetch(
                                rowsFromElements(selectFragmentRows(fragment), pageUrl),
                                fragmentRoadStatedTotal(response.body, pagination)
                            )
                        }
                    }.getOrElse { error ->
                        // Cancellation is the caller's business, never
                        // a "page failed" signal.
                        if (error is kotlinx.coroutines.CancellationException) {
                            throw error
                        }
                        null
                    }
                    if (attemptResult != null) break
                }
                attemptResult
            } ?: run {
                // v1.5.37 (combined build, S1): a failed page
                // mid-walk is a TRUNCATION, never a silent
                // end — the gathered rows stand, but the sync
                // seam must not stamp the partial list
                // complete (the silent exit that ate Ex
                // Rank's chapters 1–713).
                lastWalkTruncated = true
                emitWalkSummary("page failed")
                return
            }
            fetchedPage.total?.let { if (it > 0) knownTotal = it }
            val fragmentRows = fetchedPage.rows
            fetched++
            if (fragmentRows.isEmpty()) {
                // v1.5.37 (combined build, S1): an empty page
                // is the natural end ONLY when nothing states
                // more rows exist. When the book page's own
                // pagination select (or a stated total) says
                // the page just tried is inside the declared
                // range, the list is truncated, not over.
                val statedPages = pagination.totalPagesIn(bookDoc)
                val moreStated =
                    (knownTotal > 0 && seen.size < knownTotal) ||
                        (statedPages != null && page <= statedPages)
                if (moreStated) {
                    lastWalkTruncated = true
                    emitWalkSummary("empty page (more stated)")
                } else {
                    emitWalkSummary("empty page")
                }
                return
            }
            val fresh = fragmentRows.filter { it.id !in seen }
            if (fresh.isEmpty()) {
                // A page that adds nothing: when the walk
                // STARTED at page 1 of a JSON endpoint, its
                // first page can be the seeds served again
                // (they were parsed from the same payload) —
                // keep walking. Any other repeat — a DOM walk
                // whose next page duplicates the book slice,
                // or a later page cycling — means the list is
                // over: stop.
                if (fetched > 1 || startPage != 1) {
                    emitWalkSummary("all-duplicate page")
                    return
                }
            } else {
                rows += fresh
                seen += fresh.map { it.id }
                if (knownTotal > 0 && seen.size >= knownTotal) {
                    emitWalkSummary("stated total reached")
                    return
                }
                if (firstPageSize < 0) {
                    firstPageSize = fragmentRows.size
                } else if (fragmentRows.size < firstPageSize) {
                    emitWalkSummary("short page")
                    return
                }
            }
            page++
        }
        // v1.5.6 (§1.4, fact vii): the loop left by its cap
        // or by the single-shot repeat break — the strict
        // road's earlier exits already emitted (once-guard).
        // v1.5.37 (combined build, S1): leaving by the page
        // CAP is a truncation — a >5,000-chapter book's list
        // is partial however clean its pages were. The
        // single-shot repeat break stays a natural end.
        if (loopStop == "MAX_LIST_PAGES") {
            lastWalkTruncated = true
        }
        emitWalkSummary(loopStop)
    }

    /** The text the book-id pattern runs over: script bodies
     * first (ids like novelight's `BOOK_ID` live in a script),
     * then the whole serialised page as the fallback. */
    private fun bookIdHaystack(doc: Document): String = buildString {
        for (script in doc.select("script")) {
            append(script.data())
            append('\n')
        }
        // Raw JSON responses parsed by Jsoup have quotes HTML-escaped in
        // outerHtml() (&quot;); wholeText() preserves the literal quotes so
        // patterns like "novel-code": 14970 match cleanly.
        doc.body()?.wholeText()?.takeIf { it.isNotBlank() }?.let {
            append(it)
            append('\n')
        }
        append(doc.outerHtml())
    }

    /**
     * Patch A (code 131): the chapter total a fragment-road
     * (jsonHtmlField) endpoint STATES in its response envelope
     * — the pagination's [ChapterListPagination.jsonTotalPath]
     * resolved over the response body with the same
     * [EmbeddedJson.resolve] + JsonPrimitive→Int extraction the
     * jsonArrayPath branch uses. Null when the spec declares
     * no total path, the body is not a JSON envelope (a raw
     * HTML fragment road), or the path resolves to no integer
     * — every walk then keeps its existing end-of-list
     * heuristics, exactly as before.
     */
    private fun fragmentRoadStatedTotal(
        body: String,
        pagination: ChapterListPagination
    ): Int? {
        val path = pagination.jsonTotalPath
            ?.takeIf { it.isNotBlank() } ?: return null
        val root = runCatching { ajaxJson.parseToJsonElement(body) }
            .getOrNull() ?: return null
        return (EmbeddedJson.resolve(root, path) as? JsonPrimitive)
            ?.contentOrNull?.toIntOrNull()
    }

    /** A pagination response's rows HTML: the body itself, or the
     * configured JSON field's value when the endpoint answers
     * JSON. Null when a JSON answer carries no usable field —
     * the walk treats that as the end of the list. */
    private fun paginationFragmentHtml(
        body: String,
        pagination: ChapterListPagination
    ): String? {
        val field = pagination.jsonHtmlField ?: return body
        val root = runCatching { ajaxJson.parseToJsonElement(body) }
            .getOrNull() as? JsonObject ?: return null
        return (root[field] as? JsonPrimitive)?.content
            ?.takeIf { it.isNotBlank() }
    }

    /** Row elements of a pagination fragment. Fragments carry the
     * rows WITHOUT the page chrome the book-page selector expects
     * (the `.chapters` container, say), so when the list selector
     * matches nothing, each candidate's row-only tail — the last
     * compound after any combinator — is tried before giving up
     * on the page. */
    private fun selectFragmentRows(fragment: Document): List<Element> {
        val spec = config.details.chapters
        val direct = selectChained(fragment, spec.list)
        if (direct.isNotEmpty()) return direct
        for (candidate in SelectorChains.split(spec.list)) {
            val css = SelectorSpec.parse(candidate).css
            if (css.isBlank()) continue
            val tail = rowOnlySelector(css)
            if (tail == css) continue
            val found = runCatching { fragment.select(tail) }.getOrNull()
            if (!found.isNullOrEmpty()) return found
        }
        return emptyList()
    }

    /** The last compound of a selector — everything after the
     * final descendant/child/sibling combinator. */
    private fun rowOnlySelector(css: String): String =
        css.split(Regex("\\s*[>+~]\\s*|\\s+"))
            .filter { it.isNotBlank() }
            .lastOrNull() ?: css

    /**
     * v1.0.5 (A3): the ids of this book's chapters whose list
     * ROW is lock-marked (paid/premium) — one extra book-page
     * fetch, used by the test-drives so their text sampling can
     * skip locked chapters instead of condemning the source.
     */
    fun lockedChapterIds(book: SourceBook): Set<String> {
        val url = bookPageUrl(book)
        val doc = fetchDoc(url)
        val spec = config.details.chapters
        val locked = mutableSetOf<String>()
        for (el in selectChained(doc, spec.list)) {
            if (!ChapterLocks.rowIsLocked(el)) continue
            val link = readSpec(el, spec.link)?.trim().orEmpty()
            if (link.isNotEmpty()) locked += absolute(link, url)
        }
        return locked
    }

    /**
     * v1.0.5 (A7): a details title read with the shared hygiene —
     * trailing date stamps stripped; a date-only read is rejected
     * (null) so the caller keeps the title the book already had.
     */
    /** v1.0.7 draw-check fix: the spec's description, healed
     * when it reads as a truncated SEO snippet. Sources saved
     * before the inference fix can carry a meta-tag spec whose
     * text the site itself sliced ("…was a n..."); when the
     * extracted text ends in an ellipsis cut, the page's own
     * synopsis block (the longest synopsis/description/summary
     * block, when longer) is the real text. */
    private fun readDescription(doc: Document, spec: DetailsSpec): String? {
        val extracted = spec.description
            ?.let { readDocSpec(doc, it) }?.ifBlank { null }
        // v1.3.3 (V132-CHECK 18/20, scope S-add3): the DETAILS-
        // LEG COMPLETENESS PASS. When the configured read finds
        // nothing, "no synopsis" may only be declared after the
        // full carrier ladder has been tried — the synopsis
        // often lives in a carrier the spec never named:
        //  1. the page's own synopsis block (below — the same
        //     scan the snippet-heal uses, hoisted);
        //  2. the meta description / og:description tags;
        //  3. JSON-LD structured data's description field;
        //  4. the family's own payload field — the description
        //     inside an embedded JSON/RSC record (the WoopRead /
        //     WTR road: the book's record rides the page's data
        //     stream while the named container never renders),
        //     or inside an API record served AS the book page
        //     (FenrirRealm / WeTriedTLS: the book URL is the
        //     series record, whose description field the
        //     details leg never read — the carried-in gap).
        if (extracted == null) {
            return synopsisBlockText(doc)
                ?: seriesPayloadDescriptionText(doc)
                ?: metaDescriptionText(doc)
                ?: jsonLdDescriptionText(doc)
                ?: payloadDescriptionText(doc)
        }
        // v1.3.2 (item 76): the page's own synopsis body vs
        // the configured read. A META description is an SEO
        // snippet by construction — boilerplate lead, cut
        // short — so when the spec reads a meta tag (or the
        // text carries the boilerplate / a truncation cut)
        // and the page carries a LONGER synopsis body, the
        // body wins. A body-selector spec reads the body
        // directly and keeps the old heal-only-on-truncation
        // behaviour. Boilerplate is stripped either way.
        val cleaned =
            app.xreader.domain.reader.SynopsisText.stripBoilerplate(extracted)
        val block = synopsisBlockText(doc)
        val snippetShaped =
            LinkInference.isTruncatedSnippet(cleaned) ||
                app.xreader.domain.reader.SynopsisText
                    .hasBoilerplatePrefix(extracted) ||
                app.xreader.domain.reader.SynopsisText
                    .isMetaSpec(spec.description)
        return if (
            block != null && block.length > cleaned.length &&
            (snippetShaped || block.length >= cleaned.length * 5 / 4)
        ) {
            block
        } else {
            cleaned
        }
    }

    /** Ladder rung 1: the page's longest synopsis-shaped
     * block (the v1.3.2 snippet-heal scan, factored out so the
     * completeness ladder reuses it verbatim). */
    private fun synopsisBlockText(doc: Document): String? =
        doc.select(
            "[class*=synopsis], [class*=description], [class*=summary]"
        ).map {
            app.xreader.domain.reader.SynopsisText
                .stripBoilerplate(it.text().trim())
        }
            .filter { it.length >= 40 }
            .maxByOrNull { it.length }

    /** Ladder rung 2: the meta description tags — the SEO
     * snippet, boilerplate-stripped, better than no synopsis
     * at all (the v1.3.2 rule only let it WIN against a
     * configured read; here it is the fallback carrier). */
    private fun metaDescriptionText(doc: Document): String? {
        for (selector in listOf(
            "meta[name=description]", "meta[property=og:description]",
            "meta[name=twitter:description]"
        )) {
            val raw = doc.selectFirst(selector)?.attr("content")
                ?.trim()?.ifEmpty { null } ?: continue
            val cleaned = app.xreader.domain.reader.SynopsisText
                .stripBoilerplate(raw)
            if (cleaned.length >= 40) return cleaned
        }
        return null
    }

    /** Ladder rung 3: JSON-LD structured data — many book
     * pages carry the full synopsis only in their ld+json
     * block (top-level, in an @graph, or as the mainEntity). */
    private fun jsonLdDescriptionText(doc: Document): String? {
        for (script in doc.select("script[type=application/ld+json]")) {
            val root = runCatching {
                ajaxJson.parseToJsonElement(script.data())
            }.getOrNull() ?: continue
            val found = jsonLdDescription(root)
            if (found != null) return found
        }
        return null
    }

    private fun jsonLdDescription(
        element: kotlinx.serialization.json.JsonElement
    ): String? {
        when (element) {
            is kotlinx.serialization.json.JsonObject -> {
                (element["description"]
                    as? kotlinx.serialization.json.JsonPrimitive)
                    ?.contentOrNull?.trim()
                    ?.let { raw ->
                        val cleaned = app.xreader.domain.reader
                            .SynopsisText.stripBoilerplate(raw)
                        if (cleaned.length >= 40) return cleaned
                    }
                for (key in listOf("@graph", "mainEntity", "itemListElement")) {
                    element[key]?.let { child ->
                        jsonLdDescription(child)?.let { return it }
                    }
                }
            }
            is kotlinx.serialization.json.JsonArray ->
                for (child in element) {
                    jsonLdDescription(child)?.let { return it }
                }
            else -> Unit
        }
        return null
    }

    /** Ladder rung 2b (1.9.11, BrightNovel): the opened
     * series' OWN description inside an Inertia data-page
     * payload — props.series.description — read scoped,
     * before meta/SEO snippets and before the unscoped
     * longest-candidate scan, which a recommended book's
     * longer description could otherwise win. */
    private fun seriesPayloadDescriptionText(
        doc: Document
    ): String? {
        for (el in doc.select("[data-page]")) {
            val root = runCatching {
                ajaxJson.parseToJsonElement(el.attr("data-page"))
            }.getOrNull() as? kotlinx.serialization.json.JsonObject
                ?: continue
            val props = root["props"] as?
                kotlinx.serialization.json.JsonObject
            val series = (props?.get("series") ?: root["series"])
                as? kotlinx.serialization.json.JsonObject
                ?: continue
            for (key in listOf("description", "synopsis")) {
                val raw = (series[key] as?
                    kotlinx.serialization.json.JsonPrimitive)
                    ?.contentOrNull ?: continue
                val cleaned = app.xreader.domain.reader
                    .SynopsisText.stripBoilerplate(raw)
                if (cleaned.length >= 40) return cleaned
            }
        }
        return null
    }

    /** Ladder rung 4: the family's own payload field — a
     * "description"/"synopsis" string inside the page's data
     * payloads: embedded JSON and RSC streams in script tags
     * (WoopRead/WTR), or an API record served AS the book
     * page (FenrirRealm / WeTriedTLS — the doc's body text IS
     * the record). Escaped (RSC) and plain (API) forms are
     * both read; the value is JSON-decoded, never regex-
     * trusted; the longest real candidate wins so navigation
     * chrome can never outbid the book's own record. */
    private fun payloadDescriptionText(doc: Document): String? {
        val candidates = mutableListOf<String>()
        val bodyText = doc.body()?.text()?.trim().orEmpty()
        if (bodyText.startsWith("{") || bodyText.startsWith("[")) {
            candidates += bodyText
        }
        for (script in doc.select("script")) {
            val data = script.data()
            if (data.contains("description") || data.contains("synopsis")) {
                candidates += data
            }
        }
        // 1.9.11 (BrightNovel, owner: no synopsis on any
        // details page): an Inertia page carries its whole
        // model in the div#app[data-page] ATTRIBUTE, not a
        // script tag — the ladder scanned scripts only, so
        // props.series.synopsis was never read and every
        // BrightNovel book stored a blank description.
        // Attribute carriers join the same candidate scan.
        for (el in doc.select("[data-page]")) {
            val data = el.attr("data-page")
            if (data.contains("description") ||
                data.contains("synopsis")
            ) {
                candidates += data
            }
        }
        var best: String? = null
        for (text in candidates) {
            for (key in listOf("description", "synopsis")) {
                for (raw in payloadFieldValues(text, key)) {
                    decodePayloadString(raw)
                        ?.let { value ->
                            if (value.length > (best?.length ?: 0)) {
                                best = value
                            }
                        }
                }
            }
        }
        return best?.let {
            app.xreader.domain.reader.SynopsisText.stripBoilerplate(it)
        }?.takeIf { it.length >= 40 }
    }

    /**
     * v1.5.2 fix (FIX-1c): every raw value of the JSON string
     * field [key] in [text] — plain form (`"key": "…"`) and
     * escaped form (`\"key\": \"…\"`, an RSC stream's quotes) —
     * with escapes intact for [decodePayloadString]. A linear
     * scan replacing the regex pair that recursed once per
     * matched character (see the note at the old regexes'
     * site): a plain value ends at the first quote its
     * backslash run doesn't escape; an escaped value ends at
     * the first backslash-quote pair at a pair boundary —
     * exactly the two shapes the old patterns matched.
     */
    private fun payloadFieldValues(
        text: String,
        key: String
    ): List<String> {
        val values = mutableListOf<String>()
        for (escaped in listOf(false, true)) {
            val needle = if (escaped) "\\\"$key\\\"" else "\"$key\""
            var from = 0
            while (true) {
                val keyAt = text.indexOf(needle, from)
                if (keyAt < 0) break
                var i = skipPayloadWs(text, keyAt + needle.length)
                if (i >= text.length || text[i] != ':') {
                    from = keyAt + needle.length
                    continue
                }
                i = skipPayloadWs(text, i + 1)
                val valueStart: Int
                if (escaped) {
                    if (i + 1 < text.length && text[i] == '\\' &&
                        text[i + 1] == '"'
                    ) {
                        valueStart = i + 2
                    } else {
                        from = keyAt + needle.length
                        continue
                    }
                } else {
                    if (i < text.length && text[i] == '"') {
                        valueStart = i + 1
                    } else {
                        from = keyAt + needle.length
                        continue
                    }
                }
                var j = valueStart
                var run = 0
                var end = -1
                while (j < text.length) {
                    val c = text[j]
                    if (c == '\\') {
                        run++
                        j++
                        continue
                    }
                    if (c == '"') {
                        if (!escaped && run % 2 == 0) {
                            end = j
                            break
                        }
                        if (escaped && run % 2 == 1) {
                            end = j - 1
                            break
                        }
                    }
                    run = 0
                    j++
                }
                if (end < 0) break
                values += text.substring(valueStart, end)
                from = end + 1
            }
        }
        return values
    }

    private fun skipPayloadWs(text: String, from: Int): Int {
        var j = from
        while (j < text.length && text[j].isWhitespace()) j++
        return j
    }

    /** JSON-decode one extracted payload string value; null
     * when it isn't a plausible synopsis (too short, or the
     * extraction wasn't a clean string at all). */
    private fun decodePayloadString(raw: String): String? {
        val decoded = runCatching {
            (ajaxJson.parseToJsonElement("\"$raw\"")
                as? kotlinx.serialization.json.JsonPrimitive)
                ?.contentOrNull
        }.getOrNull() ?: return null
        val cleaned = decoded.trim()
        return cleaned.takeIf { it.length >= 40 }
    }

    private fun readTitle(doc: Document, rawSpec: String?): String? {
        val raw = rawSpec?.let { readDocSpec(doc, it) }?.trim()?.ifBlank { null }
            ?: return null
        val cleaned = TitleCleaner.clean(raw)
        if (cleaned.isBlank() || TitleCleaner.isDateOnly(cleaned)) return null
        return cleaned
    }

    // ── chapter content ─────────────────────────────────────────────

    override fun chapterContent(chapter: SourceChapter): SourceChapterContent =
        chapterContent(chapter, prefetchedFirstPage = null)

    /** v1.2.0 (A2): the chapter read, handed the document the
     * CALLER just fetched for this chapter's FIRST page (a Live
     * Source's chapter-shape derivation fetch) so the page
     * isn't fetched — on a rendered site, RENDERED — twice for
     * one open. Only the first page can come from the caller:
     * the nextPage chain fetches normally. The document is
     * used only when its own URL matches the page it stands in
     * for. The AJAX text mode never fetches the chapter page,
     * so it ignores the hint. No other behaviour changes.
     *
     * v1.2.0 (C1) note: the nextPage walk below stays
     * SEQUENTIAL by design here — a page's next URL is only
     * known after that page parses, the per-page work between
     * fetches is a clone/strip of the content element (the
     * expensive conversion runs ONCE, over the combined
     * fragment, after the walk), and this read is synchronous
     * host code whose fetch seam (HostHttp) is itself a
     * blocking runBlocking per call, so an overlapped fetch
     * would need a second thread rendezvousing with the
     * single-WebView render mutex and the shared rate limiter
     * for a gain measured in the clone/strip time only. */
    fun chapterContent(
        chapter: SourceChapter,
        prefetchedFirstPage: Document?
    ): SourceChapterContent =
        // v1.5.12 (Front 1, S1): the chapter CONTENT road is
        // render-capped — every fetch this read makes (the
        // chapter page, its next-page chain, the AJAX text
        // endpoint) runs inside [ContentRoadCap], so the
        // escalating fetcher serves it from the static road +
        // the fetch bridge and never places a full WebView
        // render (60–105 s, main-resident) behind a reading
        // tap. Catalogue / book / chapter-list entries never
        // enter this scope and keep their full escalation.
        ContentRoadCap.runCapped {
            chapterContentRoad(chapter, prefetchedFirstPage)
        }

    /** The chapter read itself, inside the S1 cap (see the
     * [chapterContent] wrapper above). */
    private fun chapterContentRoad(
        rawChapter: SourceChapter,
        prefetchedFirstPage: Document?
    ): SourceChapterContent {
        // Patch 2 (domain moves): a stored chapter address
        // can predate the source's current host exactly like
        // a stored book address — heal it onto the base host
        // at the door (the book road's rule), so a domain
        // move never strands downloaded/library chapters on
        // the dead host. Allowed hosts pass byte-identical.
        val chapter = if (rawChapter.id.startsWith("http://") ||
            rawChapter.id.startsWith("https://")
        ) {
            val healed = healedStoredBookUrl(rawChapter.id)
            if (healed != rawChapter.id) {
                rawChapter.copy(id = healed)
            } else {
                rawChapter
            }
        } else {
            rawChapter
        }
        // Manga programme (M1): an image source's chapter is
        // its ordered page list — the prose road below (AJAX
        // text mode included) never runs for it.
        if (config.mediaKind.isManga) {
            return mangaChapterContent(chapter, prefetchedFirstPage)
        }
        val spec = config.chapter
        // v1.0.5 Stage 1.5: AJAX text mode — when the config
        // declares it AND this chapter's URL yields a numeric id,
        // the text comes from the JSON endpoint instead of the
        // (shell) chapter page. When either doesn't hold, the
        // static path below runs exactly as it always has.
        val ajax = spec.ajax
        if (ajax != null) {
            val endpoint = ajax.endpointFor(chapter.id)
            if (endpoint != null) return ajaxChapterContent(chapter, ajax, endpoint)
        }
        var url: String? = chapter.id
        val fragments = mutableListOf<String>()
        var title: String? = null
        var pages = 0
        var firstPageDoc: Document? = null
        var firstPageUrl: String = chapter.id
        while (url != null && pages < MAX_CHAPTER_PAGES) {
            pages++
            val pageUrl: String = url!!
            val doc = if (pages == 1) {
                prefetchedFirstPage?.takeIf { documentUrl(it) == pageUrl }
                    ?: fetchDoc(pageUrl)
            } else {
                fetchDoc(pageUrl)
            }
            if (firstPageDoc == null) {
                firstPageDoc = doc
                firstPageUrl = pageUrl
            }
            // Patch 2: a chapter the page's own payload marks
            // paid/premium (and not unlocked for this reader)
            // is the typed locked failure — its preview stub
            // is never served as the chapter. Checked on the
            // first page only; the payload is the whole
            // chapter's state.
            if (pages == 1 && spec.lockedJsonPath != null &&
                embeddedBoolean(doc, spec.lockedJsonPath) &&
                !(spec.unlockedJsonPath != null &&
                    embeddedBoolean(doc, spec.unlockedJsonPath))
            ) {
                throw SourceException(AJAX_TEXT_EMPTY_MESSAGE)
            }
            if (title == null) {
                title = spec.title?.let { readDocSpec(doc, it) }?.ifBlank { null }
            }
            var matchedElement = firstChainedMatch(doc, spec.content)?.first
            if (matchedElement == null) {
                // v1.5.3 (finding #2, item 5b): EMBEDDED-JSON
                // CONTENT PATH. An app-driven chapter page
                // (Inertia/Laravel — BrightNovel) carries no
                // prose container in its DOM at all: the
                // chapter text is a string inside the page's
                // embedded payload. When the declared content
                // spec names a dot path that resolves in the
                // page's embedded roots to text, that text IS
                // the chapter fragment. Tried only where the
                // DOM read already failed — every working
                // config behaves exactly as before.
                val embedded = embeddedContentHtml(
                    doc, spec.content, pageUrl
                )
                if (embedded != null) {
                    fragments += embedded
                    // The payload is the whole chapter — no
                    // next-page chain follows it.
                    url = null
                    continue
                }
                // v1.5.0 (A6): AUTOMATIC KIND ROUTING —
                // the prose container isn't on this page.
                // On a both-kinds site (Chikari, Asura) a
                // manhwa chapter's page is a strip of page
                // images instead: when the page carries a
                // real page-image set, this chapter is an
                // IMAGE chapter whatever the source's kind
                // says, and it reads in the image reader.
                if (pages == 1) {
                    imageChapterFrom(doc, chapter, pageUrl, title)
                        ?.let { return it }
                }
                // Code 133 (2026-12-01): DENSEST-BLOCK
                // FALLBACK — the last resort before giving
                // up. Empire Novel's live chapter page
                // carries its prose in a container no
                // published selector names (the plugin
                // chain verified against a Jan-2025 archive
                // is dead on the current site, and the page
                // itself sits behind a check only the
                // phone's browser view can pass, so the
                // container cannot be pinned from outside).
                // When the declared read, the payload read
                // and the image routing have all missed,
                // serve the page's densest paragraph block
                // (see densestProseBlock) through the same
                // clone/clean pipeline below instead of
                // throwing. Failure-path only: every config
                // whose declared selectors work behaves
                // exactly as before.
                matchedElement = densestProseBlock(doc)
                if (matchedElement == null) {
                    throw SourceException(
                        "the chapter text wasn't found on the page"
                    )
                }
            }
            val element = matchedElement ?: throw SourceException(
                "the chapter text wasn't found on the page"
            )
            val clone = element.clone()
            for (removeSel in spec.remove) {
                for (candidate in SelectorChains.split(removeSel)) {
                    runCatching { clone.select(candidate).remove() }
                }
            }
            // <picture> elements unwrap to their plain <img>
            // (QuickNovel's Lnori shape, owner-ruled
            // 2026-11-03): the block converter reads <img>;
            // a <picture> wrapper (sources + img) would
            // otherwise hide the image from it. DOM-level, on
            // the clone, so the served markup is exact.
            for (pic in clone.select("picture")) {
                val img = pic.selectFirst("img")
                if (img != null) pic.replaceWith(img.clone())
                else pic.remove()
            }
            fragments += clone.html()
            url = spec.nextPage?.let { nextSel ->
                val (nextEl, parsed) = firstChainedMatch(doc, nextSel)
                    ?: return@let null
                val href = if (parsed.attr != null) {
                    readAttr(nextEl, parsed.attr)
                } else {
                    nextEl.attr("href").ifBlank { nextEl.selectFirst("a")?.attr("href") }
                }
                val target = href?.takeIf { it.isNotBlank() }
                    ?.let { absolute(it, url!!) } ?: return@let null
                // WS3 (class F): the chaining guard — a stored
                // next-page rule that actually points at the
                // NEXT CHAPTER stops the chain at this chapter's
                // end instead of gluing the next chapter's text
                // onto this one. Same-chapter pagination (same
                // path / sub-path) chains exactly as before.
                if (LinkInference.isNextChapterHref(url!!, target, nextEl.text())) {
                    null
                } else {
                    target
                }
            }
        }
        var combined = fragments.joinToString("\n")
        // v1.5.3 (finding #4, item 15): this chapter opens a
        // volume (or the book) — its harvested gallery
        // illustrations lead it. The <img> tags ride the
        // ordinary fragment conversion and the fetch path's
        // per-book image pipeline, landing as leading image
        // blocks; no reader change is involved.
        val leads = galleryLeads[chapter.id]
        if (!leads.isNullOrEmpty()) {
            combined = leads.joinToString("\n") { url ->
                "<p><img src=\"$url\"/></p>"
            } + "\n" + combined
        }
        // v1.5.0 (A6): the container existed but carried
        // almost no prose — on a both-kinds site that is an
        // image chapter wearing a prose container (the images
        // sit inside it). Sniff the first page before serving
        // a near-empty "chapter".
        val proseChars = Jsoup.parseBodyFragment(combined, chapter.id)
            .text().length
        if (proseChars < MIN_PROSE_CHARS && firstPageDoc != null) {
            imageChapterFrom(firstPageDoc, chapter, firstPageUrl, title)
                ?.let { return it }
        }
        // Convert once, on the concatenated fragment, so multi-page
        // chapters read as one continuous text.
        val doc = Jsoup.parseBodyFragment(combined, chapter.id)
        cacheChapter(chapter.id, doc)
        return SourceChapterContent(html = combined, title = title)
    }

    /**
     * v1.5.0 (A6): build an IMAGE chapter from a page the
     * prose road couldn't read — the per-book half of
     * automatic kind routing. Uses the config's declared
     * pages spec when it has one; otherwise sniffs the page
     * for a page-image set (at least [MIN_SNIFFED_PAGES]
     * plausible page images, preferring the ones inside the
     * chapter container). Returns null when the page carries
     * no such set — the prose road's own verdict then stands.
     */
    private fun imageChapterFrom(
        doc: Document,
        chapter: SourceChapter,
        pageUrl: String,
        title: String?
    ): SourceChapterContent? {
        val spec = config.chapter
        val declared = spec.pages?.takeIf { it.isNotBlank() }
        val pageUrls = if (declared != null) {
            extractPageUrls(doc, declared, pageUrl)
        } else {
            sniffPageImageUrls(doc, spec, pageUrl)
        }
        if (pageUrls.size < MIN_SNIFFED_PAGES) return null
        val pages = ChapterPages(pageUrls.map { ChapterPage(url = it) })
        cacheChapter(chapter.id, ChapterContent(pages = pages), doc)
        val html = pages.pages.joinToString("\n") { page ->
            "<img src=\"" +
                page.url.replace("&", "&amp;").replace("\"", "&quot;") +
                "\"/>"
        }
        return SourceChapterContent(html = html, title = title)
    }

    /**
     * v1.5.8 (B2 / F3 Fix 2 + F1 M3): the fetcher-seam entry to
     * [imageChapterFrom]'s exact rule, for chapter HTML that
     * arrived on a road the DOM walk never touches (the AJAX
     * text road, the embedded-JSON road). The rule is the
     * A6 rule unchanged: the fragment's prose under
     * [MIN_PROSE_CHARS] AND a page-image set of at least
     * [MIN_SNIFFED_PAGES]. On a hit the pages record is
     * stashed exactly where the DOM road stashes it
     * ([pagesOf] / [contentOf]), so the fetch seam stores it
     * alongside the content and tier-2 evidence can testify
     * from it. Returns the record, or null when the fragment
     * is prose (the novel fence: a real prose chapter's text
     * never qualifies) or carries no real page-image set.
     */
    fun sniffImageChapterEvidence(
        chapter: SourceChapter,
        html: String
    ): ChapterPages? {
        if (html.isBlank() || !html.contains("<img", ignoreCase = true)) {
            return null
        }
        val doc = Jsoup.parseBodyFragment(html, chapter.id)
        if (doc.text().length >= MIN_PROSE_CHARS) return null
        imageChapterFrom(doc, chapter, chapter.id, null) ?: return null
        return pagesOf(chapter.id)
    }

    /** v1.5.9 (Finding 5 §6): the FULL-SIZE candidate an
     * <img> offers beyond its (possibly preview) src, or
     * null when it offers none: `data-full` first — the
     * full-size attribute Fenrir's markup contract carries
     * (its reader bundle builds every comic <img> with
     * src=preview_url, data-full=original_url) — else the
     * LARGEST-width `srcset` candidate. The preview is a
     * deliberate momentary placeholder on the site's own
     * reader; storing it is storing the blur. Blank and
     * `data:` values never count as a full-size door.
     * Shared by both page pickers ([sniffPageImageUrls] and
     * [pageUrlOf]) so the order can never drift between
     * them. Returns the RAW attribute value; callers
     * absolutise exactly as they do every other candidate. */
    private fun fullSizeCandidate(img: Element): String? {
        val full = img.attr("data-full").trim()
        if (full.isNotEmpty() && !full.startsWith("data:")) {
            return full
        }
        val srcset = img.attr("srcset").trim()
        if (srcset.isNotEmpty()) {
            return largestSrcsetCandidate(srcset)
        }
        return null
    }

    /** v1.5.9 (Finding 5 §6): the largest-width candidate
     * of a `srcset` value — width descriptors parsed and
     * the MAX taken, never the first entry (in a width
     * ladder the first is the smallest: Fenrir's ladder is
     * 480/768/1280). Entries without a width descriptor
     * count as width 0, so any width-bearing entry beats
     * them; `data:` entries never win. Null when the value
     * carries no usable entry. */
    private fun largestSrcsetCandidate(srcset: String): String? {
        var best: String? = null
        var bestWidth = -1
        for (entry in srcset.split(',')) {
            val parts = entry.trim().split(Regex("\\s+"))
                .filter { it.isNotEmpty() }
            if (parts.isEmpty()) continue
            val url = parts[0]
            if (url.startsWith("data:")) continue
            val width = parts.getOrNull(1)
                ?.removeSuffix("w")?.toIntOrNull() ?: 0
            if (best == null || width > bestWidth) {
                best = url
                bestWidth = width
            }
        }
        return best
    }

    /** The sniffed page-image set of one chapter page:
     * http(s) images in document order, data-URIs and
     * chrome-sized images excluded, duplicates collapsed.
     * Images inside the chapter content container win when
     * the container exists (a novel page's lone cover or
     * author portrait never reaches the threshold anyway). */
    private fun sniffPageImageUrls(
        doc: Document,
        spec: ChapterSpec,
        pageUrl: String
    ): List<String> {
        val container = firstChainedMatch(doc, spec.content)?.first
        val scope = container ?: doc
        val found = LinkedHashSet<String>()
        for (img in scope.select("img")) {
            // v1.5.9 (Finding 5 §6): the full-size door wins
            // over the (possibly preview) data-src/src tail —
            // data-full, else the largest srcset candidate,
            // else exactly the read that stood before.
            val raw = fullSizeCandidate(img)
                ?: img.attr("data-src").ifBlank { img.attr("src") }
            if (raw.isBlank() || raw.startsWith("data:")) continue
            val width = img.attr("width").toIntOrNull()
            val height = img.attr("height").toIntOrNull()
            if ((width != null && width < 200) ||
                (height != null && height < 200)
            ) {
                continue
            }
            val absoluteUrl = absolute(raw, pageUrl)
            if (absoluteUrl.startsWith("http://") ||
                absoluteUrl.startsWith("https://")
            ) {
                found += absoluteUrl
            }
        }
        return found.toList()
    }

    /**
     * Manga programme (M1): the image chapter read. The
     * chapter page (and its [ChapterSpec.nextPage] chain — a
     * chapter split across web pages accumulates in order,
     * under the same next-chapter guard as the text road) is
     * mined for its page images via [ChapterSpec.pages]; the
     * result is the chapter's [ChapterPages] record, stashed
     * as the chapter's normalised [ChapterContent] exactly
     * where the host's fetch path looks for it ([contentOf] /
     * [pagesOf]), so it persists with the chapter through the
     * ordinary storage path. The returned HTML is the same
     * pages as an <img> fragment, in order — the honest
     * string form of an image chapter for any consumer that
     * only speaks the extension API. A chapter page with no
     * page images on it fails in plain words, like a text
     * page with no prose.
     */
    private fun mangaChapterContent(
        chapter: SourceChapter,
        prefetchedFirstPage: Document?
    ): SourceChapterContent {
        val spec = config.chapter
        // v1.5.8 (A7 / F1 M2): a BLANK pages spec no longer
        // hard-throws. The link learner never writes a pages
        // selector, so a learner config stamped MANGA failed
        // EVERY fresh chapter deterministically ("this manga
        // source doesn't say where its chapter pages are").
        // With no declared spec the road extracts via the
        // prose road's own sniff — [sniffPageImageUrls] under
        // [imageChapterFrom]'s exact rule (the
        // [MIN_SNIFFED_PAGES] threshold is applied to the
        // walked set below) — so a stamped learner config
        // behaves like a native manga config with a sniffed
        // pages rule. No config rewrite, no schema change.
        val pagesSpec = spec.pages?.takeIf { it.isNotBlank() }
        var url: String? = chapter.id
        val pageUrls = LinkedHashSet<String>()
        var title: String? = null
        var firstDoc: Document? = null
        var pagesWalked = 0
        while (url != null && pagesWalked < MAX_CHAPTER_PAGES) {
            pagesWalked++
            val pageUrl: String = url!!
            val doc = if (pagesWalked == 1) {
                prefetchedFirstPage?.takeIf { documentUrl(it) == pageUrl }
                    ?: fetchDoc(pageUrl)
            } else {
                fetchDoc(pageUrl)
            }
            if (firstDoc == null) firstDoc = doc
            if (title == null) {
                title = spec.title?.let { readDocSpec(doc, it) }
                    ?.ifBlank { null }
            }
            pageUrls += if (pagesSpec != null) {
                extractPageUrls(doc, pagesSpec, pageUrl)
            } else {
                sniffPageImageUrls(doc, spec, pageUrl)
            }
            url = spec.nextPage?.let { nextSel ->
                val (nextEl, parsed) = firstChainedMatch(doc, nextSel)
                    ?: return@let null
                val href = if (parsed.attr != null) {
                    readAttr(nextEl, parsed.attr)
                } else {
                    nextEl.attr("href")
                        .ifBlank { nextEl.selectFirst("a")?.attr("href") }
                }
                val target = href?.takeIf { it.isNotBlank() }
                    ?.let { absolute(it, pageUrl) } ?: return@let null
                // The same chaining guard as the text road: a
                // "next" link that actually points at the NEXT
                // CHAPTER ends this chapter's walk.
                if (LinkInference.isNextChapterHref(pageUrl, target, nextEl.text())) {
                    null
                } else {
                    target
                }
            }
        }
        // v1.5.8 (A7): the sniff road's threshold — a sniffed
        // set under [MIN_SNIFFED_PAGES] is not a page list
        // (imageChapterFrom's exact rule); the chapter then
        // takes the ordinary empty-pages road below (prose
        // mirror, else the plain-words failure). A DECLARED
        // pages spec keeps its own law: any extracted set,
        // however small, is the source's declared answer.
        if (pagesSpec == null && pageUrls.size < MIN_SNIFFED_PAGES) {
            pageUrls.clear()
        }
        if (pageUrls.isEmpty()) {
            // v1.5.0 (A6): the mirror direction — an
            // image-kind source whose chapter page carries
            // NO page images but real prose in its content
            // container is a prose chapter of a both-kinds
            // site; it reads in the text reader instead of
            // failing.
            val doc0 = firstDoc
            if (doc0 != null) {
                val element = firstChainedMatch(doc0, spec.content)?.first
                if (element != null &&
                    element.text().length >= MIN_FALLBACK_PROSE_CHARS
                ) {
                    val combined = element.html()
                    val parsed = Jsoup.parseBodyFragment(combined, chapter.id)
                    cacheChapter(chapter.id, parsed)
                    return SourceChapterContent(html = combined, title = title)
                }
            }
            throw SourceException("the chapter pages weren't found on the page")
        }
        val pages = ChapterPages(pageUrls.map { ChapterPage(url = it) })
        firstDoc?.let { doc ->
            cacheChapter(chapter.id, ChapterContent(pages = pages), doc)
        }
        val html = pages.pages.joinToString("\n") { page ->
            "<img src=\"" +
                page.url.replace("&", "&amp;").replace("\"", "&quot;") +
                "\"/>"
        }
        return SourceChapterContent(html = html, title = title)
    }

    /** One chapter page's page-image URLs under the pages
     * spec: absolutised against the page, http(s) only, in
     * document order. */
    private fun extractPageUrls(
        doc: Document,
        rawSpec: String,
        pageUrl: String
    ): List<String> {
        val (elements, spec) = selectAllChained(doc, rawSpec)
        if (elements.isEmpty() || spec == null) return emptyList()
        val attr = spec.attr ?: "src"
        return elements.mapNotNull { element ->
            pageUrlOf(element, attr, pageUrl)
        }
    }

    /** One page element's image URL. Candidates are read in
     * priority order — v1.5.9 (Finding 5 §6): the full-size
     * door first (`data-full`, else the largest `srcset`
     * candidate — the sniff picker's exact order, shared via
     * [fullSizeCandidate]), then the spec's own attribute,
     * then (for an @src read) the lazy-image attributes,
     * since manga pages commonly park the real URL in
     * `data-src` behind a `data:` placeholder in `src` — and
     * a container element falls back to its first descendant
     * <img> (whose full-size door likewise precedes its own
     * attribute tail). The first candidate that resolves to
     * a real http(s) URL wins; blank and `data:` candidates
     * never do. */
    private fun pageUrlOf(
        element: Element,
        attr: String,
        pageUrl: String
    ): String? {
        val candidates = mutableListOf<String>()
        if (element.tagName().equals("img", ignoreCase = true)) {
            fullSizeCandidate(element)?.let { candidates += it }
        }
        readAttr(element, attr)?.let { candidates += it }
        if (attr == "src") {
            for (lazy in LAZY_IMAGE_ATTRS) {
                readAttr(element, lazy)?.let { candidates += it }
            }
        }
        val img = element.selectFirst("img")
        if (img != null && img !== element) {
            fullSizeCandidate(img)?.let { candidates += it }
            readAttr(img, attr)?.let { candidates += it }
            if (attr == "src") {
                for (lazy in LAZY_IMAGE_ATTRS) {
                    readAttr(img, lazy)?.let { candidates += it }
                }
            }
        }
        for (raw in candidates) {
            val cleaned = raw.trim()
            if (cleaned.isBlank() || cleaned.startsWith("data:")) continue
            val absoluteUrl = absolute(cleaned, pageUrl)
            if (absoluteUrl.startsWith("http://") ||
                absoluteUrl.startsWith("https://")
            ) {
                return absoluteUrl
            }
        }
        return null
    }

    /** All elements the first matching candidate of a
     * (possibly chained) selector matches, with that
     * candidate's parsed spec — [firstChainedMatch]'s
     * plural twin, for list-shaped reads (manga pages). */
    private fun selectAllChained(
        doc: Document,
        rawSpec: String
    ): Pair<List<Element>, SelectorSpec?> {
        for (candidate in SelectorChains.split(rawSpec)) {
            val spec = SelectorSpec.parse(candidate)
            if (spec.css.isBlank()) continue
            val found = runCatching { doc.select(spec.css) }.getOrNull()
            if (!found.isNullOrEmpty()) return found to spec
        }
        return emptyList<Element>() to null
    }

    /**
     * The AJAX text mode's read (v1.0.5 Stage 1.5): fetch the
     * declared endpoint through the source's own HTTP context —
     * the declared headers ride along, and the whitelist, login
     * session and rate limit apply exactly as for any other fetch
     * this source makes — then take the configured JSON field as
     * the chapter's HTML and run the chapter spec's ordinary
     * extraction/cleanup over it (the [ChapterSpec.content]
     * selector applies inside the payload when it matches; the
     * payload IS the chapter container when it doesn't, which is
     * the verified shape: `{"content": "<div class=…>prose</div>"}`).
     *
     * An endpoint that answers with no readable text — field
     * missing, field blank, or HTML whose text is empty — is how
     * these sites mark a paid/locked chapter, so it surfaces as
     * the typed empty-text failure the test-drives already
     * understand (they sample another chapter, or report the
     * paid/locked state), never as a silent empty chapter.
     */
    private fun ajaxChapterContent(
        chapter: SourceChapter,
        ajax: ChapterTextAjax,
        endpoint: String
    ): SourceChapterContent =
        // v1.5.12 (Front 1, S4): the ONE boundary bridge of
        // the token road. The Source API this serves is
        // blocking, so the coroutine road begins here — and
        // everything below it (the coordinator calls, the
        // in-context fetch) runs suspend-native inside it:
        // no coordinator runBlocking wrapper is reachable
        // from the fetch road any more.
        kotlinx.coroutines.runBlocking {
            ajaxChapterContentAsync(chapter, ajax, endpoint)
        }

    /** v1.5.12 (Front 1, S2/S4): one chapter open's
     * FULL-RENDER round-trip budget. What this budget
     * counts is a full WebView page load — a harvest visit
     * / mint page load, the 60–105 s main-resident loads
     * the cap exists to prevent: ONE WebView mint per open
     * (the coordinator's in-context mint — its sink
     * adoption costs none). Once that is spent, later mints
     * in this open run OkHttp-only (still single-flight,
     * still classified).
     *
     * v1.5.12 gate fix (Group B): the recovery chain's
     * TERMINAL in-context chapter fetch is NOT a
     * full-render round-trip and is not charged against
     * this budget. It is a JS fetch() inside the page the
     * fetcher already parks on (parkOnMain warm-reuses the
     * parked view — no reload), and it is Fenrir's
     * ESTABLISHED, device-shaped recovery road (v1.5.8,
     * V158FenrirInContextChapterFixture): refusal → mint →
     * second refusal → in-context fetch serves the prose.
     * The original S2 shape counted it against the mint's
     * one round-trip, so after any WebView mint the
     * escalation could never run and the protected payload
     * stood — a speculative cap (its forensics lane had
     * labelled the ANR chain UNPROVEN) amputating a proven
     * read road. The fetch keeps its OWN one-per-open
     * allowance below, independent of the mint spend.
     * Sequential by construction: the chapter road is one
     * call chain, so plain counters need no
     * synchronisation, and no WebView operation is ever
     * held across a plain fetch — each round-trip acquires
     * and releases the rendered fetcher's mutex inside its
     * own call, so composition and any neighbour warm-up
     * are never starved by a lock this road holds. */
    private class MintOpenBudget {
        private var webViewRoundTrips = 0
        private var inContextFetches = 0

        /** Spend the open's one FULL-RENDER WebView
         * round-trip on a mint; false when it is already
         * spent (the caller then mints without the WebView
         * provider). */
        fun trySpendOnMint(): Boolean {
            if (webViewRoundTrips >= 1) return false
            webViewRoundTrips++
            return true
        }

        /** Spend the open's one terminal in-context
         * chapter fetch; false only when one already ran
         * in this open. A mint's full-render spend does NOT
         * block it (see the class doc). */
        fun trySpendOnInContextFetch(): Boolean {
            if (inContextFetches >= 1) return false
            inContextFetches++
            return true
        }
    }

    /**
     * v1.5.37 (combined build): the AJAX chapter road's
     * refusal detail — judge the BODY before flattening a
     * non-2xx answer to a bare status. A site-check
     * challenge's evidence lives only in its body; the old
     * status-only detail ("the site answered HTTP 403")
     * erased the challenge before any classifier could see
     * it, and the reader dead-ended on "blocked… limiting
     * readers" with no solve ever offered
     * (XNOVEL-403-ESCALATION-FORENSICS). A challenge-shaped
     * body yields the typed challenge detail, which
     * SessionNeed / FetchClassification already map to
     * SITE_CHECK; any other refusal keeps the exact status
     * detail it has always carried. One helper for the
     * road's three refusal throws so they cannot drift.
     * (The token-recovery retries are NOT routed through
     * this: their refusals are superseded by the
     * coordinator's own typed outcomes.)
     */
    private fun ajaxRefusalDetail(
        response: app.xreader.extensionapi.HostResponse
    ): String =
        if (SiteCheck.isChallengePage(response.body)) {
            SiteCheck.challengeDetail()
        } else {
            "the site answered HTTP ${response.status}"
        }

    private suspend fun ajaxChapterContentAsync(
        chapter: SourceChapter,
        ajax: ChapterTextAjax,
        endpoint: String
    ): SourceChapterContent {
        // v1.3.4 (T1/T2): the credential-aware entry. A source
        // whose config declares an operation token
        // (FenrirRealm) runs the read-token lifecycle around
        // the fetch; every other source takes exactly the
        // road it always did.
        // v1.3.5 (P0, slice D1): the lifecycle is PER CHAPTER
        // SCOPE — the token for this chapter's canonical
        // endpoint only; another chapter's token never rides
        // this fetch, and this chapter's failures never touch
        // another chapter's token.
        val tokenSpec = config.credentials?.operationToken
        val coordinator = tokenSpec?.let {
            ReadTokenCoordinators.forSource(config.id, it, readTokenStore)
        }
        val chapterScope = ReadTokenCoordinator.chapterScopeKey(endpoint)
        // v1.5.12 (Front 1, S2): this open's budget — one
        // FULL-RENDER round-trip (the WebView mint) across
        // the whole recovery chain below, plus the terminal
        // in-context fetch's own allowance (see
        // [MintOpenBudget]).
        val openBudget = MintOpenBudget()
        // A comfortably valid held token for THIS chapter
        // rides proactively — the common case costs no extra
        // round trip.
        var authToken = coordinator?.currentTokenAwaited(chapterScope)
        var response = fetchAjax(chapter, ajax, endpoint, tokenSpec, authToken?.value)
        if (response.status in 200..299) {
            coordinator?.noteIssuedAwaited(response.headers, chapterScope)
        }
        val root = runCatching {
            ajaxJson.parseToJsonElement(response.body)
        }.getOrNull() as? JsonObject
        val format = (root?.get(FORMAT_FIELD) as? JsonPrimitive)?.contentOrNull
        // T2: an encrypted-format record is TERMINAL — the
        // app never opted into encrypted delivery and never
        // decrypts; the honest state is a locked chapter,
        // not a scrape and not a sign-in demand.
        if (format.equals(FORMAT_ENCRYPTED, ignoreCase = true)) {
            throw SourceException(ENCRYPTED_CHAPTER_MESSAGE)
        }
        // v1.5.5 (§3.5): a RECOGNISED unsupported delivery
        // form is terminal-honest, exactly like encrypted —
        // no mint can make it readable, so it never enters
        // the withholding road below and never degrades into
        // a blank success through the prose gate.
        if (format != null &&
            format.lowercase() in UNSUPPORTED_FORMATS
        ) {
            throw SourceException(UNSUPPORTED_CHAPTER_MESSAGE)
        }
        val lockedByField = ajax.jsonLockField?.let { field ->
            (root?.get(field) as? JsonPrimitive)?.booleanOrNull == true
        } ?: false
        // v1.5.0 (A7i): a token-gated source can answer a
        // tokenless (or stale-token) read with a THIRD state
        // beyond locked/encrypted — an HTTP 200 whose format
        // marker is neither the readable one nor a declared
        // lock, with a protected payload in the content field
        // (the FenrirRealm field shape: signed in, token
        // missing/expired, "the text wasn't readable prose").
        // The old triggers never fired, so the protected blob
        // flowed to the prose gate as a dead end. When the
        // config declares an operation token, ANY format
        // marker that is not the readable one is the site
        // withholding the prose — the mint road is the answer,
        // exactly as for a declared lock. Encrypted stays
        // terminal (handled above, never decrypted).
        val formatWithholds = coordinator != null &&
            response.status in 200..299 && format != null &&
            !format.equals(FORMAT_HTML, ignoreCase = true) &&
            !format.equals(FORMAT_ENCRYPTED, ignoreCase = true)
        val locked = lockedByField ||
            format.equals(FORMAT_LOCKED, ignoreCase = true) ||
            response.status == 401 ||
            formatWithholds
        if (response.status in 200..299 && !locked) {
            return processWithTokenRecovery(
                chapter, ajax, response, coordinator, tokenSpec,
                endpoint, chapterScope, recovered = false,
                openBudget = openBudget
            )
        }
        if (!locked && response.status !in 200..299) {
            throw SourceException(ajaxRefusalDetail(response))
        }
        // LOCKED (or an unauthenticated 401): terminal for
        // the text leg. With no credential contract the
        // typed locked failure stands — NEVER a body scrape.
        if (coordinator == null || tokenSpec == null) {
            if (response.status !in 200..299 && !lockedByField &&
                !format.equals(FORMAT_LOCKED, ignoreCase = true)
            ) {
                throw SourceException(ajaxRefusalDetail(response))
            }
            throw SourceException(AJAX_TEXT_EMPTY_MESSAGE)
        }
        // The mint road: ONE mint for THIS chapter's scope
        // (single-flight per scope, serialised source-wide),
        // ONE retry. A proactive token that was already
        // attached and STILL answered locked is revoked
        // server-side whatever its clock says — invalidate
        // its generation IN THIS SCOPE first so the mint
        // below is a genuine fresh mint, not a replay.
        if (authToken != null) {
            coordinator.invalidateAwaited(chapterScope, authToken.generation)
        }
        val chapterHint = (root?.get(REMINT_ID_FIELD) as? JsonPrimitive)
            ?.contentOrNull
            ?: (root?.get(REMINT_UUID_FIELD) as? JsonPrimitive)?.contentOrNull
            ?: chapter.id.substringAfterLast('/').takeIf { it.isNotBlank() }
        // v1.5.5 (§3.3): the mint order — OkHttp first when no
        // solve is recent; after a solve, the coordinator
        // routes the mint inside the WebView's context
        // (harvest, then in-context mint) via the provider.
        // Capability-scoped: the provider is only built for
        // read-token sources, and the park URL is the
        // chapter's own reader page (the spec's check URL).
        val solvedRecently = recentSolveNow()
        // v1.5.12 (Front 1, S2): the WebView provider rides
        // only while this open's one round-trip is unspent —
        // a later mint in the same open runs OkHttp-only.
        val outcome = coordinator.tokenAwaited(
            context.http, chapterScope, chapterHint,
            webViewProvider = if (
                SessionCapabilityRouting.webViewMintAllowed(config) &&
                openBudget.trySpendOnMint()
            ) {
                webViewMintProvider
            } else {
                null
            },
            recentSolve = solvedRecently,
            parkUrl = tokenSpec.checkUrlFor(chapter.id) ?: chapter.id
        )
        // v1.5.5 (§3.4): one structured line per post-save
        // chapter attempt — who retried (this fetch), whether
        // the mint ran and on which road, its HTTP status and
        // a body prefix — so the three suspects (no retry /
        // no mint / mint refused) separate at a glance.
        if (solvedRecently) {
            val mintDiag = coordinator.lastMintDiagnostic()
            DiagnosticLog.record(
                "fenrir-unlock",
                "[FenrirUnlock] surface=chapter-fetch " +
                    "retried=true mintRoad=${mintDiag?.road ?: "none"} " +
                    "mintStatus=${mintDiag?.status ?: "none"} " +
                    "mintBody=${mintDiag?.bodyPrefix ?: ""}",
                config.id
            )
        }
        when (outcome) {
            is ReadTokenCoordinator.MintOutcome.Ready -> {
                response = fetchAjax(
                    chapter, ajax, endpoint, tokenSpec, outcome.token
                )
                if (response.status in 200..299) {
                    coordinator.noteIssuedAwaited(response.headers, chapterScope)
                }
                val retryRoot = runCatching {
                    ajaxJson.parseToJsonElement(response.body)
                }.getOrNull() as? JsonObject
                val retryFormat = (retryRoot?.get(FORMAT_FIELD)
                    as? JsonPrimitive)?.contentOrNull
                if (retryFormat.equals(FORMAT_ENCRYPTED, ignoreCase = true)) {
                    throw SourceException(ENCRYPTED_CHAPTER_MESSAGE)
                }
                // v1.5.5 (§3.5): the retry's recognised
                // unsupported form is honest-terminal too —
                // not "stayed locked" (a further mint would
                // not change the delivery form).
                if (retryFormat != null &&
                    retryFormat.lowercase() in UNSUPPORTED_FORMATS
                ) {
                    throw SourceException(UNSUPPORTED_CHAPTER_MESSAGE)
                }
                // v1.5.0 (A7i): the same withholding rule on
                // the retry — a fresh token answered with a
                // non-readable format marker is still locked,
                // not prose.
                val retryWithholds =
                    response.status in 200..299 && retryFormat != null &&
                    !retryFormat.equals(FORMAT_HTML, ignoreCase = true) &&
                    !retryFormat.equals(FORMAT_ENCRYPTED, ignoreCase = true)
                val stillLocked = (ajax.jsonLockField?.let { field ->
                    (retryRoot?.get(field) as? JsonPrimitive)
                        ?.booleanOrNull == true
                } ?: false) ||
                    retryFormat.equals(FORMAT_LOCKED, ignoreCase = true) ||
                    response.status == 401 ||
                    retryWithholds
                if (stillLocked) {
                    // Only THIS scope's generation may be
                    // invalidated by this failure — a newer
                    // token minted meanwhile, and every other
                    // chapter's token, is untouched.
                    coordinator.invalidateAwaited(chapterScope, outcome.generation)
                    throw SourceException(STAYED_LOCKED_MESSAGE)
                }
                if (response.status !in 200..299) {
                    throw SourceException(
                        "the site answered HTTP ${response.status}"
                    )
                }
                return processWithTokenRecovery(
                    chapter, ajax, response, coordinator, tokenSpec,
                    endpoint, chapterScope, recovered = true,
                    openBudget = openBudget
                )
            }
            ReadTokenCoordinator.MintOutcome.ChallengeRequired ->
                throw SourceException(
                    "${FetchClassification.MINT_CHALLENGE_MARKER}: " +
                        "the site wants its human check finished " +
                        "before the reading pass is issued"
                )
            ReadTokenCoordinator.MintOutcome.SessionDead ->
                throw SourceException(
                    "${FetchClassification.SESSION_DEAD_MARKER}: " +
                        "sign in again to keep reading"
                )
            is ReadTokenCoordinator.MintOutcome.RateLimited ->
                throw SourceException(
                    "the site is ${FetchClassification.AVAILABILITY_MARKER} " +
                        "(HTTP 429) — it asked for a pause before " +
                        "issuing more reading passes"
                )
            is ReadTokenCoordinator.MintOutcome.Unavailable ->
                throw SourceException(AJAX_TEXT_EMPTY_MESSAGE)
        }
    }

    /**
     * v1.5.0 (steer A3): the scrambled-text recovery around
     * [processAjaxResponse] for token-gated sources. A 200
     * answer in the readable format can still carry the
     * site's protected payload (the token was stale in a way
     * the format marker didn't say — the FenrirRealm field
     * shape). The prose gate's refusal is therefore not the
     * end: the held token is EVICTED, ONE silent fresh mint
     * runs, the read retries once — and only a second refusal
     * surfaces (the resolver's own gate then refuses honestly
     * downstream of any other road). Sources without an
     * operation-token contract take exactly the old path.
     */
    private suspend fun processWithTokenRecovery(
        chapter: SourceChapter,
        ajax: ChapterTextAjax,
        response: app.xreader.extensionapi.HostResponse,
        coordinator: ReadTokenCoordinator?,
        tokenSpec: OperationTokenSpec?,
        endpoint: String,
        chapterScope: String,
        recovered: Boolean,
        openBudget: MintOpenBudget
    ): SourceChapterContent {
        val content = processAjaxResponse(chapter, ajax, response)
        if (coordinator == null || tokenSpec == null) return content
        val plain = Jsoup.parseBodyFragment(content.html, chapter.id)
            .text()
        val refusal = ChapterServeGate.refusalFor(plain)
            ?: return content
        if (recovered) {
            // v1.5.8 (C1 / F7 F1): the token retry STILL
            // returned the protected payload — the token is
            // necessary-but-not-sufficient on the plain
            // (OkHttp) context. Escalate ONCE to an in-context
            // chapter fetch (parked on the chapter's reader
            // page, the Bearer attached in-context — the
            // transport switch the endpoint walks already
            // have) before the refusal surfaces. Pre-solve and
            // non-token sources never reach this branch: it
            // sits behind the token recovery's second refusal,
            // and sources without a rendered session keep the
            // refusal exactly as before.
            inContextChapterContent(
                chapter, ajax, endpoint, coordinator, tokenSpec,
                chapterScope, openBudget
            )?.let { return it }
            throw SourceException(refusal)
        }
        coordinator.currentTokenAwaited(chapterScope)?.let { held ->
            coordinator.invalidateAwaited(chapterScope, held.generation)
        }
        val chapterHint = chapter.id.substringAfterLast('/')
            .takeIf { it.isNotBlank() }
        return when (
            // v1.5.12 (Front 1, S2): this recovery mint spends
            // the open's one WebView round-trip only when the
            // locked road above did not already spend it.
            val outcome = coordinator.tokenAwaited(
                context.http, chapterScope, chapterHint,
                webViewProvider = if (
                    SessionCapabilityRouting.webViewMintAllowed(config) &&
                    openBudget.trySpendOnMint()
                ) {
                    webViewMintProvider
                } else {
                    null
                },
                recentSolve = recentSolveNow(),
                parkUrl = tokenSpec.checkUrlFor(chapter.id) ?: chapter.id
            )
        ) {
            is ReadTokenCoordinator.MintOutcome.Ready -> {
                val retry = fetchAjax(
                    chapter, ajax, endpoint, tokenSpec, outcome.token
                )
                if (retry.status in 200..299) {
                    coordinator.noteIssuedAwaited(retry.headers, chapterScope)
                }
                if (retry.status !in 200..299) {
                    throw SourceException(
                        "the site answered HTTP ${retry.status}"
                    )
                }
                val retryRoot = runCatching {
                    ajaxJson.parseToJsonElement(retry.body)
                }.getOrNull() as? JsonObject
                val retryFormat = (retryRoot?.get(FORMAT_FIELD)
                    as? JsonPrimitive)?.contentOrNull
                if (retryFormat.equals(FORMAT_ENCRYPTED, ignoreCase = true)) {
                    throw SourceException(ENCRYPTED_CHAPTER_MESSAGE)
                }
                processWithTokenRecovery(
                    chapter, ajax, retry, coordinator, tokenSpec,
                    endpoint, chapterScope, recovered = true,
                    openBudget = openBudget
                )
            }
            ReadTokenCoordinator.MintOutcome.ChallengeRequired ->
                throw SourceException(
                    "${FetchClassification.MINT_CHALLENGE_MARKER}: " +
                        "the site wants its human check finished " +
                        "before the reading pass is issued"
                )
            ReadTokenCoordinator.MintOutcome.SessionDead ->
                throw SourceException(
                    "${FetchClassification.SESSION_DEAD_MARKER}: " +
                        "sign in again to keep reading"
                )
            is ReadTokenCoordinator.MintOutcome.RateLimited ->
                throw SourceException(
                    "the site is ${FetchClassification.AVAILABILITY_MARKER} " +
                        "(HTTP 429) — it asked for a pause before " +
                        "issuing more reading passes"
                )
            is ReadTokenCoordinator.MintOutcome.Unavailable ->
                throw SourceException(refusal)
        }
    }

    /**
     * v1.5.8 (C1 / F7 F1): the in-context chapter fetch — the
     * transport switch [fetchEndpointResponse] already gives
     * the endpoint walks, applied to the operation-token
     * CHAPTER fetch. The request runs as a fetch() inside the
     * rendered session parked on the chapter's own reader
     * page (the token spec's check page), with the AJAX
     * spec's headers, the chapter-page Referer, and the held
     * Bearer token attached in-context (origin-exact, the
     * [fetchAjax] rule). The answer is judged by the SAME
     * laws as a plain-road answer: non-2xx, a locked /
     * encrypted / unsupported format, an empty payload or a
     * still-protected payload all return null here, and the
     * caller's refusal then surfaces unchanged — the prose
     * guard is never weakened by this road. Null also when
     * the source has no rendered session (the road cannot
     * run), exactly as the endpoint walks degrade.
     */
    private suspend fun inContextChapterContent(
        chapter: SourceChapter,
        ajax: ChapterTextAjax,
        endpoint: String,
        coordinator: ReadTokenCoordinator,
        tokenSpec: OperationTokenSpec,
        chapterScope: String,
        openBudget: MintOpenBudget
    ): SourceChapterContent? {
        // v1.5.12 gate fix (Group B): this fetch is a JS
        // fetch() inside the parked page, NOT a full-render
        // round-trip — it runs whenever this open has not
        // already spent its one in-context fetch, INCLUDING
        // after a WebView mint earlier in this open (the
        // v1.5.8 recovery road this escalation exists for).
        // Only a second in-context fetch in the same open is
        // refused here; the caller's refusal then surfaces
        // unchanged, exactly as when the source has no
        // rendered session.
        if (!openBudget.trySpendOnInContextFetch()) return null
        val access = sessionAccess ?: return null
        val resolved = resolveUrl(endpoint)
        val headers = LinkedHashMap(ajax.headers)
        if (headers.keys.none {
                it.equals("Referer", ignoreCase = true)
            } &&
            (chapter.id.startsWith("http://") ||
                chapter.id.startsWith("https://"))
        ) {
            headers["Referer"] = chapter.id
        }
        val token = coordinator.currentTokenAwaited(chapterScope)?.value
        if (token != null) {
            val host = CookieParsing.hostOf(resolved)
            if (host != null && tokenSpec.appliesTo(host)) {
                headers[tokenSpec.headerName] = tokenSpec.prefix + token
            }
        }
        val parkUrl = tokenSpec.checkUrlFor(chapter.id) ?: chapter.id
        val response = fetchInContextSuspend(
            access, resolved, parkUrl,
            isPost = ajax.method.equals("POST", ignoreCase = true),
            requestBody = ajax.bodyFor(chapter.id),
            headers = headers
        ) ?: return null
        if (response.status !in 200..299) return null
        val root = runCatching {
            ajaxJson.parseToJsonElement(response.body)
        }.getOrNull() as? JsonObject
        val format = (root?.get(FORMAT_FIELD) as? JsonPrimitive)
            ?.contentOrNull
        if (format.equals(FORMAT_ENCRYPTED, ignoreCase = true) ||
            format.equals(FORMAT_LOCKED, ignoreCase = true) ||
            (format != null && format.lowercase() in UNSUPPORTED_FORMATS)
        ) {
            return null
        }
        val content = runCatching {
            processAjaxResponse(chapter, ajax, response)
        }.getOrNull() ?: return null
        val plain = Jsoup.parseBodyFragment(content.html, chapter.id)
            .text()
        if (ChapterServeGate.refusalFor(plain) != null) return null
        DiagnosticLog.record(
            "fenrir-unlock",
            "[FenrirUnlock] surface=chapter-fetch transport=in-context " +
                "escalated=true served=true",
            config.id
        )
        return content
    }

    /** One AJAX text fetch: the declared method/headers plus
     * the operation token when one is held AND the endpoint's
     * host is one the token's contract declares (origin-exact
     * — a token never rides to an undeclared host). */
    private fun fetchAjax(
        chapter: SourceChapter,
        ajax: ChapterTextAjax,
        endpoint: String,
        tokenSpec: OperationTokenSpec?,
        tokenValue: String?
    ): app.xreader.extensionapi.HostResponse {
        val resolved = resolveUrl(endpoint)
        val headers = LinkedHashMap(ajax.headers)
        // v1.5.0 (A1 audit, mechanism): the same Referer rule
        // as the pagination road — the chapter's own page is
        // where the site's reader fires this call from.
        if (headers.keys.none {
                it.equals("Referer", ignoreCase = true)
            } &&
            (chapter.id.startsWith("http://") ||
                chapter.id.startsWith("https://"))
        ) {
            headers["Referer"] = chapter.id
        }
        if (tokenSpec != null && tokenValue != null) {
            val host = CookieParsing.hostOf(resolved)
            if (host != null && tokenSpec.appliesTo(host)) {
                headers[tokenSpec.headerName] = tokenSpec.prefix + tokenValue
            }
        }
        // v1.3.0 (E1): reader APIs that take the chapter
        // address in a POST body (WTR-LAB) ride the same seam —
        // headers, session, whitelist, rate limit unchanged.
        val raw = if (ajax.method.equals("POST", ignoreCase = true)) {
            context.http.post(
                resolved, ajax.bodyFor(chapter.id) ?: "", headers = headers
            )
        } else {
            context.http.get(resolved, headers)
        }
        // v1.5.35 (Item 5): the q-data pre-step on the text
        // road too — a Qwik City chapter payload arrives as
        // the plain envelope (its `content` hoisted), so the
        // declared content path reads it unchanged. Every
        // other body passes through byte-identical.
        val transformed = QDataResolve.transformBody(raw.body)
        return if (transformed == raw.body) {
            raw
        } else {
            raw.copy(body = transformed)
        }
    }

    /** The payload half of the AJAX read (v1.3.4: split from
     * the fetch so the credential road can re-enter it after
     * a mint + retry). Behaviour unchanged from the original
     * ajaxChapterContent body. */
    private fun processAjaxResponse(
        chapter: SourceChapter,
        ajax: ChapterTextAjax,
        response: app.xreader.extensionapi.HostResponse
    ): SourceChapterContent {
        val spec = config.chapter
        if (response.status !in 200..299) {
            throw SourceException(ajaxRefusalDetail(response))
        }
        val rootElement = runCatching {
            ajaxJson.parseToJsonElement(response.body)
        }.getOrNull()
        val root = rootElement as? JsonObject
        // v1.3.0 (E1): an endpoint that MARKS the chapter
        // locked in its own JSON (chikari: "locked": true)
        // says so in as many words — the typed locked failure,
        // never an empty chapter.
        val lockField = ajax.jsonLockField
        if (lockField != null &&
            (root?.get(lockField) as? JsonPrimitive)?.booleanOrNull == true
        ) {
            throw SourceException(AJAX_TEXT_EMPTY_MESSAGE)
        }
        // v1.3.0: the content value may sit at a dot path
        // (noveli's chapter.paragraphs) and may be an ARRAY —
        // of strings, or of paragraph objects whose text field
        // carries the prose, with anti-scraping watermark items
        // (recognisable by their ids) skipped.
        val contentNode = if (rootElement == null) {
            null
        } else if (ajax.jsonContentPath != null) {
            EmbeddedJson.resolve(rootElement, ajax.jsonContentPath!!)
        } else {
            root?.get(ajax.jsonContentField)
        }
        val skipId = ajax.jsonSkipIdPattern?.takeIf { it.isNotBlank() }
            ?.let { runCatching { Regex(it) }.getOrNull() }
        val rawPayload = when (contentNode) {
            is JsonPrimitive -> contentNode.content
                .takeIf { it.isNotBlank() }
            is kotlinx.serialization.json.JsonArray ->
                contentNode.mapNotNull { item ->
                    when (item) {
                        is JsonPrimitive -> item.contentOrNull
                        is JsonObject -> {
                            val itemId = (item["id"] as? JsonPrimitive)
                                ?.contentOrNull
                            if (skipId != null && itemId != null &&
                                skipId.containsMatchIn(itemId)
                            ) {
                                null
                            } else {
                                (item[ajax.jsonItemTextField]
                                    as? JsonPrimitive)?.contentOrNull
                            }
                        }
                        else -> null
                    }
                }.filter { it.isNotBlank() }
                    .joinToString("\n")
                    .takeIf { it.isNotBlank() }
            else -> null
        } ?: throw SourceException(AJAX_TEXT_EMPTY_MESSAGE)
        // v1.3.0 (E1): a plain-text field (chikari's `body`:
        // newline-separated prose, a small set of inline tags)
        // becomes paragraph HTML — each non-empty line a <p> —
        // instead of being fed to the content selector as if
        // it were markup.
        val payload = if (ajax.plainTextField) {
            rawPayload.replace(Regex("<[^>]+>"), "")
                .lines().map { it.trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n") { line ->
                    val escaped = line
                        .replace("&", "&amp;")
                        .replace("<", "&lt;")
                        .replace(">", "&gt;")
                    "<p>$escaped</p>"
                }
                .ifBlank { throw SourceException(AJAX_TEXT_EMPTY_MESSAGE) }
        } else {
            rawPayload
        }
        val fragment = Jsoup.parseBodyFragment(payload, chapter.id)
        val title = spec.title?.let { readDocSpec(fragment, it) }?.ifBlank { null }
        val element = firstChainedMatch(fragment, spec.content)?.first
            ?: fragment.body()
        val clone = element.clone()
        // v1.5.37 (combined build): the pre-removal clone, kept
        // for the decoy-strip guard — if a spec's removals ever
        // blank a fragment that HAD text, the un-stripped clone
        // is served instead: the stripper must never be able to
        // manufacture an empty/locked chapter out of a readable
        // one (FENRIR-TEXT-GIBBERISH-FORENSICS §5, the named
        // guard on Fenrir's new remove list). Sources with no
        // removes keep today's exact path (unStripped = null).
        val unStripped = if (spec.remove.isNotEmpty()) {
            element.clone()
        } else {
            null
        }
        for (removeSel in spec.remove) {
            for (candidate in SelectorChains.split(removeSel)) {
                runCatching { clone.select(candidate).remove() }
            }
        }
        val served = if (clone.text().isBlank() && unStripped != null &&
            unStripped.text().isNotBlank()
        ) {
            unStripped
        } else {
            clone
        }
        if (served.text().isBlank()) {
            // v1.5.8 (B2, D2-fix round): a blank-text payload
            // is not automatically a locked chapter — on a
            // both-kinds site it can be an IMAGE chapter
            // served by the AJAX road (the Fenrir manhwa
            // shape: an <img> strip with no prose at all).
            // The DOM prose road answers that shape with
            // imageChapterFrom's exact rule before its own
            // failure; the AJAX road threw here first, so
            // B2's fetcher-seam evidence pass never saw the
            // HTML and the chapter died as "paid or locked".
            // Run the same rule on the payload fragment: a
            // real page-image set serves the chapter as an
            // image chapter (the pages record is stashed for
            // the fetcher exactly as the DOM road stashes
            // it); anything less keeps the typed empty-text
            // failure standing, unchanged.
            imageChapterFrom(fragment, chapter, chapter.id, title)
                ?.let { return it }
            throw SourceException(AJAX_TEXT_EMPTY_MESSAGE)
        }
        val html = served.html()
        val doc = Jsoup.parseBodyFragment(html, chapter.id)
        cacheChapter(chapter.id, doc)
        return SourceChapterContent(html = html, title = title)
    }

    /**
     * Code 133 (2026-12-01): the DENSEST-BLOCK read — find
     * the element that holds the page's prose when no
     * declared selector names it. Every div/article/section/
     * main is scored by the total length of its descendant
     * paragraphs; a candidate needs at least 3 paragraphs
     * and 600 paragraph characters, at least half of its
     * own text inside paragraphs, and no nav/header/footer/
     * aside/form/comment ancestry. Among the candidates
     * reaching 90% of the best score, the TIGHTEST (least
     * total text) wins, so sidebars and comment blocks
     * riding along in a wrapper don't come with the
     * chapter. Returns null when nothing on the page looks
     * like a prose block — the caller's own verdict stands.
     */
    private fun densestProseBlock(doc: Document): Element? {
        var bestScore = 0
        val passing = mutableListOf<Pair<Element, Int>>()
        for (el in doc.select("div, article, section, main")) {
            if (el.parents().any {
                    it.tagName() in setOf(
                        "nav", "header", "footer", "aside", "form"
                    ) || it.id().contains("comment", ignoreCase = true) ||
                        it.className()
                            .contains("comment", ignoreCase = true)
                }
            ) {
                continue
            }
            val paragraphs = el.select("p")
            if (paragraphs.size < 3) continue
            val pChars = paragraphs.sumOf { it.text().length }
            if (pChars < 600) continue
            val totalChars = el.text().length
            if (totalChars == 0 || pChars * 2 < totalChars) continue
            passing += el to pChars
            if (pChars > bestScore) bestScore = pChars
        }
        if (passing.isEmpty()) return null
        val floor = bestScore * 9 / 10
        return passing
            .filter { it.second >= floor }
            .minByOrNull { it.first.text().length }
            ?.first
    }

    /**
     * v1.5.3 (item 5b): the chapter fragment a content spec
     * names as an EMBEDDED-JSON dot path — each candidate of
     * the (possibly chained) content spec is tried as a dot
     * path over the page's embedded roots, and the first that
     * resolves to text wins: a string primitive is the
     * fragment; an array contributes its string items, one
     * per line. The spec's remove rules apply to the result
     * exactly as they do to a DOM-sourced fragment. Null when
     * no candidate resolves to text (the caller's ordinary
     * failure then stands).
     */
    /** Patch 2: a boolean dot path in the page's embedded
     * payload (a chapter's premium/unlocked state), false
     * when the path resolves nowhere — an absent lock state
     * never locks a readable chapter. */
    private fun embeddedBoolean(doc: Document, path: String): Boolean {
        for (root in EmbeddedJson.rootsForRead(doc)) {
            val value = (EmbeddedJson.resolve(root, path)
                as? JsonPrimitive)?.booleanOrNull
            if (value != null) return value
        }
        return false
    }

    private fun embeddedContentHtml(
        doc: Document,
        contentSpec: String,
        pageUrl: String
    ): String? {
        val roots = EmbeddedJson.rootsForRead(doc)
        if (roots.isEmpty()) return null
        for (candidate in SelectorChains.split(contentSpec)) {
            val path = SelectorSpec.parse(candidate).css
                .takeIf { it.isNotBlank() } ?: continue
            for (root in roots) {
                val node = EmbeddedJson.resolve(root, path)
                    ?: continue
                val text = when (node) {
                    is JsonPrimitive -> node
                        .takeIf { it.isString }?.contentOrNull
                    is kotlinx.serialization.json.JsonArray ->
                        node.mapNotNull { item ->
                            (item as? JsonPrimitive)
                                ?.takeIf { it.isString }
                                ?.contentOrNull
                        }.filter { it.isNotBlank() }
                            .joinToString("\n")
                            .takeIf { it.isNotBlank() }
                    else -> null
                }?.takeIf { it.isNotBlank() } ?: continue
                val fragment = Jsoup.parseBodyFragment(text, pageUrl)
                for (removeSel in config.chapter.remove) {
                    for (sel in SelectorChains.split(removeSel)) {
                        runCatching { fragment.select(sel).remove() }
                    }
                }
                return fragment.body().html()
            }
        }
        // Payload-text fallback (fix batch, 2026-12-01):
        // when no declared dot path resolved, a string
        // root that parses to real paragraphs is a flight
        // TEXT chunk (EmbeddedJson's T rows — TheNovel's
        // reader pages carry the chapter body only there).
        // The chunk with the most paragraphs (at least 3)
        // is the body; shorter strings on the page
        // (titles, blurbs) never qualify. The spec's
        // remove rules apply exactly as on the dot-path
        // road above.
        var bestFragment: Document? = null
        var bestParagraphs = 2
        for (root in roots) {
            val text = (root as? JsonPrimitive)
                ?.takeIf { it.isString }?.contentOrNull
                ?: continue
            // A chapter body is an HTML fragment: it begins
            // with a tag. A prose string that merely
            // CONTAINS markup (a synopsis blob in a JSON
            // payload) never qualifies — this fallback is
            // for payload-carried chapter text, nothing
            // else.
            if (!text.trimStart().startsWith("<")) continue
            if (!text.contains("<p")) continue
            val fragment = Jsoup.parseBodyFragment(text, pageUrl)
            val paragraphs = fragment.select("p").size
            if (paragraphs > bestParagraphs) {
                bestParagraphs = paragraphs
                bestFragment = fragment
            }
        }
        val chosen = bestFragment ?: return null
        for (removeSel in config.chapter.remove) {
            for (sel in SelectorChains.split(removeSel)) {
                runCatching { chosen.select(sel).remove() }
            }
        }
        return chosen.body().html()
    }

    // ── v1.5.3 (item 15): the gallery illustration harvest ──

    /** The chapter-list roads' exit: when the config carries
     * an illustrations spec, resolving a book's chapter list
     * also harvests its gallery ONCE (the result rides
     * [galleryLeads] into [chapterContent]). A gallery that
     * fails, or yields nothing, never breaks the book — the
     * chapters return exactly as they were. */
    private fun withGalleryLeads(
        chapters: List<SourceChapter>,
        pageUrl: String
    ): List<SourceChapter> {
        if (config.illustrations != null && chapters.isNotEmpty()) {
            try {
                harvestGalleryLeads(pageUrl, chapters)
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                // A broken gallery page costs the illustrations,
                // never the chapter list.
            }
        }
        return chapters
    }

    /** Fetch the book's gallery page and map its images onto
     * the chapters they open. Runs at most once per book per
     * source instance, however the harvest turns out. */
    private fun harvestGalleryLeads(
        bookUrl: String,
        chapters: List<SourceChapter>
    ) {
        val spec = config.illustrations ?: return
        if (!galleryHarvested.add(bookUrl)) return
        val galleryUrl = absolute(
            spec.urlTemplate.replace("{bookUrl}", bookUrl), bookUrl
        )
        val doc = runCatching { fetchDoc(galleryUrl) }.getOrElse { error ->
            if (error is kotlinx.coroutines.CancellationException) {
                throw error
            }
            return
        }
        for ((chapterId, urls) in
            galleryLeadsFor(doc, spec, chapters, galleryUrl)
        ) {
            galleryLeads[chapterId] = urls
        }
    }

    /**
     * Map a fetched gallery page's images to chapters. With a
     * [IllustrationsSpec.groupSelector], each group element
     * names its volume (its text carries "Volume N") and its
     * images lead the first chapter in list order whose name
     * carries the same volume. When grouping can't be parsed
     * reliably — a group without a volume, a volume with no
     * chapter — the §5.2 fallback applies: ALL the gallery's
     * images lead the book's first chapter. The same fallback
     * serves the ungrouped shape (no groupSelector declared).
     */
    private fun galleryLeadsFor(
        doc: Document,
        spec: IllustrationsSpec,
        chapters: List<SourceChapter>,
        galleryUrl: String
    ): Map<String, List<String>> {
        val groupSel = spec.groupSelector?.takeIf { it.isNotBlank() }
        if (groupSel != null) {
            val groups = selectAllChained(doc, groupSel)?.first
            if (!groups.isNullOrEmpty()) {
                val byVolume = LinkedHashMap<Int, MutableList<String>>()
                var grouped = true
                for (group in groups) {
                    val volume = volumeNumberOf(group.text())
                    if (volume == null) {
                        grouped = false
                        break
                    }
                    val images = galleryImageUrls(group, spec, galleryUrl)
                    if (images.isNotEmpty()) {
                        byVolume.getOrPut(volume) { mutableListOf() }
                            .addAll(images)
                    }
                }
                if (grouped && byVolume.isNotEmpty()) {
                    val leads = mutableMapOf<String, List<String>>()
                    var allMapped = true
                    for ((volume, images) in byVolume) {
                        val opening = chapters.firstOrNull {
                            volumeNumberOf(it.name) == volume
                        }
                        if (opening == null) {
                            allMapped = false
                            break
                        }
                        leads[opening.id] = images
                    }
                    if (allMapped) return leads
                }
            }
        }
        val all = galleryImageUrls(doc, spec, galleryUrl)
        if (all.isEmpty()) return emptyMap()
        return mapOf(chapters.first().id to all)
    }

    /** The image URLs under [container] the illustrations
     * spec names — the selector@attr form, read through the
     * same lazy ladder as every engine image read (a spec
     * with no @attr reads the element's src through that
     * ladder). Absolutised against the gallery page, web
     * URLs only, duplicates collapsed, page order kept. */
    private fun galleryImageUrls(
        container: Element,
        spec: IllustrationsSpec,
        galleryUrl: String
    ): List<String> {
        val (elements, parsed) = selectAllChained(
            container, spec.imageSelector
        ) ?: return emptyList()
        return elements.mapNotNull { el ->
            val raw = if (parsed.attr != null) {
                readFrom(el, parsed)
            } else {
                readAttr(el, "src")
            }?.trim()?.ifEmpty { null } ?: return@mapNotNull null
            absolute(raw, galleryUrl)
        }.filter {
            it.startsWith("http://") || it.startsWith("https://")
        }.distinct()
    }

    /** All elements the first matching candidate of a
     * (possibly chained) selector matches under [container],
     * with the candidate that matched — [selectChained]'s
     * all-matches twin, for reads that need every element
     * (gallery images) rather than one row per container. */
    private fun selectAllChained(
        container: Element,
        rawSpec: String
    ): Pair<List<Element>, SelectorSpec>? {
        for (candidate in SelectorChains.split(rawSpec)) {
            val spec = SelectorSpec.parse(candidate)
            if (spec.css.isBlank()) continue
            val found = runCatching { container.select(spec.css) }
                .getOrNull()
            if (!found.isNullOrEmpty()) return found.toList() to spec
        }
        return null
    }

    /** The volume a gallery group heading or a chapter name
     * declares ("Volume 3", "Vol. 2"), or null when it names
     * none — the only volume signal the gallery mapping
     * trusts (§5.2: no invented heuristics). */
    private fun volumeNumberOf(text: String): Int? =
        VOLUME_LABEL.find(text)?.groupValues?.get(1)?.toIntOrNull()

    // ── helpers ─────────────────────────────────────────────────────

    /** v1.1.0: the Book-Shape Rule gate shared by listings
     * and related() — no declared pattern, no filter. */
    private fun linkShapeAllows(spec: ListSpec, absoluteLink: String): Boolean {
        val pattern = spec.linkPattern?.takeIf { it.isNotBlank() } ?: return true
        return BookShape.matchesPattern(absoluteLink, pattern)
    }

    private fun bookPageUrl(book: SourceBook): String =
        if (book.id.startsWith("http://") || book.id.startsWith("https://")) {
            healedStoredBookUrl(book.id)
        } else {
            resolveUrl(book.id)
        }

    /** v1.5.9 (Finding 2 §5.1): the permissions the stored-URL
     * heal judges against — the row's REAL permissions object
     * when the rendered-session seam carries one (the seam
     * ExtensionService builds for installed sources), else the
     * permissions derived from this config itself
     * ([derivedPermissions]). A real object with no allowed
     * domains at all (a corrupt/blank row) falls back to the
     * derivation too: the config is the source's own
     * declaration of where its books live. */
    private fun healPermissions(): ExtensionPermissions =
        sessionAccess?.permissions
            ?.takeIf { it.allowedDomains().isNotEmpty() }
            ?: derivedPermissions(config)

    /** v1.5.9 (Finding 2 §5.1): heal a STORED book URL at the
     * walk's door. The definition and the allowed-hosts guard
     * are both correct; a book record's address can predate
     * the definition's host (a DOM-anchor-era catalogue read,
     * a re-pointed link row), and no road ever corrected it —
     * the render guard then refused the walk's first fetch
     * for a host the definition never chose. The host part of
     * a stored address is the source's own to correct (the
     * MirrorHosts principle): when the stored host is outside
     * this source's allowed hosts — the
     * [ExtensionPermissions.allows] rule, equals-or-subdomain
     * after normaliseHost — the URL is re-hosted onto the
     * config's baseUrl (scheme + authority from baseUrl; path,
     * query and fragment — the book's identity — preserved).
     * An allowed host (the base host, or any subdomain of an
     * allowed domain) is returned BYTE-IDENTICAL. A URL whose
     * host cannot be read, or whose re-host cannot be built,
     * is returned untouched — today's honest errors then stand
     * exactly as they did. No foreign host is ever added to
     * any definition and [ExtensionPermissions.allows] is
     * never loosened: this corrects the address TO the allowed
     * set, never widens the set. */
    internal fun healedStoredBookUrl(stored: String): String {
        val host = CookieParsing.hostOf(stored)
            ?.takeIf { it.isNotEmpty() } ?: return stored
        if (healPermissions().allows(host)) return stored
        val storedUri = runCatching { URI(stored) }.getOrNull()
            ?: return stored
        val baseUri = runCatching { URI(config.baseUrl) }.getOrNull()
            ?: return stored
        val scheme = baseUri.scheme?.takeIf { it.isNotBlank() }
            ?: return stored
        val authority = baseUri.authority?.takeIf { it.isNotBlank() }
            ?: return stored
        return runCatching {
            URI(
                scheme, authority,
                storedUri.path, storedUri.query, storedUri.fragment
            ).toString()
        }.getOrDefault(stored)
    }

    /** The id a details read reports for [book] after a walk
     * of [walkedUrl]: the healed address when the walk healed
     * the stored one (so the SourceBook the sync path receives
     * carries the corrected remote id), the stored id
     * untouched in every other case — a relative id that
     * merely RESOLVED against the base URL keeps its stored
     * form, exactly as before. */
    private fun healedBookId(book: SourceBook, walkedUrl: String): String =
        if ((book.id.startsWith("http://") ||
                book.id.startsWith("https://")) && walkedUrl != book.id
        ) {
            walkedUrl
        } else {
            book.id
        }

    private fun fetchDoc(url: String): Document {
        val response = context.http.get(url)
        if (response.status !in 200..299) {
            // 1.9.14: fetchDoc used to destroy the evidence —
            // a 403 wall body became a bare status and the
            // classifier guessed. Structural challenge proof
            // rides in the detail; every other status stays
            // a plain status (never a human-check claim).
            if (SiteCheck.isChallengePage(response.body)) {
                throw SourceException(
                    SiteCheck.challengeDetail() +
                        " (HTTP ${response.status})"
                )
            }
            throw SourceException("the site answered HTTP ${response.status}")
        }
        // 1.9.14: a 2xx structural wall is also proof, not
        // an empty page to guess from.
        if (SiteCheck.isChallengePage(response.body)) {
            throw SourceException(SiteCheck.challengeDetail())
        }
        // v1.5.35 (Item 5): the q-data pre-step — a Qwik City
        // payload is rewritten as the plain record envelope
        // (QDataResolve) before any read sees it; every other
        // body passes through byte-identical (shape-guarded).
        val body = QDataResolve.transformBody(response.body)
        val finalUrl = response.finalUrl.ifBlank { url }
        // v1.5.2 (FIX-16): a bare-JSON answer must reach
        // EmbeddedJson as TEXT. Jsoup's HTML parser eats
        // markup-shaped bytes inside JSON strings (a
        // synopsis carrying <p> tags loses ~1.7 KB of the
        // payload and the result no longer parses as JSON —
        // ScrollersPub's catalogue read as ZERO rows while
        // markup-free payloads like FenrirRealm's survived).
        // Present the body the way a browser presents a JSON
        // response: one <pre> text node, which
        // EmbeddedJson.bodyJson already prefers. DOM reads
        // on such a page find nothing — correct: a pure-JSON
        // page was never DOM data.
        val trimmed = body.removePrefix("\uFEFF").trimStart()
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            val doc = Jsoup.parse("", finalUrl)
            doc.body().appendElement("pre").appendText(body)
            return doc
        }
        return Jsoup.parse(body, finalUrl)
    }

    private fun resolveUrl(raw: String): String =
        if (raw.startsWith("http://") || raw.startsWith("https://")) raw
        else baseUrl.trimEnd('/') + "/" + raw.trimStart('/')

    private fun absolute(raw: String, pageUrl: String): String =
        runCatching { URI(pageUrl).resolve(raw).toString() }.getOrDefault(raw)

    /**
     * v1.0.4 (D14): every selector read goes through the fallback
     * chain — candidates are tried in order and the first that
     * produces a non-blank value wins. A one-candidate chain (every
     * config written before chains existed) returns exactly what the
     * old single-selector read returned, blank included.
     */
    private fun readDocSpec(doc: Document, rawSpec: String): String? {
        var firstValue: String? = null
        var seen = false
        for (candidate in SelectorChains.split(rawSpec)) {
            val spec = SelectorSpec.parse(candidate)
            val el = if (spec.css.isBlank()) {
                doc
            } else {
                doc.selectFirst(spec.css) ?: continue
            }
            val value = readFrom(textTarget(doc, spec, el), spec)
            if (!seen) {
                firstValue = value
                seen = true
            }
            if (!value.isNullOrBlank()) return value
        }
        return firstValue
    }

    private fun readSpec(element: Element, rawSpec: String): String? {
        var firstValue: String? = null
        var seen = false
        for (candidate in SelectorChains.split(rawSpec)) {
            val spec = SelectorSpec.parse(candidate)
            val target = if (spec.css.isBlank()) {
                element
            } else {
                element.selectFirst(spec.css) ?: continue
            }
            val value = readFrom(textTarget(element, spec, target), spec)
            if (!seen) {
                firstValue = value
                seen = true
            }
            if (!value.isNullOrBlank()) return value
        }
        return firstValue
    }

    /** First candidate of a (possibly chained) list selector that
     * matches anything in [doc] wins; no match anywhere = empty. */
    private fun selectChained(doc: Document, rawSpec: String): List<Element> {
        for (candidate in SelectorChains.split(rawSpec)) {
            val css = SelectorSpec.parse(candidate).css
            if (css.isBlank()) continue
            val found = runCatching { doc.select(css) }.getOrNull()
            if (!found.isNullOrEmpty()) return found
        }
        return emptyList()
    }

    /** The first element any candidate of a (possibly chained)
     * selector matches, with the candidate that matched — chapter
     * content and next-page resolution need the parsed spec too. */
    private fun firstChainedMatch(
        doc: Document,
        rawSpec: String
    ): Pair<Element, SelectorSpec>? {
        for (candidate in SelectorChains.split(rawSpec)) {
            val spec = SelectorSpec.parse(candidate)
            if (spec.css.isBlank()) continue
            val el = runCatching { doc.selectFirst(spec.css) }.getOrNull()
                ?: continue
            return el to spec
        }
        return null
    }

    /**
     * v1.0.8.1: the element a TEXT read should actually read.
     * Catalogue cards whose first matching anchor is a textless
     * cover link (a common real-world shape — chikari.moe's
     * cards, and the cover-first cards behind the v1.0.8 F5
     * failure) made specs like `a@text` read the cover link's
     * empty text, so every listing item read title-less and was
     * dropped. When the first match's text is blank, rescan the
     * SAME selector within the same container for the first
     * match that carries text. Only text reads are affected:
     * attribute reads (@href/@src/…) keep the first match
     * exactly, chains and their first-value fallback are
     * untouched, and a blank-css self-read never rescans.
     */
    private fun textTarget(
        container: Element,
        spec: SelectorSpec,
        first: Element
    ): Element {
        if (spec.css.isBlank()) return first
        if (spec.attr != null && spec.attr != "text") return first
        if (first.text().isNotBlank()) return first
        return runCatching {
            container.select(spec.css).firstOrNull {
                it.text().isNotBlank()
            }
        }.getOrNull() ?: first
    }

    private fun readFrom(element: Element, spec: SelectorSpec): String? {
        if (spec.attr == null) return element.text()
        if (spec.attr == "text") return element.text()
        if (spec.attr == "html") return element.html()
        return readAttr(element, spec.attr)
    }

    private fun readAttr(element: Element, attr: String): String? {
        val value = when (attr.lowercase()) {
            "href", "src" -> element.absUrl(attr)
            else -> element.attr(attr)
        }
        val resolved = value.ifBlank { element.attr(attr).ifBlank { null } }
        val isImg = element.tagName().equals("img", ignoreCase = true)
        val requested = attr.lowercase()
        val lazyRead = requested in LAZY_IMAGE_ATTRS
        // v1.5.3 (finding #3, item 13 mechanism): a `data:` URI
        // in an img's src is a PLACEHOLDER the site's scripts
        // would have replaced (the NovelFire shape: a 1×1
        // transparent gif in src, the real cover in data-src)
        // — it counts as BLANK, so the lazy fallthrough below
        // fires exactly as it does for an empty src. Any other
        // non-blank value keeps winning, exactly as before.
        // Code 134 (item 3): the placeholder rule also covers
        // a lazy-attribute read — a `data:` value sitting in
        // the lazy attribute itself is the same placeholder,
        // never the cover.
        // 1.9.12 (Empire/LNT posters): a placeholder FILE
        // in src (blank/loading/no-image/default-cover)
        // also counts blank when a lazy/srcset alternative
        // exists — it used to win over the real cover and
        // paint black title cards.
        // 1.9.14: a placeholder file never wins — lazy
        // attrs/srcset are tried, else no cover (honest
        // title card) instead of a blank placeholder image.
        val placeholderFile = resolved != null && isImg &&
            PLACEHOLDER_IMAGE.containsMatchIn(resolved)
        val placeholder = resolved != null &&
            (requested == "src" || lazyRead) &&
            isImg &&
            (resolved.startsWith("data:", ignoreCase = true) ||
                placeholderFile)
        if (resolved != null && !placeholder) return resolved
        // v1.3.3 (V132-CHECK 2, scope S2): LAZY COVERS. Image
        // hosts in the NovelFire family ship the cover in a
        // lazy attribute (data-src and kin) with an empty or
        // placeholder src until the page's scripts run — the
        // rendered DOM the extractor reads still carries the
        // lazy form, so an img@src read came back blank and
        // the catalogue painted coverless boxes for books that
        // DO have covers. The lazy attributes carry the same
        // real URL, resolved against the page exactly like src.
        // Code 134 (item 3): the fallthrough also fires for a
        // LAZY-ATTRIBUTE read on an img (the Empire shape: a
        // spec reading img@data-src on the RENDERED DOM,
        // where the page's own lazy script may already have
        // consumed data-src into src, leaving the spec's
        // attribute blank while the real URL sits in src).
        // A lazy read tries src first (a `data:` src never
        // wins — the placeholder rule above), then the
        // remaining lazy attributes in order, then srcset.
        // An @src read keeps its exact candidate order: the
        // lazy attributes, then srcset.
        if (isImg && (requested == "src" || lazyRead)) {
            // 1.9.16 (Empire Popular posters): the
            // fallthrough candidates obey the SAME
            // placeholder rule as the requested attribute.
            // A placeholder FILE parked in src (or in a
            // lazy attribute) used to win here unchecked —
            // the chain then stopped on a blank loading
            // image and the card painted posterless while
            // the real cover sat in the next attribute.
            fun usable(raw: String?): String? = raw?.takeIf {
                !it.startsWith("data:", ignoreCase = true) &&
                    !PLACEHOLDER_IMAGE.containsMatchIn(it)
            }
            if (requested == "src") {
                for (lazy in LAZY_IMAGE_ATTRS) {
                    val raw = usable(
                        element.attr(lazy).ifBlank { null }
                    ) ?: continue
                    return element.absUrl(lazy).ifBlank { raw }
                }
            } else {
                val srcRaw = usable(
                    element.attr("src").ifBlank { null }
                )
                if (srcRaw != null) {
                    return element.absUrl("src").ifBlank { srcRaw }
                }
                for (lazy in LAZY_IMAGE_ATTRS) {
                    if (lazy == requested) continue
                    val raw = usable(
                        element.attr(lazy).ifBlank { null }
                    ) ?: continue
                    return element.absUrl(lazy).ifBlank { raw }
                }
            }
            val srcset = element.attr("srcset").ifBlank { null }
            if (srcset != null) {
                val first = usable(
                    srcset.substringBefore(',')
                        .trim().substringBefore(' ')
                        .ifBlank { null }
                )
                if (first != null) return absolute(first, element.baseUri())
            }
        }
        return null
    }

    companion object {
        /** v1.3.3 (scope S2): the lazy-image attributes a
         * cover read falls through when src itself is blank —
         * the order sites actually populate them. */
        private val LAZY_IMAGE_ATTRS = listOf(
            "data-src", "data-original", "data-lazy-src", "data-url"
        )

        /** Placeholder image filenames sites park in src
         * until lazy scripts swap the real cover in. */
        private val PLACEHOLDER_IMAGE = Regex(
            "(?i)(placeholder|blank|no[-_]?image|no[-_]?cover|" +
                "default[-_]?(cover|image|thumb)|loading|spacer|" +
                "transparent|1x1)"
        )

        /** v1.3.3 (scope S3): the labels a table of contents
         * gives its first-page link. */
        private val FIRST_PAGE_LABELS = setOf(
            "1", "first", "oldest", "«", "« first", "first page"
        )

        /** v1.5.3 (finding #2, item 6): the marker a
         * shape-miss failure carries in its detail, so the
         * catalogue layer can give it its own words (the
         * SiteCheck marker pattern). */
        /** v1.5.8 (D2 rule 1): a bare element-name selector —
         * the unscoped sweep shape (`a`, `li`, `div`) that
         * names no chapter container. */
        private val BARE_TAG_SELECTOR =
            Regex("^[a-zA-Z][a-zA-Z0-9-]*$")

        /** A bundle/jump range row's whole name. */
        val BUNDLE_RANGE_NAME = Regex(
            "^(?i)(?:c\\.?|chapter|ch\\.?)[ ]*(\\d+(?:\\.\\d+)?)" +
                "[ ]*[-–—~][ ]*(?:c\\.?|chapter|ch\\.?)?" +
                "[ ]*(\\d+(?:\\.\\d+)?)$"
        )

        /** Bundle jump row ("C.1 - C.50") — but NOT a
         * doubled real name ("Chapter 25 - Chapter 25",
         * ReadHive's own data): the range must span. */
        fun isBundleRangeName(name: String): Boolean {
            val match = BUNDLE_RANGE_NAME.matchEntire(
                name.trim()
            ) ?: return false
            val start = match.groupValues[1].toDoubleOrNull()
                ?: return false
            val end = match.groupValues[2].toDoubleOrNull()
                ?: return false
            return end > start
        }

        const val SHAPE_MISS_MARKER = "page-shape-not-understood"

        /** v1.5.9 (Finding 2 §5.1): the permissions a config
         * declares on its own — base host + [DeclarativeConfig]
         * extraDomains, normalised exactly as RepoManager's
         * bundled derivation writes them (RepoManager's
         * installOneBundledDefault insert/REPLACE derivation).
         * The heal at the walk's door derives its allowed set
         * from here whenever the row's real permissions object
         * is not reachable through the rendered-session seam;
         * a test pins the two derivations in agreement. */
        internal fun derivedPermissions(
            config: DeclarativeConfig
        ): ExtensionPermissions = ExtensionPermissions(
            domains = listOf(config.baseUrl.normaliseHost()) +
                config.extraDomains
        )

        /** The shape-miss failure detail: the marker, then
         * the plain words (kept free of every session-need
         * trigger phrase — a shape miss is not a sign-in or
         * check state). */
        fun shapeMissDetail(): String =
            "$SHAPE_MISS_MARKER: this source's page shape " +
                "isn't understood yet — its page carried data " +
                "the app couldn't read"

        /** v1.3.3 (V132-CHECK 21): one chapter walk's hard
         * wall-clock budget (see [walkBudgetMs]). */
        const val WALK_BUDGET_MS: Long = 150_000L

        /** v1.3.3 (scope S5): pages of a JSON list endpoint
         * fetched in one parallel batch — page/offset
         * endpoints are independent by construction, and 3
         * in flight is the 2 GB-tier-safe cap. */
        const val LIST_BATCH_PAGES: Int = 3

        /** v1.5.2 fix (FIX-1c): the payload-field regexes that
         * used to live here recursed once per matched character
         * in the JDK regex engine (a `*` over an alternation),
         * so a book whose synopsis ran long overflowed the
         * stack inside the details read: the BOTI test-drive
         * died with a bare StackOverflowError on exactly such
         * a book. Extraction is the linear hand-rolled scan in
         * payloadFieldValues now; the regexes are gone. */

        /** v1.5.5 (§2): per-source endpoint-walk locks (see
         * withEndpointWalkLock) — process-wide because
         * DeclarativeSource instances are rebuilt per
         * operation while the WebView they guard is not. */
        private val ENDPOINT_WALK_LOCKS =
            java.util.concurrent.ConcurrentHashMap<
                String, java.util.concurrent.locks.ReentrantLock
            >()

        /** v1.5.5 (§2): the three-tier endpoint law's
         * distinguishable markers, riding in the
         * SourceException messages so diagnostics (and the
         * catalogue's own wording) can name WHICH tier fired:
         * the declared array path stopped resolving (the
         * envelope drifted), rows arrived but none survived
         * record validation (the record shape drifted), and
         * the suspicious empty (the endpoint answered [] while
         * the book declares chapters). */
        const val ENDPOINT_SHAPE_MISS_MARKER =
            "endpoint-shape-not-understood"
        const val ENDPOINT_RECORD_SHAPE_MISS_MARKER =
            "endpoint-records-not-understood"
        const val ENDPOINT_SUSPICIOUS_EMPTY_MARKER =
            "endpoint-answered-empty-against-a-stated-total"

        /** v1.5.37 (combined build, item 4): the suspicious
         * empty whose ONLY chapter-count evidence is the
         * chapter spec's own declared floor (the hint's
         * source is "spec totalCount") — nothing on the site
         * declares chapters for the book. The book page
         * words this marker as "no chapters on the site
         * yet" and names no recovery door: there is nothing
         * to repair (BRIGHTNOVEL-EMPTY-CHAPTERS-CHECK). */
        const val ENDPOINT_NO_CHAPTERS_YET_MARKER =
            "endpoint-answered-empty-no-chapters-yet"

        /** v1.5.6 (§1.4, fact ii): the two transports an
         * endpoint page can be answered by, as the zero-row
         * log names them. */
        const val TRANSPORT_IN_CONTEXT = "in-context"
        const val TRANSPORT_PLAIN = "plain"

        /** v1.5.5 (§3.5): content_format values that name a
         * delivery form the parser does not support at all —
         * recognised so the chapter lands on the honest
         * "isn't supported yet" state instead of the mint
         * road (a mint cannot make a scrambled/image-only
         * payload readable) or a blank success. */
        private val UNSUPPORTED_FORMATS = setOf(
            "scrambled", "obfuscated", "image", "images",
            "image_only", "canvas", "pdf"
        )

        /** v1.5.5 (§3.5): the honest unsupported-chapter
         * wording (carries
         * [FetchClassification.UNSUPPORTED_MARKER]). */
        const val UNSUPPORTED_CHAPTER_MESSAGE: String =
            "${FetchClassification.UNSUPPORTED_MARKER}: " +
                "this chapter is served in a form the app " +
                "can't read yet — the site answered, but not " +
                "with readable text"

        /** v1.3.2 (item 71): a row label that repeats its own
         * chapter number as a glued prefix — "101Chapter 101
         * – …" (the site's row index concatenated onto the
         * chapter's label by a whole-row @text read). */
        private val DUPLICATE_NUMBER_PREFIX =
            Regex("^(\\d+)\\s*Chapter\\s+(\\d+)\\b")

        /** v1.2.0 (audit #4): the content/document cache cap —
         * enough for a reading session's working set (current +
         * neighbours + recent history), small enough that the
         * cache is tens of chapters' DOMs at most, never the
         * whole book. */
        const val MAX_CONTENT_CACHE_ENTRIES = 24

        /** Multi-page chapter chaining cap (§5: no runaway pagination). */
        const val MAX_CHAPTER_PAGES = 10

        /** v1.5.0 (A6): below this much prose, a "text"
         * chapter is treated as an image chapter wearing a
         * prose container and sniffed for page images. */
        const val MIN_PROSE_CHARS = 40

        /** v1.5.0 (A6): a sniffed page-image set needs at
         * least this many plausible page images before a
         * chapter changes kind — a novel page's cover and
         * portraits never reach it. */
        const val MIN_SNIFFED_PAGES = 3

        /** v1.5.0 (A6): an image-kind chapter page with no
         * page images but at least this much prose in its
         * content container is a prose chapter (the mirror
         * direction of the kind sniff). */
        const val MIN_FALLBACK_PROSE_CHARS = 200

        /** v1.0.6.2 (F1): chapter-LIST pagination walk cap — at
         * novelight's 50 rows a page this still covers 2,000
         * chapters past the book page's own slice. */
        const val MAX_LIST_PAGES = 100

        /** v1.0.8.1: pattern-completion sanity cap — a stated
         * total above this is a misread page, not a book. */
        const val MAX_PATTERN_CHAPTERS = 50_000

        /** v1.0.5 Stage 1.5: the AJAX endpoint answered but carried
         * no readable text — the paid/locked signal for this mode,
         * worded so the test-drives' sampling reports it plainly. */
        const val AJAX_TEXT_EMPTY_MESSAGE =
            "the chapter's text came back empty — the chapter is " +
                "paid or locked, or the site changed how it serves " +
                "chapter text"

        /** v1.3.4 (T1/T2): the credential-gated record shape
         * (FenrirRealm): the answer's own format field, its
         * encrypted variant, and the remint hints a locked
         * record carries for the mint body. */
        const val FORMAT_FIELD = "content_format"
        const val FORMAT_LOCKED = "locked"
        const val FORMAT_ENCRYPTED = "encrypted"
        /** The format a readable answer carries (pinned by
         * the v1.3.4 fixtures against the live site). */
        const val FORMAT_HTML = "html"
        const val REMINT_ID_FIELD = "remint_chapter_id"
        const val REMINT_UUID_FIELD = "remint_chapter_uuid"

        /** v1.3.4 (T2): an encrypted-format record is terminal
         * and honest — the app never opted into encrypted
         * delivery and never decrypts. Carries the
         * classifier's protected-format marker. */
        const val ENCRYPTED_CHAPTER_MESSAGE =
            "the site served this chapter in a protected format " +
                "the app can't open " +
                "(${FetchClassification.ENCRYPTED_MARKER})"

        /** v1.3.4 (T1): even a fresh token didn't unlock the
         * chapter — a LOCKED state, not a sign-in demand. */
        const val STAYED_LOCKED_MESSAGE =
            "the chapter stayed locked even after the reading " +
                "pass was renewed " +
                "(${FetchClassification.STAYED_LOCKED_MARKER})"

        /** Patch 2: a Next.js image-optimizer cover URL; group
         * 1 is the URL-encoded real cover it proxies. */
        private val NEXT_IMAGE_URL =
            Regex("""/_next/image\?url=([^&]+)""")

        /** Patch 2: the NovelPing-family listing thumbnail
         * path (`/novel_80_113/`, `/novel_150_223/`); the full
         * cover is the same file under `/novel/`. */
        private val NOVEL_THUMB_PATH =
            Regex("""/novel_\d+_\d+/""")

        /** The AJAX mode's JSON reader: the tree's existing
         * kotlinx.serialization (no new dependency). */
        private val ajaxJson = Json { ignoreUnknownKeys = true; isLenient = true }

        /** v1.5.3 (item 15): the volume label a gallery
         * group heading or a chapter name carries. */
        private val VOLUME_LABEL =
            Regex("(?i)\\bvol(?:ume)?\\.?\\s*(\\d+)")

        /** v1.3.0 delta (item 50): call-to-action labels that
         * book pages render inside chapter-list regions. A row
         * with one of these names and NO chapter number is a
         * button, never a chapter. */
        private val CHAPTER_CTA_LABELS = setOf(
            "start reading", "read now", "continue reading",
            "begin reading", "read from start", "start reading now"
        )

        /** v1.3.0 delta (item 50): URL path segments that name
         * book COLLECTIONS (tag/genre/category listings). A
         * chapter link never routes through one. */
        private val LISTING_PATH_SEGMENTS = setOf(
            "tag", "tags", "genre", "genres", "category", "categories"
        )
    }
}
