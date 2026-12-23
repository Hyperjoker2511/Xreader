package app.xreader.data.extension

import app.xreader.core.error.AppResult
import app.xreader.extensionapi.SourceBook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The full-path test-drive for ANY installed source (v1.0.2, R10):
 * list → search → book page → chapter list → chapter text, each
 * step proven against the live source through the same guarded
 * call path real reading uses, with the proof (the book actually
 * opened, its first chapter, the text's first line) captured for
 * display — shown, not asserted.
 *
 * Optional extras (reviews/comments/related) are distinguished
 * honestly: "not offered" is not a failure; offered-but-failing is
 * a limit. A login-walled list is reported as NEEDS_SETUP by the
 * verdict rules (a core step failed) with the detail saying why.
 */
class ContractTester(private val service: ExtensionService) {

    /**
     * v1.0.5.1: a full-path drive fetches and parses whole
     * pages — CPU work that must never run on the caller's
     * thread (Repair and the heal sweep both launch from
     * main-confined scopes), so the drive hops to
     * [Dispatchers.Default] first.
     */
    suspend fun test(handle: SourceHandle): ContractVerdict =
        withContext(Dispatchers.Default) { testImpl(handle) }

    /** The drive itself; see [test]. Always entered on
     * [Dispatchers.Default] via the public wrapper. */
    private suspend fun testImpl(handle: SourceHandle): ContractVerdict {
        val results = mutableListOf<CapabilityResult>()
        var proofBook = ""
        var proofChapter = ""
        var proofFirstLine = ""

        fun record(capability: SourceCapability, result: AppResult<*>, detail: String) {
            results += CapabilityResult(
                capability = capability,
                ok = result is AppResult.Ok,
                detail = if (result is AppResult.Ok) {
                    detail
                } else {
                    (result as AppResult.Err).error.detail
                        ?: "the source didn't answer"
                }
            )
        }

        // LIST — the catalogue's front page. 1.9.2:
        // respect supports flags (Latest-only sources
        // are tested on Latest, never fake Popular).
        val useLatest = !handle.source.supportsPopular &&
            handle.source.supportsLatest
        val listResult = service.guarded(handle) {
            if (useLatest) it.latest(1) else it.popular(1)
        }
        // v1.0.6.2 (F2): a config whose listing URL carries
        // {page} CLAIMS the catalogue pages — prove the claim.
        // Page 2 must not be page 1 again (a source answering
        // every page with its first one froze Browse on page 1
        // while looking alive). An EMPTY page 2 is a one-page
        // catalogue ending honestly, and a different set is
        // paging working; only an identical set fails the step.
        val listSpecUrl = service.declarativeConfigOf(handle)?.let { cfg ->
            (cfg.popular ?: cfg.latest ?: cfg.search)?.url
        }
        val pageTwoResult = if (
            listResult is AppResult.Ok &&
            listSpecUrl?.contains("{page}") == true
        ) {
            service.guarded(handle) {
                if (useLatest) it.latest(2) else it.popular(2)
            }
        } else {
            null
        }
        val pageOneIds = (listResult as? AppResult.Ok)?.value
            ?.books?.map { it.id }?.toSet().orEmpty()
        val pageTwoBooks = (pageTwoResult as? AppResult.Ok)?.value?.books
        val pageTwoSame = pageTwoBooks != null && pageOneIds.isNotEmpty() &&
            pageTwoBooks.map { it.id }.toSet() == pageOneIds
        if (pageTwoSame) {
            results += CapabilityResult(
                capability = SourceCapability.LIST,
                ok = false,
                detail = "the catalogue claims to page, but page 2 " +
                    "shows the same books as page 1"
            )
        } else {
            record(
                SourceCapability.LIST, listResult,
                if (listResult is AppResult.Ok) {
                    "${listResult.value.books.size} book(s) listed" +
                        when {
                            pageTwoBooks == null -> ""
                            pageTwoBooks.isEmpty() ->
                                " — page 2 is empty, so this is the whole catalogue"
                            else ->
                                " — page 2 shows different books, so the catalogue pages"
                        }
                } else {
                    ""
                }
            )
        }
        val firstBook: SourceBook? = (listResult as? AppResult.Ok)?.value
            ?.books?.firstOrNull()

        // v1.1.0 (design §6.5b): a declarative source whose
        // config deliberately carries NO search spec has no
        // search BY DESIGN — the step is recorded as a neutral
        // fact, never run and never failed. (A config whose
        // search exists but is unverified still runs the step
        // exactly as before.)
        val searchByDesignAbsent =
            service.declarativeConfigOf(handle)?.let { it.search == null } == true ||
                // A Live Source carries no search spec at all —
                // its search is best-effort derivation, so the
                // same honest line applies (design §6.5b).
                handle.source is LiveSource
        if (searchByDesignAbsent) {
            results += CapabilityResult(
                capability = SourceCapability.SEARCH,
                ok = true,
                detail = ContractVerdict.SEARCH_NOT_SET_UP_LINE,
                notApplicable = true
            )
        }
        // SEARCH — a distinctive word from the first listed title,
        // or a neutral word when the list was empty.
        val probeWord = firstBook?.title
            ?.split(Regex("[^A-Za-z]+"))
            ?.filter { it.length >= 4 }
            ?.maxByOrNull { it.length }
            ?: "the"
        if (!searchByDesignAbsent) {
            val searchResult = service.guarded(handle) { it.search(probeWord, 1) }
            // v1.0.5 (A5): finding books is not enough — the search
            // must provably FILTER. A nonsense control word must
            // return fewer results, and the real results must differ
            // from the unfiltered list (SearchFilterProof).
            val controlResult = service.guarded(handle) {
                it.search(SearchFilterProof.NONSENSE_TERM, 1)
            }
            val searchVerdict = if (searchResult is AppResult.Ok) {
                SearchFilterProof.judge(
                    searchResult.value.books.map { it.id }.toSet(),
                    (controlResult as? AppResult.Ok)?.value?.books
                        ?.map { it.id }?.toSet() ?: emptySet(),
                    (listResult as? AppResult.Ok)?.value?.books
                        ?.map { it.id }?.toSet()
                )
            } else {
                null
            }
            if (searchResult is AppResult.Ok && searchVerdict?.verified == false) {
                results += CapabilityResult(
                    capability = SourceCapability.SEARCH,
                    ok = false,
                    detail = searchVerdict.reason ?: "search results couldn't be judged"
                )
            } else {
                record(
                    SourceCapability.SEARCH, searchResult,
                    if (searchResult is AppResult.Ok) {
                        "searching “$probeWord” found " +
                            "${searchResult.value.books.size} book(s) — and the " +
                            "nonsense control word found fewer, so it filters"
                    } else {
                        ""
                    }
                )
            }
        }

        if (firstBook == null) {
            // Without a book, the remaining core steps cannot run —
            // record them as failed with the honest reason so the
            // verdict names the real breakage point.
            for (capability in listOf(
                SourceCapability.DETAILS,
                SourceCapability.CHAPTERS,
                SourceCapability.TEXT
            )) {
                results += CapabilityResult(
                    capability = capability,
                    ok = false,
                    detail = "no book could be opened from the list"
                )
            }
            return ContractVerdict(
                state = ContractVerdict.judge(results, System.currentTimeMillis()),
                results = results,
                checkedAtMillis = System.currentTimeMillis()
            )
        }
        fun detailsDetail(book: SourceBook): String =
            "author: ${book.author ?: "—"}, " +
                if (book.coverUrl != null) {
                    "cover found"
                } else {
                    "no cover found (the book will show a letter tile)"
                }

        // DETAILS — the book page fills in.
        // v1.0.6.2 (F5): judge the book the rules were SAVED
        // from — the config's recorded sample — when there is
        // one. Repair proved THAT book; Health re-judging a
        // different book off the catalogue's front page let an
        // unrepresentative pick contradict a good Repair. The
        // catalogue's first book stays the fallback: when no
        // sample is recorded, or the recorded book no longer
        // opens at all.
        val sampleUrl = service.declarativeConfigOf(handle)
            ?.sampleBookUrl?.takeIf { it.isNotBlank() }
        var sampled: SourceBook? = null
        if (sampleUrl != null) {
            val sampleResult = service.guarded(handle) {
                it.details(SourceBook(id = sampleUrl, title = ""))
            }
            if (sampleResult is AppResult.Ok &&
                sampleResult.value.title.isNotBlank()
            ) {
                record(
                    SourceCapability.DETAILS, sampleResult,
                    detailsDetail(sampleResult.value)
                )
                sampled = sampleResult.value
                proofBook = sampleResult.value.title
            }
        }
        val detailed: SourceBook = if (sampled != null) {
            sampled
        } else {
            proofBook = firstBook.title
            val detailsResult = service.guarded(handle) { it.details(firstBook) }
            record(
                SourceCapability.DETAILS, detailsResult,
                if (detailsResult is AppResult.Ok) {
                    detailsDetail(detailsResult.value)
                } else {
                    ""
                }
            )
            (detailsResult as? AppResult.Ok)?.value ?: firstBook
        }

        // CHAPTERS — the list must exist and be non-empty.
        // v1.0.5 (A1): an Ok-but-EMPTY list fails this step with
        // its own name — it used to pass silently and let the
        // text step report a misleading "no chapter to read".
        val chaptersResult = service.guarded(handle) { it.chapters(detailed) }
        val chapters = (chaptersResult as? AppResult.Ok)?.value
        if (chapters != null && chapters.isEmpty()) {
            results += CapabilityResult(
                capability = SourceCapability.CHAPTERS,
                ok = false,
                detail = "the book page listed 0 chapters"
            )
        } else {
            record(
                SourceCapability.CHAPTERS, chaptersResult,
                if (chapters != null) "${chapters.size} chapter(s)" else ""
            )
        }

        // TEXT — a chapter must produce readable text.
        // v1.0.5 (A3): sample an UNLOCKED chapter — chapters
        // whose names mark them paid/locked are skipped, the
        // sampler steps forward when one chapter is individually
        // unreadable, and when nothing unlocked exists (or every
        // sample is a paywall notice) the step reports the
        // distinct paid/locked state instead of "unreadable".
        val chapterList = chapters ?: emptyList()
        // v1.0.6 (WT): name-based lock detection misses sites that
        // mark locks only in the chapter ROW markup (novelight's
        // lock badge) — sampling then reads a locked chapter, gets
        // empty text and reports a breakage that is really the
        // site's paywall. For declarative sources the row-locked ids
        // are subtracted too; other source kinds behave exactly as
        // before (the service answers an empty set for them).
        val rowLockedIds = if (chapters != null) {
            service.lockedChapterIds(handle, detailed)
        } else {
            emptySet()
        }
        val unlockedChapters = chapterList.filterNot {
            ChapterLocks.nameSuggestsLocked(it.name) || it.id in rowLockedIds
        }
        when {
            chapters == null -> results += CapabilityResult(
                capability = SourceCapability.TEXT,
                ok = false,
                detail = "no chapter to read"
            )
            chapterList.isEmpty() -> results += CapabilityResult(
                capability = SourceCapability.TEXT,
                ok = false,
                detail = "not checked — the chapter list was empty"
            )
            unlockedChapters.isEmpty() -> results += CapabilityResult(
                capability = SourceCapability.TEXT,
                ok = false,
                detail = "all ${chapterList.size} chapter(s) are marked paid or " +
                    "locked on this site — locked chapters can't be sampled",
                // v1.0.6: a limit of the site, not a breakage —
                // the verdict reads WORKING_WITH_LIMITS when
                // this is the only core failure (see judge).
                limitOnly = true
            )
            else -> {
                // v1.5.0 (A4): the sampler is a function so the
                // whole sampling can run TWICE — once over the
                // list as fetched, and, when every sample died
                // on a RESOLUTION-shaped failure (the saved
                // chapter addresses went stale — the site moved
                // its URLs, the link-Asura "Overgeared" /
                // link-Comix exhibits), once more over a FRESH
                // chapter list. A dangling reference must never
                // dead-end the text leg while the book exists.
                suspend fun sampleOnce(
                    candidates: List<app.xreader.extensionapi.SourceChapter>
                ): TextSample {
                    var sampledName = ""
                    var sampledPlain: String? = null
                    var sampledError: String? = null
                    var paywalled = false
                    // v1.3.0 (E5): the prose-density floor — a
                    // sample that is page furniture (navigation,
                    // ads, a protected site's chrome) must not
                    // pass the text step on character count
                    // alone. The sampler keeps looking for a
                    // sample that reads as STORY PROSE;
                    // furniture is remembered (it proves the
                    // chapter opened) but can only pass if
                    // nothing better exists AND it clears the
                    // floor — which furniture by construction
                    // doesn't.
                    var proseName = ""
                    var prosePlain: String? = null
                    var furnitureVerdict: ProseDensity.Verdict? = null
                    var resolutionFailure = false
                    for (candidate in candidates.take(3)) {
                        val textResult = service.guarded(handle) {
                            it.chapterContent(candidate)
                        }
                        val html = (textResult as? AppResult.Ok)?.value?.html
                        val plain = html
                            ?.replace(Regex("<[^>]+>"), " ")
                            ?.replace(Regex("\\s+"), " ")
                            ?.trim()
                        if (plain != null &&
                            (sampledPlain == null ||
                                plain.length > sampledPlain.length)
                        ) {
                            sampledPlain = plain
                            sampledName = candidate.name
                        }
                        if (plain != null && plain.isNotBlank() &&
                            prosePlain == null
                        ) {
                            val verdict = proseVerdictOf(html, plain)
                            if (verdict.isProse) {
                                prosePlain = plain
                                proseName = candidate.name
                            } else if (furnitureVerdict == null) {
                                furnitureVerdict = verdict
                            }
                        }
                        if (textResult is AppResult.Err) {
                            if (sampledError == null) {
                                sampledError = textResult.error.detail
                            }
                            if (isResolutionFailure(textResult.error.detail)) {
                                resolutionFailure = true
                            }
                        }
                        if (ChapterLocks.pageSuggestsLocked(plain ?: "")) {
                            paywalled = true
                        }
                        if (prosePlain != null) break
                        if (!plain.isNullOrBlank() && furnitureVerdict == null) break
                    }
                    return TextSample(
                        prosePlain = prosePlain,
                        proseName = proseName,
                        sampledPlain = sampledPlain,
                        sampledName = sampledName,
                        sampledError = sampledError,
                        furnitureVerdict = furnitureVerdict,
                        paywalled = paywalled,
                        resolutionFailure = resolutionFailure
                    )
                }
                var sample = sampleOnce(unlockedChapters)
                var refreshedList = false
                if (sample.prosePlain == null && sample.resolutionFailure) {
                    // The saved addresses are stale: re-fetch
                    // the chapter list ONCE and sample the
                    // fresh list (its rows ARE the re-link —
                    // same book, current addresses).
                    val fresh = service.guarded(handle) { it.chapters(detailed) }
                    val freshList = (fresh as? AppResult.Ok)?.value
                    if (!freshList.isNullOrEmpty()) {
                        val freshLocked = service.lockedChapterIds(handle, detailed)
                        val freshUnlocked = freshList.filterNot {
                            ChapterLocks.nameSuggestsLocked(it.name) ||
                                it.id in freshLocked
                        }
                        if (freshUnlocked.isNotEmpty()) {
                            val retry = sampleOnce(freshUnlocked)
                            refreshedList = true
                            if (retry.prosePlain != null ||
                                sample.sampledError == null
                            ) {
                                sample = retry
                            }
                        }
                    }
                }
                val prosePlain = sample.prosePlain
                val proseName = sample.proseName
                val furnitureVerdict = sample.furnitureVerdict
                val paywalled = sample.paywalled
                val sampledError = sample.sampledError
                val chosenPlain = prosePlain ?: sample.sampledPlain
                val chosenName = if (prosePlain != null) {
                    proseName
                } else {
                    sample.sampledName
                }
                proofChapter = chosenName
                proofFirstLine = chosenPlain?.take(120) ?: ""
                results += CapabilityResult(
                    capability = SourceCapability.TEXT,
                    ok = prosePlain != null,
                    detail = when {
                        prosePlain != null ->
                            "${prosePlain.length} characters of story text " +
                                "read from '${proseName.take(40)}'" +
                                if (refreshedList) {
                                    " — the saved chapter addresses were " +
                                        "stale, so the list was refreshed first"
                                } else {
                                    ""
                                }
                        furnitureVerdict != null ->
                            "the chapter opened, but what came back " +
                                "isn't story text — ${furnitureVerdict.reason}"
                        paywalled ->
                            "the chapters sampled ask for payment or sign-in " +
                                "instead of showing text"
                        sampledError != null ->
                            sampledError ?: "the chapter text didn't load"
                        else ->
                            "the chapter opened but its text was empty"
                    }
                )
            }
        }


        // R24: the account bookshelf, when the source declares one.
        // Read through the user's login session; a failure here is a
        // capability gap, never a core failure.
        if (service.declarativeConfigOf(handle)?.bookshelf != null) {
            results += when (val shelf = service.bookshelf(handle, 1)) {
                is AppResult.Ok -> CapabilityResult(
                    SourceCapability.BOOKSHELF, ok = true,
                    detail = "${shelf.value.books.size} books on the " +
                        "first bookshelf page"
                )
                is AppResult.Err -> CapabilityResult(
                    SourceCapability.BOOKSHELF, ok = false,
                    detail = "the bookshelf didn't load — log in on " +
                        "this source, then test again"
                )
            }
        }

        // v1.3.0 (E4): a MAINTAINER-VERIFIED source whose drive
        // died on the CONNECTION (a timeout or network failure
        // on any reading-core step — the boti case, where the
        // phone's slow connection vetoed a lane the maintainers
        // verified end-to-end) is not "needs setup": the check
        // itself couldn't finish. Its failed core steps become
        // pass-with-limit steps carrying the pending wording —
        // the verdict lands on Working-with-limits and the
        // first real read (or the next check on a better
        // connection) confirms for real. A step that failed on
        // CONTENT (empty list, no prose) is NOT converted:
        // maintainer verification never papers over a site
        // that actually stopped answering properly.
        val declarative = handle.source as? DeclarativeSource
        if (declarative?.config?.maintainerVerified == true) {
            for (index in results.indices) {
                val step = results[index]
                if (!step.ok && !step.notApplicable && !step.limitOnly &&
                    step.capability in ContractVerdict.READING_CORE &&
                    isTransportFailure(step.detail)
                ) {
                    results[index] = step.copy(
                        ok = true,
                        limitOnly = true,
                        detail = "couldn't be confirmed on this " +
                            "connection (${step.detail}) — these are " +
                            "Xreader's verified rules for this site; " +
                            "the first read confirms them"
                    )
                }
            }
        }

        // Optional extras: not offered ≠ failure. The enrichment
        // calls run through the guarded path like everything else.
        results += optionalViaGuard(handle, SourceCapability.REVIEWS) {
            it.reviews(detailed)
        }
        results += optionalViaGuard(handle, SourceCapability.COMMENTS) {
            it.comments(detailed)
        }
        results += optionalViaGuard(handle, SourceCapability.RELATED) {
            it.related(detailed)
        }

        val now = System.currentTimeMillis()
        return ContractVerdict(
            state = ContractVerdict.judge(results, now),
            results = results,
            proofBookTitle = proofBook,
            proofChapterTitle = proofChapter,
            proofFirstLine = proofFirstLine,
            checkedAtMillis = now
        )
    }

    /** v1.5.0 (A4): one text-sampling pass's outcome. */
    private data class TextSample(
        val prosePlain: String?,
        val proseName: String,
        val sampledPlain: String?,
        val sampledName: String,
        val sampledError: String?,
        val furnitureVerdict: ProseDensity.Verdict?,
        val paywalled: Boolean,
        /** Any sampled failure was RESOLUTION-shaped — the
         * chapter address itself didn't resolve (a stale
         * saved reference), as opposed to the chapter
         * resolving and its content failing. */
        val resolutionFailure: Boolean
    )

    /** v1.5.0 (A4): is this failure the shape of a chapter
     * reference that no longer resolves — the trigger for
     * the one fresh-list re-link in the text step (and the
     * same shapes the reader's re-resolution keys on)? */
    private fun isResolutionFailure(detail: String?): Boolean {
        val text = detail?.lowercase() ?: return false
        return "wasn't found" in text || "not found" in text ||
            "http 404" in text || "no readable text" in text ||
            "isn't in the book anymore" in text ||
            "refresh chapter list" in text
    }

    /** v1.3.0 (E4): did this failed step die on the
     * connection rather than on content? The guarded calls
     * surface transport failures with these wordings (typed
     * network/unreachable errors and timeouts). */
    private fun isTransportFailure(detail: String): Boolean {
        val text = detail.lowercase()
        return "timed out" in text || "timeout" in text ||
            "couldn't reach" in text || "could not reach" in text ||
            "network" in text || "connection" in text ||
            "unreachable" in text || "didn't answer" in text ||
            "did not answer" in text
    }

    /** v1.3.0 (E5): one sampled chapter's density verdict —
     * its plain text judged with its link text measured from
     * the content HTML (furniture is mostly links). */
    private fun proseVerdictOf(html: String?, plain: String): ProseDensity.Verdict {
        val linkText = html?.let { markup ->
            runCatching {
                org.jsoup.Jsoup.parseBodyFragment(markup).select("a")
                    .joinToString(" ") { it.text() }
            }.getOrDefault("")
        } ?: ""
        return ProseDensity.judge(plain, linkText)
    }

    private suspend fun optionalViaGuard(
        handle: SourceHandle,
        capability: SourceCapability,
        call: (app.xreader.extensionapi.Source) -> Any?
    ): CapabilityResult {
        return when (val result = service.guarded(handle, call)) {
            is AppResult.Ok -> CapabilityResult(
                capability = capability,
                ok = true,
                detail = if (result.value == null) {
                    "this source doesn't offer it"
                } else {
                    "available"
                }
            )
            is AppResult.Err -> CapabilityResult(
                capability = capability,
                ok = false,
                detail = "offered, but it failed to load"
            )
        }
    }
}
