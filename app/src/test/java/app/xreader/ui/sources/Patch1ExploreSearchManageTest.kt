package app.xreader.ui.sources

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Patch 1 (owner, 2026-12-23): Explore search and Manage
 * contracts.
 *
 * Search: loading shows the instant search is tapped
 * (searched + searching together, before any source list
 * resolves), results stream in after, and blank / failure
 * endings speak plainly — never silent.
 *
 * Manage: one chip row (kind + showing) plus a Filters
 * door for language / from, whose label always shows how
 * many secondary filters are active.
 */
class Patch1ExploreSearchManageTest {

    @Test
    fun `search tap shows loading immediately`() {
        val started = GlobalSearchContract.started(
            GlobalSearchUiState(query = "sword")
        )
        assertTrue(started.searching)
        // The results page (with its loading line) is the
        // page from the tap — not after sources resolve.
        assertTrue(started.searched)
        assertTrue(started.groups.isEmpty())
        assertNull(started.notice)
    }

    @Test
    fun `blank search answers plainly instead of silence`() {
        val blank = GlobalSearchContract.blank(
            GlobalSearchUiState(query = "  ")
        )
        assertFalse(blank.searching)
        assertFalse(blank.searched)
        assertEquals(
            GlobalSearchContract.BLANK_NOTICE, blank.notice
        )
    }

    @Test
    fun `failed search ends with a plain failure line`() {
        val failed = GlobalSearchContract.failed(
            GlobalSearchContract.started(
                GlobalSearchUiState(query = "sword")
            )
        )
        assertFalse(failed.searching)
        assertTrue(failed.searched)
        assertEquals(
            GlobalSearchContract.FAILURE_NOTICE, failed.notice
        )
    }

    @Test
    fun `filters door label counts active secondary filters`() {
        assertEquals(
            "Filters",
            ManageFilterSummary.filtersLabel(ManageFilters())
        )
        assertEquals(
            "Filters · 1",
            ManageFilterSummary.filtersLabel(
                ManageFilters(language = LanguageFilter.EN)
            )
        )
        assertEquals(
            "Filters · 2",
            ManageFilterSummary.filtersLabel(
                ManageFilters(
                    language = LanguageFilter.KR,
                    origin = OriginFilter.REPO
                )
            )
        )
    }

    @Test
    fun `one row all chip means no kind or showing filter`() {
        assertTrue(
            ManageFilterSummary.isAllPrimary(ManageFilters())
        )
        assertFalse(
            ManageFilterSummary.isAllPrimary(
                ManageFilters(kind = KindFilter.NOVELS)
            )
        )
        assertFalse(
            ManageFilterSummary.isAllPrimary(
                ManageFilters(showing = ShowingFilter.HIDDEN)
            )
        )
        // Secondary filters do not disturb the All chip —
        // they are the Filters door's own count.
        assertTrue(
            ManageFilterSummary.isAllPrimary(
                ManageFilters(language = LanguageFilter.JP)
            )
        )
    }
}
