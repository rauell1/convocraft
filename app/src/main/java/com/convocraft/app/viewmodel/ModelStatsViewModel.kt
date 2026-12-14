package com.convocraft.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.convocraft.app.ai.ModelRouter
import com.convocraft.app.data.db.StatsDao
import com.convocraft.app.data.stats.ModelStatsCalculator
import com.convocraft.app.data.stats.ModelStatsReport
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Dispatchers

enum class StatsRange(val label: String, val days: Int?) {
    WEEK("7 days", 7),
    MONTH("30 days", 30),
    ALL("All time", null),
}

data class ModelStatsUiState(
    val range: StatsRange = StatsRange.MONTH,
    val report: ModelStatsReport? = null,
)

class ModelStatsViewModel(private val statsDao: StatsDao) : ViewModel() {

    private val range = MutableStateFlow(StatsRange.MONTH)
    val selectedRange: StateFlow<StatsRange> = range.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<ModelStatsUiState> = range
        .flatMapLatest { r ->
            val since = r.days?.let { System.currentTimeMillis() - it * DAY_MS } ?: 0L
            combine(statsDao.observeRuns(since), statsDao.observeFeedback(since)) { runs, feedback ->
                ModelStatsUiState(
                    range = r,
                    report = ModelStatsCalculator.compute(
                        runs = runs,
                        feedback = feedback,
                        modelOrder = ModelRouter.PRESETS.map { it.id },
                        days = r.days ?: 30,
                    ),
                )
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ModelStatsUiState())

    fun selectRange(value: StatsRange) {
        range.value = value
    }

    private companion object {
        const val DAY_MS = 24L * 60L * 60L * 1000L
    }
}

class ModelStatsViewModelFactory(private val statsDao: StatsDao) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(ModelStatsViewModel::class.java)) {
            return ModelStatsViewModel(statsDao) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
