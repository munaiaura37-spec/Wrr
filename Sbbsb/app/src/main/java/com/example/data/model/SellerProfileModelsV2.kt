package com.example.data.model

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

// ============================================================================
// VACATION MODE
// ============================================================================

@JsonClass(generateAdapter = true)
data class VacationMode(
    @Json(name = "shop_id") val shopId: String,
    @Json(name = "is_active") val isActive: Boolean = false,
    @Json(name = "start_date") val startDate: String? = null,
    @Json(name = "end_date") val endDate: String? = null,
    val message: String? = null,
    @Json(name = "hide_listings") val hideListings: Boolean = true,
    @Json(name = "auto_reply_enabled") val autoReplyEnabled: Boolean = true,
    @Json(name = "activated_at") val activatedAt: String? = null,
    @Json(name = "updated_at") val updatedAt: String? = null
)

@JsonClass(generateAdapter = true)
data class VacationModeRequest(
    @Json(name = "shop_id") val shopId: String,
    val action: String,           // "enable" | "disable" | "get"
    @Json(name = "start_date") val startDate: String? = null,
    @Json(name = "end_date") val endDate: String? = null,
    val message: String? = null,
    @Json(name = "hide_listings") val hideListings: Boolean? = null,
    @Json(name = "auto_reply_enabled") val autoReplyEnabled: Boolean? = null
)

// ============================================================================
// AI KEYS
// ============================================================================

enum class AiProvider(val key: String, val displayName: String, val defaultModel: String, val freeTierNote: String) {
    GEMINI("gemini", "Google Gemini", "gemini-1.5-flash", "Free tier: gemini-1.5-flash"),
    OPENAI("openai", "OpenAI", "gpt-4o-mini", "Paid: gpt-4o-mini (very cheap)"),
    GROQ("groq", "Groq", "llama-3.1-8b-instant", "Free tier: llama-3.1-8b-instant"),
    DEEPSEEK("deepseek", "DeepSeek", "deepseek-chat", "Very affordable: deepseek-chat")
}

@JsonClass(generateAdapter = true)
data class SellerAiKey(
    val id: String? = null,
    @Json(name = "seller_id") val sellerId: String? = null,
    val provider: String,               // gemini | openai | groq | deepseek
    val label: String? = null,
    @Json(name = "is_active") val isActive: Boolean = true,
    @Json(name = "is_verified") val isVerified: Boolean = false,
    @Json(name = "test_status") val testStatus: String = "untested", // untested | ok | failed
    @Json(name = "test_error") val testError: String? = null,
    @Json(name = "last_tested_at") val lastTestedAt: String? = null,
    @Json(name = "created_at") val createdAt: String? = null
)

@JsonClass(generateAdapter = true)
data class SaveAiKeyRequest(
    val action: String = "save",
    val provider: String,
    @Json(name = "api_key") val apiKey: String,
    val label: String? = null
)

@JsonClass(generateAdapter = true)
data class TestAiKeyRequest(
    val action: String = "test",
    @Json(name = "key_id") val keyId: String? = null,
    val provider: String? = null
)

@JsonClass(generateAdapter = true)
data class DeleteAiKeyRequest(
    val action: String = "delete",
    @Json(name = "key_id") val keyId: String
)

@JsonClass(generateAdapter = true)
data class AiKeyTestResult(
    val provider: String,
    val model: String? = null,
    @Json(name = "test_status") val testStatus: String,
    val error: String? = null,
    val message: String? = null
)

// ============================================================================
// AUTO REPLY CONFIG
// ============================================================================

@JsonClass(generateAdapter = true)
data class AutoReplyConfig(
    @Json(name = "shop_id") val shopId: String,
    @Json(name = "is_enabled") val isEnabled: Boolean = false,
    @Json(name = "manual_message") val manualMessage: String = "Thanks for your message! I will get back to you soon.",
    @Json(name = "use_ai") val useAi: Boolean = false,
    @Json(name = "ai_provider") val aiProvider: String = "gemini",
    @Json(name = "ai_model") val aiModel: String? = null,
    @Json(name = "ai_system_prompt") val aiSystemPrompt: String? = null,
    @Json(name = "ai_key_id") val aiKeyId: String? = null,
    @Json(name = "trigger_on_first_message") val triggerOnFirstMessage: Boolean = true,
    @Json(name = "trigger_outside_hours") val triggerOutsideHours: Boolean = false,
    @Json(name = "trigger_on_vacation") val triggerOnVacation: Boolean = true,
    @Json(name = "updated_at") val updatedAt: String? = null
)

// ============================================================================
// STORE POLICIES
// ============================================================================

@JsonClass(generateAdapter = true)
data class StorePolicies(
    @Json(name = "shop_id") val shopId: String,
    @Json(name = "returns_accepted") val returnsAccepted: Boolean = true,
    @Json(name = "return_window_days") val returnWindowDays: Int = 7,
    @Json(name = "return_conditions") val returnConditions: String? = null,
    @Json(name = "who_pays_return") val whoPayReturn: String = "buyer",
    @Json(name = "general_policy") val generalPolicy: String? = null,
    @Json(name = "payment_methods") val paymentMethods: List<String> = listOf("cash", "bank_transfer"),
    @Json(name = "dispute_policy") val disputePolicy: String? = null,
    @Json(name = "updated_at") val updatedAt: String? = null
)

// ============================================================================
// DELIVERY INFORMATION
// ============================================================================

@JsonClass(generateAdapter = true)
data class DeliveryInfo(
    @Json(name = "shop_id") val shopId: String,
    @Json(name = "offers_delivery") val offersDelivery: Boolean = false,
    @Json(name = "offers_pickup") val offersPickup: Boolean = true,
    @Json(name = "offers_shipping") val offersShipping: Boolean = false,
    @Json(name = "delivery_radius_km") val deliveryRadiusKm: Int? = null,
    @Json(name = "delivery_fee_flat") val deliveryFeeFlat: Double? = null,
    @Json(name = "free_delivery_above") val freeDeliveryAbove: Double? = null,
    @Json(name = "estimated_days_min") val estimatedDaysMin: Int = 1,
    @Json(name = "estimated_days_max") val estimatedDaysMax: Int = 3,
    @Json(name = "delivery_notes") val deliveryNotes: String? = null,
    @Json(name = "pickup_address") val pickupAddress: String? = null,
    @Json(name = "pickup_instructions") val pickupInstructions: String? = null,
    @Json(name = "shipping_carriers") val shippingCarriers: List<String>? = null,
    @Json(name = "ships_internationally") val shipsInternationally: Boolean = false,
    @Json(name = "international_note") val internationalNote: String? = null,
    @Json(name = "updated_at") val updatedAt: String? = null
)

// ============================================================================
// BUSINESS HOURS
// ============================================================================

@JsonClass(generateAdapter = true)
data class BusinessHour(
    val id: String? = null,
    @Json(name = "shop_id") val shopId: String,
    @Json(name = "day_of_week") val dayOfWeek: Int,   // 0=Sun … 6=Sat
    @Json(name = "is_open") val isOpen: Boolean = true,
    @Json(name = "opens_at") val opensAt: String? = "09:00",
    @Json(name = "closes_at") val closesAt: String? = "18:00",
    val note: String? = null
) {
    val dayName: String get() = listOf("Sunday","Monday","Tuesday","Wednesday","Thursday","Friday","Saturday")[dayOfWeek]
}

// ============================================================================
// SHOP QR CODE
// ============================================================================

@JsonClass(generateAdapter = true)
data class ShopQrCode(
    @Json(name = "shop_id") val shopId: String,
    @Json(name = "qr_data_url") val qrDataUrl: String? = null,
    @Json(name = "target_url") val targetUrl: String,
    @Json(name = "scan_count") val scanCount: Long = 0,
    @Json(name = "last_scanned_at") val lastScannedAt: String? = null,
    @Json(name = "generated_at") val generatedAt: String? = null
)

// ============================================================================
// SELLER ACHIEVEMENTS
// ============================================================================

@JsonClass(generateAdapter = true)
data class SellerAchievementDef(
    val id: String,
    val key: String,
    val title: String,
    val description: String,
    val icon: String,
    @Json(name = "icon_color") val iconColor: String = "#1877F2",
    val category: String = "general",
    val target: Int? = null,
    @Json(name = "reward_type") val rewardType: String? = null,
    @Json(name = "is_active") val isActive: Boolean = true
)

@JsonClass(generateAdapter = true)
data class SellerAchievementProgress(
    val id: String? = null,
    @Json(name = "seller_id") val sellerId: String,
    @Json(name = "achievement_id") val achievementId: String,
    @Json(name = "current_value") val currentValue: Int = 0,
    @Json(name = "is_unlocked") val isUnlocked: Boolean = false,
    @Json(name = "unlocked_at") val unlockedAt: String? = null,
    // Embedded definition
    @Json(name = "seller_achievement_defs") val definition: SellerAchievementDef? = null
)

@JsonClass(generateAdapter = true)
data class AchievementsResponse(
    @Json(name = "seller_id") val sellerId: String,
    @Json(name = "newly_unlocked") val newlyUnlocked: List<String> = emptyList(),
    val achievements: List<SellerAchievementProgress> = emptyList(),
    val summary: AchievementSummary? = null
)

@JsonClass(generateAdapter = true)
data class AchievementSummary(
    val total: Int = 0,
    val unlocked: Int = 0,
    val locked: Int = 0
)

// ============================================================================
// RECENTLY SOLD ITEMS
// ============================================================================

@JsonClass(generateAdapter = true)
data class RecentlySoldItem(
    val id: String? = null,
    @Json(name = "seller_id") val sellerId: String,
    @Json(name = "product_id") val productId: String,
    @Json(name = "sold_at") val soldAt: String,
    @Json(name = "sale_price") val salePrice: Double? = null,
    @Json(name = "currency_code") val currencyCode: String = "USD",
    // Embedded product
    val products: Product? = null
)

// ============================================================================
// TRUST METRICS
// ============================================================================

@JsonClass(generateAdapter = true)
data class SellerTrustMetrics(
    @Json(name = "seller_id") val sellerId: String,
    @Json(name = "trust_score") val trustScore: Int = 0,
    @Json(name = "identity_verification_score") val identityVerificationScore: Int = 0,
    @Json(name = "review_score") val reviewScore: Int = 0,
    @Json(name = "activity_score") val activityScore: Int = 0,
    @Json(name = "completion_score") val completionScore: Int = 0,
    @Json(name = "repeat_buyer_count") val repeatBuyerCount: Int = 0,
    @Json(name = "customer_satisfaction_pct") val customerSatisfactionPct: Double = 0.0,
    @Json(name = "total_unique_buyers") val totalUniqueBuyers: Int = 0,
    @Json(name = "total_completed_sales") val totalCompletedSales: Int = 0,
    @Json(name = "email_verified") val emailVerified: Boolean = false,
    @Json(name = "phone_verified") val phoneVerified: Boolean = false,
    @Json(name = "id_document_verified") val idDocumentVerified: Boolean = false,
    @Json(name = "address_verified") val addressVerified: Boolean = false,
    @Json(name = "days_on_platform") val daysOnPlatform: Int = 0,
    @Json(name = "joined_date_badge") val joinedDateBadge: String = "new",
    @Json(name = "last_calculated_at") val lastCalculatedAt: String? = null,
    @Json(name = "updated_at") val updatedAt: String? = null
) {
    val joinedBadgeLabel: String get() = when (joinedDateBadge) {
        "legend"      -> "Legend Seller"
        "veteran"     -> "Veteran Seller (3+ yrs)"
        "established" -> "Established (1+ yr)"
        "rising"      -> "Rising Seller"
        else          -> "New Seller"
    }

    val trustLevel: String get() = when {
        trustScore >= 85 -> "Excellent"
        trustScore >= 65 -> "Good"
        trustScore >= 40 -> "Fair"
        else             -> "Building"
    }

    val trustLevelColor: Long get() = when {
        trustScore >= 85 -> 0xFF4CAF50
        trustScore >= 65 -> 0xFF2196F3
        trustScore >= 40 -> 0xFFFF9800
        else             -> 0xFF9E9E9E
    }
}

@JsonClass(generateAdapter = true)
data class TrustScoreResponse(
    @Json(name = "seller_id") val sellerId: String,
    @Json(name = "trust_score") val trustScore: Int,
    val breakdown: TrustScoreBreakdown,
    @Json(name = "customer_satisfaction_pct") val customerSatisfactionPct: Double,
    @Json(name = "repeat_buyer_count") val repeatBuyerCount: Int,
    @Json(name = "days_on_platform") val daysOnPlatform: Int,
    @Json(name = "joined_date_badge") val joinedDateBadge: String,
    val metrics: SellerTrustMetrics? = null
)

@JsonClass(generateAdapter = true)
data class TrustScoreBreakdown(
    @Json(name = "identity_score") val identityScore: Int,
    @Json(name = "review_score") val reviewScore: Int,
    @Json(name = "activity_score") val activityScore: Int,
    @Json(name = "completion_score") val completionScore: Int
)

// ============================================================================
// EXTENDED UI STATE for v2 features
// ============================================================================

data class SellerShopManagementState(
    val vacationMode: VacationMode? = null,
    val autoReplyConfig: AutoReplyConfig? = null,
    val aiKeys: List<SellerAiKey> = emptyList(),
    val storePolicies: StorePolicies? = null,
    val deliveryInfo: DeliveryInfo? = null,
    val businessHours: List<BusinessHour> = emptyList(),
    val qrCode: ShopQrCode? = null,
    val achievements: List<SellerAchievementProgress> = emptyList(),
    val recentlySold: List<RecentlySoldItem> = emptyList(),
    val trustMetrics: SellerTrustMetrics? = null,
    val isLoading: Boolean = false,
    val error: String? = null
)
