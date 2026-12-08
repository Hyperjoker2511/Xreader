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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
    /** One line per contributing snapshot: the page labels
     * its pool with the real source names and the time each
     * source's Popular list was fetched. */
    val poolSources: List<PoolSourceLine> = emptyList(),
    /** Q8: sources are still answering — the page shows what
     * it has, labelled, and fills in automatically. */
    val fillingIn: Boolean = false,
    /** Sources that failed this round with no snapshot to
     * fall back to — named on the page, never silent. */
    val failedSources: List<String> = emptyList(),
    val followedTags: Set<String> = emptySet()
)

/** One snapshot's label line on the Recommend page. */
data class PoolSourceLine(
    val sourceName: String,
    /** The snapshot's media kind name ("TEXT" / "MANGA"). */
    val mediaKind: String,
    val fetchedAtMillis: Long,
    val bookCount: Int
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

/** "12 Nov, 14:03" — the snapshot's fetch time, plainly. */
private fun poolUpdatedLabel(fetchedAtMillis: Long): String =
    java.text.SimpleDateFormat(
        "d MMM, HH:mm", java.util.Locale.getDefault()
    ).format(java.util.Date(fetchedAtMillis))

/**
 * The compact tag door (code 139, B9): the resting page
 * carries ONE line and ONE button — never the rejected
 * 20-chip wall. The chips live inside the picker sheet the
 * button opens.
 *
 * Two wordings, one door: with no taste yet the line is the
 * page's whole no-taste state ("Follow a few tags…"); with
 * taste it names how many tags are followed and offers the
 * same picker to change them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ForYouTagDoor(
    state: ForYouUiState,
    onSetTagFollowed: (slug: String, followed: Boolean) -> Unit,
    editorial: Boolean = false,
    modifier: Modifier = Modifier
) {
    var pickerOpen by remember { mutableStateOf(false) }
    val body: @Composable () -> Unit = {
        Column(
            Modifier.padding(if (editorial) 16.dp else 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                if (state.hasTaste) {
                    "Matched to the tags you follow" +
                        (if (state.followedTags.isNotEmpty()) {
                            " (${state.followedTags.size})"
                        } else {
                            ""
                        }) + " and the tags of books you're " +
                        "reading or have finished."
                } else {
                    "Follow a few tags and this page fills " +
                        "with new books from your sources, " +
                        "matched to what you read. Nothing is " +
                        "recommended until there's something " +
                        "real to match against."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(onClick = { pickerOpen = true }) {
                Text(
                    if (state.hasTaste) {
                        "Change the tags you follow"
                    } else {
                        "Pick tags to follow"
                    }
                )
            }
        }
    }
    Column(modifier = modifier.fillMaxWidth()) {
        if (editorial) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) { body() }
        } else {
            GlassCard(modifier = Modifier.fillMaxWidth()) { body() }
        }
    }
    if (pickerOpen) {
        val sheetState = rememberModalBottomSheetState()
        ModalBottomSheet(
            onDismissRequest = { pickerOpen = false },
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
                    onClick = { pickerOpen = false },
                    modifier = Modifier.align(Alignment.End)
                ) { Text("Done") }
            }
        }
    }
}

/**
 * One area of the Recommend page (novels OR manga): its own
 * ranking, its own pool label. The area renders from its
 * side's snapshots the moment the page opens — a small
 * labelled pool instantly (source names + updated times +
 * the still-loading label while sources answer) that fills
 * in automatically as the fill-in lands (Q8).
 *
 * [sideSources] are THIS area's pool lines only (the caller
 * filters [ForYouUiState.poolSources] by media kind, the
 * same TEXT/MANGA split the Library's separation keys on).
 */
@Composable
fun ForYouArea(
    title: String,
    ranked: RankedPool,
    sideSources: List<PoolSourceLine>,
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
        // The pool label: what this area is drawn from, in
        // plain words — the sources' own names, how many
        // books their snapshots offered, and when each list
        // was fetched.
        if (sideSources.isEmpty()) {
            Text(
                if (fillingIn) {
                    "Asking your sources…"
                } else {
                    "No sources of this kind have answered yet."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Text(
                "From " + sideSources.joinToString(", ") {
                    it.sourceName
                } + " · ${ranked.poolSize} " +
                    (if (ranked.poolSize == 1) "book" else "books"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "Updated " + sideSources.joinToString(", ") {
                    "${it.sourceName} " +
                        poolUpdatedLabel(it.fetchedAtMillis)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        val best = ranked.bestMatch
        if (best == null) {
            Spacer(Modifier.height(8.dp))
            Text(
                if (fillingIn) {
                    "Looking through your sources for books " +
                        "in your tags…"
                } else if (ranked.poolSize == 0) {
                    "Your sources didn't offer anything new " +
                        "of this kind this time."
                } else {
                    "Nothing in your tags yet — new books " +
                        "land here as your sources list them."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
                        modifier = Modifier.width(104.dp)
                    )
                }
            }
        }
    }
}

/** The BEST MATCH card: big cover, the book, and the one-line
 * reason ("In your tags: …") — Kaiw's shape, Xreader's words. */
@Composable
private fun BestMatchCard(
    book: PoolBook,
    reasonTags: List<String>,
    editorial: Boolean,
    onClick: () -> Unit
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
