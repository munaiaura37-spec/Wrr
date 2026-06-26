package com.example.notifications.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

// ============================================================================
// NOTIFICATION CENTER — MODEL DEFINITIONS
// ============================================================================

enum class NotificationType(val tag: String, val groupKey: String, val label: String) {
    NEW_FOLLOWER(       "new_follower",         "followers",    "Followers"),
    WARNING(            "warning",              "warnings",     "Warnings"),
    REVIEW_RECEIVED(    "review_received",      "reviews",      "Reviews"),
    LISTING_APPROVED(   "listing_approved",     "listings",     "Listings"),
    LISTING_REJECTED(   "listing_rejected",     "listings",     "Listings"),
    LISTING_HELD(       "listing_held",         "listings",     "Listings"),
    APPEAL_RESOLVED(    "appeal_resolved",      "appeals",      "Appeals"),
    TRUST_LEVEL_UP(     "trust_level_up",       "trust",        "Trust & Safety"),
    ACCOUNT_VERIFIED(   "account_verified",     "trust",        "Trust & Safety"),
    ACCOUNT_SUSPENDED(  "account_suspended",    "trust",        "Trust & Safety"),
    COOLDOWN_APPLIED(   "cooldown_applied",     "trust",        "Trust & Safety"),
    MODERATION_DECISION("moderation_decision",  "moderation",   "Moderation"),
    MILESTONE(          "milestone",            "milestones",   "Milestones"),
    SYSTEM(             "system",               "system",       "System"),
    REPORT_READY(       "report_ready",         "reports",      "Reports");

    companion object {
        fun from(tag: String) = entries.firstOrNull { it.tag == tag } ?: SYSTEM
        val allGroups get() = entries.map { it.groupKey }.distinct()
    }
}

enum class NotificationPriority(val tag: String) {
    LOW("low"), NORMAL("normal"), HIGH("high"), URGENT("urgent");
    companion object { fun from(s: String) = entries.firstOrNull { it.tag == s } ?: NORMAL }
}

@JsonClass(generateAdapter = true)
data class AppNotification(
    val id: String? = null,
    @Json(name = "user_id")      val userId: String,
    val type: String,
    val title: String,
    val body: String,
    @Json(name = "image_url")    val imageUrl: String? = null,
    @Json(name = "action_url")   val actionUrl: String? = null,
    @Json(name = "actor_id")     val actorId: String? = null,
    @Json(name = "entity_type")  val entityType: String? = null,
    @Json(name = "entity_id")    val entityId: String? = null,
    @Json(name = "is_read")      val isRead: Boolean = false,
    @Json(name = "is_push_sent") val isPushSent: Boolean = false,
    @Json(name = "group_key")    val groupKey: String? = null,
    val priority: String = "normal",
    @Json(name = "expires_at")   val expiresAt: String? = null,
    @Json(name = "created_at")   val createdAt: String? = null
) {
    val typeEnum     get() = NotificationType.from(type)
    val priorityEnum get() = NotificationPriority.from(priority)
    val displayDate  get() = createdAt?.take(10) ?: ""
}

@JsonClass(generateAdapter = true)
data class NotificationPreferences(
    @Json(name = "user_id")           val userId: String,
    @Json(name = "new_follower")      val newFollower: Boolean = true,
    val warnings: Boolean = true,
    val reviews: Boolean = true,
    @Json(name = "listing_decisions") val listingDecisions: Boolean = true,
    val appeals: Boolean = true,
    @Json(name = "trust_updates")     val trustUpdates: Boolean = true,
    val milestones: Boolean = true,
    @Json(name = "system_alerts")     val systemAlerts: Boolean = true,
    @Json(name = "push_enabled")      val pushEnabled: Boolean = true,
    @Json(name = "push_token")        val pushToken: String? = null,
    @Json(name = "push_platform")     val pushPlatform: String? = "fcm",
    @Json(name = "quiet_hours_start") val quietHoursStart: Int? = null,
    @Json(name = "quiet_hours_end")   val quietHoursEnd: Int? = null,
    @Json(name = "updated_at")        val updatedAt: String? = null
)

// Grouped model for the notification center UI
data class NotificationGroup(
    val groupKey: String,
    val label: String,
    val notifications: List<AppNotification>,
    val unreadCount: Int = notifications.count { !it.isRead }
)

// Filter options for the notification center
enum class NotificationFilter(val label: String) {
    ALL("All"),
    UNREAD("Unread"),
    FOLLOWERS("Followers"),
    WARNINGS("Warnings"),
    REVIEWS("Reviews"),
    LISTINGS("Listings"),
    TRUST("Trust & Safety"),
    SYSTEM("System")
}

// UI state for the notification center
data class NotificationUiState(
    val notifications: List<AppNotification> = emptyList(),
    val groups: List<NotificationGroup> = emptyList(),
    val unreadCount: Int = 0,
    val activeFilter: NotificationFilter = NotificationFilter.ALL,
    val preferences: NotificationPreferences? = null,
    val isLoading: Boolean = false,
    val error: String? = null
) {
    val filtered: List<AppNotification> get() = when (activeFilter) {
        NotificationFilter.ALL       -> notifications
        NotificationFilter.UNREAD    -> notifications.filter { !it.isRead }
        NotificationFilter.FOLLOWERS -> notifications.filter { it.groupKey == "followers" }
        NotificationFilter.WARNINGS  -> notifications.filter { it.groupKey == "warnings" }
        NotificationFilter.REVIEWS   -> notifications.filter { it.groupKey == "reviews" }
        NotificationFilter.LISTINGS  -> notifications.filter { it.groupKey == "listings" }
        NotificationFilter.TRUST     -> notifications.filter { it.groupKey == "trust" }
        NotificationFilter.SYSTEM    -> notifications.filter { it.groupKey == "system" }
    }
}
