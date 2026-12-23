package app.xreader.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import coil.request.ImageRequest

/**
 * Patch 3 performance pass: decode a poster/cover near the
 * size it is actually drawn at, never at the stored image's
 * full size. Several surfaces already carried private copies
 * of this for local files; this is the shared one, and it
 * also sizes URL covers (Explore catalogue, Details hero
 * fallback), which decoded full-size before. Pure size maths
 * below is unit-tested; behaviour (which image, crop, error
 * art) is unchanged everywhere it is used.
 */
object PosterDecodeSize {

    /** Pixel decode size for a [widthDp]×[heightDp] slot at
     * [density], or null when the slot is unknown/invalid —
     * the caller then loads the raw model exactly as before. */
    fun px(
        widthDp: Int,
        heightDp: Int,
        density: Float
    ): Pair<Int, Int>? {
        if (widthDp <= 0 || heightDp <= 0) return null
        if (!density.isFinite() || density <= 0f) return null
        return (widthDp * density).toInt().coerceAtLeast(1) to
            (heightDp * density).toInt().coerceAtLeast(1)
    }
}

@Composable
fun rememberSizedImage(
    model: Any?,
    widthDp: Int,
    heightDp: Int
): Any? {
    val context = LocalContext.current
    return remember(model, widthDp, heightDp) {
        val size = PosterDecodeSize.px(
            widthDp, heightDp,
            context.resources.displayMetrics.density
        )
        if (model == null || size == null) {
            model
        } else {
            ImageRequest.Builder(context)
                .data(model)
                .size(size.first, size.second)
                .build()
        }
    }
}
