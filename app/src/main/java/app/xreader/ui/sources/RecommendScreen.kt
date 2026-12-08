package app.xreader.ui.sources

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.xreader.data.extension.MediaKind
import app.xreader.ui.common.BookPosterCard
import app.xreader.ui.common.SectionHeader
import app.xreader.ui.theme.LocalDockClearance
import app.xreader.ui.theme.LocalDesignState
import java.io.File

/**
 * Code 139 (Item 2 / B9): the Recommend page — For You's new
 * home as its own tab (second in the bar), restructured, not
 * relocated from Explore:
 *
 *  - TWO areas, novels and manga SEPARATE, following the
 *    Library's own separation: the split keys on the
 *    snapshot's media kind (TEXT / MANGA — the same
 *    [MediaKind] split LibrarySplit and the Library's
 *    Novels | Manga pages use), each area carries its OWN
 *    ranking from the same persisted per-source Popular
 *    snapshots, and the two never mix into one feed.
 *  - The pool behaviour carries over: snapshots publish
 *    instantly (each area labels its pool with the source
 *    names + updated times), a "Still filling in…" label
 *    rides while sources answer, and the areas fill in
 *    automatically as each source lands. The pool's start
 *    trigger lives HERE now — this page becoming visible
 *    calls [SourcesViewModel.onRecommendVisible].
 *  - Tags/categories are a COMPACT door (one line + one
 *    button opening the picker sheet — [ForYouTagDoor]);
 *    the resting page is never the rejected chip wall, and
 *    the no-taste state is that one line plus the door.
 *  - Search ON the page: the all-sources catalogue search
 *    (GlobalSearchViewModel — the same machinery Explore's
 *    field drives, chosen because it is the tree's only
 *    per-source catalogue search and its groups already
 *    carry their media kind). A search spans both kinds;
 *    its results render inside their own Novels / Manga
 *    areas below, never as one mixed list. (The tree's
 *    other "search" — the retired standalone globalSearch
 *    route — is just a redirect to Explore and has no
 *    machinery of its own.)
 *
 * Both faces reach this same composable through the shared
 * NavHost destination ("recommend", like "storage" in wave
 * 1): the face only restyles the cards inside the areas,
 * exactly as the old section did.
 */
@Composable
fun RecommendScreen(
    viewModel: SourcesViewModel,
    searchViewModel: GlobalSearchViewModel,
    onOpenBook: (Long) -> Unit,
    coverFile: (String?) -> File? = { null },
    modifier: Modifier = Modifier
) {
    val forYouState by viewModel.forYouState
        .collectAsStateWithLifecycle()
    val searchState by searchViewModel.state
        .collectAsStateWithLifecycle()
    // B9: the Recommend page owns the pool's start trigger
    // now (it moved off Explore's onExploreVisible).
    LaunchedEffect(viewModel) {
        viewModel.onRecommendVisible()
    }
    LaunchedEffect(viewModel) {
        viewModel.forYouOpenedBook.collect { bookId ->
            onOpenBook(bookId)
        }
    }
    val editorial = LocalDesignState.current.design ==
        app.xreader.data.prefs.AppDesign.EDITORIAL
    val dockClearance = LocalDockClearance.current
    val searchActive = searchState.searched || searchState.searching

    Column(
        modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(
                start = if (editorial) 16.dp else 24.dp,
                end = if (editorial) 16.dp else 24.dp,
                top = 16.dp
            )
    ) {
        Text(
            "Recommend",
            style = if (editorial) {
                MaterialTheme.typography.headlineLarge
            } else {
                MaterialTheme.typography.headlineMedium
            }
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = searchState.query,
            onValueChange = { searchViewModel.setQuery(it) },
            label = { Text("Search all your sources") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            leadingIcon = {
                Icon(Icons.Filled.Search, contentDescription = null)
            },
            trailingIcon = {
                if (searchState.query.isNotBlank() ||
                    searchState.searched
                ) {
                    TextButton(
                        onClick = { searchViewModel.clearSearch() }
                    ) { Text("Clear") }
                }
            },
            keyboardOptions = KeyboardOptions(
                imeAction = ImeAction.Search
            ),
            keyboardActions = KeyboardActions(
                onSearch = { searchViewModel.search() }
            )
        )
        if (searchState.searching) {
            Spacer(Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    SearchProgressLine.text(
                        done = searchState.progressDone,
                        total = searchState.progressTotal,
                        searchingLibrary = searchState.searchingLibrary
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme
                        .onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = { searchViewModel.cancelSearch() }
                ) { Text("Cancel") }
            }
            LinearProgressIndicator(
                progress = {
                    SearchProgressLine.fraction(
                        searchState.progressDone,
                        searchState.progressTotal
                    )
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
        LazyColumn(
            Modifier
                .fillMaxSize()
                .padding(top = 16.dp),
            contentPadding = PaddingValues(
                bottom = dockClearance + 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (searchActive) {
                recommendSearchResults(
                    searchState = searchState,
                    searchViewModel = searchViewModel,
                    coverFile = coverFile
                )
            } else {
                // ── The compact tag door: the no-taste state
                // is this one line + the picker affordance,
                // and with taste it stays the page's only
                // resting tag surface.
                item(key = "recommend-tag-door") {
                    ForYouTagDoor(
                        state = forYouState,
                        onSetTagFollowed = { slug, followed ->
                            viewModel.setForYouTagFollowed(
                                slug, followed
                            )
                        },
                        editorial = editorial
                    )
                }
                if (forYouState.failedSources.isNotEmpty()) {
                    item(key = "recommend-failed") {
                        Text(
                            "Couldn't reach " +
                                forYouState.failedSources
                                    .joinToString(", ") +
                                " this time — showing what " +
                                "your other sources offered.",
                            style = MaterialTheme.typography
                                .bodySmall,
                            color = MaterialTheme.colorScheme
                                .onSurfaceVariant
                        )
                    }
                }
                if (!forYouState.started) {
                    item(key = "recommend-loading") {
                        Text(
                            "Reading your sources' lists…",
                            style = MaterialTheme.typography
                                .bodyMedium,
                            color = MaterialTheme.colorScheme
                                .onSurfaceVariant
                        )
                    }
                } else {
                    // ── Novels area: its own ranking, its
                    // own pool label.
                    item(key = "recommend-novels") {
                        ForYouArea(
                            title = "Novels",
                            ranked = forYouState.novels,
                            sideSources = forYouState.poolSources
                                .filter {
                                    it.mediaKind ==
                                        MediaKind.TEXT.name
                                },
                            fillingIn = forYouState.fillingIn,
                            onOpenBook = {
                                viewModel.openForYouBook(it)
                            },
                            editorial = editorial
                        )
                    }
                    // ── Manga area: separate, never mixed
                    // into the novels feed above.
                    item(key = "recommend-manga") {
                        ForYouArea(
                            title = "Manga",
                            ranked = forYouState.manga,
                            sideSources = forYouState.poolSources
                                .filter {
                                    it.mediaKind ==
                                        MediaKind.MANGA.name
                                },
                            fillingIn = forYouState.fillingIn,
                            onOpenBook = {
                                viewModel.openForYouBook(it)
                            },
                            editorial = editorial
                        )
                    }
                }
            }
        }
    }
}

/**
 * The page's search results, split into their own areas:
 * library matches and source groups under "Novels" or
 * "Manga" by their media kind — the same grouping rule
 * Explore's results use (groups carry their kind; library
 * matches read [GlobalSearchUiState.libraryKinds], absence
 * = Novels). Downloaded-content hits are prose matches, so
 * they ride under Novels, as they do in Explore.
 */
private fun LazyListScope.recommendSearchResults(
    searchState: GlobalSearchUiState,
    searchViewModel: GlobalSearchViewModel,
    coverFile: (String?) -> File?
) {
    val novelLibraryBooks = searchState.libraryBooks.filter {
        searchState.libraryKinds[it.id] != MediaKind.MANGA
    }
    val mangaLibraryBooks = searchState.libraryBooks.filter {
        searchState.libraryKinds[it.id] == MediaKind.MANGA
    }
    val novelGroups = searchState.groups.filter {
        it.kind == MediaKind.TEXT
    }
    val mangaGroups = searchState.groups.filter {
        it.kind == MediaKind.MANGA
    }
    if (novelLibraryBooks.isNotEmpty() ||
        searchState.contentHits.isNotEmpty() ||
        novelGroups.isNotEmpty()
    ) {
        item(key = "rec-gs-novels-head") {
            SectionHeader(title = "Novels")
        }
        if (novelLibraryBooks.isNotEmpty()) {
            recommendLibraryRows(
                books = novelLibraryBooks,
                keyPrefix = "rec-gs-lib-n",
                coverFile = coverFile,
                onOpen = { searchViewModel.openLibraryBook(it) }
            )
        }
        if (searchState.contentHits.isNotEmpty()) {
            item(key = "rec-gs-hits-label") {
                Text(
                    "Inside your downloads",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme
                        .onSurfaceVariant
                )
            }
            items(
                searchState.contentHits,
                key = { "rec-gs-hit-${it.bookId}-${it.chapterIndex}" }
            ) { hit ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            searchViewModel.openLibraryBook(hit.bookId)
                        }
                        .padding(vertical = 4.dp)
                ) {
                    Text(
                        hit.bookTitle,
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        hit.chapterTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme
                            .onSurfaceVariant
                    )
                    Text(
                        "…${hit.snippet}…",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
        for (group in novelGroups) {
            recommendGroupRows(
                group = group,
                libraryKeys = searchState.libraryKeys,
                workCounts = searchState.workCounts,
                onOpen = { g, book ->
                    searchViewModel.openBook(g, book)
                }
            )
        }
    }
    if (mangaLibraryBooks.isNotEmpty() || mangaGroups.isNotEmpty()) {
        item(key = "rec-gs-manga-head") {
            SectionHeader(title = "Manga")
        }
        if (mangaLibraryBooks.isNotEmpty()) {
            recommendLibraryRows(
                books = mangaLibraryBooks,
                keyPrefix = "rec-gs-lib-m",
                coverFile = coverFile,
                onOpen = { searchViewModel.openLibraryBook(it) }
            )
        }
        for (group in mangaGroups) {
            recommendGroupRows(
                group = group,
                libraryKeys = searchState.libraryKeys,
                workCounts = searchState.workCounts,
                onOpen = { g, book ->
                    searchViewModel.openBook(g, book)
                }
            )
        }
    }
    if (!searchState.searching && searchState.searched &&
        searchState.groups.isEmpty() &&
        searchState.libraryBooks.isEmpty() &&
        searchState.contentHits.isEmpty()
    ) {
        item(key = "rec-gs-empty") {
            Text(
                "Nothing found for “${searchState.query}”." +
                    if (searchState.failedSources.isNotEmpty()) {
                        " These sources couldn't be searched: " +
                            searchState.failedSources
                                .joinToString(", ") + "."
                    } else {
                        " Try a different word, or check the " +
                            "spelling."
                    },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    if (searchState.searched) {
        item(key = "rec-gs-back") {
            TextButton(
                onClick = { searchViewModel.clearSearch() }
            ) { Text("← Back to your recommendations") }
        }
    }
}

/** Library matches as poster rows, three to a row — the
 * shape Explore's grouped results use. */
private fun LazyListScope.recommendLibraryRows(
    books: List<app.xreader.data.db.Book>,
    keyPrefix: String,
    coverFile: (String?) -> File?,
    onOpen: (Long) -> Unit
) {
    item(key = "$keyPrefix-label") {
        Text(
            "In your library",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    items(
        books.chunked(3),
        key = { row ->
            "$keyPrefix-" + row.joinToString("-") { it.id.toString() }
        }
    ) { rowBooks ->
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            rowBooks.forEach { book ->
                BookPosterCard(
                    title = book.title,
                    author = book.author.takeIf { it.isNotBlank() },
                    coverModel = coverFile(book.coverPath)
                        ?.takeIf { it.exists() },
                    metaLine = "${book.totalChapters} chapters",
                    onClick = { onOpen(book.id) },
                    modifier = Modifier.weight(1f)
                )
            }
            repeat(3 - rowBooks.size) {
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** One source's result group: its header (source name +
 * count) and its poster rows — the shape Explore's grouped
 * results use. */
private fun LazyListScope.recommendGroupRows(
    group: GlobalSearchGroup,
    libraryKeys: Set<String>,
    workCounts: Map<String, Int>,
    onOpen: (GlobalSearchGroup, app.xreader.extensionapi.SourceBook) -> Unit
) {
    item(key = "rec-gs-head-${group.kind}-${group.sourceId}") {
        SectionHeader(
            title = group.sourceName,
            eyebrow = "Source · " +
                "${group.books.size} " +
                if (group.books.size == 1) "result" else "results"
        )
    }
    items(
        group.books.chunked(3),
        key = { row ->
            "rec-gs-row-${group.kind}-${group.sourceId}-" +
                row.joinToString("-") { it.id }
        }
    ) { rowBooks ->
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            rowBooks.forEach { book ->
                val workKey =
                    app.xreader.data.extension.WorkMatcher
                        .normaliseTitle(book.title)
                val inLibrary = workKey in libraryKeys
                val copies = workCounts[workKey] ?: 1
                BookPosterCard(
                    title = book.title,
                    author = book.author
                        ?.takeIf { it.isNotBlank() },
                    coverModel = book.coverUrl
                        ?.takeIf { it.isNotBlank() },
                    metaLine = listOfNotNull(
                        if (inLibrary) "In your library" else null,
                        if (copies > 1) {
                            "On $copies sources"
                        } else {
                            null
                        }
                    ).joinToString(" · ")
                        .takeIf { it.isNotBlank() },
                    onClick = { onOpen(group, book) },
                    modifier = Modifier.weight(1f)
                )
            }
            repeat(3 - rowBooks.size) {
                Spacer(Modifier.weight(1f))
            }
        }
    }
}
