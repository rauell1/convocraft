package com.convocraft.app.ai

import com.convocraft.app.ai.ChatBubbleTagger.Side
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatBubbleTaggerTest {

    // A 1080 x 2400 portrait phone screenshot.
    private val w = 1080
    private val h = 2400

    private fun side(left: Float, right: Float, top: Float = 0.5f) = ChatBubbleTagger.classify(
        left = (left * w).toInt(),
        top = (top * h).toInt(),
        right = (right * w).toInt(),
        imageWidth = w,
        imageHeight = h,
    )

    @Test
    fun rightAlignedBubblesAreMine() {
        assertEquals(Side.ME, side(left = 0.70f, right = 0.93f))
        assertEquals(Side.ME, side(left = 0.35f, right = 0.92f))
    }

    @Test
    fun leftAlignedBubblesAreTheirs() {
        assertEquals(Side.THEM, side(left = 0.05f, right = 0.30f))
        assertEquals(Side.THEM, side(left = 0.05f, right = 0.78f))
        // Instagram style: their avatar pushes the text in from the edge.
        assertEquals(Side.THEM, side(left = 0.15f, right = 0.60f))
    }

    @Test
    fun wideTheirMessageIsNotMistakenForMine() {
        // Started at 18% and ran past 80%: the old rule tagged this [ME].
        assertEquals(Side.UNKNOWN, side(left = 0.18f, right = 0.82f))
        assertEquals(Side.UNKNOWN, side(left = 0.20f, right = 0.84f))
    }

    @Test
    fun centredTextIsUntagged() {
        // Date separators such as "Today 5:43 PM".
        assertEquals(Side.UNKNOWN, side(left = 0.40f, right = 0.60f))
    }

    @Test
    fun headerStatusBarAndMessageBoxAreUntagged() {
        assertEquals(Side.UNKNOWN, side(left = 0.05f, right = 0.15f, top = 0.01f))
        assertEquals(Side.UNKNOWN, side(left = 0.20f, right = 0.40f, top = 0.06f))
        assertEquals(Side.UNKNOWN, side(left = 0.05f, right = 0.50f, top = 0.95f))
    }

    @Test
    fun landscapeAndBadBoxesAreUntagged() {
        assertEquals(Side.UNKNOWN, ChatBubbleTagger.classify(50, 500, 300, imageWidth = 2400, imageHeight = 1080))
        assertEquals(Side.UNKNOWN, ChatBubbleTagger.classify(300, 900, 300, imageWidth = w, imageHeight = h))
        assertEquals(Side.UNKNOWN, ChatBubbleTagger.classify(10, 10, 20, imageWidth = 0, imageHeight = 0))
    }
}
