package app.xreader.ui.book

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Patch 1 (owner, 2026-12-23): Details theme loads FIRST,
 * then Details opens directly in the novel theme. Cache hit
 * opens themed at once; a new novel waits a small bounded
 * moment; past the bound it opens plain and the late theme
 * is cached only — never a second paint over the open page.
 */
class DetailThemeGateTest {

    @Test
    fun `cache hit opens themed with no wait`() {
        assertEquals(
            DetailThemeGate.Decision.OPEN_THEMED,
            DetailThemeGate.decide(
                cacheHit = true, resolved = false, waitedMs = 0
            )
        )
    }

    @Test
    fun `resolved within the wait opens themed`() {
        assertEquals(
            DetailThemeGate.Decision.OPEN_THEMED,
            DetailThemeGate.decide(
                cacheHit = false, resolved = true, waitedMs = 120
            )
        )
    }

    @Test
    fun `new novel waits only the small bound`() {
        assertEquals(
            DetailThemeGate.Decision.WAIT,
            DetailThemeGate.decide(
                cacheHit = false, resolved = false, waitedMs = 0
            )
        )
        assertEquals(
            DetailThemeGate.Decision.WAIT,
            DetailThemeGate.decide(
                cacheHit = false,
                resolved = false,
                waitedMs = DetailThemeGate.WAIT_MS - 1
            )
        )
        // The wait stays small — a tap, not a loading screen.
        assertTrue(DetailThemeGate.WAIT_MS in 1..1_000)
    }

    @Test
    fun `timeout opens plain instead of waiting forever`() {
        assertEquals(
            DetailThemeGate.Decision.OPEN_PLAIN,
            DetailThemeGate.decide(
                cacheHit = false,
                resolved = false,
                waitedMs = DetailThemeGate.WAIT_MS
            )
        )
    }

    @Test
    fun `late theme never repaints a plain open`() {
        // Cached for next time, frozen for this opening.
        assertFalse(DetailThemeGate.applyLateResult(openedPlain = true))
        assertTrue(DetailThemeGate.applyLateResult(openedPlain = false))
    }
}
