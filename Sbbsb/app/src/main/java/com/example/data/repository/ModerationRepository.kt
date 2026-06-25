package com.example.data.repository

import com.example.data.api.*
import com.example.data.model.*
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.json.*
import retrofit2.Response

// ============================================================================
// MODERATION REPOSITORY
// Single data source for all moderation operations.
// Combines Supabase PostgREST (data reads) + Edge Functions (moderation actions)
// ============================================================================

class ModerationRepository(
    private val supabase: SupabaseClient,
    private val api: ModerationApiService
) {

    // ── Message moderation ────────────────────────────────────────────────────

    suspend fun moderateMessage(
        messageId: String, chatId: String, senderId: String, content: String
    ): ModerationResult? = safeApiCall {
        api.moderateMessage(ModerateMessageRequest(messageId, chatId, senderId, content))
    }

    suspend fun enqueueMessage(
        messageId: String, chatId: String, senderId: String, content: String
    ) {
        try {
            supabase.from("message_moderation_queue").insert(
                buildJsonObject {
                    put("message_id", messageId)
                    put("chat_id", chatId)
                    put("sender_id", senderId)
                    put("content", content)
                    put("status", "pending")
                    put("priority", 5)
                }
            )
        } catch (_: Exception) {}
    }

    // ── Listing moderation ────────────────────────────────────────────────────

    suspend fun moderateListing(
        listingId: String, sellerId: String, title: String,
        description: String, price: Double?
    ): ModerationResult? = safeApiCall {
        api.moderateListing(ModerateListingRequest(listingId, sellerId, title, description, price))
    }

    // ── Profile moderation ────────────────────────────────────────────────────

    suspend fun moderateProfile(
        userId: String, bio: String, displayName: String, shopDescription: String
    ): ModerationResult? = safeApiCall {
        api.moderateProfile(ModerateProfileRequest(userId, bio, displayName, shopDescription))
    }

    // ── Review moderation ─────────────────────────────────────────────────────

    suspend fun moderateReview(
        reviewId: String, reviewerId: String, content: String, rating: Int
    ): ModerationResult? = safeApiCall {
        api.moderateReview(ModerateReviewRequest(reviewId, reviewerId, "", content, rating))
    }

    // ── Risk scores ───────────────────────────────────────────────────────────

    suspend fun getRiskScore(userId: String): UserRiskScore? = try {
        supabase.from("user_risk_scores")
            .select { filter { eq("user_id", userId) } }
            .decodeSingleOrNull<UserRiskScore>()
    } catch (_: Exception) { null }

    suspend fun refreshRiskScores(userId: String): UserRiskScore? = safeApiCall {
        api.calculateRisk(CalculateRiskRequest(userId))
    }

    // ── Suspensions ───────────────────────────────────────────────────────────

    suspend fun getActiveSuspension(userId: String): UserSuspension? = try {
        supabase.from("user_suspensions")
            .select {
                filter {
                    eq("user_id", userId)
                    eq("is_active", true)
                }
                order("created_at", Order.DESCENDING)
                limit(1)
            }
            .decodeSingleOrNull<UserSuspension>()
    } catch (_: Exception) { null }

    suspend fun getAllSuspensions(userId: String): List<UserSuspension> = try {
        supabase.from("user_suspensions")
            .select { filter { eq("user_id", userId) }; order("created_at", Order.DESCENDING) }
            .decodeList<UserSuspension>()
    } catch (_: Exception) { emptyList() }

    // ── Violation history ─────────────────────────────────────────────────────

    suspend fun getViolationHistory(userId: String): List<ViolationHistoryItem> = try {
        supabase.from("violation_history")
            .select { filter { eq("user_id", userId) }; order("created_at", Order.DESCENDING); limit(50) }
            .decodeList<ViolationHistoryItem>()
    } catch (_: Exception) { emptyList() }

    // ── Appeals ───────────────────────────────────────────────────────────────

    suspend fun getAppeals(userId: String): List<Appeal> = try {
        supabase.from("appeals")
            .select { filter { eq("user_id", userId) }; order("created_at", Order.DESCENDING) }
            .decodeList<Appeal>()
    } catch (_: Exception) { emptyList() }

    suspend fun submitAppeal(
        userId: String, logId: String?, actionId: String?,
        reason: String, additionalInfo: String?,
        contentType: String?, contentId: String?
    ): Result<Appeal> = try {
        val response = api.handleAppeal(
            AppealRequest(
                action = "submit",
                log_id = logId,
                action_id = actionId,
                reason = reason,
                additional_info = additionalInfo,
                content_type = contentType,
                content_id = contentId
            )
        )
        if (response.isSuccessful) {
            val appeal = response.body()?.appeal
            if (appeal != null) Result.success(appeal)
            else Result.failure(Exception("Empty response"))
        } else {
            Result.failure(Exception("Appeal failed: ${response.code()}"))
        }
    } catch (e: Exception) {
        Result.failure(e)
    }

    // ── Moderation logs ───────────────────────────────────────────────────────

    suspend fun getModeratedMessages(userId: String): List<BlockedMessage> = try {
        supabase.from("blocked_messages")
            .select { filter { eq("sender_id", userId) }; order("created_at", Order.DESCENDING); limit(30) }
            .decodeList<BlockedMessage>()
    } catch (_: Exception) { emptyList() }

    suspend fun getModerationLogForMessage(messageId: String): ModerationLog? = try {
        supabase.from("moderation_logs")
            .select { filter { eq("content_id", messageId); eq("content_type", "message") } }
            .decodeSingleOrNull<ModerationLog>()
    } catch (_: Exception) { null }

    // ── Reports ───────────────────────────────────────────────────────────────

    suspend fun submitReport(report: ModerationReport): Result<ModerationReport> = try {
        val result = supabase.from("moderation_reports")
            .insert(buildJsonObject {
                put("reporter_id", report.reporterId)
                put("reported_user_id", report.reportedUserId)
                report.contentType?.let { put("content_type", it) }
                report.contentId?.let { put("content_id", it) }
                put("reason", report.reason)
                report.description?.let { put("description", it) }
            })
            .decodeSingleOrNull<ModerationReport>()
        if (result != null) Result.success(result)
        else Result.failure(Exception("Insert returned no data"))
    } catch (e: Exception) {
        Result.failure(e)
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private suspend fun <T> safeApiCall(block: suspend () -> Response<T>): T? {
        return try {
            val response = block()
            if (response.isSuccessful) response.body() else null
        } catch (_: Exception) { null }
    }
}
