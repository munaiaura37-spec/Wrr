package com.example.health.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

// ============================================================================
// ACCOUNT HEALTH DASHBOARD — MODEL DEFINITIONS
// ============================================================================

enum class HealthBand(val label: String, val colorHex: String, val description: String) {
    EXCELLENT("Excellent", "#4CAF50", "Your account is in great shape."),
    GOOD(     "Good",      "#8BC34A", "Your account is performing well."),
    FAIR(     "Fair",      "#FF9800", "Some areas need attention."),
    AT_RISK(  "At Risk",   "#F44336", "Action required to protect your account."),
    CRITICAL( "Critical",  "#9C27B0", "Your account is at risk of suspension.");

    companion object {
        fun from(s: String) = entries.firstOrNull { it.label == s } ?: GOOD
    }
}

@JsonClass(generateAdapter = true)
data class AccountHealthSnapshot(
    val id: String? = null,
    @Json(name = "user_id")               val userId: String,
    @Json(name = "week_start")            val weekStart: String,
    @Json(name = "trust_score")           val trustScore: Int = 100,
    @Json(name = "trust_level")           val trustLevel: Int = 1,
    @Json(name = "is_verified")           val isVerified: Boolean = false,
    @Json(name = "active_warnings")       val activeWarnings: Int = 0,
    @Json(name = "total_warnings")        val totalWarnings: Int = 0,
    @Json(name = "listings_this_week")    val listingsThisWeek: Int = 0,
    @Json(name = "sales_this_week")       val salesThisWeek: Int = 0,
    @Json(name = "revenue_this_week")     val revenueThisWeek: Double = 0.0,
    @Json(name = "reviews_received")      val reviewsReceived: Int = 0,
    @Json(name = "avg_rating_this_week")  val avgRatingThisWeek: Double = 0.0,
    @Json(name = "moderation_decisions")  val moderationDecisions: Int = 0,
    @Json(name = "appeals_submitted")     val appealsSubmitted: Int = 0,
    @Json(name = "appeals_resolved")      val appealsResolved: Int = 0,
    @Json(name = "health_score")          val healthScore: Int = 100,
    @Json(name = "health_band")           val healthBand: String = "Excellent",
    val recommendations: List<String> = emptyList(),
    @Json(name = "created_at")            val createdAt: String? = null
) {
    val bandEnum get() = HealthBand.from(healthBand)
    val displayWeek get() = weekStart.take(10)
}

// Trend comparison between two snapshots
data class HealthTrend(
    val trustScoreDelta: Int = 0,
    val salesDelta: Int = 0,
    val revenueDelta: Double = 0.0,
    val ratingDelta: Double = 0.0,
    val warningsDelta: Int = 0,
    val healthScoreDelta: Int = 0
)

// Full health state for the dashboard
data class AccountHealthUiState(
    val currentSnapshot: AccountHealthSnapshot? = null,
    val previousSnapshot: AccountHealthSnapshot? = null,
    val weeklyHistory: List<AccountHealthSnapshot> = emptyList(),
    val trend: HealthTrend = HealthTrend(),
    val verificationStatus: VerificationStatus = VerificationStatus.UNVERIFIED,
    val activeWarnings: List<AccountWarning> = emptyList(),
    val moderationHistory: List<ModerationHistoryItem> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null
)

enum class VerificationStatus(val label: String, val colorHex: String) {
    UNVERIFIED("Unverified", "#9E9E9E"),
    PENDING(   "Pending",    "#FF9800"),
    VERIFIED(  "Verified",   "#2196F3"),
    REJECTED(  "Rejected",   "#F44336")
}

data class AccountWarning(
    val id: String,
    val title: String,
    val description: String,
    val severity: String,   // low | medium | high | critical
    val issuedAt: String,
    val expiresAt: String? = null
) {
    val severityColor get() = when (severity) {
        "critical" -> "#9C27B0"
        "high"     -> "#F44336"
        "medium"   -> "#FF9800"
        else       -> "#FF9800"
    }
}

data class ModerationHistoryItem(
    val id: String,
    val contentType: String,
    val decision: String,
    val reason: String?,
    val riskScore: Int,
    val decidedAt: String
) {
    val decisionColor get() = when (decision) {
        "approved"        -> "#4CAF50"
        "rejected"        -> "#F44336"
        "held_for_review" -> "#FF9800"
        else              -> "#9E9E9E"
    }
}
