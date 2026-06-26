package com.example.privacy

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

// ── Models ────────────────────────────────────────────────────────────────────
@JsonClass(generateAdapter = true)
data class DataExportRequest(
    val id: String? = null,
    @Json(name = "user_id")        val userId: String,
    val status: String = "pending",
    @Json(name = "download_url")   val downloadUrl: String? = null,
    @Json(name = "expires_at")     val expiresAt: String? = null,
    @Json(name = "file_size_bytes") val fileSizeBytes: Long? = null,
    @Json(name = "requested_at")   val requestedAt: String? = null,
    @Json(name = "ready_at")       val readyAt: String? = null
) {
    val isReady get() = status == "ready" && downloadUrl != null
    val isPending get() = status in listOf("pending", "processing")
    val displaySize get() = fileSizeBytes?.let {
        if (it > 1_048_576) "${"%.1f".format(it / 1_048_576.0)} MB"
        else "${"%.1f".format(it / 1024.0)} KB"
    } ?: "—"
}

@JsonClass(generateAdapter = true)
data class AccountDeletionRequest(
    val id: String? = null,
    @Json(name = "user_id")       val userId: String,
    val reason: String? = null,
    val feedback: String? = null,
    val status: String = "pending",
    @Json(name = "scheduled_for") val scheduledFor: String? = null,
    @Json(name = "created_at")    val createdAt: String? = null
) {
    val isPending    get() = status == "pending"
    val isConfirmed  get() = status == "confirmed"
    val isCancellable get() = status in listOf("pending", "confirmed")
    val gracePeriodDisplay get() = scheduledFor?.take(10) ?: "—"
}

data class PrivacyUiState(
    val exportRequest: DataExportRequest? = null,
    val deletionRequest: AccountDeletionRequest? = null,
    val isExportLoading: Boolean = false,
    val isDeletionLoading: Boolean = false,
    val exportSuccess: Boolean = false,
    val deletionStep: DeletionStep = DeletionStep.NONE,
    val error: String? = null
)

enum class DeletionStep { NONE, CONFIRM_REASON, CONFIRM_FINAL, SUBMITTED, CANCELLED }

// ── Repository ────────────────────────────────────────────────────────────────
class PrivacyRepository(
    private val supabaseUrl: String,
    private val supabaseAnonKey: String,
    private val edgeFunctionUrl: String
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private var authToken = supabaseAnonKey

    fun setAuthToken(t: String) { authToken = t }

    private suspend fun get(table: String, query: String): String? = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("$supabaseUrl/rest/v1/$table?$query")
            .header("apikey", supabaseAnonKey).header("Authorization", "Bearer $authToken").get().build()
        try { val r = client.newCall(req).execute(); if (r.isSuccessful) r.body?.string() else null }
        catch (e: Exception) { null }
    }

    private suspend fun post(table: String, json: String): Boolean = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("$supabaseUrl/rest/v1/$table")
            .header("apikey", supabaseAnonKey).header("Authorization", "Bearer $authToken")
            .header("Content-Type", "application/json").header("Prefer", "return=minimal")
            .post(json.toRequestBody("application/json".toMediaType())).build()
        try { client.newCall(req).execute().isSuccessful } catch (e: Exception) { false }
    }

    private suspend fun edgePost(fn: String, json: String): String? = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("$edgeFunctionUrl/$fn")
            .header("Authorization", "Bearer $authToken").header("Content-Type", "application/json")
            .post(json.toRequestBody("application/json".toMediaType())).build()
        try { val r = client.newCall(req).execute(); if (r.isSuccessful) r.body?.string() else null }
        catch (e: Exception) { null }
    }

    // ── Data Export ────────────────────────────────────────────────────────────

    suspend fun requestDataExport(userId: String): DataExportRequest? =
        withContext(Dispatchers.IO) {
            val result = edgePost("data-export", """{"user_id":"$userId","action":"request"}""")
            try {
                result?.let { moshi.adapter(DataExportRequest::class.java).fromJson(it) }
            } catch (e: Exception) { null }
        }

    suspend fun getExportStatus(userId: String): DataExportRequest? =
        withContext(Dispatchers.IO) {
            val json = get("data_export_requests",
                "user_id=eq.$userId&order=requested_at.desc&limit=1") ?: return@withContext null
            parseSingle(json)
        }

    // ── Account Deletion ───────────────────────────────────────────────────────

    suspend fun requestAccountDeletion(
        userId: String, reason: String?, feedback: String?
    ): AccountDeletionRequest? = withContext(Dispatchers.IO) {
        val payload = buildString {
            append("""{"user_id":"$userId","action":"request"""")
            if (reason != null)   append(""","reason":"${reason.replace("\"","\\\"")}" """)
            if (feedback != null) append(""","feedback":"${feedback.replace("\"","\\\"")}" """)
            append("}")
        }
        val result = edgePost("account-deletion", payload) ?: return@withContext null
        try { moshi.adapter(AccountDeletionRequest::class.java).fromJson(result) } catch (e: Exception) { null }
    }

    suspend fun cancelAccountDeletion(userId: String): Boolean {
        val result = edgePost("account-deletion", """{"user_id":"$userId","action":"cancel"}""")
        return result != null
    }

    suspend fun getDeletionRequest(userId: String): AccountDeletionRequest? =
        withContext(Dispatchers.IO) {
            val json = get("account_deletion_requests",
                "user_id=eq.$userId&status=in.(pending,confirmed)&order=created_at.desc&limit=1")
                ?: return@withContext null
            parseSingle(json)
        }

    private inline fun <reified T> parseSingle(json: String): T? = try {
        val t = if (json.startsWith("[")) json.drop(1).dropLast(1).trim() else json
        if (t.isEmpty()) null else moshi.adapter(T::class.java).fromJson(t)
    } catch (e: Exception) { null }
}
