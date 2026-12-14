package com.convocraft.app.data.stats

import com.convocraft.app.ai.NvidiaApiException
import com.convocraft.app.data.db.ModelRunEntity
import com.convocraft.app.data.db.ReplyFeedbackEntity
import com.convocraft.app.data.stats.ModelUsageTracker.Outcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class ModelStatsCalculatorTest {

    private val today = LocalDate.of(2026, 12, 14)
    private val noon = today.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli() + 12 * 3_600_000L
    private var n = 0

    private fun run(model: String, turn: String, outcome: Outcome = Outcome.SUCCESS, latency: Long = 1000, attempt: String = "primary", at: Long = noon) =
        ModelRunEntity(id = "r${n++}", model = model, mode = "m", attempt = attempt, isMultimodal = false, outcome = outcome.id, latencyMs = latency, turnId = turn, createdAt = at)

    private fun fb(model: String, turn: String, index: Int, rating: Int = 0, copied: Boolean = false, edited: Boolean = false) =
        ReplyFeedbackEntity(id = "${turn}_$index", turnId = turn, optionIndex = index, model = model, mode = "m", rating = rating, copied = copied, edited = edited)

    @Test
    fun countsTurnsFallbacksAndLatency() {
        val runs = listOf(
            run("a", "t1", latency = 1000),
            run("a", "t2", Outcome.TIMEOUT, latency = 30_000),
            run("b", "t2", latency = 3000, attempt = "fallback"),
            run("a", "t3", latency = 2000),
            run("a", "t4", Outcome.RATE_LIMITED),
        )
        val r = ModelStatsCalculator.compute(runs, emptyList(), listOf("b", "a"), ZoneOffset.UTC, days = 7, today = today)
        assertEquals(listOf("b", "a"), r.models.map { it.model })
        assertEquals(4, r.totals.requestedTurns)
        assertEquals(3, r.totals.answeredTurns)
        assertEquals(1, r.totals.fallbackTurns)
        assertEquals(2000L, r.totals.medianLatencyMs)
        val a = r.models.first { it.model == "a" }
        assertEquals(4, a.attempts)
        assertEquals(2, a.answers)
        assertEquals(mapOf(Outcome.TIMEOUT to 1, Outcome.RATE_LIMITED to 1), a.failures)
        assertEquals(1500L, a.medianLatencyMs)
        assertEquals(7, r.daily.size)
        assertEquals(mapOf("a" to 2, "b" to 1), r.daily.last().answersByModel)
    }

    @Test
    fun highlightsNeedEnoughEvidence() {
        val runs = (1..3).map { run("a", "t$it") } + run("b", "u1", latency = 10)
        val feedback = listOf(fb("a", "t1", 0, rating = 1), fb("a", "t2", 0, rating = 1), fb("a", "t3", 0, rating = -1), fb("b", "u1", 0, rating = 1))
        val r = ModelStatsCalculator.compute(runs, feedback, emptyList(), ZoneOffset.UTC, today = today)
        assertEquals("a", r.highlights.mostUsed)
        assertEquals("a", r.highlights.mostLiked) // b has one rating only
        assertEquals("a", r.highlights.fastest) // b has one answer only
        assertNull(r.highlights.mostReliable) // nobody has 5 attempts
    }

    @Test
    fun usedAndEditedRates() {
        val runs = listOf(run("a", "t1"), run("a", "t2"))
        val feedback = listOf(fb("a", "t1", 0, copied = true), fb("a", "t1", 1, copied = true, edited = true))
        val a = ModelStatsCalculator.compute(runs, feedback, emptyList(), ZoneOffset.UTC, today = today).models.single()
        assertEquals(0.5, a.useRate!!, 1e-9)
        assertEquals(0.5, a.editRate!!, 1e-9)
    }

    @Test
    fun emptyInputIsEmptyReport() {
        val r = ModelStatsCalculator.compute(emptyList(), emptyList(), listOf("a"), ZoneOffset.UTC, today = today)
        assertTrue(r.isEmpty)
        assertTrue(r.models.isEmpty())
    }

    @Test
    fun percentileInterpolates() {
        assertEquals(15L, ModelStatsCalculator.percentile(listOf(10, 20), 0.5))
        assertEquals(19L, ModelStatsCalculator.percentile(listOf(10, 20), 0.9))
        assertNull(ModelStatsCalculator.percentile(emptyList(), 0.5))
    }

    @Test
    fun outcomesFromErrors() {
        assertEquals(Outcome.SCRAMBLED, Outcome.of(NvidiaApiException(200, "bad json", isScrambled = true)))
        assertEquals(Outcome.RATE_LIMITED, Outcome.of(NvidiaApiException(429, "slow down")))
        assertEquals(Outcome.SERVER, Outcome.of(NvidiaApiException(503, "down")))
        assertEquals(Outcome.REJECTED, Outcome.of(NvidiaApiException(404, "no such model")))
        assertEquals(Outcome.TIMEOUT, Outcome.of(NvidiaApiException(0, "Request timed out")))
        assertEquals(Outcome.ERROR, Outcome.of(IllegalStateException()))
        assertEquals(Outcome.ERROR, Outcome.fromId("unknown"))
    }
}
