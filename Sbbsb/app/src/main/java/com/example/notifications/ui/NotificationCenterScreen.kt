package com.example.notifications.ui

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notifications.NotificationViewModel
import com.example.notifications.models.*

// ============================================================================
// NOTIFICATION CENTER SCREEN
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationCenterScreen(
    userId: String,
    viewModel: NotificationViewModel,
    onBack: () -> Unit,
    onNavigate: (String) -> Unit = {}
) {
    val state by viewModel.state.collectAsState()

    LaunchedEffect(userId) { viewModel.load(userId) }

    var showPreferences by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Notifications", fontWeight = FontWeight.Bold)
                        if (state.unreadCount > 0) {
                            Spacer(Modifier.width(8.dp))
                            UnreadBadge(state.unreadCount)
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, "Back")
                    }
                },
                actions = {
                    if (state.unreadCount > 0) {
                        TextButton(onClick = { viewModel.markAllRead() }) {
                            Text("Mark all read", fontSize = 12.sp)
                        }
                    }
                    IconButton(onClick = { showPreferences = true }) {
                        Icon(Icons.Default.Settings, "Preferences")
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {

            // ── Filter chips ──────────────────────────────────────────────────
            FilterChipRow(
                selected = state.activeFilter,
                onSelect = { viewModel.setFilter(it) },
                unreadCount = state.unreadCount
            )

            if (state.isLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                return@Scaffold
            }

            val displayed = state.filtered
            if (displayed.isEmpty()) {
                EmptyNotifications(state.activeFilter)
                return@Scaffold
            }

            // ── Grouped notification list ─────────────────────────────────────
            if (state.activeFilter == NotificationFilter.ALL) {
                GroupedNotificationList(
                    groups = state.groups,
                    onRead = { viewModel.markRead(it) },
                    onDelete = { viewModel.delete(it) },
                    onNavigate = onNavigate
                )
            } else {
                FlatNotificationList(
                    notifications = displayed,
                    onRead = { viewModel.markRead(it) },
                    onDelete = { viewModel.delete(it) },
                    onNavigate = onNavigate
                )
            }
        }
    }

    // Preferences sheet
    if (showPreferences) {
        state.preferences?.let { prefs ->
            NotificationPreferencesSheet(
                prefs = prefs,
                onSave = { viewModel.updatePreferences(it) },
                onDismiss = { showPreferences = false }
            )
        }
    }
}

// ── Filter chips ──────────────────────────────────────────────────────────────
@Composable
private fun FilterChipRow(
    selected: NotificationFilter,
    onSelect: (NotificationFilter) -> Unit,
    unreadCount: Int
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(NotificationFilter.entries) { filter ->
            FilterChip(
                selected = selected == filter,
                onClick = { onSelect(filter) },
                label = {
                    Text(
                        if (filter == NotificationFilter.UNREAD && unreadCount > 0)
                            "${filter.label} ($unreadCount)"
                        else filter.label,
                        fontSize = 12.sp
                    )
                }
            )
        }
    }
}

// ── Grouped list ──────────────────────────────────────────────────────────────
@Composable
private fun GroupedNotificationList(
    groups: List<NotificationGroup>,
    onRead: (String) -> Unit,
    onDelete: (String) -> Unit,
    onNavigate: (String) -> Unit
) {
    LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
        groups.forEach { group ->
            stickyHeader {
                GroupHeader(group.label, group.unreadCount)
            }
            items(group.notifications, key = { it.id ?: it.createdAt ?: "" }) { notif ->
                NotificationRow(
                    notification = notif,
                    onRead = { onRead(notif.id ?: "") },
                    onDelete = { onDelete(notif.id ?: "") },
                    onNavigate = onNavigate
                )
            }
        }
    }
}

// ── Flat list ─────────────────────────────────────────────────────────────────
@Composable
private fun FlatNotificationList(
    notifications: List<AppNotification>,
    onRead: (String) -> Unit,
    onDelete: (String) -> Unit,
    onNavigate: (String) -> Unit
) {
    LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
        items(notifications, key = { it.id ?: it.createdAt ?: "" }) { notif ->
            NotificationRow(
                notification = notif,
                onRead = { onRead(notif.id ?: "") },
                onDelete = { onDelete(notif.id ?: "") },
                onNavigate = onNavigate
            )
        }
    }
}

// ── Group header ──────────────────────────────────────────────────────────────
@Composable
private fun GroupHeader(label: String, unreadCount: Int) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
            if (unreadCount > 0) {
                Spacer(Modifier.width(8.dp))
                UnreadBadge(unreadCount, small = true)
            }
        }
    }
}

// ── Single notification row ───────────────────────────────────────────────────
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotificationRow(
    notification: AppNotification,
    onRead: () -> Unit,
    onDelete: () -> Unit,
    onNavigate: (String) -> Unit
) {
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = {
            if (it == SwipeToDismissBoxValue.EndToStart) { onDelete(); true } else false
        }
    )

    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = {
            Box(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer)
                    .padding(end = 16.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Icon(Icons.Default.Delete, contentDescription = "Delete",
                    tint = MaterialTheme.colorScheme.onErrorContainer)
            }
        },
        enableDismissFromStartToEnd = false
    ) {
        Surface(
            onClick = {
                onRead()
                notification.actionUrl?.let { onNavigate(it) }
            },
            color = if (!notification.isRead)
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
            else MaterialTheme.colorScheme.surface
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.Top
            ) {
                // Icon
                NotificationIcon(notification)
                Spacer(Modifier.width(12.dp))

                // Content
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            notification.title,
                            fontWeight = if (!notification.isRead) FontWeight.Bold else FontWeight.Normal,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            notification.displayDate,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                        )
                    }
                    Text(
                        notification.body,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                        maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                }

                // Unread dot
                if (!notification.isRead) {
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.size(8.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary))
                }
            }
            HorizontalDivider(Modifier.padding(start = 60.dp), thickness = 0.5.dp)
        }
    }
}

@Composable
private fun NotificationIcon(n: AppNotification) {
    val (icon, color) = when (n.typeEnum) {
        NotificationType.NEW_FOLLOWER        -> Icons.Default.PersonAdd     to Color(0xFF4CAF50)
        NotificationType.WARNING             -> Icons.Default.Warning        to Color(0xFFF44336)
        NotificationType.REVIEW_RECEIVED     -> Icons.Default.Star           to Color(0xFFFFB300)
        NotificationType.LISTING_APPROVED    -> Icons.Default.CheckCircle    to Color(0xFF4CAF50)
        NotificationType.LISTING_REJECTED    -> Icons.Default.Cancel         to Color(0xFFF44336)
        NotificationType.LISTING_HELD        -> Icons.Default.HourglassEmpty to Color(0xFFFF9800)
        NotificationType.APPEAL_RESOLVED     -> Icons.Default.Gavel          to Color(0xFF9C27B0)
        NotificationType.TRUST_LEVEL_UP      -> Icons.Default.Star           to Color(0xFFFFB300)
        NotificationType.ACCOUNT_VERIFIED    -> Icons.Default.Verified       to Color(0xFF2196F3)
        NotificationType.ACCOUNT_SUSPENDED   -> Icons.Default.Block          to Color(0xFFF44336)
        NotificationType.COOLDOWN_APPLIED    -> Icons.Default.Schedule       to Color(0xFFFF9800)
        NotificationType.MODERATION_DECISION -> Icons.Default.Policy         to Color(0xFF607D8B)
        NotificationType.MILESTONE           -> Icons.Default.EmojiEvents    to Color(0xFFFFB300)
        NotificationType.REPORT_READY        -> Icons.Default.Assessment     to Color(0xFF2196F3)
        else                                 -> Icons.Default.Notifications  to Color(0xFF9E9E9E)
    }
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(color.copy(alpha = 0.15f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
    }
}

// ── Empty state ───────────────────────────────────────────────────────────────
@Composable
private fun EmptyNotifications(filter: NotificationFilter) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.NotificationsNone, contentDescription = null,
                modifier = Modifier.size(64.dp),
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f))
            Spacer(Modifier.height(12.dp))
            Text(
                if (filter == NotificationFilter.UNREAD) "All caught up!" else "No ${filter.label.lowercase()} notifications",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
            )
        }
    }
}

// ── Unread badge ──────────────────────────────────────────────────────────────
@Composable
fun UnreadBadge(count: Int, small: Boolean = false) {
    val size = if (small) 18.dp else 22.dp
    val fontSize = if (small) 9.sp else 11.sp
    Box(
        Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.error),
        contentAlignment = Alignment.Center
    ) {
        Text(
            if (count > 99) "99+" else "$count",
            color = MaterialTheme.colorScheme.onError,
            fontSize = fontSize, fontWeight = FontWeight.Bold
        )
    }
}

// ── Preferences Sheet ─────────────────────────────────────────────────────────
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotificationPreferencesSheet(
    prefs: NotificationPreferences,
    onSave: (NotificationPreferences) -> Unit,
    onDismiss: () -> Unit
) {
    var current by remember { mutableStateOf(prefs) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
            Text("Notification Settings", fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(16.dp))

            PrefToggle("New Followers",         current.newFollower)      { current = current.copy(newFollower = it) }
            PrefToggle("Warnings & Violations", current.warnings)         { current = current.copy(warnings = it) }
            PrefToggle("Review Received",       current.reviews)          { current = current.copy(reviews = it) }
            PrefToggle("Listing Decisions",     current.listingDecisions) { current = current.copy(listingDecisions = it) }
            PrefToggle("Appeal Updates",        current.appeals)          { current = current.copy(appeals = it) }
            PrefToggle("Trust & Safety",        current.trustUpdates)     { current = current.copy(trustUpdates = it) }
            PrefToggle("Milestones",            current.milestones)       { current = current.copy(milestones = it) }
            PrefToggle("System Alerts",         current.systemAlerts)     { current = current.copy(systemAlerts = it) }

            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            PrefToggle("Push Notifications", current.pushEnabled) { current = current.copy(pushEnabled = it) }

            Spacer(Modifier.height(16.dp))
            Button(onClick = { onSave(current); onDismiss() }, Modifier.fillMaxWidth()) {
                Text("Save Preferences")
            }
        }
    }
}

@Composable
private fun PrefToggle(label: String, value: Boolean, onToggle: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = value, onCheckedChange = onToggle)
    }
}
