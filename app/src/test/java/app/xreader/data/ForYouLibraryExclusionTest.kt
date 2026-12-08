package app.xreader.data

import app.xreader.data.db.Book
import app.xreader.data.db.SourceType
import app.xreader.data.extension.MediaKind
import app.xreader.data.extension.SourceBookIds
import app.xreader.data.foryou.ForYouRanker
import app.xreader.data.foryou.PoolBook
import app.xreader.data.foryou.RankedPool
import app.xreader.data.foryou.SnapshotBook
import app.xreader.data.foryou.SourceSnapshot
import app.xreader.data.foryou.TagRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Code 141 (§2e, as corrected by C10/C11): library books
 * NEVER render as recommendations — any status, either
 * side. The fixture library holds:
 *
 *  - a same-source identity hit (the source's own remote
 *    id, C-19's primary key);
 *  - a cross-source same-work (same title + author on
 *    another source);
 *  - a cross-source name-order-swapped author ("John
 *    Smith" held, "Smith John" offered) — MUST exclude
 *    (C10's token-set rule);
 *  - a same-title short-author substring pair ("Li" held,
 *    "Lin Wei" offered) — must NOT exclude (C10's ≥4-char
 *    containment guard);
 *  - an ordinary inLibrary = true book of no particular
 *    status (exclusion's status-blindness is a construction
 *    fact: buildLibraryIndex takes no status input — C11);
 *  - a CJK title pair whose normalised titles are both
 *    empty — must NOT collide on the shared "" key.
 *
 * Assertions run through rank() on BOTH sides (novels via
 * the taste path, manga via the 2b fallback path) and
 * through the pure display-time filter
 * RankedPool.excludingLibrary (C11).
 *
 * NOTE (per the code-141 plan): this test joins the tree
 * while the full suite cannot compile for a pre-existing,
 * unrelated reason (stale Readium files) — it is written to
 * the tree's standard and labelled UNRUN until the hygiene
 * cleanup lets the suite run.
 */
class ForYouLibraryExclusionTest {

    private fun libraryBook(
        id: Long,
        title: String,
        author: String,
        extensionId: Long,
        sourceId: String,
        remoteId: String
    ): Book = Book(
        id = id,
        title = title,
        author = author,
        sourceType = SourceType.EXTENSION,
        extensionId = extensionId,
        remoteId = SourceBookIds.encode(sourceId, remoteId),
        addedAt = 0L,
        updatedAt = 0L,
        inLibrary = true
    )

    private val libraryBooks = listOf(
        // Same-source identity hit.
        libraryBook(1, "Identity Novel", "Someone", 1L, "src-a", "book-1"),
        // Cross-source same-work.
        libraryBook(2, "Cross Work", "Jane Doe", 1L, "src-a", "book-2"),
        // Name-order-swapped author pair (held form).
        libraryBook(3, "Swapped Tale", "John Smith", 1L, "src-a", "book-3"),
        // Short-author substring pair (held form).
        libraryBook(4, "Substring Story", "Li", 1L, "src-a", "book-4"),
        // An ordinary inLibrary book, no particular status.
        libraryBook(5, "Held Regardless", "Alex Ray", 1L, "src-a", "book-5"),
        // CJK title — normalises to "".
        libraryBook(6, "剑来", "烽火戏诸侯", 1L, "src-a", "book-6"),
        // Manga identity + swapped-author pair (held forms).
        libraryBook(7, "Blade Song", "Ken Watanabe", 2L, "manga-a", "m-1")
    )

    private val libraryIndex = ForYouRanker.buildLibraryIndex(libraryBooks)

    private fun snapshotBook(
        remoteId: String,
        title: String,
        author: String?,
        tags: List<String> = listOf("fantasy")
    ) = SnapshotBook(
        remoteId = remoteId,
        title = title,
        author = author,
        tagSlugs = tags
    )

    private val novelSnapshots = listOf(
        SourceSnapshot(
            extensionId = 1L,
            sourceId = "src-a",
            sourceName = "Source A",
            mediaKind = MediaKind.TEXT.name,
            fetchedAtMillis = 0L,
            books = listOf(
                // The identity hit itself, offered by its
                // own source under its own remote id.
                snapshotBook("book-1", "Identity Novel", "Someone")
            )
        ),
        SourceSnapshot(
            extensionId = 9L,
            sourceId = "src-b",
            sourceName = "Source B",
            mediaKind = MediaKind.TEXT.name,
            fetchedAtMillis = 0L,
            books = listOf(
                snapshotBook("b-2", "Cross Work", "Jane Doe"),
                snapshotBook("b-3", "Swapped Tale", "Smith John"),
                snapshotBook("b-4", "Substring Story", "Lin Wei"),
                snapshotBook("b-5", "Held Regardless", "Alex Ray"),
                // A DIFFERENT CJK work — both titles
                // normalise to "", which must not collide.
                snapshotBook("b-6", "雪中悍刀行", "烽火戏诸侯"),
                snapshotBook("b-7", "Free Book", "New Writer")
            )
        )
    )

    private val mangaSnapshots = listOf(
        SourceSnapshot(
            extensionId = 2L,
            sourceId = "manga-a",
            sourceName = "Manga A",
            mediaKind = MediaKind.MANGA.name,
            fetchedAtMillis = 0L,
            books = listOf(
                snapshotBook("m-1", "Blade Song", "Ken Watanabe")
            )
        ),
        SourceSnapshot(
            extensionId = 8L,
            sourceId = "manga-b",
            sourceName = "Manga B",
            mediaKind = MediaKind.MANGA.name,
            fetchedAtMillis = 0L,
            books = listOf(
                snapshotBook("mb-1", "Blade Song", "Watanabe Ken"),
                snapshotBook("mb-2", "Fresh Manga", "New Artist")
            )
        )
    )

    /** Every book a ranked pool would render: hero + rows. */
    private fun renderedTitles(pool: RankedPool): Set<String> =
        (listOfNotNull(pool.bestMatch) +
            pool.rowsByTag.flatMap { it.books })
            .map { it.title }
            .toSet()

    @Test
    fun rankNovelsExcludesEveryLibraryTitle() {
        val ranked = ForYouRanker.rank(
            snapshots = novelSnapshots,
            taste = setOf("fantasy"),
            library = libraryIndex,
            side = MediaKind.TEXT
        )
        val rendered = renderedTitles(ranked)
        assertFalse("Identity Novel" in rendered)
        assertFalse("Cross Work" in rendered)
        assertFalse("Swapped Tale" in rendered)
        assertFalse("Held Regardless" in rendered)
        // The must-NOT-exclude pair survives.
        assertTrue("Substring Story" in rendered)
        assertTrue("雪中悍刀行" in rendered)
        assertTrue("Free Book" in rendered)
    }

    @Test
    fun rankMangaFallbackExcludesEveryLibraryTitle() {
        // Empty taste exercises the 2b fallback ranking —
        // the fallback row is a render path too, and the
        // exclusion binds it exactly the same.
        val ranked = ForYouRanker.rank(
            snapshots = mangaSnapshots,
            taste = emptySet(),
            library = libraryIndex,
            side = MediaKind.MANGA
        )
        assertTrue(ranked.fallback)
        val rendered = renderedTitles(ranked)
        assertFalse("Blade Song" in rendered)
        assertTrue("Fresh Manga" in rendered)
    }

    @Test
    fun isInLibraryC10AuthorRules() {
        fun candidate(title: String, author: String?) = PoolBook(
            extensionId = 9L,
            sourceId = "src-b",
            sourceName = "Source B",
            remoteId = "x",
            title = title,
            author = author
        )
        // Name-order swap: token-set equality excludes.
        assertTrue(
            ForYouRanker.isInLibrary(
                candidate("Swapped Tale", "Smith John"), libraryIndex
            )
        )
        // Short-author substring: "li" ⊄ "lin wei" — the
        // shorter side is under 4 chars, so no exclusion.
        assertFalse(
            ForYouRanker.isInLibrary(
                candidate("Substring Story", "Lin Wei"), libraryIndex
            )
        )
        // CJK pair: both normalised titles are "" — no
        // collision, no exclusion.
        assertFalse(
            ForYouRanker.isInLibrary(
                candidate("雪中悍刀行", "烽火戏诸侯"), libraryIndex
            )
        )
    }

    @Test
    fun excludingLibraryFiltersBestAndRowsAndPromotes() {
        val held = PoolBook(
            extensionId = 9L,
            sourceId = "src-b",
            sourceName = "Source B",
            remoteId = "b-3",
            title = "Swapped Tale",
            author = "Smith John",
            tagSlugs = setOf("fantasy"),
            matchedTags = listOf("fantasy")
        )
        val survivor = PoolBook(
            extensionId = 9L,
            sourceId = "src-b",
            sourceName = "Source B",
            remoteId = "b-7",
            title = "Free Book",
            author = "New Writer",
            tagSlugs = setOf("fantasy"),
            matchedTags = listOf("fantasy")
        )
        val pool = RankedPool(
            poolSize = 42,
            sourceCount = 3,
            bestMatch = held,
            bestMatchTags = listOf("Fantasy"),
            rowsByTag = listOf(
                TagRow(
                    slug = "fantasy",
                    display = "Fantasy",
                    books = listOf(held, survivor)
                )
            )
        )
        val filtered = with(ForYouRanker) {
            pool.excludingLibrary(libraryIndex)
        }
        // The excluded best is replaced by the first
        // surviving row book, its tags recomputed.
        assertEquals("Free Book", filtered.bestMatch?.title)
        assertEquals(listOf("Fantasy"), filtered.bestMatchTags)
        assertEquals(setOf("Free Book"), renderedTitles(filtered))
        // Pool statistics are not render lists — untouched.
        assertEquals(42, filtered.poolSize)
        assertEquals(3, filtered.sourceCount)
    }
}
