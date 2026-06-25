package com.example.trust.ai

import com.example.trust.models.GroqModerationRequest
import com.example.trust.models.GroqModerationResponse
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
// GROQ AI MODERATION CLIENT
// Sends listing/review content to Groq LLM for AI-powered risk analysis.
// Runs AFTER rule-based scanning as the final moderation layer.
// ============================================================================

class GroqModerationClient(
    private val apiKey: String,
    private val supabaseEdgeFunctionUrl: String  // routes through Supabase edge fn for security
) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    // ── Moderate a product listing ──────────────────────────────────────────
    suspend fun moderateListing(request: GroqModerationRequest): GroqModerationResponse? =
        withContext(Dispatchers.IO) {
            try {
                val prompt = buildListingPrompt(request)
                val groqResponse = callGroq(prompt)
                parseGroqResponse(groqResponse)
            } catch (e: Exception) {
                null  // Fail open — rule-based score takes over
            }
        }

    // ── Moderate a review ──────────────────────────────────────────────────
    suspend fun moderateReview(
        content: String,
        rating: Int,
        reviewerTrustScore: Int,
        previousViolations: Int
    ): GroqModerationResponse? = withContext(Dispatchers.IO) {
        try {
            val prompt = buildReviewPrompt(content, rating, reviewerTrustScore, previousViolations)
            val groqResponse = callGroq(prompt)
            parseGroqResponse(groqResponse)
        } catch (e: Exception) {
            null
        }
    }

    // ── Via Supabase Edge Function (preferred — API key stays server-side) ─
    suspend fun moderateViaEdgeFunction(
        request: GroqModerationRequest,
        supabaseToken: String
    ): GroqModerationResponse? = withContext(Dispatchers.IO) {
        try {
            val adapter = moshi.adapter(GroqModerationRequest::class.java)
            val json = adapter.toJson(request)
            val body = json.toRequestBody("application/json".toMediaType())

            val req = Request.Builder()
                .url("$supabaseEdgeFunctionUrl/groq-moderation")
                .post(body)
                .header("Authorization", "Bearer $supabaseToken")
                .header("Content-Type", "application/json")
                .build()

            val response = client.newCall(req).execute()
            if (!response.isSuccessful) return@withContext null

            val responseBody = response.body?.string() ?: return@withContext null
            moshi.adapter(GroqModerationResponse::class.java).fromJson(responseBody)
        } catch (e: Exception) {
            null
        }
    }

    // ── Private: call Groq API directly ────────────────────────────────────
    private fun callGroq(prompt: String): String {
        val requestJson = """
        {
          "model": "llama-3.1-8b-instant",
          "messages": [
            {
              "role": "system",
              "content": "You are a marketplace content moderation AI. Analyze content and return a JSON risk assessment. Be objective and focus on policy violations: scams, fraud, prohibited items, off-platform contact attempts, misleading listings. Return ONLY valid JSON."
            },
            {
              "role": "user",
              "content": ${escapeJson(prompt)}
            }
          ],
          "max_tokens": 300,
          "temperature": 0.1,
          "response_format": {"type": "json_object"}
        }
        """.trimIndent()

        val body = requestJson.toRequestBody("application/json".toMediaType())
        val request = Request.Builder()
            .url("https://api.groq.com/openai/v1/chat/completions")
            .post(body)
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .build()

        val response = client.newCall(request).execute()
        if (!response.isSuccessful) throw Exception("Groq API error: ${response.code}")

        val responseBody = response.body?.string() ?: throw Exception("Empty response")

        // Extract content from Groq response structure
        val contentRegex = Regex(""""content"\s*:\s*"((?:[^"\\]|\\.)*)"""")
        return contentRegex.find(responseBody)?.groupValues?.get(1)
            ?.replace("\\n", "\n")?.replace("\\\"", "\"")
            ?: throw Exception("Could not parse Groq response")
    }

    private fun parseGroqResponse(json: String): GroqModerationResponse {
        return try {
            moshi.adapter(GroqModerationResponse::class.java).fromJson(json)
                ?: GroqModerationResponse(
                    riskScore = 0,
                    confidenceScore = 0.0,
                    moderationReason = "Parse error",
                    recommendedAction = "approve"
                )
        } catch (e: Exception) {
            // Fallback: extract risk_score manually
            val scoreRegex = Regex(""""risk_score"\s*:\s*(\d+)""")
            val score = scoreRegex.find(json)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val actionRegex = Regex(""""recommended_action"\s*:\s*"([^"]+)"""")
            val action = actionRegex.find(json)?.groupValues?.get(1) ?: "approve"
            GroqModerationResponse(
                riskScore = score,
                confidenceScore = 0.5,
                moderationReason = "AI analysis complete",
                recommendedAction = action
            )
        }
    }

    private fun buildListingPrompt(request: GroqModerationRequest): String = """
Analyze this marketplace listing for policy violations.

Title: ${request.title}
Description: ${request.description}
Category: ${request.category ?: "Unknown"}
Tags: ${request.tags.joinToString(", ")}
Seller trust level: ${request.sellerTrustLevel}/4
Seller previous violations: ${request.sellerViolations}

Check for: scams, fraud, prohibited items, off-platform contact, misleading information, counterfeit goods, dangerous products.

Return JSON: {"risk_score": 0-100, "confidence_score": 0.0-1.0, "moderation_reason": "brief reason", "recommended_action": "approve|reduce_visibility|hold|reject", "categories_flagged": ["scam","fraud","prohibited","misleading"]}
""".trimIndent()

    private fun buildReviewPrompt(
        content: String,
        rating: Int,
        reviewerTrustScore: Int,
        previousViolations: Int
    ): String = """
Analyze this marketplace review for authenticity and policy compliance.

Review content: $content
Rating given: $rating/5
Reviewer trust score: $reviewerTrustScore/100
Reviewer previous violations: $previousViolations

Check for: fake reviews, review manipulation, spam, harassment, threats, off-topic content.

Return JSON: {"risk_score": 0-100, "confidence_score": 0.0-1.0, "moderation_reason": "brief reason", "recommended_action": "approve|reduce_visibility|hold|reject", "categories_flagged": ["fake","spam","harassment","manipulation"]}
""".trimIndent()

    private fun escapeJson(s: String): String =
        "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"")
            .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t") + "\""
}
