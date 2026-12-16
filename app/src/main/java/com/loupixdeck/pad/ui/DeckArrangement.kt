package com.loupixdeck.pad.ui

// Room for "100%" on one line.
private const val MIN_SIDE_BAR_WIDTH = 56f
private const val MAX_SIDE_BAR_WIDTH = 96f
private const val MAX_BOTTOM_BAR_WIDTH = 120f
private const val MIN_BAR_HEIGHT = 140f
private const val MAX_BAR_HEIGHT = 260f

/** Room for the page indicator below the keys, in dp. */
const val INDICATOR_HEIGHT = 48f

/**
 * Where the parts of the deck are, in dp. Keys are squares of [keySize]. There are [left] bars at the
 * left of them, [right] at the right and [below] in a row below.
 */
data class DeckArrangement(
    val keySize: Float,
    val left: Int,
    val right: Int,
    val below: Int,
    val barWidth: Float,
    val barHeight: Float,
)

/**
 * Places the keys and the bars of the dials on a screen. In landscape the bars are at the sides, where
 * the thumbs are, and in portrait below. The keys take what they can use, the bars the rest. Below the keys
 * there is always room for the page indicator, so that they never change their size because of it.
 */
fun arrangeDeck(width: Float, height: Float, columns: Int, rows: Int, dials: Int): DeckArrangement {
    val room = (height - INDICATOR_HEIGHT).coerceAtLeast(0f)
    if (dials == 0) return DeckArrangement(minOf(width / columns, room / rows), 0, 0, 0, 0f, 0f)

    if (width > height) {
        val keySize = minOf((width - dials * MIN_SIDE_BAR_WIDTH) / columns, room / rows).coerceAtLeast(0f)
        return DeckArrangement(
            keySize = keySize,
            left = (dials + 1) / 2,
            right = dials / 2,
            below = 0,
            barWidth = ((width - keySize * columns) / dials).coerceAtMost(MAX_SIDE_BAR_WIDTH),
            barHeight = height,
        )
    }

    val keySize = minOf(width / columns, (room - MIN_BAR_HEIGHT) / rows).coerceAtLeast(0f)
    return DeckArrangement(
        keySize = keySize,
        left = 0,
        right = 0,
        below = dials,
        barWidth = (width / dials).coerceAtMost(MAX_BOTTOM_BAR_WIDTH),
        barHeight = (room - keySize * rows).coerceAtMost(MAX_BAR_HEIGHT),
    )
}
