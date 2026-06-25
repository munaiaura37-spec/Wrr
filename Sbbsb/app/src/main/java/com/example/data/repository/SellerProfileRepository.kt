package com.example.data.repository

import com.example.data.api.SellerProfileApiService
import com.example.data.model.*

/**
 * Repository for all Seller Profile operations.
 * All calls go directly to Supabase via the PostgREST API (no mocks, no local fallback).
 *
 * Pass the Supabase anon key as [apiKey] and the user's JWT as [token]
 * for endpoints that require authentication.
 */
class SellerProfileRepository(
    private val api: SellerProfileApiService,
    private val apiKey: String
) {

    // =========================================================================
    // SELLER IDENTITY
    // =========================================================================

    suspend fun getSellerProfile(sellerId: String): Result<Profile> = runCatching {
        val resp = api.getSellerProfile(apiKey, idFilter = "eq.$sellerId")
        resp.body()?.firstOrNull() ?: error("Seller profile not found")
    }

    suspend fun getShopBySeller(sellerId: String): Result<Shop?> = runCatching {
        val resp = api.getShopBySeller(apiKey, ownerFilter = "eq.$sellerId")
        resp.body()?.firstOrNull()
    }

    suspend fun updateSellerIdentity(
        token: String,
        sellerId: String,
        fields: Map<String, Any?>
    ): Result<Profile> = runCatching {
        val resp = api.updateSellerIdentity(apiKey, "Bearer $token", "eq.$sellerId", fields)
        resp.body()?.firstOrNull() ?: error("Update failed")
    }

    suspend fun updateShopDetails(
        token: String,
        sellerId: String,
        fields: Map<String, Any?>
    ): Result<Shop> = runCatching {
        val resp = api.updateShopDetails(apiKey, "Bearer $token", "eq.$sellerId", fields)
        resp.body()?.firstOrNull() ?: error("Shop update failed")
    }

    // =========================================================================
    // BADGES
    // =========================================================================

    suspend fun getAllBadges(): Result<List<SellerBadge>> = runCatching {
        api.getAllBadges(apiKey).body() ?: emptyList()
    }

    suspend fun getSellerBadges(sellerId: String): Result<List<SellerBadgeAssignment>> = runCatching {
        api.getSellerBadges(apiKey, sellerFilter = "eq.$sellerId").body() ?: emptyList()
    }

    // =========================================================================
    // FOLLOWS
    // =========================================================================

    suspend fun isFollowing(token: String, followerId: String, sellerId: String): Result<Boolean> = runCatching {
        val resp = api.checkFollow(apiKey, "Bearer $token", "eq.$followerId", "eq.$sellerId")
        resp.body()?.isNotEmpty() == true
    }

    suspend fun getFollowers(sellerId: String): Result<List<SellerFollow>> = runCatching {
        api.getFollowers(apiKey, sellerFilter = "eq.$sellerId").body() ?: emptyList()
    }

    suspend fun getFollowing(token: String, followerId: String): Result<List<SellerFollow>> = runCatching {
        api.getFollowing(apiKey, "Bearer $token", followerFilter = "eq.$followerId").body() ?: emptyList()
    }

    suspend fun followSeller(
        token: String,
        followerId: String,
        sellerId: String
    ): Result<Unit> = runCatching {
        api.followSeller(apiKey, "Bearer $token", SellerFollowRequest(followerId, sellerId))
        Unit
    }

    suspend fun unfollowSeller(
        token: String,
        followerId: String,
        sellerId: String
    ): Result<Unit> = runCatching {
        api.unfollowSeller(apiKey, "Bearer $token", "eq.$followerId", "eq.$sellerId")
        Unit
    }

    // =========================================================================
    // FAVORITES
    // =========================================================================

    suspend fun isFavorited(token: String, userId: String, sellerId: String): Result<Boolean> = runCatching {
        api.checkFavorite(apiKey, "Bearer $token", "eq.$userId", "eq.$sellerId").body()?.isNotEmpty() == true
    }

    suspend fun getFavoriteSellers(token: String, userId: String): Result<List<SellerFavorite>> = runCatching {
        api.getFavoriteSellers(apiKey, "Bearer $token", userFilter = "eq.$userId").body() ?: emptyList()
    }

    suspend fun favoriteSeller(token: String, userId: String, sellerId: String): Result<Unit> = runCatching {
        api.favoriteSeller(apiKey, "Bearer $token", mapOf("user_id" to userId, "seller_id" to sellerId))
        Unit
    }

    suspend fun unfavoriteSeller(token: String, userId: String, sellerId: String): Result<Unit> = runCatching {
        api.unfavoriteSeller(apiKey, "Bearer $token", "eq.$userId", "eq.$sellerId")
        Unit
    }

    // =========================================================================
    // BLOCKS
    // =========================================================================

    suspend fun isBlocked(token: String, blockerId: String, blockedId: String): Result<Boolean> = runCatching {
        api.checkBlock(apiKey, "Bearer $token", "eq.$blockerId", "eq.$blockedId").body()?.isNotEmpty() == true
    }

    suspend fun blockSeller(
        token: String,
        blockerId: String,
        blockedId: String,
        reason: String? = null
    ): Result<Unit> = runCatching {
        api.blockSeller(apiKey, "Bearer $token", mapOf(
            "blocker_id" to blockerId,
            "blocked_id" to blockedId,
            "reason" to reason
        ))
        Unit
    }

    suspend fun unblockSeller(token: String, blockerId: String, blockedId: String): Result<Unit> = runCatching {
        api.unblockSeller(apiKey, "Bearer $token", "eq.$blockerId", "eq.$blockedId")
        Unit
    }

    // =========================================================================
    // SELLER REPORTS
    // =========================================================================

    suspend fun reportSeller(
        token: String,
        reporterId: String,
        reportedSellerId: String,
        reason: String,
        description: String? = null
    ): Result<Unit> = runCatching {
        api.reportSeller(apiKey, "Bearer $token", mapOf(
            "reporter_id" to reporterId,
            "reported_seller_id" to reportedSellerId,
            "reason" to reason,
            "description" to description
        ))
        Unit
    }

    // =========================================================================
    // SUSPENSIONS
    // =========================================================================

    suspend fun getActiveSuspensions(sellerId: String): Result<List<SellerSuspension>> = runCatching {
        api.getActiveSuspensions(apiKey, sellerFilter = "eq.$sellerId").body() ?: emptyList()
    }

    // =========================================================================
    // REVIEWS
    // =========================================================================

    suspend fun getSellerReviews(sellerId: String): Result<List<Review>> = runCatching {
        api.getSellerReviews(apiKey, sellerFilter = "eq.$sellerId").body() ?: emptyList()
    }

    suspend fun postReview(
        token: String,
        reviewerId: String,
        sellerId: String,
        productId: String?,
        rating: Int,
        title: String?,
        content: String?
    ): Result<Review> = runCatching {
        val resp = api.postReview(apiKey, "Bearer $token", buildMap {
            put("reviewer_id", reviewerId)
            put("seller_id", sellerId)
            put("rating", rating)
            if (productId != null) put("product_id", productId)
            if (title != null) put("title", title)
            if (content != null) put("content", content)
        })
        resp.body()?.firstOrNull() ?: error("Review post failed")
    }

    suspend fun addSellerReply(
        token: String,
        reviewId: String,
        reply: String,
        repliedAt: String
    ): Result<Unit> = runCatching {
        api.updateReview(apiKey, "Bearer $token", "eq.$reviewId", mapOf(
            "seller_reply" to reply,
            "seller_replied_at" to repliedAt
        ))
        Unit
    }

    suspend fun voteReviewHelpful(
        token: String,
        voterId: String,
        reviewId: String
    ): Result<Unit> = runCatching {
        val alreadyVoted = api.checkHelpfulVote(
            apiKey, "Bearer $token", "eq.$voterId", "eq.$reviewId"
        ).body()?.isNotEmpty() == true

        if (alreadyVoted) {
            api.removeHelpfulVote(apiKey, "Bearer $token", "eq.$voterId", "eq.$reviewId")
        } else {
            api.voteReviewHelpful(apiKey, "Bearer $token", mapOf(
                "voter_id" to voterId,
                "review_id" to reviewId
            ))
        }
        Unit
    }

    // =========================================================================
    // PRODUCTS
    // =========================================================================

    suspend fun getSellerActiveListings(
        sellerId: String,
        order: String = "created_at.desc"
    ): Result<List<Product>> = runCatching {
        api.getSellerActiveListings(apiKey, sellerFilter = "eq.$sellerId", order = order).body() ?: emptyList()
    }

    suspend fun getSellerSoldListings(token: String, sellerId: String): Result<List<Product>> = runCatching {
        api.getSellerSoldListings(apiKey, "Bearer $token", sellerFilter = "eq.$sellerId").body() ?: emptyList()
    }

    suspend fun getSellerFeaturedListings(sellerId: String): Result<List<Product>> = runCatching {
        api.getSellerFeaturedListings(apiKey, sellerFilter = "eq.$sellerId").body() ?: emptyList()
    }

    // =========================================================================
    // PRODUCT VIEWS
    // =========================================================================

    suspend fun logProductView(productId: String, viewerId: String?, sessionId: String?): Result<Unit> = runCatching {
        api.logProductView(apiKey, buildMap {
            put("product_id", productId)
            put("viewer_id", viewerId)
            put("session_id", sessionId)
        })
        Unit
    }

    // =========================================================================
    // SELLER PERFORMANCE
    // =========================================================================

    suspend fun getSellerPerformance(sellerId: String): Result<SellerPerformance?> = runCatching {
        api.getSellerPerformance(apiKey, sellerFilter = "eq.$sellerId").body()?.firstOrNull()
    }

    // =========================================================================
    // USER SETTINGS
    // =========================================================================

    suspend fun getUserSettings(token: String, userId: String): Result<UserSettings?> = runCatching {
        api.getUserSettings(apiKey, "Bearer $token", userFilter = "eq.$userId").body()?.firstOrNull()
    }

    suspend fun updateUserSettings(
        token: String,
        userId: String,
        fields: Map<String, Any>
    ): Result<UserSettings> = runCatching {
        val resp = api.updateUserSettings(apiKey, "Bearer $token", "eq.$userId", fields)
        resp.body()?.firstOrNull() ?: error("Settings update failed")
    }
}
