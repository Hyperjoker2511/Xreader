package app.xreader.komikku.viewer

/**
 * Pure memory & prefetch budgets for [DonorReaderView] and
 * [ReaderPageImageView]. On 2 GB RAM devices (`PerfTier.MINIMAL`)
 * smaller caches, tighter webtoon lookahead, and capped
 * split/rotate decodes prevent frame drops and OOM pressure
 * without degrading standard/high-RAM devices.
 */
object MangaPerfProfile {

    fun viewCacheSize(lowRam: Boolean): Int = if (lowRam) 2 else 4

    fun webtoonExtraLayoutSpacePx(heightPixels: Int, lowRam: Boolean): Int {
        val safeHeight = heightPixels.coerceAtLeast(1)
        return if (lowRam) {
            (safeHeight * 0.45f).toInt().coerceAtLeast(1)
        } else {
            safeHeight
        }
    }

    fun pagedInitialPrefetchCount(lowRam: Boolean): Int = if (lowRam) 1 else 3

    fun maxTransformDimPx(lowRam: Boolean): Int = if (lowRam) 2_048 else 3_072

    /** Largest power-of-two `inSampleSize` keeping the longest side
     * near or below [maxDimPx]. Always >= 1. */
    fun computeInSampleSize(width: Int, height: Int, maxDimPx: Int): Int {
        if (width <= 0 || height <= 0 || maxDimPx <= 0) return 1
        val maxSide = maxOf(width, height)
        var sample = 1
        while (maxSide / (sample * 2) >= maxDimPx) {
            sample *= 2
        }
        return if (maxSide / sample > maxDimPx && maxSide / (sample * 2) > 0) {
            sample * 2
        } else {
            sample
        }
    }
}
