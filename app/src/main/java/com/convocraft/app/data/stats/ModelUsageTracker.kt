package com.convocraft.app.data.stats

import android.util.Log
import com.convocraft.app.ai.NvidiaApiException
import com.convocraft.app.data.db.ModelRunEntity
import com.convocraft.app.data.db.ReplyFeedbackEntity
import com.convocraft.app.data.db.StatsDao
import java.util.UUID

/**
 * Records which model answered each request, how long it took and how it went, plus what
 * the user did with each suggested reply. Everything stays in the encrypted database on
 * the phone and feeds the Models tab. Recording never interrupts the chat: failures are
 * logged and ignored.
 */
class ModelUsageTracker(private val statsDao: StatsDao) {

    suspend fun recordSuccess(
        model: String,
        mode: String,
        attempt: Attempt,
        isMultimodal: Boolean,
        latencyMs: Long,
        optionCount: Int,
        outputChars: Int,
        turnId: String,
    ) = safely {
        statsDao.insertRun(
            ModelRunEntity(
                id = UUID.randomUUID().toString(),
                model = model,
                mode = mode,
                attempt = attempt.id,
                isMultimodal = isMultimodal,
                outcome = Outcome.SUCCESS.id,
                latencyMs = latencyMs,
                optionCount = optionCount,
                outputChars = outputChars,
                turnId = turnId,
            ),
        )
    }

    suspend fun recordFailure(
        model: String,
        mode: String,
        attempt: Attempt,
        isMultimodal: Boolean,
        latencyMs: Long,
        error: Throwable,
        turnId: String,
    ) = safely {
        statsDao.insertRun(
            ModelRunEntity(
                id = UUID.randomUUID().toString(),
                model = model,
                mode = mode,
                attempt = attempt.id,
                isMultimodal = isMultimodal,
                outcome = Outcome.of(error).id,
                httpCode = (error as? NvidiaApiException)?.statusCode ?: 0,
                latencyMs = latencyMs,
                turnId = turnId,
            ),
        )
    }

    suspend fun recordRating(turnId: String, index: Int, model: String, mode: String, rating: Int) = safely {
        val current = current(turnId, index, model, mode)
        statsDao.upsertFeedback(current.copy(rating = rating, updatedAt = System.currentTimeMillis()))
    }

    suspend fun recordUse(
        turnId: String,
        index: Int,
        model: String,
        mode: String,
        edited: Boolean,
        shared: Boolean,
    ) = safely {
        val current = current(turnId, index, model, mode)
        statsDao.upsertFeedback(
            current.copy(
                copied = current.copied || !shared,
                shared = current.shared || shared,
                edited = current.edited || edited,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    private suspend fun current(turnId: String, index: Int, model: String, mode: String): ReplyFeedbackEntity {
        val id = "${turnId}_$index"
        return statsDao.getFeedback(id) ?: ReplyFeedbackEntity(
            id = id,
            turnId = turnId,
            optionIndex = index,
            model = model,
            mode = mode,
        )
    }

    private suspend fun safely(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.w("ModelUsageTracker", "Could not record usage", e)
        }
    }

    enum class Attempt(val id: String) { PRIMARY("primary"), FALLBACK("fallback") }

    enum class Outcome(val id: String, val label: String) {
        SUCCESS("success", "Answered"),
        SCRAMBLED("scrambled", "Scrambled answer"),
        TIMEOUT("timeout", "Timed out"),
        NETWORK("network", "Network error"),
        RATE_LIMITED("rate_limited", "Rate limited"),
        REJECTED("rejected", "Rejected (model unavailable or bad request)"),
        SERVER("server", "Server error"),
        ERROR("error", "Other error");

        companion object {
            fun fromId(id: String): Outcome = entries.firstOrNull { it.id == id } ?: ERROR

            fun of(error: Throwable): Outcome {
                val api = error as? NvidiaApiException ?: return ERROR
                return when {
                    api.isScrambled -> SCRAMBLED
                    api.statusCode == 429 -> RATE_LIMITED
                    api.statusCode >= 500 -> SERVER
                    api.statusCode in 400..499 -> REJECTED
                    api.message.contains("timed out", ignoreCase = true) -> TIMEOUT
                    api.message.contains("network", ignoreCase = true) -> NETWORK
                    else -> ERROR
                }
            }
        }
    }
}
