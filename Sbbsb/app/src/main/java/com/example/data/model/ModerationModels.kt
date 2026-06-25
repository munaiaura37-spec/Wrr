package com.example.data.model

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

// ============================================================================
// MODERATION ENGINE — DATA MODELS
// ============================================================================

// ── Message moderation status ────────────────────────────────────────────────
enum class ModerationStatus(val value: String, val displayLabel: String) {
    SENDING("sending", "Sending"),
    DELIVERED("delivered", "Delivered"),
    PENDING("pending", "Pending Verification"),
    APPROVED("approved", "Approved"),
    REMOVED("removed", "Removed"),
    FLAGGED("flagged", "Flagged"),
    UNDER_REVIEW("under_review", "Under Review");

    companion object {
        fun from(value: String) = entries.firstOrNull { it.value == value } ?: APPROVED
    }
}

enum class ModerationDecision(val value: String) {
    ALLOWED("allowed"), SANITIZED("sanitized"), HIDDEN("hidden"),
    REMOVED("removed"), ESCALATED("escalated"), PENDING("pending"), FLAGGED("flagged");
    companion object { fun from(v: String) = entries.firstOrNull { it.value == v } ?: ALLOWED }
}

enum class ViolationCategory(val key: String, val displayName: String, val policyUrl: String) {
    OFF_PLATFORM("off_platform",    "Sharing Contact Information",  "https://sellora.app/policy/messaging"),
    EMAIL(       "email",           "Sharing Email Address",        "https://sellora.app/policy/messaging"),
    PHONE(       "phone",           "Sharing Phone Number",         "https://sellora.app/policy/messaging"),
    SCAM(        "scam",            "Scam or Fraud Attempt",        "https://sellora.app/policy/fraud"),
    HARASSMENT(  "harassment",      "Harassment or Abuse",          "https://sellora.app/policy/conduct"),
    HATE_SPEECH( "hate_speech",     "Hate Speech",                  "https://sellora.app/policy/conduct"),
    SPAM(        "spam",            "Spam",                         "https://sellora.app/policy/spam"),
    PHISHING(    "phishing",        "Phishing Attempt",             "https://sellora.app/policy/fraud"),
    ILLEGAL(     "illegal_content", "Prohibited Content",           "https://sellora.app/policy/prohibited"),
    FRAUD(       "fraud",           "Fraudulent Activity",          "https://sellora.app/policy/fraud");

    companion object {
        fun from(key: String) = entries.firstOrNull { it.key == key } ?: OFF_PLATFORM
        fun removalMessage(key: String): String {
            val cat = from(key)
            return when (cat) {
                OFF_PLATFORM -> "This message was removed because it contained contact information. " +
                        "All transactions must remain within Sellora."
                EMAIL        -> "This message was removed because it contained an email address. " +
                        "Please communicate through Sellora's messaging system."
                PHONE        -> "This message was removed because it contained a phone number. " +
                        "Please keep all communication within Sellora."
                SCAM         -> "This message was removed due to a potential scam or fraud attempt. " +
                        "Sellora protects buyers and sellers from financial harm."
                HARASSMENT   -> "This message was removed due to harassment or abusive content. " +
                        "Sellora is a respectful marketplace."
                SPAM         -> "This message was removed because it was identified as spam."
                PHISHING     -> "This message was removed due to a phishing attempt."
                else         -> "This message was removed for violating Sellora's community policies."
            }
        }
    }
}

enum class RiskLevel(val value: String, val displayColor: Long) {
    LOW("low", 0xFF4CAF50), MEDIUM("medium", 0xFFFF9800),
    HIGH("high", 0xFFF44336), CRITICAL("critical", 0xFF9C27B0);
    companion object { fun from(v: String) = entries.firstOrNull { it.value == v } ?: LOW }
}

// ── Violation ────────────────────────────────────────────────────────────────
@JsonClass(generateAdapter = true)
data class Violation(
    val rule: String,
    val category: String,
    val severity: Int,
    val action: String = "flag",
    val matched: String? = null
) {
    val categoryEnum: ViolationCategory get() = ViolationCategory.from(category)
    val removalMessage: String get() = ViolationCategory.removalMessage(category)
}

// ── Moderation result (from Edge Function) ───────────────────────────────────
@JsonClass(generateAdapter = true)
data class ModerationResult(
    @Json(name = "message_id")       val messageId: String? = null,
    val decision: String,
    @Json(name = "overall_score")    val overallScore: Int = 0,
    @Json(name = "violations_count") val violationsCount: Int = 0,
    @Json(name = "processing_ms")    val processingMs: Int? = null,
    val violations: List<Violation>? = emptyList()
) {
    val decisionEnum get() = ModerationDecision.from(decision)
    val isRemoved    get() = decisionEnum == ModerationDecision.REMOVED || decisionEnum == ModerationDecision.ESCALATED
    val isFlagged    get() = decisionEnum == ModerationDecision.FLAGGED
    val isAllowed    get() = decisionEnum == ModerationDecision.ALLOWED
    val primaryViolation get() = violations?.maxByOrNull { it.severity }
}

// ── Moderation rule ──────────────────────────────────────────────────────────
@JsonClass(generateAdapter = true)
data class ModerationRule(
    val id: String,
    @Json(name = "rule_key")     val ruleKey: String,
    val category: String,
    val pattern: String,
    @Json(name = "pattern_type") val patternType: String = "regex",
    val severity: Int,
    val action: String,
    val description: String? = null,
    @Json(name = "is_active")    val isActive: Boolean = true,
    @Json(name = "applies_to")   val appliesTo: List<String> = emptyList()
)

// ── Moderation log ───────────────────────────────────────────────────────────
@JsonClass(generateAdapter = true)
data class ModerationLog(
    val id: String,
    @Json(name = "content_type")   val contentType: String,
    @Json(name = "content_id")     val contentId: String,
    @Json(name = "user_id")        val userId: String?,
    @Json(name = "overall_score")  val overallScore: Int,
    val decision: String,
    val violations: List<Violation>? = emptyList(),
    @Json(name = "processing_ms")  val processingMs: Int? = null,
    @Json(name = "created_at")     val createdAt: String
)

// ── User risk scores ─────────────────────────────────────────────────────────
@JsonClass(generateAdapter = true)
data class UserRiskScore(
    @Json(name = "user_id")              val userId: String,
    @Json(name = "spam_score")           val spamScore: Int = 0,
    @Json(name = "fraud_score")          val fraudScore: Int = 0,
    @Json(name = "abuse_score")          val abuseScore: Int = 0,
    @Json(name = "trust_score")          val trustScore: Int = 100,
    @Json(name = "seller_risk_score")    val sellerRiskScore: Int = 0,
    @Json(name = "total_violations")     val totalViolations: Int = 0,
    @Json(name = "severe_violations")    val severeViolations: Int = 0,
    @Json(name = "off_platform_attempts") val offPlatformAttempts: Int = 0,
    @Json(name = "risk_level")           val riskLevel: String = "low",
    @Json(name = "is_suspended")         val isSuspended: Boolean = false,
    @Json(name = "is_shadow_banned")     val isShadowBanned: Boolean = false,
    @Json(name = "last_violation_at")    val lastViolationAt: String? = null,
    @Json(name = "updated_at")           val updatedAt: String? = null
) {
    val riskLevelEnum get() = RiskLevel.from(riskLevel)
    val trustLabel get() = when {
        trustScore >= 90 -> "Excellent"
        trustScore >= 70 -> "Good"
        trustScore >= 50 -> "Fair"
        trustScore >= 30 -> "Poor"
        else             -> "Critical"
    }
}

// ── User suspension ──────────────────────────────────────────────────────────
@JsonClass(generateAdapter = true)
data class UserSuspension(
    val id: String,
    @Json(name = "user_id")          val userId: String,
    @Json(name = "suspension_type")  val suspensionType: String = "messaging",
    val reason: String,
    @Json(name = "violation_category") val violationCategory: String? = null,
    @Json(name = "duration_hours")   val durationHours: Int,
    @Json(name = "started_at")       val startedAt: String,
    @Json(name = "expires_at")       val expiresAt: String,
    @Json(name = "is_permanent")     val isPermanent: Boolean = false,
    @Json(name = "is_active")        val isActive: Boolean = true,
    @Json(name = "offense_number")   val offenseNumber: Int = 1
) {
    fun remainingMillis(): Long {
        return try {
            val expiry = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
                .parse(expiresAt.take(19))?.time ?: 0L
            maxOf(0L, expiry - System.currentTimeMillis())
        } catch (e: Exception) { 0L }
    }

    fun remainingDisplay(): String {
        val ms = remainingMillis()
        if (ms <= 0) return "Expired"
        val hours   = ms / 3_600_000
        val minutes = (ms % 3_600_000) / 60_000
        return "%02dh %02dm".format(hours, minutes)
    }
}

// ── Violation history ────────────────────────────────────────────────────────
@JsonClass(generateAdapter = true)
data class ViolationHistoryItem(
    val id: String,
    @Json(name = "user_id")             val userId: String,
    @Json(name = "violation_category")  val violationCategory: String,
    val severity: Int,
    @Json(name = "content_type")        val contentType: String,
    @Json(name = "action_taken")        val actionTaken: String?,
    @Json(name = "is_severe")           val isSevere: Boolean = false,
    @Json(name = "created_at")          val createdAt: String
)

// ── Appeal ───────────────────────────────────────────────────────────────────
@JsonClass(generateAdapter = true)
data class Appeal(
    val id: String? = null,
    @Json(name = "user_id")        val userId: String,
    @Json(name = "log_id")         val logId: String? = null,
    @Json(name = "action_id")      val actionId: String? = null,
    @Json(name = "content_type")   val contentType: String? = null,
    @Json(name = "content_id")     val contentId: String? = null,
    val reason: String,
    @Json(name = "additional_info") val additionalInfo: String? = null,
    val status: String = "pending",
    @Json(name = "resolution_note") val resolutionNote: String? = null,
    @Json(name = "created_at")     val createdAt: String? = null,
    @Json(name = "updated_at")     val updatedAt: String? = null
) {
    val statusDisplay get() = when (status) {
        "pending"      -> "Under Review"
        "under_review" -> "Under Review"
        "approved"     -> "Approved — Action Lifted"
        "denied"       -> "Denied"
        else           -> status.replaceFirstChar { it.uppercase() }
    }
}

// ── Blocked message ──────────────────────────────────────────────────────────
@JsonClass(generateAdapter = true)
data class BlockedMessage(
    val id: String,
    @Json(name = "original_message_id") val originalMessageId: String?,
    @Json(name = "chat_id")             val chatId: String?,
    @Json(name = "sender_id")           val senderId: String,
    @Json(name = "block_reason")        val blockReason: String,
    @Json(name = "violation_category")  val violationCategory: String?,
    @Json(name = "overall_score")       val overallScore: Int,
    val violations: List<Violation>? = emptyList(),
    @Json(name = "created_at")          val createdAt: String
)

// ── Moderation report ────────────────────────────────────────────────────────
@JsonClass(generateAdapter = true)
data class ModerationReport(
    val id: String? = null,
    @Json(name = "reporter_id")       val reporterId: String,
    @Json(name = "reported_user_id")  val reportedUserId: String,
    @Json(name = "content_type")      val contentType: String? = null,
    @Json(name = "content_id")        val contentId: String? = null,
    val reason: String,
    val description: String? = null,
    val status: String = "pending",
    @Json(name = "created_at")        val createdAt: String? = null
)

// ── Client-side pre-scan result ──────────────────────────────────────────────
data class LocalScanResult(
    val isClean: Boolean,
    val violations: List<Violation>,
    val riskScore: Int,
    val decision: ModerationDecision,
    val primaryCategory: ViolationCategory?
)

// ── Moderation UI state ──────────────────────────────────────────────────────
data class ModerationUiState(
    val activeSuspension: UserSuspension? = null,
    val riskScore: UserRiskScore? = null,
    val violations: List<ViolationHistoryItem> = emptyList(),
    val appeals: List<Appeal> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null
) {
    val isSuspended get() = activeSuspension?.isActive == true && activeSuspension.remainingMillis() > 0
    val remainingTime get() = activeSuspension?.remainingDisplay() ?: ""
}
