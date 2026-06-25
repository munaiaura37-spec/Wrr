package com.example.data.api

import com.example.data.model.*
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.*

interface SellerProfileApiService {

    // =========================================================================
    // SELLER PROFILE — IDENTITY & SHOP
    // =========================================================================

    @GET("rest/v1/profiles")
    suspend fun getSellerProfile(
        @Header("apikey") apiKey: String,
        @Query("id") idFilter: String,
        @Query("select") select: String = "*"
    ): Response<List<Profile>>

    @GET("rest/v1/shops")
    suspend fun getShopBySeller(
        @Header("apikey") apiKey: String,
        @Query("owner_id") ownerFilter: String,
        @Query("select") select: String = "*"
    ): Response<List<Shop>>

    @PATCH("rest/v1/profiles")
    @Headers("Prefer: return=representation")
    suspend fun updateSellerIdentity(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("id") idFilter: String,
        @Body body: Map<String, Any?>
    ): Response<List<Profile>>

    @PATCH("rest/v1/shops")
    @Headers("Prefer: return=representation")
    suspend fun updateShopDetails(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("owner_id") ownerFilter: String,
        @Body body: Map<String, Any?>
    ): Response<List<Shop>>

    // =========================================================================
    // BADGES
    // =========================================================================

    @GET("rest/v1/seller_badges")
    suspend fun getAllBadges(
        @Header("apikey") apiKey: String,
        @Query("select") select: String = "*",
        @Query("is_active") isActive: String = "eq.true"
    ): Response<List<SellerBadge>>

    @GET("rest/v1/seller_badge_assignments")
    suspend fun getSellerBadges(
        @Header("apikey") apiKey: String,
        @Query("seller_id") sellerFilter: String,
        @Query("select") select: String = "*,seller_badges(*)",
        @Query("is_active") isActive: String = "eq.true"
    ): Response<List<SellerBadgeAssignment>>

    // =========================================================================
    // FOLLOWS
    // =========================================================================

    @GET("rest/v1/seller_follows")
    suspend fun checkFollow(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("follower_id") followerFilter: String,
        @Query("seller_id") sellerFilter: String,
        @Query("select") select: String = "follower_id,seller_id"
    ): Response<List<SellerFollow>>

    @GET("rest/v1/seller_follows")
    suspend fun getFollowers(
        @Header("apikey") apiKey: String,
        @Query("seller_id") sellerFilter: String,
        @Query("select") select: String = "*,profiles(*)"
    ): Response<List<SellerFollow>>

    @GET("rest/v1/seller_follows")
    suspend fun getFollowing(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("follower_id") followerFilter: String,
        @Query("select") select: String = "*,profiles(*)"
    ): Response<List<SellerFollow>>

    @POST("rest/v1/seller_follows")
    @Headers("Prefer: return=representation")
    suspend fun followSeller(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Body body: SellerFollowRequest
    ): Response<ResponseBody>

    @DELETE("rest/v1/seller_follows")
    suspend fun unfollowSeller(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("follower_id") followerFilter: String,
        @Query("seller_id") sellerFilter: String
    ): Response<ResponseBody>

    // =========================================================================
    // FAVORITES
    // =========================================================================

    @GET("rest/v1/seller_favorites")
    suspend fun checkFavorite(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("user_id") userFilter: String,
        @Query("seller_id") sellerFilter: String,
        @Query("select") select: String = "user_id,seller_id"
    ): Response<List<SellerFavorite>>

    @GET("rest/v1/seller_favorites")
    suspend fun getFavoriteSellers(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("user_id") userFilter: String,
        @Query("select") select: String = "*,profiles(*)"
    ): Response<List<SellerFavorite>>

    @POST("rest/v1/seller_favorites")
    suspend fun favoriteSeller(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Body body: Map<String, String>
    ): Response<ResponseBody>

    @DELETE("rest/v1/seller_favorites")
    suspend fun unfavoriteSeller(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("user_id") userFilter: String,
        @Query("seller_id") sellerFilter: String
    ): Response<ResponseBody>

    // =========================================================================
    // BLOCKS
    // =========================================================================

    @GET("rest/v1/seller_blocks")
    suspend fun checkBlock(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("blocker_id") blockerFilter: String,
        @Query("blocked_id") blockedFilter: String,
        @Query("select") select: String = "blocker_id,blocked_id"
    ): Response<List<SellerBlock>>

    @POST("rest/v1/seller_blocks")
    suspend fun blockSeller(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Body body: Map<String, String?>
    ): Response<ResponseBody>

    @DELETE("rest/v1/seller_blocks")
    suspend fun unblockSeller(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("blocker_id") blockerFilter: String,
        @Query("blocked_id") blockedFilter: String
    ): Response<ResponseBody>

    // =========================================================================
    // SELLER REPORTS
    // =========================================================================

    @POST("rest/v1/seller_reports")
    suspend fun reportSeller(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Body body: Map<String, String?>
    ): Response<ResponseBody>

    // =========================================================================
    // SUSPENSIONS
    // =========================================================================

    @GET("rest/v1/seller_suspensions")
    suspend fun getActiveSuspensions(
        @Header("apikey") apiKey: String,
        @Query("seller_id") sellerFilter: String,
        @Query("lifted_at") liftedFilter: String = "is.null",
        @Query("select") select: String = "*"
    ): Response<List<SellerSuspension>>

    // =========================================================================
    // REVIEWS
    // =========================================================================

    @GET("rest/v1/reviews")
    suspend fun getSellerReviews(
        @Header("apikey") apiKey: String,
        @Query("seller_id") sellerFilter: String,
        @Query("status") statusFilter: String = "eq.active",
        @Query("select") select: String = "*,profiles(*),review_photos(*)",
        @Query("order") order: String = "created_at.desc"
    ): Response<List<Review>>

    @POST("rest/v1/reviews")
    @Headers("Prefer: return=representation")
    suspend fun postReview(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Body body: Map<String, Any?>
    ): Response<List<Review>>

    @PATCH("rest/v1/reviews")
    @Headers("Prefer: return=representation")
    suspend fun updateReview(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("id") idFilter: String,
        @Body body: Map<String, Any?>
    ): Response<List<Review>>

    @POST("rest/v1/review_photos")
    suspend fun addReviewPhoto(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Body body: Map<String, Any>
    ): Response<ResponseBody>

    @GET("rest/v1/review_helpful_votes")
    suspend fun checkHelpfulVote(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("voter_id") voterFilter: String,
        @Query("review_id") reviewFilter: String,
        @Query("select") select: String = "voter_id,review_id"
    ): Response<List<ReviewHelpfulVote>>

    @POST("rest/v1/review_helpful_votes")
    suspend fun voteReviewHelpful(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Body body: Map<String, String>
    ): Response<ResponseBody>

    @DELETE("rest/v1/review_helpful_votes")
    suspend fun removeHelpfulVote(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("voter_id") voterFilter: String,
        @Query("review_id") reviewFilter: String
    ): Response<ResponseBody>

    // =========================================================================
    // PRODUCTS (for seller's shop tabs)
    // =========================================================================

    @GET("rest/v1/products")
    suspend fun getSellerActiveListings(
        @Header("apikey") apiKey: String,
        @Query("seller_id") sellerFilter: String,
        @Query("status") statusFilter: String = "eq.active",
        @Query("select") select: String = "*,product_images(*)",
        @Query("order") order: String = "created_at.desc"
    ): Response<List<Product>>

    @GET("rest/v1/products")
    suspend fun getSellerSoldListings(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("seller_id") sellerFilter: String,
        @Query("status") statusFilter: String = "eq.sold",
        @Query("select") select: String = "*,product_images(*)",
        @Query("order") order: String = "updated_at.desc"
    ): Response<List<Product>>

    @GET("rest/v1/products")
    suspend fun getSellerFeaturedListings(
        @Header("apikey") apiKey: String,
        @Query("seller_id") sellerFilter: String,
        @Query("is_featured") featuredFilter: String = "eq.true",
        @Query("status") statusFilter: String = "eq.active",
        @Query("select") select: String = "*,product_images(*)"
    ): Response<List<Product>>

    // =========================================================================
    // PRODUCT VIEWS
    // =========================================================================

    @POST("rest/v1/product_views")
    suspend fun logProductView(
        @Header("apikey") apiKey: String,
        @Body body: Map<String, String?>
    ): Response<ResponseBody>

    // =========================================================================
    // SELLER PERFORMANCE
    // =========================================================================

    @GET("rest/v1/seller_performance")
    suspend fun getSellerPerformance(
        @Header("apikey") apiKey: String,
        @Query("seller_id") sellerFilter: String,
        @Query("select") select: String = "*"
    ): Response<List<SellerPerformance>>

    // =========================================================================
    // USER SETTINGS
    // =========================================================================

    @GET("rest/v1/user_settings")
    suspend fun getUserSettings(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("user_id") userFilter: String,
        @Query("select") select: String = "*"
    ): Response<List<UserSettings>>

    @PATCH("rest/v1/user_settings")
    @Headers("Prefer: return=representation")
    suspend fun updateUserSettings(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("user_id") userFilter: String,
        @Body body: Map<String, Any>
    ): Response<List<UserSettings>>

    @POST("rest/v1/user_settings")
    @Headers("Prefer: return=representation")
    suspend fun createUserSettings(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Body body: Map<String, Any>
    ): Response<List<UserSettings>>
}
