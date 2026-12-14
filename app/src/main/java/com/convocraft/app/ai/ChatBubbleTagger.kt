package com.convocraft.app.ai

/**
 * Decides whether a block of OCR text in a portrait chat screenshot is a message the user
 * sent ([ME], right aligned) or one they received ([THEM], left aligned).
 *
 * It only tags a block when the side is clear: the block must hug one edge and leave a
 * noticeably wider gap on the other. Wide blocks that span the screen, the status bar,
 * the chat header and the message box at the bottom stay untagged, because a wrong tag
 * makes the coach treat the other person's words as the user's (or the reverse).
 */
object ChatBubbleTagger {

    enum class Side(val prefix: String) {
        ME("[ME] "),
        THEM("[THEM] "),
        UNKNOWN(""),
    }

    /** Blocks starting above this share of the height are the status bar or chat header. */
    private const val HEADER_ZONE = 0.10f

    /** Blocks starting below this share of the height are the message box or keyboard. */
    private const val FOOTER_ZONE = 0.93f

    /** A sent bubble's text ends at least this far across the screen. */
    private const val ME_MIN_RIGHT = 0.80f

    /** A received bubble's text starts no further across than this (leaves room for an avatar). */
    private const val THEM_MAX_LEFT = 0.25f

    /** How much wider the gap on the far side must be than the gap on the near side. */
    private const val MIN_MARGIN_GAP = 0.10f

    fun classify(
        left: Int,
        top: Int,
        right: Int,
        imageWidth: Int,
        imageHeight: Int,
    ): Side {
        if (imageWidth <= 0 || imageHeight <= 0 || imageHeight <= imageWidth) return Side.UNKNOWN
        if (right <= left) return Side.UNKNOWN

        val topRatio = top.toFloat() / imageHeight
        if (topRatio < HEADER_ZONE || topRatio > FOOTER_ZONE) return Side.UNKNOWN

        val leftRatio = left.toFloat() / imageWidth
        val rightRatio = right.toFloat() / imageWidth
        val leftGap = leftRatio
        val rightGap = 1f - rightRatio

        return when {
            rightRatio >= ME_MIN_RIGHT && leftGap >= rightGap + MIN_MARGIN_GAP -> Side.ME
            leftRatio <= THEM_MAX_LEFT && rightGap >= leftGap + MIN_MARGIN_GAP -> Side.THEM
            else -> Side.UNKNOWN
        }
    }
}
