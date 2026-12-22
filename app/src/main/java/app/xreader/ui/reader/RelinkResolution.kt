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

// Code map: Re-link ladder resolution, split verbatim from ReaderViewModel.kt. Owns: picking the target chapter after a refresh (stable id, number, title, position). Must never break: the sifted order, pinned by tests.

/**
 * v1.5.1 (item 4): how the re-link ladder resolves its
 * target against the REFRESHED chapter list — pure, so the
 * resolution is pinned by tests. The order is the sifted
 * rule (ChatGPT review, adopted): exact stable chapter ID
 * first (the canonical key of the chapter's own remote id —
 * position is NOT stable across a refresh: releases rebind
 * and lists re-sort), then canonical chapter number, then
 * an exact title match, then position, and only then the
 * identity-first chapter (number 1) — the Start Reading
 * target when the stored list was empty and neither
 * identity nor number meant anything yet.
 */
internal object RelinkResolution {

    fun pick(
        display: List<Chapter>,
        index: Int,
        intendedKey: String? = null,
        intendedNumber: Float? = null,
        intendedTitle: String? = null
    ): Chapter? {
        if (intendedKey != null) {
            display.firstOrNull { chapter ->
                app.xreader.data.extension.ChapterIdentity
                    .canonicalKey(chapter.remoteId ?: "") == intendedKey
            }?.let { return it }
        }
        val number = intendedNumber ?: (index + 1).toFloat()
        display.firstOrNull { chapter ->
            app.xreader.domain.reader.ChapterDisplayOrder
                .numberOf(chapter) == number
        }?.let { return it }
        if (intendedTitle != null) {
            display.firstOrNull { chapter ->
                chapter.title.equals(intendedTitle, ignoreCase = true)
            }?.let { return it }
        }
        return display.getOrNull(index)
            ?: display.firstOrNull { chapter ->
                app.xreader.domain.reader.ChapterDisplayOrder
                    .numberOf(chapter) == 1f
            }
    }
}
