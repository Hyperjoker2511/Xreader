package app.xreader.ui.more

import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchIndexTest {

    @Test
    fun `search finds settings by title and synonyms`() {
        val tapMatches = SettingsSearchIndex.search("tap zones")
        assertTrue(tapMatches.any { it.doorId == "manga" })

        val darkMatches = SettingsSearchIndex.search("dark mode")
        assertTrue(darkMatches.any { it.doorId == "accessibility" })

        val sizeMatches = SettingsSearchIndex.search("scale")
        assertTrue(sizeMatches.any { it.doorId == "accessibility" })

        val lagMatches = SettingsSearchIndex.search("lag")
        assertTrue(lagMatches.any { it.doorId == "performance" })
    }

    @Test
    fun `blank query returns empty list`() {
        assertTrue(SettingsSearchIndex.search("   ").isEmpty())
    }
}
