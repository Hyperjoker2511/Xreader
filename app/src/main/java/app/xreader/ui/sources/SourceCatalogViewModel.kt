package app.xreader.ui.sources

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.xreader.core.error.AppResult
import app.xreader.core.error.ErrorText
import app.xreader.data.extension.SourceHandle
import app.xreader.di.AppContainer
import app.xreader.extensionapi.SourceBook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

enum class CatalogMode { POPULAR, LATEST, SEARCH }

/**
 * v1.5.10 (H3): the catalogue surface's progressive shape —
 * the standing rule made a pure verdict: stored rows render
 * in the FIRST frame; a pending fetch rides ALONGSIDE them
 * ("updating…"), never INSTEAD of them; and no empty/failed
 * verdict is possible while a fetch is merely pending. The
 * screen's branches are this function's arms, and the gate
 * (V1510ProgressiveSurfaceTest) pins the table — including
 * the hang-fixture arm: books present + loading forever =
 * CONTENT_UPDATING, never ERROR or EMPTY.
 */
enum class CatalogueSurfaceMode {
    LOADING_EMPTY, CONTENT, CONTENT_UPDATING, ERROR_EMPTY, EMPTY
}

fun catalogueSurfaceMode(state: CatalogUiState): CatalogueSurfaceMode =
    when {
        state.books.isNotEmpty() && state.loading ->
            CatalogueSurfaceMode.CONTENT_UPDATING
        state.books.isNotEmpty() ->
            CatalogueSurfaceMode.CONTENT
        state.loading ->
            CatalogueSurfaceMode.LOADING_EMPTY
        state.errorMessage != null ->
            CatalogueSurfaceMode.ERROR_EMPTY
        else -> CatalogueSurfaceMode.EMPTY
    }

data class CatalogUiState(
    val sourceName: String = "",
    val baseUrl: String = "",
    /** Manga programme (M1): this source's content-rating
     * badge ("Mixed" / "18+"; null = Safe or not rated) —
     * shown on the source's own page. */
    val ratingBadge: String? = null,
    val mode: CatalogMode = CatalogMode.POPULAR,
    /** 1.9.1 honest tabs: which lists this source really
     * has. The screen shows only those tabs. */
    val supportsPopular: Boolean = true,
    val supportsLatest: Boolean = true,
    val query: String = "",
    val books: List<SourceBook> = emptyList(),
    val page: Int = 1,
    val hasNext: Boolean = false,
    val loading: Boolean = false,
    /** v1.3.0 (device spot-check fix): a load for the CURRENT
     * mode/query has completed at least once. The end-of-list
     * label may only render when this is true — on a slow
     * connection the first screenshot of v1.3.0 showed
     * "That's everything here" over a catalogue that was
     * still loading, falsely declaring the list finished. */
    val loadCompleted: Boolean = false,
    val errorMessage: String? = null,
    val openingBookId: String? = null,
    /** v1.3.2 (scope A2): the session hand-off the current
     * failure calls for — the failure card offers the
     * one-time solve/sign-in screen as its primary door. */
    val sessionNeed: app.xreader.data.extension.SessionNeed.Kind? = null,
    /** 1.9.14: the UNPROVEN unlock option, kept separate
     * from [sessionNeed] (proven evidence only). An offer
     * may show the Sign in / Unlock door; it may never
     * borrow human-check / sign-in copy. */
    val offerUnlock: app.xreader.data.extension.SessionNeed.Kind? = null,
    /** v1.5.0 (A7ii): a saved session EXISTS for this source
     * — the empty catalogue state reads differently with one
     * (signed-in-but-still-empty) than without (never a
     * re-ask for a passed check either way). */
    val hasSession: Boolean = false,
    /** 1.9.9: the EXACT list page that just failed (same
     * Popular/Latest/search leg, same page/query) — the
     * Sign in / Unlock screen opens THIS page, never the
     * homepage, so a check solved there is solved for the
     * page that was actually blocked. Null when the source
     * has no declarative list page to name. */
    val unlockTargetUrl: String? = null,
    /** v1.3.2 (item 77): the failure is simply "this source is
     * switched off" — the card offers to turn it back on and
     * retry in one tap. */
    val sourceOff: Boolean = false,
    /** v1.3.4 (U4): the v2 classification of the current load
     * failure — TEMPORARILY_UNAVAILABLE / DNS_FAILURE get
     * their honest words and a Retry; a session action rides
     * along only under [CatalogueCopy.offersSessionAction]'s
     * rules. Raw codes never reach the screen. */
    val fetchClassification:
        app.xreader.data.extension.FetchClassification.Result? = null,
    /** Keiyoushi player (K5): the handle is a player source —
     * its Filters / Source settings doors show under the mode
     * chips. Native kinds never show them (their settings live
     * on their own pages, as before). */
    val isPlayerSource: Boolean = false,
    /** K5: the source offers filters (its filter list is
     * non-empty) — the Filters door shows. */
    val hasFilters: Boolean = false,
    /** K5: how many filters currently differ from the
     * source's defaults — the Filters chip's count, and its
     * selected look while any are in force. */
    val activeFilterCount: Int = 0,
    /** K5: the filter sheet is open. */
    val filterSheetOpen: Boolean = false,
    /** Code 122 (R20, audit item #9): the library key set —
     * normalised titles (WorkMatcher.normaliseTitle, the same
     * key the global search's in-library badge uses) of books
     * that are library members and not merged away. The M3
     * catalogue card badges a book whose normalised title is
     * in this set. NOTE: there is still no latest-chapter
     * datum — SourceBook carries none and no source listing
     * provides one — so the card's latest-chapter line stays
     * unbuilt rather than invented (D-121-W4-2, half). */
    val libraryKeys: Set<String> = emptySet(),
    /** 1.9.13 stale honesty: cached rows are on screen
     * and the refresh behind them FAILED or timed out.
     * The rows stay (never blank a filled catalogue),
     * but they are labelled plainly as the last list we
     * got, with a Try again door — a failed Latest
     * refresh must never silently pose as fresh
     * (NovelArchive "old novels"). Null = rows are as
     * fresh as the last completed load. */
    val staleNotice: String? = null
)

/**
 * v1.3.4 (U4): the catalogue's failure/empty copy decisions,
 * pure so a JVM test can pin them.
 *
 * Rules: an availability failure (503 "temporarily
 * unavailable" / 429 "too many requests") and a DNS failure
 * ("couldn't find the site's address") are stated honestly
 * and lead with Retry — a sign-in/check action may ride
 * along ONLY when the classification itself is a session
 * kind, or (DNS on a gated source) as a secondary action;
 * it never replaces the truth. An empty listing on a gated
 * source states the reason as UNKNOWN.
 */
object CatalogueCopy {

    /** v1.5.3 (finding #2, item 6): the shape-miss words —
     * the load DID answer, and its page carried data; the
     * app's declared shape just couldn't read it. Distinct
     * from every empty-catalogue state above. */
    const val SHAPE_MISS_MESSAGE =
        "This source's page shape isn't understood yet — " +
            "its page carried data the app couldn't read."

    /** v1.5.3 (finding #6, item 19): the catalogue-load
     * backstop's words — the load was given every budget the
     * transport owns and still didn't finish. */
    const val TIMEOUT_MESSAGE =
        "This source took too long to answer — try again."

    /** True when a failure's detail carries the engine's
     * shape-miss marker (item 6: the typed detail the view
     * model maps to [SHAPE_MISS_MESSAGE]). */
    fun isShapeMiss(detail: String?): Boolean =
        detail != null &&
            app.xreader.data.extension.DeclarativeSource
                .SHAPE_MISS_MARKER in detail

    fun emptyMessage(
        need: app.xreader.data.extension.SessionNeed.Kind?,
        isSearch: Boolean,
        hasSession: Boolean = false
    ): String = when {
        isSearch ->
            "No matches in this source — try a different title."
        // 1.9.2: an empty list is NOT evidence of a
        // sign-in wall — never mislead with that guess.
        // The solve/sign-in door still shows when real
        // challenge evidence exists (sessionNeed).
        need != null ->
            "Nothing came back from this source — its " +
                "list read empty. Try again, or open the " +
                "source page if it keeps happening."
        // v1.5.0 (A7ii): a session EXISTS and the catalogue
        // still came back empty — a different state from
        // "no session", with different words, and never a
        // re-ask for a check already passed.
        hasSession ->
            "You're signed in for this source, but its " +
                "catalogue still came back empty. The site " +
                "may have changed how it lists its books, or " +
                "the sign-in may have expired — try again, " +
                "and if it keeps happening the source's page " +
                "has the sign-in door."
        else ->
            "This source's catalogue came back empty — " +
                "the site may have changed how it lists " +
                "its books."
    }

    /** The honest failure words for a classified load
     * failure, or null when the classification carries no
     * special words (the caller falls back to its ordinary
     * copy). Never contains a raw transport code. */
    fun failureMessage(
        classification:
            app.xreader.data.extension.FetchClassification.Result?
    ): String? = when (classification?.kind) {
        app.xreader.data.extension.FetchClassification
            .Kind.TEMPORARILY_UNAVAILABLE -> {
            val wait = retryWaitSuffix(
                classification.retryAfterSeconds
            )
            if (classification.rateLimited) {
                "Too many requests — the site asked us to " +
                    "slow down.$wait"
            } else {
                // v1.5.40 (honest error words): an outage says
                // the site isn't answering — the address/DNS
                // sentence belongs to DNS failures only.
                "The site isn't answering right now." +
                    wait.ifEmpty { " Try again in a little while." }
            }
        }
        app.xreader.data.extension.FetchClassification
            .Kind.SHAPE_MISS -> SHAPE_MISS_MESSAGE
        app.xreader.data.extension.FetchClassification
            .Kind.TOO_LARGE ->
            "This source's page was too large to load — " +
                "try again in a little while."
        app.xreader.data.extension.FetchClassification
            .Kind.BAD_JSON ->
            "This source answered in a form the app " +
                "couldn't read — try again, or open the " +
                "source page if it keeps happening."
        app.xreader.data.extension.FetchClassification
            .Kind.DNS_FAILURE ->
            "This source didn't answer: " +
                app.xreader.data.extension.FetchClassification
                    .DNS_MARKER +
                " — the name didn't resolve. Try again in a " +
                "little while."
        else -> null
    }

    /** 1.9.14: ONE headline rule for both faces.
     * Human-check words only on a proven SESSION_CHECK,
     * sign-in words only on a proven SIGN_IN. An unproven
     * unlock offer never reaches this function. */
    fun failureHeadline(
        classification:
            app.xreader.data.extension.FetchClassification.Result?,
        provenNeed:
            app.xreader.data.extension.SessionNeed.Kind?,
        errorMessage: String,
        sourceOff: Boolean = false
    ): String = when {
        sourceOff ->
            "This source is switched off, so it can't " +
                "load its books."
        classification?.kind ==
            app.xreader.data.extension.FetchClassification
                .Kind.SESSION_CHECK ||
            (classification == null &&
                provenNeed ==
                app.xreader.data.extension.SessionNeed
                    .Kind.SITE_CHECK) ->
            "This site is showing a human check. Solve " +
                "it once and Xreader keeps the session — " +
                "after that, reading works as normal."
        classification?.kind ==
            app.xreader.data.extension.FetchClassification
                .Kind.SIGN_IN ||
            (classification == null &&
                provenNeed ==
                app.xreader.data.extension.SessionNeed
                    .Kind.SIGN_IN) ->
            "This site needs you to sign in before it " +
                "will share its books. Sign in once on " +
                "its own page; Xreader keeps only the " +
                "session, never your password."
        failureMessage(classification) != null ->
            failureMessage(classification)!!
        else -> "This source didn't answer. $errorMessage"
    }

    private fun retryWaitSuffix(seconds: Long?): String {
        val waitSeconds = seconds ?: return ""
        return when {
            waitSeconds >= 90 ->
                " Try again in about ${(waitSeconds + 59) / 60} minutes."
            waitSeconds >= 2 ->
                " Try again in about $waitSeconds seconds."
            else -> ""
        }
    }

    /** Whether a sign-in/check action may appear ALONGSIDE
     * the honest failure state: yes for a session-kind
     * classification, yes (secondary only) for DNS on a
     * gated source, never for an availability failure. */
    fun offersSessionAction(
        classification:
            app.xreader.data.extension.FetchClassification.Result?,
        sessionNeed: app.xreader.data.extension.SessionNeed.Kind?
    ): Boolean = when (classification?.kind) {
        app.xreader.data.extension.FetchClassification
            .Kind.SESSION_CHECK,
        app.xreader.data.extension.FetchClassification
            .Kind.SIGN_IN -> true
        app.xreader.data.extension.FetchClassification
            .Kind.DNS_FAILURE -> sessionNeed != null
        app.xreader.data.extension.FetchClassification
            .Kind.TEMPORARILY_UNAVAILABLE -> false
        else -> sessionNeed != null
    }

    /** 1.9.9 (owner: "if source not loading it should give
     * option to sign in"): the unlock offer for a catalogue
     * failure or timeout. The old rule offered it only on
     * positive challenge evidence, so a wall source that
     * simply timed out (AsiaNovel's 20 s render cap) showed
     * Retry alone and the sign-in door stayed buried. The
     * offer is an OPTION beside Retry with honest words —
     * it never claims the site demanded a sign-in.
     * Never offered for: a switched-off source, a 429
     * (rate-limited — unlocking is hammering), or a DNS
     * failure (signing in cannot fix an address). */
    fun unlockOfferForFailure(
        config: app.xreader.data.extension.DeclarativeConfig?,
        classification:
            app.xreader.data.extension.FetchClassification.Result?,
        classifiedNeed:
            app.xreader.data.extension.SessionNeed.Kind?,
        sourceOff: Boolean,
        timedOut: Boolean,
        detail: String? = null
    ): app.xreader.data.extension.SessionNeed.Kind? {
        if (sourceOff) return null
        // 1.9.12 (MVLEMPYR): an API invalid-parameter error
        // is OUR request bug — no sign-in can fix it, and
        // offering Unlock opened raw JSON. Never offer.
        val lowerDetail = detail?.lowercase().orEmpty()
        if ("rest_invalid_param" in lowerDetail ||
            "invalid parameter" in lowerDetail
        ) return null
        // 1.9.15: our own code error (regex syntax, cast,
        // null, index) — sign-in cannot fix it, never offer
        // Unlock (WoopRead ICU regex crash showed the door).
        if (listOf(
                "syntax error in regexp", "patternsyntax",
                "illegalargumentexception", "nullpointer",
                "classcastexception", "indexoutofbounds",
                "nosuchmethod", "nosuchfield",
                "numberformatexception"
            ).any { it in lowerDetail }
        ) return null
        if (classification?.rateLimited == true) return null
        if (classification?.kind ==
            app.xreader.data.extension.FetchClassification
                .Kind.DNS_FAILURE
        ) return null
        // 1.9.14: typed reading/size/JSON failures are not
        // walls — no unlock offer, no human-check copy.
        if (classification?.kind in setOf(
                app.xreader.data.extension.FetchClassification
                    .Kind.SHAPE_MISS,
                app.xreader.data.extension.FetchClassification
                    .Kind.TOO_LARGE,
                app.xreader.data.extension.FetchClassification
                    .Kind.BAD_JSON
            )
        ) return null
        if (classifiedNeed != null) return classifiedNeed
        // A locked-content verdict is not a sign-in problem.
        if (classification?.kind ==
            app.xreader.data.extension.FetchClassification
                .Kind.LOCKED
        ) return null
        if (config == null) return null
        return if (config.signInNeeded) {
            app.xreader.data.extension.SessionNeed.Kind.SIGN_IN
        } else {
            app.xreader.data.extension.SessionNeed.Kind.SITE_CHECK
        }
    }

    /** 1.9.9: the unlock offer for an EMPTY list. A saved
     * session that still returns empty is re-offered (the
     * session may have expired — the old rule never
     * re-asked, leaving no door at all). A search with no
     * matches is ordinary and gets no offer unless there
     * is wall/session evidence. */
    fun unlockOfferForEmpty(
        config: app.xreader.data.extension.DeclarativeConfig?,
        isSearch: Boolean,
        hasSession: Boolean,
        challengeSeen: Boolean
    ): app.xreader.data.extension.SessionNeed.Kind? {
        if (config == null) return null
        val evidence = challengeSeen || hasSession ||
            config.needsRendering || config.signInNeeded
        // 1.9.14: an empty list alone is not evidence —
        // no offer without a reason to believe a session
        // could change the answer.
        if (!evidence) return null
        return if (config.signInNeeded) {
            app.xreader.data.extension.SessionNeed.Kind.SIGN_IN
        } else {
            app.xreader.data.extension.SessionNeed.Kind.SITE_CHECK
        }
    }

    /** 1.9.13: the plain stale words when a cached list's
     * refresh failed — same sentence shape every mode,
     * Latest named because stale Latest is the lie that
     * hurt (old novels presented as new). */
    fun staleNotice(mode: CatalogMode): String = when (mode) {
        CatalogMode.LATEST ->
            "Showing the last Latest list we got — " +
                "the update didn't finish, so this may " +
                "not be the newest."
        CatalogMode.POPULAR ->
            "Showing the last Popular list we got — " +
                "the update didn't finish."
        CatalogMode.SEARCH ->
            "Showing the last results we got — " +
                "the update didn't finish."
    }

    /** 1.9.9: the one plain label, both faces. */
    fun unlockLabel(hasSession: Boolean): String =
        if (hasSession) "Sign in / Unlock again"
        else "Sign in / Unlock"

    /** 1.9.9: the exact failing list page for the unlock
     * screen — the mode's own list URL with page/query
     * filled in, resolved against the source base. A POST
     * list cannot be opened as a page, so its unlock page
     * is the source's own base page (the check/sign-in
     * lives on the site, and the retried POST leg is the
     * proof). Null when the source declares no such list. */
    fun catalogueUnlockUrl(
        config: app.xreader.data.extension.DeclarativeConfig?,
        mode: CatalogMode,
        query: String,
        page: Int
    ): String? {
        if (config == null) return null
        val spec = when (mode) {
            CatalogMode.POPULAR -> config.popular
            CatalogMode.LATEST -> config.latest
            CatalogMode.SEARCH -> config.search
        } ?: return config.baseUrl.takeIf { it.isNotBlank() }
        if (spec.method.equals("POST", ignoreCase = true)) {
            return config.baseUrl.takeIf { it.isNotBlank() }
        }
        // 1.9.12 (owner screenshot, MVLEMPYR): an API/JSON
        // list URL opened in the Unlock WebView shows raw
        // JSON (the site's rest_invalid_param error), never
        // a human check. API-list sources unlock on the
        // site's own page; the retried list leg is the proof.
        val lowerUrl = spec.url.lowercase()
        if ("/wp-json/" in lowerUrl || "/api/" in lowerUrl ||
            lowerUrl.substringBefore('?').endsWith(".json")
        ) {
            return config.baseUrl.takeIf { it.isNotBlank() }
        }
        val filled = spec.url
            .replace(
                "{query}",
                java.net.URLEncoder.encode(query, "UTF-8")
            )
            .replace("{page}", page.toString())
            .replace(
                "{page0}",
                (page - 1).coerceAtLeast(0).toString()
            )
        return if (
            filled.startsWith("http://") ||
            filled.startsWith("https://")
        ) {
            filled
        } else {
            config.baseUrl.trimEnd('/') + "/" +
                filled.trimStart('/')
        }
    }

    fun sessionActionLabel(
        need: app.xreader.data.extension.SessionNeed.Kind?
    ): String = when (need) {
        app.xreader.data.extension.SessionNeed.Kind.SIGN_IN ->
            "Sign in"
        else -> "Solve the check"
    }
}

/**
 * 1.9.2 catalogue cache-first: the last good first page
 * per source+mode+query, process-lifetime. Reopening a
 * catalogue paints these rows instantly while a bounded
 * refresh runs behind them; a slow/timed-out refresh
 * keeps the cached rows instead of an error screen.
 * (The 25 s cluster — Bright/Fenrir/FanMTL/LibRead/
 * FaqWiki — no longer blanks a catalogue it filled
 * minutes ago.)
 */
object CatalogueListingCache {
    data class Entry(
        val books: List<SourceBook>,
        val hasNext: Boolean,
        val atMs: Long
    )
    private val entries =
        java.util.concurrent.ConcurrentHashMap<String, Entry>()
    fun key(
        extensionId: Long, sourceId: String,
        mode: CatalogMode, query: String
    ): String = "$extensionId|$sourceId|$mode|" +
        if (mode == CatalogMode.SEARCH) query.trim().lowercase() else ""
    fun get(key: String): Entry? = entries[key]
    fun put(key: String, books: List<SourceBook>, hasNext: Boolean) {
        if (books.isEmpty()) return
        entries[key] = Entry(books, hasNext, System.currentTimeMillis())
    }
    /** Refresh bound when a cached fallback exists. */
    const val CACHED_REFRESH_TIMEOUT_MS = 10_000L
}

/** One source's catalogue: popular / latest / search, paged. Tapping a
 * book syncs it into the library and opens its page. */
class SourceCatalogViewModel(
    private val container: AppContainer,
    private val extensionId: Long,
    private val sourceId: String
) : ViewModel() {

    /** v1.5.5 (§3): the post-save retry gate for this surface
     * — RESUMED while its state has subscribers (the shell
     * collects it with collectAsStateWithLifecycle). */
    private val sessionRetryGate =
        app.xreader.data.extension.SurfaceRetryGate("catalogue") {
            _state.subscriptionCount.value > 0
        }

    private val _state = MutableStateFlow(CatalogUiState(loading = true))
    val state: StateFlow<CatalogUiState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _openedBook = MutableSharedFlow<Long>(extraBufferCapacity = 4)
    val openedBook: SharedFlow<Long> = _openedBook.asSharedFlow()

    private var handle: SourceHandle? = null

    /** 1.9.2 stale-race guard: every load bumps the
     * generation; a result landing for an older
     * generation (mode/query changed meanwhile) is
     * dropped, never painted over the new list. */
    @Volatile
    private var loadGeneration: Int = 0

    private var coverHydrateJob: Job? = null
    private val hydratedCovers = ConcurrentHashMap<String, String>()
    private val attemptedCovers = ConcurrentHashMap.newKeySet<String>()

    /** K5: the player adapter behind the handle, when the
     * handle is one — the filter doors' way in. */
    private var playerAdapter:
        app.xreader.data.extension.player.MihonSourceAdapter? = null

    /** K5: the source's filter list, fetched once per visit
     * (this ViewModel is created per catalogue visit, so the
     * list — and the applied set on the adapter — reset with
     * the visit, exactly the donor's per-visit filter life). */
    private var filterList:
        eu.kanade.tachiyomi.source.model.FilterList? = null

    /** K5: the filter states as fetched (the count baseline). */
    private var filterDefaults: FilterStateSnapshot? = null

    /** K5: states as the sheet opened — closing without
     * applying restores them. */
    private var sheetSnapshot: FilterStateSnapshot? = null

    init {
        // Code 122 (R20): keep the library key set live for
        // the catalogue cards' "In library" badge.
        viewModelScope.launch {
            container.database.bookDao().observeAllBooks()
                .collect { books ->
                    _state.value = _state.value.copy(
                        libraryKeys = books
                            .filter {
                                it.inLibrary && it.mergedIntoId == null
                            }
                            .map {
                                app.xreader.data.extension.WorkMatcher
                                    .normaliseTitle(it.title)
                            }
                            .toSet()
                    )
                }
        }
        viewModelScope.launch {
            when (val found = container.extensionService.source(extensionId, sourceId)) {
                is AppResult.Err -> _state.value = _state.value.copy(
                    loading = false,
                    errorMessage = ErrorText.displayText(found.error)
                )
                is AppResult.Ok -> {
                    handle = found.value
                    _state.value = _state.value.copy(
                        sourceName = found.value.source.name,
                        baseUrl = found.value.source.baseUrl,
                        ratingBadge = container.extensionService
                            .contentRatingOf(found.value).badge,
                        supportsPopular =
                            found.value.source.supportsPopular,
                        supportsLatest =
                            found.value.source.supportsLatest,
                        // Open on a list that exists.
                        mode = when {
                            found.value.source.supportsPopular ->
                                CatalogMode.POPULAR
                            found.value.source.supportsLatest ->
                                CatalogMode.LATEST
                            else -> CatalogMode.SEARCH
                        }
                    )
                    load(reset = true)
                    discoverFilters(found.value)
                }
            }
        }
        // v1.3.3 (scope S4): when the user finishes the
        // one-time solve/sign-in screen for THIS source, the
        // catalogue retries itself — the hand-off is a
        // round trip, not a dead end with homework.
        // v1.5.5 (§3): the session-update broadcast — the
        // catalogue re-issues its OWN blocked load for the
        // saved source; the durable record no longer gates it
        // (and can no longer starve the reader or book page
        // of their retries). A save landing while this
        // catalogue is in the backstack parks on the gate.
        viewModelScope.launch {
            _state.subscriptionCount.collect { count ->
                if (count > 0) {
                    sessionRetryGate.onResumed()?.let { key ->
                        retryAfterSessionSave(key)
                    }
                }
            }
        }
        viewModelScope.launch {
            container.sessionUpdateBus.events.collect { event ->
                if (sessionRetryGate.onSessionUpdated(event.sessionKey)) {
                    retryAfterSessionSave(event.sessionKey)
                }
            }
        }
        // v1.5.5 (§3): evaluation on (re)creation — a solve
        // that completed while NO surface was subscribed still
        // re-issues the blocked load here (the durable record
        // says WHAT was blocked; this surface retries its own).
        viewModelScope.launch {
            val key = app.xreader.data.extension.ExtensionHttpClient
                .sessionKeyFor(extensionId)
            if (container.database.pendingOperationDao().getByKey(key) != null &&
                handle != null
            ) {
                load(reset = true)
                container.finishPendingOperation(key, true)
            }
        }
    }

    /** v1.5.5 (§3): this surface's OWN post-save retry. */
    private suspend fun retryAfterSessionSave(key: String) {
        if (key !=
            app.xreader.data.extension.ExtensionHttpClient
                .sessionKeyFor(extensionId)
        ) {
            return
        }
        app.xreader.data.extension.DiagnosticLog.record(
            "fenrir-unlock",
            "[FenrirUnlock] surface=catalogue retried=true",
            key
        )
        val hasOp = container.database.pendingOperationDao()
            .getByKey(key) != null
        if (handle != null) load(reset = true)
        if (hasOp) container.finishPendingOperation(key, true)
    }

    fun setMode(mode: CatalogMode) {
        if (_state.value.mode == mode) return
        // Never enter a list the source does not have.
        if (mode == CatalogMode.POPULAR &&
            !_state.value.supportsPopular
        ) return
        if (mode == CatalogMode.LATEST &&
            !_state.value.supportsLatest
        ) return
        _state.value = _state.value.copy(
            mode = mode, books = emptyList(), page = 1,
            loadCompleted = false, staleNotice = null
        )
        if (mode != CatalogMode.SEARCH || _state.value.query.isNotBlank()) load(reset = true)
    }

    fun setQuery(query: String) {
        _state.value = _state.value.copy(query = query)
    }

    fun submitSearch() {
        _state.value = _state.value.copy(
            books = emptyList(), page = 1, loadCompleted = false
        )
        load(reset = true)
    }

    fun loadMore() {
        if (_state.value.loading || !_state.value.hasNext) return
        load(reset = false)
    }

    fun retry() = load(reset = true)

    /** v1.3.2 (item 77): one tap — turn the source back on AND
     * retry the load it failed. */
    fun turnBackOnAndRetry() {
        viewModelScope.launch {
            val row = container.database.installedExtensionDao()
                .getById(extensionId) ?: return@launch
            container.repoManager.setEnabled(row, true)
            _state.value = _state.value.copy(sourceOff = false)
            load(reset = true)
        }
    }

    // ── K5: filters (player sources) ────────────────────────

    /** Ask a player source for its filter list, once. A
     * source whose getFilterList fails simply shows no
     * Filters door — browsing itself is unaffected. */
    private fun discoverFilters(found: SourceHandle) {
        val adapter = container.extensionService
            .mihonAdapterOf(found) ?: return
        playerAdapter = adapter
        _state.value = _state.value.copy(isPlayerSource = true)
        viewModelScope.launch {
            val filters = withContext(Dispatchers.IO) {
                runCatching { adapter.filterList() }.getOrNull()
            }
            if (filters != null && filters.isNotEmpty()) {
                filterList = filters
                filterDefaults = FilterStateOps.snapshot(filters)
                _state.value = _state.value.copy(hasFilters = true)
            }
        }
    }

    /** The live filter list the sheet renders and edits (its
     * filter objects are the state — see CatalogFilters). */
    fun currentFilters():
        eu.kanade.tachiyomi.source.model.FilterList? = filterList

    fun openFilterSheet() {
        val filters = filterList ?: return
        sheetSnapshot = FilterStateOps.snapshot(filters)
        _state.value = _state.value.copy(filterSheetOpen = true)
    }

    /** Close without applying: every in-sheet edit is put
     * back, so an unapplied sheet changes nothing — not the
     * results, and not what the sheet shows next time. */
    fun cancelFilterSheet() {
        val filters = filterList
        val snapshot = sheetSnapshot
        if (filters != null && snapshot != null) {
            FilterStateOps.restore(filters, snapshot)
        }
        sheetSnapshot = null
        _state.value = _state.value.copy(filterSheetOpen = false)
    }

    /** Back to the source's own defaults: a fresh list from
     * the source replaces the edited one (the sheet stays
     * open on the fresh list). */
    fun resetFilters() {
        val adapter = playerAdapter ?: return
        viewModelScope.launch {
            val fresh = withContext(Dispatchers.IO) {
                runCatching { adapter.filterList() }.getOrNull()
            } ?: return@launch
            filterList = fresh
            filterDefaults = FilterStateOps.snapshot(fresh)
            sheetSnapshot = FilterStateOps.snapshot(fresh)
            _state.value = _state.value.copy(activeFilterCount = 0)
        }
    }

    /** Apply: the edited list becomes the search's filter
     * set (the adapter holds it for the rest of the visit),
     * the sheet closes, and the catalogue re-searches — the
     * donor's shape: filters live on search, so applying
     * moves the catalogue to Search with the current query. */
    fun applyFilters() {
        val filters = filterList ?: return
        val adapter = playerAdapter ?: return
        sheetSnapshot = null
        adapter.applyFilters(filters)
        val defaults = filterDefaults
        _state.value = _state.value.copy(
            filterSheetOpen = false,
            activeFilterCount = if (defaults != null) {
                FilterStateOps.countChanged(filters, defaults)
            } else {
                0
            },
            mode = CatalogMode.SEARCH,
            books = emptyList(),
            page = 1,
            loadCompleted = false
        )
        load(reset = true)
    }

    private fun load(reset: Boolean) {
        val current = handle ?: return
        val generation = ++loadGeneration
        val snapshot = _state.value
        val page = if (reset) 1 else snapshot.page + 1
        // Cache-first: paint the last good page instantly.
        val cacheKey = CatalogueListingCache.key(
            extensionId, sourceId, snapshot.mode, snapshot.query
        )
        val cached = if (reset) {
            CatalogueListingCache.get(cacheKey)
        } else {
            null
        }
        _state.value = snapshot.copy(
            books = if (cached != null && snapshot.books.isEmpty()) {
                cached.books
            } else {
                snapshot.books
            },
            hasNext = if (cached != null && snapshot.books.isEmpty()) {
                cached.hasNext
            } else {
                snapshot.hasNext
            },
            loadCompleted = snapshot.loadCompleted ||
                cached != null,
            loading = true, errorMessage = null,
            // A fresh attempt clears the stale label; the
            // updating progress line rides alongside rows.
            staleNotice = null,
            sessionNeed = if (reset) null else snapshot.sessionNeed,
            offerUnlock = if (reset) null else snapshot.offerUnlock,
            fetchClassification = if (reset) {
                null
            } else {
                snapshot.fetchClassification
            }
        )
        viewModelScope.launch {
            // v1.5.3 (finding #6, item 19): the catalogue-load
            // BACKSTOP. The transport's per-fetch deadline
            // (item 18) is the primary fix; this bound sits
            // above every fetcher budget (75 s standard, 105 s
            // rendered) so a load that somehow still wedges
            // settles into the honest error state — with its
            // Retry — instead of spinning forever.
            // 1.9.8: a wall/render source's catalogue ends
            // near 20 s at the fetcher; this bound gives it
            // small slack and then the plain failure with
            // Retry — never minutes of spinner. A plain
            // source declaring a render budget (the
            // NovelArchive/Scribble class) gets the same
            // bound. Other sources keep the long backstop:
            // slow-but-working plain catalogues are not cut.
            val renderRoad = container.extensionService
                .declarativeConfigOf(current)
                ?.let { it.needsRendering || it.renderBudgetMs != null }
                ?: false
            val timeoutMs = when {
                cached != null ->
                    CatalogueListingCache.CACHED_REFRESH_TIMEOUT_MS
                renderRoad -> CATALOGUE_RENDER_TIMEOUT_MS
                else -> CATALOGUE_LOAD_TIMEOUT_MS
            }
            val result = withTimeoutOrNull(timeoutMs) {
                withContext(Dispatchers.IO) {
                    container.extensionService.guarded(current) { source ->
                        when (snapshot.mode) {
                            CatalogMode.POPULAR -> source.popular(page)
                            CatalogMode.LATEST -> source.latest(page)
                            CatalogMode.SEARCH -> source.search(snapshot.query, page)
                        }
                    }
                }
            }
            if (generation != loadGeneration) return@launch
            if (result == null) {
                // Timed out with cached rows on screen:
                // keep them, no error — the cache IS the
                // fallback. Only a truly empty screen
                // earns the timeout words.
                val keepCached = _state.value.books.isNotEmpty()
                // 1.9.9: a timeout is exactly the wall-source
                // failure that used to show Retry alone. It
                // now carries the Sign in / Unlock offer for
                // the exact leg that timed out.
                val timeoutConfig = container.extensionService
                    .declarativeConfigOf(current)
                val timeoutHasSession = if (reset && !keepCached) {
                    withContext(Dispatchers.IO) {
                        container.sessionStore.has(
                            app.xreader.data.extension
                                .ExtensionHttpClient
                                .sessionKeyFor(extensionId)
                        )
                    }
                } else {
                    _state.value.hasSession
                }
                _state.value = _state.value.copy(
                    loading = false,
                    // 1.9.13: kept cached rows are labelled
                    // stale, never silently fresh.
                    staleNotice = if (reset && keepCached) {
                        CatalogueCopy.staleNotice(snapshot.mode)
                    } else {
                        _state.value.staleNotice
                    },
                    errorMessage = if (reset && !keepCached) {
                        CatalogueCopy.TIMEOUT_MESSAGE
                    } else {
                        null
                    },
                    // 1.9.14: a backstop timeout is
                    // TEMPORARILY_UNAVAILABLE, never a
                    // human check. The unlock door may
                    // ride along as an unproven offer.
                    fetchClassification = if (reset) {
                        app.xreader.data.extension
                            .FetchClassification.Result(
                                app.xreader.data.extension
                                    .FetchClassification.Kind
                                    .TEMPORARILY_UNAVAILABLE
                            )
                    } else {
                        _state.value.fetchClassification
                    },
                    hasSession = timeoutHasSession,
                    sessionNeed = if (reset) {
                        null
                    } else {
                        _state.value.sessionNeed
                    },
                    offerUnlock = if (reset && !keepCached) {
                        CatalogueCopy.unlockOfferForFailure(
                            config = timeoutConfig,
                            classification =
                                app.xreader.data.extension
                                    .FetchClassification.Result(
                                        app.xreader.data.extension
                                            .FetchClassification.Kind
                                            .TEMPORARILY_UNAVAILABLE
                                    ),
                            classifiedNeed = null,
                            sourceOff = false,
                            timedOut = true
                        )
                    } else if (reset) {
                        null
                    } else {
                        _state.value.offerUnlock
                    },
                    unlockTargetUrl = if (reset && !keepCached) {
                        CatalogueCopy.catalogueUnlockUrl(
                            timeoutConfig, snapshot.mode,
                            snapshot.query, page
                        )
                    } else {
                        _state.value.unlockTargetUrl
                    }
                )
                return@launch
            }
            // 1.9.9: whether real session cookies exist —
            // the failure card's unlock label ("again" when a
            // saved session just failed) reads this.
            val failureHasSession = if (reset) {
                withContext(Dispatchers.IO) {
                    container.sessionStore.has(
                        app.xreader.data.extension
                            .ExtensionHttpClient
                            .sessionKeyFor(extensionId)
                    )
                }
            } else {
                _state.value.hasSession
            }
            _state.value = when (result) {
                is AppResult.Err -> _state.value.copy(
                    loading = false,
                    // 1.9.13: a failed refresh over rows
                    // already on screen labels them stale
                    // (the error card only shows when the
                    // screen is empty).
                    staleNotice = if (reset &&
                        _state.value.books.isNotEmpty()
                    ) {
                        CatalogueCopy.staleNotice(snapshot.mode)
                    } else {
                        _state.value.staleNotice
                    },
                    hasSession = failureHasSession,
                    // v1.5.3 (item 6): a shape-miss failure gets
                    // its own plain words — never the generic
                    // display text with its raw marker detail.
                    errorMessage = if (reset &&
                        _state.value.books.isEmpty()
                    ) {
                        if (CatalogueCopy.isShapeMiss(result.error.detail)) {
                            CatalogueCopy.SHAPE_MISS_MESSAGE
                        } else {
                            ErrorText.displayText(result.error)
                        }
                    } else {
                        null
                    },
                    // v1.3.4 (U4): classification v2 for the
                    // failure — availability/DNS get honest
                    // words on the card (CatalogueCopy), raw
                    // codes never reach the screen.
                    fetchClassification = if (reset) {
                        app.xreader.data.extension.FetchClassification
                            .classify(
                                container.extensionService
                                    .declarativeConfigOf(current),
                                result.error
                            )
                    } else {
                        _state.value.fetchClassification
                    },
                    // v1.3.2 (scope A2): classify the failure
                    // against this source's config — bundled
                    // and user-added sources alike.
                    // 1.9.9: classified need first; otherwise
                    // the plain unlock OPTION (never for
                    // 429/DNS/switched-off — see CatalogueCopy).
                    // 1.9.14: sessionNeed = proven only;
                    // offerUnlock = the unproven option.
                    sessionNeed = if (reset) {
                        app.xreader.data.extension.SessionNeed
                            .classify(
                                container.extensionService
                                    .declarativeConfigOf(current),
                                result.error
                            )
                    } else {
                        _state.value.sessionNeed
                    },
                    offerUnlock = if (reset) {
                        val config = container.extensionService
                            .declarativeConfigOf(current)
                        val proven = app.xreader.data.extension
                            .SessionNeed.classify(
                                config, result.error
                            )
                        if (proven != null) null else
                            CatalogueCopy.unlockOfferForFailure(
                                config = config,
                                classification =
                                    app.xreader.data.extension
                                        .FetchClassification.classify(
                                            config, result.error
                                        ),
                                classifiedNeed = null,
                                sourceOff = result.error.detail
                                    ?.contains("switched off") == true,
                                timedOut = false,
                                detail = result.error.detail
                            )
                    } else {
                        _state.value.offerUnlock
                    },
                    unlockTargetUrl = if (reset) {
                        CatalogueCopy.catalogueUnlockUrl(
                            container.extensionService
                                .declarativeConfigOf(current),
                            snapshot.mode, snapshot.query, page
                        )
                    } else {
                        _state.value.unlockTargetUrl
                    },
                    // v1.3.2 (item 77): a switched-off source is
                    // its own plain state, with its own one-tap
                    // way back.
                    sourceOff = if (reset) {
                        result.error.detail
                            ?.contains("switched off") == true
                    } else {
                        _state.value.sourceOff
                    }
                )
                is AppResult.Ok -> {
                    // v1.0.6.2 (F2): pages are merged by book id —
                    // a book already on screen is never appended
                    // twice (overlapping pages, or a source that
                    // answers every page with its first one).
                    // "More may exist" is the engine's own word
                    // (hasNextPage) OR the plain evidence that
                    // this page brought books we hadn't seen; a
                    // page of pure duplicates ends the list
                    // honestly instead of re-requesting forever.
                    val existing = if (reset) emptyList() else _state.value.books
                    val knownIds = existing.mapTo(HashSet()) { it.id }
                    val newBooks = result.value.books
                        .distinctBy { it.id }
                        .filter { it.id !in knownIds }
                    val merged = (existing + newBooks).map { book ->
                        if (book.coverUrl.isNullOrBlank()) {
                            hydratedCovers[book.id]?.let { cover ->
                                book.copy(coverUrl = cover)
                            } ?: book
                        } else {
                            book
                        }
                    }
                    if (reset) {
                        CatalogueListingCache.put(
                            cacheKey, merged,
                            result.value.hasNextPage
                        )
                    }
                    // v1.3.4 (U4/T4): record the extracted-row
                    // count against this source's last page
                    // shape — an empty listing's 0 is exactly
                    // the evidence the diagnostics screen needs.
                    app.xreader.data.extension.PageShapeLog.noteRows(
                        app.xreader.data.extension.ExtensionHttpClient
                            .sessionKeyFor(extensionId),
                        merged.size
                    )
                    _state.value.copy(
                        loading = false,
                        staleNotice = null,
                        loadCompleted = true,
                        books = merged,
                        page = page,
                        hasNext = (result.value.hasNextPage || newBooks.isNotEmpty()) &&
                            page < MAX_CATALOG_PAGE,
                        // v1.3.3 (scope S1) → v1.5.0
                        // (ANONYMOUS-FIRST): an EMPTY catalogue
                        // carries the hand-off only on EVIDENCE —
                        // the page the fetch actually received
                        // carried a check's markers (recorded in
                        // the source's page shapes) — and never
                        // when a session already exists (a passed
                        // check is never re-asked; the empty
                        // state then states the distinct
                        // signed-in-but-empty truth, A7ii).
                        hasSession = if (
                            reset && merged.isEmpty()
                        ) {
                            withContext(Dispatchers.IO) {
                                container.sessionStore.has(
                                    app.xreader.data.extension
                                        .ExtensionHttpClient
                                        .sessionKeyFor(extensionId)
                                )
                            }
                        } else {
                            _state.value.hasSession
                        },
                        sessionNeed = if (
                            reset && merged.isEmpty()
                        ) {
                            val config = container.extensionService
                                .declarativeConfigOf(current)
                            val sessionKey =
                                app.xreader.data.extension
                                    .ExtensionHttpClient
                                    .sessionKeyFor(extensionId)
                            val hasSession = withContext(Dispatchers.IO) {
                                container.sessionStore.has(sessionKey)
                            }
                            val shape = app.xreader.data.extension
                                .PageShapeLog.lastFor(sessionKey)
                            val challengeSeen = app.xreader
                                .data.extension.SessionNeed
                                .challengeSeenIn(
                                    shape?.markers.orEmpty(),
                                    _state.value.errorMessage,
                                    shape?.structuralChallenge
                                        ?: false
                                )
                            app.xreader.data.extension.SessionNeed
                                .forEmptyCatalogue(
                                    config, hasSession, challengeSeen
                                )
                        } else if (reset) {
                            null
                        } else {
                            _state.value.sessionNeed
                        },
                        offerUnlock = if (
                            reset && merged.isEmpty()
                        ) {
                            val config = container.extensionService
                                .declarativeConfigOf(current)
                            val sessionKey =
                                app.xreader.data.extension
                                    .ExtensionHttpClient
                                    .sessionKeyFor(extensionId)
                            val hasSession = withContext(Dispatchers.IO) {
                                container.sessionStore.has(sessionKey)
                            }
                            val shape = app.xreader.data.extension
                                .PageShapeLog.lastFor(sessionKey)
                            val challengeSeen = app.xreader
                                .data.extension.SessionNeed
                                .challengeSeenIn(
                                    shape?.markers.orEmpty(),
                                    _state.value.errorMessage,
                                    shape?.structuralChallenge
                                        ?: false
                                )
                            val proven = app.xreader.data.extension
                                .SessionNeed.forEmptyCatalogue(
                                    config, hasSession, challengeSeen
                                )
                            if (proven != null) null else
                                CatalogueCopy.unlockOfferForEmpty(
                                    config = config,
                                    isSearch = snapshot.mode ==
                                        CatalogMode.SEARCH,
                                    hasSession = hasSession,
                                    challengeSeen = challengeSeen
                                )
                        } else if (reset) {
                            null
                        } else {
                            _state.value.offerUnlock
                        },
                        unlockTargetUrl = if (
                            reset && merged.isEmpty()
                        ) {
                            CatalogueCopy.catalogueUnlockUrl(
                                container.extensionService
                                    .declarativeConfigOf(current),
                                snapshot.mode, snapshot.query, page
                            )
                        } else if (reset) {
                            null
                        } else {
                            _state.value.unlockTargetUrl
                        }
                    )
                }
            }
            if (result is AppResult.Err && !reset) {
                _messages.tryEmit(ErrorText.displayText(result.error))
            } else if (result is AppResult.Ok) {
                hydrateMissingCovers(
                    current = current,
                    books = _state.value.books,
                    generation = generation,
                    cacheKey = cacheKey
                )
            }
        }
    }

    /**
     * Universal background cover hydration for listings whose API omits
     * poster URLs (e.g. Cyrisia `/api/trending-month`, `/api/titles`,
     * TheNovel `/updates`). Bounded to 4 concurrent plain-HTTP fetches
     * and the first 24 missing items per page; skipped for WebView-gated
     * sources so it never contends with the global renderer mutex.
     */
    private fun hydrateMissingCovers(
        current: SourceHandle,
        books: List<SourceBook>,
        generation: Int,
        cacheKey: String
    ) {
        if (container.extensionService.mihonAdapterOf(current) != null) return
        val config = container.extensionService.declarativeConfigOf(current) ?: return
        if (config.needsRendering) return
        if (config.details.cover.isNullOrBlank()) return
        val targets = books.filter {
            it.coverUrl.isNullOrBlank() &&
                !hydratedCovers.containsKey(it.id) &&
                it.id !in attemptedCovers
        }.take(24)
        if (targets.isEmpty()) return
        coverHydrateJob?.cancel()
        coverHydrateJob = viewModelScope.launch {
            val semaphore = Semaphore(4)
            val resolved = targets.map { book ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        if (generation != loadGeneration) return@withPermit null
                        if (!attemptedCovers.add(book.id)) return@withPermit null
                        val cover = runCatching {
                            when (
                                val details = container.extensionService.guarded(current) { source ->
                                    source.details(book)
                                }
                            ) {
                                is AppResult.Ok -> details.value.coverUrl
                                    ?.takeIf { it.isNotBlank() }
                                is AppResult.Err -> null
                            }
                        }.getOrNull() ?: return@withPermit null
                        hydratedCovers[book.id] = cover
                        book.id to cover
                    }
                }
            }.awaitAll().filterNotNull().toMap()
            if (resolved.isEmpty() || generation != loadGeneration) return@launch
            val updated = _state.value.books.map { book ->
                resolved[book.id]?.let { cover ->
                    if (book.coverUrl.isNullOrBlank()) book.copy(coverUrl = cover) else book
                } ?: book
            }
            _state.value = _state.value.copy(books = updated)
            CatalogueListingCache.put(cacheKey, updated, _state.value.hasNext)
        }
    }

    fun openBook(ref: SourceBook) {
        val current = handle ?: return
        _state.value = _state.value.copy(openingBookId = ref.id)
        viewModelScope.launch {
            // v1.5.1 (item 7): a hard bound on the open. On
            // device, tapping a book in a Keiyoushi catalogue
            // froze the app MID-NAVIGATION (catalogue and book
            // page composited, input dead, force-stop needed):
            // work the tap triggered on the source path could
            // block without bound while the transition waited
            // on it. The open now answers inside the bound —
            // the book, or an honest failure the user can back
            // out of — never an endless transition.
            val result = kotlinx.coroutines.withTimeoutOrNull(
                OPEN_BOOK_TIMEOUT_MS
            ) {
                container.sourceBookSync.openBook(current, ref)
            }
            when (result) {
                null -> {
                    _state.value = _state.value.copy(openingBookId = null)
                    _messages.tryEmit(
                        "That book took too long to open — " +
                            "check your connection and try again."
                    )
                }
                is AppResult.Err -> {
                    _state.value = _state.value.copy(openingBookId = null)
                    _messages.tryEmit(ErrorText.displayText(result.error))
                }
                is AppResult.Ok -> {
                    _state.value = _state.value.copy(openingBookId = null)
                    _openedBook.tryEmit(result.value.id)
                }
            }
        }
    }

    /** v1.3.1 (item 45): the catalogue's explicit Add — the
     * ONLY catalogue gesture that makes a book a Library
     * member (a plain tap opens a preview; reading or
     * downloading also joins — see SourceBookSync). */
    fun addToLibrary(ref: SourceBook) {
        val current = handle ?: return
        viewModelScope.launch {
            when (
                val result = container.sourceBookSync.addToLibrary(current, ref)
            ) {
                is AppResult.Err ->
                    _messages.tryEmit(ErrorText.displayText(result.error))
                is AppResult.Ok ->
                    _messages.tryEmit("Added to library")
            }
        }
    }

    companion object {
        /** v1.0.6.2 (F2): a hard stop for pathological sources
         * whose pages never repeat and never end — 50 pages of
         * catalogue is beyond any real browsing session. */
        const val MAX_CATALOG_PAGE = 50

        /** v1.5.1 (item 7): the book-open bound — generous for
         * a slow source's details fetch, finite so a wedged
         * source path can never hold a navigation hostage. */
        const val OPEN_BOOK_TIMEOUT_MS = 30_000L

        /** v1.5.3 (item 19): the catalogue-load backstop —
         * above the transport's own per-fetch budgets (75 s
         * standard / 105 s rendered), so it fires only when
         * every layer below has already had its full chance. */
        const val CATALOGUE_LOAD_TIMEOUT_MS = 50_000L

        /** 1.9.8: catalogue bound for wall/render sources
         * (and plain sources declaring a render budget) —
         * the fetcher caps near 20 s; this is its slack. */
        const val CATALOGUE_RENDER_TIMEOUT_MS = 35_000L

        fun factory(
            container: AppContainer,
            extensionId: Long,
            sourceId: String
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                SourceCatalogViewModel(container, extensionId, sourceId) as T
        }
    }
}
