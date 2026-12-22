package app.xreader.ui.reader
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.xreader.core.error.AppResult
import app.xreader.core.motion.SpringMotionEngine
import app.xreader.data.db.Bookmark
import app.xreader.data.db.Chapter
import app.xreader.data.db.Highlight
import app.xreader.data.db.ReadingProgress
import app.xreader.data.engine.BookEngine
import app.xreader.data.engine.LocalFileMissingException
import app.xreader.data.engine.LocalPasswordRequiredException
import app.xreader.data.engine.LocatorJson
import app.xreader.data.engine.PdfPageFilter
import app.xreader.data.engine.PdfSession
import app.xreader.data.engine.PdfStripState
import app.xreader.data.prefs.VoiceEngine
import androidx.datastore.preferences.core.edit
import app.xreader.data.prefs.settingsDataStore
import app.xreader.data.reader.EdgeVoiceTable
import app.xreader.data.reader.MlKitEyeTracker
import app.xreader.data.reader.OverlayPlayer
import app.xreader.data.reader.ReadAloudController
import app.xreader.data.reader.SoundscapePlayer
import app.xreader.di.AppContainer
import app.xreader.domain.content.ChapterBlock
import app.xreader.domain.content.ChapterContent
import app.xreader.domain.reader.BookDocument
import app.xreader.domain.reader.ChapterEndWall
import app.xreader.domain.reader.ChapterText
import app.xreader.domain.reader.FocusState
import app.xreader.domain.reader.FocusTimer
import app.xreader.domain.reader.LayoutAheadPolicy
import app.xreader.domain.reader.OverlaySync
import app.xreader.domain.reader.PageLocator
import app.xreader.domain.reader.PageTurnTier
import app.xreader.domain.reader.PageTurnTiers
import app.xreader.domain.reader.ChapterTransition
import app.xreader.domain.reader.ReaderConfig
import app.xreader.domain.reader.ReaderMode
import app.xreader.domain.reader.SessionTracker
import app.xreader.domain.reader.SleepMode
import app.xreader.domain.reader.StreamWindowPlanner
import app.xreader.domain.reader.Soundscape
import app.xreader.domain.reader.TermPair
import app.xreader.domain.reader.TermReplacer
import app.xreader.ui.localreader.PdfDocSettings
import app.xreader.ui.localreader.PdfStripSpeech
import app.xreader.ui.localreader.SelectionHighlightStore
import app.xreader.ui.localreader.SpeechSink
import app.xreader.ui.localreader.StoredSelectionHighlight
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

// Code map: Reader UI state types, split verbatim from ReaderViewModel.kt. Owns: PageHint, search hits, PdfReaderState, ReaderUiState, FocusUiState, segment/settings-scope enums. Must never break: field names/defaults the screens and tests read.

/** Where a freshly loaded chapter should open. */
enum class PageHint { FIRST, LAST, OFFSET }

/** v1.7 Patch 3 (Item 4b): one in-book search hit on the core
 * road — the chapter it lives in and its char offset there,
 * with the snippet the results list shows. */
data class CoreSearchHit(
    val chapterIndex: Int,
    val chapterId: Long,
    val chapterTitle: String,
    val charOffset: Int,
    val snippet: String
)

/** v1.7 OE-1: a PDF's reading mode inside the one reader —
 * the printed pages, or one page's Reflow text (R8). The
 * mode is per-session only: a PDF opens in PAGES every
 * time (R6) and nothing stores the choice. */
enum class PdfReadMode { PAGES, REFLOW }

/** v1.7 OE-1 (R18): one in-book search hit in a PDF — the
 * page it lives on and its char offset within the
 * representation that was searched ([reflow] says which:
 * the page's Reflow text in Reflow mode, the page's strip
 * text in Pages mode). */
data class PdfSearchHit(
    val page: Int,
    val charOffset: Int,
    val snippet: String,
    val query: String,
    val reflow: Boolean
)

/** v1.7 OE-1 (R18): a search hit's mark on the current
 * page — page + [start, end) char range in the searched
 * representation. The Reflow surface renders it on its
 * page; since MR-2b the Pages surface draws it too, via
 * the page's char geometry — and [setPdfMode] clears the
 * mark on every switch, because the offsets belong to the
 * representation that was searched. */
data class PdfSearchMark(
    val page: Int,
    val start: Int,
    val end: Int
)

/** v1.7 OE-1: the core reader's PDF state — one open
 * [PdfSession], one current-page variable serving both
 * modes (R15), and the mode's own state. Published only
 * for a local in-place PDF; null for every other book. */
sealed interface PdfReaderState {
    data object Loading : PdfReaderState

    /** The book asks for a password (K5): the screen
     * prompts and retries through the ViewModel. */
    data object PasswordRequired : PdfReaderState

    data class Failed(val message: String) : PdfReaderState

    data class Ready(
        val session: PdfSession,
        /** The page the book opened on (the surfaces'
         * first-composition seat). */
        val initialPage: Int,
        /** THE current page — both modes read and write
         * this one variable (R15). */
        val page: Int,
        val pageCount: Int,
        val mode: PdfReadMode,
        /** The PDF page settings (PrefPdf analogue),
         * per book — Pages mode's own set (R21). */
        val settings: PdfDocSettings,
        val stripState: PdfStripState,
        /** Whether the book has a usable text layer:
         * null while the strip is still landing; false
         * is R22's scanned verdict (Pages only, the
         * honest line at the switch). */
        val textAvailable: Boolean?,
        /** The outline title at-or-before [page]. */
        val anchorTitle: String?,
        /** (page + in-page fraction) / pageCount. */
        val bookFraction: Float,
        /** The current page's Reflow content, prepared
         * when Reflow shows it (R9); null outside Reflow
         * or before preparation lands. */
        val reflowContent: ChapterContent?,
        /** Reflow is waiting on the strip or on this
         * page's preparation. */
        val reflowPreparing: Boolean,
        /** AUTO contrast's resolved filter for the page
         * on screen, reported by the page cells (the
         * settings section's night toggle lands opposite
         * it). */
        val autoResolvedFilter: PdfPageFilter
    ) : PdfReaderState
}

/** v1.7 Moon+ standard fix (Part 2): one entry of the
 * book's own table of contents, bridged to the landed
 * chapter list — the label as the book prints it, the
 * chapter (segment) index it opens, and the char offset
 * inside that chapter (its fragment anchor's position, or
 * 0 when the entry carries no fragment). Published with
 * the open, atomically with the chapters themselves, so
 * the Contents sheet and the chrome counters never flip
 * mid-session. */
data class ReaderTocEntry(
    val label: String,
    val chapterIndex: Int,
    val charOffset: Int
)

data class ReaderUiState(
    val bookTitle: String = "",
    val chapters: List<Chapter> = emptyList(),
    val chapterIndex: Int = 0,
    val chapterText: ChapterText? = null,
    /** One-shot restore request for the renderers (char offset + hint). */
    val restoreOffset: Int = 0,
    val restoreScrollFraction: Float = 0f,
    val restoreHint: PageHint = PageHint.OFFSET,
    val restoreGeneration: Int = 0,
    val loading: Boolean = true,
    /** v1.5.10 (B4): the chapter-text wait has crossed the
     * honest bound (SourceBookSync.CHAPTER_PENDING_UI_BOUND_MS)
     * — the loading surface says "Still loading — this chapter
     * is taking long" instead of spinning inertly. Back still
     * works: leaving cancels the wait exactly as before. */
    val stalled: Boolean = false,
    val errorMessage: String? = null,
    /** v1.0.6.2 (F3): the error came from a live chapter fetch
     * that can simply be retried (the error block offers it). */
    val chapterFetchFailed: Boolean = false,
    /** v1.5.5 (§4): the chapter belongs to a local import whose
     * completion job is still extracting it — the screen shows
     * the live "Preparing chapter…" state (not an error), and
     * the load retries itself when the chapter lands. */
    val preparingChapter: Boolean = false,
    /** v1.3.2 (A2): the fetch failed at a site check or a sign-in
     * gate — the error block offers the one-time hand-off screen
     * for this kind instead of only "Try again". */
    val sessionNeed: app.xreader.data.extension.SessionNeed.Kind? = null,
    /** v1.3.4 (U3): the sanctioned screen's target page for the
     * current [sessionNeed] — the source's READER page for the
     * failed chapter, when its config declares one (its check
     * widget lives there). Null = the site root, as before. */
    val sessionTargetUrl: String? = null,
    /** v1.3.4 (U3): the v2 classification of the current fetch
     * failure. TEMPORARILY_UNAVAILABLE and DNS_FAILURE carry
     * NO session action by construction ([sessionNeed] stays
     * null for them) — the error block offers Retry only. */
    val fetchKind: app.xreader.data.extension.FetchClassification.Kind? = null,
    /** Live position (char offset in the current chapter). */
    val positionOffset: Int = 0,
    val bookFraction: Float = 0f,
    val chapterFraction: Float = 0f,
    val minutesLeftInChapter: Int = 0,
    val minutesLeftInBook: Int = 0,
    val hasOverlay: Boolean = false,
    val overlayTextId: String? = null,
    val currentPositionBookmarked: Boolean = false,
    val pageTurnTier: PageTurnTier = PageTurnTier.FULL,
    val isImageBook: Boolean = false,
    // ── v1.7 Moon+ document engine (Item 1) ──────────────────
    // The document is the book's chapter list as SEGMENTS, one
    // per chapter, keyed by chapter ID (never a bare index — a
    // mid-session chapter-list change must not rebind a key).
    // Segment state is DERIVED from the chapter row plus the
    // fetch machinery and published per segment; it is never
    // persisted. The windowed stream these fields replace is
    // retired: there is no window and no stream to re-enter.
    /** Every segment's state, keyed by chapter id. */
    val segmentStates: Map<Long, SegmentState> = emptyMap(),
    /** Display copies of the RESIDENT segments, keyed by
     * chapter id — what the document surface renders. */
    val segmentTexts: Map<Long, ChapterText> = emptyMap(),
    /** FAILED segments' honest reasons, keyed by chapter id. */
    val segmentFailedReasons: Map<Long, String> = emptyMap(),
    /** v1.7 Moon+ standard fix (Part 1): the segments whose
     * own text opens with its own title (decided by the
     * ViewModel at fill time from the ORIGINAL text — A2),
     * keyed by chapter id. The surface composes NO app
     * header for these: the book's own heading stands
     * alone, as the book made it. An undecided (unfilled)
     * segment is never in this set AND composes no header
     * either, so no header can pop at fill landing. */
    val segmentsWithOwnTitle: Set<Long> = emptySet(),
    /** Part 2: the book's own TOC, bridged to the landed
     * chapters — empty for every book without a prepared-
     * EPUB TOC (novels, unprepared books, TOC-less EPUBs),
     * which is exactly the signal the Contents sheet and
     * the counters use to stay on today's behaviour. */
    val tocEntries: List<ReaderTocEntry> = emptyList(),
    /** MR-4 (R5): the landed chapters' Contents depth
     * (parallel to `chapters`), read from the importer's
     * chapter-levels record at open. Empty = flat (every
     * book today except FB2); published only when the
     * record's fingerprint matches the Book row's AND its
     * size matches the landed chapter count. */
    val chapterLevels: List<Int> = emptyList(),
    /** Part 3: the open book is a local EPUB (prepared or
     * not — the document surface only ever serves the
     * prepared ones, and the chapter-end wall's FOR_EPUB
     * scope reads this flag through that surface). */
    val isEpubBook: Boolean = false,
    /** MR-6: the open book is a local TXT — gates the TXT-only
     * render trims (Item 9) and the Contents re-detect door
     * (Item 7). */
    val isTxtBook: Boolean = false,
    /** MR-6 Item 7: the re-detect door can work — a local TXT
     * whose source file is still there. False shows the door
     * disabled with the file-gone words. */
    val redetectAvailable: Boolean = false,
    /** MR-6 Item 7: a re-detection is running. */
    val redetectBusy: Boolean = false,
    /** MR-6 Item 7: the confirmation line after a re-detection
     * ("Chapters re-detected: 24 → 31. Place kept. …"), shown in
     * the Contents sheet until dismissed. */
    val redetectNote: String? = null,
    /** The resident run's chapter ids (Item 7) — the UI-side
     * layout worker evicts a segment's records when its id
     * leaves this set (Item 2, A4). */
    val residentSegmentIds: Set<Long> = emptySet(),
    /** Layout-ahead candidates (Item 2): the resident run's
     * display texts in distance order from the anchor, anchor
     * first — the UI-side worker measures them ahead into the
     * shared layout store. */
    val layoutAheadCandidates: List<Pair<Long, ChapterText>> = emptyList(),
    /** "This book / All books" settings scope (R18). */
    val settingsScope: ReaderSettingsScope = ReaderSettingsScope.ALL_BOOKS,
    val hasBookOverride: Boolean = false,
    /** True when the text on screen is the RAW translation, not the
     * book's own text (Phase 5). The original is never overwritten. */
    val showingTranslation: Boolean = false,
    /** Dec-7 update (§D3, Goldfish C-20): the one-shot achievement
     * toast line for the reader — set from a settle result's
     * newAchievements at BOTH settle sites, consumed by the screen
     * after it shows. Null = no toast. */
    val achievementToast: String? = null,
    /** Dec-7 update (§D3): private (Incognito) reading suppresses
     * the achievement toast — Incognito keeps no stats. No
     * Incognito entry point exists in the tree yet, so nothing
     * sets this today; the guard stands ready at the publish
     * site and defaults to ordinary reading. */
    val incognitoReading: Boolean = false,
    /** v1.0.6 (W3.4): one-shot plain note when this book's source
     * reads through the browser view — shown once per source per
     * session via the reader's transient notice, then consumed. */
    val browserViewNotice: String? = null,
    /** P0 (Reader Terms): this book's OWN term pairs, for the
     * settings sheet's "Terms for this book" editor. The global
     * list is edited from Settings, not here. */
    val bookTerms: List<TermPair> = emptyList(),
    /** Code 122 (audit #23): the GLOBAL term pairs, for the
     * Replace dialog's "All books" scope row — its save door
     * is [ReaderViewModel.setGlobalTerms]. */
    val globalTerms: List<TermPair> = emptyList(),
    // ── Manga programme (slice M2) ───────────────────────────
    /** The open chapter's pages when it is an IMAGE chapter
     * (a MANGA source's chapter): ReaderScreen renders the
     * image reader instead of the text renderers while this
     * is set. Sourced from the chapter's ORIGINAL content in
     * the same state copy that sets the chapter text, so a
     * chapter turn can never pair one chapter's text with
     * another's pages. Null for every text chapter. */
    val mangaPages: app.xreader.domain.content.ChapterPages? = null,
    /** The chapter [mangaPages] belongs to (same copy). */
    val mangaChapterId: Long? = null,
    // ── v1.7 OE-4: the local CBZ/CBR page world ─────────────
    /** A local CBZ/CBR read in THIS reader (the "CBZ opens
     * in: Book reader" option, or the automatic fallback from
     * the manga reader): the chapter's stored page assets in
     * reading order (plain base names, resolved through the
     * same asset door as chapter images). ReaderScreen renders
     * the page world while this is non-empty. Empty for every
     * other book and chapter. */
    val cbzPages: List<String> = emptyList(),
    /** The current page inside [cbzPages] — the place is a
     * page number, kept in the progress row in the manga
     * reader's own shape (scrollFraction = page/(pages−1)),
     * so the two readers hand the place to each other. */
    val cbzPage: Int = 0,
    /** The resolved image-reading mode for THIS book: its own
     * override when one is set, else the global default
     * (option-scope rule — see [MangaModeResolution]). */
    val imageMode: app.xreader.domain.reader.ImageReaderMode =
        app.xreader.domain.reader.ImageReaderMode.WEBTOON,
    /** v1.5.0 (Part C): the manga reader's FULL resolved
     * settings for this book (global defaults + this series'
     * overrides — see [MangaSettings.resolve]). Republished
     * with [imageMode] whenever either layer changes. */
    val mangaSettings: MangaSettings = MangaSettings.resolve(
        app.xreader.domain.reader.ReaderConfig(),
        app.xreader.data.prefs.BookReaderOverride(),
        app.xreader.domain.reader.ImageReaderMode.WEBTOON
    ),
    /** v1.5.0 (Part C): this series carries at least one
     * manga override (the in-reader sheet's reset row). */
    val mangaHasOverrides: Boolean = false,
    /** True on the low-RAM (MINIMAL) performance tier: manga
     * pages then decode downscaled to screen width. */
    val imageLowRam: Boolean = false,
    // ── v1.7 Patch 2 (item 2b) ───────────────────────────────
    /** The tier gate for layout-ahead (FULL + STANDARD on,
     * MINIMAL off — LayoutAheadPolicy), resolved by the
     * ViewModel, which already reads the tier for prefetch.
     * Under the document engine the candidates are
     * [layoutAheadCandidates] above; the gate is unchanged. */
    val layoutAheadEnabled: Boolean = false
) {
    val chapter: Chapter? get() = chapters.getOrNull(chapterIndex)
    val hasPrevious: Boolean get() = chapterIndex > 0
    val hasNext: Boolean get() = chapterIndex < chapters.lastIndex
}

data class FocusUiState(
    val state: FocusState = FocusState.IDLE,
    val remainingMs: Long = 0L,
    val durationMinutes: Int = FocusTimer.DEFAULT_MINUTES,
    val soundscape: Soundscape = Soundscape.NONE,
    val completedUninterrupted: Boolean = false
)

/**
 * v1.7 Moon+ document engine (Item 1): one segment's state in
 * the document. Derived, never persisted:
 * RESIDENT — its text is held and it renders its blocks;
 * LOADING — a parse or a live fetch is in flight (or a stored
 * copy stands ready to parse) and it renders the small
 * in-flow loading row;
 * MISSING — no copy on the phone and nothing in flight; it
 * renders the honest not-downloaded row with a download door;
 * FAILED — its last fill ended without a copy; it renders the
 * in-flow FAILED row with the reason and a retry door, and it
 * never auto-refills from composition (its retry is explicit).
 */
enum class SegmentState { RESIDENT, LOADING, MISSING, FAILED }

/** R18 settings scope: where a reader-settings change lands. */
enum class ReaderSettingsScope { ALL_BOOKS, THIS_BOOK }

