package app.xreader.ui.sources

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.xreader.data.foryou.PoolBook
import app.xreader.data.foryou.RankedPool
import app.xreader.data.library.TagRegistry
import app.xreader.ui.common.BookPosterCard
import app.xreader.ui.common.GlassCard

/**
 * Code 139 (Item 2 / B9): the Recommend page's pool state.
 *
 * The D1 pool machinery (persisted per-source Popular
 * snapshots, ForYouPoolService / ForYouRanker) is unchanged,
 * but the STATE SHAPE is: where Explore's section consumed
 * ONE pool filtered by the shared Novels | Manga side, the
 * Recommend page carries novels and manga at the same time,
 * in separate areas — so the view model ranks the same
 * snapshots TWICE (side = TEXT and side = MANGA) and this
 * state carries both rankings. Neither ranking is a filter
 * of the other: each has its own pool size, best match and
 * tag rows, computed independently by the ranker.
 */
data class ForYouUiState(
    /** Snapshots have been read from disk at least once. */
    val started: Boolean = false,
    /** The reader follows tags, or has tagged Reading /
     * Completed books — the only honest basis for a pick. */
    val hasTaste: Boolean = false,
    /** The novels ranking (snapshots whose mediaKind is TEXT). */
    val novels: RankedPool = RankedPool(),
    /** The manga ranking (snapshots whose mediaKind is MANGA). */
    val manga: RankedPool = RankedPool(),
    /** Code 140 (2c): how many TEXT snapshots are on disk —
     * the novels area's snapshot-presence signal for its
     * empty-side wording (a count of snapshots, NOT the
     * post-exclusion poolSize, which would lie). */
    val novelsSnapshotCount: Int = 0,
    /** Code 140 (2c): how many MANGA snapshots are on disk —
     * the manga pool area's snapshot-presence signal. */
    val mangaSnapshotCount: Int = 0,
    /** Code 140 (2b): the AniList manga picks' display state
     * (picks already library-filtered at display time). */
    val aniListManga: AniListMangaUiState = AniListMangaUiState(),
    /** Q8: sources are still answering — the page shows what
     * it has, labelled, and fills in automatically. */
    val fillingIn: Boolean = false,
    /** Sources that failed this round with no snapshot to
     * fall back to — named on the page, never silent. */
    val failedSources: List<String> = emptyList(),
    val followedTags: Set<String> = emptySet()
)

/** Code 140 (2b): the AniList manga area's status, as the
 * Recommend page's Manga side renders it. */
enum class AniListMangaStatus {
    IDLE, LOADING, READY, NO_TASTE, FAILED
}

/** Code 140 (2b): the AniList picks as the page shows them —
 * [picks] have already been filtered through
 * ForYouRanker.isInLibrary against the live library index
 * (display-time exclusion), so a book the reader just added
 * disappears without waiting for the service's cache. */
data class AniListMangaUiState(
    val status: AniListMangaStatus = AniListMangaStatus.IDLE,
    val picks: List<PoolBook> = emptyList()
)

/** The tag picker's chips: the registry's genre family plus
 * its best-known story shapes — real tags, followable in
 * place. (D1's list, unchanged; what changed in code 139 is
 * WHERE they live: inside the picker sheet, never as a wall
 * on the resting page.) */
private val PICKER_TAGS: List<String> = listOf(
    "action", "adventure", "comedy", "drama", "fantasy",
    "historical", "horror", "martial-arts", "mystery",
    "romance", "sci-fi", "wuxia", "xianxia", "xuanhuan",
    "cultivation", "reincarnation", "transmigration",
    "time-travel", "apocalypse", "revenge"
)

/**
 * Code 141 (2d): the tag picker sheet, extracted from the
 * old ForYouTagDoor — whose resting paragraph + button are
 * DELETED from the page (the Recommend header's tags icon
 * opens this sheet instead; the no-taste explainer died
 * with the door, and 2b's never-empty ranking makes its
 * claim false anyway). The sheet content is unchanged:
 * PICKER_TAGS chips with follow toggles and a Done button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagPickerSheet(
    state: ForYouUiState,
    onSetTagFollowed: (slug: String, followed: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "Tags you follow",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                "Recommendations match these tags — and " +
                    "the tags of books you're reading or " +
                    "have finished.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme
                    .onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement =
                    Arrangement.spacedBy(8.dp),
                verticalArrangement =
                    Arrangement.spacedBy(4.dp)
            ) {
                PICKER_TAGS.forEach { slug ->
                    val followed = slug in state.followedTags
                    FilterChip(
                        selected = followed,
                        onClick = {
                            onSetTagFollowed(slug, !followed)
                        },
                        label = {
                            Text(
                                TagRegistry.displayFor(slug) +
                                    if (followed) " ✓" else ""
                            )
                        }
                    )
                }
            }
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.End)
            ) { Text("Done") }
        }
    }
}

/**
 * One area of the Recommend page (novels OR manga): its own
 * ranking from its own side's snapshots. The area renders
 * from its side's snapshots the moment the page opens — the
 * covers that have arrived plus the "Still filling in…"
 * label beside the title while sources answer (Q8) — and
 * fills in automatically as the fill-in lands. Code 140
 * (2c): no source list and no timestamps are shown anywhere
 * in the area; the only presence signal is [snapshotCount].
 *
 * [snapshotCount] is THIS side's snapshot-presence count
 * (snapshots per media kind, from [ForYouUiState]) — it
 * drives the empty-side wording below. [RankedPool.poolSize]
 * never drives that wording: it is post-exclusion and would
 * claim no source answered when every offered book is
 * already in the library.
 */
@Composable
fun ForYouArea(
    title: String,
    ranked: RankedPool,
    snapshotCount: Int,
    fillingIn: Boolean,
    onOpenBook: (PoolBook) -> Unit,
    editorial: Boolean = false,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f)
            )
            if (fillingIn) {
                Text(
                    "Still filling in…",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        if (snapshotCount == 0) {
            Text(
                if (fillingIn) {
                    "Asking your sources…"
                } else {
                    "No sources of this kind have answered yet."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        val best = ranked.bestMatch
        if (best == null) {
            // Code 141 (2b): the "Nothing in your tags yet…"
            // and "Your sources didn't offer anything new…"
            // sentences are DELETED — with candidates present
            // the ranker's fallback ranking always yields a
            // best match, so a null best means the side's
            // pool is genuinely empty and the snapshotCount
            // wording above is the area's only empty text.
            return@Column
        }
        Spacer(Modifier.height(10.dp))
        BestMatchCard(
            book = best,
            reasonTags = ranked.bestMatchTags,
            editorial = editorial,
            onClick = { onOpenBook(best) }
        )
        // The best match leads; the rows carry the rest (the
        // same book never appears twice in the area).
        ranked.rowsByTag.forEach { row ->
            val books = row.books.filter {
                it.identityKey != best.identityKey
            }
            if (books.isEmpty()) return@forEach
            Spacer(Modifier.height(14.dp))
            Text(
                row.display,
                style = MaterialTheme.typography.titleSmall
            )
            Spacer(Modifier.height(6.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(books, key = { it.identityKey }) { book ->
                    BookPosterCard(
                        title = book.title,
                        author = book.author
                            ?.takeIf { it.isNotBlank() },
                        coverModel = book.coverUrl
                            ?.takeIf { it.isNotBlank() },
                        metaLine = book.sourceName,
                        onClick = { onOpenBook(book) },
                        // Code 141 (2a): Kaiw proportions —
                        // row posters are 150dp wide.
                        modifier = Modifier.width(150.dp)
                    )
                }
            }
        }
    }
}

/** The BEST MATCH card: big cover, the book, and the one-line
 * reason ("In your tags: …") — Kaiw's shape, Xreader's words.
 * Code 141 (C6): public so the Recommend page's AniList area
 * renders its first pick in this same shape, with
 * [reasonText] as its reason line ("AniList · matched to
 * your sources") instead of a tags line. */
@Composable
fun BestMatchCard(
    book: PoolBook,
    reasonTags: List<String>,
    editorial: Boolean,
    onClick: () -> Unit,
    reasonText: String? = null
) {
    val body: @Composable () -> Unit = {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            BookPosterCard(
                title = book.title,
                author = null,
                coverModel = book.coverUrl
                    ?.takeIf { it.isNotBlank() },
                metaLine = null,
                onClick = onClick,
                modifier = Modifier.width(92.dp)
            )
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    "BEST MATCH",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    book.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                book.author?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme
                            .onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    book.sourceName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme
                        .colorScheme.onSurfaceVariant
                )
                if (reasonTags.isNotEmpty()) {
                    Text(
                        "In your tags: " +
                            reasonTags.joinToString(", "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else if (reasonText != null) {
                    Text(
                        reasonText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
    if (editorial) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) { body() }
    } else {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            onClick = onClick,
            contentPadding = androidx.compose.foundation.layout
                .PaddingValues(4.dp)
        ) { body() }
    }
}
