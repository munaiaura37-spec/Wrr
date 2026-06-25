package com.example.data.api

import com.example.data.model.*
import retrofit2.Response
import retrofit2.http.*

// ============================================================================
// MODERATION API SERVICE — Retrofit interface to Supabase Edge Functions
// Base URL: https://<project>.supabase.co/functions/v1/
// ============================================================================

interface ModerationApiService {

    // ── Message moderation ────────────────────────────────────────────────────
    @POST("moderate-message")
    suspend fun moderateMessage(
        @Body request: ModerateMessageRequest
    ): Response<ModerationResult>

    // ── Listing moderation ────────────────────────────────────────────────────
    @POST("moderate-listing")
    suspend fun moderateListing(
        @Body request: ModerateListingRequest
    ): Response<ModerationResult>

    // ── Profile moderation ────────────────────────────────────────────────────
    @POST("moderate-profile")
    suspend fun moderateProfile(
        @Body request: ModerateProfileRequest
    ): Response<ModerationResult>

    // ── Review moderation ─────────────────────────────────────────────────────
    @POST("moderate-review")
    suspend fun moderateReview(
        @Body request: ModerateReviewRequest
    ): Response<ModerationResult>

    // ── Risk score calculation ────────────────────────────────────────────────
    @POST("calculate-risk")
    suspend fun calculateRisk(
        @Body request: CalculateRiskRequest
    ): Response<UserRiskScore>

    // ── Apply moderation action ───────────────────────────────────────────────
    @POST("apply-moderation")
    suspend fun applyModeration(
        @Body request: ApplyModerationRequest
    ): Response<ApplyModerationResponse>

    // ── Handle appeal ─────────────────────────────────────────────────────────
    @POST("handle-appeal")
    suspend fun handleAppeal(
        @Body request: AppealRequest
    ): Response<AppealResponse>
}

// ── Request / Response bodies ─────────────────────────────────────────────────

data class ModerateMessageRequest(
    val message_id: String,
    val chat_id: String,
    val sender_id: String,
    val content: String
)

data class ModerateListingRequest(
    val listing_id: String,
    val seller_id: String,
    val title: String,
    val description: String,
    val price: Double? = null,
    val category: String? = null
)

data class ModerateProfileRequest(
    val user_id: String,
    val bio: String = "",
    val display_name: String = "",
    val shop_name: String = "",
    val shop_description: String = "",
    val website: String? = null
)

data class ModerateReviewRequest(
    val review_id: String,
    val reviewer_id: String,
    val seller_id: String,
    val content: String,
    val rating: Int
)

data class CalculateRiskRequest(
    val user_id: String
)

data class ApplyModerationRequest(
    val user_id: String,
    val action_type: String,
    val reason: String,
    val violation_category: String? = null,
    val content_id: String? = null,
    val content_type: String? = null,
    val duration_hours: Int? = null,
    val log_id: String? = null
)

data class ApplyModerationResponse(
    val user_id: String,
    val action_type: String,
    val suspension: UserSuspension? = null,
    val expires_at: String? = null,
    val hours: Int? = null
)

data class AppealRequest(
    val action: String, // "submit" | "list" | "review"
    val log_id: String? = null,
    val action_id: String? = null,
    val reason: String? = null,
    val additional_info: String? = null,
    val content_type: String? = null,
    val content_id: String? = null,
    val appeal_id: String? = null,
    val resolution: String? = null,
    val reviewer_note: String? = null
)

data class AppealResponse(
    val appeal: Appeal? = null,
    val appeals: List<Appeal>? = null,
    val message: String? = null
)
