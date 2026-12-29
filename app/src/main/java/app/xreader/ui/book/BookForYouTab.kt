package app.xreader.ui.book

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.xreader.data.foryou.PoolBook
import app.xreader.ui.common.BookPosterCard

/**
 * D4 (Dec-7 update, Q7): Kaiw's literal Chapters / For You
 * tab pair for the book page — the shared pieces both faces
 * render (the tab bar, the chapter multi-select bar, and the
 * For You tab's poster rows), so the two faces differ only in
 * the chrome around them, never in what the tabs do.
 */
enum class BookPageTab { CHAPTERS, DETAILS, FOR_YOU }

/** The tab bar: labelled pill segments — Chapters | For You
 * (Nocturne default) or Chapters | Details | For You (M3).
 * Plain words, thumb-sized, never an icon-only door. */
@Composable
fun BookPageTabBar(
    selected: BookPageTab,
    onSelect: (BookPageTab) -> Unit,
    modifier: Modifier = Modifier,
    tabs: List<BookPageTab> = listOf(BookPageTab.CHAPTERS, BookPageTab.FOR_YOU)
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            tabs.forEach { tab ->
                val picked = tab == selected
                Surface(
                    onClick = { onSelect(tab) },
                    shape = RoundedCornerShape(20.dp),
                    color = if (picked) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        Color.Transparent
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        when (tab) {
                            BookPageTab.CHAPTERS -> "Chapters"
                            BookPageTab.DETAILS -> "Details"
                            BookPageTab.FOR_YOU -> "For You"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = if (picked) {
                            MaterialTheme.colorScheme
                                .onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme
                                .onSurfaceVariant
                        },
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp)
                    )
                }
            }
        }
    }
}

/**
 * D4: the chapter toolbar's selection form — "N selected ·
 * Download · Mark read · Mark unread · Cancel", riding the
 * existing per-chapter download and read-state writes (see
 * BookDetailViewModel.downloadChapters / setChaptersRead).
 */
@Composable
fun ChapterSelectionBar(
    count: Int,
    onDownload: () -> Unit,
    onMarkRead: () -> Unit,
    onMarkUnread: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Text(
                "$count selected",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme
                        .onPrimaryContainer
                )
                TextButton(onClick = onDownload, colors = colors) {
                    Text("Download")
                }
                TextButton(onClick = onMarkRead, colors = colors) {
                    Text("Mark read")
                }
                TextButton(onClick = onMarkUnread, colors = colors) {
                    Text("Mark unread")
                }
                TextButton(onClick = onCancel, colors = colors) {
                    Text("Cancel")
                }
            }
        }
    }
}

/** One row of the For You tab's poster grid: up to two big
 * posters (the D5 browse grammar), title beneath, the source
 * named on the meta line. */
@Composable
fun ForYouPosterRow(
    books: List<PoolBook>,
    onOpen: (PoolBook) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        books.forEach { book ->
            BookPosterCard(
                title = book.title,
                author = book.author?.takeIf { it.isNotBlank() },
                coverModel = book.coverUrl
                    ?.takeIf { it.isNotBlank() },
                metaLine = book.sourceName,
                onClick = { onOpen(book) },
                modifier = Modifier.weight(1f)
            )
        }
        repeat(2 - books.size) {
            Spacer(Modifier.weight(1f))
        }
    }
}

/** The For You tab's honest empty line — the pool is local
 * and snapshot-fed; when it has nothing for this book yet it
 * says so instead of inventing neighbours. */
@Composable
fun ForYouEmptyLine(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Text(
            "Nothing from your sources matches this book yet.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            "Books from the same source, and books sharing " +
                "this book's tags, land here as Explore's pool " +
                "fills in.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
