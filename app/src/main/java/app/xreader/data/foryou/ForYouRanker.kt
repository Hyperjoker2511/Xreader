package app.xreader.data.foryou

import app.xreader.data.db.Book
import app.xreader.data.db.SourceType
import app.xreader.data.extension.MediaKind
import app.xreader.data.extension.SourceBookIds
import app.xreader.data.extension.WorkMatcher
import app.xreader.data.library.TagRegistry
import app.xreader.extensionapi.SourceBook

/**
 * D1 (Dec-7 update): one pool book — a catalogue book from an
 * installed source's Popular snapshot, with the identity the
 * exclusion rule keys on and the tag evidence ranking uses.
 */
data class PoolBook(
    val extensionId: Long,
    val sourceId: String,
    val sourceName: String,
    /** The source's own id for the book (usually its URL). */
    val remoteId: String,
    val title: String,
    val author: String? = null,
    val coverUrl: String? = null,
    val kind: String? = null,
    val tagSlugs: Set<String> = emptySet(),
    /** Taste tags (slugs) this book matched, most-relevant
     * first — the BEST MATCH reason line reads these. */
    val matchedTags: List<String> = emptyList()
) {
    /** The full remote identity: extension row + source + the
     * source's own book id (C-19's primary exclusion key). */
    val identityKey: String get() = "$extensionId|$sourceId|$remoteId"

    /** The twin-proof identity: source + the source's own book
     * id, without the extension row (a site installed twice —
     * bundled + user-added — is the same book on the same site). */
    val siteKey: String get() = "$sourceId|$remoteId"

    fun toSourceBook(): SourceBook = SourceBook(
        id = remoteId,
        title = title,
        author = author,
        coverUrl = coverUrl,
        kind = kind
    )
}

/** One "In your tags" row: a taste tag and its ranked books. */
data class TagRow(
    val slug: String,
    val display: String,
    val books: List<PoolBook>
)

/** The ranked Explore pool (D1.1/D1.2). */
data class RankedPool(
    /** Non-library books the snapshots offered (post-exclusion). */
    val poolSize: Int = 0,
    /** Sources whose snapshots contributed at least one book. */
    val sourceCount: Int = 0,
    val bestMatch: PoolBook? = null,
    /** Display names of the tags the best match matched. */
    val bestMatchTags: List<String> = emptyList(),
    val rowsByTag: List<TagRow> = emptyList(),
    /** Code 141 (2b): true ONLY for the never-empty fallback
     * ranking (no taste match, candidates present) — the page
     * words its pool line from this, and the hero claims no
     * tag reason for a fallback pool. */
    val fallback: Boolean = false
)

/**
 * The library side of exclusion (C-19): remote identities
 * FIRST, work matching only as the cross-source fallback.
 *
 * Why identity first: [WorkMatcher.normaliseTitle] deletes
 * every character outside [a-z0-9 ] — a Korean or Chinese title
 * normalises to the EMPTY string, and sameWork returns false
 * on empty. Keyed on titles alone, CJK library books would
 * both leak into the pool (title variants) and wrongly
 * suppress unrelated CJK books (the shared "" key). The
 * source's own remote identity has no such hole: a library
 * row's stored remoteId IS the source's id for that book
 * (SourceBookIds-encoded "sourceId|bookRemoteId"), decoded
 * here back into the same key the snapshot carries.
 */
data class LibraryIndex(
    val identityKeys: Set<String> = emptySet(),
    val siteKeys: Set<String> = emptySet(),
    /** (title, author) of library members — the sameWork
     * fallback for a work the user holds from ANOTHER source. */
    val works: List<Pair<String, String>> = emptyList(),
    /** Code 142 (Item 1b): [works] PRE-NORMALISED once at
     * build time — (normalised title, normalised author)
     * per member, from the SAME members list as [works].
     * [isInLibrary] consumes ONLY these pairs for its
     * title/author checks, so a ranking pass normalises
     * each candidate once instead of re-normalising every
     * library work for every candidate. */
    val normalisedWorks: List<Pair<String, String>> = emptyList()
)

object ForYouRanker {

    fun buildLibraryIndex(books: List<Book>): LibraryIndex {
        val members = books.filter { it.inLibrary }
        val triples = HashSet<String>()
        val pairs = HashSet<String>()
        for (book in members) {
            if (book.sourceType != SourceType.EXTENSION) continue
            val (sourceId, remoteId) = SourceBookIds
                .decode(book.remoteId) ?: continue
            pairs += "$sourceId|$remoteId"
            val extId = book.extensionId ?: continue
            triples += "$extId|$sourceId|$remoteId"
        }
        return LibraryIndex(
            identityKeys = triples,
            siteKeys = pairs,
            works = members.map { it.title to it.author },
            normalisedWorks = members.map { book ->
                WorkMatcher.normaliseTitle(book.title) to
                    WorkMatcher.normaliseAuthor(book.author)
            }
        )
    }

    /** C-19's order: the source's own remote identity first
     * (full triple, then the twin-proof site key), WorkMatcher
     * (title AND author) only as the cross-source fallback.
     *
     * Code 141 (C10): the cross-source fallback is
     * strengthened for differing NON-BLANK authors (sameWork
     * already treats a blank author as compatible; its hole
     * was variant author strings). After the identity checks,
     * a candidate is library when its normalised title is
     * NON-EMPTY and equals a library work's normalised title
     * AND the authors are compatible: sameWork's author test
     * (blank or equal), OR author token-set equality
     * (order-insensitive — "smith john" ≡ "john smith"), OR
     * containment of one normalised author in the other when
     * the shorter is ≥ 4 chars (the "li" ⊄ "lin wei" guard).
     * The non-empty title guard keeps two distinct CJK works
     * from colliding on the shared "" normalisation. */
    fun isInLibrary(book: PoolBook, library: LibraryIndex): Boolean {
        if (book.identityKey in library.identityKeys) return true
        if (book.siteKey in library.siteKeys) return true
        // Code 142 (Item 1b): the candidate's own title/author
        // are normalised ONCE here; every library-side check
        // below consumes the index's PRECOMPUTED normalised
        // pairs — no per-call normalisation of library works.
        // The empty-normalised-title guard (CJK titles
        // normalise to "") applies to BOTH checks, exactly
        // as sameWork's own guard did.
        val candidateTitle = WorkMatcher.normaliseTitle(book.title)
        if (candidateTitle.isEmpty()) return false
        val candidateAuthor =
            WorkMatcher.normaliseAuthor(book.author.orEmpty())
        // The sameWork-equivalent check, as a pure function
        // of the precomputed pairs: normalised titles equal
        // (non-empty, above) AND either normalised author
        // empty or the authors equal.
        if (library.normalisedWorks.any { (title, author) ->
                title == candidateTitle &&
                    (candidateAuthor.isEmpty() ||
                        author.isEmpty() ||
                        candidateAuthor == author)
            }
        ) {
            return true
        }
        // The C10 strengthened check over the same pairs.
        return library.normalisedWorks.any { (title, author) ->
            title == candidateTitle &&
                authorsCompatible(candidateAuthor, author)
        }
    }

    /** Code 141 (C10): author compatibility beyond sameWork's
     * blank-or-equal test — token-set equality, or containment
     * with the ≥ 4-char shorter-side guard. Both inputs are
     * already normalised ([WorkMatcher.normaliseAuthor]). */
    private fun authorsCompatible(a: String, b: String): Boolean {
        if (a.isEmpty() || b.isEmpty() || a == b) return true
        val aTokens = a.split(" ").filter { it.isNotEmpty() }.toSet()
        val bTokens = b.split(" ").filter { it.isNotEmpty() }.toSet()
        if (aTokens.isNotEmpty() && aTokens == bTokens) return true
        val shorter = minOf(a.length, b.length)
        return shorter >= 4 && (a.contains(b) || b.contains(a))
    }

    /**
     * Code 141 (C11): the display-time library exclusion, as a
     * pure function of the pool and the library index — the
     * Recommend state builder applies it to BOTH ranked pools
     * so exclusion is a property of the state the page
     * renders, not only of the rank call. Filters [bestMatch]
     * and every row's books through [isInLibrary]; when the
     * best match is excluded, the first surviving row book is
     * promoted to bestMatch (its reason tags recomputed from
     * its own matchedTags). Rows left empty are dropped.
     * [RankedPool.poolSize] and [RankedPool.sourceCount] are
     * pool statistics, not render lists — left untouched.
     */
    fun RankedPool.excludingLibrary(
        library: LibraryIndex
    ): RankedPool {
        val filteredRows = rowsByTag
            .map { row ->
                row.copy(
                    books = row.books.filter {
                        !isInLibrary(it, library)
                    }
                )
            }
            .filter { it.books.isNotEmpty() }
        val survivingBest = bestMatch?.takeIf {
            !isInLibrary(it, library)
        }
        if (survivingBest != null) {
            return copy(rowsByTag = filteredRows)
        }
        val promoted = filteredRows.firstOrNull()?.books?.firstOrNull()
        return if (promoted == null) {
            copy(
                bestMatch = null,
                bestMatchTags = emptyList(),
                rowsByTag = filteredRows
            )
        } else {
            copy(
                bestMatch = promoted,
                bestMatchTags = promoted.matchedTags
                    .map { TagRegistry.displayFor(it) },
                rowsByTag = filteredRows
            )
        }
    }

    private fun PoolBook.withMatches(taste: Set<String>): PoolBook =
        copy(matchedTags = tagSlugs.intersect(taste).sorted())

    /**
     * The Explore ranking (D1.3): tag overlap with the taste
     * set (followed tags + tags of Reading/Completed books),
     * most-overlap first. [side] filters by the SOURCE's media
     * kind (Explore's Novels | Manga switch); null = both.
     * Code 141 (2b): when the taste ranking yields no best
     * match (empty taste, or no candidate's tags intersect
     * it) the side falls back to [fallbackPool] — books with
     * no tag evidence rank there by source interleave, with
     * no tag reason invented for them.
     */
    fun rank(
        snapshots: List<SourceSnapshot>,
        taste: Set<String>,
        library: LibraryIndex,
        side: MediaKind?
    ): RankedPool {
        val candidates = snapshots
            // Code 142 (Item 3, correction 4): the taste
            // ranking consumes POPULAR snapshots ONLY — the
            // LATEST snapshots feed the Novels feed in the
            // state builder and must never pollute this
            // ranking (their tag-less entries could shadow
            // enriched POPULAR copies under distinctBy).
            .filter { snapshot -> snapshot.listing == "POPULAR" }
            .filter { snapshot ->
                side == null ||
                    snapshot.mediaKind == side.name
            }
            .flatMap { snapshot ->
                snapshot.books.map { book ->
                    PoolBook(
                        extensionId = snapshot.extensionId,
                        sourceId = snapshot.sourceId,
                        sourceName = snapshot.sourceName,
                        remoteId = book.remoteId,
                        title = book.title,
                        author = book.author,
                        coverUrl = book.coverUrl,
                        kind = book.kind,
                        tagSlugs = book.tagSlugs.toSet()
                    )
                }
            }
            .distinctBy { it.siteKey }
            .filter { !isInLibrary(it, library) }
        val poolSize = candidates.size
        val sourceCount = candidates
            .map { it.extensionId to it.sourceId }
            .distinct().size
        if (taste.isEmpty()) {
            // Code 141 (2b): no taste is no longer an empty
            // page — the fallback ranking carries the side
            // whenever candidates exist.
            return fallbackPool(candidates, poolSize, sourceCount)
        }
        val ranked = candidates
            .map { it.withMatches(taste) }
            .filter { it.matchedTags.isNotEmpty() }
            .sortedWith(
                compareByDescending<PoolBook> { it.matchedTags.size }
                    .thenBy { it.sourceName.lowercase() }
                    .thenBy { it.title.lowercase() }
            )
        val rows = taste
            .map { slug ->
                TagRow(
                    slug = slug,
                    display = TagRegistry.displayFor(slug),
                    books = ranked
                        .filter { slug in it.matchedTags }
                        .take(MAX_PER_ROW)
                )
            }
            .filter { it.books.isNotEmpty() }
            .sortedByDescending { it.books.size }
        val best = ranked.firstOrNull()
        if (best == null) {
            // Code 141 (2b): taste exists but no candidate
            // matched it — the side still renders, from the
            // fallback ranking, whenever candidates exist.
            return fallbackPool(candidates, poolSize, sourceCount)
        }
        return RankedPool(
            poolSize = poolSize,
            sourceCount = sourceCount,
            bestMatch = best,
            bestMatchTags = best.matchedTags
                .map { TagRegistry.displayFor(it) },
            rowsByTag = rows
        )
    }

    /**
     * Code 141 (2b): the never-empty fallback ranking. Order:
     * candidates interleaved round-robin across sources
     * (sources ordered by sourceName, each source's books by
     * title) so one source cannot fill the row; deterministic
     * for a given candidate set. The result is ONE row
     * ("From your sources") carrying the top [MAX_PER_ROW]
     * candidates in fallback order, the first of them as the
     * best match, NO tag reason claimed (bestMatchTags empty),
     * and [RankedPool.fallback] set — the only place it is.
     * With no candidates the pool is honestly empty and
     * fallback stays false.
     */
    private fun fallbackPool(
        candidates: List<PoolBook>,
        poolSize: Int,
        sourceCount: Int
    ): RankedPool {
        if (candidates.isEmpty()) {
            return RankedPool(
                poolSize = poolSize,
                sourceCount = sourceCount
            )
        }
        val bySource = candidates
            .groupBy { it.sourceName }
            .entries
            .sortedBy { it.key.lowercase() }
            .map { (_, books) ->
                ArrayDeque(
                    books.sortedBy { it.title.lowercase() }
                )
            }
        val ordered = ArrayList<PoolBook>(candidates.size)
        var remaining = candidates.size
        while (remaining > 0) {
            for (queue in bySource) {
                val next = queue.removeFirstOrNull() ?: continue
                ordered += next
                remaining--
            }
        }
        return RankedPool(
            poolSize = poolSize,
            sourceCount = sourceCount,
            bestMatch = ordered.first(),
            bestMatchTags = emptyList(),
            rowsByTag = listOf(
                TagRow(
                    slug = "",
                    display = "From your sources",
                    books = ordered.take(MAX_PER_ROW)
                )
            ),
            fallback = true
        )
    }

    /**
     * The book page's For You pool (D4): books from the SAME
     * source as [book], plus books sharing this book's tags,
     * from the same snapshots — same-source first, then most
     * shared tags. The book itself and library books are
     * excluded by the same C-19 rule.
     */
    fun forBook(
        snapshots: List<SourceSnapshot>,
        book: Book,
        bookTags: Set<String>,
        library: LibraryIndex
    ): List<PoolBook> {
        val own = SourceBookIds.decode(book.remoteId)
        val ownSiteKey = own?.let { (sourceId, remoteId) ->
            "$sourceId|$remoteId"
        }
        val ownSourceId = own?.first
        return snapshots
            // Code 142 (Item 3, correction 4): POPULAR
            // snapshots only, as in [rank] — the book page's
            // For You is a phone-proven surface and its
            // inputs do not change with the LATEST feed.
            .filter { snapshot -> snapshot.listing == "POPULAR" }
            .flatMap { snapshot ->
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
            .distinctBy { it.siteKey }
            .filter { it.siteKey != ownSiteKey }
            .filter { !isInLibrary(it, library) }
            .map { candidate ->
                candidate.copy(
                    matchedTags = candidate.tagSlugs
                        .intersect(bookTags).sorted()
                )
            }
            .filter { candidate ->
                candidate.sourceId == ownSourceId ||
                    candidate.matchedTags.isNotEmpty()
            }
            .sortedWith(
                compareByDescending<PoolBook> {
                    if (it.sourceId == ownSourceId) 1 else 0
                }
                    .thenByDescending { it.matchedTags.size }
                    .thenBy { it.title.lowercase() }
            )
            .take(MAX_FOR_BOOK)
    }

    /**
     * Code 143 (A2, Goldfish BK-2 + C-A2): the book page's
     * For You FALLBACK — used only when [forBook]'s primary
     * (same-source / shared-tag) result is empty or thinner
     * than 3 posters. It is the standard side ranking
     * ([rank]) with the book's own tags as the taste set and
     * the side pinned to the BOOK's kind, extracted as
     * bestMatch + flattened tag rows, deduped by siteKey,
     * capped at [MAX_FOR_BOOK], with the book's own
     * exclusion re-applied (rank's candidates can contain
     * the book itself when it sits in a snapshot). These
     * books are NOT claimed to be "more like this": both
     * book pages render them under their own plain label,
     * "From your sources" — the code-141 fallbackPool
     * honesty pattern (its row already carries exactly that
     * display name). When the book has no tags, [rank]
     * itself falls back to the interleave pool, so a
     * local-file book with no tags still gets real posters.
     */
    fun forBookFallback(
        snapshots: List<SourceSnapshot>,
        book: Book,
        bookTags: Set<String>,
        library: LibraryIndex,
        side: MediaKind?
    ): List<PoolBook> {
        val ranked = rank(
            snapshots = snapshots,
            taste = bookTags,
            library = library,
            side = side
        )
        val own = SourceBookIds.decode(book.remoteId)
        val ownSiteKey = own?.let { (sourceId, remoteId) ->
            "$sourceId|$remoteId"
        }
        val ordered = ArrayList<PoolBook>()
        ranked.bestMatch?.let { ordered += it }
        for (row in ranked.rowsByTag) {
            ordered += row.books
        }
        return ordered
            .distinctBy { it.siteKey }
            .filter { it.siteKey != ownSiteKey }
            .take(MAX_FOR_BOOK)
    }

    const val MAX_PER_ROW = 12
    const val MAX_FOR_BOOK = 24
}
