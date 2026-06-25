package com.example.trust.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

// ============================================================================
// TRUST & SAFETY ENGINE — COMPLETE MODEL DEFINITIONS
// ============================================================================

// ── Trust Level ───────────────────────────────────────────────────────────────
enum class TrustLevel(val level: Int, val label: String, val description: String) {
    NEW_SELLER(1, "New Seller", "Account recently created, standard moderation applies"),
    VERIFIED_SELLER(2, "Verified Seller", "Identity verified, reduced cooldowns"),
    TRUSTED_SELLER(3, "Trusted Seller", "Established track record, priority approvals"),
    TOP_SELLER(4, "Top Seller", "Elite status, fastest approvals and highest visibility");

    companion object {
        fun from(level: Int) = entries.firstOrNull { it.level == level } ?: NEW_SELLER
        fun fromLabel(label: String) = entries.firstOrNull { it.label == label } ?: NEW_SELLER
    }
}

// ── Risk Range: 0-100 ─────────────────────────────────────────────────────────
enum class RiskBand(val label: String, val color: Long) {
    CLEAN("Clean", 0xFF4CAF50L),
    LOW("Low", 0xFF8BC34AL),
    MEDIUM("Medium", 0xFFFF9800L),
    HIGH("High", 0xFFF44336L),
    CRITICAL("Critical", 0xFF9C27B0L);

    companion object {
        fun from(score: Int) = when {
            score == 0       -> CLEAN
            score <= 20      -> LOW
            score <= 50      -> MEDIUM
            score <= 75      -> HIGH
            else             -> CRITICAL
        }
    }
}

// ── Composite Risk Score Bundle ───────────────────────────────────────────────
@JsonClass(generateAdapter = true)
data class ComprehensiveRiskScore(
    @Json(name = "user_id")              val userId: String,
    @Json(name = "trust_score")          val trustScore: Int = 100,           // 0-100, higher = safer
    @Json(name = "account_risk_score")   val accountRiskScore: Int = 0,       // 0-100, higher = riskier
    @Json(name = "seller_risk_score")    val sellerRiskScore: Int = 0,
    @Json(name = "buyer_risk_score")     val buyerRiskScore: Int = 0,
    @Json(name = "listing_risk_score")   val listingRiskScore: Int = 0,
    @Json(name = "review_risk_score")    val reviewRiskScore: Int = 0,
    @Json(name = "device_risk_score")    val deviceRiskScore: Int = 0,
    @Json(name = "overall_risk_score")   val overallRiskScore: Int = 0,
    @Json(name = "trust_level")          val trustLevel: Int = 1,
    @Json(name = "is_flagged")           val isFlagged: Boolean = false,
    @Json(name = "is_suspended")         val isSuspended: Boolean = false,
    @Json(name = "is_banned")            val isBanned: Boolean = false,
    @Json(name = "updated_at")           val updatedAt: String? = null
) {
    val trustLevelEnum get() = TrustLevel.from(trustLevel)
    val riskBand get() = RiskBand.from(overallRiskScore)
    val trustBand get() = when {
        trustScore >= 90 -> "Excellent"
        trustScore >= 70 -> "Good"
        trustScore >= 50 -> "Fair"
        trustScore >= 30 -> "Poor"
        else             -> "Critical"
    }
}

// ── Device Risk Log ───────────────────────────────────────────────────────────
@JsonClass(generateAdapter = true)
data class DeviceRiskLog(
    val id: String? = null,
    @Json(name = "user_id")               val userId: String,
    @Json(name = "device_id")             val deviceId: String,
    @Json(name = "device_fingerprint")    val deviceFingerprint: String? = null,
    @Json(name = "ip_address")            val ipAddress: String? = null,
    @Json(name = "country_code")          val countryCode: String? = null,
    @Json(name = "city")                  val city: String? = null,
    @Json(name = "latitude")              val latitude: Double? = null,
    @Json(name = "longitude")             val longitude: Double? = null,
    @Json(name = "is_vpn")                val isVpn: Boolean = false,
    @Json(name = "is_proxy")              val isProxy: Boolean = false,
    @Json(name = "is_tor")                val isTor: Boolean = false,
    @Json(name = "is_emulator")           val isEmulator: Boolean = false,
    @Json(name = "is_rooted")             val isRooted: Boolean = false,
    @Json(name = "is_new_device")         val isNewDevice: Boolean = false,
    @Json(name = "accounts_on_device")    val accountsOnDevice: Int = 1,
    @Json(name = "impossible_travel")     val impossibleTravel: Boolean = false,
    @Json(name = "travel_speed_kmh")      val travelSpeedKmh: Double? = null,
    @Json(name = "risk_score")            val riskScore: Int = 0,
    @Json(name = "risk_flags")            val riskFlags: List<String> = emptyList(),
    @Json(name = "created_at")            val createdAt: String? = null
)

// ── Login Risk Log ────────────────────────────────────────────────────────────
@JsonClass(generateAdapter = true)
data class LoginRiskLog(
    val id: String? = null,
    @Json(name = "user_id")               val userId: String,
    @Json(name = "ip_address")            val ipAddress: String? = null,
    @Json(name = "device_id")             val deviceId: String? = null,
    @Json(name = "country_code")          val countryCode: String? = null,
    @Json(name = "city")                  val city: String? = null,
    @Json(name = "success")               val success: Boolean,
    @Json(name = "failure_reason")        val failureReason: String? = null,
    @Json(name = "is_new_location")       val isNewLocation: Boolean = false,
    @Json(name = "is_new_device")         val isNewDevice: Boolean = false,
    @Json(name = "failed_attempts_1h")    val failedAttempts1h: Int = 0,
    @Json(name = "is_credential_stuffing") val isCredentialStuffing: Boolean = false,
    @Json(name = "is_account_sharing")    val isAccountSharing: Boolean = false,
    @Json(name = "risk_score")            val riskScore: Int = 0,
    @Json(name = "action_taken")          val actionTaken: String? = null,  // none, otp_required, temp_restriction, admin_review
    @Json(name = "created_at")            val createdAt: String? = null
)

// ── Signup Risk Log ───────────────────────────────────────────────────────────
@JsonClass(generateAdapter = true)
data class SignupRiskLog(
    val id: String? = null,
    @Json(name = "user_id")               val userId: String? = null,
    @Json(name = "email")                 val email: String,
    @Json(name = "device_id")             val deviceId: String? = null,
    @Json(name = "ip_address")            val ipAddress: String? = null,
    @Json(name = "is_disposable_email")   val isDisposableEmail: Boolean = false,
    @Json(name = "is_temp_email")         val isTempEmail: Boolean = false,
    @Json(name = "accounts_this_device")  val accountsThisDevice: Int = 0,
    @Json(name = "accounts_this_ip")      val accountsThisIp: Int = 0,
    @Json(name = "signup_velocity_24h")   val signupVelocity24h: Int = 0,
    @Json(name = "is_automated")          val isAutomated: Boolean = false,
    @Json(name = "is_fake_profile")       val isFakeProfile: Boolean = false,
    @Json(name = "risk_score")            val riskScore: Int = 0,
    @Json(name = "action_taken")          val actionTaken: String = "none",
    @Json(name = "created_at")            val createdAt: String? = null
)

// ── Listing Risk Log ──────────────────────────────────────────────────────────
@JsonClass(generateAdapter = true)
data class ListingRiskLog(
    val id: String? = null,
    @Json(name = "listing_id")            val listingId: String,
    @Json(name = "seller_id")             val sellerId: String,
    @Json(name = "title")                 val title: String,
    @Json(name = "description")           val description: String? = null,
    @Json(name = "category")             val category: String? = null,
    @Json(name = "price")                 val price: Double? = null,
    @Json(name = "keyword_violations")    val keywordViolations: List<String> = emptyList(),
    @Json(name = "obfuscation_detected")  val obfuscationDetected: Boolean = false,
    @Json(name = "duplicate_detected")    val duplicateDetected: Boolean = false,
    @Json(name = "image_violations")      val imageViolations: List<String> = emptyList(),
    @Json(name = "ai_risk_score")         val aiRiskScore: Int = 0,
    @Json(name = "ai_confidence")         val aiConfidence: Double = 0.0,
    @Json(name = "ai_reason")             val aiReason: String? = null,
    @Json(name = "rule_risk_score")       val ruleRiskScore: Int = 0,
    @Json(name = "final_risk_score")      val finalRiskScore: Int = 0,
    @Json(name = "decision")             val decision: String = "pending",  // approved, rejected, held, reduced_visibility
    @Json(name = "rejection_reason")      val rejectionReason: String? = null,
    @Json(name = "processing_ms")         val processingMs: Long? = null,
    @Json(name = "created_at")            val createdAt: String? = null
)

// ── Moderation Queue ──────────────────────────────────────────────────────────
@JsonClass(generateAdapter = true)
data class ModerationQueueItem(
    val id: String? = null,
    @Json(name = "content_type")          val contentType: String,  // listing, review, profile, message
    @Json(name = "content_id")            val contentId: String,
    @Json(name = "submitter_id")          val submitterId: String,
    @Json(name = "priority")              val priority: Int = 5,  // 1-10, 1 = highest
    @Json(name = "status")                val status: String = "pending",  // pending, processing, completed, escalated
    @Json(name = "assigned_to")           val assignedTo: String? = null,
    @Json(name = "risk_score")            val riskScore: Int = 0,
    @Json(name = "auto_decision")         val autoDecision: String? = null,
    @Json(name = "admin_decision")        val adminDecision: String? = null,
    @Json(name = "admin_note")            val adminNote: String? = null,
    @Json(name = "created_at")            val createdAt: String? = null,
    @Json(name = "completed_at")          val completedAt: String? = null
)

// ── Moderation Decision ────────────────────────────────────────────────────────
@JsonClass(generateAdapter = true)
data class ModerationDecisionRecord(
    val id: String? = null,
    @Json(name = "queue_item_id")         val queueItemId: String,
    @Json(name = "content_type")          val contentType: String,
    @Json(name = "content_id")            val contentId: String,
    @Json(name = "decision")              val decision: String,  // approved, rejected, held, reduced_visibility
    @Json(name = "decided_by")            val decidedBy: String,  // auto, admin:{user_id}
    @Json(name = "reason")                val reason: String? = null,
    @Json(name = "rule_violations")       val ruleViolations: List<String> = emptyList(),
    @Json(name = "ai_recommendation")     val aiRecommendation: String? = null,
    @Json(name = "final_risk_score")      val finalRiskScore: Int = 0,
    @Json(name = "seller_notified")       val sellerNotified: Boolean = false,
    @Json(name = "created_at")            val createdAt: String? = null
)

// ── Moderation Appeal ─────────────────────────────────────────────────────────
@JsonClass(generateAdapter = true)
data class ModerationAppeal(
    val id: String? = null,
    @Json(name = "decision_id")           val decisionId: String,
    @Json(name = "appellant_id")          val appellantId: String,
    @Json(name = "content_type")          val contentType: String,
    @Json(name = "content_id")            val contentId: String,
    @Json(name = "appeal_reason")         val appealReason: String,
    @Json(name = "additional_info")       val additionalInfo: String? = null,
    @Json(name = "evidence_urls")         val evidenceUrls: List<String> = emptyList(),
    @Json(name = "status")                val status: String = "pending",  // pending, under_review, approved, rejected, escalated
    @Json(name = "admin_decision")        val adminDecision: String? = null,
    @Json(name = "admin_note")            val adminNote: String? = null,
    @Json(name = "reviewed_by")           val reviewedBy: String? = null,
    @Json(name = "created_at")            val createdAt: String? = null,
    @Json(name = "updated_at")            val updatedAt: String? = null
) {
    val statusDisplay get() = when (status) {
        "pending"      -> "Under Review"
        "under_review" -> "In Progress"
        "approved"     -> "Appeal Approved"
        "rejected"     -> "Appeal Denied"
        "escalated"    -> "Escalated to Senior Admin"
        else           -> status.replaceFirstChar { it.uppercase() }
    }
}

// ── Review Risk Log ───────────────────────────────────────────────────────────
@JsonClass(generateAdapter = true)
data class ReviewRiskLog(
    val id: String? = null,
    @Json(name = "review_id")             val reviewId: String,
    @Json(name = "reviewer_id")           val reviewerId: String,
    @Json(name = "reviewed_entity_id")    val reviewedEntityId: String,
    @Json(name = "reviewed_entity_type")  val reviewedEntityType: String,  // product, seller, buyer
    @Json(name = "rating")                val rating: Int,
    @Json(name = "content")               val content: String,
    @Json(name = "reviewer_score")        val reviewerScore: Int = 0,
    @Json(name = "authenticity_score")    val authenticityScore: Int = 100,
    @Json(name = "spam_detected")         val spamDetected: Boolean = false,
    @Json(name = "fake_review_detected")  val fakeReviewDetected: Boolean = false,
    @Json(name = "abuse_detected")        val abuseDetected: Boolean = false,
    @Json(name = "manipulation_detected") val manipulationDetected: Boolean = false,
    @Json(name = "risk_score")            val riskScore: Int = 0,
    @Json(name = "decision")             val decision: String = "approved",
    @Json(name = "created_at")            val createdAt: String? = null
)

// ── Seller Trust Level ─────────────────────────────────────────────────────────
@JsonClass(generateAdapter = true)
data class SellerTrustLevel(
    val id: String? = null,
    @Json(name = "seller_id")             val sellerId: String,
    @Json(name = "trust_level")           val trustLevel: Int = 1,
    @Json(name = "total_listings")        val totalListings: Int = 0,
    @Json(name = "approved_listings")     val approvedListings: Int = 0,
    @Json(name = "rejected_listings")     val rejectedListings: Int = 0,
    @Json(name = "total_sales")           val totalSales: Int = 0,
    @Json(name = "avg_rating")            val avgRating: Float = 0f,
    @Json(name = "violation_count")       val violationCount: Int = 0,
    @Json(name = "cooldown_hours")        val cooldownHours: Int = 0,
    @Json(name = "next_listing_allowed_at") val nextListingAllowedAt: String? = null,
    @Json(name = "is_verified")           val isVerified: Boolean = false,
    @Json(name = "is_restricted")         val isRestricted: Boolean = false,
    @Json(name = "updated_at")            val updatedAt: String? = null
) {
    val trustLevelEnum get() = TrustLevel.from(trustLevel)
    val canPostNow: Boolean get() {
        if (nextListingAllowedAt == null) return true
        return try {
            val allowed = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
                .parse(nextListingAllowedAt.take(19))?.time ?: 0L
            System.currentTimeMillis() >= allowed
        } catch (e: Exception) { true }
    }
    val cooldownRemaining: Long get() {
        if (nextListingAllowedAt == null) return 0L
        return try {
            val allowed = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
                .parse(nextListingAllowedAt.take(19))?.time ?: 0L
            maxOf(0L, allowed - System.currentTimeMillis())
        } catch (e: Exception) { 0L }
    }
    fun cooldownDisplay(): String {
        val ms = cooldownRemaining
        if (ms <= 0) return "Ready"
        val h = ms / 3_600_000
        val m = (ms % 3_600_000) / 60_000
        return if (h > 0) "${h}h ${m}m remaining" else "${m}m remaining"
    }
}

// ── Seller Cooldown Config ─────────────────────────────────────────────────────
data class CooldownConfig(
    val listingNumber: Int,
    val cooldownHours: Int,
    val trustLevel: TrustLevel
) {
    companion object {
        fun forUnverified(listingNumber: Int): Int = when {
            listingNumber <= 1 -> 0      // First listing: instant
            listingNumber == 2 -> 2      // Second: 2 hours
            listingNumber == 3 -> 5      // Third: 5 hours
            else               -> 8     // 4+: 8 hours (admin configurable)
        }
        fun forVerified(listingNumber: Int): Int = when {
            listingNumber <= 2 -> 0
            listingNumber == 3 -> 1
            else               -> 2
        }
        fun forTrusted(listingNumber: Int): Int = when {
            listingNumber <= 5 -> 0
            else               -> 1
        }
        fun forTop(listingNumber: Int): Int = 0  // Top sellers: no cooldown
    }
}

// ── Device Info (from Android device) ─────────────────────────────────────────
data class DeviceInfo(
    val deviceId: String,
    val manufacturer: String? = null,
    val model: String? = null,
    val androidVersion: String? = null,
    val isEmulator: Boolean = false,
    val isRooted: Boolean = false,
    val appVersion: String? = null
)

// ── Location Snapshot ──────────────────────────────────────────────────────────
data class LocationSnapshot(
    val countryCode: String,
    val city: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val timestamp: Long = System.currentTimeMillis()
)

// ── Impossible Travel Detection ────────────────────────────────────────────────
data class ImpossibleTravelResult(
    val detected: Boolean,
    val speedKmh: Double? = null,
    val fromCountry: String? = null,
    val toCountry: String? = null,
    val intervalMinutes: Long? = null
)

// ── Product Moderation Pipeline Result ────────────────────────────────────────
data class ProductModerationResult(
    val listingId: String,
    val decision: ProductModerationDecision,
    val riskScore: Int,
    val ruleViolations: List<String>,
    val aiScore: Int,
    val aiReason: String?,
    val rejectionReason: String?,
    val processingMs: Long
)

enum class ProductModerationDecision(val label: String, val userMessage: String) {
    APPROVED("approved", "Your product is now live on the marketplace."),
    REDUCED_VISIBILITY("reduced_visibility", "Your product has been published with limited visibility pending review."),
    HELD_FOR_REVIEW("held_for_review", "Your product is pending admin review and will be published once approved."),
    REJECTED("rejected", "Your product could not be published because it may violate marketplace policies.");

    val isPublished get() = this == APPROVED || this == REDUCED_VISIBILITY
}

// ── Groq AI Moderation Request/Response ───────────────────────────────────────
@JsonClass(generateAdapter = true)
data class GroqModerationRequest(
    val title: String,
    val description: String,
    val category: String? = null,
    @Json(name = "seller_trust_level") val sellerTrustLevel: Int = 1,
    @Json(name = "seller_violations")  val sellerViolations: Int = 0,
    val tags: List<String> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GroqModerationResponse(
    @Json(name = "risk_score")         val riskScore: Int,
    @Json(name = "confidence_score")   val confidenceScore: Double,
    @Json(name = "moderation_reason")  val moderationReason: String,
    @Json(name = "recommended_action") val recommendedAction: String,  // approve, reduce_visibility, hold, reject
    @Json(name = "categories_flagged") val categoriesFlagged: List<String> = emptyList()
)

// ── Feed Monitoring Event ──────────────────────────────────────────────────────
data class FeedMonitorEvent(
    val eventType: FeedEventType,
    val contentId: String,
    val contentType: String,
    val userId: String,
    val riskScore: Int,
    val timestamp: Long = System.currentTimeMillis()
)

enum class FeedEventType {
    REVIEW_CREATED, PRODUCT_POSTED, MESSAGE_SENT, PROFILE_UPDATED,
    LOGIN_ATTEMPT, DEVICE_DETECTED, SIGNUP_DETECTED, REPORT_RECEIVED
}

// ── Admin Action ───────────────────────────────────────────────────────────────
@JsonClass(generateAdapter = true)
data class AdminAction(
    val id: String? = null,
    @Json(name = "admin_id")     val adminId: String,
    @Json(name = "target_id")    val targetId: String,
    @Json(name = "action_type")  val actionType: String,  // warn, restrict, ban, unban, approve, reject
    @Json(name = "content_type") val contentType: String? = null,
    @Json(name = "content_id")   val contentId: String? = null,
    val reason: String,
    val note: String? = null,
    @Json(name = "created_at")   val createdAt: String? = null
)

// ── Audit Log ─────────────────────────────────────────────────────────────────
@JsonClass(generateAdapter = true)
data class AuditLog(
    val id: String? = null,
    @Json(name = "actor_id")    val actorId: String,
    @Json(name = "actor_type")  val actorType: String,  // user, admin, system
    val action: String,
    @Json(name = "target_type") val targetType: String,
    @Json(name = "target_id")   val targetId: String,
    val metadata: Map<String, String>? = null,
    @Json(name = "ip_address")  val ipAddress: String? = null,
    @Json(name = "created_at")  val createdAt: String? = null
)

// ── Trust Safety Dashboard UI State ──────────────────────────────────────────
data class TrustSafetyUiState(
    val riskScores: ComprehensiveRiskScore? = null,
    val sellerTrustLevel: SellerTrustLevel? = null,
    val deviceLogs: List<DeviceRiskLog> = emptyList(),
    val loginLogs: List<LoginRiskLog> = emptyList(),
    val listingLogs: List<ListingRiskLog> = emptyList(),
    val reviewLogs: List<ReviewRiskLog> = emptyList(),
    val appeals: List<ModerationAppeal> = emptyList(),
    val queueItems: List<ModerationQueueItem> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
    val lastRefreshed: Long? = null
)

// ── Moderation Dashboard State (Admin) ────────────────────────────────────────
data class AdminModerationUiState(
    val pendingQueue: List<ModerationQueueItem> = emptyList(),
    val pendingAppeals: List<ModerationAppeal> = emptyList(),
    val recentDecisions: List<ModerationDecisionRecord> = emptyList(),
    val stats: ModerationStats = ModerationStats(),
    val isLoading: Boolean = false,
    val error: String? = null
)

data class ModerationStats(
    val totalPending: Int = 0,
    val totalApproved: Int = 0,
    val totalRejected: Int = 0,
    val totalAppeals: Int = 0,
    val avgProcessingMs: Long = 0,
    val highRiskItems: Int = 0
)
