package com.convocraft.app.data.stats

import com.convocraft.app.data.db.ModelRunEntity
import com.convocraft.app.data.db.ReplyFeedbackEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Everything the Models tab shows, worked out from the recorded runs and feedback. */
data class ModelStatsReport(
    val totals: Totals,
    /** Models in a fixed order (built-in presets first), so each keeps its colour. */
    val models: List<ModelStats>,
    val daily: List<DayUsage>,
    val highlights: Highlights,
) {
    val isEmpty: Boolean get() = totals.attempts == 0

    data class Totals(
        val attempts: Int,
        /** Chat turns that ended with replies, whichever model answered. */
        val answeredTurns: Int,
        /** Chat turns that were attempted at all. */
        val requestedTurns: Int,
        /** Answered turns where the fallback model had to step in. */
        val fallbackTurns: Int,
        val medianLatencyMs: Long?,
        val likes: Int,
        val dislikes: Int,
    ) {
        val successRate: Double? get() = if (requestedTurns == 0) null else answeredTurns.toDouble() / requestedTurns
        val fallbackRate: Double? get() = if (answeredTurns == 0) null else fallbackTurns.toDouble() / answeredTurns
    }

    data class DayUsage(val day: LocalDate, val answersByModel: Map<String, Int>) {
        val total: Int get() = answersByModel.values.sum()
    }

    data class Highlights(
        val mostUsed: String?,
        val mostLiked: String?,
        val fastest: String?,
        val mostReliable: String?,
        val mostUsedReplies: String?,
    )
}

data class ModelStats(
    val model: String,
    val attempts: Int,
    val answers: Int,
    /** Times this model answered after another model failed. */
    val fallbackAnswers: Int,
    val failures: Map<ModelUsageTracker.Outcome, Int>,
    val medianLatencyMs: Long?,
    val p90LatencyMs: Long?,
    val likes: Int,
    val dislikes: Int,
    /** Answers where you copied or shared at least one suggested reply. */
    val answersUsed: Int,
    /** Suggested replies you copied or shared. */
    val repliesUsed: Int,
    /** Of those, how many you edited first. */
    val repliesEdited: Int,
) {
    val successRate: Double? get() = if (attempts == 0) null else answers.toDouble() / attempts
    val rated: Int get() = likes + dislikes
    val likeRate: Double? get() = if (rated == 0) null else likes.toDouble() / rated
    val useRate: Double? get() = if (answers == 0) null else answersUsed.toDouble() / answers
    val editRate: Double? get() = if (repliesUsed == 0) null else repliesEdited.toDouble() / repliesUsed
}

object ModelStatsCalculator {

    /** Minimum evidence before a model can be called best at something. */
    const val MIN_RATINGS = 3
    const val MIN_ANSWERS = 3
    const val MIN_ATTEMPTS = 5

    fun compute(
        runs: List<ModelRunEntity>,
        feedback: List<ReplyFeedbackEntity>,
        modelOrder: List<String>,
        zone: ZoneId = ZoneId.systemDefault(),
        days: Int = 14,
        today: LocalDate = LocalDate.now(zone),
    ): ModelStatsReport {
        val ids = orderedModels(runs.map { it.model } + feedback.map { it.model }, modelOrder)
        val runsByModel = runs.groupBy { it.model }
        val feedbackByModel = feedback.groupBy { it.model }
        val successByTurn = runs.filter { it.outcome == ModelUsageTracker.Outcome.SUCCESS.id }
            .groupBy { it.turnId }

        val models = ids.map { model ->
            val modelRuns = runsByModel[model].orEmpty()
            val successes = modelRuns.filter { it.outcome == ModelUsageTracker.Outcome.SUCCESS.id }
            val fb = feedbackByModel[model].orEmpty()
            val used = fb.filter { it.copied || it.shared }
            ModelStats(
                model = model,
                attempts = modelRuns.size,
                answers = successes.size,
                fallbackAnswers = successes.count { it.attempt == ModelUsageTracker.Attempt.FALLBACK.id },
                failures = modelRuns
                    .filter { it.outcome != ModelUsageTracker.Outcome.SUCCESS.id }
                    .groupingBy { ModelUsageTracker.Outcome.fromId(it.outcome) }
                    .eachCount(),
                medianLatencyMs = percentile(successes.map { it.latencyMs }, 0.5),
                p90LatencyMs = percentile(successes.map { it.latencyMs }, 0.9),
                likes = fb.count { it.rating > 0 },
                dislikes = fb.count { it.rating < 0 },
                answersUsed = used.map { it.turnId }.distinct().size,
                repliesUsed = used.size,
                repliesEdited = used.count { it.edited },
            )
        }

        val requestedTurns = runs.map { it.turnId }.filter { it.isNotBlank() }.distinct()
        val answered = successByTurn.keys.filter { it.isNotBlank() }
        val totals = ModelStatsReport.Totals(
            attempts = runs.size,
            answeredTurns = answered.size,
            requestedTurns = requestedTurns.size,
            fallbackTurns = answered.count { turn ->
                successByTurn[turn].orEmpty().any { it.attempt == ModelUsageTracker.Attempt.FALLBACK.id }
            },
            medianLatencyMs = percentile(
                runs.filter { it.outcome == ModelUsageTracker.Outcome.SUCCESS.id }.map { it.latencyMs },
                0.5,
            ),
            likes = feedback.count { it.rating > 0 },
            dislikes = feedback.count { it.rating < 0 },
        )

        return ModelStatsReport(
            totals = totals,
            models = models,
            daily = daily(runs, zone, days, today),
            highlights = highlights(models),
        )
    }

    /** Built-in models first in their preset order, then any others alphabetically. */
    fun orderedModels(seen: List<String>, modelOrder: List<String>): List<String> {
        val distinct = seen.filter { it.isNotBlank() }.distinct()
        val known = modelOrder.filter { it in distinct }
        val others = distinct.filterNot { it in modelOrder }.sorted()
        return known + others
    }

    fun percentile(values: List<Long>, p: Double): Long? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        if (sorted.size == 1) return sorted[0]
        val rank = p * (sorted.size - 1)
        val low = rank.toInt()
        val high = minOf(low + 1, sorted.size - 1)
        val fraction = rank - low
        return (sorted[low] + (sorted[high] - sorted[low]) * fraction).toLong()
    }

    private fun daily(
        runs: List<ModelRunEntity>,
        zone: ZoneId,
        days: Int,
        today: LocalDate,
    ): List<ModelStatsReport.DayUsage> {
        if (days <= 0) return emptyList()
        val first = today.minusDays((days - 1).toLong())
        val byDay = runs
            .filter { it.outcome == ModelUsageTracker.Outcome.SUCCESS.id }
            .groupBy { Instant.ofEpochMilli(it.createdAt).atZone(zone).toLocalDate() }
        return (0 until days).map { offset ->
            val day = first.plusDays(offset.toLong())
            ModelStatsReport.DayUsage(
                day = day,
                answersByModel = byDay[day].orEmpty().groupingBy { it.model }.eachCount(),
            )
        }
    }

    private fun highlights(models: List<ModelStats>): ModelStatsReport.Highlights = ModelStatsReport.Highlights(
        mostUsed = models.filter { it.answers > 0 }.maxByOrNull { it.answers }?.model,
        mostLiked = models.filter { it.rated >= MIN_RATINGS }
            .maxWithOrNull(compareBy<ModelStats>({ it.likeRate ?: 0.0 }, { it.likes }))?.model,
        fastest = models.filter { it.answers >= MIN_ANSWERS && it.medianLatencyMs != null }
            .minByOrNull { it.medianLatencyMs!! }?.model,
        mostReliable = models.filter { it.attempts >= MIN_ATTEMPTS }
            .maxWithOrNull(compareBy<ModelStats>({ it.successRate ?: 0.0 }, { it.attempts }))?.model,
        mostUsedReplies = models.filter { it.answers >= MIN_ANSWERS }
            .maxWithOrNull(compareBy<ModelStats>({ it.useRate ?: 0.0 }, { it.answers }))?.model,
    )
}
