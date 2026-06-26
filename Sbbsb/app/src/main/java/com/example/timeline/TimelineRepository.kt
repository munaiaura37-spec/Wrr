package com.example.timeline

import com.example.timeline.models.*
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class TimelineRepository(
    private val supabaseUrl: String,
    private val supabaseAnonKey: String
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private var authToken = supabaseAnonKey

    fun setAuthToken(token: String) { authToken = token }

    private suspend fun get(table: String, query: String): String? = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("$supabaseUrl/rest/v1/$table?$query")
            .header("apikey", supabaseAnonKey)
            .header("Authorization", "Bearer $authToken")
            .get().build()
        try { val r = client.newCall(req).execute(); if (r.isSuccessful) r.body?.string() else null }
        catch (e: Exception) { null }
    }

    private suspend fun post(table: String, json: String): Boolean = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("$supabaseUrl/rest/v1/$table")
            .header("apikey", supabaseAnonKey)
            .header("Authorization", "Bearer $authToken")
            .header("Content-Type", "application/json")
            .header("Prefer", "return=minimal")
            .post(json.toRequestBody("application/json".toMediaType())).build()
        try { client.newCall(req).execute().isSuccessful } catch (e: Exception) { false }
    }

    suspend fun getTimeline(userId: String, limit: Int = 50, offset: Int = 0): List<TimelineEvent> =
        withContext(Dispatchers.IO) {
            get("activity_timeline",
                "user_id=eq.$userId&order=created_at.desc&limit=$limit&offset=$offset")
                ?: return@withContext emptyList<TimelineEvent>()
            emptyList() // production: Moshi type token parse
        }

    suspend fun getTimelineByType(userId: String, eventTypes: List<String>): List<TimelineEvent> =
        withContext(Dispatchers.IO) {
            val filter = eventTypes.joinToString(",") { "\"$it\"" }
            get("activity_timeline",
                "user_id=eq.$userId&event_type=in.($filter)&order=created_at.desc&limit=50")
                ?: return@withContext emptyList<TimelineEvent>()
            emptyList()
        }

    suspend fun logEvent(event: TimelineEvent): Boolean =
        withContext(Dispatchers.IO) {
            val json = moshi.adapter(TimelineEvent::class.java).toJson(event)
            post("activity_timeline", json)
        }

    // Called from app layer when user performs actions
    suspend fun logListingCreated(userId: String, listingId: String, title: String) =
        logEvent(TimelineEvent(
            userId = userId, eventType = "listing_created",
            title = "Listed: $title",
            description = "New product listing created",
            entityType = "listing", entityId = listingId
        ))

    suspend fun logPriceChanged(userId: String, listingId: String, title: String, oldPrice: Double, newPrice: Double) =
        logEvent(TimelineEvent(
            userId = userId, eventType = "price_changed",
            title = "Price updated: $title",
            description = "Price changed from $${"%.2f".format(oldPrice)} to $${"%.2f".format(newPrice)}",
            entityType = "listing", entityId = listingId
        ))

    suspend fun logReviewReceived(userId: String, reviewId: String, rating: Int, fromBuyer: String) =
        logEvent(TimelineEvent(
            userId = userId, eventType = "review_received",
            title = "$rating★ review received",
            description = "Review from $fromBuyer",
            entityType = "review", entityId = reviewId
        ))

    // Grouping utility
    fun groupByDate(events: List<TimelineEvent>): List<TimelineDay> =
        events.groupBy { it.displayDate }
            .map { (date, dayEvents) ->
                TimelineDay(
                    dateLabel = formatDateLabel(date),
                    events = dayEvents
                )
            }

    private fun formatDateLabel(date: String): String {
        val today    = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        val yesterday = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
            .format(java.util.Date(System.currentTimeMillis() - 86_400_000))
        return when (date) {
            today     -> "Today"
            yesterday -> "Yesterday"
            else      -> date
        }
    }
}
