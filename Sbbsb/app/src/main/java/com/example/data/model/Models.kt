package com.example.data.model

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import androidx.room.Entity
import androidx.room.PrimaryKey

// ============================================================================
// AUTH & USER MODELS
// ============================================================================

@JsonClass(generateAdapter = true)
data class User(
    val id: String,
    val email: String,
    @Json(name = "user_metadata") val userMetadata: Map<String, Any>? = null
)

@JsonClass(generateAdapter = true)
data class Session(
    @Json(name = "access_token") val accessToken: String,
    @Json(name = "refresh_token") val refreshToken: String,
    @Json(name = "expires_in") val expiresIn: Long,
    val user: User
)

@JsonClass(generateAdapter = true)
data class AuthResponse(
    @Json(name = "access_token") val accessToken: String?,
    @Json(name = "refresh_token") val refreshToken: String?,
    val user: User?
)

@JsonClass(generateAdapter = true)
data class Profile(
    val id: String,
    val email: String,
    val username: String? = null,
    @Json(name = "full_name") val fullName: String? = null,
    @Json(name = "avatar_url") val avatarUrl: String? = null,
    val bio: String? = null,
    @Json(name = "country_code") val countryCode: String? = "US",
    @Json(name = "country_name") val countryName: String? = "United States",
    val city: String? = null,
    @Json(name = "preferred_currency") val preferredCurrency: String? = "USD",
    @Json(name = "is_email_verified") val isEmailVerified: Boolean = false,
    @Json(name = "is_seller") val isSeller: Boolean = false,
    @Json(name = "created_at") val createdAt: String? = null
)

// ============================================================================
// MARKETPLACE MODELS
// ============================================================================

@Entity(tableName = "categories")
@JsonClass(generateAdapter = true)
data class Category(
    @PrimaryKey val id: String,
    val name: String,
    val slug: String,
    @Json(name = "parent_id") val parentId: String? = null,
    val icon: String? = null
)

@JsonClass(generateAdapter = true)
data class Shop(
    val id: String,
    @Json(name = "owner_id") val ownerId: String,
    @Json(name = "shop_name") val shopName: String,
    @Json(name = "shop_slug") val shopSlug: String,
    @Json(name = "logo_url") val logoUrl: String? = null,
    @Json(name = "banner_url") val bannerUrl: String? = null,
    val description: String? = null,
    @Json(name = "country_code") val countryCode: String? = "US",
    val city: String? = null,
    @Json(name = "created_at") val createdAt: String? = null
)

@JsonClass(generateAdapter = true)
data class Product(
    val id: String,
    @Json(name = "seller_id") val sellerId: String,
    val title: String,
    val slug: String? = null,
    val description: String? = null,
    @Json(name = "category_id") val categoryId: String,
    @Json(name = "subcategory_id") val subcategoryId: String? = null,
    @Json(name = "price_amount") val priceAmount: Double,
    @Json(name = "currency_code") val currencyCode: String,
    @Json(name = "country_code") val countryCode: String,
    @Json(name = "country_name") val countryName: String,
    val city: String,
    val condition: String, // new, like_new, good, fair, poor
    val quantity: Int = 1,
    val status: String = "active", // active, draft, sold, hidden
    @Json(name = "comments_enabled") val commentsEnabled: Boolean = true,
    val negotiable: Boolean = false,
    @Json(name = "created_at") val createdAt: String,
    // Joined objects (not table columns but retrieved via Supabase SELECT embed)
    val profiles: Profile? = null,
    @Json(name = "product_images") val productImages: List<ProductImage>? = emptyList()
)

@JsonClass(generateAdapter = true)
data class ProductImage(
    val id: String,
    @Json(name = "product_id") val productId: String,
    @Json(name = "storage_path") val storagePath: String,
    @Json(name = "sort_order") val sortOrder: Int = 0
)

@JsonClass(generateAdapter = true)
data class ProductComment(
    val id: String,
    @Json(name = "product_id") val productId: String,
    @Json(name = "user_id") val userId: String,
    @Json(name = "parent_comment_id") val parentCommentId: String? = null,
    val content: String,
    val status: String = "approved",
    @Json(name = "created_at") val createdAt: String,
    // Joined author profile
    val profiles: Profile? = null
)

@JsonClass(generateAdapter = true)
data class ProductSave(
    @Json(name = "user_id") val userId: String,
    @Json(name = "product_id") val productId: String,
    @Json(name = "created_at") val createdAt: String? = null,
    val products: Product? = null
)

@JsonClass(generateAdapter = true)
data class ProductReport(
    val id: String? = null,
    @Json(name = "product_id") val productId: String,
    @Json(name = "reporter_id") val reporterId: String?,
    val reason: String,
    val description: String?,
    val status: String = "pending"
)

// ============================================================================
// JOB MODELS
// ============================================================================

@JsonClass(generateAdapter = true)
data class Job(
    val id: String,
    @Json(name = "poster_id") val posterId: String,
    val title: String,
    @Json(name = "company_name") val companyName: String,
    val description: String,
    val requirements: String? = null,
    @Json(name = "location_country") val locationCountry: String,
    @Json(name = "location_city") val locationCity: String,
    @Json(name = "salary_min") val salaryMin: Double? = null,
    @Json(name = "salary_max") val salaryMax: Double? = null,
    @Json(name = "currency_code") val currencyCode: String = "USD",
    @Json(name = "job_type") val jobType: String, // full_time, part_time, contract, freelance, internship, remote
    @Json(name = "application_method") val applicationMethod: String,
    val status: String = "active",
    @Json(name = "created_at") val createdAt: String,
    // Embedded poster profile
    val profiles: Profile? = null
)

// ============================================================================
// CHAT MODELS
// ============================================================================

@JsonClass(generateAdapter = true)
data class Chat(
    val id: String,
    @Json(name = "product_id") val productId: String? = null,
    @Json(name = "created_at") val createdAt: String,
    // Joined fields
    @Json(name = "chat_participants") val chatParticipants: List<ChatParticipant>? = emptyList(),
    val products: Product? = null,
    
    // Extracted / enhanced properties
    val type: String = "product_inquiry", // product_inquiry, shop_chat, job_inquiry, job_application_chat, direct_message
    val shopId: String? = null,
    val jobId: String? = null,
    val applicationId: String? = null,
    val shops: Shop? = null,
    val jobs: Job? = null,
    val lastMessage: String? = null,
    val lastMessageTime: String? = null,
    val isMuted: Boolean = false,
    val isArchived: Boolean = false,
    val isBlocked: Boolean = false,
    val unreadCount: Int = 0
)

@JsonClass(generateAdapter = true)
data class ChatParticipant(
    @Json(name = "chat_id") val chatId: String,
    @Json(name = "user_id") val userId: String,
    val profiles: Profile? = null,
    val roleInChat: String? = null,
    val isMuted: Boolean = false,
    val isArchived: Boolean = false,
    val isBlocked: Boolean = false,
    val unreadCount: Int = 0
)

@JsonClass(generateAdapter = true)
data class Message(
    val id: String,
    @Json(name = "chat_id") val chatId: String,
    @Json(name = "sender_id") val senderId: String,
    val content: String,
    @Json(name = "message_type") val messageType: String = "text",
    @Json(name = "created_at") val createdAt: String,
    @Json(name = "read_at") val readAt: String? = null,
    // Optional joined user profile representing sender
    val profiles: Profile? = null,
    
    // Custom tracking fields
    val replyToMessageId: String? = null,
    val attachmentUrl: String? = null,
    val attachmentName: String? = null,
    val attachmentMimeType: String? = null,
    val attachmentSizeBytes: Long? = null,
    val clientTempId: String? = null,
    val status: String = "sent" // sending, sent, delivered, seen, failed
)

// ============================================================================
// CURRENCY & EXCHANGE RATES
// ============================================================================

@JsonClass(generateAdapter = true)
data class ExchangeRate(
    val id: String? = null,
    @Json(name = "from_currency") val fromCurrency: String,
    @Json(name = "to_currency") val toCurrency: String,
    val rate: Double
)

// ============================================================================
// EDGE FUNCTION API REQUESTS & RESPONSES
// ============================================================================

@JsonClass(generateAdapter = true)
data class StartSignupRequest(
    val email: String,
    val login_needed: Boolean = false, // placeholder
    val confirm_url: String? = null
)

@JsonClass(generateAdapter = true)
data class VerifyOtpRequest(
    val email: String,
    val token: String,
    val type: String = "signup"
)

// ============================================================================
// EXTENDED RETRIEVAL MODELS (REFERRALS, REWARDS, PROMOS, ACHIEVEMENTS)
// ============================================================================

@JsonClass(generateAdapter = true)
data class UserAchievement(
    val id: String? = null,
    @Json(name = "user_id") val userId: String,
    @Json(name = "achievement_key") val achievementKey: String,
    val title: String,
    val description: String,
    @Json(name = "progress_current") val progressCurrent: Int = 0,
    @Json(name = "progress_target") val progressTarget: Int? = null,
    val unlocked: Boolean = false,
    @Json(name = "unlocked_at") val unlockedAt: String? = null,
    @Json(name = "reward_type") val rewardType: String? = null
)

@JsonClass(generateAdapter = true)
data class ReferralCode(
    val id: String? = null,
    @Json(name = "user_id") val userId: String,
    val code: String,
    @Json(name = "is_active") val isActive: Boolean = true
)

@JsonClass(generateAdapter = true)
data class Referral(
    val id: String? = null,
    @Json(name = "inviter_user_id") val inviterUserId: String,
    @Json(name = "invitee_email") val inviteeEmail: String,
    @Json(name = "referral_code") val referralCode: String? = null,
    @Json(name = "referral_token") val referralToken: String? = null,
    @Json(name = "invited_user_id") val invitedUserId: String? = null,
    val status: String = "pending",
    @Json(name = "created_at") val createdAt: String? = null,
    @Json(name = "qualified_at") val qualifiedAt: String? = null
)

@JsonClass(generateAdapter = true)
data class RewardWallet(
    val id: String? = null,
    @Json(name = "user_id") val userId: String,
    @Json(name = "boost_credits") val boostCredits: Int = 0,
    @Json(name = "featured_listing_credits") val featuredListingCredits: Int = 0,
    @Json(name = "promo_credit_balance") val promoCreditBalance: Double = 0.0
)

@JsonClass(generateAdapter = true)
data class RewardTransaction(
    val id: String? = null,
    @Json(name = "user_id") val userId: String,
    @Json(name = "source_type") val sourceType: String, // referral_reward, promo_code, etc.
    @Json(name = "reward_type") val rewardType: String, // boost_credit, etc.
    val amount: Double,
    val description: String? = null,
    @Json(name = "created_at") val createdAt: String? = null
)

@JsonClass(generateAdapter = true)
data class PromoCode(
    val id: String? = null,
    val code: String,
    val description: String? = null,
    @Json(name = "reward_type") val rewardType: String,
    @Json(name = "is_active") val isActive: Boolean = true,
    @Json(name = "expires_at") val expiresAt: String? = null
)

@JsonClass(generateAdapter = true)
data class UserPromoCode(
    val id: String? = null,
    @Json(name = "user_id") val userId: String,
    @Json(name = "promo_code_id") val promoCodeId: String,
    val status: String = "assigned", // assigned, redeemed, expired
    @Json(name = "assigned_at") val assignedAt: String? = null,
    @Json(name = "redeemed_at") val redeemedAt: String? = null,
    // Embed promo details
    @Json(name = "promo_codes") val promoDetails: PromoCode? = null
)

