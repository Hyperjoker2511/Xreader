package app.xreader.data.extension

import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.net.URI

/**
 * "Add source from link" inference (PLAN Amendment 7): given a book
 * page and a chapter page as parsed documents, guess the declarative
 * selectors a source for the site would use. The heuristics, in the
 * order they're applied:
 *
 * BOOK PAGE
 * - Login wall: a password field anywhere (or a /login URL with a
 *   form) → the assisted-login flow must run first.
 * - Chapter list: anchors that look like chapters (a chapter number
 *   in the link text — "Chapter 12", "Ch. 3", "第12章" — or a
 *   chapter-shaped URL), clustered by a shared parent/wrapper. The
 *   biggest cluster of ≥3 wins.
 * - Title: og:title → first <h1> → the <title> tag (site suffixes
 *   stripped). Cover: og:image → the largest image near the title.
 * - Newest-first lists (numbers descending) set the reverse flag.
 *
 * CHAPTER PAGE
 * - Content: the article/main/div/section whose text is longest after
 *   subtracting link text and penalising nav/menu/footer/comment
 *   class names — the readable block, not the page chrome.
 * - Next page: an anchor whose text reads "next", "›", "»",
 *   "下一章", "下一页" or rel="next".
 *
 * LISTING PAGES (search results / home catalogue)
 * - Anchor clusters whose links share the book URL's path prefix, or
 *   that wrap cover images.
 *
 * Everything here is pure document analysis — fetching and the
 * mandatory test-drive live in [LinkProber] — so fixtures pin the
 * behaviour exactly.
 */
object LinkInference {

    data class BookPageAnalysis(
        val title: String,
        val titleSpec: String,
        val authorSpec: String?,
        val descriptionSpec: String?,
        val coverUrl: String?,
        val chapterListSelector: String,
        val chapterNameSpec: String,
        val chapterLinkSpec: String,
        val chapterCount: Int,
        val firstChapterUrl: String,
        val newestFirst: Boolean,
        /** v1.0.5 (A6): the spec that REPRODUCES [coverUrl] from
         * the page (an <img> spec, or the og:image meta spec) —
         * null exactly when no cover was found, so a found cover
         * never degrades into a blank cover rule. */
        val coverSpec: String? = null,
        /** v1.0.5 (A7): the title came from the URL slug because
         * every on-page candidate was a date stamp — there is no
         * honest title spec, and callers must not store one. */
        val titleFromSlug: Boolean = false,
        /** WS3 (class D): pattern completion for a WINDOWED
         * chapter list — the visible rows follow a strict
         * numbered URL pattern under the book's own path and
         * chapter-shaped anchors elsewhere on the page (the
         * newest-chapter links) imply a larger total than the
         * window renders. [chapterUrlPattern] is the
         * `{bookUrl}`/`{n}` template and [chapterTotalCount]
         * the implied total; both ride into the derived
         * config's ChapterListSpec so the engine completes
         * the list (the chikari lane's hand-built behaviour,
         * generalised). Null when the visible list is not a
         * strict-pattern window. */
        val chapterUrlPattern: String? = null,
        val chapterTotalCount: Int? = null,
        /** v1.2.3: the book page's embedded-JSON chapter array
         * (see [EmbeddedJson.discoverChapterArray]) — where it
         * lives and which record fields name/link a chapter.
         * Rides into the derived config's ChapterListSpec so
         * the engine merges the payload's rows with the DOM
         * rows. Null when the page carries no such array. */
        val chapterJsonPath: String? = null,
        val chapterJsonNameField: String? = null,
        val chapterJsonLinkField: String? = null
    )

    data class ChapterPageAnalysis(
        val contentSelector: String,
        val textLength: Int,
        val preview: String,
        val nextPageSelector: String?,
        val titleSpec: String?
    )

    data class ListingAnalysis(
        val resultsSelector: String,
        val titleSpec: String,
        val linkSpec: String,
        val coverSpec: String?,
        val count: Int,
        /** v1.1.1: for a books-only derivation, the
         * Book-Shape pattern of the collection the cluster
         * came from (`/novels/[^/]+$`) — the derived spec
         * carries it so the fetch enforces the same rule
         * the inference applied. Null for probe analyses. */
        val linkPattern: String? = null,
        /** v1.2.3: embedded-JSON mode — when [jsonPath] is
         * set, this listing's rows live in the page's embedded
         * payload, not its DOM: [titleSpec] / [linkSpec] /
         * [coverSpec] then name record FIELDS, and
         * [resultsSelector] is a descriptive placeholder the
         * engine never evaluates. Null (every analysis before
         * v1.2.3) = a DOM listing, exactly as before. */
        val jsonPath: String? = null
    )

    /**
     * v1.2.3: the listing a page's EMBEDDED JSON declares —
     * for pages whose DOM is a landing page or a skeleton
     * while the payload carries the real catalogue / results
     * (Next.js: novelbuddy's home lists nothing; its /latest
     * payload lists 24 books; its search results exist ONLY
     * in the payload). [minItems] is the discovery floor: a
     * catalogue needs a cluster (3), a search page may
     * honestly return a single book (1).
     */
    fun analyseListingJson(
        doc: Document,
        pageUrl: String,
        minItems: Int
    ): ListingAnalysis? {
        val found = EmbeddedJson.discoverBookArray(doc, minItems)
            ?: return null
        return ListingAnalysis(
            resultsSelector = "json:${found.path}",
            titleSpec = found.titleField,
            linkSpec = found.linkField,
            coverSpec = found.coverField,
            count = found.count,
            linkPattern = null,
            jsonPath = found.path
        )
    }

    /** v1.2.3: the chapter array a book page's embedded JSON
     * declares, or null when it carries none. The stated
     * total rides along on the returned analysis's
     * [BookPageAnalysis.chapterTotalCount] channel via
     * [EmbeddedJson.ChapterArray.statedTotal] — callers read
     * it from here directly. */
    fun analyseChaptersJson(
        doc: Document
    ): EmbeddedJson.ChapterArray? = EmbeddedJson.discoverChapterArray(doc)

    // ── login ───────────────────────────────────────────────────────

    /**
     * Login-wall detection (WS3, class A): a password field ALONE
     * is not a wall — many sites embed a login modal in their page
     * chrome while every book and chapter is public, and walling
     * those off sent their readers into an assisted login the site
     * never asked for (four batch sites). A page counts as walled
     * only when it carries a login signal AND no usable public
     * structure: no chapter cluster, no book-shaped anchor set, no
     * substantial readable page. A true login page (a form and
     * little else) still reads as a wall, exactly as before.
     */
    fun needsLogin(doc: Document, pageUrl: String): Boolean {
        val hasPassword = doc.select("input[type=password]").isNotEmpty()
        val path = runCatching { URI(pageUrl).path }.getOrNull()?.lowercase() ?: ""
        val loginPath = path.contains("/login") || path.contains("/signin") ||
            path.contains("/sign-in") || path.contains("account/login")
        val loginSignal = hasPassword ||
            (loginPath && doc.select("form").isNotEmpty())
        if (!loginSignal) return false
        return !hasUsablePublicStructure(doc, pageUrl)
    }

    /** Whether a page carries public structure a reader can use —
     * the counter-evidence that demotes a login signal from a
     * wall to page chrome (class A). Any one signal suffices:
     * a clustered chapter list, a set of book-shaped anchors, or
     * a substantial readable page with real navigation. */
    private fun hasUsablePublicStructure(doc: Document, pageUrl: String): Boolean {
        if (findAnchorCluster(doc, chapterAnchors(doc, pageUrl)) != null) {
            return true
        }
        val anchors = doc.select("a[href]")
        val bookShaped = anchors.count { anchor ->
            val href = anchor.attr("abs:href")
                .ifBlank { absolute(anchor.attr("href"), pageUrl) }
            href.isNotBlank() && BookShape.isBookShapedHref(href)
        }
        if (bookShaped >= MIN_CLUSTER) return true
        val bodyText = doc.body()?.text()?.length ?: 0
        return bodyText >= 600 && anchors.size >= 5
    }

    /**
     * Same-site host rule for cluster admission (WS3, class G):
     * an href belongs to the page's site when its host is the
     * page's host, its www/non-www twin, or a subdomain of it —
     * the codebase's whitelist notion ([ExtensionPermissions]).
     * Relative hrefs (no host) always belong. Foreign-host rows
     * (ad networks smuggled into a chapter list) never do.
     */
    fun isSameSiteHost(pageUrl: String, href: String): Boolean {
        val pageHost = runCatching { URI(pageUrl).host }.getOrNull()
            ?.lowercase()?.trimEnd('.') ?: return true
        val hrefHost = runCatching { URI(href).host }.getOrNull()
            ?.lowercase()?.trimEnd('.') ?: return true
        val pageBare = pageHost.removePrefix("www.")
        val hrefBare = hrefHost.removePrefix("www.")
        if (pageBare == hrefBare) return true
        return hrefHost.endsWith(".$pageBare") || pageHost.endsWith(".$hrefBare")
    }

    /**
     * JavaScript-shell detection (v1.0.5, A9 — D16): some sites
     * serve an empty app shell and fill it with JavaScript — no
     * static reader (templates, inference, heuristics, or the AI
     * detector, all reading the same fetched HTML) can read them,
     * and the honest answer is to say so at add-time instead of
     * installing broken rules. A page counts as a shell only with
     * POSITIVE app evidence — an empty JS mount point, a
     * "enable JavaScript" noscript, or module scripts — combined
     * with a near-empty body; a plain sparse page (a blog post)
     * is NOT a shell and keeps the ordinary failure path.
     */
    fun isJsShell(doc: Document): Boolean {
        val body = doc.body() ?: return false
        // Embedded-payload SPAs (Inertia.js like BrightNovel, Next.js Pages
        // Router, Next.js App Router flight chunks like TheNovel) carry real
        // server-rendered data with minimal visible DOM — never misclassify
        // them as empty JS shells that need a slow WebView stall.
        val inertiaPayload = doc.selectFirst("[data-page]")?.attr("data-page")
        if (inertiaPayload != null && inertiaPayload.trim().length > 200) {
            return false
        }
        val nextData = doc.selectFirst("script#__NEXT_DATA__")?.data()
        if (nextData != null && nextData.trim().length > 200) {
            return false
        }
        val hasNextFlight = doc.select("script").any { script ->
            val data = script.data()
            data.length > 1000 && "self.__next_f.push(" in data
        }
        if (hasNextFlight) return false
        if (body.text().trim().length >= 120) return false
        if (body.select("a[href]").size >= 5) return false
        val mount = doc.select("div, main, section").any { el ->
            el.id().lowercase() in JS_MOUNT_IDS &&
                // v1.0.6: a mount whose only element children are
                // script/style is still an EMPTY mount — real
                // SvelteKit shells (chikari.moe) park their inline
                // bootstrap <script> INSIDE #app-root, so requiring
                // zero children missed the exact shell shape the
                // browser view exists for. Scripts mount nothing
                // readable; the blank-text check still applies.
                el.children().all { child ->
                    child.tagName() == "script" || child.tagName() == "style"
                } && el.text().isBlank()
        }
        if (mount) return true
        val noscript = doc.select("noscript").any {
            it.text().lowercase().contains("javascript")
        }
        if (noscript) return true
        return doc.select("script[type=module]").size >= 2
    }

    // ── book page ───────────────────────────────────────────────────

    fun analyseBookPage(doc: Document, pageUrl: String): BookPageAnalysis? {
        val cluster = findAnchorCluster(doc, chapterAnchors(doc, pageUrl)) ?: return null
        val foundTitle = findTitle(doc)
        // v1.0.5 (A7): every on-page title candidate was a date
        // stamp — fall back to the URL slug rather than naming
        // the book after a calendar day. A slug title has no
        // honest spec; titleFromSlug tells callers so.
        val title: Pair<String, String>
        val fromSlug: Boolean
        if (foundTitle != null) {
            title = foundTitle
            fromSlug = false
        } else {
            val slug = TitleCleaner.slugTitle(pageUrl) ?: return null
            title = slug to ""
            fromSlug = true
        }
        val cover = findCover(doc, pageUrl, title.first)
        val numbers = cluster.items.mapNotNull { item ->
            ChapterNumbers.parse(item.text())
        }
        val newestFirst = numbers.size >= 2 && numbers.first() > numbers.last()
        val firstItem = if (newestFirst) cluster.items.last() else cluster.items.first()
        val firstAnchor = anchorOf(firstItem)
        val firstUrl = firstAnchor?.attr("abs:href")?.ifBlank { null }
            ?: firstAnchor?.let { absolute(it.attr("href"), pageUrl) }
            ?: return null
        val itemIsAnchor = cluster.itemsAreAnchors
        val completion = detectPatternCompletion(doc, pageUrl, cluster)
        // v1.2.3: the payload's own chapter array, when the
        // page carries one — its stated total outranks the
        // pattern-completion guess (it is the site's own
        // number, not an inference), and the array itself
        // rides into the derived config for the engine's
        // merge (see DeclarativeSource.parseAllChapters).
        val chaptersJson = runCatching { analyseChaptersJson(doc) }.getOrNull()
        return BookPageAnalysis(
            title = title.first,
            titleSpec = title.second,
            authorSpec = findAuthorSpec(doc),
            descriptionSpec = findDescriptionSpec(doc),
            coverUrl = cover?.url,
            coverSpec = cover?.spec,
            titleFromSlug = fromSlug,
            chapterListSelector = SelectorSynthesizer.forList(cluster.items.first()),
            chapterNameSpec = if (itemIsAnchor) "@text" else "a@text",
            chapterLinkSpec = if (itemIsAnchor) "@href" else "a@href",
            chapterCount = cluster.items.size,
            firstChapterUrl = firstUrl,
            newestFirst = newestFirst,
            chapterUrlPattern = completion?.first,
            chapterTotalCount = chaptersJson?.statedTotal
                ?: completion?.second,
            chapterJsonPath = chaptersJson?.path,
            chapterJsonNameField = chaptersJson?.nameField,
            chapterJsonLinkField = chaptersJson?.linkField
        )
    }

    /**
     * WS3 (class D): window detection for pattern completion.
     * Returns the `{bookUrl}`/`{n}` URL template and the implied
     * total when (1) every clustered chapter href is the book
     * path plus ONE further segment of a strict numbered shape
     * (`chapter-<n>`, `chap-<n>`, `ch-<n>` or a bare `<n>`, the
     * literal parts identical across rows), and (2) chapter-
     * shaped anchors ANYWHERE under the book's path (the newest-
     * chapter links a windowed page carries outside its list)
     * reach a higher number than the cluster holds rows — the
     * page itself proves the list continues past the window.
     * Anything looser (per-chapter title slugs in the URL, mixed
     * shapes) is not a pattern and completes nothing.
     */
    private fun detectPatternCompletion(
        doc: Document,
        pageUrl: String,
        cluster: Cluster
    ): Pair<String, Int>? {
        val bookPath = BookShape.normalisedPath(pageUrl)
        if (bookPath == "/") return null
        val prefix = "$bookPath/"
        fun remainderOf(href: String): String? {
            val path = BookShape.normalisedPath(href)
            if (!path.startsWith(prefix)) return null
            val rest = path.removePrefix(prefix)
            return rest.takeIf { it.isNotBlank() && !it.contains('/') }
        }
        val remainders = cluster.items.mapNotNull { item ->
            val anchor = anchorOf(item) ?: return@mapNotNull null
            val href = anchor.attr("abs:href")
                .ifBlank { absolute(anchor.attr("href"), pageUrl) }
            remainderOf(href)
        }
        if (remainders.size < MIN_CLUSTER ||
            remainders.size != cluster.items.size
        ) {
            return null
        }
        var template: String? = null
        val numbers = mutableListOf<Int>()
        for (remainder in remainders) {
            val match = CHAPTER_SEGMENT_SHAPE.find(remainder) ?: return null
            val number = match.groupValues[2].toIntOrNull() ?: return null
            val shape = remainder.replaceRange(
                match.groups[2]!!.range, "{n}"
            )
            if (template == null) {
                template = shape
            } else if (template != shape) {
                return null
            }
            numbers += number
        }
        if (numbers.distinct().size < 2) return null
        val impliedMax = doc.select("a[href]").mapNotNull { anchor ->
            val href = anchor.attr("abs:href")
                .ifBlank { absolute(anchor.attr("href"), pageUrl) }
            val rest = remainderOf(href) ?: return@mapNotNull null
            CHAPTER_SEGMENT_SHAPE.find(rest)?.groupValues?.get(2)?.toIntOrNull()
        }.maxOrNull() ?: return null
        if (impliedMax <= cluster.items.size) return null
        return "{bookUrl}/$template" to impliedMax
    }

    /** One strict chapter segment: a constant literal part, one
     * number, and nothing else (`chapter-12`, `ch-3`, `42`). */
    private val CHAPTER_SEGMENT_SHAPE =
        Regex("(?i)^((?:chapter|chap|ch)[-_])?(\\d+)$")

    // ── chapter page ────────────────────────────────────────────────

    fun analyseChapterPage(doc: Document, pageUrl: String): ChapterPageAnalysis? {
        val candidates = doc.select("article, main, div, section, td")
            .filter { element ->
                val text = element.text()
                text.length >= MIN_CONTENT_CHARS && !isChrome(element)
            }
        val best = candidates.maxByOrNull { element ->
            val textLength = element.text().length
            val linkTextLength = element.select("a").sumOf { it.text().length }
            textLength - (linkTextLength * 2)
        } ?: return null
        val text = best.text().trim()
        if (text.length < MIN_READABLE_CHARS) return null
        // WS3 (class F): a "next" anchor whose target is the
        // NEXT CHAPTER is not this chapter's next page — chaining
        // it concatenated up to ten different chapters into one
        // chapter's text (silent corruption on two batch sites).
        // The first candidate that is NOT a chapter link wins;
        // true page-2-of-the-same-chapter links (same path, or a
        // sub-path of it) still qualify, exactly as before.
        val nextAnchor = doc.select("a").firstOrNull { anchor ->
            val rel = anchor.attr("rel")
            val isNext = rel.equals("next", ignoreCase = true) ||
                NEXT_TEXT.matches(anchor.text().trim())
            if (!isNext) return@firstOrNull false
            val href = anchor.attr("abs:href")
                .ifBlank { absolute(anchor.attr("href"), pageUrl) }
            !isNextChapterHref(pageUrl, href, anchor.text().trim())
        }
        val heading = doc.selectFirst("h1")
        return ChapterPageAnalysis(
            contentSelector = SelectorSynthesizer.forElement(best),
            textLength = text.length,
            preview = text.take(PREVIEW_CHARS),
            nextPageSelector = nextAnchor?.let { SelectorSynthesizer.forElement(it) },
            titleSpec = heading?.let { SelectorSynthesizer.forElement(it) }
        )
    }

    // ── listing page ────────────────────────────────────────────────

    fun analyseListingPage(
        doc: Document,
        pageUrl: String,
        bookUrlHint: String?,
        // v1.1.0 (Fix 4): Live derivation passes true — the
        // Book-Shape Rule as a HARD filter on candidates. The
        // probe leaves it off: its list-shape verdicts (books
        // vs feed) must SEE chapter/post-shaped anchors to
        // name what a page is.
        // v1.1.1: the filter is the FULL rule (see
        // [BookShape.isBookShapedHref]) plus one-prefix
        // coherence below — v1.1.0 asked only "is the tail
        // chapter-shaped?", and the real comment shape on
        // device (`/chat?comment=<id>`, path `/chat`) is not.
        booksOnly: Boolean = false
    ): ListingAnalysis? {
        // Book links live under a shared collection segment
        // ("/novel/…", "/book/…") — different books share only that
        // first segment, so it's the segment that must match the hint.
        val hintSegment = bookUrlHint?.let { pathPrefix(it, 1) }
        val candidates = doc.select("a[href]").mapNotNull { anchor ->
            val href = anchor.attr("abs:href")
                .ifBlank { absolute(anchor.attr("href"), pageUrl) }
            if (href.isBlank()) return@mapNotNull null
            // v1.1.1 (Fix 4, completed): under booksOnly a
            // candidate must be BOOK-SHAPED — its path ends
            // at a slug under a collection prefix. Chapter
            // tails fail (as in v1.1.0), and so do bare
            // section endpoints whose identity rides in the
            // query (`/chat?comment=…`), user/chat rails and
            // every other non-book shape: they are excluded
            // by construction, not by recognising each one.
            // v1.2.4: the admission rule is
            // [BookShape.isBookCandidateHref] — root-level
            // books (`/<slug>`, no collection segment) are
            // admitted, and people-collection hrefs
            // (`/users/<id>-<name>`) are refused: the
            // two-segment-only reading made root books
            // invisible while a community rail's profiles
            // passed as the only "collection" on the page.
            if (booksOnly && !BookShape.isBookCandidateHref(href)) {
                return@mapNotNull null
            }
            val wrapsImage = anchor.select("img").isNotEmpty()
            val sharesSegment = hintSegment != null && hintSegment.isNotEmpty() &&
                pathPrefix(href, 1) == hintSegment &&
                href != bookUrlHint
            if (wrapsImage || sharesSegment) anchor to href else null
        }
        // v1.1.1: a book listing is drawn from ONE collection.
        // Group the book-shaped candidates by their prefix and
        // keep only the dominant group BEFORE clustering — a
        // cluster is then book-shaped as a whole by
        // construction, and sections (a book grid here, a
        // series grid there) never blend into one catalogue.
        // (findAnchorCluster alone cannot promise this: its
        // direct-sibling case short-circuits on the biggest
        // sibling group, which on a real home page can be a
        // chat rail.) Ties break toward the book-named
        // collection, then toward first appearance.
        // Groups in rank order (dominant collection first under
        // booksOnly; a single implicit group otherwise). Within
        // each group, clusters are walked in rank order and the
        // first NON-CHROME one wins (v1.2.1, Defect 1): the
        // site's navigation cluster must never become the
        // catalogue — on app-shell sites the menu is a tidy
        // ≥3-item sibling cluster whose links share the sample
        // book's first path segment (an app mount like /mobile),
        // so raw cluster size alone crowned it over book rails
        // split across sections. If a whole group is chrome,
        // the next group gets its chance; if every group is
        // chrome, there is no catalogue here — an honest null.
        val groups: List<Pair<String?, List<Element>>> = if (booksOnly) {
            candidates.groupBy { BookShape.collectionPrefixOf(it.second) }
                .entries
                .sortedWith(
                    compareByDescending<Map.Entry<String, List<Pair<Element, String>>>> {
                        it.value.size
                    }.thenByDescending { entry ->
                        val segment = entry.key.substringAfterLast('/').lowercase()
                        BOOKISH_SEGMENTS.any { segment.contains(it) }
                    }
                )
                .map { entry -> entry.key to entry.value.map { it.first } }
        } else {
            listOf(null to candidates.map { it.first })
        }
        for ((prefix, groupAnchors) in groups) {
            val cluster = findAnchorClusters(doc, groupAnchors)
                .firstOrNull { !isChromeCluster(it) }
                ?: continue
            val linkPattern = prefix?.let { BookShape.linkPatternForPrefix(it) }
            val itemHasImage = cluster.items.any { it.select("img").isNotEmpty() } ||
                (cluster.itemsAreAnchors && cluster.items.any {
                    it.select("img").isNotEmpty()
                })
            // v1.1.0 (Fix 4): listing titles come from the cover
            // image's alt inside the anchor when one exists —
            // never from anchor body text, which is where comment
            // snippets and card chrome live.
            val itemHasCoverAlt = cluster.items.any { item ->
                val img = if (item.tagName() == "img") item
                else item.selectFirst("img")
                !img?.attr("alt").isNullOrBlank()
            }
            return ListingAnalysis(
                resultsSelector = SelectorSynthesizer.forList(cluster.items.first()),
                titleSpec = when {
                    itemHasCoverAlt -> "img@alt"
                    cluster.itemsAreAnchors -> "@text"
                    else -> "a@text"
                },
                linkSpec = if (cluster.itemsAreAnchors) "@href" else "a@href",
                coverSpec = when {
                    cluster.itemsAreAnchors && itemHasImage -> "img@src"
                    !cluster.itemsAreAnchors && itemHasImage -> "img@src"
                    else -> null
                },
                count = cluster.items.size,
                linkPattern = linkPattern
            )
        }
        return null
    }

    /**
     * Search-results analysis (v1.0.5, A5): a real search often
     * returns ONE or TWO books — below [analyseListingPage]'s
     * cluster minimum — and the old all-or-nothing judgement then
     * preferred any convention whose unfiltered catalogue DID
     * cluster (the `?s=` failure, D21). This variant falls back
     * to a single matching item and derives the repeating specs
     * from it, so a small honest result set still counts.
     */
    fun analyseSearchResultsPage(
        doc: Document,
        pageUrl: String,
        bookUrlHint: String?,
        booksOnly: Boolean = false
    ): ListingAnalysis? {
        analyseListingPage(doc, pageUrl, bookUrlHint, booksOnly)
            ?.let { return it }
        val hintSegment = bookUrlHint?.let { pathPrefix(it, 1) }
        val anchor = doc.select("a[href]").firstOrNull { candidate ->
            val href = candidate.attr("abs:href")
                .ifBlank { absolute(candidate.attr("href"), pageUrl) }
            if (href.isBlank() || href == bookUrlHint) return@firstOrNull false
            // v1.2.1 (Defect 1): the single-item fallback obeys
            // the chrome veto too — a lone navigation link is
            // not a small honest result set.
            if (isChromeLink(candidate, href)) return@firstOrNull false
            // v1.1.0 (Fix 4) / v1.1.1: the FULL Book-Shape
            // Rule binds the single-item search fallback too —
            // a lone "result" must still be a book-shaped link.
            // v1.2.4: same widened admission as the listing
            // filter (root books in, people collections out).
            if (booksOnly && !BookShape.isBookCandidateHref(href)) {
                return@firstOrNull false
            }
            val wrapsImage = candidate.select("img").isNotEmpty()
            val sharesSegment = hintSegment != null && hintSegment.isNotEmpty() &&
                pathPrefix(href, 1) == hintSegment
            wrapsImage || sharesSegment
        } ?: return null
        val hasImage = anchor.select("img").isNotEmpty()
        val coverAlt = anchor.selectFirst("img")?.attr("alt")
            ?.takeIf { it.isNotBlank() }
        return ListingAnalysis(
            resultsSelector = SelectorSynthesizer.forList(anchor),
            titleSpec = if (coverAlt != null) "img@alt" else "@text",
            linkSpec = "@href",
            coverSpec = if (hasImage) "img@src" else null,
            count = 1
        )
    }

    /** A "table of contents"-style link to the book page, when the
     * pasted URL was a chapter page. */
    fun findBookPageLink(doc: Document, pageUrl: String): String? {
        val anchor = doc.select("a[href]").firstOrNull { a ->
            TOC_TEXT.matches(a.text().trim()) ||
                a.attr("href").lowercase().let {
                    it.contains("/novel/") && !it.contains("chapter")
                }
        } ?: return null
        val href = anchor.attr("abs:href").ifBlank { absolute(anchor.attr("href"), pageUrl) }
        return href.ifBlank { null }
    }

    /**
     * WS3 (class F): is [href], offered as a "next" link on the
     * chapter page at [pageUrl], actually the next CHAPTER?
     * True when the anchor text says "chapter" outright, or the
     * href's last segment is chapter-shaped (a `chapter-<n>`
     * stem or a bare number, with no "page" marker) under the
     * same book prefix as the current chapter, at a DIFFERENT
     * path than the current chapter's own. Same-path targets
     * (pagination rides in the query) and sub-paths of the
     * current chapter (`…/chapter-1/2`) are this chapter's own
     * pages and never count. Shared by the inference above and
     * the declarative engine's chaining guard, so a stored
     * config with a chapter link in its next-page slot stops
     * at the chapter boundary too.
     */
    fun isNextChapterHref(pageUrl: String, href: String, anchorText: String): Boolean {
        if (href.isBlank()) return false
        val candidatePath = BookShape.normalisedPath(href)
        val currentPath = BookShape.normalisedPath(pageUrl)
        if (candidatePath == currentPath) return false
        if (candidatePath.startsWith("$currentPath/")) return false
        if (anchorText.contains("chapter", ignoreCase = true)) return true
        val last = candidatePath.substringAfterLast('/').lowercase()
        if (last.contains("page")) return false
        val chapterShaped = CHAPTER_SEGMENT_SHAPE.matches(last) ||
            Regex("(?i)^(chapter|chap|ch)[-_]?\\d+[-_].+").matches(last)
        if (!chapterShaped) return false
        val bookPrefix = currentPath.substringBeforeLast('/')
        return candidatePath.startsWith("$bookPrefix/")
    }

    /** One search form found on a page (v1.0.1): where it submits,
     * how (GET/POST), and the query field's name. */
    data class SearchFormCandidate(
        val actionUrl: String,
        val method: String,
        val inputName: String
    ) {
        /** GET template in the {query} convention [ListSpec] uses. */
        fun toTemplate(): String {
            val separator = if (actionUrl.contains('?')) "&" else "?"
            return "$actionUrl$separator$inputName={query}"
        }
    }

    /**
     * Search form detection (v1.0.1 — widened): every plausible
     * search form on the page, best first. v1.0.0 required the word
     * "search" in the action AND a named input from a fixed list,
     * which missed JS-submitted forms (no action → submits to the
     * page itself), path-only actions, and forms whose only tell is
     * a search-typed input or a search placeholder. A form counts
     * when ANY strong signal is present.
     */
    fun findSearchForms(doc: Document, pageUrl: String): List<SearchFormCandidate> {
        val found = mutableListOf<SearchFormCandidate>()
        for (form in doc.select("form")) {
            val rawAction = form.attr("abs:action")
                .ifBlank { absolute(form.attr("action"), pageUrl) }
                .ifBlank { pageUrl }
            val inputs = form.select(
                "input[type=search], input[type=text], input:not([type])"
            ).filter { it.attr("name").isNotBlank() }
            if (inputs.isEmpty()) continue
            val input = inputs.firstOrNull {
                it.attr("name").lowercase() in SEARCH_PARAMS ||
                    it.attr("type").equals("search", ignoreCase = true)
            } ?: inputs.first()
            val actionLower = rawAction.lowercase()
            val signals = listOf(
                actionLower.contains("search"),
                input.attr("name").lowercase() in SEARCH_PARAMS,
                input.attr("type").equals("search", ignoreCase = true),
                input.attr("placeholder").lowercase().contains("search"),
                form.attr("class").lowercase().contains("search"),
                form.attr("id").lowercase().contains("search"),
                form.attr("role").equals("search", ignoreCase = true)
            )
            if (signals.none { it }) continue
            val method = if (form.attr("method").equals("post", ignoreCase = true)) {
                "POST"
            } else {
                "GET"
            }
            found += SearchFormCandidate(rawAction, method, input.attr("name"))
        }
        // GET forms with a search-y action first — the common case.
        return found.sortedByDescending {
            (if (it.method == "GET") 2 else 1) +
                (if (it.actionUrl.lowercase().contains("search")) 1 else 0)
        }
    }

    /** Search form detection: returns a URL template with {query}. */
    fun findSearchTemplate(doc: Document, pageUrl: String): String? =
        findSearchForms(doc, pageUrl)
            .firstOrNull { it.method == "GET" }?.toTemplate()

    // ── Madara fast-path (v1.0.1, QuickNovel lesson) ──────────────
    // A large share of novel sites run the Madara WordPress theme
    // ("wp-manga") with near-identical markup. When the fingerprints
    // match, the known-good template below is tried FIRST — the full
    // mandatory test-drive still decides whether it ships.

    fun isMadaraPage(doc: Document): Boolean {
        val bodyClass = doc.body()?.attr("class")?.lowercase().orEmpty()
        if (bodyClass.contains("madara")) return true
        if (doc.selectFirst("div.wp-manga, .wp-manga, [class*=wp-manga]") != null) return true
        if (doc.selectFirst("meta[name=generator]")?.attr("content")
                ?.lowercase()?.contains("madara") == true
        ) return true
        return doc.selectFirst(".c-blog-post .item-thumb, .manga-title-badges") != null
    }

    /** Madara's stock search: WordPress search scoped to manga. */
    fun madaraSearchTemplate(baseUrl: String): String =
        baseUrl.trimEnd('/') + "/?s={query}&post_type=wp-manga"

    /** Madara's stock search-results listing selectors. */
    fun madaraSearchSpec(baseUrl: String): ListSpec = ListSpec(
        url = madaraSearchTemplate(baseUrl),
        results = ".c-tabs-item .c-tabs-item__content",
        title = ".post-title a@text",
        link = ".post-title a@href",
        cover = ".item-thumb img@src"
    )

    /**
     * Reviews-section detection (v1.0.1 enrichment): a container
     * whose class/id says "review" holding at least two similar
     * items with real text. Returns selectors for the declarative
     * engine, or null — a found-but-empty section is impossible to
     * distinguish from decoration here, so absence is honest.
     */
    fun detectReviews(doc: Document): ReviewsSpec? {
        val containers = doc.select(
            "[class*=review], [id*=review], [class*=Review], [id*=Review]"
        )
        for (container in containers) {
            if (container.tagName() == "form" || container.tagName() == "a") continue
            val children = container.children().filter { it.text().trim().length >= 20 }
            if (children.size < 2) continue
            val item = children.first()
            val itemSelector = SelectorSynthesizer.forList(item)
            val authorEl = item.select("a, [class*=author], [class*=name], [class*=user]")
                .firstOrNull()
            val ratingEl = item.select(
                "[class*=star], [class*=rating], [class*=score]"
            ).firstOrNull()
            return ReviewsSpec(
                list = itemSelector,
                author = authorEl?.let { SelectorSynthesizer.forElement(it) } ?: "@text",
                text = "@text",
                rating = ratingEl?.let { SelectorSynthesizer.forElement(it) },
                aggregate = doc.selectFirst(
                    "[itemprop=ratingValue], [class*=average-rating], [class*=rating-value]"
                )?.let { SelectorSynthesizer.forElement(it) }
            )
        }
        return null
    }

    fun siteName(doc: Document): String? =
        doc.selectFirst("meta[property=og:site_name]")?.attr("content")
            ?.ifBlank { null }

    // ── internals ───────────────────────────────────────────────────

    private data class Cluster(
        val items: List<Element>,
        val itemsAreAnchors: Boolean
    )

    private fun chapterAnchors(doc: Document, pageUrl: String): List<Element> =
        doc.select("a[href]").filter { anchor ->
            if (!isChapterLink(anchor)) return@filter false
            // v1.2.1 (Defect 2): a sibling BOOK link is not a
            // chapter of this book, however chapter-like its
            // card text reads — recommendation/ranking rails
            // carry rating + count prefixes ("8.5 779 …") that
            // the number parser happily reads as a chapter
            // number, and a numeric book id satisfies the
            // chapter-href shape, so on app-shell sites whose
            // books and chapters live under sibling collections
            // (/mobile/book/<id> vs /mobile/chapter/<id>) the
            // rail out-clustered the real chapter list and was
            // stored as the book's chapters.
            if (isSiblingBookLink(anchor, pageUrl)) return@filter false
            // WS3 (class G): chapter clusters admit only the
            // site's own host — a foreign-host ad row smuggled
            // into the list must never become a "chapter".
            val href = anchor.attr("abs:href")
                .ifBlank { absolute(anchor.attr("href"), pageUrl) }
            isSameSiteHost(pageUrl, href)
        }

    /**
     * v1.2.1 (Defect 2): is this anchor a link to a SIBLING
     * book — a book-shaped href under the SAME collection
     * prefix as the page's own URL, but not under the page's
     * own path? A book's chapters either live below the book
     * (`/novels/<slug>/<n>`, protected by the under-path rule)
     * or under a DIFFERENT collection (`/chapter/<id>`,
     * protected by the prefix rule), so neither can trip this.
     * A last segment carrying an embedded chapter marker
     * (`<slug>-chapter-3`) is a chapter slug, not a book slug,
     * and is protected too. Shared by the chapter-cluster
     * filter, the heuristic proposer and the Live coherence
     * gate, so every derivation path applies the same rule.
     */
    fun isSiblingBookLink(anchor: Element, pageUrl: String): Boolean {
        val href = anchor.attr("abs:href")
            .ifBlank { absolute(anchor.attr("href"), pageUrl) }
        return isSiblingBookHref(href, pageUrl)
    }

    /** The href-only half of [isSiblingBookLink]. */
    fun isSiblingBookHref(href: String, pageUrl: String): Boolean {
        if (href.isBlank()) return false
        if (!BookShape.isBookShapedHref(href)) return false
        val bookPath = BookShape.normalisedPath(pageUrl)
        if (bookPath == "/") return false
        val path = BookShape.normalisedPath(href)
        if (path.startsWith("$bookPath/")) return false
        if (BookShape.collectionPrefixOf(href) !=
            BookShape.collectionPrefixOf(pageUrl)
        ) {
            return false
        }
        val last = path.substringAfterLast('/').lowercase()
        return !EMBEDDED_CHAPTER_SEGMENT.containsMatchIn(last)
    }

    /** A chapter slug wearing its number inside a longer
     * segment (`<book-slug>-chapter-3`) — never a book slug. */
    private val EMBEDDED_CHAPTER_SEGMENT =
        Regex("(?i)(chapter|chap)[-_]?\\d|[-_]ch[-_]?\\d")

    private fun isChapterLink(anchor: Element): Boolean {
        val text = anchor.text().trim()
        if (text.length > 90) return false
        if (ChapterNumbers.parse(text) != null) return true
        val href = anchor.attr("href").lowercase()
        return CHAPTER_HREF.containsMatchIn(href)
    }

    /**
     * Cluster anchors by shape (WS3, class B): the repeating
     * item may be the anchor itself (direct siblings), its
     * wrapper, its grandparent (a table row: RoyalRoad's `<tr>`
     * sits two levels above its chapter anchor), or its
     * great-grandparent (per-item containers under one shared
     * list: a 7,000-row chapters page). Every ancestor depth
     * 0–3 is grouped by (shared parent, item tag) and the
     * LARGEST cluster of ≥ [MIN_CLUSTER] distinct items wins —
     * the old first-qualifying-case order let a 4-item direct-
     * sibling widget short-circuit a 17-item wrapper cluster.
     * Ties keep the SHALLOWEST depth (the most precise item).
     * Grouping is linear in the anchor count at each depth, so
     * multi-megabyte list pages stay cheap.
     */
    private fun findAnchorCluster(doc: Document, anchors: List<Element>): Cluster? =
        findAnchorClusters(doc, anchors).firstOrNull()

    /**
     * Every qualifying cluster of [anchors], ranked the way
     * [findAnchorCluster] picks its winner — largest first,
     * ties toward the shallowest depth, then first
     * appearance — with duplicate item sets collapsed.
     * Callers that must be able to REFUSE the winner (the
     * chrome veto in listing analysis, v1.2.1) walk this
     * list and take the first cluster they can accept.
     */
    private fun findAnchorClusters(
        doc: Document,
        anchors: List<Element>
    ): List<Cluster> {
        if (anchors.size < MIN_CLUSTER) return emptyList()
        val found = mutableListOf<Pair<Int, Cluster>>()
        fun consider(items: List<Element>, itemsAreAnchors: Boolean, depth: Int) {
            val distinct = items.distinct()
            if (distinct.size >= MIN_CLUSTER) {
                found += depth to Cluster(distinct, itemsAreAnchors)
            }
        }
        // Depth 0: anchors are direct siblings under one parent.
        anchors.groupBy { it.parent() }
            .filterKeys { it != null }
            .values.forEach { consider(it, itemsAreAnchors = true, depth = 0) }
        // Depths 1–3: the item is the ancestor that many levels
        // up; items group by their own parent + tag.
        var level: List<Element?> = anchors.map { it.parent() }
        for (depth in 1..3) {
            val items = level.filterNotNull().filter { el ->
                el.tagName() != "body" && el.tagName() != "html"
            }
            if (items.size < MIN_CLUSTER) break
            items.groupBy { it.parent() to it.tagName() }
                .filterKeys { it.first != null }
                .values.forEach { consider(it, itemsAreAnchors = false, depth = depth) }
            level = level.map { it?.parent() }
        }
        // Ranked the way the winner was always picked:
        // LARGEST cluster first (WS3: a small direct-sibling
        // group never beats a larger wrapper cluster), ties
        // toward the SHALLOWEST depth, then first appearance —
        // with duplicate item sets collapsed. A vetoing
        // caller (the chrome veto, v1.2.1) walks this list
        // and takes the first cluster it can accept.
        val ranked = found.sortedWith(
            compareByDescending<Pair<Int, Cluster>> { it.second.items.size }
                .thenBy { it.first }
        )
        val seen = mutableSetOf<List<Element>>()
        return ranked.map { it.second }.filter { seen.add(it.items) }
    }

    // ── chrome / navigation veto (v1.2.1, Defect 1) ─────────

    /**
     * Is [text] (an anchor's visible text, or a listing item's
     * title) a site-chrome label — the words a site's own
     * navigation uses for itself? Public because the probe's
     * list-shape judge applies the same vocabulary to titles
     * read back through a saved spec.
     */
    fun isChromeNavLabel(text: String): Boolean =
        text.trim().lowercase().replace(Regex("\\s+"), " ") in CHROME_LABELS

    /** One anchor that is site chrome, not content: its text
     * is a nav label, its href's last segment names a top-level
     * site page, or it lives inside navigation furniture (a
     * <nav>, or a menu/navigation-classed container — app-shell
     * sites build their menu as `<li class="menu-item">` under
     * a `.menu-container`, chrome by its own naming). */
    private fun isChromeLink(anchor: Element, href: String): Boolean {
        if (isChromeNavLabel(anchor.text())) return true
        if (href.isNotBlank()) {
            val last = BookShape.normalisedPath(href)
                .substringAfterLast('/').lowercase()
            if (last in CHROME_SEGMENTS) return true
        }
        var el: Element? = anchor
        while (el != null) {
            if (el.tagName() == "nav") return true
            val marker = (el.className() + " " + el.id()).lowercase()
            if (CHROME_CONTAINER_MARKERS.any { marker.contains(it) }) {
                return true
            }
            el = el.parent()
        }
        return false
    }

    /** A cluster that is predominantly site chrome: at least
     * [MIN_CLUSTER] chrome items AND more than half the
     * cluster. A real catalogue can contain a book honestly
     * titled "Home" — one title never vetoes a list; a cluster
     * that is MAJORITY navigation is the site's menu wearing
     * the catalogue's clothes (the botitranslation failure:
     * Home / Explore / Rank / My Favorites / Profile served as
     * "books" because the menu cluster out-sized each split
     * book rail). */
    private fun isChromeCluster(cluster: Cluster): Boolean {
        if (cluster.items.size < MIN_CLUSTER) return false
        var chrome = 0
        for (item in cluster.items) {
            val anchor = anchorOf(item) ?: continue
            val href = anchor.attr("abs:href").ifBlank { anchor.attr("href") }
            if (isChromeLink(anchor, href)) chrome++
        }
        return chrome >= MIN_CLUSTER && chrome * 2 > cluster.items.size
    }

    /** Anchor texts that name site furniture, never a book. */
    private val CHROME_LABELS = setOf(
        "home", "explore", "browse", "rank", "ranks", "ranking", "rankings",
        "profile", "account", "my account", "favorites", "favourites",
        "my favorites", "my favourites", "bookshelf", "book shelf",
        "library", "my library", "login", "log in", "sign in", "sign up",
        "register", "search", "latest", "newest", "popular", "trending",
        "genre", "genres", "categories", "category", "history",
        "settings", "dashboard", "bookmarks", "reading list",
        "notifications", "messages", "menu", "more", "view all"
    )

    /** Last path segments that name a top-level site page. */
    private val CHROME_SEGMENTS = setOf(
        "home", "explore", "browse", "rank", "ranks", "ranking", "rankings",
        "profile", "account", "favorites", "favourites", "bookshelf",
        "shelf", "login", "signin", "sign-in", "signup", "sign-up",
        "register", "search", "genre", "genres", "categories", "category",
        "tags", "tag", "library", "history", "settings", "dashboard",
        "user", "users", "me", "index"
    )

    /** Class/id fragments that mark navigation furniture. */
    private val CHROME_CONTAINER_MARKERS = listOf(
        "menu", "navigation", "navbar", "topnav", "sidenav", "drawer"
    )

    /**
     * Title candidates in order (og:title → h1 → <title>), each
     * cleaned by [TitleCleaner]. v1.0.5 (A7): a candidate that is
     * ONLY a date stamp is rejected outright — the extractor
     * grabbed the date element, not the title (D25) — and the
     * next candidate gets its chance.
     */
    private fun findTitle(doc: Document): Pair<String, String>? {
        doc.selectFirst("meta[property=og:title]")?.attr("content")
            ?.trim()?.ifBlank { null }?.let { raw ->
                val cleaned = TitleCleaner.clean(raw)
                if (cleaned.isNotBlank() && !TitleCleaner.isDateOnly(cleaned)) {
                    return cleaned to "meta[property=og:title]@content"
                }
            }
        // WS3 (class E): an <h1> inside a breadcrumb is a
        // navigation label (on one batch site, the book's genre),
        // never the book's title — breadcrumb h1s are skipped and
        // the next h1 gets its chance.
        for (h1 in doc.select("h1")) {
            if (isInBreadcrumb(h1)) continue
            val text = h1.text().trim()
            val cleaned = TitleCleaner.clean(text)
            if (text.isNotBlank() && cleaned.isNotBlank() &&
                !TitleCleaner.isDateOnly(cleaned)
            ) {
                return cleaned to SelectorSynthesizer.forElement(h1)
            }
        }
        // WS3 (class E): the book's own title heading — many
        // templates mark it with a title class on an h2/h3 when
        // the h1 slot is spent on navigation (a ReadNovelFull
        // book page's real title is its `h3.title`). A heading
        // whose class names it a title, outside breadcrumbs and
        // carousel chrome, beats the <title> tag's boilerplate.
        val titled = doc.select("h1, h2, h3").firstOrNull { el ->
            el.className().lowercase().split(Regex("[^a-z]+"))
                .any { it == "title" } &&
                !isInBreadcrumb(el) && !isInChromeContainer(el)
        }
        if (titled != null) {
            val cleaned = TitleCleaner.clean(titled.text().trim())
            if (cleaned.isNotBlank() && !TitleCleaner.isDateOnly(cleaned)) {
                return cleaned to SelectorSynthesizer.forElement(titled)
            }
        }
        val titleTag = doc.title().trim()
        if (titleTag.isNotBlank()) {
            val cleaned = TitleCleaner.clean(titleTag)
            if (cleaned.isNotBlank() && !TitleCleaner.isDateOnly(cleaned)) {
                return cleaned to "title@text"
            }
        }
        return null
    }

    /** True when [element] or any ancestor is a breadcrumb
     * container — navigation chrome, never page content (WS3-E). */
    private fun isInBreadcrumb(element: Element): Boolean {
        var current: Element? = element
        while (current != null) {
            val marker = (current.className() + " " + current.id()).lowercase()
            if (marker.contains("breadcrumb")) return true
            current = current.parent()
        }
        return false
    }

    /** A found cover: its absolute URL plus the spec that
     * reproduces it from the page (A6). */
    private data class CoverHit(val url: String, val spec: String)

    /**
     * The cover chain (v1.0.5, A6 — D19/D21): (1) an <img> whose
     * alt names THIS book (sites like Novelight/NovelFull put the
     * book's own poster among other books' posters — the alt is
     * the tell); (2) an <img> with cover/poster/thumb hints near
     * the title, never inside carousel chrome (A8); (3) og:image;
     * (4) the first image in article/main, chrome excluded. A hit
     * always carries the spec that reproduces it, so a found
     * cover can never degrade into a blank cover rule.
     */
    private fun findCover(doc: Document, pageUrl: String, title: String): CoverHit? {
        val titleLower = title.trim().lowercase()
        if (titleLower.length >= 2) {
            val byAlt = doc.select("img").firstOrNull { img ->
                val alt = img.attr("alt").trim().lowercase()
                val src = img.attr("src").lowercase()
                alt.isNotBlank() &&
                    (alt == titleLower || alt.startsWith(titleLower)) &&
                    !src.contains("logo") && !src.contains("banner")
            }
            if (byAlt != null) {
                imageUrl(byAlt, pageUrl)?.let {
                    return CoverHit(it, SelectorSynthesizer.forElement(byAlt) + "@src")
                }
            }
        }
        val hinted = doc.select("img").firstOrNull { img ->
            val cls = (img.className() + " " + img.id()).lowercase()
            val hint = cls.contains("cover") || cls.contains("poster") ||
                cls.contains("thumb")
            hint && !isInChromeContainer(img)
        }
        if (hinted != null) {
            imageUrl(hinted, pageUrl)?.let {
                return CoverHit(it, SelectorSynthesizer.forElement(hinted) + "@src")
            }
        }
        doc.selectFirst("meta[property=og:image]")?.attr("content")
            ?.ifBlank { null }?.let {
                return CoverHit(absolute(it, pageUrl), "meta[property=og:image]@content")
            }
        val image = doc.select("article img, main img")
            .firstOrNull { !isInChromeContainer(it) }
        if (image != null) {
            imageUrl(image, pageUrl)?.let {
                return CoverHit(it, SelectorSynthesizer.forElement(image) + "@src")
            }
        }
        return null
    }

    private fun imageUrl(img: Element, pageUrl: String): String? =
        img.attr("abs:src").ifBlank { null }
            ?: img.attr("src").ifBlank { null }?.let { absolute(it, pageUrl) }

    private fun findAuthorSpec(doc: Document): String? {
        doc.selectFirst("meta[name=author]")?.attr("content")
            ?.ifBlank { null }?.let { return "meta[name=author]@content" }
        val el = doc.select("[class*=author], [id*=author]")
            .firstOrNull {
                it.text().trim().length in 2..60 && it.children().size <= 2 &&
                    !isInChromeContainer(it)
            }
            ?: return null
        return SelectorSynthesizer.forElement(el)
    }

    private fun findDescriptionSpec(doc: Document): String? {
        val meta = listOf(
            "meta[name=description]",
            "meta[property=og:description]"
        ).firstNotNullOfOrNull { selector ->
            doc.selectFirst(selector)?.attr("content")?.trim()
                ?.takeIf { it.isNotBlank() }
                ?.let { selector to it }
        }
        val block = doc.select(
            "[class*=synopsis], [class*=description], [class*=summary]"
        ).firstOrNull {
            it.text().trim().length >= 40 && !isInChromeContainer(it)
        }
        // v1.0.7 draw-check fix: a meta description is an SEO
        // snippet, often sliced mid-word by the site itself
        // ("…was a n..."). When it reads truncated AND the
        // page's own synopsis block is longer, the block is
        // the real synopsis — prefer it. An untruncated meta
        // keeps winning, exactly as before.
        if (meta != null && block != null &&
            isTruncatedSnippet(meta.second) &&
            block.text().trim().length > meta.second.length
        ) {
            return SelectorSynthesizer.forElement(block)
        }
        if (meta != null) return "${meta.first}@content"
        return block?.let { SelectorSynthesizer.forElement(it) }
    }

    /** A text that ends in an ellipsis cut — the shape of a
     * snippet that was sliced, not finished. Shared with the
     * declarative reader's heal. */
    fun isTruncatedSnippet(text: String): Boolean {
        val trimmed = text.trim()
        return trimmed.endsWith("...") || trimmed.endsWith("…")
    }

    /**
     * Field sanity (v1.0.5, A8 — D21): detail fields must never
     * be read out of page CHROME — carousels and sliders hold
     * OTHER books' covers, authors and blurbs (the stored
     * novelight author rule pointed into a swiper). True when
     * [element] or any ancestor is a swiper/slider/carousel
     * container.
     */
    private fun isInChromeContainer(element: Element): Boolean {
        var current: Element? = element
        while (current != null) {
            val marker = (current.className() + " " + current.id()).lowercase()
            if (CHROME_CONTAINERS.any { marker.contains(it) }) return true
            current = current.parent()
        }
        return false
    }

    private fun isChrome(element: Element): Boolean {
        val marker = (element.className() + " " + element.id()).lowercase()
        return CHROME_MARKERS.any { marker.contains(it) }
    }

    private fun anchorOf(item: Element): Element? =
        if (item.tagName() == "a") item else item.selectFirst("a[href]")

    private fun pathPrefix(url: String, segments: Int): String = runCatching {
        val path = URI(url).path ?: return ""
        path.split('/').filter { it.isNotBlank() }.take(segments).joinToString("/")
    }.getOrDefault("")

    private fun absolute(raw: String, base: String): String =
        runCatching { URI(base).resolve(raw).toString() }.getOrDefault(raw)

    const val MIN_CLUSTER = 3
    const val MIN_CONTENT_CHARS = 300
    const val MIN_READABLE_CHARS = 200
    const val PREVIEW_CHARS = 220

    /** v1.1.1: collection-segment words that name books —
     * only a TIEBREAK among equal-sized prefix groups in a
     * books-only listing derivation, never an admission rule. */
    private val BOOKISH_SEGMENTS = listOf("novel", "book", "stor", "fiction")

    private val CHAPTER_HREF = Regex(
        "(?i)(chapter|chap|ch)[-_/.]?\\d+|/\\d{2,6}\\.html?$|/\\d{2,6}/?$"
    )
    private val NEXT_TEXT = Regex(
        "(?i)^(next( chapter| page)?|›|»|>>|下一章|下一页|다음)\\s*(chapter|page|›|»)?\\s*$"
    )
    private val TOC_TEXT = Regex(
        "(?i)(table of contents|novel info|book info|details|목차|目录|目錄|章节列表)"
    )
    private val SEARCH_PARAMS = setOf("q", "query", "keyword", "keywords", "s", "search", "name")
    private val CHROME_MARKERS = listOf(
        "nav", "menu", "header", "footer", "sidebar", "comment",
        "pagination", "breadcrumb", "share", "related", "cookie"
    )
    /** Carousel/slider containers whose contents are page chrome,
     * never the book's own fields (A8). */
    private val CHROME_CONTAINERS = listOf(
        "swiper", "slider", "carousel", "owl-carousel", "slick-"
    )
    /** Empty mount points of the common JS app frameworks (A9). */
    private val JS_MOUNT_IDS = setOf("root", "app", "__next", "__nuxt", "app-root")
}
