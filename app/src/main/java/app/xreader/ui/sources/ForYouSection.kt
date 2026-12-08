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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
 * D1 (Dec-7 update): Explore's For You state — the ranked
 * local pool (see ForYouPoolService / ForYouRanker) plus the
 * fill-in progress the section labels itself with (Q8).
 */
data class ForYouUiState(
    /** Snapshots have been read from disk at least once. */
    val started: Boolean = false,
    /** The reader follows tags, or has tagged Reading /
     * Completed books — the only honest basis for a pick. */
    val hasTaste: Boolean = false,
    val ranked: RankedPool = RankedPool(),
    /** Q8: sources are still answering — the section shows
     * what it has, labelled, and fills in automatically. */
    val fillingIn: Boolean = false,
    /** Sources that failed this round with no snapshot to
     * fall back to — named in the section, never silent. */
    val failedSources: List<String> = emptyList(),
    val followedTags: Set<String> = emptySet()
)

/** The follow-tags door's chips: the registry's genre family
 * plus its best-known story shapes — real tags, followable
 * in place. */
private val DOOR_TAGS: List<String> = listOf(
    "action", "adventure", "comedy", "drama", "fantasy",
    "historical", "horror", "martial-arts", "mystery",
    "romance", "sci-fi", "wuxia", "xianxia", "xuanhuan",
    "cultivation", "reincarnation", "transmigration",
    "time-travel", "apocalypse", "revenge"
)

/**
 * The Explore For You section (D1.1–D1.3), in both faces:
 * a header naming the real pool, a BEST MATCH card with its
 * one-line reason, then "In your tags" poster rows grouped
 * by tag. No taste → the honest empty state with the
 * follow-tags door; no invented recommendations, ever.
 */
@Composable
fun ForYouSection(
    state: ForYouUiState,
    onOpenBook: (PoolBook) -> Unit,
    onSetTagFollowed: (slug: String, followed: Boolean) -> Unit,
    editorial: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (!state.started) return
    Column(modifier = modifier.fillMaxWidth()) {
        if (!state.hasTaste) {
            ForYouFollowDoor(
                followedTags = state.followedTags,
                onSetTagFollowed = onSetTagFollowed,
                editorial = editorial
            )
            return@Column
        }
        val ranked = state.ranked
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "For You",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            if (state.fillingIn) {
                Text(
                    "Still filling in…",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        Text(
            "From your sources · ${ranked.poolSize} " +
                (if (ranked.poolSize == 1) "book" else "books"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (state.failedSources.isNotEmpty()) {
            Text(
                "Couldn't reach " +
                    state.failedSources.joinToString(", ") +
                    " this time — showing what your other " +
                    "sources offered.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        val best = ranked.bestMatch
        if (best == null) {
            Spacer(Modifier.height(8.dp))
            Text(
                if (state.fillingIn) {
                    "Looking through your sources for books " +
                        "in your tags…"
                } else if (ranked.poolSize == 0) {
                    "Your sources didn't offer anything new " +
                        "this time."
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
        // same book never appears twice in the section).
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
                    color = MaterialTheme.colorScheme
                        .onSurfaceVariant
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

/** D1.3's honest empty state: no taste, no recommendations —
 * the one-tap door to follow tags, in place. */
@Composable
private fun ForYouFollowDoor(
    followedTags: Set<String>,
    onSetTagFollowed: (String, Boolean) -> Unit,
    editorial: Boolean
) {
    val body: @Composable () -> Unit = {
        Column(
            Modifier.padding(if (editorial) 16.dp else 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "For You",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                "Follow a few tags and this fills with new " +
                    "books from your sources, matched to what " +
                    "you read. Nothing is recommended until " +
                    "there's something real to match against.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                DOOR_TAGS.forEach { slug ->
                    val followed = slug in followedTags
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
        }
    }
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
