package com.example.data.api

import com.example.data.model.*
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.*

interface SellerProfileApiServiceV2 {

    // =========================================================================
    // VACATION MODE (via Edge Function)
    // =========================================================================

    @POST("functions/v1/vacation-mode")
    suspend fun vacationModeAction(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Body body: VacationModeRequest
    ): Response<Map<String, Any>>

    @GET("rest/v1/vacation_mode")
    suspend fun getVacationMode(
        @Header("apikey") apiKey: String,
        @Query("shop_id") shopIdFilter: String,
        @Query("select") select: String = "*"
    ): Response<List<VacationMode>>

    // =========================================================================
    // AI KEYS (via Edge Function — raw_key never returned to client)
    // =========================================================================

    @POST("functions/v1/manage-ai-keys")
    suspend fun manageAiKeys(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Body body: Map<String, Any?>
    ): Response<Map<String, Any>>

    // =========================================================================
    // AUTO REPLY CONFIG
    // =========================================================================

    @GET("rest/v1/auto_reply_configs")
    suspend fun getAutoReplyConfig(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("shop_id") shopIdFilter: String,
        @Query("select") select: String = "*"
    ): Response<List<AutoReplyConfig>>

    @PATCH("rest/v1/auto_reply_configs")
    @Headers("Prefer: return=representation")
    suspend fun updateAutoReplyConfig(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("shop_id") shopIdFilter: String,
        @Body body: Map<String, Any?>
    ): Response<List<AutoReplyConfig>>

    @POST("rest/v1/auto_reply_configs")
    @Headers("Prefer: return=representation")
    suspend fun createAutoReplyConfig(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Body body: Map<String, Any?>
    ): Response<List<AutoReplyConfig>>

    // =========================================================================
    // STORE POLICIES
    // =========================================================================

    @GET("rest/v1/store_policies")
    suspend fun getStorePolicies(
        @Header("apikey") apiKey: String,
        @Query("shop_id") shopIdFilter: String,
        @Query("select") select: String = "*"
    ): Response<List<StorePolicies>>

    @PATCH("rest/v1/store_policies")
    @Headers("Prefer: return=representation")
    suspend fun updateStorePolicies(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("shop_id") shopIdFilter: String,
        @Body body: Map<String, Any?>
    ): Response<List<StorePolicies>>

    // =========================================================================
    // DELIVERY INFO
    // =========================================================================

    @GET("rest/v1/delivery_info")
    suspend fun getDeliveryInfo(
        @Header("apikey") apiKey: String,
        @Query("shop_id") shopIdFilter: String,
        @Query("select") select: String = "*"
    ): Response<List<DeliveryInfo>>

    @PATCH("rest/v1/delivery_info")
    @Headers("Prefer: return=representation")
    suspend fun updateDeliveryInfo(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("shop_id") shopIdFilter: String,
        @Body body: Map<String, Any?>
    ): Response<List<DeliveryInfo>>

    // =========================================================================
    // BUSINESS HOURS
    // =========================================================================

    @GET("rest/v1/business_hours")
    suspend fun getBusinessHours(
        @Header("apikey") apiKey: String,
        @Query("shop_id") shopIdFilter: String,
        @Query("select") select: String = "*",
        @Query("order") order: String = "day_of_week.asc"
    ): Response<List<BusinessHour>>

    @PATCH("rest/v1/business_hours")
    @Headers("Prefer: return=representation")
    suspend fun updateBusinessHour(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("id") idFilter: String,
        @Body body: Map<String, Any?>
    ): Response<List<BusinessHour>>

    @POST("rest/v1/business_hours")
    @Headers("Prefer: return=representation")
    suspend fun upsertBusinessHour(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Header("Prefer") prefer: String = "resolution=merge-duplicates,return=representation",
        @Body body: Map<String, Any?>
    ): Response<List<BusinessHour>>

    // =========================================================================
    // SHOP QR CODE
    // =========================================================================

    @GET("rest/v1/shop_qr_codes")
    suspend fun getShopQrCode(
        @Header("apikey") apiKey: String,
        @Query("shop_id") shopIdFilter: String,
        @Query("select") select: String = "*"
    ): Response<List<ShopQrCode>>

    @PATCH("rest/v1/shop_qr_codes")
    @Headers("Prefer: return=representation")
    suspend fun updateQrCode(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("shop_id") shopIdFilter: String,
        @Body body: Map<String, Any?>
    ): Response<List<ShopQrCode>>

    @POST("rest/v1/shop_qr_codes")
    @Headers("Prefer: return=representation,resolution=merge-duplicates")
    suspend fun upsertQrCode(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Body body: Map<String, Any?>
    ): Response<List<ShopQrCode>>

    // =========================================================================
    // SELLER ACHIEVEMENTS (via Edge Function)
    // =========================================================================

    @POST("functions/v1/seller-achievements")
    suspend fun refreshAchievements(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Body body: Map<String, String>
    ): Response<AchievementsResponse>

    @GET("rest/v1/seller_achievement_progress")
    suspend fun getAchievements(
        @Header("apikey") apiKey: String,
        @Query("seller_id") sellerFilter: String,
        @Query("select") select: String = "*,seller_achievement_defs(*)",
        @Query("order") order: String = "is_unlocked.desc"
    ): Response<List<SellerAchievementProgress>>

    @GET("rest/v1/seller_achievement_defs")
    suspend fun getAllAchievementDefs(
        @Header("apikey") apiKey: String,
        @Query("is_active") isActive: String = "eq.true",
        @Query("select") select: String = "*"
    ): Response<List<SellerAchievementDef>>

    // =========================================================================
    // RECENTLY SOLD ITEMS
    // =========================================================================

    @GET("rest/v1/recently_sold_items")
    suspend fun getRecentlySold(
        @Header("apikey") apiKey: String,
        @Query("seller_id") sellerFilter: String,
        @Query("select") select: String = "*,products(*,product_images(*))",
        @Query("order") order: String = "sold_at.desc",
        @Query("limit") limit: Int = 20
    ): Response<List<RecentlySoldItem>>

    // =========================================================================
    // TRUST METRICS (via Edge Function + direct read)
    // =========================================================================

    @POST("functions/v1/calculate-trust-score")
    suspend fun calculateTrustScore(
        @Header("apikey") apiKey: String,
        @Body body: Map<String, String>
    ): Response<TrustScoreResponse>

    @GET("rest/v1/seller_trust_metrics")
    suspend fun getTrustMetrics(
        @Header("apikey") apiKey: String,
        @Query("seller_id") sellerFilter: String,
        @Query("select") select: String = "*"
    ): Response<List<SellerTrustMetrics>>

    @PATCH("rest/v1/seller_trust_metrics")
    @Headers("Prefer: return=representation")
    suspend fun updateTrustMetrics(
        @Header("apikey") apiKey: String,
        @Header("Authorization") token: String,
        @Query("seller_id") sellerFilter: String,
        @Body body: Map<String, Any?>
    ): Response<List<SellerTrustMetrics>>
}
