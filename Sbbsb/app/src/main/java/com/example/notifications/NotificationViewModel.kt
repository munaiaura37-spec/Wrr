package com.example.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.notifications.models.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class NotificationViewModel(
    private val repository: NotificationRepository
) : ViewModel() {

    private val _state = MutableStateFlow(NotificationUiState())
    val state: StateFlow<NotificationUiState> = _state.asStateFlow()

    private var currentUserId = ""

    fun load(userId: String) {
        currentUserId = userId
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            val notifications = repository.getNotifications(userId)
            val prefs = repository.getPreferences(userId)
            val unread = notifications.count { !it.isRead }
            val groups = buildGroups(notifications)
            _state.update { it.copy(
                notifications = notifications,
                groups = groups,
                unreadCount = unread,
                preferences = prefs,
                isLoading = false
            )}
        }
    }

    fun setFilter(filter: NotificationFilter) {
        _state.update { it.copy(activeFilter = filter) }
    }

    fun markRead(notificationId: String) {
        viewModelScope.launch {
            repository.markRead(notificationId)
            _state.update { s ->
                val updated = s.notifications.map {
                    if (it.id == notificationId) it.copy(isRead = true) else it
                }
                s.copy(notifications = updated, unreadCount = updated.count { !it.isRead })
            }
        }
    }

    fun markAllRead() {
        viewModelScope.launch {
            repository.markAllRead(currentUserId)
            _state.update { s ->
                s.copy(
                    notifications = s.notifications.map { it.copy(isRead = true) },
                    unreadCount = 0
                )
            }
        }
    }

    fun delete(notificationId: String) {
        viewModelScope.launch {
            repository.deleteNotification(notificationId)
            _state.update { s ->
                val updated = s.notifications.filter { it.id != notificationId }
                s.copy(notifications = updated, unreadCount = updated.count { !it.isRead })
            }
        }
    }

    fun updatePreferences(prefs: NotificationPreferences) {
        viewModelScope.launch {
            repository.upsertPreferences(prefs)
            _state.update { it.copy(preferences = prefs) }
        }
    }

    fun registerPushToken(token: String) {
        viewModelScope.launch { repository.updatePushToken(currentUserId, token) }
    }

    private fun buildGroups(notifications: List<AppNotification>): List<NotificationGroup> {
        return notifications
            .groupBy { it.typeEnum.groupKey }
            .map { (key, items) ->
                NotificationGroup(
                    groupKey = key,
                    label = items.first().typeEnum.label,
                    notifications = items
                )
            }
            .sortedByDescending { it.unreadCount }
    }
}
