package com.example.questionnaire

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.questionnaire.models.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.UUID

// ============================================================================
// QUESTIONNAIRE VIEW MODEL
// Drives questionnaire modal state: progress, answers, submission, snooze.
// ============================================================================

class QuestionnaireViewModel(
    private val repository: QuestionnaireRepository,
    private val engine: QuestionnaireEngine
) : ViewModel() {

    private val _uiState = MutableStateFlow(QuestionnaireUiState())
    val uiState: StateFlow<QuestionnaireUiState> = _uiState.asStateFlow()

    private val _analyticsState = MutableStateFlow<QuestionnaireAnalytics?>(null)
    val analyticsState: StateFlow<QuestionnaireAnalytics?> = _analyticsState.asStateFlow()

    private var currentUserId: String = ""
    private var sessionId: String = UUID.randomUUID().toString()

    // ── Check and load pending questionnaire ──────────────────────────────────

    fun checkForPendingQuestionnaire(
        userId: String,
        userType: UserType,
        accountAgeDays: Int,
        trustScore: Int,
        sellerLevel: Int,
        purchaseCount: Int,
        listingCount: Int,
        saleCount: Int
    ) {
        if (engine.isInProtectedContext) return
        currentUserId = userId

        viewModelScope.launch {
            val template = engine.evaluateTriggers(
                userId, userType, accountAgeDays, trustScore, sellerLevel,
                purchaseCount, listingCount, saleCount
            ) ?: return@launch

            val pendingAnswers = template.questions.map { q ->
                PendingAnswer(
                    questionId = q.id,
                    questionText = q.text,
                    questionType = q.type
                )
            }

            _uiState.update { it.copy(
                activeQuestionnaire = template,
                currentQuestionIndex = 0,
                pendingAnswers = pendingAnswers,
                isCompleted = false,
                isDismissed = false
            )}

            // Mark shown in local engine and remote state
            engine.markQuestionnaireShown(template.id ?: "")
            template.id?.let { id ->
                repository.upsertUserState(QuestionnaireUserState(
                    userId = userId,
                    questionnaireId = id,
                    triggerType = template.triggerType,
                    status = "shown",
                    shownAt = engine.nowIso()
                ))
            }
        }
    }

    // ── Navigation ────────────────────────────────────────────────────────────

    fun nextQuestion() {
        val state = _uiState.value
        if (state.isLastQuestion) {
            submitResponses()
        } else {
            _uiState.update { it.copy(currentQuestionIndex = it.currentQuestionIndex + 1) }
        }
    }

    fun previousQuestion() {
        _uiState.update {
            if (it.currentQuestionIndex > 0)
                it.copy(currentQuestionIndex = it.currentQuestionIndex - 1)
            else it
        }
    }

    // ── Answer recording ──────────────────────────────────────────────────────

    fun setRatingAnswer(rating: Int) {
        updateCurrentAnswer { it.copy(answerRating = rating) }
    }

    fun setTextAnswer(text: String) {
        updateCurrentAnswer { it.copy(answerText = text.ifBlank { null }) }
    }

    fun setBoolAnswer(value: Boolean) {
        updateCurrentAnswer { it.copy(answerBool = value) }
    }

    fun setChoiceAnswer(choice: String) {
        updateCurrentAnswer { current ->
            val updated = current.answerChoices.toMutableList()
            if (updated.contains(choice)) updated.remove(choice) else updated.add(choice)
            current.copy(answerChoices = updated)
        }
    }

    fun setComment(comment: String) {
        updateCurrentAnswer { it.copy(comment = comment.ifBlank { null }) }
    }

    private fun updateCurrentAnswer(transform: (PendingAnswer) -> PendingAnswer) {
        val state = _uiState.value
        val idx = state.currentQuestionIndex
        val updated = state.pendingAnswers.toMutableList()
        if (idx < updated.size) {
            updated[idx] = transform(updated[idx])
            _uiState.update { it.copy(pendingAnswers = updated) }
        }
    }

    // ── Submission ────────────────────────────────────────────────────────────

    fun submitResponses() {
        val state = _uiState.value
        val template = state.activeQuestionnaire ?: return

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true) }

            val responses = state.pendingAnswers
                .filter { it.isAnswered }
                .map { answer ->
                    QuestionnaireResponse(
                        userId = currentUserId,
                        questionnaireId = template.id ?: "",
                        questionId = answer.questionId,
                        questionText = answer.questionText,
                        questionType = answer.questionType.tag,
                        answerText = answer.answerText,
                        answerRating = answer.answerRating,
                        answerChoices = answer.answerChoices,
                        answerBool = answer.answerBool,
                        comment = answer.comment,
                        sessionId = sessionId
                    )
                }

            val success = repository.submitResponses(responses)

            if (success) {
                // Update state to completed
                template.id?.let { id ->
                    repository.updateUserStateStatus(currentUserId, id, "completed")
                }
                engine.markQuestionnaireCompleted()
                engine.recordAction(QuestionnaireEngine.ActionType.MESSAGE)

                // Trigger analytics aggregation
                template.id?.let { repository.triggerAnalyticsUpdate(it) }
            }

            _uiState.update { it.copy(isSubmitting = false, isCompleted = success) }
        }
    }

    // ── Dismiss / Snooze ──────────────────────────────────────────────────────

    fun dismiss() {
        val template = _uiState.value.activeQuestionnaire ?: return
        viewModelScope.launch {
            template.id?.let { id ->
                repository.updateUserStateStatus(currentUserId, id, "dismissed")
            }
            engine.markQuestionnaireDismissed()
            _uiState.update { it.copy(isDismissed = true, activeQuestionnaire = null) }
        }
    }

    fun showSnoozePicker() {
        _uiState.update { it.copy(showSnoozePicker = true) }
    }

    fun hideSnoozePicker() {
        _uiState.update { it.copy(showSnoozePicker = false) }
    }

    fun snooze(duration: SnoozeDuration) {
        val template = _uiState.value.activeQuestionnaire ?: return
        viewModelScope.launch {
            val snoozedUntil = engine.snoozeIso(duration)
            template.id?.let { id ->
                repository.updateUserStateStatus(currentUserId, id, "snoozed", snoozedUntil)
                engine.snoozeQuestionnaire(id, duration)
            }
            _uiState.update { it.copy(showSnoozePicker = false, isDismissed = true, activeQuestionnaire = null) }
        }
    }

    // ── Analytics ─────────────────────────────────────────────────────────────

    fun loadAnalytics() {
        viewModelScope.launch {
            val insights = repository.getValueInsights()
            val sellerSatisfaction = insights.firstOrNull { it.insightType == "seller_satisfaction" }?.score ?: 0f
            val buyerSatisfaction  = insights.firstOrNull { it.insightType == "buyer_satisfaction" }?.score ?: 0f
            val marketplaceQuality = insights.firstOrNull { it.insightType == "marketplace_quality" }?.score ?: 0f
            val avgRating = insights.mapNotNull { it.avgRating.takeIf { r -> r > 0 } }.average().toFloat()

            _analyticsState.update {
                QuestionnaireAnalytics(
                    sellerSatisfactionScore = sellerSatisfaction,
                    buyerSatisfactionScore = buyerSatisfaction,
                    marketplaceQualityScore = marketplaceQuality,
                    avgRating = avgRating,
                    topComplaints = insights.flatMap { it.topComplaints }.distinct().take(5),
                    topRequests = insights.flatMap { it.topRequests }.distinct().take(5)
                )
            }
        }
    }

    // ── Record actions (called from activity/fragment on user actions) ─────────

    fun onUserPurchased() { engine.recordAction(QuestionnaireEngine.ActionType.PURCHASE) }
    fun onUserListed()    { engine.recordAction(QuestionnaireEngine.ActionType.LISTING) }
    fun onUserSold()      { engine.recordAction(QuestionnaireEngine.ActionType.SALE) }
    fun onUserMessaged()  { engine.recordAction(QuestionnaireEngine.ActionType.MESSAGE) }
    fun onAppOpened()     { engine.recordAppOpen() }

    fun setProtectedContext(ctx: QuestionnaireEngine.ProtectedContext, active: Boolean) {
        if (active) engine.enterProtectedContext(ctx) else engine.exitProtectedContext(ctx)
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }
}
