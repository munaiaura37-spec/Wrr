package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.repository.TrustSafetyRepository
import com.example.trust.models.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

// ============================================================================
// TRUST & SAFETY VIEW MODEL
// Exposes trust engine data to Compose UI.
// ============================================================================

class TrustSafetyViewModel(
    private val repository: TrustSafetyRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(TrustSafetyUiState())
    val uiState: StateFlow<TrustSafetyUiState> = _uiState.asStateFlow()

    private val _adminState = MutableStateFlow(AdminModerationUiState())
    val adminState: StateFlow<AdminModerationUiState> = _adminState.asStateFlow()

    // ── Load user trust data ──────────────────────────────────────────────────

    fun loadUserTrustData(userId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                val riskScores = repository.getRiskScores(userId)
                val sellerLevel = repository.getSellerTrustLevel(userId)
                val deviceLogs = repository.getDeviceRiskLogs(userId)
                val loginLogs = repository.getRecentLoginAttempts(userId)
                val listingLogs = repository.getListingRiskLogs(userId)
                val appeals = repository.getAppeals(userId)

                _uiState.update { state ->
                    state.copy(
                        riskScores = riskScores,
                        sellerTrustLevel = sellerLevel,
                        deviceLogs = deviceLogs,
                        loginLogs = loginLogs,
                        listingLogs = listingLogs,
                        appeals = appeals,
                        isLoading = false,
                        lastRefreshed = System.currentTimeMillis()
                    )
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, error = e.message) }
            }
        }
    }

    // ── Load admin moderation dashboard ───────────────────────────────────────

    fun loadAdminDashboard() {
        viewModelScope.launch {
            _adminState.update { it.copy(isLoading = true, error = null) }
            try {
                val pendingQueue = repository.getPendingQueue()
                val pendingAppeals = repository.getPendingAppeals()
                val recentDecisions = repository.getRecentDecisions()

                val stats = ModerationStats(
                    totalPending = pendingQueue.size,
                    totalApproved = recentDecisions.count { it.decision == "approved" },
                    totalRejected = recentDecisions.count { it.decision == "rejected" },
                    totalAppeals = pendingAppeals.size,
                    avgProcessingMs = recentDecisions.mapNotNull { 0L }.let { 0L },
                    highRiskItems = pendingQueue.count { it.riskScore >= 70 }
                )

                _adminState.update { state ->
                    state.copy(
                        pendingQueue = pendingQueue,
                        pendingAppeals = pendingAppeals,
                        recentDecisions = recentDecisions,
                        stats = stats,
                        isLoading = false
                    )
                }
            } catch (e: Exception) {
                _adminState.update { it.copy(isLoading = false, error = e.message) }
            }
        }
    }

    // ── Submit appeal ─────────────────────────────────────────────────────────

    fun submitAppeal(appeal: ModerationAppeal) {
        viewModelScope.launch {
            try {
                val success = repository.submitAppeal(appeal)
                if (success) {
                    // Refresh appeals list
                    val updated = repository.getAppeals(appeal.appellantId)
                    _uiState.update { it.copy(appeals = updated) }
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(error = e.message) }
            }
        }
    }

    // ── Admin: resolve appeal ─────────────────────────────────────────────────

    fun resolveAppeal(appealId: String, decision: String, note: String, adminId: String) {
        viewModelScope.launch {
            try {
                repository.resolveAppeal(appealId, decision, note, adminId)
                loadAdminDashboard()
            } catch (e: Exception) {
                _adminState.update { it.copy(error = e.message) }
            }
        }
    }

    // ── Admin: approve/reject queue item ──────────────────────────────────────

    fun decideQueueItem(itemId: String, decision: String, adminId: String) {
        viewModelScope.launch {
            try {
                repository.updateQueueItemStatus(itemId, "completed", decision)
                repository.insertDecision(
                    ModerationDecisionRecord(
                        queueItemId = itemId,
                        contentType = "listing",
                        contentId = itemId,
                        decision = decision,
                        decidedBy = "admin:$adminId",
                        reason = "Admin decision"
                    )
                )
                loadAdminDashboard()
            } catch (e: Exception) {
                _adminState.update { it.copy(error = e.message) }
            }
        }
    }

    // ── Recalculate trust ─────────────────────────────────────────────────────

    fun recalculateTrust(userId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val updated = repository.recalculateUserTrust(userId)
            _uiState.update { it.copy(riskScores = updated ?: it.riskScores, isLoading = false) }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
        _adminState.update { it.copy(error = null) }
    }
}
