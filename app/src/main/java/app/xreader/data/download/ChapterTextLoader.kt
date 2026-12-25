package app.xreader.data.download

import app.xreader.core.error.AppError
import app.xreader.core.error.AppResult
import app.xreader.core.error.ErrorText
import app.xreader.data.db.Chapter
import app.xreader.data.db.ChapterDao
import app.xreader.data.db.ChapterSourceMapDao
import app.xreader.data.extension.DiagnosticLog
import app.xreader.data.files.BookStorage
import app.xreader.domain.content.ChapterBlock
import app.xreader.domain.content.ChapterContent
import kotlinx.coroutines.CancellationException

/**
 * v1.0.6.2 (F9): THE chapter-text resolution — one path for the
 * reader and every AI feature, so a feature can never fail to see
 * a chapter the reader can display.
 *
 * Resolution order (the reader's own): the stored copy when the
 * chapter is on the phone; otherwise the live path — fetch the
 * chapter DIRECTLY through the same chapter-source machinery the
 * download engine drains with (the container's chapter-source
 * resolver: failover candidates in order, locks and login states
 * honoured identically), then persist the result as a READING
 * CACHE — the next read, by any feature, is local.
 *
 * v1.0.7.1 (the user's rule, 2026-10-30): reading online is NOT
 * downloading. This loader never touches the chapter's download
 * state: a read chapter does not show as downloaded, does not
 * count as downloaded, and a failed read marks nothing. The
 * READY state belongs to the download engine alone — the user
 * taps Download, the engine promotes a cached chapter instantly
 * (or fetches it), and only then is a chapter "downloaded".
 *
 * v1.0.6.2 (Gemini fix round, G1): the live path used to enqueue
 * through the download queue and poll the database for up to
 * three minutes. A paused queue (Downloads → Pause all) or a
 * busy one meant the reader waited out the whole poll and timed
 * out even though the source would have answered immediately.
 * The queue is for actual downloads only now; a live read never
 * rides it and never depends on its pause state. One attempt per
 * candidate, in order, no backoff — the reader offers Retry.
 */
class ChapterTextLoader(
    private val storage: BookStorage,
    private val resolver: ChapterSourceResolver,
    private val chapterDao: ChapterDao,
    private val sourceMapDao: ChapterSourceMapDao? = null,
    /** The engine's chapter-downloaded hook (the AI summary/lore
     * pipeline), fired after a live fetch persists — best effort,
     * exactly as the engine fires it. */
    private val onChapterDownloaded: suspend (bookId: Long, chapterId: Long) -> Unit =
        { _, _ -> }
) {

    sealed interface Outcome {
        /** The chapter's stored copy exists; [chapter] is the
         * refreshed row pointing at it. */
        data class Stored(val chapter: Chapter) : Outcome

        /** The live fetch failed; [detail] is the fetch's own
         * plain reason (e.g. it names a paid or locked chapter). */
        data class Failed(val detail: String) : Outcome

        /** Kept for API compatibility with the queue-polling era —
         * callers switch exhaustively over this type. The direct
         * fetch always resolves to Stored or Failed, so this is
         * no longer produced. */
        data object TimedOut : Outcome

        /**
         * v1.5.5 (§4): the chapter belongs to a local import
         * whose background completion job is still extracting
         * it. NOT an error: the reader shows the live
         * "Preparing chapter…" state and re-reads when the
         * chapter lands (the completion publishes through
         * ImportCompletionState's flow). Produced only while
         * the job is actually running — a finished job's
         * chapters resolve to Stored or Failed as always.
         */
        data object Preparing : Outcome
    }

    /** Ensures the chapter's text is stored on this device.
     * 1.9.16: the whole road runs on IO — reader callers
     * ride viewModelScope (Main), and the live fetch +
     * chapter-image pass + file writes must never put
     * network or disk work on the main thread. */
    suspend fun ensureStored(
        bookId: Long,
        chapter: Chapter
    ): Outcome = kotlinx.coroutines.withContext(
        kotlinx.coroutines.Dispatchers.IO
    ) {
        ensureStoredOnIo(bookId, chapter)
    }

    private suspend fun ensureStoredOnIo(
        bookId: Long,
        chapter: Chapter
    ): Outcome {
        // Refresh the row first (one cheap read): a copy may have
        // landed since the caller read it, and a stale row must
        // not trigger a second fetch of a stored chapter.
        val current = chapterDao.getById(chapter.id) ?: chapter
        // v1.5.5 (§4): a local import still being extracted —
        // the chapter's row exists (the file-first registration
        // created it) but its content is being written by the
        // completion job. Preparing, not a fetch failure: no
        // source candidates are consulted for a book whose text
        // is arriving from its own file.
        if (current.contentPath == null &&
            app.xreader.data.importer.ImportCompletionState
                .isPreparing(bookId, current.index)
        ) {
            return Outcome.Preparing
        }
        if (current.contentPath != null) {
            // v1.5.2 (§14.4): a stored body that fails the integrity
            // rule (a declared-lock / login-wall stub stored before
            // sign-in) is treated as NOT stored — it must not be
            // immortal. The re-fetch below runs when a session
            // exists; the stub file is replaced by the real body.
            val storedContent = storage.readChapterContent(bookId, current.id)
                .getOrNull()
            val stub = storedContent?.let {
                app.xreader.data.extension.ChapterServeGate
                    .loginWallRefusal(it.plainText())
            }
            if (stub == null) {
                // v1.5.5 (§4): the stored heading-only hollow —
                // a chapter the completed import job flagged as
                // under the prose floor (a title over pages whose
                // text couldn't be extracted) is NOT served as a
                // successfully-read empty chapter. Once the job
                // is DONE, it is labelled honestly instead. The
                // flag comes from the job's own record, so a
                // genuinely short divider chapter of any other
                // book is never mislabelled.
                val completion = app.xreader.data.importer
                    .ImportCompletionState.status(bookId)
                if (completion != null && !completion.running &&
                    current.index in completion.hollowChapterIndexes &&
                    storedContent != null && isHeadingOnly(storedContent)
                ) {
                    return Outcome.Failed(
                        "This chapter's text couldn't be extracted from the file."
                    )
                }
                return Outcome.Stored(current)
            }
            // Fall through to the live fetch; a success overwrites
            // the stub, a failure reports honestly (the stub is
            // never served as the chapter).
        }
        // The engine's own no-source wording (its processChapterItem
        // empty-candidates case): a chapter nothing can serve
        // fails with exactly this reason.
        var lastError: AppError =
            AppError.BadFile("no source is recorded for this chapter")
        for (source in resolver.candidatesFor(current)) {
            when (val fetched = source.fetcher.fetch(source.candidate)) {
                is FetchOutcome.Success -> {
                    // v1.5.2 fix (FIX-8c, §14.4): a freshly fetched
                    // stub (login-wall / preview shape) is REFUSED
                    // as a body — never stored, never counted. It
                    // falls through as a failure with the gate's
                    // own reason so no surface can render its count.
                    val stubReason = app.xreader.data.extension
                        .ChapterServeGate.loginWallRefusal(
                            fetched.content.plainText()
                        )
                    if (stubReason != null) {
                        lastError = AppError.BadFile(stubReason)
                        continue
                    }
                    val saved = storage.writeChapterContent(
                        bookId, current.id, fetched.content
                    )
                    if (saved is AppResult.Err) {
                        // A storage failure won't be fixed by
                        // another source — fail, as the engine does.
                        lastError = saved.error
                        break
                    }
                    val relativePath = (saved as AppResult.Ok).value
                    // v1.0.7.1: keep the text as a reading
                    // cache and preserve the row's download
                    // state exactly as it stands — re-read
                    // first: a real download may have landed
                    // while this fetch was in flight, and its
                    // READY (and its copy) wins.
                    val freshRow = chapterDao.getById(current.id)
                    if (freshRow?.contentPath != null) {
                        return Outcome.Stored(freshRow)
                    }
                    chapterDao.setContent(
                        current.id, relativePath, fetched.content.wordCount,
                        freshRow?.downloadState ?: current.downloadState
                    )
                    // v1.5.2 (§12.4): this loader is a READING path
                    // (incl. DownloadController.ensureStored and
                    // reader neighbour warm-up) — its bodies are
                    // AUTOMATIC cache, never user downloads. A row
                    // already stamped USER keeps its stamp.
                    if (freshRow?.bodyOrigin != BodyOrigin152.USER) {
                        chapterDao.setBodyOrigin(current.id, BodyOrigin152.AUTOMATIC)
                    }
                    try {
                        onChapterDownloaded(bookId, current.id)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (ignored: Exception) {
                        // Best effort — the engine's hook discipline.
                    }
                    if (source.candidate.mapId > 0) {
                        runCatching {
                            sourceMapDao?.markVerified(source.candidate.mapId)
                        }
                    }
                    val fresh = chapterDao.getById(current.id) ?: current
                    return Outcome.Stored(fresh)
                }
                is FetchOutcome.Failure -> lastError = fetched.error
            }
        }
        // v1.0.7.1: a failed READ marks nothing on the chapter
        // (FAILED belongs to downloads the user asked for);
        // the reason still joins the session's problem history
        // for the Copy-details flow.
        DiagnosticLog.record(
            "download", ErrorText.displayText(lastError),
            "chapter ${current.id} · book $bookId"
        )
        return Outcome.Failed(ErrorText.displayText(lastError))
    }

    /**
     * The chapter's content for a feature: the stored copy,
     * fetched live first when it isn't on the phone yet. Null
     * when the text honestly isn't available (a failed fetch, an
     * unreadable stored file).
     */
    suspend fun loadContent(bookId: Long, chapter: Chapter): ChapterContent? {
        val stored = when (val outcome = ensureStored(bookId, chapter)) {
            is Outcome.Stored -> outcome.chapter
            else -> return null
        }
        return storage.readChapterContent(bookId, stored.id).getOrNull()
    }

    /** The stored copy only — never fetches. */
    suspend fun storedContent(bookId: Long, chapterId: Long): ChapterContent? =
        storage.readChapterContent(bookId, chapterId).getOrNull()

    /** v1.5.5 (§4): a stored chapter with a heading (or nothing)
     * but no paragraph, no image and no page list — the hollow
     * shape the prose floor flags at import. */
    private fun isHeadingOnly(content: ChapterContent): Boolean =
        !content.isImageChapter &&
            content.blocks.none { it is ChapterBlock.Paragraph } &&
            content.blocks.none { it is ChapterBlock.Image }
}
