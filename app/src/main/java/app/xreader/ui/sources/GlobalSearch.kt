package app.xreader.ui.sources

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.xreader.core.error.AppResult
import app.xreader.di.AppContainer
import app.xreader.extensionapi.SourceBook
import app.xreader.ui.common.GlassCard
import app.xreader.ui.common.ScreenHeader
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.async
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Global search (v1.0.1 Browse declutter): ONE search across every
 * installed source, results grouped by source on their own screen —
 * the Browse home stays clean. Tapping a result goes through the
 * same openBook identity path as the catalogue, so the book always
 * opens.
 */
data class GlobalSearchGroup(
    val sourceName: String,
    val extensionId: Long,
    val sourceId: String,
    val books: List<SourceBook>,
    /** Manga programme (M3): the source's media kind — the
     * results list groups groups under Novels / Manga
     * headings by it. */
    val kind: app.xreader.data.extension.MediaKind =
        app.xreader.data.extension.MediaKind.TEXT
)

data class GlobalSearchUiState(
    val query: String = "",
    val searching: Boolean = false,
    val searched: Boolean = false,
    val groups: List<GlobalSearchGroup> = emptyList(),
    val failedSources: List<String> = emptyList(),
    /** v1.5.2 (§4): the two footnotes, kept distinct — sources ASKED
     * that exceeded their budget vs sources never asked because
     * the aggregate deadline closed the queue first. */
    val didntAnswerSources: List<String> = emptyList(),
    val notReachedSources: List<String> = emptyList(),
    /** v1.3.2 (scope D): live fan-out progress — sources settled
     * out of the total, for the "Searching source N of M" line. */
    val progressDone: Int = 0,
    val progressTotal: Int = 0,
    /** P0 (field bug F1): the library + downloaded-content scan
     * still running alongside the source fan-out. Labelled
     * truthfully on the progress line instead of masquerading
     * as a source count. */
    val searchingLibrary: Boolean = false,
    // ── v1.0.2 (R15 + sweep) ─────────────────────────────────────
    val recents: List<String> = emptyList(),
    val saved: List<String> = emptyList(),
    /** Library books whose title/author matches. */
    val libraryBooks: List<app.xreader.data.db.Book> = emptyList(),
    /** M3: media kinds of the library matches (MANGA entries
     * only; absence = Novels) — the results list groups the
     * library section by kind like the source groups. */
    val libraryKinds: Map<Long, app.xreader.data.extension.MediaKind> =
        emptyMap(),
    /** Matches inside DOWNLOADED chapter text. */
    val contentHits: List<app.xreader.data.library.ContentHit> = emptyList(),
    /** Normalised work keys already in the library. */
    val libraryKeys: Set<String> = emptySet(),
    /** Work key → how many sources carry it (dedupe annotation). */
    val workCounts: Map<String, Int> = emptyMap(),
    /** Patch 1: a plain-words line the search always owes
     * the user when it cannot run or cannot finish — blank
     * query, no sources, a failed fan-out. Search is never
     * silent. */
    val notice: String? = null
)

/**
 * Patch 1 (Explore search, owner 2026-12-23): the search
 * state contract, pure so the gate pins it. Tapping search
 * shows loading IMMEDIATELY (searched + searching together,
 * before any source list resolves), results then stream in
 * source by source, and every ending speaks: results, a
 * plain no-result line, or a plain failure [notice].
 */
object GlobalSearchContract {
    const val BLANK_NOTICE =
        "Type a title or author first, then search."
    const val NO_SOURCES_NOTICE =
        "No sources to search yet — add one above, " +
            "then search again."
    const val FAILURE_NOTICE =
        "Search couldn't finish. Check your connection " +
            "and try again."

    /** The state the instant search is tapped. */
    fun started(prev: GlobalSearchUiState): GlobalSearchUiState =
        prev.copy(
            searching = true,
            searched = true,
            groups = emptyList(),
            failedSources = emptyList(),
            didntAnswerSources = emptyList(),
            notReachedSources = emptyList(),
            libraryBooks = emptyList(),
            libraryKinds = emptyMap(),
            contentHits = emptyList(),
            progressDone = 0,
            progressTotal = 0,
            searchingLibrary = true,
            notice = null
        )

    /** A blank query is answered, never ignored. */
    fun blank(prev: GlobalSearchUiState): GlobalSearchUiState =
        prev.copy(
            searching = false,
            searched = false,
            notice = BLANK_NOTICE
        )

    /** A failed fan-out ends searching and says so plainly;
     * results already streamed stay on screen. */
    fun failed(prev: GlobalSearchUiState): GlobalSearchUiState =
        prev.copy(
            searching = false,
            searched = true,
            searchingLibrary = false,
            notice = FAILURE_NOTICE
        )
}

/**
 * P0 (field bug F1, 2026-11-01): the search progress line's
 * rules, kept pure so they are unit-testable.
 *
 * The v1.3.4 line was built as `progressDone + 1 of
 * progressTotal` while the LOCAL phase (library + downloaded
 * content scan) ran first with the total still 0 — the screen
 * sat on "Searching source 1 of 0…" looking frozen. The rules
 * now: while sources are being searched the total is the real
 * source count and the position never exceeds it; the local
 * phase is named, never counted as a source; with no sources
 * installed the line says so instead of inventing a count.
 */
object SearchProgressLine {

    fun text(done: Int, total: Int, searchingLibrary: Boolean): String =
        when {
            total > 0 -> {
                val base = "Searching source " +
                    "${(done + 1).coerceAtMost(total)} of $total…"
                if (searchingLibrary) {
                    "$base · also searching your library"
                } else {
                    base
                }
            }
            searchingLibrary -> "Searching your library…"
            else -> "Searching…"
        }

    /** Bar fraction in [0, 1]; 0 while the total is unknown or
     * zero (no sources) — never a NaN, never past full. */
    fun fraction(done: Int, total: Int): Float =
        if (total > 0) {
            (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}

class GlobalSearchViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(GlobalSearchUiState())
    val state: StateFlow<GlobalSearchUiState> = _state.asStateFlow()

    private val _openedBook = MutableSharedFlow<Long>(extraBufferCapacity = 4)
    val openedBook: SharedFlow<Long> = _openedBook.asSharedFlow()

    init {
        viewModelScope.launch {
            container.sourcePrefs.recentSearches.collect { recents ->
                _state.value = _state.value.copy(recents = recents)
            }
        }
        viewModelScope.launch {
            container.sourcePrefs.savedSearches.collect { saved ->
                _state.value = _state.value.copy(saved = saved)
            }
        }
    }

    fun setQuery(query: String) {
        _state.value = _state.value.copy(
            query = query,
            // 1.9.1: the "type a title" line shows ONLY
            // after an empty search is actually run — any
            // query change (typing, deleting, preset)
            // clears it, so it never stands on Explore
            // before the user has searched empty.
            notice = if (_state.value.notice ==
                GlobalSearchContract.BLANK_NOTICE
            ) {
                null
            } else {
                _state.value.notice
            }
        )
    }

    fun saveCurrentSearch() {
        val query = _state.value.query.trim()
        if (query.isBlank()) return
        viewModelScope.launch { container.sourcePrefs.saveSearch(query) }
    }

    fun removeSavedSearch(query: String) {
        viewModelScope.launch { container.sourcePrefs.removeSavedSearch(query) }
    }

    /** P0 field fix (2026-11-01): long-press on a recent-search
     * row removes just that entry. */
    fun removeRecent(recent: String) {
        viewModelScope.launch {
            container.sourcePrefs.removeRecentSearch(recent)
        }
    }

    /** P0 field fix (2026-11-01): the Recent searches header's
     * Clear action — wires the long-existing
     * [app.xreader.data.prefs.SourcePrefs.clearSearchHistory],
     * which no screen called before. */
    fun clearRecents() {
        viewModelScope.launch {
            container.sourcePrefs.clearSearchHistory()
        }
    }

    fun openLibraryBook(bookId: Long) {
        viewModelScope.launch { _openedBook.emit(bookId) }
    }

    private var searchJob: kotlinx.coroutines.Job? = null

    /** v1.3.2 (scope D): stop the fan-out — the sources still in
     * flight are abandoned and the results already on screen
     * stay exactly as they are. */
    fun cancelSearch() {
        searchJob?.cancel()
        searchJob = null
        if (_state.value.searching) {
            _state.value = _state.value.copy(searching = false)
        }
    }

    fun search() {
        val query = _state.value.query.trim()
        if (query.isBlank()) {
            // Patch 1: never silent — a blank search says
            // what to do instead of doing nothing.
            _state.value = GlobalSearchContract.blank(_state.value)
            return
        }
        // v1.5.2 (FIX-15, round-9): dirty the state
        // SYNCHRONOUSLY, before the launch below. A caller
        // (or a test) waiting for "searched && !searching"
        // must only ever be satisfied by THIS run — before
        // this line, the previous run's settled state could
        // satisfy the wait before the new run even started.
        // Patch 1: searched flips WITH searching, so the
        // loading results page is on screen from the tap —
        // before, searched waited for the source list to
        // resolve and the tap looked like it did nothing.
        _state.value = GlobalSearchContract.started(_state.value)
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
          try {
            container.sourcePrefs.recordSearch(query)
            // P0 (field bug F1): the source fan-out goes FIRST.
            // v1.3.4 ran the local phase (library match + a scan
            // of up to 300 downloaded chapter files) BEFORE the
            // fan-out and set the progress total only afterwards,
            // so the screen sat on "Searching source 1 of 0…"
            // looking frozen. Now the total is the real source
            // count from the first frame and the fan-out starts
            // immediately.
            // Manga programme (M1): the content preference
            // applies inside search too (the plan's rule) —
            // sources whose rating the preference hides never
            // join the fan-out, so the progress total is the
            // count actually searched from the first frame.
            // The rating read is the service's one accessor:
            // a Keiyoushi player source carries its extension's
            // index rating (K4), a source with no rating at
            // all (JS/Dex) is Safe.
            val visibility = container.sourcePrefs
                .contentVisibility.first()
            val handles = container.extensionService.allSources()
                // v1.5.2 (FIX-15): a source the user switched
                // OFF in Manage sources is out of the fan-out
                // entirely — hidden means hidden everywhere,
                // global search included. (Before this line the
                // fan-out never consulted the enabled flag, so
                // a switched-off source still answered global
                // searches.) This line is the fan-out gate.
                .filter { it.extension.enabled }
                .filter { handle ->
                    val rating = container.extensionService
                        .contentRatingOf(handle)
                    app.xreader.data.extension.ContentAccess
                        .allows(rating, visibility)
                }
            _state.value = _state.value.copy(
                searching = true, searched = true,
                groups = emptyList(), failedSources = emptyList(),
                libraryBooks = emptyList(), libraryKinds = emptyMap(),
                contentHits = emptyList(),
                progressDone = 0, progressTotal = handles.size,
                searchingLibrary = true,
                notice = if (handles.isEmpty()) {
                    GlobalSearchContract.NO_SOURCES_NOTICE
                } else {
                    null
                }
            )
            // The local phase runs ALONGSIDE the fan-out, off
            // the critical path (bounded scan unchanged: 300
            // downloaded chapters on Dispatchers.Default), and
            // publishes its sections the moment it lands.
            val libraryJob = async {
                // Library (offline): title/author matches + the
                // work keys used to dedupe source results.
                val allBooks = container.database.bookDao()
                    .observeAllBooks()
                    .first()
                val visible = allBooks.filter { it.mergedIntoId == null }
                val libraryBooks = visible.filter { book ->
                    book.title.contains(query, ignoreCase = true) ||
                        (book.author?.contains(
                            query, ignoreCase = true
                        ) == true)
                }
                // M3: the library matches' kinds, for the
                // Novels / Manga grouping of the results.
                val libraryKinds = runCatching {
                    container.bookKindResolver.kindsOf(libraryBooks)
                }.getOrDefault(emptyMap())
                val libraryKeys = visible
                    .map {
                        app.xreader.data.extension.WorkMatcher
                            .normaliseTitle(it.title)
                    }
                    .toSet()
                // Inside downloaded chapters (bounded scan).
                val contentHits = kotlinx.coroutines.withContext(
                    kotlinx.coroutines.Dispatchers.Default
                ) {
                    runCatching {
                        val chapters = container.database.chapterDao()
                            .getDownloadedChapters(300)
                        val byBook = visible.associateBy { it.id }
                        val texts = chapters.mapNotNull { chapter ->
                            val book = byBook[chapter.bookId]
                                ?: return@mapNotNull null
                            val content = container.bookStorage
                                .readChapterContent(chapter.bookId, chapter.id)
                                .getOrNull() ?: return@mapNotNull null
                            app.xreader.data.library.ChapterTextForSearch(
                                bookId = chapter.bookId,
                                bookTitle = book.title,
                                chapterIndex = chapter.index,
                                chapterTitle = chapter.title,
                                text = content.plainText()
                            )
                        }
                        app.xreader.data.library.ContentSearcher
                            .search(query, texts)
                    }.getOrDefault(emptyList())
                }
                if (isActive) {
                    _state.value = _state.value.copy(
                        libraryBooks = libraryBooks,
                        libraryKinds = libraryKinds,
                        contentHits = contentHits,
                        libraryKeys = libraryKeys,
                        searchingLibrary = false
                    )
                }
            }
            // v1.3.2 (scope D): every source searches at once
            // behind a small permit pool; each group's results
            // publish the moment its source answers, the progress
            // line counts settled sources, and a hung source can
            // no longer hold the others hostage (the v1.3.1 hang).
            try {
                StreamingSearch.run(
                items = handles,
                parallelism = 5,
                // v1.5.2 (round-15 closure, §4): the envelope's
                // time sources are stated HERE, at the production
                // call site — the real dispatcher and the real
                // wall clock, injected explicitly rather than
                // inherited from a default buried in the
                // coordinator. Tests inject a
                // StandardTestDispatcher's scheduler and its
                // virtual clock through the same two parameters.
                legDispatcher = kotlinx.coroutines.Dispatchers.Default,
                nowMs = System::currentTimeMillis,
                search = { handle ->
                    // v1.5.1 (item 2): a fan-out search NEVER
                    // waits on a render tier — each source
                    // answers statically (or not at all) inside
                    // StreamingSearch's strict per-source slice.
                    // v1.5.2 fix (FIX-3, §4): the leg runs in the
                    // search call scope, so its HTTP calls carry
                    // the 15 s search-scoped call timeout.
                    kotlinx.coroutines.withContext(
                        app.xreader.data.extension.RenderSuppression +
                            app.xreader.data.extension.SearchCallScope
                    ) {
                        container.extensionService.guarded(handle) {
                            it.search(query, 1)
                        }
                    }
                },
                onResult = { handle, result ->
                    val outcome = result.getOrNull()
                    when {
                        outcome is AppResult.Ok &&
                            outcome.value.books.isNotEmpty() -> {
                            val group = GlobalSearchGroup(
                                sourceName = handle.source.name,
                                extensionId = handle.extension.id,
                                sourceId = handle.source.id,
                                books = outcome.value.books,
                                kind = container.bookKindResolver
                                    .kindOf(handle)
                            )
                            _state.value = _state.value.copy(
                                groups = _state.value.groups + group,
                                workCounts = _state.value.groups
                                    .plus(group)
                                    .flatMap { it.books }
                                    .groupingBy {
                                        app.xreader.data.extension
                                            .WorkMatcher
                                            .normaliseTitle(it.title)
                                    }
                                    .eachCount()
                            )
                        }
                        outcome is AppResult.Err || outcome == null -> {
                            _state.value = _state.value.copy(
                                failedSources =
                                    _state.value.failedSources +
                                        handle.source.name
                            )
                        }
                        else -> Unit
                    }
                },
                onProgress = { done, total ->
                    _state.value = _state.value.copy(
                        progressDone = done, progressTotal = total
                    )
                },
                onFootnotes = { footnotes ->
                    _state.value = _state.value.copy(
                        didntAnswerSources = footnotes.didntAnswer
                            .map { it.source.name },
                        notReachedSources = footnotes.notReached
                            .map { it.source.name }
                    )
                }
                )
            } finally {
                // On CANCELLATION the local scan stops with the
                // search — it never runs on behind a dead search.
                // On normal completion it is left to land: its
                // library sections publish when ready, below the
                // streamed source groups.
                if (!isActive) libraryJob.cancel()
            }
            if (isActive) {
                // Code 141 (C7/C8b): per-source names never
                // render as page text anymore — the deduped
                // failed-source names are recorded ONCE here,
                // at search completion (never at the per-source
                // append above), chunked for DiagnosticLog.
                recordFailedSourcesToLog(
                    (_state.value.failedSources +
                        _state.value.didntAnswerSources +
                        _state.value.notReachedSources).distinct()
                )
                _state.value = _state.value.copy(searching = false)
            }
          } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
          } catch (failure: Exception) {
            // Patch 1: a fan-out that throws ends with a
            // plain failure line, never a stuck spinner or
            // a silent blank page.
            _state.value = GlobalSearchContract.failed(_state.value)
          }
        }
    }

    /** v1.3.2 (scope D): leave the results view — back to the
     * plain Explore list. */
    fun clearSearch() {
        cancelSearch()
        _state.value = _state.value.copy(
            query = "", searched = false, searching = false,
            groups = emptyList(), failedSources = emptyList(),
            libraryBooks = emptyList(), libraryKinds = emptyMap(),
            contentHits = emptyList(),
            progressDone = 0, progressTotal = 0, searchingLibrary = false,
            notice = null
        )
    }

    /** Code 141 (C7): record deduped failed-source names to
     * the tree's one recorder, joined and split into entries
     * of at most 330 chars, at most 5 entries, in order —
     * DiagnosticLog's own caps (5 entries, 340-char message)
     * stand unchanged. */
    private fun recordFailedSourcesToLog(names: List<String>) {
        if (names.isEmpty()) return
        names.joinToString(", ")
            .chunked(330)
            .take(5)
            .forEach { chunk ->
                app.xreader.data.extension.DiagnosticLog.record(
                    "global-search",
                    "sources that didn't answer: $chunk"
                )
            }
    }

    fun openBook(group: GlobalSearchGroup, book: SourceBook) {
        viewModelScope.launch {
            val handle = container.extensionService
                .source(group.extensionId, group.sourceId)
                .getOrNull() ?: return@launch
            when (val result = container.sourceBookSync.openBook(handle, book)) {
                is AppResult.Ok -> _openedBook.emit(result.value.id)
                is AppResult.Err -> _state.value =
                    _state.value.copy(
                        notice = "That book couldn't be opened " +
                            "from its source. Try again, or open " +
                            "the source itself."
                    )
            }
        }
    }

    companion object {
        fun factory(container: AppContainer) =
            object : androidx.lifecycle.ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    GlobalSearchViewModel(container) as T
            }
    }
}

/**
 * Code 121 (W4, scratch S8): the Material 3 global-search
 * results — the search view under Explore's search bar. Results
 * are grouped by source (header: avatar + name + count), hits
 * are R1-style wide cards with the in-library badge, the library
 * and downloaded-content matches stand as their own groups
 * first, and the streaming states are honest: while the fan-out
 * runs, a wavy line + the progress words; sources that
 * failed get ONE nameless line ("Some sources didn't
 * answer.") and the one nameless Retry door re-runs the
 * search. (Code 141, C9: per-source names never render as
 * page text — the view model still tracks failures by name
 * for DiagnosticLog, and Retry is the one search-level
 * door — no per-source retry exists to wire.)
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun M3SearchResults(
    state: GlobalSearchUiState,
    coverFile: (String?) -> java.io.File?,
    onOpenLibraryBook: (Long) -> Unit,
    onOpenGroupBook: (GlobalSearchGroup, app.xreader.extensionapi.SourceBook) -> Unit,
    onOpenSource: (extensionId: Long, sourceId: String) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    /** Patch B (gap 30): stop the fan-out while a search runs —
     * the same cancel path Nocturne's Cancel button calls
     * (GlobalSearchViewModel.cancelSearch). */
    onCancel: () -> Unit = {}
) {
    // Code 124 (D20): the results' tail repays the shell's
    // dock clearance (the Material 3 design's floating pill
    // publishes 100dp; docked shells publish 0).
    val dockClearance = app.xreader.ui.theme.LocalDockClearance.current
    androidx.compose.foundation.lazy.LazyColumn(
        modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = androidx.compose.foundation.layout
            .PaddingValues(
                start = 16.dp, end = 16.dp, top = 8.dp,
                bottom = dockClearance + 8.dp
            )
    ) {
        if (state.notice != null) {
            item(key = "m3gs-notice") {
                Text(
                    state.notice!!,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
        if (state.searching) {
            item(key = "m3gs-progress") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    androidx.compose.material3.LinearWavyProgressIndicator(
                        Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            SearchProgressLine.text(
                                done = state.progressDone,
                                total = state.progressTotal,
                                searchingLibrary = state.searchingLibrary
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        // Gap 30: Cancel while a search runs.
                        androidx.compose.material3.TextButton(
                            onClick = onCancel
                        ) { Text("Cancel") }
                    }
                }
            }
        }
        if (state.libraryBooks.isNotEmpty()) {
            item(key = "m3gs-lib-head") {
                M3GroupHeader("In your library")
            }
            items(state.libraryBooks, key = { "m3gs-lib-${it.id}" }) { book ->
                M3WideBookCard(
                    title = book.title,
                    author = book.author.takeIf { it.isNotBlank() },
                    coverModel = coverFile(book.coverPath)
                        ?.takeIf { it.exists() },
                    inLibrary = true,
                    onClick = { onOpenLibraryBook(book.id) }
                )
            }
        }
        if (state.contentHits.isNotEmpty()) {
            item(key = "m3gs-hits-head") {
                M3GroupHeader("Inside your downloads")
            }
            items(
                state.contentHits,
                key = { "m3gs-hit-${it.bookId}-${it.chapterIndex}" }
            ) { hit ->
                M3WideBookCard(
                    title = hit.bookTitle,
                    author = hit.chapterTitle,
                    coverModel = null,
                    inLibrary = true,
                    // Gap 31: the matched-text snippet.
                    snippet = hit.snippet,
                    onClick = { onOpenLibraryBook(hit.bookId) }
                )
            }
        }
        for (group in state.groups) {
            item(key = "m3gs-head-${group.extensionId}-${group.sourceId}") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
                ) {
                    M3InitialAvatar(group.sourceName, size = 32)
                    Text(
                        group.sourceName,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 10.dp),
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style
                            .TextOverflow.Ellipsis
                    )
                    Text(
                        "${group.books.size}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(
                group.books,
                key = { "m3gs-book-${group.sourceId}-${it.id}" }
            ) { book ->
                val workKey = app.xreader.data.extension.WorkMatcher
                    .normaliseTitle(book.title)
                val copies = state.workCounts[workKey] ?: 1
                M3WideBookCard(
                    title = book.title,
                    author = book.author?.takeIf { it.isNotBlank() },
                    coverModel = book.coverUrl
                        ?.takeIf { it.isNotBlank() },
                    inLibrary = workKey in state.libraryKeys,
                    // Gap 32: the "On N sources" count.
                    metaLine = if (copies > 1) {
                        "On $copies sources"
                    } else {
                        null
                    },
                    onClick = { onOpenGroupBook(group, book) }
                )
            }
            item(key = "m3gs-more-${group.extensionId}-${group.sourceId}") {
                androidx.compose.material3.TextButton(
                    onClick = {
                        onOpenSource(group.extensionId, group.sourceId)
                    }
                ) { Text("More from ${group.sourceName}") }
            }
        }
        // Code 141 (C9): per-source names never render as
        // page text — the failed, didn't-answer and
        // not-reached lists collapse into ONE nameless line
        // plus ONE nameless retry action. The retry loops
        // the same per-source retry call the old per-name
        // rows used (the search-level [onRetry]), once per
        // source that didn't answer, so retry capability is
        // preserved with the names gone. (The names live in
        // DiagnosticLog — recorded at search completion.)
        val didntAnswerCount = state.failedSources.size +
            state.didntAnswerSources.size +
            state.notReachedSources.size
        if (didntAnswerCount > 0 && !state.searching) {
            item(key = "m3gs-didnt-answer") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Some sources didn't answer.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme
                            .onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    androidx.compose.material3.TextButton(
                        // Patch 1: ONE retry run — the old
                        // repeat() fired the whole search once
                        // per failed source, each cancelling
                        // the last.
                        onClick = onRetry
                    ) { Text("Retry the ones that didn't answer") }
                }
            }
        }
        if (!state.searching && state.searched &&
            state.notice == null &&
            state.groups.isEmpty() && state.libraryBooks.isEmpty() &&
            state.contentHits.isEmpty()
        ) {
            item(key = "m3gs-empty") {
                Text(
                    "Nothing found for “${state.query}”. " +
                        "Try a different word, or check the spelling.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 16.dp)
                )
            }
        }
    }
}
