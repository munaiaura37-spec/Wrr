package com.example.health

import com.example.health.models.*
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

class AccountHealthRepository(
    private val supabaseUrl: String,
    private val supabaseAnonKey: String
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private var authToken = supabaseAnonKey

    fun setAuthToken(t: String) { authToken = t }

    private suspend fun get(table: String, query: String): String? = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("$supabaseUrl/rest/v1/$table?$query")
            .header("apikey", supabaseAnonKey)
            .header("Authorization", "Bearer $authToken")
            .get().build()
        try { val r = client.newCall(req).execute(); if (r.isSuccessful) r.body?.string() else null }
        catch (e: Exception) { null }
    }

    suspend fun getLatestSnapshot(userId: String): AccountHealthSnapshot? =
        withContext(Dispatchers.IO) {
            val json = get("account_health_snapshots",
                "user_id=eq.$userId&order=week_start.desc&limit=1") ?: return@withContext null
            parseSingle(json)
        }

    suspend fun getWeeklyHistory(userId: String, weeks: Int = 8): List<AccountHealthSnapshot> =
        withContext(Dispatchers.IO) {
            get("account_health_snapshots",
                "user_id=eq.$userId&order=week_start.desc&limit=$weeks") ?: return@withContext emptyList<AccountHealthSnapshot>()
            emptyList() // production: type token
        }

    suspend fun getVerificationStatus(userId: String): VerificationStatus =
        withContext(Dispatchers.IO) {
            val json = get("seller_trust_levels",
                "seller_id=eq.$userId&select=is_verified,is_restricted") ?: return@withContext VerificationStatus.UNVERIFIED
            when {
                json.contains("\"is_verified\":true")    -> VerificationStatus.VERIFIED
                json.contains("\"is_restricted\":true")  -> VerificationStatus.REJECTED
                else                                     -> VerificationStatus.UNVERIFIED
            }
        }

    suspend fun getActiveWarnings(userId: String): List<AccountWarning> =
        withContext(Dispatchers.IO) {
            // Derived from notifications of type "warning"
            val json = get("notifications",
                "user_id=eq.$userId&type=eq.warning&order=created_at.desc&limit=10")
                ?: return@withContext emptyList<AccountWarning>()
            // In production parse into AccountWarning list
            emptyList()
        }

    suspend fun getModerationHistory(userId: String): List<ModerationHistoryItem> =
        withContext(Dispatchers.IO) {
            val json = get("listing_risk_logs",
                "seller_id=eq.$userId&order=created_at.desc&limit=30")
                ?: return@withContext emptyList<ModerationHistoryItem>()
            emptyList() // production: type token parse
        }

    private inline fun <reified T> parseSingle(json: String): T? = try {
        val trimmed = if (json.startsWith("[")) json.drop(1).dropLast(1).trim() else json
        if (trimmed.isEmpty()) null else moshi.adapter(T::class.java).fromJson(trimmed)
    } catch (e: Exception) { null }
}
