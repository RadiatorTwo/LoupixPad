package com.loupixdeck.pad.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.safeGestures
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.loupixdeck.pad.R
import com.loupixdeck.pad.deck.DeckState
import com.loupixdeck.pad.deck.DialState
import com.loupixdeck.pad.deck.LayerState
import com.loupixdeck.pad.deck.Pages

internal val EmptyKeyColor = Color(0xFF1A1A1A)
internal val KeyBorderColor = Color(0xFF3A3A3A)
private val BorderOnBackground = Color.White.copy(alpha = 0.25f)
private const val PRESSED_SCALE = 0.92f
private const val PRESSED_ALPHA = 0.7f
private const val SLIDE_MS = 180
private val IndicatorWidth = 280.dp

/** What the user does on the deck, and what is on the screen now. */
class DeckActions(
    val onKey: (index: Int, down: Boolean) -> Unit = { _, _ -> },
    val onShown: (batch: Long) -> Unit = {},
    val onTurn: (dial: Int, steps: Int) -> Unit = { _, _ -> },
    val onDialPress: (dial: Int) -> Unit = {},
    val onPage: (turn: Int) -> Unit = {},
    val onFrameShown: (number: Long) -> Unit = {},
    val onWake: () -> Unit = {},
)

/**
 * The keys, as large as the screen allows, the page indicator and the dials as bars. The background of
 * [layers] is behind all of it, its cover above. [display] is the size of the whole display. With a
 * [statusText], the deck is dimmed and takes no touches.
 */
@Composable
fun DeckScreen(
    state: DeckState<ImageBitmap>,
    layers: LayerState<ImageBitmap>,
    display: IntSize,
    modifier: Modifier = Modifier,
    actions: DeckActions = DeckActions(),
    statusText: String? = null,
) {
    LaunchedEffect(state.batch) {
        // The frame with the new keys is drawn right after this starts, so the next one comes after it.
        withFrameNanos {}
        actions.onShown(state.batch)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            // Without a connection the phone may go to sleep, as the host can be gone for the night.
            .then(if (statusText == null) Modifier.keepScreenOn() else Modifier),
    ) {
        BackgroundLayer(layers, display, actions.onFrameShown, Modifier.fillMaxSize())
        DeckControls(state, layers.hasBackground, actions)
        layers.cover?.let { cover ->
            FrameLayer(
                frame = cover,
                display = display,
                onFrameShown = actions.onFrameShown,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(actions) {
                        awaitEachGesture {
                            awaitFirstDown().consume()
                            actions.onWake()
                        }
                    },
            )
        }
        if (state.brightness == 0.0) {
            // The deck is switched off. This takes no touches, because some keys may still work.
            Box(Modifier.fillMaxSize().background(Color.Black))
        }
        if (statusText != null) StatusOverlay(statusText)
    }
}

/** Everything the user touches, inside the safe area. */
@Composable
private fun DeckControls(
    state: DeckState<ImageBitmap>,
    hasBackground: Boolean,
    actions: DeckActions,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier = modifier.fillMaxSize().safeDrawingPadding(),
        contentAlignment = Alignment.Center,
    ) {
        // A swipe up from the bottom edge belongs to the system, so the bars there keep clear of it.
        val gestureArea = if (state.dials.isNotEmpty() && maxWidth <= maxHeight) {
            WindowInsets.safeGestures.exclude(WindowInsets.safeDrawing).asPaddingValues().calculateBottomPadding()
        } else {
            0.dp
        }
        val parts = arrangeDeck(
            maxWidth.value,
            (maxHeight - gestureArea).value,
            state.columns,
            state.rows,
            state.dials.size,
        )
        val besideBars = maxWidth - parts.barWidth.dp * (parts.left + parts.right)
        val indicatorRoom = Modifier.size(minOf(IndicatorWidth, besideBars), INDICATOR_HEIGHT.dp)
        val bars: @Composable (IntRange) -> Unit = { dials ->
            for (dial in dials) {
                DialBar(
                    number = dial + 1,
                    state = state.dials[dial],
                    onTurn = { steps -> actions.onTurn(dial, steps) },
                    onPress = { actions.onDialPress(dial) },
                    modifier = Modifier.size(parts.barWidth.dp, parts.barHeight.dp),
                )
            }
        }
        Column(
            modifier = Modifier.padding(bottom = gestureArea),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                bars(0 until parts.left)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    KeyGrid(state, parts.keySize.dp, hasBackground, actions.onKey)
                    val pages = state.pages
                    if (pages != null) {
                        PageIndicator(pages, actions.onPage, indicatorRoom)
                    } else {
                        Spacer(indicatorRoom)
                    }
                }
                bars(parts.left until parts.left + parts.right)
            }
            Row { bars(0 until parts.below) }
        }
    }
}

/**
 * The keys. When the page changes, the old ones slide out and the new ones in. The touch areas stay where
 * they are and belong to the new page at once, because the host has already changed it.
 */
@Composable
private fun KeyGrid(
    state: DeckState<ImageBitmap>,
    keySize: Dp,
    hasBackground: Boolean,
    onKey: (index: Int, down: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pressed = remember(state.keys.size) { mutableStateListOf(*Array(state.keys.size) { false }) }
    // The one from before this was on the screen is over, for example after the phone was turned.
    val firstSlide = remember { state.slide }
    val slide = state.slide?.takeIf { it !== firstSlide }
    val progress = remember(slide) { Animatable(if (slide == null) 1f else 0f) }
    val isSliding by remember(progress) { derivedStateOf { progress.value < 1f } }
    LaunchedEffect(progress) { progress.animateTo(1f, tween(SLIDE_MS)) }

    Box(modifier.clipToBounds()) {
        if (slide != null && isSliding) {
            val out = Modifier.graphicsLayer { translationX = -slide.direction * progress.value * size.width }
            KeyRows(state.columns, state.rows, out) {
                KeyPicture(slide.from.getOrNull(it), keySize, hasBackground, isPressed = false)
            }
        }
        val direction = slide?.direction ?: 0
        val into = Modifier.graphicsLayer { translationX = direction * (1f - progress.value) * size.width }
        KeyRows(state.columns, state.rows, into) {
            KeyPicture(state.keys[it], keySize, hasBackground, pressed[it])
        }
        KeyRows(state.columns, state.rows) {
            KeyTouchArea(
                number = it + 1,
                size = keySize,
                onPress = { down ->
                    pressed[it] = down
                    onKey(it, down)
                },
            )
        }
    }
}

@Composable
private fun KeyRows(columns: Int, rows: Int, modifier: Modifier = Modifier, key: @Composable (index: Int) -> Unit) {
    Column(modifier) {
        for (row in 0 until rows) {
            Row {
                for (column in 0 until columns) key(row * columns + column)
            }
        }
    }
}

/** Covers keys and dials, so that they get no touches. */
@Composable
private fun StatusOverlay(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f))
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume() } },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Text(
            text = text,
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(16.dp)
                .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun KeyTouchArea(number: Int, size: Dp, onPress: (down: Boolean) -> Unit, modifier: Modifier = Modifier) {
    val currentOnPress by rememberUpdatedState(onPress)
    val description = stringResource(R.string.deck_key, number)
    Box(
        modifier = modifier
            .size(size)
            .semantics {
                role = Role.Button
                contentDescription = description
                onClick {
                    currentOnPress(true)
                    currentOnPress(false)
                    true
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val finger = awaitFirstDown(requireUnconsumed = false).id
                    currentOnPress(true)
                    try {
                        // Held until this finger lifts, also when it slips off the key.
                        do {
                            val change = awaitPointerEvent().changes.find { it.id == finger }
                        } while (change?.pressed == true)
                    } finally {
                        // Also when the screen goes away while the key is held.
                        currentOnPress(false)
                    }
                }
            },
    )
}

/** What a key looks like. On a background, only its content and a thin border are drawn. */
@Composable
private fun KeyPicture(
    image: ImageBitmap?,
    size: Dp,
    hasBackground: Boolean,
    isPressed: Boolean,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(size * 0.14f)
    Box(
        modifier = modifier
            .size(size)
            .padding(size * 0.03f)
            .graphicsLayer {
                val scale = if (isPressed) PRESSED_SCALE else 1f
                scaleX = scale
                scaleY = scale
                alpha = if (isPressed) PRESSED_ALPHA else 1f
            }
            .clip(shape)
            .background(if (hasBackground) Color.Transparent else EmptyKeyColor),
    ) {
        if (image != null) Image(image, contentDescription = null, modifier = Modifier.fillMaxSize())
        // On top of the image, so that a black key can be seen on the black screen.
        Box(Modifier.fillMaxSize().border(1.dp, if (hasBackground) BorderOnBackground else KeyBorderColor, shape))
    }
}

@Preview(widthDp = 400, heightDp = 800)
@Preview(widthDp = 800, heightDp = 400)
@Composable
private fun DeckScreenPreview() {
    DeckScreen(
        state = DeckState(
            columns = 4,
            rows = 3,
            keys = List(12) { null },
            dials = listOf(DialState("Volume", 0.6, "60%"), DialState("Zoom"), DialState("Light", 0.2, "20%")),
            pages = Pages(4, 1),
        ),
        layers = LayerState(),
        display = IntSize.Zero,
    )
}
