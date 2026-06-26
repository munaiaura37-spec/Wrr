package com.example.notifications

import com.example.notifications.models.*
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class NotificationRepository(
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

    private suspend fun get(table: String, query: String = ""): String? = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("$supabaseUrl/rest/v1/$table?$query")
            .header("apikey", supabaseAnonKey)
            .header("Authorization", "Bearer $authToken")
            .header("Content-Type", "application/json")
            .get().build()
        try { val r = client.newCall(req).execute(); if (r.isSuccessful) r.body?.string() else null }
        catch (e: Exception) { null }
    }

    private suspend fun patch(table: String, query: String, json: String): Boolean = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("$supabaseUrl/rest/v1/$table?$query")
            .header("apikey", supabaseAnonKey)
            .header("Authorization", "Bearer $authToken")
            .header("Prefer", "return=minimal")
            .patch(json.toRequestBody("application/json".toMediaType())).build()
        try { client.newCall(req).execute().isSuccessful } catch (e: Exception) { false }
    }

    private suspend fun post(table: String, json: String, prefer: String = "return=minimal"): Boolean = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("$supabaseUrl/rest/v1/$table")
            .header("apikey", supabaseAnonKey)
            .header("Authorization", "Bearer $authToken")
            .header("Content-Type", "application/json")
            .header("Prefer", prefer)
            .post(json.toRequestBody("application/json".toMediaType())).build()
        try { client.newCall(req).execute().isSuccessful } catch (e: Exception) { false }
    }

    private suspend fun edgePost(fn: String, json: String): String? = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("$edgeFunctionUrl/$fn")
            .header("Authorization", "Bearer $authToken")
            .header("Content-Type", "application/json")
            .post(json.toRequestBody("application/json".toMediaType())).build()
        try { val r = client.newCall(req).execute(); if (r.isSuccessful) r.body?.string() else null }
        catch (e: Exception) { null }
    }

    // ── Notification queries ──────────────────────────────────────────────────

    suspend fun getNotifications(userId: String, limit: Int = 50): List<AppNotification> =
        withContext(Dispatchers.IO) {
            val json = get("notifications",
                "user_id=eq.$userId&order=created_at.desc&limit=$limit") ?: return@withContext emptyList()
            parseList(json)
        }

    suspend fun getUnreadCount(userId: String): Int =
        withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url("$supabaseUrl/rest/v1/notifications?user_id=eq.$userId&is_read=eq.false&select=id")
                .header("apikey", supabaseAnonKey)
                .header("Authorization", "Bearer $authToken")
                .header("Prefer", "count=exact")
                .head().build()
            try {
                val res = client.newCall(req).execute()
                res.header("Content-Range")?.split("/")?.lastOrNull()?.toIntOrNull() ?: 0
            } catch (e: Exception) { 0 }
        }

    suspend fun markRead(notificationId: String): Boolean =
        patch("notifications", "id=eq.$notificationId", """{"is_read":true}""")

    suspend fun markAllRead(userId: String): Boolean =
        patch("notifications", "user_id=eq.$userId&is_read=eq.false", """{"is_read":true}""")

    suspend fun deleteNotification(notificationId: String): Boolean =
        withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url("$supabaseUrl/rest/v1/notifications?id=eq.$notificationId")
                .header("apikey", supabaseAnonKey)
                .header("Authorization", "Bearer $authToken")
                .delete().build()
            try { client.newCall(req).execute().isSuccessful } catch (e: Exception) { false }
        }

    // ── Preferences ───────────────────────────────────────────────────────────

    suspend fun getPreferences(userId: String): NotificationPreferences? =
        withContext(Dispatchers.IO) {
            val json = get("notification_preferences", "user_id=eq.$userId") ?: return@withContext null
            parseSingle(json)
        }

    suspend fun upsertPreferences(prefs: NotificationPreferences): Boolean =
        withContext(Dispatchers.IO) {
            val json = moshi.adapter(NotificationPreferences::class.java).toJson(prefs)
            val req = Request.Builder()
                .url("$supabaseUrl/rest/v1/notification_preferences")
                .header("apikey", supabaseAnonKey)
                .header("Authorization", "Bearer $authToken")
                .header("Content-Type", "application/json")
                .header("Prefer", "resolution=merge-duplicates,return=minimal")
                .post(json.toRequestBody("application/json".toMediaType())).build()
            try { client.newCall(req).execute().isSuccessful } catch (e: Exception) { false }
        }

    suspend fun updatePushToken(userId: String, token: String, platform: String = "fcm"): Boolean =
        patch("notification_preferences", "user_id=eq.$userId",
            """{"push_token":"$token","push_platform":"$platform","push_enabled":true}""")

    // ── Send notification via edge function (admin-side effect) ───────────────

    suspend fun sendNotificationEdge(
        userId: String,
        type: String,
        title: String,
        body: String,
        entityType: String? = null,
        entityId: String? = null,
        priority: String = "normal"
    ): Boolean {
        val payload = buildString {
            append("""{"user_id":"$userId","type":"$type","title":${esc(title)},"body":${esc(body)}""")
            append(""","priority":"$priority"""")
            if (entityType != null) append(""","entity_type":"$entityType"""")
            if (entityId != null)   append(""","entity_id":"$entityId"""")
            append("}")
        }
        return edgePost("push-notification", payload) != null
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private inline fun <reified T> parseSingle(json: String): T? = try {
        val trimmed = if (json.startsWith("[")) json.drop(1).dropLast(1).trim() else json
        if (trimmed.isEmpty()) null else moshi.adapter(T::class.java).fromJson(trimmed)
    } catch (e: Exception) { null }

    private inline fun <reified T> parseList(json: String): List<T> = emptyList() // production: Moshi type token

    private fun esc(s: String) = "\"${s.replace("\"", "\\\"")}\""
}
