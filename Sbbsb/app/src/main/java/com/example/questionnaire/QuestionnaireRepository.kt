package com.example.questionnaire

import com.example.questionnaire.models.*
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
// QUESTIONNAIRE REPOSITORY
// Supabase REST calls for all questionnaire tables.
// ============================================================================

class QuestionnaireRepository(
    private val supabaseUrl: String,
    private val supabaseAnonKey: String,
    private val edgeFunctionUrl: String
) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private var authToken = supabaseAnonKey

    fun setAuthToken(token: String) { authToken = token }

    // ── REST helpers ──────────────────────────────────────────────────────────

    private fun get(table: String, query: String = ""): String? {
        val url = "$supabaseUrl/rest/v1/$table?${query}"
        val req = Request.Builder().url(url).get()
            .header("apikey", supabaseAnonKey)
            .header("Authorization", "Bearer $authToken")
            .header("Content-Type", "application/json")
            .build()
        return try {
            val res = client.newCall(req).execute()
            if (res.isSuccessful) res.body?.string() else null
        } catch (e: Exception) { null }
    }

    private fun post(table: String, json: String, prefer: String = "return=minimal"): Boolean {
        val body = json.toRequestBody("application/json".toMediaType())
        val req = Request.Builder().url("$supabaseUrl/rest/v1/$table").post(body)
            .header("apikey", supabaseAnonKey)
            .header("Authorization", "Bearer $authToken")
            .header("Content-Type", "application/json")
            .header("Prefer", prefer)
            .build()
        return try { client.newCall(req).execute().isSuccessful } catch (e: Exception) { false }
    }

    private fun patch(table: String, query: String, json: String): Boolean {
        val body = json.toRequestBody("application/json".toMediaType())
        val req = Request.Builder().url("$supabaseUrl/rest/v1/$table?$query").patch(body)
            .header("apikey", supabaseAnonKey)
            .header("Authorization", "Bearer $authToken")
            .header("Content-Type", "application/json")
            .header("Prefer", "return=minimal")
            .build()
        return try { client.newCall(req).execute().isSuccessful } catch (e: Exception) { false }
    }

    private fun edgePost(fn: String, json: String): String? {
        val body = json.toRequestBody("application/json".toMediaType())
        val req = Request.Builder().url("$edgeFunctionUrl/$fn").post(body)
            .header("Authorization", "Bearer $authToken")
            .header("Content-Type", "application/json")
            .build()
        return try {
            val res = client.newCall(req).execute()
            if (res.isSuccessful) res.body?.string() else null
        } catch (e: Exception) { null }
    }

    // ── Questionnaire Templates ───────────────────────────────────────────────

    suspend fun getTemplateForTrigger(triggerType: String, userType: String): QuestionnaireTemplate? =
        withContext(Dispatchers.IO) {
            val json = get("questionnaire_templates",
                "trigger_type=eq.$triggerType&is_active=eq.true&order=created_at.desc&limit=1") ?: return@withContext null
            parseSingle<QuestionnaireTemplate>(json)
        }

    suspend fun getAllTemplates(): List<QuestionnaireTemplate> =
        withContext(Dispatchers.IO) {
            parseList(get("questionnaire_templates", "order=created_at.desc") ?: "[]")
        }

    suspend fun insertTemplate(template: QuestionnaireTemplate): Boolean =
        withContext(Dispatchers.IO) {
            val json = moshi.adapter(QuestionnaireTemplate::class.java).toJson(template)
            post("questionnaire_templates", json)
        }

    // ── User State ────────────────────────────────────────────────────────────

    suspend fun getPendingUserStates(userId: String): List<QuestionnaireUserState> =
        withContext(Dispatchers.IO) {
            val json = get("questionnaire_user_state",
                "user_id=eq.$userId&status=neq.completed&status=neq.expired") ?: return@withContext emptyList()
            parseList(json)
        }

    suspend fun getCompletedQuestionnaireIds(userId: String): Set<String> =
        withContext(Dispatchers.IO) {
            val json = get("questionnaire_user_state",
                "user_id=eq.$userId&status=eq.completed&select=questionnaire_id") ?: return@withContext emptySet()
            // Extract questionnaire_id values
            val regex = Regex(""""questionnaire_id"\s*:\s*"([^"]+)"""")
            regex.findAll(json).map { it.groupValues[1] }.toSet()
        }

    suspend fun upsertUserState(state: QuestionnaireUserState): Boolean =
        withContext(Dispatchers.IO) {
            val json = moshi.adapter(QuestionnaireUserState::class.java).toJson(state)
            val body = json.toRequestBody("application/json".toMediaType())
            val req = Request.Builder()
                .url("$supabaseUrl/rest/v1/questionnaire_user_state")
                .post(body)
                .header("apikey", supabaseAnonKey)
                .header("Authorization", "Bearer $authToken")
                .header("Content-Type", "application/json")
                .header("Prefer", "resolution=merge-duplicates,return=minimal")
                .build()
            try { client.newCall(req).execute().isSuccessful } catch (e: Exception) { false }
        }

    suspend fun updateUserStateStatus(
        userId: String,
        questionnaireId: String,
        status: String,
        snoozedUntil: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val fields = buildString {
            append("{\"status\":\"$status\"")
            if (status == "shown")      append(",\"shown_at\":\"${nowIso()}\"")
            if (status == "completed")  append(",\"completed_at\":\"${nowIso()}\"")
            if (status == "dismissed")  append(",\"dismissed_at\":\"${nowIso()}\"")
            if (snoozedUntil != null)   append(",\"snoozed_until\":\"$snoozedUntil\"")
            append("}")
        }
        patch("questionnaire_user_state",
            "user_id=eq.$userId&questionnaire_id=eq.$questionnaireId", fields)
    }

    // ── Responses ─────────────────────────────────────────────────────────────

    suspend fun submitResponses(responses: List<QuestionnaireResponse>): Boolean =
        withContext(Dispatchers.IO) {
            if (responses.isEmpty()) return@withContext true
            try {
                val jsonArray = "[" + responses.joinToString(",") {
                    moshi.adapter(QuestionnaireResponse::class.java).toJson(it)
                } + "]"
                post("questionnaire_responses", jsonArray)
            } catch (e: Exception) { false }
        }

    suspend fun getResponsesForQuestionnaire(questionnaireId: String): List<QuestionnaireResponse> =
        withContext(Dispatchers.IO) {
            parseList(get("questionnaire_responses", "questionnaire_id=eq.$questionnaireId") ?: "[]")
        }

    // ── Analytics ─────────────────────────────────────────────────────────────

    suspend fun triggerAnalyticsUpdate(questionnaireId: String): Boolean =
        withContext(Dispatchers.IO) {
            edgePost("questionnaire-analytics",
                """{"questionnaire_id":"$questionnaireId","action":"aggregate"}""") != null
        }

    suspend fun getValueInsights(): List<ValueInsight> =
        withContext(Dispatchers.IO) {
            parseList(get("value_insights", "order=created_at.desc&limit=50") ?: "[]")
        }

    suspend fun getLatestInsightByType(insightType: String): ValueInsight? =
        withContext(Dispatchers.IO) {
            val json = get("value_insights",
                "insight_type=eq.$insightType&order=created_at.desc&limit=1") ?: return@withContext null
            parseSingle(json)
        }

    // ── Edge Function: Evaluate triggers ─────────────────────────────────────

    suspend fun evaluateTriggersServer(userId: String, userType: String): QuestionnaireTemplate? =
        withContext(Dispatchers.IO) {
            val json = edgePost("questionnaire-trigger",
                """{"user_id":"$userId","user_type":"$userType","action":"evaluate"}""")
                ?: return@withContext null
            try {
                moshi.adapter(QuestionnaireTemplate::class.java).fromJson(json)
            } catch (e: Exception) { null }
        }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private inline fun <reified T> parseSingle(json: String): T? {
        return try {
            if (json.startsWith("[") && json.length > 2) {
                val trimmed = json.drop(1).dropLast(1).trim()
                if (trimmed.isEmpty()) null
                else moshi.adapter(T::class.java).fromJson(trimmed)
            } else if (json.startsWith("{")) {
                moshi.adapter(T::class.java).fromJson(json)
            } else null
        } catch (e: Exception) { null }
    }

    private inline fun <reified T> parseList(json: String): List<T> {
        // Simple fallback — in production use Moshi type token
        return emptyList()
    }

    private fun nowIso(): String {
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
        sdf.timeZone = java.util.TimeZone.getTimeZone("UTC")
        return sdf.format(java.util.Date()) + "Z"
    }
}
