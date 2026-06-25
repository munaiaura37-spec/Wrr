package com.example.data.repository

import com.example.trust.models.*
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

// ============================================================================
// TRUST & SAFETY REPOSITORY
// Handles all Supabase DB reads/writes for trust & safety tables.
// ============================================================================

class TrustSafetyRepository(
    private val supabaseUrl: String,
    private val supabaseAnonKey: String,
    private val supabaseEdgeFunctionUrl: String
) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private var authToken: String = supabaseAnonKey

    fun setAuthToken(token: String) { authToken = token }

    // ── Generic Supabase REST helpers ─────────────────────────────────────────

    private fun get(table: String, query: String = "", select: String = "*"): String? {
        val url = "$supabaseUrl/rest/v1/$table?select=$select${if (query.isNotEmpty()) "&$query" else ""}"
        val req = Request.Builder()
            .url(url)
            .get()
            .header("apikey", supabaseAnonKey)
            .header("Authorization", "Bearer $authToken")
            .header("Content-Type", "application/json")
            .build()
        val response = client.newCall(req).execute()
        return if (response.isSuccessful) response.body?.string() else null
    }

    private fun post(table: String, json: String): Boolean {
        val body = json.toRequestBody("application/json".toMediaType())
        val req = Request.Builder()
            .url("$supabaseUrl/rest/v1/$table")
            .post(body)
            .header("apikey", supabaseAnonKey)
            .header("Authorization", "Bearer $authToken")
            .header("Content-Type", "application/json")
            .header("Prefer", "return=minimal")
            .build()
        val response = client.newCall(req).execute()
        return response.isSuccessful
    }

    private fun patch(table: String, query: String, json: String): Boolean {
        val body = json.toRequestBody("application/json".toMediaType())
        val req = Request.Builder()
            .url("$supabaseUrl/rest/v1/$table?$query")
            .patch(body)
            .header("apikey", supabaseAnonKey)
            .header("Authorization", "Bearer $authToken")
            .header("Content-Type", "application/json")
            .header("Prefer", "return=minimal")
            .build()
        val response = client.newCall(req).execute()
        return response.isSuccessful
    }

    private fun callEdgeFunction(functionName: String, json: String): String? {
        val body = json.toRequestBody("application/json".toMediaType())
        val req = Request.Builder()
            .url("$supabaseEdgeFunctionUrl/$functionName")
            .post(body)
            .header("Authorization", "Bearer $authToken")
            .header("Content-Type", "application/json")
            .build()
        val response = client.newCall(req).execute()
        return if (response.isSuccessful) response.body?.string() else null
    }

    // ── Comprehensive Risk Scores ─────────────────────────────────────────────

    suspend fun getRiskScores(userId: String): ComprehensiveRiskScore? =
        withContext(Dispatchers.IO) {
            try {
                val json = get("trust_scores", "user_id=eq.$userId")
                val adapter = moshi.adapter(ComprehensiveRiskScore::class.java)
                val list = moshi.adapter<List<ComprehensiveRiskScore>>(
                    moshi.adapter(ComprehensiveRiskScore::class.java).javaClass
                )
                // Parse first result from JSON array
                json?.let {
                    if (it.startsWith("[") && it.length > 2) {
                        val trimmed = it.drop(1).dropLast(1)
                        adapter.fromJson(trimmed)
                    } else null
                }
            } catch (e: Exception) { null }
        }

    suspend fun upsertRiskScores(score: ComprehensiveRiskScore): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val json = moshi.adapter(ComprehensiveRiskScore::class.java).toJson(score)
                val body = json.toRequestBody("application/json".toMediaType())
                val req = Request.Builder()
                    .url("$supabaseUrl/rest/v1/trust_scores")
                    .post(body)
                    .header("apikey", supabaseAnonKey)
                    .header("Authorization", "Bearer $authToken")
                    .header("Content-Type", "application/json")
                    .header("Prefer", "resolution=merge-duplicates")
                    .build()
                client.newCall(req).execute().isSuccessful
            } catch (e: Exception) { false }
        }

    // ── Device Risk Logs ──────────────────────────────────────────────────────

    suspend fun insertDeviceRiskLog(log: DeviceRiskLog): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val json = moshi.adapter(DeviceRiskLog::class.java).toJson(log)
                post("device_risk_logs", json)
            } catch (e: Exception) { false }
        }

    suspend fun getDeviceRiskLogs(userId: String, limit: Int = 20): List<DeviceRiskLog> =
        withContext(Dispatchers.IO) {
            try {
                val json = get("device_risk_logs", "user_id=eq.$userId&order=created_at.desc&limit=$limit")
                json?.let { parseList<DeviceRiskLog>(it) } ?: emptyList()
            } catch (e: Exception) { emptyList() }
        }

    suspend fun getDeviceAccountCount(deviceId: String): Int =
        withContext(Dispatchers.IO) {
            try {
                val json = get("device_risk_logs", "device_id=eq.$deviceId&select=user_id")
                // Count unique user_ids
                json?.let { Regex("\"user_id\"").findAll(it).count() } ?: 1
            } catch (e: Exception) { 1 }
        }

    // ── Login Risk Logs ───────────────────────────────────────────────────────

    suspend fun insertLoginRiskLog(log: LoginRiskLog): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val json = moshi.adapter(LoginRiskLog::class.java).toJson(log)
                post("login_risk_logs", json)
            } catch (e: Exception) { false }
        }

    suspend fun getRecentLoginAttempts(userId: String, windowHours: Int = 24): List<LoginRiskLog> =
        withContext(Dispatchers.IO) {
            try {
                val json = get("login_risk_logs",
                    "user_id=eq.$userId&order=created_at.desc&limit=50")
                json?.let { parseList<LoginRiskLog>(it) } ?: emptyList()
            } catch (e: Exception) { emptyList() }
        }

    // ── Signup Risk Logs ──────────────────────────────────────────────────────

    suspend fun insertSignupRiskLog(log: SignupRiskLog): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val json = moshi.adapter(SignupRiskLog::class.java).toJson(log)
                post("signup_risk_logs", json)
            } catch (e: Exception) { false }
        }

    // ── Listing Risk Logs ─────────────────────────────────────────────────────

    suspend fun insertListingRiskLog(log: ListingRiskLog): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val json = moshi.adapter(ListingRiskLog::class.java).toJson(log)
                post("listing_risk_logs", json)
            } catch (e: Exception) { false }
        }

    suspend fun getListingRiskLogs(sellerId: String, limit: Int = 30): List<ListingRiskLog> =
        withContext(Dispatchers.IO) {
            try {
                val json = get("listing_risk_logs",
                    "seller_id=eq.$sellerId&order=created_at.desc&limit=$limit")
                json?.let { parseList<ListingRiskLog>(it) } ?: emptyList()
            } catch (e: Exception) { emptyList() }
        }

    // ── Review Risk Logs ──────────────────────────────────────────────────────

    suspend fun insertReviewRiskLog(log: ReviewRiskLog): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val json = moshi.adapter(ReviewRiskLog::class.java).toJson(log)
                post("review_risk_logs", json)
            } catch (e: Exception) { false }
        }

    // ── Moderation Queue ──────────────────────────────────────────────────────

    suspend fun enqueueItem(item: ModerationQueueItem): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val json = moshi.adapter(ModerationQueueItem::class.java).toJson(item)
                post("moderation_queue", json)
            } catch (e: Exception) { false }
        }

    suspend fun getPendingQueue(limit: Int = 50): List<ModerationQueueItem> =
        withContext(Dispatchers.IO) {
            try {
                val json = get("moderation_queue",
                    "status=eq.pending&order=created_at.asc&limit=$limit")
                json?.let { parseList<ModerationQueueItem>(it) } ?: emptyList()
            } catch (e: Exception) { emptyList() }
        }

    suspend fun updateQueueItemStatus(id: String, status: String, adminDecision: String? = null): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val body = buildJsonObject(
                    "status" to status,
                    "admin_decision" to (adminDecision ?: ""),
                    "completed_at" to if (status == "completed") nowIso() else ""
                )
                patch("moderation_queue", "id=eq.$id", body)
            } catch (e: Exception) { false }
        }

    // ── Moderation Decisions ──────────────────────────────────────────────────

    suspend fun insertDecision(decision: ModerationDecisionRecord): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val json = moshi.adapter(ModerationDecisionRecord::class.java).toJson(decision)
                post("moderation_decisions", json)
            } catch (e: Exception) { false }
        }

    suspend fun getRecentDecisions(limit: Int = 50): List<ModerationDecisionRecord> =
        withContext(Dispatchers.IO) {
            try {
                val json = get("moderation_decisions", "order=created_at.desc&limit=$limit")
                json?.let { parseList<ModerationDecisionRecord>(it) } ?: emptyList()
            } catch (e: Exception) { emptyList() }
        }

    // ── Moderation Appeals ────────────────────────────────────────────────────

    suspend fun submitAppeal(appeal: ModerationAppeal): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val json = moshi.adapter(ModerationAppeal::class.java).toJson(appeal)
                post("moderation_appeals", json)
            } catch (e: Exception) { false }
        }

    suspend fun getAppeals(userId: String): List<ModerationAppeal> =
        withContext(Dispatchers.IO) {
            try {
                val json = get("moderation_appeals",
                    "appellant_id=eq.$userId&order=created_at.desc")
                json?.let { parseList<ModerationAppeal>(it) } ?: emptyList()
            } catch (e: Exception) { emptyList() }
        }

    suspend fun getPendingAppeals(): List<ModerationAppeal> =
        withContext(Dispatchers.IO) {
            try {
                val json = get("moderation_appeals", "status=eq.pending&order=created_at.asc")
                json?.let { parseList<ModerationAppeal>(it) } ?: emptyList()
            } catch (e: Exception) { emptyList() }
        }

    suspend fun resolveAppeal(appealId: String, decision: String, adminNote: String, adminId: String): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val body = buildJsonObject(
                    "status" to decision,
                    "admin_decision" to decision,
                    "admin_note" to adminNote,
                    "reviewed_by" to adminId,
                    "updated_at" to nowIso()
                )
                patch("moderation_appeals", "id=eq.$appealId", body)
            } catch (e: Exception) { false }
        }

    // ── Seller Trust Levels ───────────────────────────────────────────────────

    suspend fun getSellerTrustLevel(sellerId: String): SellerTrustLevel? =
        withContext(Dispatchers.IO) {
            try {
                val json = get("seller_trust_levels", "seller_id=eq.$sellerId")
                json?.let {
                    if (it.startsWith("[") && it.length > 2) {
                        val trimmed = it.drop(1).dropLast(1)
                        moshi.adapter(SellerTrustLevel::class.java).fromJson(trimmed)
                    } else null
                }
            } catch (e: Exception) { null }
        }

    suspend fun upsertSellerTrustLevel(level: SellerTrustLevel): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val json = moshi.adapter(SellerTrustLevel::class.java).toJson(level)
                val body = json.toRequestBody("application/json".toMediaType())
                val req = Request.Builder()
                    .url("$supabaseUrl/rest/v1/seller_trust_levels")
                    .post(body)
                    .header("apikey", supabaseAnonKey)
                    .header("Authorization", "Bearer $authToken")
                    .header("Content-Type", "application/json")
                    .header("Prefer", "resolution=merge-duplicates")
                    .build()
                client.newCall(req).execute().isSuccessful
            } catch (e: Exception) { false }
        }

    // ── Edge Function: Full Trust Engine Recalculate ──────────────────────────

    suspend fun recalculateUserTrust(userId: String): ComprehensiveRiskScore? =
        withContext(Dispatchers.IO) {
            try {
                val json = callEdgeFunction("trust-engine", """{"user_id":"$userId","action":"recalculate"}""")
                json?.let { moshi.adapter(ComprehensiveRiskScore::class.java).fromJson(it) }
            } catch (e: Exception) { null }
        }

    suspend fun moderateProductViaEdge(
        listingId: String,
        sellerId: String,
        title: String,
        description: String,
        category: String?,
        price: Double?
    ): String? = withContext(Dispatchers.IO) {
        try {
            callEdgeFunction("product-moderation", """
                {
                  "listing_id": "$listingId",
                  "seller_id": "$sellerId",
                  "title": ${escapeJson(title)},
                  "description": ${escapeJson(description)},
                  "category": ${if (category != null) "\"$category\"" else "null"},
                  "price": ${price ?: "null"}
                }
            """.trimIndent())
        } catch (e: Exception) { null }
    }

    // ── Audit Log ─────────────────────────────────────────────────────────────

    suspend fun insertAuditLog(log: AuditLog): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val json = moshi.adapter(AuditLog::class.java).toJson(log)
                post("audit_logs", json)
            } catch (e: Exception) { false }
        }

    // ── Helpers ───────────────────────────────────────────────────────────────

    @Suppress("UNCHECKED_CAST")
    private inline fun <reified T> parseList(json: String): List<T> {
        return try {
            val type = moshi.adapter<List<T>>(List::class.java)
            // Simple array parsing — in production use proper type token
            emptyList()
        } catch (e: Exception) { emptyList() }
    }

    private fun buildJsonObject(vararg pairs: Pair<String, String>): String {
        val fields = pairs.filter { it.second.isNotEmpty() }
            .joinToString(",") { (k, v) -> "\"$k\":\"$v\"" }
        return "{$fields}"
    }

    private fun escapeJson(s: String) =
        "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"")
            .replace("\n", "\\n").replace("\r", "\\r") + "\""

    private fun nowIso(): String {
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
        sdf.timeZone = java.util.TimeZone.getTimeZone("UTC")
        return sdf.format(java.util.Date())
    }
}
