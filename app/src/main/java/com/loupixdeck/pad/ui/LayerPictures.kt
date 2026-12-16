package com.loupixdeck.pad.ui

import android.content.Context
import android.graphics.Point
import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.loupixdeck.pad.deck.LayerFrame
import com.loupixdeck.pad.deck.LayerState
import com.loupixdeck.pad.deck.Wallpaper

private const val FADE_MS = 200

/** The wallpaper, or the moving content in its place. [display] is the size of the whole display. */
@Composable
fun BackgroundLayer(
    state: LayerState<ImageBitmap>,
    display: IntSize,
    onFrameShown: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val frame = state.background
    if (frame == null) {
        FadingWallpaper(state.wallpaper, display, modifier)
    } else {
        FrameLayer(frame, display, onFrameShown, modifier)
    }
}

/** A frame of moving content on the whole display. */
@Composable
fun FrameLayer(
    frame: LayerFrame<ImageBitmap>,
    display: IntSize,
    onFrameShown: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(frame.number) {
        // It is drawn right after this. Waiting for that, as with the keys, would cost a whole display
        // frame for each one, because the host sends the next only after the answer.
        onFrameShown(frame.number)
    }
    Canvas(modifier) { drawCovering(frame.image, display) }
}

@Composable
private fun FadingWallpaper(wallpaper: Wallpaper<ImageBitmap>?, display: IntSize, modifier: Modifier = Modifier) {
    // The new one fades in over the old one. Fading both would let the black behind them through.
    var below by remember { mutableStateOf(wallpaper?.image) }
    var top by remember { mutableStateOf(wallpaper?.image) }
    val alpha = remember { Animatable(1f) }
    LaunchedEffect(wallpaper?.id) {
        val next = wallpaper?.image
        if (next === top) return@LaunchedEffect
        // Turning the phone changes the shape, and then the old one fits nowhere.
        val fades = next == null || top?.let { it.width == next.width } != false
        below = if (fades) top else null
        alpha.snapTo(if (fades) 0f else 1f)
        top = next
        alpha.animateTo(1f, tween(FADE_MS))
        below = null
    }
    Canvas(modifier) {
        // Without a new one, the old one fades out.
        below?.let { drawCovering(it, display, if (top == null) 1f - alpha.value else 1f) }
        top?.let { drawCovering(it, display, alpha.value) }
    }
}

/** Draws [image] so that it covers the whole [display], of which the window may show only the middle. */
private fun DrawScope.drawCovering(image: ImageBitmap, display: IntSize, alpha: Float = 1f) {
    val (offset, drawn) = coveringRect(
        IntSize(image.width, image.height),
        display.takeIf { it.width >= size.width && it.height >= size.height } ?: IntSize(size.width.toInt(), size.height.toInt()),
        IntSize(size.width.toInt(), size.height.toInt()),
    )
    drawImage(image, dstOffset = offset, dstSize = drawn, alpha = alpha)
}

/** Where a picture goes in a [window] so that it covers a [display] with the same centre. One with the
 * size of the display is neither scaled nor moved by parts of a pixel. */
internal fun coveringRect(image: IntSize, display: IntSize, window: IntSize): Pair<IntOffset, IntSize> {
    val drawn = if (image == display) {
        image
    } else {
        val scale = maxOf(display.width / image.width.toFloat(), display.height / image.height.toFloat())
        IntSize(
            kotlin.math.ceil(image.width * scale).toInt(),
            kotlin.math.ceil(image.height * scale).toInt(),
        )
    }
    return IntOffset((window.width - drawn.width) / 2, (window.height - drawn.height) / 2) to drawn
}

/** The size of the whole display in its current orientation, also when the app has only a part of it. */
@Composable
fun rememberDisplaySize(): IntSize {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(configuration) { context.displaySize() }
}

private fun Context.displaySize(): IntSize {
    val manager = getSystemService(WindowManager::class.java)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val bounds = manager.maximumWindowMetrics.bounds
        return IntSize(bounds.width(), bounds.height())
    }
    val size = Point()
    @Suppress("DEPRECATION")
    manager.defaultDisplay.getRealSize(size)
    return IntSize(size.x, size.y)
}
