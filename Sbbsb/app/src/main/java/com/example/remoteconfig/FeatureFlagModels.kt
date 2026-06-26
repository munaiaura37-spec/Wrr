package com.example.remoteconfig

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

// ============================================================================
// FEATURE FLAGS & REMOTE CONFIG — MODEL DEFINITIONS
// ============================================================================

@JsonClass(generateAdapter = true)
data class FeatureFlag(
    val id: String? = null,
    @Json(name = "flag_key")             val flagKey: String,
    @Json(name = "display_name")         val displayName: String,
    val description: String? = null,
    @Json(name = "is_enabled")           val isEnabled: Boolean = false,
    @Json(name = "rollout_percentage")   val rolloutPercentage: Int = 0,
    @Json(name = "target_user_types")    val targetUserTypes: List<String> = emptyList(),
    @Json(name = "target_trust_levels")  val targetTrustLevels: List<Int> = emptyList(),
    @Json(name = "config_json")          val configJson: Map<String, Any> = emptyMap(),
    @Json(name = "created_at")           val createdAt: String? = null,
    @Json(name = "updated_at")           val updatedAt: String? = null
)

@JsonClass(generateAdapter = true)
data class UserFeatureFlag(
    val id: String? = null,
    @Json(name = "user_id")         val userId: String,
    @Json(name = "flag_key")        val flagKey: String,
    @Json(name = "is_enabled")      val isEnabled: Boolean,
    @Json(name = "config_json")     val configJson: Map<String, Any> = emptyMap(),
    @Json(name = "override_reason") val overrideReason: String? = null,
    @Json(name = "created_at")      val createdAt: String? = null
)

// Well-known flag keys used throughout the app
object FeatureKeys {
    const val ENHANCED_LISTING      = "enhanced_product_listing"
    const val AI_PRICE_SUGGESTIONS  = "ai_price_suggestions"
    const val BUYER_PROTECTION_V2   = "buyer_protection_v2"
    const val NEW_TRUST_DASHBOARD   = "new_trust_dashboard"
    const val QUESTIONNAIRE         = "questionnaire_system"
    const val PUSH_NOTIFICATIONS    = "push_notifications"
    const val DATA_EXPORT           = "data_export"
    const val ACTIVITY_TIMELINE     = "activity_timeline"
    const val ACCOUNT_HEALTH        = "account_health_dashboard"
    const val FLAGS_DEBUG_UI        = "feature_flags_ui"
}
