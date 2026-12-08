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
    val rowsByTag: List<TagRow> = emptyList()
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
    val works: List<Pair<String, String>> = emptyList()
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
            works = members.map { it.title to it.author }
        )
    }

    /** C-19's order: the source's own remote identity first
     * (full triple, then the twin-proof site key), WorkMatcher
     * (title AND author) only as the cross-source fallback. */
    fun isInLibrary(book: PoolBook, library: LibraryIndex): Boolean {
        if (book.identityKey in library.identityKeys) return true
        if (book.siteKey in library.siteKeys) return true
        return library.works.any { (title, author) ->
            WorkMatcher.sameWork(
                book.title, book.author.orEmpty(), title, author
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
     * Books with no tag evidence stay in the pool count but
     * cannot rank — nothing is invented for them.
     */
    fun rank(
        snapshots: List<SourceSnapshot>,
        taste: Set<String>,
        library: LibraryIndex,
        side: MediaKind?
    ): RankedPool {
        val candidates = snapshots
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
        if (taste.isEmpty()) {
            return RankedPool(
                poolSize = candidates.size,
                sourceCount = candidates
                    .map { it.extensionId to it.sourceId }
                    .distinct().size
            )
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
        return RankedPool(
            poolSize = candidates.size,
            sourceCount = candidates
                .map { it.extensionId to it.sourceId }
                .distinct().size,
            bestMatch = best,
            bestMatchTags = best?.matchedTags
                ?.map { TagRegistry.displayFor(it) }
                ?: emptyList(),
            rowsByTag = rows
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

    const val MAX_PER_ROW = 12
    const val MAX_FOR_BOOK = 24
}
