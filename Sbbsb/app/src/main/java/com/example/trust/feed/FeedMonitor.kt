package com.example.trust.feed

import com.example.trust.models.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

// ============================================================================
// FEED MONITOR
// Platform-wide monitoring of all user-generated content.
// Aggregates events from: reviews, products, listings, messages,
// profiles, login, device, signup, seller/buyer behavior.
// Emits risk events for real-time alerting.
// ============================================================================

class FeedMonitor {

    private val _events = MutableSharedFlow<FeedMonitorEvent>(extraBufferCapacity = 256)
    val events: SharedFlow<FeedMonitorEvent> = _events.asSharedFlow()

    // ── Event Ingestion ───────────────────────────────────────────────────────

    suspend fun onReviewCreated(reviewId: String, userId: String, riskScore: Int) {
        emit(FeedEventType.REVIEW_CREATED, reviewId, "review", userId, riskScore)
    }

    suspend fun onProductPosted(productId: String, sellerId: String, riskScore: Int) {
        emit(FeedEventType.PRODUCT_POSTED, productId, "product", sellerId, riskScore)
    }

    suspend fun onMessageSent(messageId: String, senderId: String, riskScore: Int) {
        emit(FeedEventType.MESSAGE_SENT, messageId, "message", senderId, riskScore)
    }

    suspend fun onProfileUpdated(profileId: String, userId: String, riskScore: Int) {
        emit(FeedEventType.PROFILE_UPDATED, profileId, "profile", userId, riskScore)
    }

    suspend fun onLoginAttempt(sessionId: String, userId: String, riskScore: Int) {
        emit(FeedEventType.LOGIN_ATTEMPT, sessionId, "login", userId, riskScore)
    }

    suspend fun onDeviceDetected(deviceId: String, userId: String, riskScore: Int) {
        emit(FeedEventType.DEVICE_DETECTED, deviceId, "device", userId, riskScore)
    }

    suspend fun onSignupDetected(signupId: String, email: String, riskScore: Int) {
        emit(FeedEventType.SIGNUP_DETECTED, signupId, "signup", email, riskScore)
    }

    suspend fun onReportReceived(reportId: String, reportedUserId: String, riskScore: Int) {
        emit(FeedEventType.REPORT_RECEIVED, reportId, "report", reportedUserId, riskScore)
    }

    private suspend fun emit(
        type: FeedEventType,
        contentId: String,
        contentType: String,
        userId: String,
        riskScore: Int
    ) {
        _events.emit(
            FeedMonitorEvent(
                eventType = type,
                contentId = contentId,
                contentType = contentType,
                userId = userId,
                riskScore = riskScore
            )
        )
    }

    // ── Feed Risk Aggregator ──────────────────────────────────────────────────
    // Maintains rolling counts for real-time anomaly detection
    class RollingWindow(val windowMs: Long = 3_600_000L) {
        private val events = mutableListOf<Pair<FeedEventType, Long>>()

        fun record(type: FeedEventType) {
            val now = System.currentTimeMillis()
            events.removeAll { (now - it.second) > windowMs }
            events.add(Pair(type, now))
        }

        fun countOf(type: FeedEventType): Int =
            events.count { it.first == type }

        fun totalCount(): Int = events.size

        fun isAnomalous(type: FeedEventType, threshold: Int): Boolean =
            countOf(type) >= threshold
    }

    // ── Dataset: All monitored content summaries ────────────────────────────
    data class MonitoredDataset(
        val totalReviewsScanned: Long = 0,
        val totalProductsScanned: Long = 0,
        val totalMessagesScanned: Long = 0,
        val totalLoginsAnalyzed: Long = 0,
        val totalDevicesTracked: Long = 0,
        val totalSignupsAnalyzed: Long = 0,
        val flaggedReviews: Int = 0,
        val flaggedProducts: Int = 0,
        val flaggedMessages: Int = 0,
        val suspiciousLogins: Int = 0,
        val suspiciousDevices: Int = 0,
        val blockedSignups: Int = 0,
        val avgReviewRiskScore: Float = 0f,
        val avgProductRiskScore: Float = 0f,
        val avgLoginRiskScore: Float = 0f
    )
}
