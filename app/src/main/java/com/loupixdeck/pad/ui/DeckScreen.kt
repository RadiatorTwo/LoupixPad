package com.loupixdeck.pad.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.unit.dp
import com.loupixdeck.pad.R
import com.loupixdeck.pad.deck.DeckState
import com.loupixdeck.pad.deck.DialState

internal val EmptyKeyColor = Color(0xFF1A1A1A)
internal val KeyBorderColor = Color(0xFF3A3A3A)
private const val PRESSED_SCALE = 0.92f
private const val PRESSED_ALPHA = 0.7f

/**
 * The keys, as large as the screen allows, and the dials as bars. [onShown] gets the batch that is on
 * the screen now. With a [statusText], keys and dials are dimmed and take no touches.
 */
@Composable
fun DeckScreen(
    state: DeckState<ImageBitmap>,
    onKey: (index: Int, down: Boolean) -> Unit,
    onShown: (batch: Long) -> Unit,
    onTurn: (dial: Int, steps: Int) -> Unit,
    onDialPress: (dial: Int) -> Unit,
    modifier: Modifier = Modifier,
    statusText: String? = null,
) {
    LaunchedEffect(state.batch) {
        // The frame with the new keys is drawn right after this starts, so the next one comes after it.
        withFrameNanos {}
        onShown(state.batch)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            // Without a connection the phone may go to sleep, as the host can be gone for the night.
            .then(if (statusText == null) Modifier.keepScreenOn() else Modifier)
            .safeDrawingPadding(),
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
        val bars: @Composable (IntRange) -> Unit = { dials ->
            for (dial in dials) {
                DialBar(
                    number = dial + 1,
                    state = state.dials[dial],
                    onTurn = { steps -> onTurn(dial, steps) },
                    onPress = { onDialPress(dial) },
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
                KeyGrid(state, parts.keySize.dp, onKey)
                bars(parts.left until parts.left + parts.right)
            }
            Row { bars(0 until parts.below) }
        }
        if (state.brightness == 0.0) {
            // The deck is switched off. This takes no touches, because some keys may still work.
            Box(Modifier.fillMaxSize().background(Color.Black))
        }
        if (statusText != null) StatusOverlay(statusText)
    }
}

@Composable
private fun KeyGrid(
    state: DeckState<ImageBitmap>,
    keySize: Dp,
    onKey: (index: Int, down: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        for (row in 0 until state.rows) {
            Row {
                for (column in 0 until state.columns) {
                    val index = row * state.columns + column
                    DeckKey(
                        number = index + 1,
                        image = state.keys[index],
                        size = keySize,
                        onPress = { down -> onKey(index, down) },
                    )
                }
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
private fun DeckKey(
    number: Int,
    image: ImageBitmap?,
    size: Dp,
    onPress: (down: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var pressed by remember { mutableStateOf(false) }
    val currentOnPress by rememberUpdatedState(onPress)
    val shape = RoundedCornerShape(size * 0.14f)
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
                    pressed = true
                    currentOnPress(true)
                    try {
                        // Held until this finger lifts, also when it slips off the key.
                        do {
                            val change = awaitPointerEvent().changes.find { it.id == finger }
                        } while (change?.pressed == true)
                    } finally {
                        // Also when the screen goes away while the key is held.
                        pressed = false
                        currentOnPress(false)
                    }
                }
            }
            .padding(size * 0.03f)
            .graphicsLayer {
                val scale = if (pressed) PRESSED_SCALE else 1f
                scaleX = scale
                scaleY = scale
                alpha = if (pressed) PRESSED_ALPHA else 1f
            }
            .clip(shape)
            .background(EmptyKeyColor),
    ) {
        if (image != null) Image(image, contentDescription = null, modifier = Modifier.fillMaxSize())
        // On top of the image, so that a black key can be seen on the black screen.
        Box(Modifier.fillMaxSize().border(1.dp, KeyBorderColor, shape))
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
        ),
        onKey = { _, _ -> },
        onShown = {},
        onTurn = { _, _ -> },
        onDialPress = {},
    )
}
