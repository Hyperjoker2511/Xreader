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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.style.TextOverflow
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
 *  - Tags/categories live behind the header's tags icon
 *    (code 141: the picker sheet — [TagPickerSheet]); the
 *    resting page is never the rejected chip wall.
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
 * never writing the Library's librarySide pref. Search
 * results are filtered by the selected side too (content
 * hits ride Novels). The Manga side is powered by AniList
 * (Item 2b, AniListMangaService) with the source-pool manga
 * area — as amended by 2c — as its fallback. The switch's
 * indicator styling on this shared page is intended in
 * both faces: it is the same control the Library and
 * Explore already show.
 *
 * Code 141 (Item 2, Kaiw rebuild): the page stack is now
 * (1) a slim 48dp header row — "Recommend", a spinner chip
 * ("Getting started") while the pool fills or hasn't
 * started, a search ICON (tapping it expands the search
 * field in place of the header row; the search machinery
 * below the header is unchanged) and a tags ICON opening
 * [TagPickerSheet]; (2) ONE pool line — the page's only
 * status text, carrying the partial-failure case as one
 * nameless sentence (per-source names never render; they
 * are recorded to DiagnosticLog at their producers);
 * (3) the MediaKindSwitch AS-IS, counts in its labels;
 * (4) the selected side's content — novels from
 * forYouAreaItems (hero + tag/fallback rows), manga from the
 * AniList area (first pick as hero, rest in the grid) or
 * the pool area. Neither side can sit empty while its pool
 * has candidates (2b fallback ranking; 2c AniList trending
 * for the no-seed case).
 *
 * Code 142 (Items 1c/3/4/5/6): the stack below the header
 * is ONE LazyColumn — pool line item, switch item, then
 * search results or side content as hero / section-label /
 * poster-row items; no side is a single item. The Novels
 * side renders the LATEST feed (hero + full-length feed)
 * while LATEST snapshots hold books, else the Popular
 * area whole. The Manga side's AniList list is fed by the
 * seed pass + the Popular/Trending charts. The header's
 * "Getting started" spinner element moved into the pool
 * line's slot (Item 6 — the title ellipsizes, never
 * hard-clips).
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
    val taizenState by viewModel.taizenState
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

    // Code 141 (2a): the Kaiw stack's doors — search rests
    // as an ICON in the slim header row and expands its
    // field in place of that row; the tags icon opens the
    // TagPickerSheet (the old ForYouTagDoor's resting
    // paragraph + button are gone from the page).
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var tagPickerOpen by rememberSaveable { mutableStateOf(false) }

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
        if (searchExpanded) {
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
                            onClick = {
                                searchViewModel.clearSearch()
                                searchExpanded = false
                            }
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
        } else {
            // ── (1) Slim header row (48dp): the title, then
            // the search and tags icons. Code 142 (Item 6):
            // the title carries maxLines = 1 + Ellipsis — it
            // can NEVER hard-clip to "Recomme" again — and
            // the "Getting started" spinner element no
            // longer rides in this row: measured at App size
            // 1.30 with the app's own headline faces, the
            // title needs more than the row leaves beside
            // even a spinner-only chip on BOTH faces, so the
            // element moved into the pool line's slot (the
            // pre-decided fallback — see the build log's
            // Item 6 measurements).
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Recommend",
                    style = if (editorial) {
                        MaterialTheme.typography.headlineLarge
                    } else {
                        MaterialTheme.typography.headlineMedium
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { searchExpanded = true }) {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = "Search"
                    )
                }
                IconButton(onClick = { tagPickerOpen = true }) {
                    Icon(
                        Icons.Filled.Label,
                        contentDescription = "Tags you follow"
                    )
                }
            }
        }
        // ── Code 142 (Item 5, correction 18): the page below
        // the header is ONE LazyColumn whose items are, in
        // order: (1) the pool line, (2) the MediaKindSwitch,
        // (3) [search results | side content]. The pool line
        // and the switch MOVE from pinned Column children to
        // scrolling items 1–2 — stated, not silent: that is
        // the Kaiw stack the owner picked. Side content is
        // hero item + section-label items + poster-row items
        // (Items 1c/3/4) — NO side is a single item, and no
        // text node exists outside the named sections
        // (header, pool line, switch, search results, side
        // content).
        //
        // The pool line (~20dp, bodySmall) is the page's ONLY
        // status text. Code 141 (C6): N is the novels
        // poolSize on the Novels side; on the Manga side it
        // is the AniList pick count while AniList picks show,
        // else the manga poolSize. Code 142 (Item 3,
        // correction 5): while the Novels FEED renders, N is
        // the feed's size. A partial failure takes this
        // line's slot with the ONE nameless sentence when
        // the side would otherwise show the plain pool line
        // — per-source names never render (2d/C9). Code 142
        // (Item 6): while the pool fills (or hasn't started)
        // the spinner + "Getting started" element rides in
        // THIS line's slot, left of the text — it no longer
        // squeezes the header title.
        val aniListShowing = side == MediaKind.MANGA &&
            forYouState.aniListManga.status ==
            AniListMangaStatus.READY &&
            forYouState.aniListManga.picks.isNotEmpty()
        val feedShowing = side == MediaKind.TEXT &&
            forYouState.novelsFeed.isNotEmpty()
        val plainPoolLine = when {
            feedShowing ->
                "From your sources · " +
                    "${forYouState.novelsFeed.size} novels"
            side == MediaKind.TEXT ->
                "From your sources · " +
                    "${forYouState.novels.poolSize} novels"
            aniListShowing -> null
            else ->
                "From your sources · " +
                    "${forYouState.manga.poolSize} manga"
        }
        val poolLineText = if (
            forYouState.failedSources.isNotEmpty() &&
            plainPoolLine != null
        ) {
            "Some sources didn't answer — showing " +
                "what the rest offered."
        } else if (plainPoolLine != null) {
            plainPoolLine
        } else {
            "From AniList, on your sources · " +
                "${forYouState.aniListManga.picks.size} manga"
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = 8.dp,
                bottom = dockClearance + 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (!searchActive) {
                // ── Item 1: the pool line.
                item(key = "recommend-pool-line") {
                    Row(
                        verticalAlignment =
                            Alignment.CenterVertically
                    ) {
                        if (forYouState.fillingIn ||
                            !forYouState.started
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Getting started",
                                style = MaterialTheme.typography
                                    .labelMedium,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            poolLineText,
                            style = MaterialTheme.typography
                                .bodySmall,
                            color = MaterialTheme.colorScheme
                                .onSurfaceVariant
                        )
                    }
                }
            }
            // ── Item 2: the Novels | Manga switch (visible
            // during search too — it governs the results).
            item(key = "recommend-switch") {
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
            }
            if (searchActive) {
                recommendSearchResults(
                    searchState = searchState,
                    searchViewModel = searchViewModel,
                    coverFile = coverFile,
                    side = side
                )
            } else if (side == MediaKind.TEXT) {
                // 1.9.1 webnovel-first fast row: Taizen
                // trending novels, cache-instant posters,
                // tap searches the reader's own sources.
                // The source-pool feed below stays as the
                // labelled fallback (Taizen novel coverage
                // is light-novel thin for KR/CN webnovels).
                if (taizenState.novels.isNotEmpty()) {
                    item(key = "taizen-novels") {
                        TaizenRow(
                            title = "Trending novels",
                            picks = taizenState.novels,
                            onPick = { pick ->
                                searchExpanded = true
                                searchViewModel.setQuery(
                                    pick.title
                                )
                                searchViewModel.search()
                            }
                        )
                    }
                }
                // ── Novels side. Code 142 (Item 3,
                // correction 6): while the LATEST feed has
                // books, the side is hero + feed ONLY (no
                // taste rows); with no LATEST data yet, the
                // existing Popular-ranked area renders whole
                // (the 141 shape) as the first-run fallback.
                if (forYouState.novelsFeed.isNotEmpty()) {
                    novelsFeedItems(
                        feed = forYouState.novelsFeed,
                        rows = forYouState.novelsFeedRows,
                        editorial = editorial,
                        onOpenBook = {
                            viewModel.openForYouBook(it)
                        }
                    )
                } else {
                    forYouAreaItems(
                        keyPrefix = "recommend-novels",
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
                if (taizenState.manga.isNotEmpty()) {
                    item(key = "taizen-manga") {
                        TaizenRow(
                            title = "Trending manga",
                            picks = taizenState.manga,
                            onPick = { pick ->
                                searchExpanded = true
                                searchViewModel.setQuery(
                                    pick.title
                                )
                                searchViewModel.search()
                            }
                        )
                    }
                }
                recommendMangaSide(
                    forYouState = forYouState,
                    viewModel = viewModel,
                    editorial = editorial
                )
            }
        }
    }
    if (tagPickerOpen) {
        TagPickerSheet(
            state = forYouState,
            onSetTagFollowed = { slug, followed ->
                viewModel.setForYouTagFollowed(slug, followed)
            },
            onDismiss = { tagPickerOpen = false }
        )
    }
}

/**
 * Code 141 (2a/C6): the Manga side's content, by AniList
 * state. Ready with picks → the AniList area alone (first
 * pick as hero, the rest in the chunked-3 grid). Loading →
 * the source-pool area renders beneath the pool line with
 * its own filling label (no "Looking for manga picks…"
 * text block). Failed / Ready-but-empty (incl. a trending
 * fetch that matched nothing) / NoTaste / Idle → the pool
 * area alone under the pool line — the 140 status
 * paragraphs ("AniList couldn't be reached…", "AniList's
 * picks aren't on your sources…") are deleted; the pool
 * line carries the side's whole narration.
 */
private fun LazyListScope.recommendMangaSide(
    forYouState: ForYouUiState,
    viewModel: SourcesViewModel,
    editorial: Boolean
) {
    val aniList = forYouState.aniListManga
    when (aniList.status) {
        AniListMangaStatus.READY -> {
            if (aniList.picks.isNotEmpty()) {
                aniListPickItems(
                    picks = aniList.picks,
                    rows = forYouState.aniListPickRows,
                    editorial = editorial,
                    onOpenBook = {
                        viewModel.openForYouBook(it)
                    }
                )
            } else {
                mangaPoolAreaItems(forYouState, viewModel, editorial)
            }
        }
        AniListMangaStatus.LOADING,
        AniListMangaStatus.FAILED,
        AniListMangaStatus.NO_TASTE,
        AniListMangaStatus.IDLE -> {
            mangaPoolAreaItems(forYouState, viewModel, editorial)
        }
    }
}

/** The source-pool manga area (as amended by 2c) as real
 * LazyColumn items — the Manga side's fallback surface. */
private fun LazyListScope.mangaPoolAreaItems(
    forYouState: ForYouUiState,
    viewModel: SourcesViewModel,
    editorial: Boolean
) {
    forYouAreaItems(
        keyPrefix = "recommend-manga-pool",
        title = "Manga",
        ranked = forYouState.manga,
        snapshotCount = forYouState.mangaSnapshotCount,
        fillingIn = forYouState.fillingIn,
        onOpenBook = { viewModel.openForYouBook(it) },
        editorial = editorial
    )
}

/**
 * Code 142 (Item 3, corrections 6–8): the Novels side's
 * LATEST feed as lazy items — the feed's first book as the
 * hero item (BestMatchCard with kicker "LATEST UPDATES"
 * and no reason line; the card already prints the source
 * name), then the rest as chunked-3 poster-row items
 * mirroring the AniList grid and recommendLibraryRows'
 * keying, each poster's meta line its source name. The
 * feed runs the FULL length of the interleaved latest
 * lists — no cap, no taste rows above it.
 */
private fun LazyListScope.novelsFeedItems(
    feed: List<PoolBook>,
    rows: List<PosterRow>,
    editorial: Boolean,
    onOpenBook: (PoolBook) -> Unit
) {
    val hero = feed.first()
    item(key = "recommend-feed-hero") {
        BestMatchCard(
            book = hero,
            reasonTags = emptyList(),
            editorial = editorial,
            onClick = { onOpenBook(hero) },
            reasonText = null,
            kicker = "LATEST UPDATES"
        )
    }
    // Code 143 (A1, C-A1-5): the rows arrive pre-chunked
    // and pre-keyed from the transform (ForYouUiState.
    // novelsFeedRows) — no chunked() / key joining runs
    // in this lambda any more.
    items(
        rows,
        key = { row -> row.key }
    ) { row ->
        val rowBooks = row.books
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
    }
}

/**
 * The AniList picks as lazy items (code 142, Item 1c —
 * the 141 shape composed the whole chunked-3 grid in a
 * plain Column inside ONE item): a section-label item,
 * the FIRST pick as the hero item (code 141, C6 — the
 * shared BestMatchCard with the AniList reason line and
 * no tags line), then the remaining picks as chunked-3
 * poster-row items — cover/title from the MATCHED
 * SOURCE's book (the PoolBook itself), the source name as
 * the meta line. A tap opens the pick through the same
 * openForYouBook path as every pool poster.
 */
private fun LazyListScope.aniListPickItems(
    picks: List<PoolBook>,
    rows: List<PosterRow>,
    editorial: Boolean,
    onOpenBook: (PoolBook) -> Unit
) {
    item(key = "recommend-manga-anilist-label") {
        Text(
            "From AniList, on your sources",
            style = MaterialTheme.typography.titleLarge
        )
    }
    val hero = picks.first()
    item(key = "recommend-manga-anilist-hero") {
        BestMatchCard(
            book = hero,
            reasonTags = emptyList(),
            editorial = editorial,
            onClick = { onOpenBook(hero) },
            reasonText = "AniList · matched to your sources"
        )
    }
    // Code 143 (A1, C-A1-5): pre-chunked, pre-keyed rows
    // from the transform (ForYouUiState.aniListPickRows).
    items(
        rows,
        key = { row -> row.key }
    ) { row ->
        val rowBooks = row.books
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
                // Code 141 (2d): the failed-source names clause
                // is deleted — per-source names never render.
                "Nothing found for “${searchState.query}”. " +
                    "Try a different word, or check the spelling.",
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

/**
 * 1.9.1: one Taizen trending row — posters from cache
 * instantly, credit on screen (Taizen's terms), tap
 * searches the reader's own sources for the title so a
 * pick is always a road to reading, never a dead poster.
 */
@Composable
private fun TaizenRow(
    title: String,
    picks: List<app.xreader.data.foryou.TaizenPick>,
    onPick: (app.xreader.data.foryou.TaizenPick) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            Text(
                app.xreader.data.foryou.TaizenService.CREDIT,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        androidx.compose.foundation.lazy.LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(picks, key = { "taizen-${it.id}" }) { pick ->
                Column(
                    Modifier
                        .width(104.dp)
                        .clickable { onPick(pick) },
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    coil.compose.AsyncImage(
                        model = pick.coverUrl,
                        contentDescription = pick.title,
                        contentScale = androidx.compose.ui.layout
                            .ContentScale.Crop,
                        modifier = Modifier
                            .size(width = 104.dp, height = 148.dp)
                            .androidx.compose.ui.draw.clip(
                                androidx.compose.foundation.shape
                                    .RoundedCornerShape(12.dp)
                            )
                    )
                    Text(
                        pick.title,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
