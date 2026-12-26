package app.xreader.ui.reader

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.xreader.core.motion.SpringMotionEngine
import app.xreader.core.motion.toSpec
import app.xreader.ui.localreader.EpubPlateFilter
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Dimension
import coil.size.Size
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Full-screen illustration viewer: edge-to-edge pure black canvas,
 * crisp 2560px decode from open (zero mid-pinch reload flash),
 * buttery 1×–5× pinch-zoom anchored at finger centroid,
 * double-tap 1× ↔ 2.5×, single-tap to toggle translucent chrome,
 * and proper aspect-aware pan bounds.
 */
@Composable
fun CorePlateViewer(
    file: File,
    filter: EpubPlateFilter,
    onDismiss: () -> Unit,
    caption: String? = null
) {
    BackHandler(onBack = onDismiss)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showChrome by remember { mutableStateOf(true) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var imageAspect by remember { mutableStateOf<Float?>(null) }
    var zoomState by remember { mutableStateOf(ZoomState()) }
    var animJob by remember { mutableStateOf<Job?>(null) }

    val request = remember(context, file) {
        ImageRequest.Builder(context)
            .data(file)
            .size(Size(Dimension.Pixels(2560), Dimension.Undefined))
            .crossfade(false)
            .build()
    }

    fun clampPlate(state: ZoomState): ZoomState {
        val scale = state.scale.coerceIn(1f, 5f)
        if (scale <= 1.001f) return ZoomState(1f, 0f, 0f)
        val cw = containerSize.width.toFloat()
        val ch = containerSize.height.toFloat()
        if (cw <= 0f || ch <= 0f) return ZoomState(scale, state.offsetX, state.offsetY)
        val aspect = imageAspect ?: (cw / ch)
        val containerAspect = cw / ch
        val fittedW = if (aspect > containerAspect) cw else ch * aspect
        val fittedH = if (aspect > containerAspect) cw / aspect else ch
        val maxX = ((fittedW * scale - cw) / 2f).coerceAtLeast(0f)
        val maxY = ((fittedH * scale - ch) / 2f).coerceAtLeast(0f)
        return ZoomState(
            scale = scale,
            offsetX = state.offsetX.coerceIn(-maxX, maxX),
            offsetY = state.offsetY.coerceIn(-maxY, maxY)
        )
    }

    fun animateTo(target: ZoomState) {
        val clamped = clampPlate(target)
        val start = zoomState
        animJob?.cancel()
        animJob = scope.launch {
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = SpringMotionEngine.PageAssist.toSpec<Float>()
            ) { f, _ ->
                zoomState = ZoomState(
                    scale = start.scale + (clamped.scale - start.scale) * f,
                    offsetX = start.offsetX + (clamped.offsetX - start.offsetX) * f,
                    offsetY = start.offsetY + (clamped.offsetY - start.offsetY) * f
                )
            }
            zoomState = clamped
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clipToBounds()
            .onSizeChanged { containerSize = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { showChrome = !showChrome },
                    onDoubleTap = { tap ->
                        if (zoomState.isZoomedIn) {
                            animateTo(ZoomState(1f, 0f, 0f))
                        } else {
                            val cw = containerSize.width.toFloat()
                            val ch = containerSize.height.toFloat()
                            val targetScale = 2.5f
                            val ratio = targetScale / zoomState.scale
                            val cx = cw / 2f
                            val cy = ch / 2f
                            val nx = tap.x - cx - (tap.x - cx - zoomState.offsetX) * ratio
                            val ny = tap.y - cy - (tap.y - cy - zoomState.offsetY) * ratio
                            animateTo(ZoomState(targetScale, nx, ny))
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    animJob?.cancel()
                    val current = zoomState
                    val cw = containerSize.width.toFloat()
                    val ch = containerSize.height.toFloat()
                    if (cw <= 0f || ch <= 0f) return@detectTransformGestures
                    val newScale = (current.scale * zoom).coerceIn(1f, 5f)
                    val ratio = if (current.scale > 0f) newScale / current.scale else 1f
                    val cx = cw / 2f
                    val cy = ch / 2f
                    val nx = centroid.x + pan.x - cx - (centroid.x - cx - current.offsetX) * ratio
                    val ny = centroid.y + pan.y - cy - (centroid.y - cy - current.offsetY) * ratio
                    zoomState = clampPlate(ZoomState(newScale, nx, ny))
                }
            }
    ) {
        AsyncImage(
            model = request,
            contentDescription = caption,
            contentScale = ContentScale.Fit,
            colorFilter = filter.toColorFilter(),
            onSuccess = { success ->
                val s = success.painter.intrinsicSize
                if (s.width > 0f && s.height > 0f && s.width.isFinite() && s.height.isFinite()) {
                    imageAspect = s.width / s.height
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = zoomState.scale
                    scaleY = zoomState.scale
                    translationX = zoomState.offsetX
                    translationY = zoomState.offsetY
                }
        )

        AnimatedVisibility(
            visible = showChrome,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.56f))
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }
                Text(
                    caption ?: "Illustration",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (zoomState.isZoomedIn) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.16f))
                            .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(50))
                            .clickable { animateTo(ZoomState(1f, 0f, 0f)) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Filled.Refresh,
                            contentDescription = "Reset zoom",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            "%.1f×".format(zoomState.scale),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Close",
                        tint = Color.White
                    )
                }
            }
        }
    }
}

/** The stored plate filter as a Compose colour filter:
 * ORIGINAL is no filter; DARKEN dims to 80%; INVERT is the
 * photographic negative (the same -1/255 matrix family the
 * manga colour filters use). Pure, so the mapping is
 * pinnable without a composition. */
fun EpubPlateFilter.toColorFilter(): ColorFilter? = when (this) {
    EpubPlateFilter.ORIGINAL -> null
    EpubPlateFilter.DARKEN -> ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                0.8f, 0f, 0f, 0f, 0f,
                0f, 0.8f, 0f, 0f, 0f,
                0f, 0f, 0.8f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        )
    )
    EpubPlateFilter.INVERT -> ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f
            )
        )
    )
}
