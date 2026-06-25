package com.example.data.model

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

// ============================================================================
// SELLER BADGE MODELS
// ============================================================================

@JsonClass(generateAdapter = true)
data class SellerBadge(
    val id: String,
    val key: String,
    val name: String,
    val description: String? = null,
    @Json(name = "icon_type") val iconType: String = "material",
    val icon: String,
    @Json(name = "icon_url") val iconUrl: String? = null,
    @Json(name = "color_hex") val colorHex: String = "#1877F2",
    @Json(name = "badge_tier") val badgeTier: String = "standard",
    @Json(name = "is_active") val isActive: Boolean = true
)

@JsonClass(generateAdapter = true)
data class SellerBadgeAssignment(
    val id: String,
    @Json(name = "seller_id") val sellerId: String,
    @Json(name = "badge_id") val badgeId: String,
    @Json(name = "granted_at") val grantedAt: String,
    @Json(name = "expires_at") val expiresAt: String? = null,
    @Json(name = "is_active") val isActive: Boolean = true,
    // Embedded badge details
    @Json(name = "seller_badges") val badge: SellerBadge? = null
)

// ============================================================================
// SELLER FOLLOWS / FAVORITES / BLOCKS
// ============================================================================

@JsonClass(generateAdapter = true)
data class SellerFollow(
    @Json(name = "follower_id") val followerId: String,
    @Json(name = "seller_id") val sellerId: String,
    @Json(name = "created_at") val createdAt: String? = null,
    // Embedded seller profile (when querying who you follow)
    val profiles: Profile? = null
)

@JsonClass(generateAdapter = true)
data class SellerFollowRequest(
    @Json(name = "follower_id") val followerId: String,
    @Json(name = "seller_id") val sellerId: String
)

@JsonClass(generateAdapter = true)
data class SellerFavorite(
    @Json(name = "user_id") val userId: String,
    @Json(name = "seller_id") val sellerId: String,
    @Json(name = "created_at") val createdAt: String? = null,
    val profiles: Profile? = null
)

@JsonClass(generateAdapter = true)
data class SellerBlock(
    @Json(name = "blocker_id") val blockerId: String,
    @Json(name = "blocked_id") val blockedId: String,
    val reason: String? = null,
    @Json(name = "created_at") val createdAt: String? = null
)

// ============================================================================
// SELLER REPORT
// ============================================================================

@JsonClass(generateAdapter = true)
data class SellerReport(
    val id: String? = null,
    @Json(name = "reporter_id") val reporterId: String,
    @Json(name = "reported_seller_id") val reportedSellerId: String,
    val reason: String,    // spam | fake_listing | inappropriate | scam | counterfeit | harassment | other
    val description: String? = null,
    val status: String = "pending",
    @Json(name = "created_at") val createdAt: String? = null
)

// ============================================================================
// SELLER SUSPENSION
// ============================================================================

@JsonClass(generateAdapter = true)
data class SellerSuspension(
    val id: String,
    @Json(name = "seller_id") val sellerId: String,
    val reason: String,
    @Json(name = "suspended_at") val suspendedAt: String,
    @Json(name = "expires_at") val expiresAt: String? = null,
    @Json(name = "is_permanent") val isPermanent: Boolean = false,
    @Json(name = "lifted_at") val liftedAt: String? = null
)

// ============================================================================
// REVIEWS
// ============================================================================

@JsonClass(generateAdapter = true)
data class Review(
    val id: String? = null,
    @Json(name = "reviewer_id") val reviewerId: String,
    @Json(name = "seller_id") val sellerId: String,
    @Json(name = "product_id") val productId: String? = null,
    val rating: Int,
    val title: String? = null,
    val content: String? = null,
    @Json(name = "is_verified_purchase") val isVerifiedPurchase: Boolean = false,
    @Json(name = "helpful_count") val helpfulCount: Int = 0,
    @Json(name = "seller_reply") val sellerReply: String? = null,
    @Json(name = "seller_replied_at") val sellerRepliedAt: String? = null,
    val status: String = "active",
    @Json(name = "created_at") val createdAt: String? = null,
    @Json(name = "updated_at") val updatedAt: String? = null,
    // Embedded relations
    val profiles: Profile? = null,
    @Json(name = "review_photos") val photos: List<ReviewPhoto>? = emptyList()
)

@JsonClass(generateAdapter = true)
data class ReviewPhoto(
    val id: String? = null,
    @Json(name = "review_id") val reviewId: String,
    @Json(name = "storage_path") val storagePath: String,
    @Json(name = "sort_order") val sortOrder: Int = 0
)

@JsonClass(generateAdapter = true)
data class ReviewHelpfulVote(
    @Json(name = "voter_id") val voterId: String,
    @Json(name = "review_id") val reviewId: String,
    @Json(name = "created_at") val createdAt: String? = null
)

@JsonClass(generateAdapter = true)
data class ReviewRequest(
    @Json(name = "reviewer_id") val reviewerId: String,
    @Json(name = "seller_id") val sellerId: String,
    @Json(name = "product_id") val productId: String? = null,
    val rating: Int,
    val title: String? = null,
    val content: String? = null
)

@JsonClass(generateAdapter = true)
data class SellerReplyRequest(
    @Json(name = "seller_reply") val sellerReply: String,
    @Json(name = "seller_replied_at") val sellerRepliedAt: String
)

// ============================================================================
// PRODUCT VIEWS
// ============================================================================

@JsonClass(generateAdapter = true)
data class ProductView(
    val id: String? = null,
    @Json(name = "product_id") val productId: String,
    @Json(name = "viewer_id") val viewerId: String? = null,
    @Json(name = "session_id") val sessionId: String? = null,
    @Json(name = "viewed_at") val viewedAt: String? = null
)

// ============================================================================
// SELLER PERFORMANCE
// ============================================================================

@JsonClass(generateAdapter = true)
data class SellerPerformance(
    @Json(name = "seller_id") val sellerId: String,
    @Json(name = "avg_response_time_minutes") val avgResponseTimeMinutes: Int = 0,
    @Json(name = "response_rate_percent") val responseRatePercent: Double = 0.0,
    @Json(name = "listings_approved_percent") val listingsApprovedPercent: Double = 100.0,
    @Json(name = "order_completion_percent") val orderCompletionPercent: Double = 100.0,
    @Json(name = "cancellation_rate_percent") val cancellationRatePercent: Double = 0.0,
    @Json(name = "total_reviews") val totalReviews: Int = 0,
    @Json(name = "avg_rating") val avgRating: Double = 0.0,
    @Json(name = "rating_5_count") val rating5Count: Int = 0,
    @Json(name = "rating_4_count") val rating4Count: Int = 0,
    @Json(name = "rating_3_count") val rating3Count: Int = 0,
    @Json(name = "rating_2_count") val rating2Count: Int = 0,
    @Json(name = "rating_1_count") val rating1Count: Int = 0,
    @Json(name = "active_listings_count") val activeListingsCount: Int = 0,
    @Json(name = "sold_listings_count") val soldListingsCount: Int = 0,
    @Json(name = "total_product_views") val totalProductViews: Long = 0,
    @Json(name = "updated_at") val updatedAt: String? = null
)

// ============================================================================
// USER SETTINGS
// ============================================================================

@JsonClass(generateAdapter = true)
data class UserSettings(
    @Json(name = "user_id") val userId: String,
    // Notifications
    @Json(name = "notif_new_message") val notifNewMessage: Boolean = true,
    @Json(name = "notif_product_sold") val notifProductSold: Boolean = true,
    @Json(name = "notif_new_follower") val notifNewFollower: Boolean = true,
    @Json(name = "notif_new_review") val notifNewReview: Boolean = true,
    @Json(name = "notif_price_drop") val notifPriceDrop: Boolean = true,
    @Json(name = "notif_order_update") val notifOrderUpdate: Boolean = true,
    @Json(name = "notif_promotions") val notifPromotions: Boolean = false,
    // Privacy
    @Json(name = "show_online_status") val showOnlineStatus: Boolean = true,
    @Json(name = "show_last_active") val showLastActive: Boolean = true,
    @Json(name = "show_location") val showLocation: Boolean = true,
    @Json(name = "allow_messages_from") val allowMessagesFrom: String = "everyone",
    @Json(name = "profile_visibility") val profileVisibility: String = "public",
    // Display
    @Json(name = "preferred_language") val preferredLanguage: String = "en",
    @Json(name = "preferred_theme") val preferredTheme: String = "system",
    @Json(name = "updated_at") val updatedAt: String? = null
)

// ============================================================================
// FULL SELLER PROFILE (composite — assembled from multiple tables)
// ============================================================================

data class SellerProfileUiState(
    val profile: Profile? = null,
    val shop: Shop? = null,
    val badges: List<SellerBadgeAssignment> = emptyList(),
    val performance: SellerPerformance? = null,
    val activeListings: List<Product> = emptyList(),
    val soldListings: List<Product> = emptyList(),
    val featuredListings: List<Product> = emptyList(),
    val reviews: List<Review> = emptyList(),
    val isFollowing: Boolean = false,
    val isFavorited: Boolean = false,
    val isBlocked: Boolean = false,
    val suspensions: List<SellerSuspension> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null
)

// ============================================================================
// SORT OPTIONS
// ============================================================================

enum class ProductSortOrder(val queryParam: String, val label: String) {
    NEWEST("created_at.desc", "Newest"),
    OLDEST("created_at.asc", "Oldest"),
    LOWEST_PRICE("price_amount.asc", "Lowest Price"),
    HIGHEST_PRICE("price_amount.desc", "Highest Price"),
    MOST_POPULAR("view_count.desc", "Most Popular")
}

enum class SellerReportReason(val key: String, val label: String) {
    SPAM("spam", "Spam"),
    FAKE_LISTING("fake_listing", "Fake Listing"),
    INAPPROPRIATE("inappropriate", "Inappropriate Content"),
    SCAM("scam", "Scam / Fraud"),
    COUNTERFEIT("counterfeit", "Counterfeit Items"),
    HARASSMENT("harassment", "Harassment"),
    OTHER("other", "Other")
}
