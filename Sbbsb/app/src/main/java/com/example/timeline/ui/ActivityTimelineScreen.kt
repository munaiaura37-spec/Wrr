package com.example.timeline.ui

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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.timeline.TimelineRepository
import com.example.timeline.models.*

// ============================================================================
// ACTIVITY TIMELINE SCREEN
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivityTimelineScreen(
    userId: String,
    repository: TimelineRepository,
    onBack: () -> Unit
) {
    var uiState by remember { mutableStateOf(TimelineUiState(isLoading = true)) }
    val listState = rememberLazyListState()

    LaunchedEffect(userId) {
        val events = repository.getTimeline(userId, limit = 100)
        val days   = repository.groupByDate(events)
        uiState = uiState.copy(events = events, days = days, isLoading = false)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Activity Timeline", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Back") }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {

            // ── Filter chips ──────────────────────────────────────────────────
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(TimelineFilter.entries) { filter ->
                    FilterChip(
                        selected = uiState.activeFilter == filter,
                        onClick = { uiState = uiState.copy(activeFilter = filter) },
                        label = { Text(filter.label, fontSize = 12.sp) }
                    )
                }
            }

            if (uiState.isLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                return@Scaffold
            }

            val filtered = uiState.filtered
            if (filtered.isEmpty()) {
                EmptyTimeline()
                return@Scaffold
            }

            // Re-group filtered events by date
            val filteredDays = repository.groupByDate(filtered)

            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                filteredDays.forEach { day ->
                    stickyHeader {
                        DayHeader(day.dateLabel)
                    }
                    itemsIndexed(day.events) { idx, event ->
                        TimelineEventRow(
                            event = event,
                            isLast = idx == day.events.lastIndex && day == filteredDays.last()
                        )
                    }
                }
            }
        }
    }
}

// ── Day header ────────────────────────────────────────────────────────────────
@Composable
private fun DayHeader(dateLabel: String) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 0.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HorizontalDivider(Modifier.weight(1f).padding(end = 8.dp))
            Text(dateLabel, style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
            HorizontalDivider(Modifier.weight(1f).padding(start = 8.dp))
        }
    }
}

// ── Single timeline event ─────────────────────────────────────────────────────
@Composable
private fun TimelineEventRow(event: TimelineEvent, isLast: Boolean) {
    val accentColor = try {
        Color(android.graphics.Color.parseColor(event.displayColor))
    } catch (e: Exception) { MaterialTheme.colorScheme.primary }

    Row(Modifier.fillMaxWidth()) {

        // ── Left: vertical line + dot ─────────────────────────────────────────
        Column(
            Modifier.width(48.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top connector line
            Box(Modifier.width(2.dp).height(8.dp).background(
                if (isLast) Color.Transparent else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)))

            // Event dot
            Box(
                Modifier.size(36.dp).clip(CircleShape).background(accentColor.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    resolveIcon(event.displayIcon),
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(18.dp)
                )
            }

            // Bottom connector line
            if (!isLast) {
                Box(Modifier.width(2.dp).weight(1f).defaultMinSize(minHeight = 24.dp)
                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)))
            }
        }

        // ── Right: content ────────────────────────────────────────────────────
        Column(Modifier.weight(1f).padding(start = 12.dp, bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    event.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = accentColor,
                    fontWeight = FontWeight.SemiBold
                )
                if (event.isAdminAction) {
                    Spacer(Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text("Admin", modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                            fontSize = 9.sp, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                }
                Spacer(Modifier.weight(1f))
                Text(event.displayTime,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
            }
            Spacer(Modifier.height(2.dp))
            Text(event.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            event.description?.let {
                Text(it, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
            }
        }
    }
}

// ── Empty state ───────────────────────────────────────────────────────────────
@Composable
private fun EmptyTimeline() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.Timeline, contentDescription = null,
                modifier = Modifier.size(64.dp),
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f))
            Spacer(Modifier.height(12.dp))
            Text("No activity yet", style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
        }
    }
}

// ── Icon resolver (icon name → ImageVector) ───────────────────────────────────
private fun resolveIcon(name: String): ImageVector = when (name) {
    "add_box"           -> Icons.Default.AddBox
    "edit"              -> Icons.Default.Edit
    "delete"            -> Icons.Default.Delete
    "price_change"      -> Icons.Default.PriceChange
    "sell"              -> Icons.Default.Sell
    "star"              -> Icons.Default.Star
    "rate_review"       -> Icons.Default.RateReview
    "verified"          -> Icons.Default.Verified
    "shield"            -> Icons.Default.Shield
    "gavel"             -> Icons.Default.Gavel
    "send"              -> Icons.Default.Send
    "person_add"        -> Icons.Default.PersonAdd
    "person_remove"     -> Icons.Default.PersonRemove
    "warning"           -> Icons.Default.Warning
    "schedule"          -> Icons.Default.Schedule
    "phone_android"     -> Icons.Default.PhoneAndroid
    "lock"              -> Icons.Default.Lock
    "download"          -> Icons.Default.Download
    "delete_forever"    -> Icons.Default.DeleteForever
    "check_circle"      -> Icons.Default.CheckCircle
    "cancel"            -> Icons.Default.Cancel
    "info"              -> Icons.Default.Info
    else                -> Icons.Default.RadioButtonChecked
}
