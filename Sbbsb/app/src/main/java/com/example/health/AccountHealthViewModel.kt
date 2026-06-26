package com.example.health

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.health.models.*
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class AccountHealthViewModel(
    private val repository: AccountHealthRepository
) : ViewModel() {

    private val _state = MutableStateFlow(AccountHealthUiState())
    val state: StateFlow<AccountHealthUiState> = _state.asStateFlow()

    fun load(userId: String) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }

            val snapshotDeferred       = async { repository.getLatestSnapshot(userId) }
            val historyDeferred        = async { repository.getWeeklyHistory(userId) }
            val verificationDeferred   = async { repository.getVerificationStatus(userId) }
            val warningsDeferred       = async { repository.getActiveWarnings(userId) }
            val moderationDeferred     = async { repository.getModerationHistory(userId) }

            val current      = snapshotDeferred.await()
            val history      = historyDeferred.await()
            val verification = verificationDeferred.await()
            val warnings     = warningsDeferred.await()
            val moderation   = moderationDeferred.await()

            val previous = history.getOrNull(1)
            val trend = if (current != null && previous != null) {
                HealthTrend(
                    trustScoreDelta  = current.trustScore - previous.trustScore,
                    salesDelta       = current.salesThisWeek - previous.salesThisWeek,
                    revenueDelta     = current.revenueThisWeek - previous.revenueThisWeek,
                    ratingDelta      = current.avgRatingThisWeek - previous.avgRatingThisWeek,
                    warningsDelta    = current.activeWarnings - previous.activeWarnings,
                    healthScoreDelta = current.healthScore - previous.healthScore
                )
            } else HealthTrend()

            _state.update {
                it.copy(
                    currentSnapshot    = current,
                    previousSnapshot   = previous,
                    weeklyHistory      = history,
                    trend              = trend,
                    verificationStatus = verification,
                    activeWarnings     = warnings,
                    moderationHistory  = moderation,
                    isLoading          = false
                )
            }
        }
    }
}
