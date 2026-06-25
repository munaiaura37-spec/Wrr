package com.example.moderation

import com.example.data.model.*
import com.example.data.repository.ModerationRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

// ============================================================================
// MODERATION ENGINE — CORE ORCHESTRATOR
//
// Async message flow:
//   1. Pre-send client-side scan (instant, <1 ms)
//   2. Message saved & broadcast immediately (status = pending)
//   3. Background Edge Function call (async, ~100-300 ms)
//   4. Result: message approved OR removed, realtime update
// ============================================================================

class ModerationEngine(
    private val repository: ModerationRepository,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
) {

    // ── Events emitted to the UI layer ────────────────────────────────────────
    sealed class ModerationEvent {
        data class MessageApproved(val messageId: String) : ModerationEvent()
        data class MessageRemoved(
            val messageId: String,
            val chatId: String,
            val violations: List<Violation>,
            val logId: String?
        ) : ModerationEvent()
        data class MessageFlagged(val messageId: String, val violations: List<Violation>) : ModerationEvent()
        data class UserSuspended(val suspension: UserSuspension) : ModerationEvent()
        data class RiskScoreUpdated(val scores: UserRiskScore) : ModerationEvent()
        data class Error(val messageId: String?, val reason: String) : ModerationEvent()
    }

    private val _events = MutableSharedFlow<ModerationEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<ModerationEvent> = _events.asSharedFlow()

    // ── Pre-send check (client-side, BLOCKING before send) ────────────────────
    // Returns null if safe, or a user-facing warning string if suspicious.
    fun preSendCheck(content: String): PreSendCheckResult {
        val scan = PatternDetector.scan(content)
        return if (scan.isClean) {
            PreSendCheckResult(safe = true, warningMessage = null, shouldBlock = false)
        } else {
            val maxSeverity = scan.violations.maxOfOrNull { it.severity } ?: 0
            when {
                maxSeverity >= 61 -> PreSendCheckResult(
                    safe = false,
                    warningMessage = "This message cannot be sent as it contains content that violates Sellora's policies. " +
                        "Please keep all communication and transactions within Sellora.",
                    shouldBlock = true,
                    violations = scan.violations,
                    primaryCategory = scan.primaryCategory
                )
                maxSeverity >= 31 -> PreSendCheckResult(
                    safe = false,
                    warningMessage = "Heads up: Your message may contain policy-violating content. " +
                        "Sharing contact information, payment methods, or external links is not permitted.",
                    shouldBlock = false, // show warning but allow
                    violations = scan.violations,
                    primaryCategory = scan.primaryCategory
                )
                else -> PreSendCheckResult(safe = true, warningMessage = null, shouldBlock = false)
            }
        }
    }

    // ── Async post-send moderation ────────────────────────────────────────────
    // Call this after the message has been saved to the database.
    fun moderateAsync(
        messageId: String,
        chatId: String,
        senderId: String,
        content: String
    ) {
        scope.launch {
            try {
                // Add to queue with pending status
                repository.enqueueMessage(messageId, chatId, senderId, content)

                // Call edge function
                val result = repository.moderateMessage(messageId, chatId, senderId, content)
                    ?: run {
                        _events.emit(ModerationEvent.Error(messageId, "Moderation service unavailable"))
                        return@launch
                    }

                when {
                    result.isRemoved -> {
                        _events.emit(
                            ModerationEvent.MessageRemoved(
                                messageId  = messageId,
                                chatId     = chatId,
                                violations = result.violations ?: emptyList(),
                                logId      = null
                            )
                        )

                        // Refresh risk scores after violation
                        repository.refreshRiskScores(senderId)?.let { scores ->
                            _events.emit(ModerationEvent.RiskScoreUpdated(scores))
                        }

                        // Check if suspended
                        repository.getActiveSuspension(senderId)?.let { suspension ->
                            _events.emit(ModerationEvent.UserSuspended(suspension))
                        }
                    }
                    result.isFlagged -> {
                        _events.emit(
                            ModerationEvent.MessageFlagged(messageId, result.violations ?: emptyList())
                        )
                    }
                    else -> {
                        _events.emit(ModerationEvent.MessageApproved(messageId))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.emit(ModerationEvent.Error(messageId, e.message ?: "Unknown error"))
            }
        }
    }

    // ── Moderate listing async ────────────────────────────────────────────────
    fun moderateListingAsync(listingId: String, sellerId: String, title: String, description: String, price: Double?) {
        scope.launch {
            runCatching {
                repository.moderateListing(listingId, sellerId, title, description, price)
            }
        }
    }

    // ── Moderate profile async ────────────────────────────────────────────────
    fun moderateProfileAsync(userId: String, bio: String, displayName: String, shopDescription: String) {
        scope.launch {
            runCatching {
                repository.moderateProfile(userId, bio, displayName, shopDescription)
            }
        }
    }

    // ── Moderate review async ─────────────────────────────────────────────────
    fun moderateReviewAsync(reviewId: String, reviewerId: String, content: String, rating: Int) {
        scope.launch {
            runCatching {
                repository.moderateReview(reviewId, reviewerId, content, rating)
            }
        }
    }

    // ── Check messaging permission ────────────────────────────────────────────
    suspend fun canSendMessage(userId: String): CanSendResult {
        val suspension = repository.getActiveSuspension(userId)
        return if (suspension != null && suspension.remainingMillis() > 0) {
            CanSendResult(
                canSend = false,
                suspension = suspension,
                message = "Messaging temporarily restricted.\nTime remaining: ${suspension.remainingDisplay()}"
            )
        } else {
            CanSendResult(canSend = true)
        }
    }

    // ── Submit appeal ─────────────────────────────────────────────────────────
    suspend fun submitAppeal(
        userId: String,
        logId: String?,
        actionId: String?,
        reason: String,
        additionalInfo: String? = null,
        contentType: String? = null,
        contentId: String? = null
    ): Result<Appeal> = repository.submitAppeal(userId, logId, actionId, reason, additionalInfo, contentType, contentId)

    // ── Get user state ────────────────────────────────────────────────────────
    suspend fun getUserRiskScore(userId: String): UserRiskScore? = repository.getRiskScore(userId)

    suspend fun getViolationHistory(userId: String): List<ViolationHistoryItem> = repository.getViolationHistory(userId)

    suspend fun getAppeals(userId: String): List<Appeal> = repository.getAppeals(userId)

    fun cancel() {
        scope.cancel()
    }
}

// ── Supporting types ──────────────────────────────────────────────────────────

data class PreSendCheckResult(
    val safe: Boolean,
    val warningMessage: String?,
    val shouldBlock: Boolean,
    val violations: List<Violation> = emptyList(),
    val primaryCategory: ViolationCategory? = null
)

data class CanSendResult(
    val canSend: Boolean,
    val suspension: UserSuspension? = null,
    val message: String? = null
)
