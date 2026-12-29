package app.xreader.komikku.viewer

import org.junit.Assert.assertEquals
import org.junit.Test

class MangaPerfProfileTest {

    @Test
    fun `low RAM tier cuts cache prefetch and webtoon lookahead safely`() {
        assertEquals(2, MangaPerfProfile.viewCacheSize(lowRam = true))
        assertEquals(4, MangaPerfProfile.viewCacheSize(lowRam = false))

        assertEquals(1, MangaPerfProfile.pagedInitialPrefetchCount(lowRam = true))
        assertEquals(3, MangaPerfProfile.pagedInitialPrefetchCount(lowRam = false))

        assertEquals(900, MangaPerfProfile.webtoonExtraLayoutSpacePx(2000, lowRam = true))
        assertEquals(2000, MangaPerfProfile.webtoonExtraLayoutSpacePx(2000, lowRam = false))
    }

    @Test
    fun `computeInSampleSize caps huge spreads to target dimension`() {
        assertEquals(1, MangaPerfProfile.computeInSampleSize(1200, 1800, 2048))
        assertEquals(2, MangaPerfProfile.computeInSampleSize(3800, 2400, 2048))
        assertEquals(4, MangaPerfProfile.computeInSampleSize(6000, 4000, 2048))
        assertEquals(1, MangaPerfProfile.computeInSampleSize(0, 0, 2048))
    }
}
