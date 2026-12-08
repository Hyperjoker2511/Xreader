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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.xreader.data.extension.MediaKind
import app.xreader.data.foryou.PoolBook
import app.xreader.data.library.LibrarySplit
import app.xreader.ui.common.BookPosterCard
import app.xreader.ui.common.MediaKindSwitch
import app.xreader.ui.common.SectionHeader
import app.xreader.ui.theme.LocalDockClearance
import app.xreader.ui.theme.LocalDesignState
import java.io.File

/**
 * Code 139 (Item 2 / B9): the Recommend page — For You's new
 * home as its own tab (second in the bar), restructured, not
 * relocated from Explore:
 *
 *  - Novels and manga SEPARATE, following the Library's
 *    own separation: the split keys on the snapshot's media
 *    kind (TEXT / MANGA — the same [MediaKind] split
 *    LibrarySplit and the Library's Novels | Manga pages
 *    use), each side carries its OWN ranking from the same
 *    persisted per-source Popular snapshots, and the two
 *    never mix into one feed. (Code 140: one side at a time
 *    behind the switch — see below.)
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
 *    carry their media kind). A search spans both kinds,
 *    but its results render for the SELECTED side only —
 *    the switch governs search too (code 140). (The tree's
 *    other "search" — the retired standalone globalSearch
 *    route — is just a redirect to Explore and has no
 *    machinery of its own.)
 *
 * Both faces reach this same composable through the shared
 * NavHost destination ("recommend", like "storage" in wave
 * 1): the face only restyles the cards inside the areas,
 * exactly as the old section did.
 *
 * Code 140 (Item 2): ONE side is on screen at a time, chosen
 * by the shared Novels | Manga switch (MediaKindSwitch,
 * LibrarySplit labels with the sides' pool counts) — the
 * page's OWN rememberSaveable side, defaulting to Novels,
 * never writing the Library's librarySide pref. The layout
 * is pinned: title → search field → tag door + failed-sources
 * line (non-search state only) → the switch (ALWAYS visible,
 * including while search is active) → the selected side's
 * content. Search results are filtered by the selected side
 * too (content hits ride Novels). The Manga side is powered
 * by AniList (Item 2b, AniListMangaService) with the
 * source-pool manga area — as amended by 2c — as its
 * fallback. The switch's indicator styling on this shared
 * page is intended in both faces: it is the same control
 * the Library and Explore already show.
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
    // Code 140 (2a): the page's OWN side — rememberSaveable,
    // default Novels, and it never writes the Library's
    // librarySide pref (the two pages keep independent sides).
    var side by rememberSaveable { mutableStateOf(MediaKind.TEXT) }
    // Code 140 (2a): the switch's four indicator arguments,
    // computed exactly as the shell computes SourcesScreen's
    // same-named arguments (the VM exposes the prefs-derived
    // values; the custom colour resolves here, and the
    // design's motion choice joins reduce-motion exactly as
    // the NavHost's effectiveReduceMotion joins it).
    val indicator by viewModel.recommendIndicator
        .collectAsStateWithLifecycle()
    val indicatorColour = if (
        indicator.indicatorColourMode ==
        app.xreader.data.library.NavIndicatorColourMode.CUSTOM
    ) {
        Color(indicator.indicatorColourArgb.toInt())
    } else {
        Color.Unspecified
    }
    val designState = LocalDesignState.current
    val switchReduceMotion = indicator.reduceMotion ||
        (designState.design !=
            app.xreader.data.prefs.AppDesign.NOCTURNE &&
            designState.motionChoice ==
            app.xreader.data.prefs.M3MotionChoice.REDUCED)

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
        // ── Pinned layout (code 140, 2a): the tag door +
        // failed-sources line sit ABOVE the switch in the
        // non-search state only, exactly as they behaved
        // before; the switch itself is ALWAYS visible,
        // including while search is active.
        if (!searchActive) {
            Spacer(Modifier.height(16.dp))
            // ── The compact tag door: the no-taste state
            // is this one line + the picker affordance,
            // and with taste it stays the page's only
            // resting tag surface.
            ForYouTagDoor(
                state = forYouState,
                onSetTagFollowed = { slug, followed ->
                    viewModel.setForYouTagFollowed(
                        slug, followed
                    )
                },
                editorial = editorial
            )
            if (forYouState.failedSources.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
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
        Spacer(Modifier.height(16.dp))
        MediaKindSwitch(
            side = side,
            novelsLabel = LibrarySplit.switchLabel(
                MediaKind.TEXT, forYouState.novels.poolSize
            ),
            mangaLabel = LibrarySplit.switchLabel(
                MediaKind.MANGA, forYouState.manga.poolSize
            ),
            onSelect = { side = it },
            indicatorStyle = indicator.indicatorStyle,
            indicatorColour = indicatorColour,
            perfTier = indicator.perfTier,
            reduceMotion = switchReduceMotion
        )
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
                    coverFile = coverFile,
                    side = side
                )
            } else if (!forYouState.started) {
                item(key = "recommend-loading") {
                    Text(
                        "Reading your sources' lists…",
                        style = MaterialTheme.typography
                            .bodyMedium,
                        color = MaterialTheme.colorScheme
                            .onSurfaceVariant
                    )
                }
            } else if (side == MediaKind.TEXT) {
                // ── Novels side: its own ranking only.
                item(key = "recommend-novels") {
                    ForYouArea(
                        title = "Novels",
                        ranked = forYouState.novels,
                        snapshotCount =
                            forYouState.novelsSnapshotCount,
                        fillingIn = forYouState.fillingIn,
                        onOpenBook = {
                            viewModel.openForYouBook(it)
                        },
                        editorial = editorial
                    )
                }
            } else {
                // ── Manga side: AniList first (2b), the
                // source-pool manga area (as amended by 2c)
                // as its fallback — never stacked under a
                // successful AniList list.
                recommendMangaSide(
                    forYouState = forYouState,
                    viewModel = viewModel,
                    editorial = editorial
                )
            }
        }
    }
}

/**
 * Code 140 (2b): the Manga side's content, by AniList state.
 * Ready with picks → the AniList list alone; Loading → one
 * quiet line with the "Still filling in…" label; Failed /
 * Ready-but-empty → their one plain line above the
 * source-pool manga area (as amended by 2c); NoTaste (and
 * the pre-trigger Idle) → the pool area only, no extra line.
 * The pool area's own "Still filling in…" label is driven
 * by the pool's fillingIn; in AniList Loading the label
 * rides the AniList header instead — never both.
 */
private fun LazyListScope.recommendMangaSide(
    forYouState: ForYouUiState,
    viewModel: SourcesViewModel,
    editorial: Boolean
) {
    val aniList = forYouState.aniListManga
    when (aniList.status) {
        AniListMangaStatus.LOADING -> {
            item(key = "recommend-manga-anilist-loading") {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Manga",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "Still filling in…",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Looking for manga picks…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme
                            .onSurfaceVariant
                    )
                }
            }
        }
        AniListMangaStatus.READY -> {
            if (aniList.picks.isNotEmpty()) {
                item(key = "recommend-manga-anilist") {
                    AniListPicksArea(
                        picks = aniList.picks,
                        onOpenBook = {
                            viewModel.openForYouBook(it)
                        }
                    )
                }
            } else {
                item(key = "recommend-manga-anilist-empty") {
                    Text(
                        "AniList's picks aren't on your " +
                            "sources — showing your sources' " +
                            "picks instead.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme
                            .onSurfaceVariant
                    )
                }
                mangaPoolAreaItem(forYouState, viewModel, editorial)
            }
        }
        AniListMangaStatus.FAILED -> {
            item(key = "recommend-manga-anilist-failed") {
                Text(
                    "AniList couldn't be reached — showing " +
                        "your sources' picks instead.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme
                        .onSurfaceVariant
                )
            }
            mangaPoolAreaItem(forYouState, viewModel, editorial)
        }
        AniListMangaStatus.NO_TASTE,
        AniListMangaStatus.IDLE -> {
            mangaPoolAreaItem(forYouState, viewModel, editorial)
        }
    }
}

/** The source-pool manga area (as amended by 2c), as one
 * LazyColumn item — the Manga side's fallback surface. */
private fun LazyListScope.mangaPoolAreaItem(
    forYouState: ForYouUiState,
    viewModel: SourcesViewModel,
    editorial: Boolean
) {
    item(key = "recommend-manga-pool") {
        ForYouArea(
            title = "Manga",
            ranked = forYouState.manga,
            snapshotCount = forYouState.mangaSnapshotCount,
            fillingIn = forYouState.fillingIn,
            onOpenBook = { viewModel.openForYouBook(it) },
            editorial = editorial
        )
    }
}

/**
 * The AniList picks area: the plain heading, then the picks
 * as chunked-3 poster rows (the recommendLibraryRows shape)
 * inside this one item — cover/title from the MATCHED
 * SOURCE's book (the PoolBook itself), the source name as
 * the meta line. A tap opens the pick through the same
 * openForYouBook path as every pool poster.
 */
@Composable
private fun AniListPicksArea(
    picks: List<PoolBook>,
    onOpenBook: (PoolBook) -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            "From AniList, on your sources",
            style = MaterialTheme.typography.titleLarge
        )
        Spacer(Modifier.height(10.dp))
        picks.chunked(3).forEach { rowBooks ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                rowBooks.forEach { book ->
                    BookPosterCard(
                        title = book.title,
                        author = book.author
                            ?.takeIf { it.isNotBlank() },
                        coverModel = book.coverUrl
                            ?.takeIf { it.isNotBlank() },
                        metaLine = book.sourceName,
                        onClick = { onOpenBook(book) },
                        modifier = Modifier.weight(1f)
                    )
                }
                repeat(3 - rowBooks.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

/**
 * The page's search results for the SELECTED side only
 * (code 140, 2a — the switch governs search too): library
 * matches and source groups under "Novels" or "Manga" by
 * their media kind — the same grouping rule Explore's
 * results use (groups carry their kind; library matches
 * read [GlobalSearchUiState.libraryKinds], absence =
 * Novels). Downloaded-content hits are prose matches, so
 * they ride under Novels, as they do in Explore.
 */
private fun LazyListScope.recommendSearchResults(
    searchState: GlobalSearchUiState,
    searchViewModel: GlobalSearchViewModel,
    coverFile: (String?) -> File?,
    side: MediaKind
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
    if (side == MediaKind.TEXT && (novelLibraryBooks.isNotEmpty() ||
            searchState.contentHits.isNotEmpty() ||
            novelGroups.isNotEmpty())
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
    if (side == MediaKind.MANGA &&
        (mangaLibraryBooks.isNotEmpty() || mangaGroups.isNotEmpty())
    ) {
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
    // "Nothing found" is judged on the SELECTED side: the
    // other side holding results must not suppress it, and
    // this side holding results must not trigger it.
    val sideEmpty = if (side == MediaKind.TEXT) {
        novelGroups.isEmpty() && novelLibraryBooks.isEmpty() &&
            searchState.contentHits.isEmpty()
    } else {
        mangaGroups.isEmpty() && mangaLibraryBooks.isEmpty()
    }
    if (!searchState.searching && searchState.searched && sideEmpty) {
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
