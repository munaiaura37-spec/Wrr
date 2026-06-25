package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.*
import com.example.data.repository.ModerationRepository
import com.example.moderation.ModerationEngine
import com.example.moderation.PreSendCheckResult
import com.example.moderation.CanSendResult
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

// ============================================================================
// MODERATION VIEW MODEL
// ============================================================================

class ModerationViewModel(
    private val engine: ModerationEngine,
    private val repository: ModerationRepository
) : ViewModel() {

    // ── Per-user moderation state ─────────────────────────────────────────────
    private val _uiState = MutableStateFlow(ModerationUiState())
    val uiState: StateFlow<ModerationUiState> = _uiState.asStateFlow()

    // ── Message-level moderation status map (messageId → status) ──────────────
    private val _messageStatuses = MutableStateFlow<Map<String, ModerationStatus>>(emptyMap())
    val messageStatuses: StateFlow<Map<String, ModerationStatus>> = _messageStatuses.asStateFlow()

    // ── Removed message details (messageId → violations) ─────────────────────
    private val _removedMessages = MutableStateFlow<Map<String, List<Violation>>>(emptyMap())
    val removedMessages: StateFlow<Map<String, List<Violation>>> = _removedMessages.asStateFlow()

    // ── One-shot UI events (toasts, dialogs) ─────────────────────────────────
    sealed class UiEvent {
        data class ShowRemovalModal(val messageId: String, val violations: List<Violation>) : UiEvent()
        data class ShowSuspensionBanner(val suspension: UserSuspension) : UiEvent()
        data class ShowWarning(val message: String) : UiEvent()
        data class AppealSubmitted(val appeal: Appeal) : UiEvent()
        data class Error(val message: String) : UiEvent()
    }

    private val _uiEvents = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val uiEvents: SharedFlow<UiEvent> = _uiEvents.asSharedFlow()

    init {
        observeModerationEngine()
    }

    // ── Observe engine events ─────────────────────────────────────────────────
    private fun observeModerationEngine() {
        viewModelScope.launch {
            engine.events.collect { event ->
                when (event) {
                    is ModerationEngine.ModerationEvent.MessageApproved -> {
                        updateMessageStatus(event.messageId, ModerationStatus.APPROVED)
                    }
                    is ModerationEngine.ModerationEvent.MessageRemoved -> {
                        updateMessageStatus(event.messageId, ModerationStatus.REMOVED)
                        _removedMessages.value += event.messageId to event.violations
                        _uiEvents.emit(UiEvent.ShowRemovalModal(event.messageId, event.violations))
                    }
                    is ModerationEngine.ModerationEvent.MessageFlagged -> {
                        updateMessageStatus(event.messageId, ModerationStatus.FLAGGED)
                    }
                    is ModerationEngine.ModerationEvent.UserSuspended -> {
                        _uiState.update { it.copy(activeSuspension = event.suspension) }
                        _uiEvents.emit(UiEvent.ShowSuspensionBanner(event.suspension))
                    }
                    is ModerationEngine.ModerationEvent.RiskScoreUpdated -> {
                        _uiState.update { it.copy(riskScore = event.scores) }
                    }
                    is ModerationEngine.ModerationEvent.Error -> {
                        // Silent — don't disrupt chat on moderation failure
                    }
                }
            }
        }
    }

    // ── Message send integration ──────────────────────────────────────────────

    fun onMessageSent(messageId: String, chatId: String, senderId: String, content: String) {
        updateMessageStatus(messageId, ModerationStatus.PENDING)
        engine.moderateAsync(messageId, chatId, senderId, content)
    }

    fun preSendCheck(content: String): PreSendCheckResult = engine.preSendCheck(content)

    fun checkCanSend(userId: String, onResult: (CanSendResult) -> Unit) {
        viewModelScope.launch {
            val result = engine.canSendMessage(userId)
            onResult(result)
        }
    }

    // ── Load user moderation profile ──────────────────────────────────────────

    fun loadUserModerationProfile(userId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            val (riskScore, violations, appeals, suspension) = listOf(
                launch { repository.getRiskScore(userId)?.let { rs -> _uiState.update { s -> s.copy(riskScore = rs) } } },
                launch { repository.getViolationHistory(userId).let { v -> _uiState.update { s -> s.copy(violations = v) } } },
                launch { repository.getAppeals(userId).let { a -> _uiState.update { s -> s.copy(appeals = a) } } },
                launch { repository.getActiveSuspension(userId)?.let { sus -> _uiState.update { s -> s.copy(activeSuspension = sus) } } }
            )
            riskScore.join(); violations.join(); appeals.join(); suspension.join()
            _uiState.update { it.copy(isLoading = false) }
        }
    }

    // ── Submit appeal ─────────────────────────────────────────────────────────

    fun submitAppeal(
        userId: String,
        logId: String?,
        actionId: String?,
        reason: String,
        additionalInfo: String? = null,
        contentType: String? = null,
        contentId: String? = null
    ) {
        viewModelScope.launch {
            val result = engine.submitAppeal(userId, logId, actionId, reason, additionalInfo, contentType, contentId)
            result.fold(
                onSuccess = { appeal ->
                    _uiEvents.emit(UiEvent.AppealSubmitted(appeal))
                    // Refresh appeals list
                    repository.getAppeals(userId).let { a -> _uiState.update { s -> s.copy(appeals = a) } }
                },
                onFailure = { e ->
                    _uiEvents.emit(UiEvent.Error("Failed to submit appeal: ${e.message}"))
                }
            )
        }
    }

    // ── Submit user report ────────────────────────────────────────────────────

    fun submitReport(
        reporterId: String,
        reportedUserId: String,
        reason: String,
        contentType: String? = null,
        contentId: String? = null,
        description: String? = null
    ) {
        viewModelScope.launch {
            val report = ModerationReport(
                reporterId = reporterId,
                reportedUserId = reportedUserId,
                reason = reason,
                contentType = contentType,
                contentId = contentId,
                description = description
            )
            repository.submitReport(report).fold(
                onSuccess = { _uiEvents.emit(UiEvent.ShowWarning("Report submitted. Thank you for helping keep Sellora safe.")) },
                onFailure = { _uiEvents.emit(UiEvent.Error("Failed to submit report.")) }
            )
        }
    }

    // ── Listing / profile / review moderation ─────────────────────────────────

    fun onListingPublished(listingId: String, sellerId: String, title: String, description: String, price: Double?) {
        engine.moderateListingAsync(listingId, sellerId, title, description, price)
    }

    fun onProfileUpdated(userId: String, bio: String, displayName: String, shopDescription: String) {
        engine.moderateProfileAsync(userId, bio, displayName, shopDescription)
    }

    fun onReviewSubmitted(reviewId: String, reviewerId: String, content: String, rating: Int) {
        engine.moderateReviewAsync(reviewId, reviewerId, content, rating)
    }

    // ── Tap "Why was this removed?" ───────────────────────────────────────────

    fun onTapRemovedMessage(messageId: String) {
        viewModelScope.launch {
            val violations = _removedMessages.value[messageId]
            if (violations != null) {
                _uiEvents.emit(UiEvent.ShowRemovalModal(messageId, violations))
            }
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private fun updateMessageStatus(messageId: String, status: ModerationStatus) {
        _messageStatuses.value += messageId to status
    }

    override fun onCleared() {
        super.onCleared()
        engine.cancel()
    }
}
