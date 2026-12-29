package app.xreader.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class M3AdaptiveTest {

    @Test
    fun `adaptive layout tier matches Material 3 width breakpoints`() {
        assertEquals(AdaptiveLayoutTier.COMPACT, adaptiveLayoutTierFor(360))
        assertEquals(AdaptiveLayoutTier.COMPACT, adaptiveLayoutTierFor(599))
        assertEquals(AdaptiveLayoutTier.MEDIUM, adaptiveLayoutTierFor(600))
        assertEquals(AdaptiveLayoutTier.MEDIUM, adaptiveLayoutTierFor(839))
        assertEquals(AdaptiveLayoutTier.EXPANDED, adaptiveLayoutTierFor(840))
        assertEquals(AdaptiveLayoutTier.EXPANDED, adaptiveLayoutTierFor(1280))
    }

    @Test
    fun `segmented row is used only for 2 to 3 short labels`() {
        assertTrue(useSegmentedChoiceRow(listOf("Light", "Dark")))
        assertTrue(useSegmentedChoiceRow(listOf("Auto", "Novels", "Manga")))
        assertTrue(useSegmentedChoiceRow(listOf("Default", "L shaped", "Kindle")))
        assertFalse(useSegmentedChoiceRow(listOf("Only one")))
        assertFalse(useSegmentedChoiceRow(listOf("A", "B", "C", "D")))
        assertFalse(useSegmentedChoiceRow(listOf("Default", "L shaped", "Kindle", "Edge")))
        assertFalse(useSegmentedChoiceRow(listOf("Not inverted", "Inverted")))
        assertFalse(useSegmentedChoiceRow(listOf("Continue reading", "Library")))
    }
}
