// Code map: Add-by-link learner probing.
// Owns site probing for the learner. Few requests, stop on 429, never invent chapter text.
// Behaviour-preserving cleanup only — see CODEMAP.md and CONSTRAINTS.md.
package app.xreader.data.extension

import app.xreader.core.error.AppError
import app.xreader.core.error.AppResult
import app.xreader.core.error.ErrorText
import app.xreader.data.net.HttpTransport
import app.xreader.extensionapi.HostHtml
import app.xreader.extensionapi.HostLog
import app.xreader.extensionapi.HostStore
import app.xreader.extensionapi.SourceBook
import app.xreader.extensionapi.SourceContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.net.URI

/**
 * "Add source from link" probing (PLAN Amendment 7): fetch the page
 * the user pasted, infer selectors ([LinkInference]), then TEST-DRIVE
 * the candidate source — a real book fetch, a real chapter list, and
 * one real chapter's text — before anything is saved. If the site
 * needs login, the outcome says so and the assisted-login flow runs
 * first (the probe's provisional session then carries the cookies).
 *
 * Failure copy is plain and leaves the door open: Phase 5's AI
 * selector retries smarter on sites these heuristics can't read —
 * and faces the very same test-drive before anything is saved.
 *
 * Proposer order (v1.0.4, D15; v1.0.5, A11/A4): the known-sites
 * fast lane ([KnownSites]) for recognised domains first, then the
 * built-in templates and [LinkInference] (Madara fast-path,
 * cluster rules), then [HeuristicProposer] (density + clustering,
 * still no AI), and only then — as a separate user tap — the AI
 * selector. Repair ([probe] with tryAllProposers) test-drives
 * EVERY automatic candidate and keeps the best passing one. A
 * site readable without AI never waits for AI.
 */
class LinkProber(
    private val contextFactory: HostContextFactory,
    private val sessionStore: SessionStore
) {

    data class TestDriveResult(
        val bookTitle: String,
        val chapterCount: Int,
        val firstChapterTitle: String,
        val chapterTextPreview: String,
        val chapterTextLength: Int,
        /** v1.0.1: search was VERIFIED against the live site (a real
         * search returned a result that resolves to a book page). */
        val searchVerified: Boolean = false,
        /** Plain-words proof line, e.g. "Search works — 'moon'
         * found 4 books". Null when search couldn't be verified. */
        val searchProof: String? = null,
        /** v1.0.1: the proven chapter list (remote id + name) — the
         * save paths persist these so a verified book never opens
         * to an empty chapter list. */
        val provenChapters: List<Pair<String, String>> = emptyList(),
        /** v1.0.1: the probe found a reviews section on the book
         * page (the source will offer Reviews on Book Detail). */
        val reviewsFound: Boolean = false,
        /** v1.0.5 (A5): WHY search failed its filtering proof, in
         * plain words ("search doesn't filter — …"). Null when
         * search verified or the source has no search at all. */
        val searchFailure: String? = null,
        /** v1.0.5 (A3): how many of the book's chapters are
         * lock-marked (paid) on the site. The sampled chapter is
         * always an unlocked one. */
        val lockedChapterCount: Int = 0,
        /** v1.0.6: the drive listed the book's chapters but
         * could not sample any chapter text, because EVERY
         * chapter on the test book is paid or locked. The
         * candidate PASSED with this limit recorded — it is
         * the one and only text-step outcome allowed to pass
         * without a proven chapter; any other text failure
         * (empty, unreadable, a paywall notice on an unlocked
         * chapter, a fetch error) still fails the candidate.
         * In candidate ranking a pass with this limit ranks
         * below any fully-proven pass. */
        val allChaptersLocked: Boolean = false,
        /** v1.0.6.1 (P4): the drive could not READ the book's
         * lock marks (the lock read itself failed), so no chapter
         * could be proven unlocked; the candidate passed only
         * because its sampled text passed the prose gate. The
         * limit is recorded so the verdict stays honest — the
         * text was read directly, the locks were never checked.
         * In candidate ranking a pass with this limit ranks below
         * a clean fully-proven pass and above an all-locked
         * pass-with-limits. The curated fast lane never carries
         * it (hand-verified configs are exempt from the gate). */
        val lockStateUnknown: Boolean = false,
        /** v1.0.5 (A6): the driven book page carried a cover the
         * source can show. False is surfaced as a warning, never
         * silently (D19's letter tiles). */
        val coverFound: Boolean = true,
        /** v1.0.5 (A6): plain-words cover warning when
         * [coverFound] is false. */
        val coverWarning: String? = null,
        /** v1.0.6.2 (F5): the semantic gate's verdict on the
         * site's list shape for this drive — CLEAN (the items
         * read as books), BORDERLINE (some post-shaped titles
         * among books; the borderline AI check may be consulted
         * by the flow), FEED (the items read as posts, not
         * books — such a drive never returns Ok). Lane-verified
         * candidates and drives that couldn't read a list
         * report CLEAN: the gate did not judge them. */
        val listShape: ListShapeVerdict = ListShapeVerdict.CLEAN,
        /** v1.0.6.2 (F5): the listing titles the semantic gate
         * judged (up to a small sample) — carried out so the
         * borderline AI check can be shown what the drive saw. */
        val sampleTitles: List<String> = emptyList(),
        /** v1.0.9 (gate fix): when the drive's self-heal
         * repaired the candidate's chapter rules mid-drive,
         * the healed config — the probe flow has always
         * adopted it from the scored drive; the public result
         * now carries it too, so EVERY save path (AI
         * proposals, Legado imports, the parser editor)
         * saves the rules that actually passed. Null when
         * no heal happened. */
        val healedConfig: DeclarativeConfig? = null,
        /** WS3 (class J): the drive proved the book through an
         * IMAGE chapter — the sampled chapter's content is
         * pictures, not prose (comic-style books the app reads
         * by design). The pass is recorded, like the all-locked
         * pass-with-limits, so the verdict stays honest about
         * what was actually proven. */
        val imageChapter: Boolean = false,
        /** v1.3.0 (E4): a MAINTAINER-VERIFIED lane whose
         * on-device drive could not complete (a slow connection
         * turned its rendered book page into a timeout), saved
         * on the light proof — its catalogue answered — with
         * the full proof still pending its first real read.
         * The counts/preview are then the light proof's, not a
         * drive's, and the Health wording says so plainly. */
        val proofPending: Boolean = false
    )

    /** v1.0.6.2 (F5): what a test-drive's semantic gate made of
     * the site's list — see [TestDriveResult.listShape]. */
    enum class ListShapeVerdict { CLEAN, BORDERLINE, FEED }

    /** The distinctive search word for verification: the longest
     * word of the book's title (≥4 letters), else its first word. */
    fun distinctiveWord(title: String): String {
        val words = title.split(Regex("[^A-Za-z\u4e00-\u9fff\uac00-\ud7a3]+"))
            .filter { it.isNotBlank() }
        return words.maxByOrNull { it.length }?.takeIf { it.length >= 4 }
            ?: words.firstOrNull() ?: "the"
    }

    data class Draft(
        val config: DeclarativeConfig,
        val testDrive: TestDriveResult,
        val bookUrl: String,
        val host: String
    )

    /**
     * One proposer's story in a probe (v1.0.6): which proposer
     * ran, the furthest step it reached ("book page",
     * "chapter list", "chapter text", "passed"), and a short
     * plain reason. One line per candidate actually driven —
     * persisted by Repair and pasted into problem details, so
     * a failure is debuggable from the user's own report
     * instead of a vanished on-screen message.
     */
    data class StageLine(
        val proposer: String,
        val step: String,
        val detail: String
    ) {
        /** The one-line rendering used in notes and pastes. */
        fun render(): String = "$proposer — $step: $detail"
    }

    sealed interface Outcome {
        data class Ready(
            val draft: Draft,
            /** v1.0.6: every proposer's stage line, in the
             * order they were driven. */
            val stageLines: List<StageLine> = emptyList()
        ) : Outcome

        data class LoginRequired(
            val loginUrl: String,
            val host: String,
            /** v1.0.6 (W4): the page asks for a human check, not
             * (only) a password — the sign-in screen opens in its
             * SITE_CHECK mode. */
            val siteCheck: Boolean = false
        ) : Outcome

        /**
         * v1.5.2 fix (FIX-1b, §2 five-leg rule): a recipe WAS
         * derived but the five legs did not all prove. The source
         * may be saved in exactly this honest state — "added,
         * reading not proven" — visible as such, never reported as
         * success. [missingLegs] names the unproven legs in plain
         * words. This state EXISTS as a code outcome and is
         * reachable from probeImpl's end (a candidate that reached
         * the chapter-list leg but no further).
         */
        data class NotProven(
            val config: DeclarativeConfig,
            val host: String,
            val bookUrl: String,
            val missingLegs: List<String>,
            val stageLines: List<StageLine> = emptyList(),
            /** v1.5.2 (round-5 Branch 1): the same escalation
             * signal [Failed] carries — a plain probe that
             * derived a recipe but could not prove its legs
             * may still be one rendered retry away from proof
             * (the legs it missed are exactly the ones a
             * browser-view drive reads differently: cross-host
             * chapter fetches the static whitelist refuses, or
             * shell pages). Without this field a NotProven
             * outcome could NEVER trigger the Add-from-link
             * flow's automatic rendered retry — the VM settled
             * in milliseconds and the retry the design promises
             * was unreachable from this state. Set only where
             * [Failed.renderWorthTrying] is set: never on a
             * probe that itself ran forced. */
            val renderWorthTrying: Boolean = false
        ) : Outcome {
            companion object {
                /** The honest state's exact display words (§2). */
                const val STATE_LABEL = "added, reading not proven"
            }
        }

        /**
         * A failed probe. [proposersTried] (v1.0.5.1) names the
         * proposer stages that were actually evaluated, in plain
         * words — empty when the probe refused before any stage
         * ran (a bad link, an unreachable page, a JS shell), so a
         * failure report starts from facts instead of guesses.
         * [stageLines] (v1.0.6) adds the per-proposer detail:
         * the furthest step each one reached and why it stopped.
         */
        data class Failed(
            val message: String,
            val proposersTried: List<String> = emptyList(),
            val stageLines: List<StageLine> = emptyList(),
            /** v1.0.7: the plain probe failed and a renderer
             * is wired and permitted — one automatic retry
             * through the browser view is worth it (the
             * Add-from-link flow takes it without asking; the
             * user never picks a mode). Never set on a probe
             * that itself ran forced, on early refusals (bad
             * link, login, connection), or when no render
             * could actually happen. (Whether anything already
             * rendered during the plain pass does NOT clear it:
             * a rendered home page says nothing about the book
             * page the probe walked into.) */
            val renderWorthTrying: Boolean = false
        ) : Outcome
    }

    /**
     * Probe a pasted link. [aiAvailable] (v1.0.5, A10) only
     * chooses the failure COPY: the AI detector is mentioned
     * solely when its button will actually render on the
     * Add-from-link screen; otherwise the copy points at
     * Providers & keys or a book-page link instead.
     * [tryAllProposers] (v1.0.5, A4 — Repair) test-drives every
     * automatic candidate, not just the first that analyses, and
     * keeps the best passing one.
     *
     * v1.0.5.1: the probe parses whole pages (jsoup over ~75 KB
     * documents, selector synthesis across the DOM) — that is
     * CPU work and must never run on the caller's thread, so
     * every public entry point of this class hops to
     * [Dispatchers.Default] first. Callers (view models, the
     * heal sweep) stay responsive no matter what they launch on.
     */
    suspend fun probe(
        rawUrl: String,
        aiAvailable: Boolean = false,
        tryAllProposers: Boolean = false,
        // v1.0.6.2 (F5): the borderline AI verify hook — asked
        // at most once per probe, only when a passing
        // candidate's list shape judged BORDERLINE, with the
        // sampled listing titles and a chapter-text excerpt.
        // true = "these are books", false = "they are not",
        // null = the AI is unavailable (no key, feature off,
        // call failed) and the deterministic verdict stands.
        // Null (the default) = no AI check is wired in.
        semanticVerifier: (suspend (List<String>, String) -> Boolean?)? = null,
        // v1.0.7: run this probe through the browser view from
        // the first fetch (the automatic escalation retry — see
        // Outcome.Failed.renderWorthTrying). The saved source
        // is marked needsRendering when the drive passes, as
        // with any rendered probe (TR1/Q5).
        forceRender: Boolean = false
    ): Outcome = withContext(Dispatchers.Default) {
        // v1.2.2 crash net: the probe's stages guard their own
        // work, but a collaborator can still throw past them —
        // the AI verify lambda is invoked with no catch at its
        // call site, and an Error (a stack overflow or OOM from
        // a deep DOM walk) bypasses every catch (Exception)
        // island. Callers launch uncaught, so whatever escapes
        // would crash the app; here it becomes an honest
        // failure instead. (First external crash report,
        // 2026-10-31: both add flows died on tap.)
        try {
            probeImpl(rawUrl, aiAvailable, tryAllProposers, semanticVerifier, forceRender = forceRender)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (t: Throwable) {
            DiagnosticLog.record(
                "add from link",
                "the check stopped on an unexpected error",
                "${t.javaClass.simpleName}: ${t.message?.take(120) ?: "no detail"}"
            )
            Outcome.Failed(
                message = "Something went wrong while Xreader was looking at " +
                    "that site, so it stopped the check instead of crashing. " +
                    "Nothing was saved — please try again."
            )
        }
    }

    /** The probe itself; see [probe] for the contract. Always
     * entered on [Dispatchers.Default] via the public wrapper.
     * [walkedIn] is the F4 guard: a probe that already walked
     * in from a home page never walks in again. */
    private suspend fun probeImpl(
        rawUrl: String,
        aiAvailable: Boolean = false,
        tryAllProposers: Boolean = false,
        semanticVerifier: (suspend (List<String>, String) -> Boolean?)? = null,
        walkedIn: Boolean = false,
        forceRender: Boolean = false
    ): Outcome {
        val url = normaliseUrl(rawUrl)
        if (url == null) {
            // v1.0.6.1 (P1/P6): the refusal stays word for word;
            // the rejected input's fingerprint (length, invisible
            // code points) goes to the diagnostic log instead, so
            // the next refusal arrives with its evidence attached
            // in Copy details.
            DiagnosticLog.record(
                "add from link",
                "That doesn't look like a web address — check the link and try again.",
                inputDiagnostics(rawUrl)
            )
            return Outcome.Failed("That doesn't look like a web address — check the link and try again.")
        }
        val host = CookieParsing.hostOf(url)
        if (host == null) {
            DiagnosticLog.record(
                "add from link",
                "That doesn't look like a web address — check the link and try again.",
                inputDiagnostics(rawUrl)
            )
            return Outcome.Failed("That doesn't look like a web address — check the link and try again.")
        }
        // v1.0.9: a seeded site is named in the diagnostics —
        // the seed is a head-start only; the probe still
        // test-reads the site live like any other.
        SeedCatalog.nameFor(host)?.let { seedName ->
            DiagnosticLog.record(
                "add from link",
                "Known site: $seedName ($host) — a seeded catalogue " +
                    "entry; the probe still test-reads it live."
            )
        }
        // v1.0.6 (W2/TR1): probes escalate — a page that arrives
        // as a JavaScript shell is re-fetched through the browser
        // view once, and the RENDERED page is what gets studied
        // below. With no renderer wired (or the policy saying no)
        // the probe runs on the static client exactly as before.
        val stack = probeStack(host, forceRender = forceRender)
        val escalating = stack.escalating
        val fetcher = stack.fetcher
        val context = probeContext(fetcher, host)

        val firstFetch = fetcher.get(url)
        val firstResponse = when (firstFetch) {
            is AppResult.Err -> {
                // v1.5.2 (§2, Failure A — the first-fetch rule): a
                // first-fetch Err whose detail is a CHALLENGE detail
                // enters the held-gate path exactly as a classified
                // body does. The fetch layer converts challenges
                // into typed Errs (PageFetcher), so converting one
                // into a terminal failure here bypassed the gate
                // entirely (BOTI died at this line in v1.5.1).
                // Invariant: on the probe road, no challenge becomes
                // a terminal failure before the held gate has run.
                val detail = firstFetch.error.detail
                if (SiteCheck.isChallengeDetail(detail)) {
                    // One forced render-and-record pass through the
                    // rendered stack (the harvest road); if it also
                    // errs, the verdict is HELD — LoginRequired with
                    // siteCheck — never Failed.
                    val renderStack = probeStack(host, forceRender = true)
                    when (val rendered = renderStack.fetcher.get(url)) {
                        is AppResult.Ok -> rendered.value
                        is AppResult.Err -> return Outcome.LoginRequired(
                            url, host, siteCheck = true
                        )
                    }
                } else {
                    return Outcome.Failed(
                        "Xreader couldn't open that page. " +
                            (detail ?: "Check the link and your connection.")
                    )
                }
            }
            is AppResult.Ok -> firstFetch.value
        }
        var bookUrl = firstResponse.finalUrl.ifBlank { url }
        var bookDoc: Document = Jsoup.parse(firstResponse.body, bookUrl)
        // v1.0.6 (W4) → v1.5.0 (ANONYMOUS-FIRST, user rule
        // 2026-11-02): the gate outcome needs EVIDENCE on the
        // page itself — a login wall (a login signal AND no
        // usable public structure, LinkInference's own rule)
        // or a whole-page check interstitial. The old rule
        // also fired on a bare 401/403 or on challenge
        // MARKERS anywhere in the chrome (a Turnstile widget
        // inside a login modal on an otherwise public page),
        // which sent public sites into a sign-in the site
        // never asked for and still didn't work. A bare
        // refusal now falls through to the honest failure
        // below; a real interstitial still routes to the
        // sanctioned screen, exactly as before.
        // v1.5.1 (item 3): a gate classification is NOT a
        // verdict anymore. v1.5.0 returned LoginRequired /
        // the shell refusal from here — before the walk-in,
        // before the API harvest — so an API-driven site
        // whose front page wears a check (BOTI: a Cloudflare
        // page in front of an open api.* host) stopped at
        // "site-check-needed" with manual road-picking
        // buttons, and the automatic escalation never ran.
        // The gate outcome is now RECORDED and held: the
        // probe first escalates on its own (a forced
        // render-and-record pass fills the harvest, the API
        // harvest proposer below drives what it synthesises),
        // and only when every automatic tier has failed does
        // the held gate outcome surface — as the source's
        // sanctioned-screen state, which is the spec's last
        // tier, not its first.
        var gateLogin: Outcome.LoginRequired? = null
        var gateShellMessage: String? = null
        // v1.5.3 (finding #8, fix 3): challenge evidence the
        // probe session picks up AFTER classification — the
        // classified first page is judged once, but a later
        // rendered page (the booted app's own check widget)
        // can still prove a human check stands in the way.
        // Snapshotted at the escalation stage and re-read at
        // surfacing; either reading can set it, never unset.
        var gateChallengeEvidence = false
        if (LinkInference.needsLogin(bookDoc, bookUrl)) {
            gateLogin = Outcome.LoginRequired(
                bookUrl, host, siteCheck = false
            )
        } else if (SiteCheck.isChallengePage(firstResponse.body)) {
            gateLogin = Outcome.LoginRequired(
                bookUrl, host, siteCheck = true
            )
        }
        // v1.5.1 (item 3): a held gate outranks the status
        // refusal — a check page served WITH an error status
        // (Cloudflare's 403 shape) is still a check to
        // escalate past, not a dead page.
        if (firstResponse.status !in 200..299 && gateLogin == null) {
            return Outcome.Failed(
                "The site answered with an error (HTTP ${firstResponse.status}), so Xreader couldn't look at the page."
            )
        }
        // v1.0.5 (A9): a JavaScript app shell can't be read by
        // ANY static pipeline — refuse plainly, install nothing,
        // and never imply the AI detector would have saved it
        // (it reads the same fetched HTML).
        // v1.0.6: a page STILL a shell at this point was already
        // re-fetched through the browser view by the fetch layer
        // whenever that was allowed (TR1) — the copy says which
        // of the two honest things happened. When no render was
        // attempted (no renderer, master switch off, background),
        // the refusal is the pre-v1.0.6 one, word for word.
        if (LinkInference.isJsShell(bookDoc)) {
            // v1.5.1 (item 3): held, not returned — the API
            // harvest below gets its chance first (an app
            // shell's own calls are exactly what it reads);
            // this refusal surfaces only if the harvest and
            // every other automatic tier fail too.
            gateShellMessage = if (escalating?.renderedAny == true) {
                "This site builds its pages with JavaScript, and even the " +
                    "browser view couldn't get it to show its books — it may " +
                    "need a sign-in or a quick human check first, or it may " +
                    "have changed. No source was added."
            } else {
                "This site loads its pages with JavaScript — Xreader can't read it yet, " +
                    "so no source was added. The page only exists after the site's own " +
                    "scripts run, which no automatic detector can follow."
            }
        }

        // ── Candidate bookkeeping (A4) ──────────────────────────
        // Every proposer's candidate is test-driven and scored;
        // the best passing one wins, and when none pass, the
        // failure that got FURTHEST is the one reported (so the
        // message names the step that actually broke).
        var bestDraft: Draft? = null
        var bestRank: List<Int>? = null
        // v1.5.2 fix: the add path may stop early only on a
        // PROVEN leader. A proof-pending draft (rank tier -1,
        // the E4 light proof) "saves only when nothing proved
        // more" — returning on it at a mid-probe checkpoint
        // would bar every later proposer from proving more,
        // and a stale lane would permanently shadow the
        // site's own harvested road (the live BOTI failure:
        // the old lane light-proved on a transient drive
        // timeout and the derived API recipe never drove).
        // The mandatory end-of-probe return still takes the
        // pool leader as-is, proof-pending included.
        fun provenDraft(): Draft? = bestDraft?.takeIf {
            (bestRank?.firstOrNull() ?: -1) >= 0
        }
        var bestFailure: Pair<Int, String>? = null
        /** v1.5.2 fix (FIX-1b): furthest partial candidate (steps, config). */
        var bestPartial: Pair<Int, DeclarativeConfig>? = null
        // v1.0.5.1: the proposer stages actually evaluated, in
        // plain words and evaluation order — carried out on the
        // failure so the next diagnosis (Repair's note, a
        // support paste) starts from facts, not guesses.
        val proposersTried = mutableListOf<String>()
        // v1.0.6: one stage line per candidate actually driven
        // — the probe's own log, carried out on Ready and
        // Failed alike so Repair can persist it and a pasted
        // problem report shows what each proposer did.
        val stageLines = mutableListOf<StageLine>()
        // v1.0.6 (W2): when the browser view read pages during
        // this probe, the outcome's log leads with that fact —
        // Repair persists it, and the Details page can explain
        // why the source was flipped to the browser view (Q5).
        fun outcomeLines(): List<StageLine> =
            if (escalating?.renderedAny == true) {
                listOf(
                    StageLine(
                        "browser view", "pages",
                        "pages were read with the browser view — this " +
                            "site builds them with JavaScript"
                    )
                ) + stageLines
            } else {
                stageLines.toList()
            }
        fun tried(tag: String) {
            if (tag !in proposersTried) proposersTried += tag
        }
        // v1.0.6.2 (F5): the borderline AI check is spent at
        // most once per probe, however many candidates judge
        // borderline while competing.
        var aiVerifyUsed = false
        // v1.5.2 fix: a NO from that one check is a verdict on
        // the site's LIST (the sampled titles it judged), not
        // on one candidate — a later candidate presenting the
        // same borderline list (the second inference pass
        // re-drives the same catalogue) meets the same verdict
        // without re-spending the call. Before this, the
        // second pass's identical candidate sailed past the
        // spent check and saved rules the AI had just refused.
        var aiRejectedTitles: List<String>? = null
        // v1.2.3: set when a candidate passed the book
        // test-drive but held no catalogue at all (the gate in
        // consider()). When no candidate drafts, this failure
        // outranks the step failures: the book demonstrably
        // read, so the catalogue is the honest whole story.
        var catalogueFailure: String? = null
        suspend fun consider(
            proposer: String,
            config: DeclarativeConfig,
            driveBookUrl: String,
            drive: ScoredDrive
        ) {
            when (val result = drive.result) {
                is AppResult.Ok -> {
                    // v1.0.6.2 (F5): a BORDERLINE list shape is
                    // the one band where the AI is asked to
                    // verify MEANING before anything is saved —
                    // clear passes and clear feeds never spend
                    // the call. A NO turns this candidate into a
                    // semantic failure: it is not saved, and the
                    // probe's ordinary escalation (other
                    // proposers, then the AI detector) continues.
                    // A YES is recorded on the stage lines, so
                    // the AI's work is visible in the repair
                    // record instead of invisible. A null (AI
                    // unavailable) leaves the deterministic
                    // borderline verdict standing — the follow-up
                    // book check inside the drive already passed.
                    var semanticFailure: String? = null
                    if (result.value.listShape == ListShapeVerdict.BORDERLINE &&
                        aiRejectedTitles != null &&
                        result.value.sampleTitles == aiRejectedTitles
                    ) {
                        // The standing NO for this exact list
                        // (see aiRejectedTitles' declaration).
                        semanticFailure =
                            "The AI check looked at the site's list " +
                                "and said the items don't look like " +
                                "books — more like posts — so those " +
                                "rules weren't saved."
                        stageLines += StageLine(
                            "AI check", "chapter list",
                            "the items don't look like books"
                        )
                    } else if (
                        result.value.listShape == ListShapeVerdict.BORDERLINE &&
                        semanticVerifier != null && !aiVerifyUsed
                    ) {
                        aiVerifyUsed = true
                        when (semanticVerifier.invoke(
                            result.value.sampleTitles,
                            result.value.chapterTextPreview
                        )) {
                            true -> stageLines += StageLine(
                                "AI check", "confirmed",
                                "confirmed these are books"
                            )
                            false -> {
                                aiRejectedTitles = result.value.sampleTitles
                                semanticFailure =
                                    "The AI check looked at the site's list " +
                                        "and said the items don't look like " +
                                        "books — more like posts — so those " +
                                        "rules weren't saved."
                                stageLines += StageLine(
                                    "AI check", "chapter list",
                                    "the items don't look like books"
                                )
                            }
                            null -> Unit
                        }
                    }
                    if (semanticFailure != null) {
                        val failure = bestFailure
                        if (failure == null || 1 > failure.first) {
                            bestFailure = 1 to semanticFailure
                        }
                    } else if (
                        (drive.healedConfig ?: config).popular == null &&
                        (drive.healedConfig ?: config).latest == null
                    ) {
                        // v1.2.3 — THE CATALOGUE GATE: the book
                        // test-drive passed, but these rules hold
                        // no book list at all. Before v1.2.3 such
                        // a candidate was drafted and saved, and
                        // the source then failed Health with
                        // "has no catalogue page" before fetching
                        // anything — a saved-but-broken source
                        // (botitranslation, novelbuddy). A source
                        // without a verified catalogue is not a
                        // source: the candidate is not drafted,
                        // and if nothing else drafts, the probe
                        // fails HERE, at add time, in plain words.
                        stageLines += StageLine(
                            proposer, "book list",
                            "the book read fine, but no page on the " +
                                "site gave a readable book list — a " +
                                "source needs one, so these rules " +
                                "weren't saved"
                        )
                        if (catalogueFailure == null) {
                            catalogueFailure = CATALOGUE_MISSING_MESSAGE
                        }
                    } else {
                    stageLines += when {
                        result.value.proofPending -> StageLine(
                            proposer, "book list",
                            "saved on Xreader's verified rules for " +
                                "this site — the full check couldn't " +
                                "finish on this connection, so the " +
                                "first read confirms them"
                        )
                        result.value.imageChapter -> StageLine(
                            proposer, "chapter text",
                            "the sampled chapter is pictures, not prose — " +
                                "an image chapter, which this app reads"
                        )
                        result.value.allChaptersLocked -> StageLine(
                            proposer, "chapter text",
                            "all ${result.value.chapterCount} chapters on " +
                                "the test book are paid or locked, so the " +
                                "text couldn't be checked — passed with " +
                                "that limit"
                        )
                        // v1.0.6.1 (P4): a pass whose lock read
                        // failed says so — the text was read
                        // directly, the locks never checked.
                        result.value.lockStateUnknown -> StageLine(
                            proposer, "chapter text",
                            "the chapter locks couldn't be checked — " +
                                "the text was read directly"
                        )
                        else -> StageLine(
                            proposer, "passed", "the test-drive passed"
                        )
                    }
                    // v1.0.8.3: a drive that healed its own
                    // chapter rules drafts the HEALED rules —
                    // the ones that failed never reach the user.
                    val effectiveConfig = drive.healedConfig ?: config
                    if (drive.healedConfig != null) {
                        stageLines += StageLine(
                            proposer, "chapter text",
                            "the chapter rules from the first read didn't " +
                                "read as story text — the drive re-read a " +
                                "chapter page and healed them"
                        )
                    }
                    // Rank: a fully-proven candidate always
                    // beats a pass-with-limits (v1.0.6), then
                    // search proof, chapter count, text length.
                    // v1.0.6.1 (P4): three proof tiers now — a
                    // clean pass (2) beats a lock-unchecked pass
                    // (1), which beats an all-locked pass (0).
                    val rank = listOf(
                        when {
                            // v1.3.0 (E4): a proof-pending draft
                            // ranks below every proven pass — it
                            // saves only when nothing proved more.
                            result.value.proofPending -> -1
                            result.value.allChaptersLocked -> 0
                            result.value.lockStateUnknown -> 1
                            else -> 2
                        },
                        if (result.value.searchVerified) 1 else 0,
                        result.value.chapterCount,
                        result.value.chapterTextLength
                    )
                    val current = bestRank
                    if (current == null ||
                        rankIsBetter(rank, current)
                    ) {
                        bestRank = rank
                        bestDraft = Draft(
                            config = effectiveConfig.copy(
                                searchNeedsSetup = effectiveConfig.search == null ||
                                    !result.value.searchVerified,
                                // v1.0.6 (TR1/Q5): a drive that
                                // passed with rendered pages marks
                                // the saved source — its fetches go
                                // straight to the browser view from
                                // now on (TR3). Repair flips a
                                // source the same way, and Details
                                // says so plainly.
                                needsRendering = effectiveConfig.needsRendering ||
                                    escalating?.renderedAny == true
                            ),
                            testDrive = result.value.copy(
                                reviewsFound = effectiveConfig.reviews != null
                            ),
                            bookUrl = driveBookUrl,
                            host = host
                        )
                    }
                    }
                }
                is AppResult.Err -> {
                    stageLines += StageLine(
                        proposer,
                        when (drive.steps) {
                            0 -> "book page"
                            1 -> "chapter list"
                            else -> "chapter text"
                        },
                        badFileReason(result.error)
                    )
                    val failure = bestFailure
                    if (failure == null || drive.steps > failure.first) {
                        bestFailure = drive.steps to badFileReason(result.error)
                    }
                    // v1.5.2 fix (FIX-1b): a candidate that got as
                    // far as the chapter-list leg (steps >= 1) HAS
                    // a derived recipe — it is the NotProven
                    // candidate if nothing drafts.
                    if (drive.steps >= 1 && !drive.verdict) {
                        val partial = bestPartial
                        if (partial == null || drive.steps > partial.first) {
                            bestPartial = drive.steps to
                                (drive.healedConfig ?: config)
                        }
                    }
                }
            }
        }

        // A failure further down must never discard a candidate
        // that already passed its drive (the fast lane in Repair
        // mode): prefer the passing draft. And when an earlier
        // candidate failed DEEP into its drive (the text step),
        // its precise reason beats a vaguer local one.
        fun failOrDraft(message: String): Outcome {
            // v1.3.0 (E3): the API-discovery seed — a probe that
            // ends without a draft still reports whether the
            // pages it read point at a JSON API (endpoints in
            // the markup/scripts, or a listing-shaped array in
            // the embedded payloads). Four "hard" sites of the
            // last round were exactly this shape; a failure
            // report that names the API road turns the next
            // fix from archaeology into a lookup.
            if (bestDraft == null) {
                val hints = runCatching {
                    EmbeddedJson.apiEndpointHints(bookDoc, bookUrl)
                }.getOrDefault(emptyList())
                val listing = runCatching {
                    EmbeddedJson.embeddedListing(bookDoc)
                }.getOrNull()
                if (hints.isNotEmpty() || listing != null) {
                    val parts = mutableListOf<String>()
                    if (hints.isNotEmpty()) {
                        parts += "the pages point at API endpoints: " +
                            hints.take(4).joinToString(", ")
                    }
                    if (listing != null) {
                        parts += "a book list of ${listing.size} sits in " +
                            "the page data at " +
                            (listing.path.ifEmpty { "(the payload itself)" })
                    }
                    stageLines += StageLine(
                        "API discovery", "endpoints", parts.joinToString("; ")
                    )
                }
            }
            return bestDraft?.let { Outcome.Ready(it, outcomeLines()) }
                ?: Outcome.Failed(
                    // v1.2.3: the catalogue gate's failure
                    // outranks step failures — a candidate's
                    // book read fully, so "no book list" is the
                    // honest whole story for this probe.
                    catalogueFailure
                        ?: bestFailure?.takeIf { it.first >= 2 }?.second
                        ?: message,
                    proposersTried.toList(),
                    outcomeLines(),
                    // v1.0.7: a stage failure with a renderer
                    // wired and permitted is worth ONE rendered
                    // retry (the caller's call — the Add-from-
                    // link flow takes it automatically). A probe
                    // that already ran forced never asks for
                    // another. v1.0.7 draw-check fix: an earlier
                    // version also required that NOTHING had
                    // rendered yet in this probe — wrong for the
                    // walk-in shape: a shell HOME page renders
                    // during the plain pass, which says nothing
                    // about the BOOK page, whose own fetcher
                    // only escalates on a shell detection the
                    // book page may not trip (chikari, on-device
                    // 2026-10-30: home pasted, "No browser").
                    renderWorthTrying = !forceRender &&
                        escalating != null &&
                        escalating.renderAvailable()
                )
        }

        // ── v1.0.5 (A11): the known-sites fast lane ─────────────
        // A recognised domain's known-good shape is driven FIRST,
        // against the pasted book page (or the catalogue's first
        // book when another page of the site was pasted). A failed
        // lane drive never blocks the ordinary pipeline below.
        //
        // v1.0.5.1: the lane is UNCONDITIONAL for recognised
        // domains. It used to be gated on the chapter-page
        // analysis returning null — but that analysis fires on
        // ANY page carrying a ≥300-char low-link prose block,
        // and a normal book page's synopsis is exactly that. On
        // real (untrimmed) pages the verified config was
        // therefore silently skipped, the guessing proposers
        // failed the drive, and Repair rolled back to whatever
        // broken rules were already stored (the novelight
        // 0-chapters device failure the trimmed fixtures never
        // reproduced). A book page's synopsis must never veto
        // curated rules: a recognised domain's known shape is
        // driven first, full stop — the chapter-page analysis
        // below keeps its one legitimate job (rescuing a pasted
        // CHAPTER link for sites the lane doesn't know).
        // v1.5.3 (finding #8, fix 1): a held LOGIN gate still
        // skips the lane — there is no readable book page to
        // drive it against until the owner signs in — but a
        // held SHELL gate no longer does. The shell is the
        // normal front door of an app-driven known site
        // (BOTI's Vite shell holds it on every add), and the
        // lane drives through its own rendered stack with
        // its own wait selector, so the v1.5.1 skip made the
        // lane — including its E4 light-proof safety net —
        // dead code exactly where it mattered. The skip's
        // own era evidence was a login-shaped gate, never a
        // shell; the harvest below stays a later tier.
        val entry = if (gateLogin == null) {
            KnownSites.entryFor(host)
        } else {
            null
        }
        if (entry != null) {
            val laneConfig = KnownSites.fullConfig(
                entry = entry,
                id = sourceIdFor(host, bookUrl),
                name = draftName(bookDoc, host),
                baseUrl = baseOf(bookUrl)
            )
            if (laneConfig != null) {
                // v1.5.7 (Scope E): a lane whose legs live on
                // hosts/credentials the lane itself declares
                // (BOTI's API recipe) samples and drives on a
                // stack carrying those declarations — the plain
                // probe context names only the web host and
                // would whitelist-block the lane's own API
                // catalogue. A lane declaring neither keeps the
                // shared context it has always used.
                val laneDriveContext =
                    if (laneConfig.extraDomains.isEmpty() &&
                        laneConfig.credentials == null
                    ) {
                        context
                    } else {
                        probeContext(
                            configDriveStack(
                                host, laneConfig,
                                forceRender = forceRender
                            ).fetcher,
                            host
                        )
                    }
                val sample = if (KnownSites.looksLikeBookPage(entry, bookUrl)) {
                    bookUrl
                } else {
                    runCatching {
                        DeclarativeSource(laneConfig, laneDriveContext)
                            .firstList(1).books.firstOrNull()?.id
                    }.getOrNull()
                }
                // v1.3.0 (E4) light proof, shared by both of
                // its doors: no sample could be fetched at
                // all, or the full drive below FAILED (a 500,
                // a render timeout on a slow connection). A
                // maintainer-verified lane installs on the
                // strength of its verified rules; the draft
                // ranks below every proven one (rank -1 in
                // consider), so it saves only when no
                // candidate proved more, and the first real
                // read re-confirms.
                val considerLightProof: suspend (String) -> Unit = { sampleUrl ->
                    tried("fast lane")
                    stageLines += StageLine(
                        "fast lane", "book page",
                        "the full test-drive couldn't finish on " +
                            "this connection — these are Xreader's " +
                            "own verified rules for this site, so " +
                            "they were kept on the strength of the " +
                            "book list answering; the first read " +
                            "confirms them"
                    )
                    val pendingConfig = laneConfig.copy(
                        id = sourceIdFor(host, sampleUrl),
                        sampleBookUrl = sampleUrl
                    )
                    consider(
                        "fast lane",
                        pendingConfig,
                        sampleUrl,
                        ScoredDrive(
                            steps = 0,
                            result = AppResult.Ok(
                                TestDriveResult(
                                    bookTitle = LinkInference.siteName(bookDoc)
                                        ?: host,
                                    chapterCount = 0,
                                    firstChapterTitle = "",
                                    chapterTextPreview = "",
                                    chapterTextLength = 0,
                                    proofPending = true
                                )
                            ),
                            healedConfig = null
                        )
                    )
                }
                if (sample != null) {
                    val laneFull = laneConfig.copy(
                        id = sourceIdFor(host, sample),
                        sampleBookUrl = sample
                    )
                    // v1.0.8.1: a lane that declares a render
                    // wait selector (an app-shell lane) drives
                    // through its own stack carrying the hint,
                    // so the drive's book/chapter renders cannot
                    // settle before the content the lane reads
                    // exists. The sample fetch above stays on
                    // the plain context — a listing page has no
                    // chapter container to wait for.
                    val laneContext = laneConfig.renderWaitSelector
                        ?.let { selector ->
                            probeContext(
                                probeStack(
                                    host,
                                    forceRender = forceRender,
                                    waitForSelector = { selector }
                                ).fetcher,
                                host
                            )
                        } ?: laneDriveContext
                    tried("fast lane")
                    // v1.0.6.1 (P4): the fast lane is
                    // hand-verified — exempt from the prose gate.
                    val drive = testDriveScored(
                        laneFull, sample, laneContext, laneVerified = true
                    )
                    consider("fast lane", laneFull, sample, drive)
                    // v1.3.0 (E4): a maintainer-verified lane
                    // whose drive FAILED (the site answered
                    // 500, the render timed out) still installs
                    // proof-pending — the policy's whole point;
                    // before this, the light proof only ran
                    // when no sample could be fetched at all.
                    if (entry.maintainerVerified &&
                        drive.result is AppResult.Err
                    ) {
                        considerLightProof(sample)
                    }
                } else if (entry.maintainerVerified) {
                    val lightSample = if (
                        KnownSites.looksLikeBookPage(entry, bookUrl)
                    ) {
                        bookUrl
                    } else {
                        null
                    }
                    considerLightProof(lightSample ?: bookUrl)
                }
            }
        }
        // The add path stops at a passing lane drive; Repair
        // (tryAllProposers) keeps going and lets every candidate
        // compete on rank (A4).
        provenDraft()?.let {
            if (!tryAllProposers) return Outcome.Ready(it, outcomeLines())
        }

        // ── v1.5.1 (item 3): the gate-held escalation ──────
        // A held gate means the first fetch may never have
        // rendered at all (a challenge page is not a "shell",
        // so the fetch layer's own escalation never fired) —
        // the harvest would read an empty log and the gate
        // would win by default, which is the v1.5.0 failure
        // wearing a new coat. So: one forced render-and-
        // record pass FIRST (the render deposits the site's
        // own calls in the harvest log), then the harvest
        // proposer below runs on real evidence.
        if (gateLogin != null || gateShellMessage != null) {
            runCatching {
                probeStack(host, forceRender = true).fetcher.get(url)
            }
            stageLines += StageLine(
                "escalation", "render-and-record",
                "the front page classified as a gate, so the " +
                    "browser view rendered it and recorded the " +
                    "site's own calls before any verdict"
            )
            // v1.5.3 (finding #8, fix 2): ONE hop of depth.
            // A single rendered page deposits only its own
            // calls; for an app-driven site those can hold
            // the listing call but never the book/chapter
            // calls the harvest synthesis assembles from —
            // they live behind the first book. When this
            // session's harvest already names a book page,
            // render it too, so its calls join the same log
            // before the proposer below reads it. No listing
            // evidence in the harvest, no hop.
            val hoppedBook = runCatching {
                renderHarvestedBookHop(host, url)
            }.getOrNull()
            if (hoppedBook != null) {
                stageLines += StageLine(
                    "escalation", "render-hop",
                    "the rendered page's own calls named a " +
                        "book ($hoppedBook); the browser view " +
                        "rendered it too, so the book's own " +
                        "calls joined the harvest"
                )
            }
            // v1.5.3 (finding #8, fix 3): snapshot whatever
            // challenge evidence the renders just recorded —
            // the surfacing decision re-reads the log as
            // well (newest record wins there, and later
            // probe fetches must not be able to erase this).
            if (!gateChallengeEvidence) {
                gateChallengeEvidence =
                    sessionChallengeMarkers(host)
            }
        }

        // ── v1.5.0 (A2/A3): the API HARVEST proposer ────────
        // The browser view scouted this site while it
        // rendered: the calls its own scripts fired are in
        // the HarvestLog. When they synthesise into an
        // API-first recipe, drive THAT — the API road is
        // tried before page scraping, and page rules stay
        // the fallback below. When the direct API road
        // fails its drive but the traffic proved the API
        // exists, ONE more drive runs the same recipe
        // through the browser view (A3: the site's own JS
        // client answers — signed/token-gated APIs the
        // plain road can't satisfy), which the saved config
        // then carries as needsRendering.
        run {
            val harvested = HarvestLog.forSession(
                ExtensionHttpClient.linkProbeSessionKey(host)
            )
            val synthesis = if (harvested.isEmpty()) {
                null
            } else {
                runCatching {
                    ApiRecipeSynthesizer.synthesize(
                        harvested,
                        webBaseUrl = baseOf(bookUrl),
                        siteName = draftName(bookDoc, host),
                        bookUrlHint = bookUrl
                    )
                }.getOrNull()
            }
            if (synthesis != null) {
                tried("API harvest")
                val apiConfig = synthesis.config.copy(
                    id = sourceIdFor(host, bookUrl),
                    sampleBookUrl = bookUrl
                )
                val apiStack = probeStack(
                    host,
                    forceRender = forceRender,
                    extraDomains = synthesis.apiHosts,
                    credentialBindings = {
                        listOfNotNull(
                            apiConfig.credentials?.headerBinding
                        )
                    },
                    staticHeaders = {
                        apiConfig.credentials?.staticHeaders
                            ?: emptyList()
                    }
                )
                val apiContext = probeContext(apiStack.fetcher, host)
                val apiSource = DeclarativeSource(apiConfig, apiContext)
                val firstBook = runCatching {
                    apiSource.firstList(1).books.firstOrNull()
                }.getOrNull()
                if (firstBook != null) {
                    val directDrive = testDriveScored(
                        apiConfig, firstBook.id, apiContext,
                        seedTitle = firstBook.title
                    )
                    consider("API harvest", apiConfig, firstBook.id, directDrive)
                    var directWon = directDrive.result is AppResult.Ok &&
                        bestDraft?.config?.popular?.url ==
                            apiConfig.popular?.url
                    if (directDrive.result !is AppResult.Ok) {
                        // A3: the browser-client drive of the
                        // same recipe — a force-render stack, so
                        // every API call executes inside the
                        // browser view where the site's own JS
                        // client (its signing, its session)
                        // answers; the rendered JSON is
                        // unwrapped by the fetch layer as usual.
                        val clientConfig = apiConfig.copy(
                            needsRendering = true
                        )
                        val clientStack = probeStack(
                            host,
                            forceRender = true,
                            extraDomains = synthesis.apiHosts
                        )
                        val clientContext = probeContext(
                            clientStack.fetcher, host
                        )
                        val clientDrive = testDriveScored(
                            clientConfig, firstBook.id, clientContext,
                            seedTitle = firstBook.title
                        )
                        consider(
                            "API harvest (browser client)",
                            clientConfig, firstBook.id, clientDrive
                        )
                        directWon = false
                    }
                    // consider() marks any winning draft
                    // needsRendering when the probe rendered —
                    // true for the browser-client recipe by
                    // design, wrong for the direct API recipe
                    // (its fetches must stay on the plain API
                    // road). Correct this stage's own winner.
                    val winner = bestDraft
                    if (directWon && winner != null &&
                        winner.config.popular?.url == apiConfig.popular?.url
                    ) {
                        bestDraft = winner.copy(
                            config = winner.config.copy(needsRendering = false)
                        )
                    }
                    bestDraft?.let {
                        if (!tryAllProposers) {
                            return Outcome.Ready(it, outcomeLines())
                        }
                    }
                } else {
                    stageLines += StageLine(
                        "API harvest", "book list",
                        "the site's own calls pointed at an API, " +
                            "but its book list didn't answer"
                    )
                }
            }
        }

        // v1.5.1 (item 3): every automatic tier has now run.
        // Only here may a held gate surface — the login /
        // check outcome as the source's sanctioned-screen
        // state, or the shell refusal — each carrying the
        // stage lines that prove the escalation happened.
        if (bestDraft == null) {
            gateLogin?.let { held ->
                DiagnosticLog.record(
                    "add from link",
                    "gate outcome reached only after automatic escalation",
                    outcomeLines().joinToString("\n") { it.render() }
                )
                return held
            }
            gateShellMessage?.let { message ->
                // v1.5.3 (finding #8, fix 3): a held shell
                // whose probe session picked up challenge
                // evidence on a LATER page — the booted app's
                // own check widget loading its script, the
                // marker the owner's record carried on a page
                // the classifier never judged — is a SOLVABLE
                // check, not a dead shell: it surfaces as the
                // sanctioned site-check outcome, the same road
                // a classified check page takes. No markers
                // anywhere in the session, the shell refusal
                // stands exactly as before.
                if (gateChallengeEvidence ||
                    sessionChallengeMarkers(host)
                ) {
                    return Outcome.LoginRequired(
                        bookUrl, host, siteCheck = true
                    )
                }
                return Outcome.Failed(
                    message,
                    stageLines = outcomeLines()
                )
            }
        }

        // v1.5.2 repair: the first inference pass runs inside
        // this run block (its locals — inferred, book,
        // candidates — are the block's own); the walk-in
        // second pass below re-declares them at function
        // level. `analysis` itself is declared here, outside
        // the block, because the rescue between the passes
        // and the second pass both assign and read it.
        var analysis = LinkInference.analyseBookPage(bookDoc, bookUrl)
        run {
        tried("inference")

        // WS3 (class D-ii): the book page itself may carry no
        // chapter rows — its list lives one hop away on a
        // dedicated "all chapters" page the book page links to
        // (the path EXTENDS the book's own path by one segment).
        // Follow that one hop and analyse the chapters page as
        // the chapter-list page; details are then read from it
        // too, which is honest — it is the book's own index page.
        if (analysis == null) {
            val hop = followChaptersHop(bookDoc, bookUrl, fetcher)
            if (hop != null) {
                bookUrl = hop.first
                bookDoc = hop.second
                analysis = LinkInference.analyseBookPage(bookDoc, bookUrl)
            }
        }

        // WS3 (class D-i): a Madara page the inference cannot
        // read (its chapter rows carry no chapter-shaped text
        // or hrefs for the cluster rules) still has a FAMILY
        // shape — the repo-conversion family template encodes
        // it. Drive that candidate through the same mandatory
        // test-drive; a failed drive never blocks the ordinary
        // pipeline below. Madara's true POST chapter endpoint
        // doesn't fit declarative pagination, so a book whose
        // page renders NO rows still fails honestly at the
        // chapter-list step — the family candidate is a reader
        // for the rows the page DOES render, nothing more.
        if (analysis == null && LinkInference.isMadaraPage(bookDoc)) {
            val familyConfig = runCatching {
                FamilyTemplates.configFor(
                    family = "madara",
                    pluginId = "learner",
                    site = baseOf(bookUrl),
                    name = draftName(bookDoc, host),
                    lang = "en",
                    options = emptyMap()
                )
            }.getOrNull()?.copy(
                id = sourceIdFor(host, bookUrl),
                sampleBookUrl = bookUrl
            )
            if (familyConfig != null) {
                tried("templates")
                consider(
                    "templates", familyConfig, bookUrl,
                    testDriveScored(familyConfig, bookUrl, context)
                )
                provenDraft()?.let {
                    if (!tryAllProposers) return Outcome.Ready(it, outcomeLines())
                }
            }
        }

        // v1.2.4: a LISTING page can analyse as a book — its
        // book grid reads as a "chapter list" whose rows are
        // themselves book links (novelbuddy's /home: title
        // "Home", 23 "chapters" that are books). The analysis
        // is self-refuting when the rows are book candidates
        // and not chapters of this page (the v1.2.1
        // sibling-book principle, applied at classification
        // time) — and the pasted URL is not book-shaped
        // either. Clear the analysis and
        // let the walk-in below treat the page as the listing
        // it is; listingProven also passes the chapter gate
        // there, because a proven listing is neither a book
        // nor a chapter (its biggest text block can trip the
        // chapter analysis exactly as a home page's can).
        var listingProven = false
        val entryAnalysis = analysis
        if (entryAnalysis != null && !walkedIn &&
            !BookShape.isBookShapedHref(bookUrl)
        ) {
            val rows = runCatching {
                bookDoc.select(entryAnalysis.chapterListSelector)
            }.getOrDefault(emptyList())
            val hrefs = rows.mapNotNull { row ->
                val anchor = if (row.tagName() == "a") {
                    row
                } else {
                    row.select("a[href]").firstOrNull()
                } ?: return@mapNotNull null
                anchor.absUrl("href").ifBlank { null }
                    ?: anchor.attr("href").takeIf { it.isNotBlank() }
                        ?.let {
                            runCatching {
                                URI(bookUrl).resolve(it).toString()
                            }.getOrNull()
                        }
            }
            // A row counts against the book reading when it is
            // a book candidate AND not a chapter of this page:
            // wordy chapter tails pass as "book-shaped", so the
            // chapter relation (under the book's path, or a
            // chapter-named tail) is judged separately —
            // BookShape.isChapterRowOf. Self-links are not rows.
            val bookPath = BookShape.normalisedPath(bookUrl)
            val rowHrefs = hrefs.filter {
                BookShape.normalisedPath(it) != bookPath
            }
            if (rowHrefs.size >= 3 &&
                rowHrefs.count {
                    BookShape.isBookCandidateHref(it) &&
                        !BookShape.isChapterRowOf(bookUrl, it)
                } * 2 > rowHrefs.size
            ) {
                analysis = null
                listingProven = true
            }
        }

        // The pasted link may be a CHAPTER page: find its book page.
        if (analysis == null) {
            val chapterAnalysis = LinkInference.analyseChapterPage(bookDoc, bookUrl)
            // v1.0.6.2 (F4): the page may be the site's HOME or
            // a listing — neither a book page nor, whatever the
            // chapter analysis makes of its biggest text block,
            // a chapter. When the listing analysis reads book
            // links from it, walk into the first book and probe
            // THAT; the source is still recorded under the
            // pasted link's host. A site-root address earns the
            // walk-in even when a text block tripped the
            // chapter analysis — a home page is never a chapter.
            val listing = runCatching {
                LinkInference.analyseListingPage(bookDoc, bookUrl, null)
            }.getOrNull()
            val siteRoot = isSiteRoot(bookUrl)
            if (!walkedIn && (chapterAnalysis == null || siteRoot ||
                    listingProven)
            ) {
                // v1.2.4: the descent no longer requires the
                // pasted page itself to yield a listing. A
                // marketing landing page carries NO book anchors
                // at all (novelbuddy's root: 17 text links, zero
                // books), so the old gate (listing != null) made
                // the walk-in — and the catalogue hop behind it —
                // unreachable for exactly the pages that need
                // them most, and the probe refused a root paste
                // it could have served by walking one hop.
                if (listing != null) {
                    val walked = walkInFromListing(
                        listing, bookDoc, host, aiAvailable,
                        tryAllProposers, semanticVerifier,
                        forceRender = forceRender
                    )
                    if (walked != null) return walked
                }
                // v1.0.6.3 (P6) + v1.2.4: the catalogue hop — a
                // home page may link to a catalogue page instead
                // of to books directly. EVERY catalogue-smelling
                // link gets its chance in page order, then the
                // conventional listing paths: a first signpost
                // that 404s or lists nothing no longer ends the
                // descent (novelbuddy's landing points at a dead
                // /browse — the site's 404 template — before the
                // real /home). Same fetcher, same same-host rule
                // (pickCatalogueLinks filters; the paths are the
                // site's own), never a second hop (the inner
                // walk-in probes with walkedIn = true, so this
                // block cannot re-enter itself), and the whole
                // descent is fetch-capped. v1.2.4: the descent
                // runs for any page the walk-in gate admitted
                // that produced no listing of its own — a root,
                // a proven listing, or a listingless page like a
                // locale home (/en) whose catalogue lives one
                // signpost away.
                if (siteRoot || listingProven || listing == null) {
                    val hopCandidates = LinkedHashSet<String>()
                    hopCandidates += pickCatalogueLinks(bookDoc, host)
                    for (path in LISTING_PATHS) {
                        hopCandidates += baseOf(bookUrl) + path
                    }
                    var hops = 0
                    for (candidate in hopCandidates) {
                        if (hops >= MAX_CATALOGUE_HOPS) break
                        if (candidate == bookUrl) continue
                        hops++
                        val catFetch = fetcher.get(candidate)
                        if (catFetch !is AppResult.Ok ||
                            catFetch.value.status !in 200..299
                        ) {
                            continue
                        }
                        val catUrl = catFetch.value.finalUrl
                            .ifBlank { candidate }
                        if (catUrl == bookUrl) continue
                        val catDoc = Jsoup.parse(catFetch.value.body, catUrl)
                        val catListing = runCatching {
                            LinkInference.analyseListingPage(
                                catDoc, catUrl, null
                            )
                        }.getOrNull() ?: continue
                        val walkedCatalogue = walkInFromListing(
                            catListing, catDoc, host, aiAvailable,
                            tryAllProposers, semanticVerifier,
                            forceRender = forceRender
                        )
                        if (walkedCatalogue != null) {
                            return walkedCatalogue
                        }
                    }
                }
            }
            if (chapterAnalysis != null) {
                var rescuedBookPage = false
                val bookLink = LinkInference.findBookPageLink(bookDoc, bookUrl)
                if (bookLink != null && bookLink != bookUrl) {
                    val bookFetch = fetcher.get(bookLink)
                    if (bookFetch is AppResult.Ok && bookFetch.value.status in 200..299) {
                        bookUrl = bookFetch.value.finalUrl.ifBlank { bookLink }
                        bookDoc = Jsoup.parse(bookFetch.value.body, bookUrl)
                        rescuedBookPage = true
                        analysis = LinkInference.analyseBookPage(bookDoc, bookUrl)
                    }
                }
                if (analysis == null && rescuedBookPage) {
                    // The book page was found but the primary
                    // inference can't read it — the heuristic
                    // proposer (D15) reads it the second way.
                    tried("heuristics")
                    analysis = HeuristicProposer.analyseBookPage(bookDoc, bookUrl)
                }
                if (analysis == null) {
            return failOrDraft(
                        // v1.0.6.2 (F4): a home/listing page is
                        // refused for what it IS — the chapter
                        // copy below is for chapter links only.
                        // WS3 (class H): the chapter copy is ALSO
                        // only for chapter-shaped links — a book
                        // page whose synopsis tripped the chapter
                        // analysis (its list unreadable or loaded
                        // later) is not a chapter, and saying so
                        // sent the reader hunting for a page they
                        // were already on. Such a page gets the
                        // honest no-chapter-list wording instead.
                        when {
                            // WS3 (class H, refined): the home
                            // copy is for roots and for listing
                            // pages — a BOOK-shaped URL whose page
                            // happens to contain a listing cluster
                            // (a book page's popular rail) is not
                            // the site's home page.
                            siteRoot || (listing != null &&
                                !BookShape.isBookShapedHref(bookUrl)) ->
                                HOME_PAGE_COPY
                            BookShape.isChapterShapedHref(bookUrl) ->
                                "That link opened a chapter, but Xreader couldn't find the book's own page " +
                                    "from it. Paste the book's main page (the one with the whole chapter list) instead."
                            else -> NO_CHAPTER_LIST_COPY
                        }
                    )
                }
            } else {
                // v1.0.4 (D15): before giving up, the heuristic
                // proposer reads the same page a second way —
                // text density and link clustering, no AI, no key.
                // Its candidate faces the very same mandatory
                // test-drive below as every other proposer.
                tried("heuristics")
                analysis = HeuristicProposer.analyseBookPage(bookDoc, bookUrl)
                if (analysis == null) {
                    return failOrDraft(
                        // v1.0.6.2 (F4): a home/listing page that
                        // yielded no readable book is refused for
                        // what it is; every other unreadable page
                        // keeps the copy it has always had.
                        // WS3 (class H, refined): the same gate
                        // as the rescue branch — a listing found
                        // on a BOOK-shaped URL doesn't make that
                        // URL the home page.
                        if (siteRoot || (listing != null &&
                                !BookShape.isBookShapedHref(bookUrl))
                        ) {
                            HOME_PAGE_COPY
                        } else if (aiAvailable) {
                            "Xreader couldn't spot a chapter list or readable chapter text on that page. " +
                                "It may use a layout the automatic detector can't read — try the AI " +
                                "detector below; it reads pages the way a person would."
                        } else {
                            "Xreader couldn't spot a chapter list or readable chapter text on that page. " +
                                "It may use a layout the automatic detector can't read. Two things can " +
                                "help: paste the book's own page (the one with the whole chapter list), " +
                                "or add an AI key in More → Providers & keys and use the AI detector."
                        }
                    )
                }
            }
        }
        // v1.0.4 (D15): when the primary inference found no
        // description, the heuristic density score may still spot
        // the synopsis block (an unnamed plain div its class-name
        // search walks past).
        val inferred = analysis!!
        val book = if (inferred.descriptionSpec == null) {
            HeuristicProposer.synopsisSpec(bookDoc)?.let { spec ->
                inferred.copy(descriptionSpec = spec)
            } ?: inferred
        } else {
            inferred
        }
        // v1.0.5 (A4): Repair drives EVERY proposer's candidate —
        // the heuristic reading joins as a second candidate when
        // it genuinely reads the page differently.
        val heuristicAlt = if (tryAllProposers) {
            HeuristicProposer.analyseBookPage(bookDoc, bookUrl)
                ?.takeIf { it.chapterListSelector != book.chapterListSelector }
        } else {
            null
        }

        // Fetch the first chapter and check its text is readable.
        // v1.5.2 fix (FIX-1b, §2 five-leg rule): a failed SAMPLE
        // no longer kills the probe here. The recipe (book +
        // chapter-list rules) IS derived at this point; whether
        // the chapter-text leg proves is the mandatory
        // test-drive's verdict, not this pre-check's — the
        // drive reads through the source's own fetch stack,
        // which may succeed where this sample failed, and when
        // it cannot, the candidate lands in the honest
        // NotProven state ("added, reading not proven") instead
        // of a bare failure. The sample failure is recorded as
        // a stage line, and the candidate carries the generic
        // body content spec as its unproven text rule.
        val chapterFetch = fetcher.get(book.firstChapterUrl)
        val chapterResponse = when (chapterFetch) {
            is AppResult.Err -> null
            is AppResult.Ok -> chapterFetch.value
        }
        val sampledAnalysis = when {
            chapterResponse == null -> {
                stageLines += StageLine(
                    "chapter text", "sample failed",
                    "couldn't open a chapter: " +
                        ((chapterFetch as? AppResult.Err)?.error?.detail ?: "")
                )
                null
            }
            chapterResponse.status !in 200..299 -> {
                stageLines += StageLine(
                    "chapter text", "sample failed",
                    "the chapter page answered HTTP ${chapterResponse.status}"
                )
                null
            }
            else -> LinkInference.analyseChapterPage(
                Jsoup.parse(chapterResponse.body, chapterResponse.finalUrl),
                chapterResponse.finalUrl
            ).also {
                if (it == null) {
                    stageLines += StageLine(
                        "chapter text", "sample failed",
                        "the chapter pages don't show readable text " +
                            "the inference can use"
                    )
                }
            }
        }
        val chapterAnalysis = sampledAnalysis
            ?: LinkInference.ChapterPageAnalysis(
                contentSelector = "body",
                textLength = 0,
                preview = "",
                nextPageSelector = null,
                titleSpec = null
            )

        // Optional catalogue pieces (best effort, never blocking).
        // v1.0.5 (A5): a search candidate is only ACCEPTED when it
        // provably FILTERS — a real word must return results and a
        // nonsense control word must return fewer (SearchFilterProof).
        // Order: the site's OWN search form first (A5a — the form
        // is a fact about the site; templates are guesses), then
        // the Madara template when the page carries Madara
        // markers, then the documented conventions. A candidate
        // that lists books but doesn't filter is remembered only
        // as a last-resort fallback — the test-drive's own
        // filtering proof has the final word either way.
        val baseUrlEarly = baseOf(bookUrl)
        val searchWord = distinctiveWord(book.title ?: "")
        suspend fun analyseResults(
            fetch: suspend () -> Pair<String, String>?
        ): LinkInference.ListingAnalysis? {
            val (body, finalUrl) = fetch() ?: return null
            val doc = Jsoup.parse(body, finalUrl)
            // v1.2.3: a results page whose rows live only in
            // its embedded JSON (novelbuddy's search) analyses
            // through the payload when the DOM has nothing.
            return LinkInference.analyseSearchResultsPage(doc, finalUrl, bookUrl)
                ?: LinkInference.analyseListingJson(doc, finalUrl, minItems = 1)
        }
        fun specIds(spec: ListSpec, query: String): Set<String> {
            val checker = DeclarativeSource(
                DeclarativeConfig(
                    id = "search-check",
                    name = "search check",
                    baseUrl = baseUrlEarly,
                    search = spec,
                    details = DetailsSpec(
                        chapters = ChapterListSpec(
                            list = "a", name = "@text", link = "@href"
                        )
                    ),
                    chapter = ChapterSpec(content = "body")
                ),
                context
            )
            return runCatching {
                checker.search(query, 1).books.map { it.id }.toSet()
            }.getOrDefault(emptySet())
        }
        fun filters(spec: ListSpec): Boolean {
            val real = specIds(spec, searchWord)
            if (real.isEmpty()) return false
            val control = specIds(spec, SearchFilterProof.NONSENSE_TERM)
            return SearchFilterProof.judge(real, control, null).verified
        }
        var searchSpec: ListSpec? = null
        var unprovenSpec: ListSpec? = null
        fun accept(spec: ListSpec?) {
            if (spec == null || searchSpec != null) return
            if (filters(spec)) {
                searchSpec = spec
            } else if (unprovenSpec == null) {
                unprovenSpec = spec
            }
        }
        if (LinkInference.isMadaraPage(bookDoc)) {
            tried("templates")
            accept(
                runCatching {
                    LinkInference.madaraSearchSpec(baseUrlEarly)
                }.getOrNull()
            )
        }
        if (searchSpec == null) {
            val forms = runCatching {
                LinkInference.findSearchForms(bookDoc, bookUrl)
            }.getOrDefault(emptyList())
            for (form in forms) {
                if (searchSpec != null) break
                val spec = runCatching {
                    if (form.method == "POST") {
                        val fetched = fetcher.post(
                            form.actionUrl,
                            "${form.inputName}=${SearchCandidates.encodeQuery(searchWord)}",
                            contentType = "application/x-www-form-urlencoded"
                        )
                        if (fetched is AppResult.Ok && fetched.value.status in 200..299) {
                            val doc = Jsoup.parse(fetched.value.body, fetched.value.finalUrl)
                            (LinkInference.analyseSearchResultsPage(
                                doc, fetched.value.finalUrl, bookUrl
                            ) ?: LinkInference.analyseListingJson(
                                doc, fetched.value.finalUrl, minItems = 1
                            ))?.let { listing ->
                                ListSpec(
                                    url = form.actionUrl,
                                    results = listing.resultsSelector,
                                    title = listing.titleSpec,
                                    link = listing.linkSpec,
                                    cover = listing.coverSpec,
                                    method = "POST",
                                    body = "${form.inputName}={query}",
                                    jsonPath = listing.jsonPath
                                )
                            }
                        } else {
                            null
                        }
                    } else {
                        val template = form.toTemplate()
                        val verifyUrl = template.replace(
                            "{query}", SearchCandidates.encodeQuery(searchWord)
                        ).replace("{page}", "1")
                        val listing = analyseResults {
                            val fetched = fetcher.get(verifyUrl)
                            if (fetched is AppResult.Ok && fetched.value.status in 200..299) {
                                fetched.value.body to fetched.value.finalUrl
                            } else {
                                null
                            }
                        }
                        listing?.let {
                            ListSpec(
                                url = template,
                                results = it.resultsSelector,
                                title = it.titleSpec,
                                link = it.linkSpec,
                                cover = it.coverSpec,
                                jsonPath = it.jsonPath
                            )
                        }
                    }
                }.getOrNull()
                accept(spec)
            }
            if (searchSpec == null) {
                // Conventions: try each documented shape on its own
                // results page; the first that lists books AND
                // provably filters wins.
                for (candidateUrl in SearchCandidates.conventionUrls(baseUrlEarly, searchWord)) {
                    if (searchSpec != null) break
                    tried("templates")
                    val spec = runCatching {
                        val listing = analyseResults {
                            val fetched = fetcher.get(candidateUrl)
                            if (fetched is AppResult.Ok && fetched.value.status in 200..299) {
                                fetched.value.body to fetched.value.finalUrl
                            } else {
                                null
                            }
                        }
                        listing?.let {
                            ListSpec(
                                url = candidateUrl.replace(
                                    SearchCandidates.encodeQuery(searchWord), "{query}"
                                ),
                                results = it.resultsSelector,
                                title = it.titleSpec,
                                link = it.linkSpec,
                                cover = it.coverSpec,
                                jsonPath = it.jsonPath
                            )
                        }
                    }.getOrNull()
                    accept(spec)
                }
            }
            if (searchSpec == null && unprovenSpec == null && forms.isNotEmpty()) {
                // Best effort: keep the site's own form as the
                // spec — the test-drive verdict decides the honest
                // flag (and now says WHY search failed its proof).
                val form = forms.first()
                unprovenSpec = if (form.method == "POST") {
                    ListSpec(
                        url = form.actionUrl,
                        results = "a",
                        title = "@text",
                        link = "@href",
                        method = "POST",
                        body = "${form.inputName}={query}"
                    )
                } else {
                    ListSpec(
                        url = form.toTemplate(),
                        results = "a",
                        title = "@text",
                        link = "@href"
                    )
                }
            }
        }
        if (searchSpec == null) searchSpec = unprovenSpec
        val baseUrl = baseOf(bookUrl)
        // ── v1.2.3: the catalogue hunt ──────────────────────
        // A source is its catalogue: without a listing spec the
        // saved source opens empty (v1.2.2's catalogue-less
        // saves — botitranslation, novelbuddy). The old hunt
        // read ONLY the home page; modern sites keep their
        // books elsewhere (novelbuddy's home is a landing page
        // with no books at all — its catalogue is /latest, and
        // its rows ride in the page's embedded JSON). So the
        // hunt walks candidate listing pages — the page the
        // probe came in on, the home page, the conventional
        // listing paths, and the book's own collection root —
        // analyses each as DOM first, then as embedded JSON,
        // and VERIFIES every derived spec by reading its rows
        // off the very document it came from. A spec that
        // doesn't read books on its own page is not a
        // catalogue, whatever the analysis thought it saw.
        var popularSpec: ListSpec? = null
        var latestSpec: ListSpec? = null
        // 1.9.2 learner row-compare: the verified row ids
        // behind each spec, so an identical home/latest
        // list is saved ONCE, never as two tabs.
        var popularRowIds: List<String> = emptyList()
        var latestRowIds: List<String> = emptyList()
        var lastVerifiedRowIds: List<String> = emptyList()
        run {
            fun flavourOf(url: String): Boolean {
                val path = runCatching { java.net.URI(url).path }
                    .getOrNull()?.lowercase() ?: return false
                return path.contains("latest") || path.contains("recent") ||
                    path.contains("new-releases") || path.contains("updates")
            }
            fun specFrom(
                listing: LinkInference.ListingAnalysis,
                url: String
            ) = ListSpec(
                url = url,
                results = listing.resultsSelector,
                title = listing.titleSpec,
                link = listing.linkSpec,
                cover = listing.coverSpec,
                jsonPath = listing.jsonPath
            )
            fun verified(
                doc: Document,
                spec: ListSpec,
                url: String
            ): Boolean {
                val checker = DeclarativeSource(
                    DeclarativeConfig(
                        id = "catalogue-check",
                        name = "catalogue check",
                        baseUrl = baseUrl,
                        popular = spec,
                        details = DetailsSpec(
                            chapters = ChapterListSpec(
                                list = "a", name = "@text", link = "@href"
                            )
                        ),
                        chapter = ChapterSpec(content = "body")
                    ),
                    context
                )
                val rows = runCatching {
                    checker.readListingRows(doc, spec, url).books
                }.getOrDefault(emptyList())
                lastVerifiedRowIds = rows.map { it.id }
                return rows.size >= 2 &&
                    rows.count { row ->
                        CookieParsing.hostOf(row.id) != null &&
                            LinkInference.isSameSiteHost(baseUrl, row.id)
                    } * 2 >= rows.size
            }
            suspend fun hunt(url: String) {
                if (popularSpec != null && latestSpec != null) return
                val fetched = fetcher.get(url)
                if (fetched !is AppResult.Ok ||
                    fetched.value.status !in 200..299
                ) {
                    return
                }
                val finalUrl = fetched.value.finalUrl.ifBlank { url }
                if ((popularSpec?.url == finalUrl) ||
                    (latestSpec?.url == finalUrl)
                ) {
                    return
                }
                val doc = Jsoup.parse(fetched.value.body, finalUrl)
                val listing = runCatching {
                    LinkInference.analyseListingPage(doc, finalUrl, bookUrl)
                }.getOrNull() ?: runCatching {
                    LinkInference.analyseListingJson(doc, finalUrl, minItems = 3)
                }.getOrNull() ?: return
                val spec = specFrom(listing, finalUrl)
                if (!verified(doc, spec, finalUrl)) return
                // Identical rows = same list: keep one.
                val sameAsPopular = popularSpec != null &&
                    lastVerifiedRowIds.isNotEmpty() &&
                    lastVerifiedRowIds == popularRowIds
                val sameAsLatest = latestSpec != null &&
                    lastVerifiedRowIds.isNotEmpty() &&
                    lastVerifiedRowIds == latestRowIds
                if (flavourOf(finalUrl)) {
                    if (latestSpec == null && !sameAsPopular) {
                        latestSpec = spec
                        latestRowIds = lastVerifiedRowIds
                    }
                } else if (popularSpec == null && !sameAsLatest) {
                    popularSpec = spec
                    popularRowIds = lastVerifiedRowIds
                }
            }
            // The home page first (the historical source of
            // popular), then the conventional listing paths,
            // then the book's collection root (an app mount
            // like /mobile/), and the page the probe entered
            // on as the last resort.
            hunt(baseUrl)
            for (path in LISTING_PATHS) {
                if (popularSpec != null && latestSpec != null) break
                hunt(baseUrl + path)
            }
            val bookPath = runCatching { java.net.URI(bookUrl).path }
                .getOrNull().orEmpty()
            val firstSegment = bookPath.trimStart('/')
                .substringBefore('/')
            if (firstSegment.isNotEmpty()) {
                hunt("$baseUrl/$firstSegment/")
            }
            if (url != bookUrl) hunt(url)
        }

        val reviewsSpec = runCatching {
            LinkInference.detectReviews(bookDoc)
        }.getOrNull()
        val candidates = listOfNotNull(book, heuristicAlt)
        for (candidate in candidates) {
            if (candidate === heuristicAlt) tried("heuristics")
            var config = DeclarativeConfig(
                id = sourceIdFor(host, bookUrl),
                name = draftName(bookDoc, host),
                lang = "en",
                baseUrl = baseUrl,
                search = searchSpec,
                sampleBookUrl = bookUrl,
                popular = popularSpec,
                latest = latestSpec,
                details = DetailsSpec(
                    // v1.0.5 (A7): a slug-derived title has no
                    // honest spec — store none, so the engine
                    // keeps the listing's title for the book.
                    title = if (candidate.titleFromSlug) {
                        null
                    } else {
                        candidate.titleSpec
                    },
                    author = candidate.authorSpec,
                    description = candidate.descriptionSpec,
                    // v1.0.5 (A6): the spec that actually
                    // reproduces the found cover — never a
                    // hardcoded og:image guess.
                    cover = candidate.coverSpec,
                    chapters = ChapterListSpec(
                        list = candidate.chapterListSelector,
                        name = candidate.chapterNameSpec,
                        link = candidate.chapterLinkSpec,
                        reverse = candidate.newestFirst,
                        // WS3 (class D): a windowed strict-
                        // pattern list carries its completion
                        // into the saved rules, so the engine
                        // builds the full list, not the window.
                        urlPattern = candidate.chapterUrlPattern,
                        totalCount = candidate.chapterTotalCount,
                        // v1.2.3: the payload's chapter array
                        // rides in too — the engine merges its
                        // rows with the rendered ones.
                        jsonPath = candidate.chapterJsonPath,
                        jsonNameField = candidate.chapterJsonNameField
                            ?: "name",
                        jsonLinkField = candidate.chapterJsonLinkField
                            ?: "url"
                    )
                ),
                chapter = ChapterSpec(
                    content = chapterAnalysis.contentSelector,
                    title = chapterAnalysis.titleSpec,
                    nextPage = chapterAnalysis.nextPageSelector
                ),
                reviews = reviewsSpec
            )
            if (entry != null) {
                config = KnownSites.applyOverrides(entry, config)
            }
            consider(
                if (candidate === heuristicAlt) "heuristics" else "inference",
                config, bookUrl, testDriveScored(config, bookUrl, context)
            )
            bestDraft?.let { draft ->
                // The add path stops at the first passing
                // candidate (today's behaviour); Repair
                // (tryAllProposers) drives them all and keeps
                // the best.
                if (!tryAllProposers) return Outcome.Ready(draft, outcomeLines())
            }
        }

        // ── The mandatory test-drive has spoken ─────────────────
        bestDraft?.let { return Outcome.Ready(it, outcomeLines()) }
        // v1.5.2 fix (FIX-1b, §2): a derived recipe whose legs did
        // not all prove ends in the honest NotProven state — the
        // user may save it as "added, reading not proven". Only a
        // probe that derived NOTHING ends in plain failure.
        bestPartial?.let { (steps, partialConfig) ->
            if (catalogueFailure == null) {
                return Outcome.NotProven(
                    config = partialConfig,
                    host = host,
                    bookUrl = bookUrl,
                    missingLegs = when {
                        steps >= 2 -> listOf("chapter text", "search")
                        else -> listOf("chapter list", "chapter text", "search")
                    },
                    stageLines = outcomeLines(),
                    // v1.5.2 (round-5 Branch 1): same
                    // escalation signal as the main terminal
                    // below — this segment's NotProven carries
                    // it too, so no probe road ends
                    // escalation-blind.
                    renderWorthTrying = !forceRender &&
                        escalating != null &&
                        escalating.renderAvailable()
                )
            }
        }
        }
        // The F4/H copy below gates on the same two facts
        // the walk-in segment computes for its copy of
        // this rescue: whether the pasted page is the
        // site root, and whether it carries a book
        // listing of its own.
        val listing = runCatching {
            LinkInference.analyseListingPage(bookDoc, bookUrl, null)
        }.getOrNull()
        val siteRoot = isSiteRoot(bookUrl)
        if (analysis == null) {
            return failOrDraft(
                        // v1.0.6.2 (F4): a home/listing page is
                        // refused for what it IS — the chapter
                        // copy below is for chapter links only.
                        // WS3 (class H): the chapter copy is ALSO
                        // only for chapter-shaped links — a book
                        // page whose synopsis tripped the chapter
                        // analysis (its list unreadable or loaded
                        // later) is not a chapter, and saying so
                        // sent the reader hunting for a page they
                        // were already on. Such a page gets the
                        // honest no-chapter-list wording instead.
                        when {
                            // WS3 (class H, refined): the home
                            // copy is for roots and for listing
                            // pages — a BOOK-shaped URL whose page
                            // happens to contain a listing cluster
                            // (a book page's popular rail) is not
                            // the site's home page.
                            siteRoot || (listing != null &&
                                !BookShape.isBookShapedHref(bookUrl)) ->
                                HOME_PAGE_COPY
                            BookShape.isChapterShapedHref(bookUrl) ->
                                "That link opened a chapter, but Xreader couldn't find the book's own page " +
                                    "from it. Paste the book's main page (the one with the whole chapter list) instead."
                            else -> NO_CHAPTER_LIST_COPY
                        }
                    )
            } else {
                // v1.0.4 (D15): before giving up, the heuristic
                // proposer reads the same page a second way —
                // text density and link clustering, no AI, no key.
                // Its candidate faces the very same mandatory
                // test-drive below as every other proposer.
                tried("heuristics")
                analysis = HeuristicProposer.analyseBookPage(bookDoc, bookUrl)
                if (analysis == null) {
                    return failOrDraft(
                        // v1.0.6.2 (F4): a home/listing page that
                        // yielded no readable book is refused for
                        // what it is; every other unreadable page
                        // keeps the copy it has always had.
                        // WS3 (class H, refined): the same gate
                        // as the rescue branch — a listing found
                        // on a BOOK-shaped URL doesn't make that
                        // URL the home page.
                        if (siteRoot || (listing != null &&
                                !BookShape.isBookShapedHref(bookUrl))
                        ) {
                            HOME_PAGE_COPY
                        } else if (aiAvailable) {
                            "Xreader couldn't spot a chapter list or readable chapter text on that page. " +
                                "It may use a layout the automatic detector can't read — try the AI " +
                                "detector below; it reads pages the way a person would."
                        } else {
                            "Xreader couldn't spot a chapter list or readable chapter text on that page. " +
                                "It may use a layout the automatic detector can't read. Two things can " +
                                "help: paste the book's own page (the one with the whole chapter list), " +
                                "or add an AI key in More → Providers & keys and use the AI detector."
                        }
                    )
                }
            }
        // v1.0.4 (D15): when the primary inference found no
        // description, the heuristic density score may still spot
        // the synopsis block (an unnamed plain div its class-name
        // search walks past).
        val inferred = analysis!!
        val book = if (inferred.descriptionSpec == null) {
            HeuristicProposer.synopsisSpec(bookDoc)?.let { spec ->
                inferred.copy(descriptionSpec = spec)
            } ?: inferred
        } else {
            inferred
        }
        // v1.0.5 (A4): Repair drives EVERY proposer's candidate —
        // the heuristic reading joins as a second candidate when
        // it genuinely reads the page differently.
        val heuristicAlt = if (tryAllProposers) {
            HeuristicProposer.analyseBookPage(bookDoc, bookUrl)
                ?.takeIf { it.chapterListSelector != book.chapterListSelector }
        } else {
            null
        }

        // Fetch the first chapter and check its text is readable.
        // v1.5.2 fix (FIX-1b, §2 five-leg rule): a failed SAMPLE
        // no longer kills the probe here. The recipe (book +
        // chapter-list rules) IS derived at this point; whether
        // the chapter-text leg proves is the mandatory
        // test-drive's verdict, not this pre-check's — the
        // drive reads through the source's own fetch stack,
        // which may succeed where this sample failed, and when
        // it cannot, the candidate lands in the honest
        // NotProven state ("added, reading not proven") instead
        // of a bare failure. The sample failure is recorded as
        // a stage line, and the candidate carries the generic
        // body content spec as its unproven text rule.
        val chapterFetch = fetcher.get(book.firstChapterUrl)
        val chapterResponse = when (chapterFetch) {
            is AppResult.Err -> null
            is AppResult.Ok -> chapterFetch.value
        }
        val sampledAnalysis = when {
            chapterResponse == null -> {
                stageLines += StageLine(
                    "chapter text", "sample failed",
                    "couldn't open a chapter: " +
                        ((chapterFetch as? AppResult.Err)?.error?.detail ?: "")
                )
                null
            }
            chapterResponse.status !in 200..299 -> {
                stageLines += StageLine(
                    "chapter text", "sample failed",
                    "the chapter page answered HTTP ${chapterResponse.status}"
                )
                null
            }
            else -> LinkInference.analyseChapterPage(
                Jsoup.parse(chapterResponse.body, chapterResponse.finalUrl),
                chapterResponse.finalUrl
            ).also {
                if (it == null) {
                    stageLines += StageLine(
                        "chapter text", "sample failed",
                        "the chapter pages don't show readable text " +
                            "the inference can use"
                    )
                }
            }
        }
        val chapterAnalysis = sampledAnalysis
            ?: LinkInference.ChapterPageAnalysis(
                contentSelector = "body",
                textLength = 0,
                preview = "",
                nextPageSelector = null,
                titleSpec = null
            )

        // Optional catalogue pieces (best effort, never blocking).
        // v1.0.5 (A5): a search candidate is only ACCEPTED when it
        // provably FILTERS — a real word must return results and a
        // nonsense control word must return fewer (SearchFilterProof).
        // Order: the site's OWN search form first (A5a — the form
        // is a fact about the site; templates are guesses), then
        // the Madara template when the page carries Madara
        // markers, then the documented conventions. A candidate
        // that lists books but doesn't filter is remembered only
        // as a last-resort fallback — the test-drive's own
        // filtering proof has the final word either way.
        val baseUrlEarly = baseOf(bookUrl)
        val searchWord = distinctiveWord(book.title ?: "")
        suspend fun analyseResults(
            fetch: suspend () -> Pair<String, String>?
        ): LinkInference.ListingAnalysis? {
            val (body, finalUrl) = fetch() ?: return null
            val doc = Jsoup.parse(body, finalUrl)
            // v1.2.3: a results page whose rows live only in
            // its embedded JSON (novelbuddy's search) analyses
            // through the payload when the DOM has nothing.
            return LinkInference.analyseSearchResultsPage(doc, finalUrl, bookUrl)
                ?: LinkInference.analyseListingJson(doc, finalUrl, minItems = 1)
        }
        fun specIds(spec: ListSpec, query: String): Set<String> {
            val checker = DeclarativeSource(
                DeclarativeConfig(
                    id = "search-check",
                    name = "search check",
                    baseUrl = baseUrlEarly,
                    search = spec,
                    details = DetailsSpec(
                        chapters = ChapterListSpec(
                            list = "a", name = "@text", link = "@href"
                        )
                    ),
                    chapter = ChapterSpec(content = "body")
                ),
                context
            )
            return runCatching {
                checker.search(query, 1).books.map { it.id }.toSet()
            }.getOrDefault(emptySet())
        }
        fun filters(spec: ListSpec): Boolean {
            val real = specIds(spec, searchWord)
            if (real.isEmpty()) return false
            val control = specIds(spec, SearchFilterProof.NONSENSE_TERM)
            return SearchFilterProof.judge(real, control, null).verified
        }
        var searchSpec: ListSpec? = null
        var unprovenSpec: ListSpec? = null
        fun accept(spec: ListSpec?) {
            if (spec == null || searchSpec != null) return
            if (filters(spec)) {
                searchSpec = spec
            } else if (unprovenSpec == null) {
                unprovenSpec = spec
            }
        }
        if (LinkInference.isMadaraPage(bookDoc)) {
            tried("templates")
            accept(
                runCatching {
                    LinkInference.madaraSearchSpec(baseUrlEarly)
                }.getOrNull()
            )
        }
        if (searchSpec == null) {
            val forms = runCatching {
                LinkInference.findSearchForms(bookDoc, bookUrl)
            }.getOrDefault(emptyList())
            for (form in forms) {
                if (searchSpec != null) break
                val spec = runCatching {
                    if (form.method == "POST") {
                        val fetched = fetcher.post(
                            form.actionUrl,
                            "${form.inputName}=${SearchCandidates.encodeQuery(searchWord)}",
                            contentType = "application/x-www-form-urlencoded"
                        )
                        if (fetched is AppResult.Ok && fetched.value.status in 200..299) {
                            val doc = Jsoup.parse(fetched.value.body, fetched.value.finalUrl)
                            (LinkInference.analyseSearchResultsPage(
                                doc, fetched.value.finalUrl, bookUrl
                            ) ?: LinkInference.analyseListingJson(
                                doc, fetched.value.finalUrl, minItems = 1
                            ))?.let { listing ->
                                ListSpec(
                                    url = form.actionUrl,
                                    results = listing.resultsSelector,
                                    title = listing.titleSpec,
                                    link = listing.linkSpec,
                                    cover = listing.coverSpec,
                                    method = "POST",
                                    body = "${form.inputName}={query}",
                                    jsonPath = listing.jsonPath
                                )
                            }
                        } else {
                            null
                        }
                    } else {
                        val template = form.toTemplate()
                        val verifyUrl = template.replace(
                            "{query}", SearchCandidates.encodeQuery(searchWord)
                        ).replace("{page}", "1")
                        val listing = analyseResults {
                            val fetched = fetcher.get(verifyUrl)
                            if (fetched is AppResult.Ok && fetched.value.status in 200..299) {
                                fetched.value.body to fetched.value.finalUrl
                            } else {
                                null
                            }
                        }
                        listing?.let {
                            ListSpec(
                                url = template,
                                results = it.resultsSelector,
                                title = it.titleSpec,
                                link = it.linkSpec,
                                cover = it.coverSpec,
                                jsonPath = it.jsonPath
                            )
                        }
                    }
                }.getOrNull()
                accept(spec)
            }
            if (searchSpec == null) {
                // Conventions: try each documented shape on its own
                // results page; the first that lists books AND
                // provably filters wins.
                for (candidateUrl in SearchCandidates.conventionUrls(baseUrlEarly, searchWord)) {
                    if (searchSpec != null) break
                    tried("templates")
                    val spec = runCatching {
                        val listing = analyseResults {
                            val fetched = fetcher.get(candidateUrl)
                            if (fetched is AppResult.Ok && fetched.value.status in 200..299) {
                                fetched.value.body to fetched.value.finalUrl
                            } else {
                                null
                            }
                        }
                        listing?.let {
                            ListSpec(
                                url = candidateUrl.replace(
                                    SearchCandidates.encodeQuery(searchWord), "{query}"
                                ),
                                results = it.resultsSelector,
                                title = it.titleSpec,
                                link = it.linkSpec,
                                cover = it.coverSpec,
                                jsonPath = it.jsonPath
                            )
                        }
                    }.getOrNull()
                    accept(spec)
                }
            }
            if (searchSpec == null && unprovenSpec == null && forms.isNotEmpty()) {
                // Best effort: keep the site's own form as the
                // spec — the test-drive verdict decides the honest
                // flag (and now says WHY search failed its proof).
                val form = forms.first()
                unprovenSpec = if (form.method == "POST") {
                    ListSpec(
                        url = form.actionUrl,
                        results = "a",
                        title = "@text",
                        link = "@href",
                        method = "POST",
                        body = "${form.inputName}={query}"
                    )
                } else {
                    ListSpec(
                        url = form.toTemplate(),
                        results = "a",
                        title = "@text",
                        link = "@href"
                    )
                }
            }
        }
        if (searchSpec == null) searchSpec = unprovenSpec
        val baseUrl = baseOf(bookUrl)
        // ── v1.2.3: the catalogue hunt ──────────────────────
        // A source is its catalogue: without a listing spec the
        // saved source opens empty (v1.2.2's catalogue-less
        // saves — botitranslation, novelbuddy). The old hunt
        // read ONLY the home page; modern sites keep their
        // books elsewhere (novelbuddy's home is a landing page
        // with no books at all — its catalogue is /latest, and
        // its rows ride in the page's embedded JSON). So the
        // hunt walks candidate listing pages — the page the
        // probe came in on, the home page, the conventional
        // listing paths, and the book's own collection root —
        // analyses each as DOM first, then as embedded JSON,
        // and VERIFIES every derived spec by reading its rows
        // off the very document it came from. A spec that
        // doesn't read books on its own page is not a
        // catalogue, whatever the analysis thought it saw.
        var popularSpec: ListSpec? = null
        var latestSpec: ListSpec? = null
        // 1.9.2 learner row-compare: the verified row ids
        // behind each spec, so an identical home/latest
        // list is saved ONCE, never as two tabs.
        var popularRowIds: List<String> = emptyList()
        var latestRowIds: List<String> = emptyList()
        var lastVerifiedRowIds: List<String> = emptyList()
        run {
            fun flavourOf(url: String): Boolean {
                val path = runCatching { java.net.URI(url).path }
                    .getOrNull()?.lowercase() ?: return false
                return path.contains("latest") || path.contains("recent") ||
                    path.contains("new-releases") || path.contains("updates")
            }
            fun specFrom(
                listing: LinkInference.ListingAnalysis,
                url: String
            ) = ListSpec(
                url = url,
                results = listing.resultsSelector,
                title = listing.titleSpec,
                link = listing.linkSpec,
                cover = listing.coverSpec,
                jsonPath = listing.jsonPath
            )
            fun verified(
                doc: Document,
                spec: ListSpec,
                url: String
            ): Boolean {
                val checker = DeclarativeSource(
                    DeclarativeConfig(
                        id = "catalogue-check",
                        name = "catalogue check",
                        baseUrl = baseUrl,
                        popular = spec,
                        details = DetailsSpec(
                            chapters = ChapterListSpec(
                                list = "a", name = "@text", link = "@href"
                            )
                        ),
                        chapter = ChapterSpec(content = "body")
                    ),
                    context
                )
                val rows = runCatching {
                    checker.readListingRows(doc, spec, url).books
                }.getOrDefault(emptyList())
                lastVerifiedRowIds = rows.map { it.id }
                return rows.size >= 2 &&
                    rows.count { row ->
                        CookieParsing.hostOf(row.id) != null &&
                            LinkInference.isSameSiteHost(baseUrl, row.id)
                    } * 2 >= rows.size
            }
            suspend fun hunt(url: String) {
                if (popularSpec != null && latestSpec != null) return
                val fetched = fetcher.get(url)
                if (fetched !is AppResult.Ok ||
                    fetched.value.status !in 200..299
                ) {
                    return
                }
                val finalUrl = fetched.value.finalUrl.ifBlank { url }
                if ((popularSpec?.url == finalUrl) ||
                    (latestSpec?.url == finalUrl)
                ) {
                    return
                }
                val doc = Jsoup.parse(fetched.value.body, finalUrl)
                val listing = runCatching {
                    LinkInference.analyseListingPage(doc, finalUrl, bookUrl)
                }.getOrNull() ?: runCatching {
                    LinkInference.analyseListingJson(doc, finalUrl, minItems = 3)
                }.getOrNull() ?: return
                val spec = specFrom(listing, finalUrl)
                if (!verified(doc, spec, finalUrl)) return
                // Identical rows = same list: keep one.
                val sameAsPopular = popularSpec != null &&
                    lastVerifiedRowIds.isNotEmpty() &&
                    lastVerifiedRowIds == popularRowIds
                val sameAsLatest = latestSpec != null &&
                    lastVerifiedRowIds.isNotEmpty() &&
                    lastVerifiedRowIds == latestRowIds
                if (flavourOf(finalUrl)) {
                    if (latestSpec == null && !sameAsPopular) {
                        latestSpec = spec
                        latestRowIds = lastVerifiedRowIds
                    }
                } else if (popularSpec == null && !sameAsLatest) {
                    popularSpec = spec
                    popularRowIds = lastVerifiedRowIds
                }
            }
            // The home page first (the historical source of
            // popular), then the conventional listing paths,
            // then the book's collection root (an app mount
            // like /mobile/), and the page the probe entered
            // on as the last resort.
            hunt(baseUrl)
            for (path in LISTING_PATHS) {
                if (popularSpec != null && latestSpec != null) break
                hunt(baseUrl + path)
            }
            val bookPath = runCatching { java.net.URI(bookUrl).path }
                .getOrNull().orEmpty()
            val firstSegment = bookPath.trimStart('/')
                .substringBefore('/')
            if (firstSegment.isNotEmpty()) {
                hunt("$baseUrl/$firstSegment/")
            }
            if (url != bookUrl) hunt(url)
        }

        val reviewsSpec = runCatching {
            LinkInference.detectReviews(bookDoc)
        }.getOrNull()
        val candidates = listOfNotNull(book, heuristicAlt)
        for (candidate in candidates) {
            if (candidate === heuristicAlt) tried("heuristics")
            var config = DeclarativeConfig(
                id = sourceIdFor(host, bookUrl),
                name = draftName(bookDoc, host),
                lang = "en",
                baseUrl = baseUrl,
                search = searchSpec,
                sampleBookUrl = bookUrl,
                popular = popularSpec,
                latest = latestSpec,
                details = DetailsSpec(
                    // v1.0.5 (A7): a slug-derived title has no
                    // honest spec — store none, so the engine
                    // keeps the listing's title for the book.
                    title = if (candidate.titleFromSlug) {
                        null
                    } else {
                        candidate.titleSpec
                    },
                    author = candidate.authorSpec,
                    description = candidate.descriptionSpec,
                    // v1.0.5 (A6): the spec that actually
                    // reproduces the found cover — never a
                    // hardcoded og:image guess.
                    cover = candidate.coverSpec,
                    chapters = ChapterListSpec(
                        list = candidate.chapterListSelector,
                        name = candidate.chapterNameSpec,
                        link = candidate.chapterLinkSpec,
                        reverse = candidate.newestFirst,
                        // WS3 (class D): a windowed strict-
                        // pattern list carries its completion
                        // into the saved rules, so the engine
                        // builds the full list, not the window.
                        urlPattern = candidate.chapterUrlPattern,
                        totalCount = candidate.chapterTotalCount,
                        // v1.2.3: the payload's chapter array
                        // rides in too — the engine merges its
                        // rows with the rendered ones.
                        jsonPath = candidate.chapterJsonPath,
                        jsonNameField = candidate.chapterJsonNameField
                            ?: "name",
                        jsonLinkField = candidate.chapterJsonLinkField
                            ?: "url"
                    )
                ),
                chapter = ChapterSpec(
                    content = chapterAnalysis.contentSelector,
                    title = chapterAnalysis.titleSpec,
                    nextPage = chapterAnalysis.nextPageSelector
                ),
                reviews = reviewsSpec
            )
            if (entry != null) {
                config = KnownSites.applyOverrides(entry, config)
            }
            consider(
                if (candidate === heuristicAlt) "heuristics" else "inference",
                config, bookUrl, testDriveScored(config, bookUrl, context)
            )
            bestDraft?.let { draft ->
                // The add path stops at the first passing
                // candidate (today's behaviour); Repair
                // (tryAllProposers) drives them all and keeps
                // the best.
                if (!tryAllProposers) return Outcome.Ready(draft, outcomeLines())
            }
        }

        // ── The mandatory test-drive has spoken ─────────────────
        bestDraft?.let { return Outcome.Ready(it, outcomeLines()) }
        // v1.5.2 fix (FIX-1b, §2): a derived recipe whose legs did
        // not all prove ends in the honest NotProven state — the
        // user may save it as "added, reading not proven". Only a
        // probe that derived NOTHING ends in plain failure.
        bestPartial?.let { (steps, partialConfig) ->
            if (catalogueFailure == null) {
                return Outcome.NotProven(
                    config = partialConfig,
                    host = host,
                    bookUrl = bookUrl,
                    missingLegs = when {
                        steps >= 2 -> listOf("chapter text", "search")
                        else -> listOf("chapter list", "chapter text", "search")
                    },
                    stageLines = outcomeLines(),
                    // v1.5.2 (round-5 Branch 1): the main
                    // pipeline's terminals compute the SAME
                    // escalation signal failOrDraft computes for
                    // the walk-in segments — until now this
                    // assembly dropped it, so a book-paste probe
                    // whose drive died on a cross-host whitelist
                    // block (a site that moved domains: the
                    // static road may not open the new host, the
                    // rendered road reads it fine) ended
                    // escalation-blind and the flow's automatic
                    // rendered retry never fired.
                    renderWorthTrying = !forceRender &&
                        escalating != null &&
                        escalating.renderAvailable()
                )
            }
        }
        return Outcome.Failed(
            catalogueFailure ?: bestFailure?.second
                ?: "Xreader couldn't read that page well enough to build a source from it.",
            proposersTried.toList(),
            outcomeLines(),
            renderWorthTrying = !forceRender &&
                escalating != null &&
                escalating.renderAvailable()
        )
    }

    /**
     * v1.0.6.2 (F4): walk in from a home/listing page — take its
     * first book link (same host only: a home page linking OUT
     * to another site's books is an aggregator, and the source
     * must belong to the pasted host) and probe that book page
     * as if it had been pasted. A [Outcome.Ready] is returned
     * with a leading stage line saying where the probe started;
     * anything else returns null and the caller falls through
     * to its honest refusal for the page it actually saw.
     */
    private suspend fun walkInFromListing(
        listing: LinkInference.ListingAnalysis,
        bookDoc: Document,
        host: String,
        aiAvailable: Boolean,
        tryAllProposers: Boolean,
        semanticVerifier: (suspend (List<String>, String) -> Boolean?)?,
        forceRender: Boolean = false
    ): Outcome? {
        val firstBook = firstListingBookUrl(bookDoc, listing) ?: return null
        if (CookieParsing.hostOf(firstBook) != host) return null
        val inner = probeImpl(
            firstBook, aiAvailable, tryAllProposers,
            semanticVerifier = semanticVerifier, walkedIn = true,
            forceRender = forceRender
        )
        return when (inner) {
            is Outcome.Ready -> inner.copy(
                stageLines = listOf(
                    StageLine(
                        "home page", "walked in",
                        "the pasted link was the site's home page — " +
                            "a book from its list was used to learn " +
                            "the site's shape"
                    )
                ) + inner.stageLines
            )
            else -> null
        }
    }

    /**
     * WS3 (class D-ii): the one-hop "all chapters" follow — a
     * book page with no chapter cluster may link to a dedicated
     * chapters page whose path extends the book's own path by
     * exactly one segment (`…/mad-god` → `…/mad-god/chapters`),
     * or whose link text names the whole list. Same host only,
     * one hop only. Returns the fetched page (URL + document)
     * or null when no such link exists or doesn't load.
     */
    private suspend fun followChaptersHop(
        doc: Document,
        pageUrl: String,
        fetcher: PageFetcher
    ): Pair<String, Document>? {
        val bookPath = BookShape.normalisedPath(pageUrl)
        if (bookPath == "/") return null
        val anchor = doc.select("a[href]").firstOrNull { a ->
            val href = a.attr("abs:href")
                .ifBlank { a.attr("href") }
            if (href.isBlank()) return@firstOrNull false
            val resolved = runCatching {
                java.net.URI(pageUrl).resolve(href).toString()
            }.getOrDefault(href)
            if (CookieParsing.hostOf(resolved) !=
                CookieParsing.hostOf(pageUrl)
            ) {
                return@firstOrNull false
            }
            val path = BookShape.normalisedPath(resolved)
            val extendsBook = path.startsWith("$bookPath/") &&
                !path.removePrefix("$bookPath/").contains('/')
            val segment = path.substringAfterLast('/').lowercase()
            val text = a.text().trim()
            (extendsBook && segment in CHAPTERS_HOP_SEGMENTS) ||
                (extendsBook && CHAPTERS_HOP_TEXT.containsMatchIn(text))
        } ?: return null
        val href = anchor.attr("abs:href").ifBlank { anchor.attr("href") }
        val target = runCatching {
            java.net.URI(pageUrl).resolve(href).toString()
        }.getOrDefault(href)
        if (target.isBlank() || target == pageUrl) return null
        val fetched = fetcher.get(target)
        if (fetched !is AppResult.Ok || fetched.value.status !in 200..299) {
            return null
        }
        val finalUrl = fetched.value.finalUrl.ifBlank { target }
        return finalUrl to Jsoup.parse(fetched.value.body, finalUrl)
    }

    /** The first usable book link of a listing page, resolved
     * against the page's own base by jsoup (the documents the
     * probe studies are parsed with their URL as base). */
    private fun firstListingBookUrl(
        doc: Document,
        listing: LinkInference.ListingAnalysis
    ): String? {
        val elements = runCatching { doc.select(listing.resultsSelector) }
            .getOrNull() ?: return null
        for (el in elements) {
            for (candidate in SelectorChains.split(listing.linkSpec)) {
                val spec = SelectorSpec.parse(candidate)
                val target = if (spec.css.isBlank()) {
                    el
                } else {
                    el.selectFirst(spec.css)
                } ?: continue
                val href = when (spec.attr) {
                    null, "text" -> target.absUrl("href")
                    else -> target.absUrl(spec.attr)
                        .ifBlank { target.attr(spec.attr) }
                }
                if (href.isNotBlank()) return href
            }
        }
        return null
    }

    /** Whether [url] addresses the site's root (no path). */
    private fun isSiteRoot(url: String): Boolean {
        val path = runCatching { URI(url).path }.getOrNull() ?: return false
        return path.isBlank() || path == "/"
    }

    /** True when candidate rank [a] beats [b]: fully-proven
     * first (a pass-with-limits never beats a proven pass),
     * then search proof, chapter count, readable text length.
     * Ties keep the EARLIER proposer (the caller only replaces
     * on a strict win). */
    private fun rankIsBetter(a: List<Int>, b: List<Int>): Boolean {
        for (i in a.indices) {
            if (a[i] != b[i]) return a[i] > b[i]
        }
        return false
    }

    /**
     * The mandatory test-drive for ANY candidate config — heuristic or
     * AI-proposed (Phase 5): run the real declarative engine against
     * the live site; the book's title must resolve, the chapter list
     * must be non-empty, and one chapter must yield readable text.
     * The single exception (v1.0.6): when every chapter on the test
     * book is paid or locked, the drive passes with that limit
     * recorded instead ([TestDriveResult.allChaptersLocked]).
     * Nothing is saved anywhere by this function.
     */
    suspend fun testDrive(
        config: DeclarativeConfig,
        bookUrl: String
    ): AppResult<TestDriveResult> = withContext(Dispatchers.Default) {
        testDriveImpl(config, bookUrl)
    }

    /** The test-drive itself; see [testDrive]. Always entered
     * on [Dispatchers.Default] via the public wrapper. */
    private suspend fun testDriveImpl(
        config: DeclarativeConfig,
        bookUrl: String
    ): AppResult<TestDriveResult> {
        val host = CookieParsing.hostOf(bookUrl) ?: config.baseUrl.let { CookieParsing.hostOf(it) }
            ?: return AppResult.Err(AppError.BadFile("that page address doesn't look right"))
        // v1.0.6: a marked config's drive renders its fetches
        // (needsRendering honoured); an unmarked one escalates
        // on shells like any probe.
        val stack = configDriveStack(host, config)
        return testDrive(config, bookUrl, probeContext(stack.fetcher, host))
    }

    /**
     * Test-drive for configs that arrive WITHOUT a known book page
     * (Legado conversions, v1.0.1): take the first book from the
     * config's own popular listing, then run the full mandatory
     * drive on it. Honest failure when the listing yields nothing.
     */
    suspend fun testDriveFromCatalogue(
        config: DeclarativeConfig
    ): AppResult<TestDriveResult> = withContext(Dispatchers.Default) {
        testDriveFromCatalogueImpl(config)
    }

    /** The catalogue test-drive itself; see
     * [testDriveFromCatalogue]. Always entered on
     * [Dispatchers.Default] via the public wrapper. */
    private suspend fun testDriveFromCatalogueImpl(
        config: DeclarativeConfig
    ): AppResult<TestDriveResult> {
        val host = CookieParsing.hostOf(config.baseUrl)
            ?: return AppResult.Err(AppError.BadFile("that site address doesn't look right"))
        val stack = configDriveStack(host, config)
        val context = probeContext(stack.fetcher, host)
        val source = DeclarativeSource(config, context)
        val first = runCatching { source.firstList(1).books.firstOrNull() }
            .getOrNull()
            ?: return AppResult.Err(
                AppError.BadFile(
                    "The test read couldn't find any book on that site's front list."
                )
            )
        return testDrive(config.copy(sampleBookUrl = first.id), first.id, context)
    }

    /**
     * v1.0.6: pick a FRESH sample book for a Repair probe from
     * the config's own catalogue — the stored `sampleBookUrl`
     * is never trusted as the seed, because a stored sample
     * can be exactly the wrong book (the device case: a book
     * whose every listed chapter is paid or locked, which no
     * candidate config could ever prove text against). Up to
     * the first [MAX_SAMPLE_BOOKS] catalogue books are read;
     * the first with at least one unlocked chapter wins. When
     * none qualifies, the first book WITH a chapter list is
     * returned (the drive's pass-with-limits then applies).
     * Null when the catalogue can't be read at all — the
     * caller falls back to the stored seed. Bounded: at most
     * [MAX_SAMPLE_BOOKS] book-page reads (plus the catalogue
     * itself), each through the same probe client a probe
     * would use.
     *
     * v1.0.6.1 (P3): the JUDGING is config-free. v1.0.6 judged
     * each candidate with the stored config's own chapter
     * rules — the very rules Repair exists because of — so a
     * config whose chapter rules were broken rejected every
     * candidate and the picker fell back to the stored
     * all-locked sample anyway. Enumeration still runs through
     * the stored config's catalogue (that parse works even
     * when the chapter rules are broken); each candidate page
     * is then read RAW and judged by [LinkInference]'s page
     * analysis plus a raw [ChapterLocks] scan of the chapter
     * rows: a cluster means the book lists chapters, an
     * un-marked row means an unlocked chapter exists.
     */
    suspend fun freshSampleUrl(config: DeclarativeConfig): String? =
        withContext(Dispatchers.Default) {
            val host = CookieParsing.hostOf(config.baseUrl)
                ?: return@withContext null
            val stack = configDriveStack(host, config)
            val source = DeclarativeSource(
                config, probeContext(stack.fetcher, host)
            )
            val books = runCatching { source.firstList(1).books }
                .getOrDefault(emptyList())
                .take(MAX_SAMPLE_BOOKS)
            var firstWithChapters: String? = null
            for (book in books) {
                val judgement = judgeSamplePage(stack, book.id) ?: continue
                if (firstWithChapters == null) firstWithChapters = book.id
                if (judgement.hasUnlockedChapter) {
                    return@withContext book.id
                }
            }
            firstWithChapters
        }

    /** v1.0.6.1 (P3): one candidate's config-free verdict —
     * the page carries a chapter cluster, and whether any of
     * its rows is free of lock marks. */
    private data class SampleJudgement(
        val hasUnlockedChapter: Boolean
    )

    /**
     * v1.0.6.1 (P3): judge one candidate book page WITHOUT the
     * stored config: fetch the page through the probe's own
     * fetch stack, let [LinkInference.analyseBookPage] find
     * the chapter cluster on the raw DOM, and scan the
     * cluster's rows with [ChapterLocks.rowIsLocked]. Null
     * when the page doesn't read as a book page (no cluster) —
     * the candidate simply doesn't count.
     */
    private suspend fun judgeSamplePage(
        stack: ProbeStack,
        bookUrl: String
    ): SampleJudgement? {
        val (body, finalUrl) = try {
            when (val fetched = stack.fetcher.get(bookUrl)) {
                is AppResult.Err -> return null
                is AppResult.Ok -> {
                    if (fetched.value.status !in 200..299) return null
                    fetched.value.body to fetched.value.finalUrl
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (t: Throwable) {
            return null
        }
        val doc = try {
            org.jsoup.Jsoup.parse(body, finalUrl)
        } catch (t: Throwable) {
            return null
        }
        val analysis = LinkInference.analyseBookPage(doc, finalUrl)
            ?: return null
        val rows = doc.select(analysis.chapterListSelector)
        if (rows.isEmpty()) return null
        return SampleJudgement(
            hasUnlockedChapter = rows.any { !ChapterLocks.rowIsLocked(it) }
        )
    }

    /** WS3 (class J): one sampled chapter's read — its prose
     * text and the picture count of its content container. */
    private data class SampleRead(val text: String, val images: Int)

    /** A test-drive outcome plus how far it got (v1.0.5, A4):
     * steps 0 = page/title, 1 = chapter list, 2 = chapter text,
     * 3 = passed. When several candidates fail, the failure with
     * the most steps is the honest one to report. */
    private data class ScoredDrive(
        val steps: Int,
        val result: AppResult<TestDriveResult>,
        /** v1.5.2 fix (FIX-1b): a VERDICT rejection (the list
         * is feed-shaped, or its rows are other books) is a
         * definitive no, never a "reading not proven" partial —
         * verdict drives never enter the NotProven pool. */
        val verdict: Boolean = false,
        /**
         * v1.0.8.3: when the drive healed the candidate's
         * chapter rules mid-drive (the first rules read a
         * chapter page as non-prose; a fresh analysis of the
         * same page found the real container), the healed
         * config rides here so the caller drafts IT, not the
         * rules that failed.
         */
        val healedConfig: DeclarativeConfig? = null
    )

    /** v1.0.6.1 (P4): the outcome of reading a test book's lock
     * marks. [Detected] carries the locked chapter ids exactly
     * as read; [DetectionFailed] means the read itself failed
     * (the lock spec broke, the page errored) — which must
     * never again be silently read as "nothing is locked". */
    private sealed interface LockCheck {
        data class Detected(val lockedIds: Set<String>) : LockCheck
        data object DetectionFailed : LockCheck
    }

    /**
     * v1.0.6.2 (F5): the list-shape judge — reads the candidate's
     * OWN listing through the candidate's own rules and decides
     * whether the items read as books or as feed posts. A post
     * title is "name + relative time + text" ("Monarch just
     * now Ruined the mood") — the chikari case, where inference
     * saved the site's social feed as a novel source. Returns
     * the verdict plus the titles sampled, for the borderline
     * AI check.
     */
    private suspend fun judgeListShape(
        source: DeclarativeSource,
        config: DeclarativeConfig
    ): SemanticShape {
        if (config.popular == null && config.latest == null) {
            return SemanticShape(ListShapeVerdict.CLEAN)
        }
        val books = runCatching { source.firstList(1).books }
            .getOrDefault(emptyList())
            .take(LIST_SHAPE_SAMPLE)
        val titles = books.map { it.title }
        // v1.0.6.3 (P6): a config that DECLARES a list (this
        // function runs only when popular/latest exists) but
        // whose list reads back EMPTY is broken, not clean — it
        // used to sail through as CLEAN and get saved. One book
        // stays unjudged: a tiny catalogue is plausible and a
        // single title shows no shape either way.
        if (titles.isEmpty()) {
            return SemanticShape(ListShapeVerdict.FEED, titles)
        }
        if (titles.size < 2) {
            return SemanticShape(ListShapeVerdict.CLEAN, titles)
        }
        val hits = titles.count {
            RELATIVE_TIME_TITLE.containsMatchIn(it) ||
                RELATIVE_TIME_ANYWHERE.containsMatchIn(it)
        }
        if (hits * 2 >= titles.size) {
            return SemanticShape(ListShapeVerdict.FEED, titles)
        }
        // WS3 (class C): two more general non-book signals, each
        // defensible on its own — a book catalogue lists THIS
        // site's books, so a list whose links mostly leave the
        // site (a language menu pointing at sister domains) or
        // mostly name taxonomy/feed sections (genre indexes,
        // announcement rails, release-year archives) is not a
        // catalogue, whatever its titles look like.
        // v1.5.2 fix (FIX-1c): "foreign" must be judged against
        // the source's OWN declared hosts, not only its web
        // base — an API-road source's books live on its API
        // host (a declared extraDomain, and the very host the
        // listing was fetched from), so the old comparison
        // condemned every API catalogue as a foreign feed.
        val declaredHosts = (
            listOfNotNull(config.popular?.url, config.latest?.url)
                .mapNotNull {
                    runCatching { URI(it).host }.getOrNull()
                } + config.extraDomains
            ).map { it.lowercase().trimEnd('.') }.toSet()
        val foreign = books.count { book ->
            val bookHost = CookieParsing.hostOf(book.id)
                ?.lowercase()?.trimEnd('.')
            bookHost != null &&
                bookHost !in declaredHosts &&
                !LinkInference.isSameSiteHost(config.baseUrl, book.id)
        }
        if (foreign * 2 >= books.size) {
            return SemanticShape(ListShapeVerdict.FEED, titles)
        }
        val taxonomy = books.count { book ->
            val segments = BookShape.normalisedPath(book.id)
                .split('/').filter { it.isNotBlank() }
                .map { it.lowercase() }
            segments.any { it in NON_BOOK_SEGMENTS }
        }
        if (taxonomy * 2 >= books.size) {
            return SemanticShape(ListShapeVerdict.FEED, titles)
        }
        // v1.2.1 (Defect 1): the navigation verdict — a list
        // whose titles are predominantly the site's own chrome
        // labels (Home / Explore / Rank / My Favorites /
        // Profile) is the site's menu saved as a catalogue.
        // Inference vetoes chrome clusters before a spec is
        // ever derived; this judge is the second belt for a
        // spec that reaches the drive by any other road.
        if (titlesAreChromeNav(titles)) {
            return SemanticShape(ListShapeVerdict.FEED, titles)
        }
        if (hits == 0) {
            return SemanticShape(ListShapeVerdict.CLEAN, titles)
        }
        // Borderline: some items look post-shaped. Prove the
        // list with its first item — a real book page carries
        // chapters or a synopsis; a post page carries neither.
        return if (firstItemReadsAsBook(source, books.first())) {
            SemanticShape(ListShapeVerdict.BORDERLINE, titles)
        } else {
            SemanticShape(ListShapeVerdict.FEED, titles)
        }
    }

    /** F5 follow-check: does the list's first item open as a
     * book (a chapter list or a synopsis)? */
    private suspend fun firstItemReadsAsBook(
        source: DeclarativeSource,
        book: app.xreader.extensionapi.SourceBook
    ): Boolean = runCatching {
        val (details, chapters) = source.detailsAndChapters(book)
        chapters.isNotEmpty() || !details.description.isNullOrBlank()
    }.getOrDefault(false)

    private data class SemanticShape(
        val verdict: ListShapeVerdict,
        val sampleTitles: List<String> = emptyList()
    )

    /**
     * v1.0.8.3: the drive's first sampling pass — the first,
     * middle and last unlocked chapters (fewer when the list
     * is short), so one atypical opening chapter can't speak
     * for the whole book.
     */
    private fun spreadSamples(
        chapters: List<app.xreader.extensionapi.SourceChapter>
    ): List<app.xreader.extensionapi.SourceChapter> {
        if (chapters.size <= MAX_TEXT_SAMPLES) return chapters
        return linkedSetOf(
            chapters.first(),
            chapters[chapters.size / 2],
            chapters.last()
        ).toList()
    }

    /**
     * v1.0.8.3: the self-heal's fresh rules. Re-reads one
     * sampled chapter page through the drive's own context
     * and runs the chapter-page analysis on it as it stands
     * NOW: when the analysis names a different content
     * container than the candidate's rules use, and that
     * container's own text is genuine prose, the candidate
     * is rebuilt with the fresh chapter rules. Null when the
     * page can't be re-read, the analysis finds nothing, the
     * container is the one already in use, or its text isn't
     * prose either — the original failure then stands.
     */
    private fun healedChapterConfig(
        config: DeclarativeConfig,
        context: SourceContext,
        unlocked: List<app.xreader.extensionapi.SourceChapter>
    ): DeclarativeConfig? {
        val sample = unlocked.firstOrNull() ?: return null
        val doc = runCatching {
            val response = context.http.get(sample.id)
            if (response.status !in 200..299) return null
            Jsoup.parse(
                response.body,
                response.finalUrl.ifBlank { sample.id }
            )
        }.getOrNull() ?: return null
        val analysis = LinkInference.analyseChapterPage(doc, sample.id)
            ?: return null
        if (analysis.contentSelector == config.chapter.content) {
            return null
        }
        val element = runCatching {
            doc.selectFirst(analysis.contentSelector)
        }.getOrNull() ?: return null
        if (!isGenuineProse(element.text().trim())) return null
        return config.copy(
            chapter = config.chapter.copy(
                content = analysis.contentSelector,
                title = analysis.titleSpec ?: config.chapter.title,
                nextPage = analysis.nextPageSelector
                    ?: config.chapter.nextPage
            )
        )
    }

    private suspend fun testDrive(
        config: DeclarativeConfig,
        bookUrl: String,
        context: SourceContext
    ): AppResult<TestDriveResult> {
        val scored = testDriveScored(config, bookUrl, context)
        val healed = scored.healedConfig ?: return scored.result
        return when (val result = scored.result) {
            is AppResult.Ok ->
                AppResult.Ok(result.value.copy(healedConfig = healed))
            is AppResult.Err -> result
        }
    }

    /** The search filtering proof's outcome (A5), shared by
     * the fully-proven drive result and the v1.0.6
     * pass-with-limits one. */
    private data class SearchProof(
        val verified: Boolean,
        val proof: String?,
        val failure: String?
    )

    /**
     * v1.0.5 (A5): search must PROVE it filters — a real word
     * from the book's title, a nonsense control word, and the
     * unfiltered catalogue, judged by SearchFilterProof.
     */
    private fun verifySearch(
        source: DeclarativeSource,
        config: DeclarativeConfig,
        bookTitle: String
    ): SearchProof {
        if (config.search == null) return SearchProof(false, null, null)
        val word = distinctiveWord(bookTitle)
        var verified = false
        var proof: String? = null
        var failure: String? = null
        runCatching {
            val page = source.search(word, 1)
            // v1.5.2 fix (FIX-1c): a result "resolves" when it
            // leads to a book on ANY of the source's declared
            // hosts — for an API-road source the books live on
            // the API host, not the web base, and the old
            // base-only comparison failed every such search.
            val hosts = (
                listOfNotNull(
                    CookieParsing.hostOf(config.baseUrl),
                    CookieParsing.hostOf(config.search.url)
                ) + config.extraDomains
                ).map { it.lowercase().trimEnd('.') }.toSet()
            val resolving = page.books.count { candidate ->
                val candidateHost = CookieParsing.hostOf(candidate.id)
                    ?.lowercase()?.trimEnd('.')
                candidateHost != null && candidateHost in hosts &&
                    candidate.id != config.search.url
            }
            val controlIds = runCatching {
                source.search(SearchFilterProof.NONSENSE_TERM, 1)
                    .books.map { it.id }.toSet()
            }.getOrDefault(emptySet())
            val catalogueIds = if (config.popular != null || config.latest != null) {
                runCatching {
                    source.firstList(1).books.map { it.id }.toSet()
                }.getOrNull()
            } else {
                null
            }
            val verdict = SearchFilterProof.judge(
                page.books.map { it.id }.toSet(), controlIds, catalogueIds
            )
            if (resolving >= 1 && verdict.verified) {
                verified = true
                proof = "Search works — ‘$word’ found " +
                    "${page.books.size} book(s)"
            } else {
                failure = verdict.reason
                    ?: "search results didn't lead back to a book page"
            }
        }
        if (!verified && failure == null) {
            failure = "search couldn't be checked — the site didn't answer it"
        }
        return SearchProof(verified, proof, failure)
    }

    /**
     * v1.0.6: is this failure a TIMEOUT — the connection, not
     * the site, gave up? By the time a fetch error reaches the
     * drive it has been unwrapped into a plain message (the
     * host facade throws the transport's detail as a message),
     * so detection walks the cause chain for the exception
     * itself and matches the transport's timeout detail text.
     */
    private fun isTimeoutFailure(error: Throwable): Boolean =
        generateSequence(error) { it.cause }.any { link ->
            link is java.net.SocketTimeoutException ||
                link.message?.contains(HttpTransport.TIMEOUT_DETAIL) == true
        }

    /**
     * The scored test-drive (v1.0.5: A1 honest steps, A3
     * locked-aware sampling, A5 filtering proof, A6 cover flag).
     * The chapter-list step FAILS on an empty list (it previously
     * could pass and let the text step take the blame, D17); the
     * text step samples an UNLOCKED chapter — the first in
     * reading order, falling forward when a chapter is
     * individually unreadable. v1.0.6: when EVERY chapter on the
     * test book is paid or locked the drive PASSES WITH LIMITS
     * (the config listed the chapters; the text is simply
     * unprovable against a paywalled book) — the only text-step
     * outcome allowed to pass without a proven chapter. And a
     * fetch timeout is retried once, then reported as the
     * connection being too slow, never as a site fault.
     */
    private suspend fun testDriveScored(
        config: DeclarativeConfig,
        bookUrl: String,
        context: SourceContext,
        // v1.0.6.1 (P4): the caller marks a candidate proposed
        // by the curated KnownSites fast lane. Hand-verified
        // lane configs are exempt from the prose gate — a lane
        // candidate whose lock read fails keeps the plain
        // sampled-text verdict it always had.
        laneVerified: Boolean = false,
        // v1.0.8.3: the self-heal redrive passes true so a
        // healed candidate is never healed twice.
        healAttempted: Boolean = false,
        // v1.5.1 (item 3): the API-harvest proposer seeds the
        // title its own listing leg already extracted from the
        // site's payload. A synthesised API recipe carries no
        // details-title field (the listing IS the title's
        // source), so a blank seed made every harvest candidate
        // fail the title leg no matter how well its chapters
        // and text drove — the BOTI front-door failure. Other
        // proposers keep the blank seed: their candidates must
        // prove title extraction from the book page itself.
        seedTitle: String = ""
    ): ScoredDrive {
        val source = DeclarativeSource(config, context)
        val testBook = SourceBook(id = bookUrl, title = seedTitle)
        val fetched = runCatching { source.detailsAndChapters(testBook) }
            .recoverCatching { first ->
                when {
                    first is kotlinx.coroutines.CancellationException ->
                        throw first
                    // v1.0.6: one retry for a timed-out page —
                    // a slow link gets a second chance before
                    // the drive judges anything.
                    isTimeoutFailure(first) ->
                        source.detailsAndChapters(testBook)
                    else -> throw first
                }
            }
            .getOrElse { e ->
                return ScoredDrive(
                    0,
                    AppResult.Err(
                        AppError.BadFile(
                            if (isTimeoutFailure(e)) {
                                SLOW_CONNECTION_REASON
                            } else {
                                "The test read failed: " +
                                    (e.message?.take(160)
                                        ?: "the site didn't answer as expected")
                            }
                        )
                    )
                )
            }
        val (details, chapters) = fetched
        if (details.title.isBlank()) {
            return ScoredDrive(
                0,
                AppResult.Err(
                    AppError.BadFile(
                        "The test read found the page but not the book's title."
                    )
                )
            )
        }
        if (chapters.isEmpty()) {
            return ScoredDrive(
                1,
                AppResult.Err(
                    AppError.BadFile(
                        "The test read couldn't build a chapter list from that page."
                    )
                )
            )
        }
        // v1.0.6.2 (F5): the SEMANTIC gate — structure is not
        // meaning. A repeating card list plus some text used to
        // be enough to pass, so a social feed's post cards were
        // saved as a "catalogue" on a real device (username +
        // "just now" titles, post pages for books). Before any
        // lock or text sampling, the site's own list is judged
        // for book-shape; a feed verdict fails the drive HERE,
        // at the list step, for every non-lane candidate —
        // which is also what routes the flow's ordinary
        // escalation (other proposers, then the AI detector)
        // to run before anything is saved. The curated lane is
        // exempt: hand-verified, like the prose gate below.
        val shape = if (laneVerified) {
            SemanticShape(ListShapeVerdict.CLEAN)
        } else {
            judgeListShape(source, config)
        }
        if (shape.verdict == ListShapeVerdict.FEED) {
            return ScoredDrive(
                1,
                verdict = true,
                result = AppResult.Err(
                    AppError.BadFile(
                        // v1.0.6.3 (P6): an EMPTY list and a POST
                        // list are different failures and say so.
                        if (shape.sampleTitles.isEmpty()) {
                            "The test read found the site's list page, but no books " +
                                "in it — the list these rules read comes back empty. " +
                                "Rules like that weren't saved."
                        } else {
                            "The test read found the site's list, but the items in it " +
                                "look like posts, not books — names with times like " +
                                "‘just now’ where book titles should be. Rules built " +
                                "from a list like that weren't saved."
                        }
                    )
                )
            )
        }
        // v1.0.7 (the wetriedtls lesson): the FURNITURE guard.
        // A candidate can clear every check above with a
        // chapter list that is not a chapter list at all: on
        // app-built sites the book page's server HTML carries
        // details and synopsis but the real chapter list loads
        // with the page's scripts — so inference settles for a
        // rail of OTHER BOOKS (same URL shape as the book page
        // itself), and the "chapter text" it samples is the
        // book's own synopsis, which passes the prose gate
        // because a synopsis IS prose. On-device proof
        // 2026-10-30: title read as the site's brand, "13
        // chapters" were book cards, the preview was the
        // synopsis. When the rows are book-page-shaped, the
        // candidate fails HERE, at the list step — and the
        // probe's failure is marked worth a rendered retry, so
        // the flow escalates to the browser view (where the
        // real list exists) instead of saving furniture. The
        // lane stays exempt, like the F5 and prose gates.
        if (!laneVerified &&
            chapterRowsAreBookPages(bookUrl, chapters.map { it.id })
        ) {
            return ScoredDrive(
                1,
                verdict = true,
                result = AppResult.Err(
                    AppError.BadFile(
                        "The test read found links on that page, but they lead to " +
                            "other books — not to this book's chapters. The real " +
                            "chapter list on this site loads after the page opens, " +
                            "so it wasn't in the page Xreader read. Rules like " +
                            "that weren't saved."
                    )
                )
            )
        }
        // A3: skip lock-marked chapters when sampling text.
        // v1.0.6.1 (P4): the lock read is TRI-STATE now. It
        // used to fail OPEN — a thrown lock read became an
        // empty locked set, so a broken lock spec (or a
        // spilled boilerplate page) silently became "nothing
        // is locked" and boilerplate length alone passed the
        // drive as proven chapter text. Detected(set) keeps
        // the old meaning; DetectionFailed is kept apart and
        // the candidate may then pass ONLY through the prose
        // gate below, carrying the limit on its result.
        val lockCheck: LockCheck = try {
            LockCheck.Detected(source.lockedChapterIds(testBook))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (t: Throwable) {
            LockCheck.DetectionFailed
        }
        val lockDetectionFailed =
            lockCheck is LockCheck.DetectionFailed && !laneVerified
        val lockedIds: Set<String> = when (lockCheck) {
            is LockCheck.Detected -> lockCheck.lockedIds
            LockCheck.DetectionFailed -> emptySet()
        }
        // When the locks couldn't be read, no chapter can be
        // called locked — sampling runs over the whole list
        // and the prose gate arbitrates instead.
        val unlocked = if (lockDetectionFailed) {
            chapters
        } else {
            chapters.filter { it.id !in lockedIds }
        }
        if (unlocked.isEmpty()) {
            // v1.0.6: PASS WITH LIMITS. The config DID its job —
            // it listed every chapter; the text is unprovable
            // only because this test book's chapters are all
            // paid or locked. Discarding correct rules over a
            // paywalled sample book was the device trap (a
            // stored all-locked sample made Repair unsavable
            // forever). The limit is recorded on the result,
            // the candidate ranks below any fully-proven one,
            // and the search proof still runs — HARD BOUNDARY:
            // this explicit all-locked outcome is the ONLY
            // text-step result that passes without a proven
            // chapter; every other text failure below still
            // fails the candidate.
            val search = verifySearch(source, config, details.title)
            val coverFoundLocked = details.coverUrl != null
            return ScoredDrive(
                3,
                AppResult.Ok(
                    TestDriveResult(
                        bookTitle = details.title,
                        chapterCount = chapters.size,
                        firstChapterTitle = chapters.first().name,
                        chapterTextPreview = "",
                        chapterTextLength = 0,
                        searchVerified = search.verified,
                        searchProof = search.proof,
                        searchFailure = search.failure,
                        provenChapters = chapters.map { it.id to it.name },
                        lockedChapterCount = lockedIds.size,
                        coverFound = coverFoundLocked,
                        coverWarning = if (coverFoundLocked) {
                            null
                        } else {
                            "No cover image was found on the book page — this book will " +
                                "show a plain letter tile until the site gives it one."
                        },
                        allChaptersLocked = true,
                        listShape = shape.verdict,
                        sampleTitles = shape.sampleTitles
                    )
                )
            )
        }
        var sampled: app.xreader.extensionapi.SourceChapter? = null
        var bestText = ""
        var lockedEvidence = false
        var firstError: Throwable? = null
        var timeoutError: Throwable? = null
        // WS3 (class J): the richest image count any sample
        // carried, and the chapter that carried it — an image-
        // dominant chapter proves an image book (below).
        var bestImages = 0
        var imageCandidate: app.xreader.extensionapi.SourceChapter? = null
        // Phase B repair: declared here (before its first read in
        // the recovery gate below) and SET by the image-chapter
        // pass further down; at the recovery gate it is still
        // false, exactly as the WS3 edit intended.
        var imageChapterPass = false
        // v1.0.8.3: one sampling read, hoisted so the first
        // pass and the recovery passes below share the exact
        // same read + timeout-retry + error bookkeeping.
        // WS3: a sample now reads TEXT and IMAGE COUNT from the
        // same chapter fetch — the returned HTML is the content
        // container's own markup, so its <img> count is the
        // chapter's picture count.
        fun sampleRead(
            candidate: app.xreader.extensionapi.SourceChapter
        ): SampleRead {
            fun readOnce(): SampleRead {
                // v1.5.12 gate fix (Group A): the drive's
                // chapter test-read runs OUTSIDE the S1
                // content cap. This readOnce is the drive's
                // ONLY chapterContent site — the first pass,
                // the deeper recovery pass and the healed
                // redrive (which recurses into testDriveScored)
                // all sample through here — so wrapping it
                // restores the pre-v1.5.12 probe behaviour
                // exactly: a JS-shell site's chapter text can
                // again be proven through the rendered road.
                // The shipped reader never passes through
                // LinkProber, so its reads stay capped.
                val content = ContentRoadCap.runUncapped {
                    source.chapterContent(candidate)
                }
                val text = source.contentOf(candidate.id)?.blocks
                    ?.joinToString("\n") { block ->
                        when (block) {
                            is app.xreader.domain.content.ChapterBlock.Paragraph ->
                                block.text
                            is app.xreader.domain.content.ChapterBlock.Heading ->
                                block.text
                            else -> ""
                        }
                    }?.trim().orEmpty()
                val images = IMG_TAG.findAll(content.html).count()
                return SampleRead(text, images)
            }
            return runCatching { readOnce() }.getOrElse { e ->
                when {
                    e is kotlinx.coroutines.CancellationException -> throw e
                    // v1.0.6: a timed-out chapter fetch is
                    // retried once before it counts as a failure.
                    isTimeoutFailure(e) ->
                        runCatching { readOnce() }.getOrElse { retryError ->
                            if (retryError is
                                kotlinx.coroutines.CancellationException
                            ) {
                                throw retryError
                            }
                            if (timeoutError == null) timeoutError = retryError
                            SampleRead("", 0)
                        }
                    else -> {
                        if (firstError == null) firstError = e
                        SampleRead("", 0)
                    }
                }
            }
        }
        fun sampleText(
            candidate: app.xreader.extensionapi.SourceChapter
        ): String = sampleRead(candidate).text
        fun noteSample(
            candidate: app.xreader.extensionapi.SourceChapter,
            read: SampleRead
        ) {
            if (read.images > bestImages) {
                bestImages = read.images
                imageCandidate = candidate
            }
        }
        // v1.0.8.3: spread the first pass (first / middle /
        // last) instead of only the opening chapters — a book
        // whose first chapters are notices or announcements
        // shouldn't sink a drive its later chapters would pass.
        val firstPass = spreadSamples(unlocked)
        for (candidate in firstPass) {
            val read = sampleRead(candidate)
            noteSample(candidate, read)
            val text = read.text
            if (text.length > bestText.length) bestText = text
            if (text.length >= LinkInference.MIN_READABLE_CHARS) {
                sampled = candidate
                break
            }
            if (ChapterLocks.pageSuggestsLocked(text)) lockedEvidence = true
        }
        // v1.0.8.3 RECOVERY (the woopread lesson): the first
        // pass produced no prose — either nothing readable at
        // all, or a long non-prose sliver (a promo card, a
        // notice page) that cleared the length floor and
        // stopped the loop early. Before this candidate may
        // fail: (1) sample deeper into the list with the same
        // rules — real chapters further in can still prove the
        // text; (2) if the text still isn't prose, re-analyse
        // one sampled chapter page and, when the fresh
        // analysis finds a DIFFERENT container whose text is
        // genuine prose, redrive once with the healed rules
        // and draft those. A site is only refused when its
        // pages defeat the fresh analysis too.
        if (!laneVerified && !healAttempted && !imageChapterPass &&
            (sampled == null || !isGenuineProse(bestText))
        ) {
            for (candidate in unlocked.drop(firstPass.size)
                .take(MAX_TEXT_SAMPLES)) {
                val read = sampleRead(candidate)
                noteSample(candidate, read)
                val text = read.text
                if (text.length > bestText.length) bestText = text
                if (text.length >= LinkInference.MIN_READABLE_CHARS &&
                    isGenuineProse(text)
                ) {
                    sampled = candidate
                    break
                }
                if (ChapterLocks.pageSuggestsLocked(text)) {
                    lockedEvidence = true
                }
            }
        }
        // WS3 (class J): the IMAGE-CHAPTER pass. No sample read
        // as prose, but a sampled chapter's content container is
        // image-dominant — the book is a comic-style title this
        // app reads by design, and a text-only gate could never
        // pass it however good its rules are. The pass mirrors
        // the all-locked pass-with-limits: it is recorded on the
        // result, ranks below a fully-proven prose pass in
        // candidate ranking only through its shorter text, and
        // never applies when a sample suggested a lock/paywall.
        if ((sampled == null || !isGenuineProse(bestText)) &&
            !lockedEvidence &&
            bestImages >= MIN_IMAGE_CHAPTER_IMAGES &&
            imageCandidate != null
        ) {
            sampled = imageCandidate
            imageChapterPass = true
        }
        if (!laneVerified && !healAttempted && !imageChapterPass &&
            (sampled == null || !isGenuineProse(bestText))
        ) {
            val healed = healedChapterConfig(config, context, unlocked)
            if (healed != null) {
                val redrive = testDriveScored(
                    healed, bookUrl, context, healAttempted = true
                )
                if (redrive.result is AppResult.Ok) {
                    return redrive.copy(healedConfig = healed)
                }
            }
        }
        val provenChapter = sampled ?: return ScoredDrive(
            2,
            AppResult.Err(
                AppError.BadFile(
                    when {
                        // v1.0.6: the connection, not the site,
                        // failed this drive — say so plainly.
                        timeoutError != null -> SLOW_CONNECTION_REASON
                        lockedEvidence ->
                            "The test read opened a chapter, but it asks for payment " +
                                "or sign-in instead of showing text — the readable " +
                                "chapters on this site appear to be locked."
                        bestText.isEmpty() && firstError != null ->
                            "The test read failed: " +
                                (firstError!!.message?.take(160)
                                    ?: "the site didn't answer as expected")
                        else ->
                            "The test read opened a chapter but only found " +
                                "${bestText.length} characters of text — that's not " +
                                "a readable chapter."
                    }
                )
            )
        )
        // v1.0.6.1 (P4) + v1.0.6.2 (F5): a bare length pass is
        // not proof of chapter text — the sampled text must
        // read like prose. The gate began as the lock-failed
        // case's guard (P4); F5 extends it to EVERY non-lane
        // candidate save, because a shell or placeholder page
        // is the same failure whether or not the lock read
        // happened to work. Boilerplate (nav lists, tag
        // clouds, related-title blocks) is long but has almost
        // no sentence punctuation; real story text always does.
        // The hand-verified lane stays exempt (P4's rule), and
        // the lock-failed case keeps its own precise words.
        if (!laneVerified && !imageChapterPass && !isGenuineProse(bestText)) {
            return ScoredDrive(
                2,
                AppResult.Err(
                    AppError.BadFile(
                        if (lockDetectionFailed) {
                            "The test read opened a chapter, but the text it found " +
                                "doesn't read like story text — and the site wouldn't " +
                                "show which chapters are locked, so the chapter " +
                                "couldn't be proven."
                        } else {
                            "The test read opened a chapter, but the chapter text " +
                                "could not be read — what came back doesn't read " +
                                "like story text."
                        }
                    )
                )
            )
        }
        val text = bestText
        val search = verifySearch(source, config, details.title)
        // v1.0.5 (A6): a missing cover is a flagged warning,
        // never a silent letter tile.
        val coverFound = details.coverUrl != null
        return ScoredDrive(
            3,
            AppResult.Ok(
                TestDriveResult(
                    bookTitle = details.title,
                    chapterCount = chapters.size,
                    firstChapterTitle = provenChapter.name,
                    chapterTextPreview = text.take(LinkInference.PREVIEW_CHARS),
                    chapterTextLength = text.length,
                    searchVerified = search.verified,
                    searchProof = search.proof,
                    searchFailure = search.failure,
                    provenChapters = chapters.map { it.id to it.name },
                    lockedChapterCount = lockedIds.size,
                    coverFound = coverFound,
                    coverWarning = if (coverFound) {
                        null
                    } else {
                        "No cover image was found on the book page — this book will " +
                            "show a plain letter tile until the site gives it one."
                    },
                    // v1.0.6.1 (P4): a prose-gated pass
                    // carries its limit on the result.
                    lockStateUnknown = lockDetectionFailed,
                    // v1.0.6.2 (F5): the semantic verdict
                    // rides out for the flow's borderline
                    // AI check.
                    listShape = shape.verdict,
                    sampleTitles = shape.sampleTitles,
                    // WS3 (class J): an image-chapter pass is
                    // recorded as what it proved.
                    imageChapter = imageChapterPass
                )
            )
        )
    }

    /**
     * "Set up search" retry (v1.0.1) for an already-saved link
     * source — including sources saved BEFORE the search overhaul:
     * re-probe the source's proven book page, take the fresh search
     * spec, and face the same test-drive verdict. Returns the
     * updated config for the caller to save, or an error message.
     */
    suspend fun setupSearch(config: DeclarativeConfig): AppResult<DeclarativeConfig> {
        val bookUrl = config.sampleBookUrl ?: return AppResult.Err(
            AppError.BadFile(
                "This source was saved before search setup existed, and Xreader " +
                    "doesn't have a page to learn from. Add the site again from its " +
                    "link and search will be set up as part of that."
            )
        )
        return when (val outcome = probe(bookUrl)) {
            is Outcome.Ready -> {
                val fresh = outcome.draft.config
                if (fresh.search != null && outcome.draft.testDrive.searchVerified) {
                    AppResult.Ok(
                        config.copy(
                            search = fresh.search,
                            searchNeedsSetup = false
                        )
                    )
                } else {
                    AppResult.Err(
                        AppError.BadFile(
                            "Search still couldn't be set up for this site. " +
                                "If you have a Gemini key saved, the AI detector " +
                                "on the Add-from-link screen may read it."
                        )
                    )
                }
            }
            is Outcome.LoginRequired -> AppResult.Err(
                AppError.BadFile(
                    "This site needs you to sign in first — use the assisted " +
                        "sign-in on the source's page, then try again."
                )
            )
            is Outcome.NotProven -> AppResult.Err(
                AppError.BadFile(
                    "Search couldn't be set up — Xreader found rules for " +
                        "this site but couldn't prove reading " +
                        "(${outcome.missingLegs.joinToString()})."
                )
            )
            is Outcome.Failed -> AppResult.Err(AppError.BadFile(outcome.message))
        }
    }

    // ── v1.5.3 (finding #8): the hop + the check evidence ──

    /** The Cloudflare check markers [PageShapeLog] records
     * and [SiteCheck] judges a page by — the evidence fix 3
     * reads back out of the probe session's shape log. */
    private val challengeMarkers = listOf(
        "challenges.cloudflare", "cf-turnstile", "challenge-form"
    )

    /** True when the probe session's latest recorded page
     * shape carries a check marker — proof that a page
     * rendered during this probe (not necessarily the
     * classified first fetch) met a human check. */
    private fun sessionChallengeMarkers(host: String): Boolean {
        val shape = PageShapeLog.lastFor(
            ExtensionHttpClient.linkProbeSessionKey(host)
        ) ?: return false
        return shape.markers.any { it in challengeMarkers }
    }

    /**
     * The hop (fix 2): when the probe session's harvest
     * already holds a listing-shaped JSON call, render the
     * first record's book page through the probe's rendered
     * stack, so the book page's own calls deposit into the
     * same session log the harvest proposer is about to
     * read. Returns the rendered book URL, or null when the
     * harvest names no book page (no evidence, no hop).
     */
    private suspend fun renderHarvestedBookHop(
        host: String,
        pastedUrl: String
    ): String? {
        val calls = HarvestLog.forSession(
            ExtensionHttpClient.linkProbeSessionKey(host)
        )
        val bookUrl = firstHarvestedBookUrl(calls, pastedUrl)
            ?: return null
        probeStack(host, forceRender = true).fetcher.get(bookUrl)
        return bookUrl
    }

    /**
     * The first book URL a listing-shaped harvested call
     * names. "Listing-shaped" mirrors the synthesizer's own
     * book-list bar in miniature (see ApiRecipeSynthesizer):
     * a JSON 2xx call whose body holds an array of at least
     * three records, each carrying a title-like and a
     * link-like field; chapter calls never seed a hop. The
     * URL must come from the harvest's own evidence — the
     * record's url/href (or a path-like slug), or a
     * harvested call on the pasted site whose URL carries
     * the record's slug/id as a path segment. A record the
     * evidence cannot place yields no hop.
     */
    private fun firstHarvestedBookUrl(
        calls: List<HarvestedCall>,
        pastedUrl: String
    ): String? {
        val origin = runCatching { URI(pastedUrl) }.getOrNull()
            ?: return null
        val webHost = origin.host?.lowercase().orEmpty()
        for (call in calls) {
            if (call.method != "GET") continue
            if (call.status !in 200..299) continue
            if ("/chapter" in call.url.lowercase()) continue
            val records = listingRecords(call.bodySample)
                ?: continue
            val first = records.first()
            directBookUrl(first, origin, webHost)?.let {
                return it
            }
            val key = listOf("slug", "id")
                .firstNotNullOfOrNull { field ->
                    first.str(field)
                        .takeIf { it.isNotBlank() }
                } ?: continue
            val carrier = calls.firstOrNull { other ->
                val otherUri = runCatching { URI(other.url) }
                    .getOrNull() ?: return@firstOrNull false
                otherUri.host?.lowercase() == webHost &&
                    otherUri.path.orEmpty().split('/')
                        .any { it == key }
            } ?: continue
            return carrier.url
        }
        return null
    }

    /** The hop's JSON parser — the codebase's own machinery
     * (kotlinx.serialization, as in ApiRecipeSynthesizer and
     * EmbeddedJson). v1.5.3 gate fix: the first cut of the
     * hop parsed with org.json, which is a null-returning
     * stub in the JVM unit-test rig (the mockable android.jar)
     * and appears nowhere else in this codebase — the parse
     * silently yielded null there, so the hop could never
     * fire under the gate while working on a device. Same
     * code path in both worlds, or it is not proven. */
    private val hopJson = Json { ignoreUnknownKeys = true }

    /** A record field as text: the string itself, or a
     * number/boolean's written form; absent, JSON-null and
     * composite values read as blank. */
    private fun JsonObject.str(field: String): String {
        val el = this[field] ?: return ""
        if (el is JsonNull) return ""
        val prim = el as? JsonPrimitive ?: return ""
        return prim.contentOrNull ?: ""
    }

    /** The records of the first listing-shaped array in a
     * harvested body sample, or null when it holds none. */
    private fun listingRecords(
        bodySample: String
    ): List<JsonObject>? {
        if (bodySample.isBlank()) return null
        val root = runCatching {
            hopJson.parseToJsonElement(bodySample)
        }.getOrNull() ?: return null
        return findListingArray(root, depth = 0)
    }

    private fun findListingArray(
        node: JsonElement?,
        depth: Int
    ): List<JsonObject>? {
        if (depth > 6) return null
        return when (node) {
            is JsonArray -> {
                val records = node.filterIsInstance<JsonObject>()
                if (records.size >= 3 &&
                    records.all { isListingRecord(it) }
                ) {
                    records
                } else {
                    node.firstNotNullOfOrNull {
                        findListingArray(it, depth + 1)
                    }
                }
            }
            is JsonObject -> {
                var found: List<JsonObject>? = null
                val values = node.values.iterator()
                while (found == null && values.hasNext()) {
                    found = findListingArray(
                        values.next(), depth + 1
                    )
                }
                found
            }
            else -> null
        }
    }

    /** The synthesizer's record bar: a title-like field and
     * a link-like field, both non-blank. */
    private fun isListingRecord(record: JsonObject): Boolean {
        val hasTitle = listOf("title", "name").any {
            record.str(it).isNotBlank()
        }
        val hasLink = listOf("slug", "id", "url", "href").any {
            record.str(it).isNotBlank()
        }
        return hasTitle && hasLink
    }

    /** A book URL written on the record itself: an absolute
     * http(s) URL on the pasted site, or an absolute path
     * resolved against the pasted page's origin. A bare
     * slug is NOT resolved here — it is not a URL until
     * another harvested call carries it (the cross-reference
     * in [firstHarvestedBookUrl]). */
    private fun directBookUrl(
        record: JsonObject,
        origin: URI,
        webHost: String
    ): String? {
        for (field in listOf("url", "href", "slug")) {
            val raw = record.str(field)
                .takeIf { it.isNotBlank() } ?: continue
            if (raw.startsWith("http://") ||
                raw.startsWith("https://")
            ) {
                val uri = runCatching { URI(raw) }
                    .getOrNull() ?: continue
                if (uri.host?.lowercase() == webHost) {
                    return raw
                }
            } else if (raw.startsWith("/")) {
                return runCatching {
                    origin.resolve(raw).toString()
                }.getOrNull()
            }
        }
        return null
    }

    /**
     * v1.5.2 fix (FIX-1c): a draft's name, by identity
     * precedence — the site's own og:site_name first, then the
     * SeedCatalog name for a known host (BOTI's shell names
     * itself "Home"; the seed is what the source must persist
     * as), then the bare host. Mirrors installLiveSource's
     * precedence (RepoManager): a seeded catalogue name beats
     * the bare host when the site's own pages don't name it
     * better.
     */
    private fun draftName(bookDoc: Document?, host: String): String =
        bookDoc?.let { LinkInference.siteName(it) }
            ?: SeedCatalog.nameFor(host)
            ?: host

    private fun badFileReason(error: AppError): String =
        (error as? AppError.BadFile)?.reason ?: ErrorText.of(error).message

    /**
     * v1.0.6 (W1/W2): the probe family's fetch stack for [host] —
     * a fresh probe client, wrapped in the escalating decorator
     * when a renderer is wired (null then, and [fetcher] is the
     * client itself: the probe behaves exactly as it did before
     * the browser view existed).
     */
    private data class ProbeStack(
        val client: ExtensionHttpClient,
        val escalating: EscalatingPageFetcher?
    ) {
        val fetcher: PageFetcher get() = escalating ?: client
    }

    /**
     * v1.5.7 (Scope E): the drive stack for a DECLARED config —
     * the stack a config's own test-drive runs on. A drive must
     * be able to open the hosts the config itself declares
     * ([DeclarativeConfig.extraDomains] — an API host) and must
     * replay the credentials the config declares, exactly as
     * the installed source's client will (the §10 item 1 rule
     * the harvest stack at the synthesis tier already follows).
     * Before this, the drive stacks named only the web host, so
     * a config whose legs live on a declared API host (the BOTI
     * lane's JSON recipe) was whitelist-blocked by its own
     * drive — the drive could never prove the road the saved
     * source would have taken happily. Configs declaring
     * neither extra domains nor credentials get a stack
     * identical to the one they always drove on.
     */
    private fun configDriveStack(
        host: String,
        config: DeclarativeConfig,
        forceRender: Boolean = false
    ): ProbeStack = probeStack(
        host,
        forceRender = forceRender,
        extraDomains = config.extraDomains,
        credentialBindings = {
            listOfNotNull(config.credentials?.headerBinding)
        },
        staticHeaders = {
            config.credentials?.staticHeaders ?: emptyList()
        }
    ) { config.needsRendering }

    private fun probeStack(
        host: String,
        forceRender: Boolean = false,
        // v1.0.8.1: the wait-for-content hint for renders
        // through this stack (a lane's declared selector).
        waitForSelector: () -> String? = { null },
        // v1.5.0 (A2): extra domains this stack may open —
        // the API hosts a harvest synthesis proved the site
        // itself calls (they join the source's declared
        // domains when the recipe saves).
        extraDomains: List<String> = emptyList(),
        // v1.5.2 (§10 item 1): the credentials of the config
        // being driven, replayed during the drive (see
        // HostFacades.clientFor).
        credentialBindings: () -> List<HeaderBinding> = { emptyList() },
        staticHeaders: () -> List<StaticHeaderBinding> = { emptyList() },
        // needsRendering stays LAST: three call sites pass it
        // as a trailing lambda.
        needsRendering: () -> Boolean = { false }
    ): ProbeStack {
        val limiter = RateLimiter(minIntervalMs = 0)
        val domains = listOf(host) + extraDomains
        val client = contextFactory.clientFor(
            sessionKey = ExtensionHttpClient.linkProbeSessionKey(host),
            label = host,
            permissions = ExtensionPermissions(domains = domains),
            rateLimiter = limiter,
            credentialBindings = credentialBindings,
            staticHeaders = staticHeaders
        )
        val escalating = contextFactory.escalatingFetcherOrNull(
            client = client,
            sessionKey = ExtensionHttpClient.linkProbeSessionKey(host),
            purpose = RenderPurpose.PROBE,
            needsRendering = needsRendering,
            permissions = { ExtensionPermissions(domains = domains) },
            rateLimiter = limiter,
            forceRender = forceRender,
            waitForSelector = waitForSelector
        )
        return ProbeStack(client, escalating)
    }

    /** A minimal context for probing: host HTTP through the probe
     * fetcher, host HTML, a throwaway in-memory store. */
    private fun probeContext(
        client: PageFetcher,
        label: String
    ): SourceContext {
        val memoryStore = object : HostStore {
            private val map = mutableMapOf<String, String>()
            override fun get(key: String): String? = map[key]
            override fun put(key: String, value: String) {
                map[key] = value
            }
            override fun remove(key: String) {
                map.remove(key)
            }
        }
        return object : SourceContext {
            override val http: app.xreader.extensionapi.HostHttp = HostHttpImpl(client)
            override val html: HostHtml = HostHtmlImpl()
            override val store: HostStore = memoryStore
            override val log: HostLog = HostLogImpl(label)
        }
    }

    companion object {
        /** Chapters sampled for readable text per drive (A3). */
        const val MAX_TEXT_SAMPLES = 3

        /**
         * v1.2.3: the plain-words outcome when a site's book
         * read fine but no page on it gave a readable book
         * list. Said at add time — never discovered later as a
         * saved-but-broken source.
         */
        const val CATALOGUE_MISSING_MESSAGE =
            "Xreader could read that book, but it couldn't find " +
                "the site's book list — the page that lists all " +
                "its books. A source without a book list would " +
                "open empty, so nothing was saved. If the site " +
                "has a page that lists its books (often called " +
                "Latest, Browse or Library), paste that page's " +
                "link instead."

        /** v1.2.3: the conventional listing paths the catalogue
         * hunt tries, most common first. */
        private val LISTING_PATHS = listOf(
            "/latest", "/popular", "/browse", "/library",
            "/catalog", "/ranking", "/novels", "/explore",
            "/new", "/books", "/series", "/catalogue"
        )

        /** Catalogue books a Repair sample pick may read
         * before falling back (v1.0.6). */
        const val MAX_SAMPLE_BOOKS = 3

        /** WS3 (class J): content images at or above this count
         * in a sampled chapter's content container make the
         * chapter image-dominant — a prose chapter carries a
         * frontispiece or two; a comic chapter carries a strip. */
        const val MIN_IMAGE_CHAPTER_IMAGES = 5

        /** WS3 (class J): picture tags in a chapter read's HTML. */
        private val IMG_TAG = Regex("(?i)<img[\\s>]")

        /** v1.0.6.2 (F5): listing items sampled per drive for
         * the list-shape judge. */
        const val LIST_SHAPE_SAMPLE = 8

        /** F5: a feed-post title opens with "name + relative
         * time" ("Monarch just now …", "Theonebeggar21 · 2h
         * ago …"). Anchored at the title's start. */
        private val RELATIVE_TIME_TITLE = Regex(
            "^\\S+\\s+(?:just now|\\d{1,3}\\s*[mhdw]\\s*ago|" +
                "\\d{1,3}\\s*(?:years?|months?)\\s+ago|yesterday|·)",
            RegexOption.IGNORE_CASE
        )

        /** v1.0.6.3 (P6): the looser sibling — feed furniture
         * ANYWHERE in the title ("· 2h", "just now" mid-string).
         * Only ever counted toward the ≥half threshold, and the
         * borderline band still earns a book-page proof, so a
         * novel honestly titled with a time word can't fail on
         * this alone. WS3 (class C): the patterns also cover
         * the long-form stamps announcement rails actually use
         * ("1 year ago", "3 months ago", "last week") — every
         * woopread sample title carried one and still judged
         * CLEAN before this widening. */
        private val RELATIVE_TIME_ANYWHERE = Regex(
            "(?:·\\s*\\d|\\bjust now\\b|\\b\\d{1,3}\\s*[mhdw]\\s+ago\\b|" +
                "\\b\\d{1,3}\\s*(?:years?|months?)\\s+ago\\b|" +
                "\\blast\\s+(?:year|month|week)\\b)",
            RegexOption.IGNORE_CASE
        )

        /** WS3 (class C): path segments that name a taxonomy or
         * feed section, never a book — a catalogue cluster whose
         * links mostly live under one of these is an index of
         * genres/announcements/releases, not of books. */
        private val NON_BOOK_SEGMENTS = setOf(
            "genre", "genres", "category", "categories",
            "tag", "tags", "announcement", "announcements",
            "news", "blog", "release", "releases"
        )

        /** WS3 (class D-ii): last path segments that name a
         * book's dedicated chapter-list page. */
        private val CHAPTERS_HOP_SEGMENTS = setOf(
            "chapters", "chapter-list", "all-chapters", "toc"
        )

        /** WS3 (class D-ii): link texts that name the whole
         * chapter list ("All Chapters", "Chapter List"). */
        private val CHAPTERS_HOP_TEXT = Regex(
            "(?i)(all chapters|chapter list|full chapter list)"
        )

        /** v1.0.6.3 (P6): first path segments that smell like a
         * book catalogue, for the home-page hop. */
        private val CATALOGUE_SEGMENTS = setOf(
            "novels", "novel", "books", "book", "catalog",
            "catalogue", "library", "series", "browse"
        )

        private val CATALOGUE_WORDS =
            listOf("novel", "book", "catalog", "library")

        /** v1.0.6.3 (P6): the home-page hop's target — the first
         * same-host link that smells like a catalogue: a first
         * path segment from the catalogue family, or link text
         * naming novels/books/a catalogue. Null when nothing
         * qualifies. Pure over the parsed page: unit-tested. */
        fun pickCatalogueLink(doc: Document, host: String): String? =
            pickCatalogueLinks(doc, host).firstOrNull()

        /** v1.2.4: EVERY catalogue-smelling same-host link on
         * the page, in page order, deduplicated — the hop
         * tries them in turn, because a site's first signpost
         * can be a dead end (a renamed or removed listing
         * page) while a later one is the real catalogue.
         * Pure over the parsed page. */
        fun pickCatalogueLinks(doc: Document, host: String): List<String> {
            val found = LinkedHashSet<String>()
            for (anchor in doc.select("a[href]")) {
                val href = anchor.absUrl("href")
                    .ifBlank { anchor.attr("href") }
                if (href.isBlank()) continue
                if (CookieParsing.hostOf(href) != host) continue
                val firstSegment = runCatching { URI(href).path }
                    .getOrNull()
                    ?.trim('/')
                    ?.split('/')
                    ?.firstOrNull()
                    ?.lowercase()
                    .orEmpty()
                if (firstSegment in CATALOGUE_SEGMENTS) {
                    found += href
                    continue
                }
                val text = anchor.text().trim().lowercase()
                if (CATALOGUE_WORDS.any { text.contains(it) }) {
                    found += href
                }
            }
            return found.toList()
        }

        /** v1.2.4: the root-paste catalogue descent's fetch
         * budget — every signpost on the page plus the
         * conventional listing paths would be up to ~17
         * fetches on a dead-end site; the descent stops after
         * this many and the probe gives its honest refusal. */
        const val MAX_CATALOGUE_HOPS = 8

        /** v1.0.7: are these "chapter rows" actually links to
         * other BOOK pages? True when at least 3 rows remain
         * after dropping any row that points at the book page
         * itself, and at least half of them share the book
         * URL's path SHAPE (same segment count, same leading
         * segments, final segment free) while containing NONE
         * of the book's identity segments — every segment
         * after the first (the collection word): the book's
         * slug and anything under it. The identity condition
         * is what keeps a pasted CHAPTER link safe: the book
         * URL is then …/<slug>/chapter-1 and its sibling
         * chapters still contain the slug, so they never judge
         * as furniture. (Gate fix 3: the first version of this
         * check protected only the LAST segment — for a
         * chapter link that is "chapter-1", not the slug, and
         * the guard misfired on exactly that case.)
         * Real chapter lists differ in shape
         * (…/book/<slug>/<id>, …/novel/<slug>/chapter-1,
         * /chapter/<id>) and never judge either. Book URLs
         * with fewer than two path segments are never judged —
         * not enough shape to tell. Pure: unit-tested. */
        fun chapterRowsAreBookPages(
            bookUrl: String,
            chapterUrls: List<String>
        ): Boolean {
            fun segmentsOf(url: String): List<String> =
                runCatching { URI(url).path }
                    .getOrNull()
                    ?.trim('/')
                    ?.split('/')
                    ?.filter { it.isNotBlank() }
                    ?: emptyList()
            fun comparable(url: String): String =
                url.substringBefore('#').trim().trimEnd('/')
                    .lowercase()
            val bookSegments = segmentsOf(bookUrl)
            if (bookSegments.size < 2) return false
            val identity = bookSegments.drop(1)
                .map { it.lowercase() }.toSet()
            val bookShape = bookSegments.dropLast(1).map { it.lowercase() }
            val rows = chapterUrls.filter {
                comparable(it) != comparable(bookUrl)
            }
            if (rows.size < 3) return false
            val bookShaped = rows.count { row ->
                val segs = segmentsOf(row)
                segs.size == bookSegments.size &&
                    segs.dropLast(1).map { it.lowercase() } == bookShape &&
                    segs.none { it.lowercase() in identity }
            }
            return bookShaped * 2 >= rows.size
        }

        /** v1.2.1 (Defect 1): are these listing titles
         * predominantly site-chrome labels — the site's own
         * navigation (Home / Explore / Rank / My Favorites /
         * Profile) read back as a "catalogue"? At least two
         * sampled titles and at least half must be chrome: a
         * real catalogue can hold a book honestly titled
         * "Home", but a menu is chrome through and through.
         * Pure: unit-tested. */
        fun titlesAreChromeNav(titles: List<String>): Boolean {
            if (titles.size < 2) return false
            val hits = titles.count { LinkInference.isChromeNavLabel(it) }
            return hits >= 2 && hits * 2 >= titles.size
        }

        /** v1.0.6: the plain-words failure when the CONNECTION
         * gave up mid-drive — the site is never blamed for a
         * slow link. */
        const val SLOW_CONNECTION_REASON =
            "The connection was too slow to finish checking this site. " +
                "Try again when your connection is better."

        /** v1.0.6.2 (F4): the honest refusal for a home/listing
         * page the probe couldn't learn a book from — it says
         * what was actually seen, and is never used for a
         * chapter link (that refusal keeps its own words). */
        const val HOME_PAGE_COPY =
            "That link opened the site's home page. Xreader looked for a book " +
                "there to learn from, but couldn't read one well enough to " +
                "build the source. Paste one book's page instead — the one " +
                "with the whole chapter list."

        /** WS3 (class H): the honest refusal for a page that is
         * neither a home/listing page nor a chapter-shaped link,
         * yet yielded no readable chapter list — a book page
         * whose list loads after the page opens, or whose shape
         * the learner can't cluster. It names what was looked
         * for and not found, and never calls the page a chapter. */
        const val NO_CHAPTER_LIST_COPY =
            "Xreader couldn't find a chapter list on that page. The list may " +
                "load after the page opens, or the page may use a layout the " +
                "automatic detector can't read. Paste the book's main page " +
                "(the one with the whole chapter list) instead."

        /** v1.0.6.1 (P1): characters stripped from a pasted
         * address before parsing — the whitespace/control range
         * plus the invisible Unicode marks a share sheet or a
         * notes app copies along (zero-width space U+200B
         * through the bidi marks U+200F, and the BOM U+FEFF).
         * trim() removes none of the invisible ones, and one
         * zero-width char inside the authority makes the URI
         * parser return a null host — a good address refused,
         * with nothing visible to blame. */
        private val INPUT_JUNK = Regex("[\\u0000-\\u0020\\u200B-\\u200F\\uFEFF]")

        /** v1.0.6.1 (P1): a full address token inside pasted
         * text ("Read this: https://…"). */
        private val URL_TOKEN =
            Regex("https?://[a-z0-9.-]+(?::[0-9]+)?(?:/\\S*)?", RegexOption.IGNORE_CASE)

        /** v1.0.6.1 (P1): a bare host token ("novelight.net" or
         * "novelight.net/book/x") — dot-separated labels ending
         * in a real-looking TLD, with an optional port/path. */
        private val BARE_DOMAIN_TOKEN =
            Regex(
                "[a-z0-9-]+(?:\\.[a-z0-9-]+)*\\.[a-z]{2,}(?::[0-9]+)?(?:/\\S*)?",
                RegexOption.IGNORE_CASE
            )

        /**
         * v1.0.6.1 (P1): accept an address the way people
         * actually copy it. The raw input is first stripped of
         * whitespace and invisible marks; then the first full
         * URL token in it wins (share text, notes, wrapped
         * pastes); else the first bare-domain token, given the
         * https scheme; else null. A clean input comes out
         * byte-identical to before — same trim, same scheme
         * prepend, same URI/host validation.
         */
        fun normaliseUrl(raw: String): String? {
            val cleaned = INPUT_JUNK.replace(raw, "")
            if (cleaned.isEmpty()) return null
            val candidate = URL_TOKEN.find(cleaned)?.value
                ?: BARE_DOMAIN_TOKEN.find(cleaned)?.value?.let { "https://$it" }
                ?: return null
            val uri = runCatching { URI(candidate) }.getOrNull() ?: return null
            if (uri.host.isNullOrBlank()) return null
            return candidate
        }

        /**
         * v1.0.6.1 (P1/P6): a refused input's fingerprint for
         * the diagnostic log — its RAW length and the invisible
         * or non-ASCII code points riding in it (control chars
         * and anything above plain ASCII), e.g.
         * "len=23, hidden=[U+200B]". A rejected string whose
         * length exceeds its visible length names the culprit
         * class immediately, where the refusal message alone
         * could not.
         */
        fun inputDiagnostics(raw: String): String {
            val hidden = raw.map { it.code }
                .filter { it < 0x20 || it == 0x7F || it > 0x7E }
                .distinct()
                .take(8)
            val base = "len=${raw.length}"
            if (hidden.isEmpty()) return base
            val points = hidden.joinToString(", ") {
                "U+" + String.format(java.util.Locale.ROOT, "%04X", it)
            }
            return "$base, hidden=[$points]"
        }

        /**
         * v1.0.6.1 (P4): does a sampled chapter's text read
         * like genuine prose? Deterministic and cheap: the
         * existing readable-length floor plus at least four
         * sentence-ending marks ('.', '?', '!', '"', '”') —
         * real story text punctuates; page boilerplate (nav
         * links, tag clouds, related-title lists) runs long
         * without ever ending a sentence.
         *
         * v1.0.6.2 (F5) calibration: the boundary was five
         * when the gate only guarded the lock-failed case.
         * Extending it to every candidate save put the app's
         * own genuine-prose shapes on the line — a real
         * four-sentence paragraph (the OddSite and novelight
         * fixture chapters) carries exactly four enders in
         * ~450 characters, while boilerplate carries none.
         * Four keeps both sides of that line.
         */
        fun isGenuineProse(text: String): Boolean {
            if (text.length < LinkInference.MIN_READABLE_CHARS) return false
            val enders = text.count {
                it == '.' || it == '?' || it == '!' || it == '"' || it == '”'
            }
            return enders >= 4
        }

        fun baseOf(url: String): String = runCatching {
            val uri = URI(url)
            "${uri.scheme}://${uri.host}" + if (uri.port > 0) ":${uri.port}" else ""
        }.getOrDefault(url)

        fun sourceIdFor(host: String, bookUrl: String): String {
            val slug = host.normaliseHost()
                .replace(Regex("[^a-z0-9]+"), "-").trim('-').take(30)
                .ifBlank { "site" }
            val hash = Hashes.sha256Hex(bookUrl).take(6)
            return "link-$slug-$hash"
        }
    }
}
