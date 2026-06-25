package com.example.data.api

import com.example.data.model.*
import okhttp3.MultipartBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.*

interface ApiService {

    // ============================================================================
    // SUPABASE AUTHENTICATION ENDPOINTS
    // ============================================================================

    @POST("auth/v1/signup")
    suspend fun signup(
        @Header("apikey") apiKey: String,
        @Body body: Map<String, String>
    ): Response<AuthResponse>

    @POST("auth/v1/token")
    @Headers("Content-Type: application/json")
    suspend fun loginWithPassword(
        @Header("apikey") apiKey: String,
        @Query("grant_type") grantType: String = "password",
        @Body body: Map<String, String>
    ): Response<Session>

    @POST("auth/v1/verify")
    suspend fun verifyOtp(
        @Header("apikey") apiKey: String,
        @Body body: Map<String, String>
    ): Response<Session>

    @POST("auth/v1/recover")
    suspend fun requestPasswordRecovery(
        @Header("apikey") apiKey: String,
        @Body body: Map<String, String>
    ): Response<ResponseBody>

    @PUT("auth/v1/user")
    suspend fun updatePassword(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Body body: Map<String, String>
    ): Response<ResponseBody>


    // ============================================================================
    // POSTGREST DATABASE ENDPOINTS (PROFILES, SHOPS, CATEGORIES)
    // ============================================================================

    @GET("rest/v1/profiles")
    suspend fun getProfile(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("id") filterId: String
    ): Response<List<Profile>>

    @PATCH("rest/v1/profiles")
    @Headers("Prefer: return=representation")
    suspend fun updateProfile(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("id") filterId: String,
        @Body profile: Map<String, String>
    ): Response<List<Profile>>

    @GET("rest/v1/categories")
    suspend fun getCategories(
        @Header("apikey") apiKey: String,
        @Query("select") select: String = "*"
    ): Response<List<Category>>

    @GET("rest/v1/shops")
    suspend fun getShops(
        @Header("apikey") apiKey: String,
        @Query("select") select: String = "*"
    ): Response<List<Shop>>

    @GET("rest/v1/shops")
    suspend fun getShopByOwner(
        @Header("apikey") apiKey: String,
        @Query("owner_id") filterOwnerId: String
    ): Response<List<Shop>>

    @POST("rest/v1/shops")
    @Headers("Prefer: return=representation")
    suspend fun createShop(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Body shop: Map<String, String>
    ): Response<List<Shop>>

    @PATCH("rest/v1/shops")
    @Headers("Prefer: return=representation")
    suspend fun updateShop(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("id") filterId: String,
        @Body shop: Map<String, String>
    ): Response<List<Shop>>


    // ============================================================================
    // POSTGREST DATABASE ENDPOINTS (PRODUCTS & IMAGES)
    // ============================================================================

    @GET("rest/v1/products")
    suspend fun getProducts(
        @Header("apikey") apiKey: String,
        @Query("select") select: String = "*,profiles(*),product_images(*)",
        @Query("status") status: String = "eq.active",
        @Query("order") order: String = "created_at.desc"
    ): Response<List<Product>>

    @GET("rest/v1/products")
    suspend fun getProductsByCategory(
        @Header("apikey") apiKey: String,
        @Query("category_id") categoryId: String,
        @Query("select") select: String = "*,profiles(*),product_images(*)",
        @Query("status") status: String = "eq.active"
    ): Response<List<Product>>

    @GET("rest/v1/products")
    suspend fun getProductsBySeller(
        @Header("apikey") apiKey: String,
        @Query("seller_id") sellerId: String,
        @Query("select") select: String = "*,profiles(*),product_images(*)"
    ): Response<List<Product>>

    @GET("rest/v1/products")
    suspend fun searchProducts(
        @Header("apikey") apiKey: String,
        @Query("title") searchFilter: String, // e.g. ilike.*iphone*
        @Query("select") select: String = "*,profiles(*),product_images(*)",
        @Query("status") status: String = "eq.active"
    ): Response<List<Product>>

    @POST("rest/v1/products")
    @Headers("Prefer: return=representation")
    suspend fun createProduct(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Body product: Map<String, Any>
    ): Response<List<Product>>

    @PATCH("rest/v1/products")
    @Headers("Prefer: return=representation")
    suspend fun updateProduct(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("id") filterId: String,
        @Body product: Map<String, Any>
    ): Response<List<Product>>

    @POST("rest/v1/product_images")
    @Headers("Prefer: return=representation")
    suspend fun addProductImages(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Body image: Map<String, Any>
    ): Response<List<ProductImage>>


    // ============================================================================
    // COMMENTS & SAVES & REPORTS
    // ============================================================================

    @GET("rest/v1/product_comments")
    suspend fun getProductComments(
        @Header("apikey") apiKey: String,
        @Query("product_id") productId: String,
        @Query("select") select: String = "*,profiles(*)"
    ): Response<List<ProductComment>>

    @POST("rest/v1/product_comments")
    @Headers("Prefer: return=representation")
    suspend fun postComment(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Body comment: Map<String, String>
    ): Response<List<ProductComment>>

    @DELETE("rest/v1/product_comments")
    suspend fun deleteComment(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("id") idFilter: String
    ): Response<ResponseBody>

    @GET("rest/v1/product_saves")
    suspend fun getSavedProducts(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("user_id") userId: String,
        @Query("select") select: String = "*,products(*,profiles(*),product_images(*))"
    ): Response<List<ProductSave>>

    @POST("rest/v1/product_saves")
    @Headers("Prefer: return=representation")
    suspend fun saveProduct(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Body body: Map<String, String>
    ): Response<ResponseBody>

    @DELETE("rest/v1/product_saves")
    suspend fun unsaveProduct(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("user_id") userFilter: String,
        @Query("product_id") productFilter: String
    ): Response<ResponseBody>

    @POST("rest/v1/product_reports")
    suspend fun submitReport(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Body report: Map<String, String>
    ): Response<ResponseBody>


    // ============================================================================
    // JOBS ENDPOINTS
    // ============================================================================

    @GET("rest/v1/jobs")
    suspend fun getJobs(
        @Header("apikey") apiKey: String,
        @Query("select") select: String = "*,profiles(*)",
        @Query("status") status: String = "eq.active",
        @Query("order") order: String = "created_at.desc"
    ): Response<List<Job>>

    @POST("rest/v1/jobs")
    @Headers("Prefer: return=representation")
    suspend fun createJob(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Body job: Map<String, Any>
    ): Response<List<Job>>


    // ============================================================================
    // MESSAGES & CHATS ENDPOINTS
    // ============================================================================

    @GET("rest/v1/chats")
    suspend fun getUserChats(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("select") select: String = "*,chat_participants(*,profiles(*)),products(*,profiles(*),product_images(*))"
    ): Response<List<Chat>>

    @POST("rest/v1/chats")
    @Headers("Prefer: return=representation")
    suspend fun createChat(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Body body: Map<String, String> = emptyMap()
    ): Response<List<Chat>>

    @POST("rest/v1/chat_participants")
    suspend fun addChatParticipant(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Body body: Map<String, String>
    ): Response<ResponseBody>

    @GET("rest/v1/messages")
    suspend fun getChatMessages(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("chat_id") chatId: String,
        @Query("select") select: String = "*,profiles(*)",
        @Query("order") order: String = "created_at.asc"
    ): Response<List<Message>>

    @POST("rest/v1/messages")
    @Headers("Prefer: return=representation")
    suspend fun sendMessage(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Body body: Map<String, String>
    ): Response<List<Message>>


    // ============================================================================
    // EXCHANGE RATES ENDPOINTS
    // ============================================================================

    @GET("rest/v1/exchange_rates")
    suspend fun getExchangeRates(
        @Header("apikey") apiKey: String,
        @Query("select") select: String = "*"
    ): Response<List<ExchangeRate>>


    // ============================================================================
    // STORAGE UPLOADS (Binary Upload for product/profile images)
    // ============================================================================

    @POST("storage/v1/object/product-images/{filename}")
    @Headers("Content-Type: image/jpeg")
    suspend fun uploadProductImage(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Path("filename") filename: String,
        @Body binaryData: okhttp3.RequestBody
    ): Response<ResponseBody>


    // ============================================================================
    // EXTENDED PROFILE & REWARDS & REFERRALS ENDPOINTS
    // ============================================================================

    @GET("rest/v1/user_achievements")
    suspend fun getAchievements(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("user_id") filterUserId: String,
        @Query("select") select: String = "*"
    ): Response<List<UserAchievement>>

    @POST("rest/v1/user_achievements")
    suspend fun insertAchievement(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Body body: Map<String, Any>
    ): Response<ResponseBody>

    @PATCH("rest/v1/user_achievements")
    suspend fun updateAchievement(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("id") filterId: String,
        @Body body: Map<String, Any>
    ): Response<ResponseBody>

    @GET("rest/v1/referral_codes")
    suspend fun getReferralCodes(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("user_id") filterUserId: String,
        @Query("select") select: String = "*"
    ): Response<List<ReferralCode>>

    @POST("rest/v1/referral_codes")
    suspend fun createReferralCode(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Body body: Map<String, String>
    ): Response<ResponseBody>

    @GET("rest/v1/referrals")
    suspend fun getReferrals(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("inviter_user_id") filterUserId: String,
        @Query("select") select: String = "*"
    ): Response<List<Referral>>

    @POST("rest/v1/referrals")
    suspend fun createReferral(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Body body: Map<String, Any>
    ): Response<ResponseBody>

    @PATCH("rest/v1/referrals")
    suspend fun updateReferral(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("id") filterId: String,
        @Body body: Map<String, Any>
    ): Response<ResponseBody>

    @GET("rest/v1/reward_wallets")
    suspend fun getRewardWallet(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("user_id") filterUserId: String,
        @Query("select") select: String = "*"
    ): Response<List<RewardWallet>>

    @POST("rest/v1/reward_wallets")
    suspend fun createRewardWallet(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Body body: Map<String, Any>
    ): Response<ResponseBody>

    @PATCH("rest/v1/reward_wallets")
    suspend fun updateRewardWallet(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("id") filterId: String,
        @Body body: Map<String, Any>
    ): Response<ResponseBody>

    @GET("rest/v1/reward_transactions")
    suspend fun getRewardTransactions(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("user_id") filterUserId: String,
        @Query("select") select: String = "*"
    ): Response<List<RewardTransaction>>

    @POST("rest/v1/reward_transactions")
    suspend fun createRewardTransaction(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Body body: Map<String, Any>
    ): Response<ResponseBody>

    @GET("rest/v1/promo_codes")
    suspend fun getPromoCodes(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("select") select: String = "*"
    ): Response<List<PromoCode>>

    @GET("rest/v1/user_promo_codes")
    suspend fun getUserPromoCodes(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("user_id") filterUserId: String,
        @Query("select") select: String = "*,promo_codes(*)"
    ): Response<List<UserPromoCode>>

    @POST("rest/v1/user_promo_codes")
    suspend fun createUserPromoCode(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Body body: Map<String, Any>
    ): Response<ResponseBody>

    @PATCH("rest/v1/user_promo_codes")
    suspend fun updateUserPromoCode(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("id") filterId: String,
        @Body body: Map<String, Any>
    ): Response<ResponseBody>
}
