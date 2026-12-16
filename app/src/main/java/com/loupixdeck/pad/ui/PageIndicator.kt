package com.loupixdeck.pad.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.loupixdeck.pad.R
import com.loupixdeck.pad.deck.Pages
import kotlin.math.abs

private const val MAX_DOTS = 10
private val SwipeDistance = 24.dp

/**
 * Shows which page the deck is on. Tapping the right half or swiping to the left goes to the next page
 * ([onTurn] with 1), the other way round to the previous one (-1). The drawn part is smaller than the
 * one that takes touches.
 */
@Composable
fun PageIndicator(pages: Pages, onTurn: (Int) -> Unit, modifier: Modifier = Modifier) {
    val currentOnTurn by rememberUpdatedState(onTurn)
    val description = stringResource(R.string.deck_page, pages.current + 1, pages.count)
    val next = stringResource(R.string.deck_page_next)
    val previous = stringResource(R.string.deck_page_previous)
    Box(
        modifier = modifier
            .clearAndSetSemantics {
                contentDescription = description
                customActions = listOf(
                    CustomAccessibilityAction(next) {
                        currentOnTurn(1)
                        true
                    },
                    CustomAccessibilityAction(previous) {
                        currentOnTurn(-1)
                        true
                    },
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    while (true) {
                        val change = awaitPointerEvent().changes.find { it.id == down.id } ?: break
                        if (change.pressed) continue
                        // The system ends a gesture that it takes over with a consumed lift.
                        if (!change.isConsumed) {
                            val moved = change.position - down.position
                            pageTurn(moved.x, moved.y, down.position.x < size.width / 2, SwipeDistance.toPx())
                                ?.let { currentOnTurn(it) }
                        }
                        break
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IndicatorText("‹")
            if (pages.count > MAX_DOTS) {
                IndicatorText("${pages.current + 1} / ${pages.count}")
            } else {
                repeat(pages.count) { page ->
                    val color = if (page == pages.current) Color.White else Color.White.copy(alpha = 0.35f)
                    Box(Modifier.size(8.dp).background(color, CircleShape))
                }
            }
            IndicatorText("›")
        }
    }
}

/**
 * What a touch means that moved by [x] and [y] before it lifted: 1 for the next page, -1 for the previous
 * one. Null for one that went up or down, or not far enough for a swipe and too far for a tap.
 */
internal fun pageTurn(x: Float, y: Float, isLeftHalf: Boolean, swipeDistance: Float): Int? = when {
    abs(x) >= swipeDistance && abs(x) > abs(y) -> if (x < 0) 1 else -1
    abs(x) < swipeDistance / 2 && abs(y) < swipeDistance / 2 -> if (isLeftHalf) -1 else 1
    else -> null
}

@Composable
private fun IndicatorText(text: String, modifier: Modifier = Modifier) {
    Text(text = text, color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = modifier)
}

@Preview
@Composable
private fun PageIndicatorPreview() {
    PageIndicator(Pages(4, 1), onTurn = {}, modifier = Modifier.size(240.dp, 48.dp))
}
