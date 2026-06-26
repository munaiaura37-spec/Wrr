package com.example.timeline.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

// ============================================================================
// ACTIVITY TIMELINE — MODEL DEFINITIONS
// ============================================================================

enum class TimelineEventType(
    val tag: String,
    val defaultIcon: String,
    val defaultColor: String,
    val label: String
) {
    LISTING_CREATED(    "listing_created",      "add_box",           "#4CAF50", "Listing Created"),
    LISTING_UPDATED(    "listing_updated",      "edit",              "#2196F3", "Listing Updated"),
    LISTING_DELETED(    "listing_deleted",      "delete",            "#F44336", "Listing Deleted"),
    PRICE_CHANGED(      "price_changed",        "price_change",      "#FF9800", "Price Changed"),
    LISTING_SOLD(       "listing_sold",         "sell",              "#4CAF50", "Listing Sold"),
    REVIEW_RECEIVED(    "review_received",      "star",              "#FFB300", "Review Received"),
    REVIEW_LEFT(        "review_left",          "rate_review",       "#FFB300", "Review Left"),
    ACCOUNT_VERIFIED(   "account_verified",     "verified",          "#2196F3", "Account Verified"),
    TRUST_LEVEL_CHANGED("trust_level_changed",  "shield",            "#9C27B0", "Trust Level Changed"),
    MODERATION_DECISION("moderation_decision",  "gavel",             "#FF5722", "Moderation Decision"),
    APPEAL_SUBMITTED(   "appeal_submitted",     "send",              "#FF9800", "Appeal Submitted"),
    APPEAL_RESOLVED(    "appeal_resolved",      "gavel",             "#4CAF50", "Appeal Resolved"),
    FOLLOWER_GAINED(    "follower_gained",      "person_add",        "#4CAF50", "New Follower"),
    FOLLOWER_LOST(      "follower_lost",        "person_remove",     "#9E9E9E", "Unfollowed"),
    WARNING_ISSUED(     "warning_issued",       "warning",           "#F44336", "Warning Issued"),
    COOLDOWN_APPLIED(   "cooldown_applied",     "schedule",          "#FF9800", "Cooldown Applied"),
    LOGIN_NEW_DEVICE(   "login_new_device",     "phone_android",     "#2196F3", "Login from New Device"),
    PASSWORD_CHANGED(   "password_changed",     "lock",              "#9C27B0", "Password Changed"),
    DATA_EXPORTED(      "data_exported",        "download",          "#607D8B", "Data Exported"),
    ACCOUNT_DELETION_REQUESTED("account_deletion_requested", "delete_forever", "#F44336", "Deletion Requested");

    companion object {
        fun from(tag: String) = entries.firstOrNull { it.tag == tag } ?: LISTING_UPDATED
    }
}

@JsonClass(generateAdapter = true)
data class TimelineEvent(
    val id: String? = null,
    @Json(name = "user_id")       val userId: String,
    @Json(name = "event_type")    val eventType: String,
    val title: String,
    val description: String? = null,
    val metadata: Map<String, String> = emptyMap(),
    @Json(name = "entity_type")   val entityType: String? = null,
    @Json(name = "entity_id")     val entityId: String? = null,
    @Json(name = "actor_id")      val actorId: String? = null,
    @Json(name = "is_admin_action") val isAdminAction: Boolean = false,
    val icon: String? = null,
    val color: String? = null,
    @Json(name = "created_at")    val createdAt: String? = null
) {
    val typeEnum get() = TimelineEventType.from(eventType)
    val displayIcon  get() = icon  ?: typeEnum.defaultIcon
    val displayColor get() = color ?: typeEnum.defaultColor
    val displayDate  get() = createdAt?.take(10) ?: ""
    val displayTime  get() = createdAt?.let { if (it.length >= 16) it.substring(11, 16) else "" } ?: ""
    val label        get() = typeEnum.label
}

// Groups of timeline events by date
data class TimelineDay(
    val dateLabel: String,
    val events: List<TimelineEvent>
)

enum class TimelineFilter(val label: String) {
    ALL("All"),
    LISTINGS("Listings"),
    REVIEWS("Reviews"),
    MODERATION("Moderation"),
    ACCOUNT("Account"),
    TRUST("Trust"),
    ADMIN_ACTIONS("Admin Actions")
}

data class TimelineUiState(
    val events: List<TimelineEvent> = emptyList(),
    val days: List<TimelineDay> = emptyList(),
    val activeFilter: TimelineFilter = TimelineFilter.ALL,
    val isLoading: Boolean = false,
    val hasMore: Boolean = true,
    val error: String? = null
) {
    val filtered: List<TimelineEvent> get() = when (activeFilter) {
        TimelineFilter.ALL         -> events
        TimelineFilter.LISTINGS    -> events.filter { it.eventType.startsWith("listing") || it.eventType == "price_changed" }
        TimelineFilter.REVIEWS     -> events.filter { it.eventType.contains("review") }
        TimelineFilter.MODERATION  -> events.filter { it.eventType.contains("moderation") || it.eventType.contains("appeal") || it.eventType == "warning_issued" }
        TimelineFilter.ACCOUNT     -> events.filter { it.eventType.contains("account") || it.eventType.contains("login") || it.eventType.contains("password") }
        TimelineFilter.TRUST       -> events.filter { it.eventType.contains("trust") || it.eventType == "account_verified" || it.eventType == "cooldown_applied" }
        TimelineFilter.ADMIN_ACTIONS -> events.filter { it.isAdminAction }
    }
}
