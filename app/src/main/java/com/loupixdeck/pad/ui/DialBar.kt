package com.loupixdeck.pad.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.loupixdeck.pad.R
import com.loupixdeck.pad.deck.DialState
import com.loupixdeck.pad.deck.DialSwipe
import kotlin.math.abs

private val FillColor = Color(0xFF2F6DB5)
private val TouchedColor = Color.White.copy(alpha = 0.18f)
private val BarShape = RoundedCornerShape(16.dp)
private val StepSize = 14.dp

/**
 * A dial as a bar: swiping up or down anywhere on it turns it, a tap presses it. The fill is the value
 * the host reports; the finger never sets it directly.
 */
@Composable
fun DialBar(
    number: Int,
    state: DialState,
    onTurn: (steps: Int) -> Unit,
    onPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var touched by remember { mutableStateOf(false) }
    val currentOnTurn by rememberUpdatedState(onTurn)
    val currentOnPress by rememberUpdatedState(onPress)
    val name = state.label.ifBlank { stringResource(R.string.deck_dial, number) }
    val turnUp = stringResource(R.string.deck_dial_up)
    val turnDown = stringResource(R.string.deck_dial_down)
    Box(
        modifier = modifier
            .clearAndSetSemantics {
                role = Role.Button
                contentDescription = name
                state.text?.let { stateDescription = it }
                onClick {
                    currentOnPress()
                    true
                }
                customActions = listOf(
                    CustomAccessibilityAction(turnUp) {
                        currentOnTurn(1)
                        true
                    },
                    CustomAccessibilityAction(turnDown) {
                        currentOnTurn(-1)
                        true
                    },
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val slop = viewConfiguration.touchSlop
                    val swipe = DialSwipe(StepSize.toPx(), slop)
                    var y = down.position.y
                    var movedSideways = false
                    touched = true
                    try {
                        // Follows this finger until it lifts, also outside the bar.
                        while (true) {
                            val change = awaitPointerEvent().changes.find { it.id == down.id } ?: break
                            val steps = swipe.move(change.position.y - y)
                            y = change.position.y
                            if (abs(change.position.x - down.position.x) >= slop) movedSideways = true
                            if (steps != 0) currentOnTurn(steps)
                            if (!change.pressed) {
                                // The system ends a gesture that it takes over with a consumed lift.
                                if (swipe.isTap && !movedSideways && !change.isConsumed) currentOnPress()
                                break
                            }
                        }
                    } finally {
                        touched = false
                    }
                }
            }
            .padding(4.dp)
            .clip(BarShape)
            .background(EmptyKeyColor),
    ) {
        state.value?.let { value ->
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(value.toFloat())
                    .background(FillColor),
            )
        }
        BarText(state.text.orEmpty(), MaterialTheme.typography.titleMedium, Modifier.align(Alignment.Center))
        BarText(
            state.label,
            MaterialTheme.typography.labelMedium,
            Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
        )
        if (touched) Box(Modifier.fillMaxSize().background(TouchedColor))
        Box(Modifier.fillMaxSize().border(1.dp, KeyBorderColor, BarShape))
    }
}

@Composable
private fun BarText(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = Color.White,
        style = style,
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.fillMaxWidth().padding(horizontal = 2.dp),
    )
}

@Preview
@Composable
private fun DialBarPreview() {
    DialBar(1, DialState("Volume", 0.6, "60%"), onTurn = {}, onPress = {}, modifier = Modifier.size(80.dp, 240.dp))
}
