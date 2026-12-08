package app.xreader.ui.localreader

import android.app.Application
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * v1.5.8 (G6): justify + hyphenation settings — justify
 * defaults ON, both persist per book. (The Readium-submission
 * method was removed in the B4 cleanup, 2026-12-08: the
 * Readium preferences road was retired in OE-2.)
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class V158JustifyHyphensTest {

    private class FakeDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state
        override suspend fun updateData(
            transform: suspend (Preferences) -> Preferences
        ): Preferences {
            val updated = transform(state.value)
            state.value = updated
            return updated
        }
    }

    @Test
    fun `toggling persists per book`() = runTest {
        val store = FakeDataStore()
        val prefs = LocalReaderPrefs(store)
        prefs.saveEpub(4L, EpubBookSettings(justify = false, hyphens = false))
        val book4 = prefs.epubSettings(4L).first()
        assertFalse(book4.justify)
        assertFalse(book4.hyphens)
        // Another book is untouched (per-book scope).
        val book5 = prefs.epubSettings(5L).first()
        assertTrue(book5.justify)
        assertTrue(book5.hyphens)
    }
}
