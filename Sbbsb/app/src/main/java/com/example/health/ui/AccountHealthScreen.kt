package com.example.health.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.health.AccountHealthViewModel
import com.example.health.models.*

// ============================================================================
// ACCOUNT HEALTH DASHBOARD SCREEN
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountHealthScreen(
    userId: String,
    viewModel: AccountHealthViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsState()

    LaunchedEffect(userId) { viewModel.load(userId) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Account Health", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Back") }
                },
                actions = {
                    IconButton(onClick = { viewModel.load(userId) }) {
                        Icon(Icons.Default.Refresh, "Refresh")
                    }
                }
            )
        }
    ) { padding ->
        if (state.isLoading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize().padding(padding)
        ) {
            // ── Health score hero ─────────────────────────────────────────────
            item { HealthScoreHero(state) }

            // ── Weekly stats ──────────────────────────────────────────────────
            item { WeeklyStatsRow(state) }

            // ── Verification status ───────────────────────────────────────────
            item { VerificationCard(state.verificationStatus) }

            // ── Active warnings ───────────────────────────────────────────────
            if (state.activeWarnings.isNotEmpty()) {
                item { ActiveWarningsCard(state.activeWarnings) }
            }

            // ── Moderation history ────────────────────────────────────────────
            item { ModerationHistoryCard(state.moderationHistory) }

            // ── Recommendations ───────────────────────────────────────────────
            state.currentSnapshot?.recommendations?.let { recs ->
                if (recs.isNotEmpty()) {
                    item { RecommendationsCard(recs) }
                }
            }

            // ── Weekly history chart (simplified) ─────────────────────────────
            if (state.weeklyHistory.size >= 2) {
                item { HealthTrendCard(state.weeklyHistory, state.trend) }
            }
        }
    }
}

// ── Health Score Hero ─────────────────────────────────────────────────────────
@Composable
private fun HealthScoreHero(state: AccountHealthUiState) {
    val snapshot = state.currentSnapshot
    val band = snapshot?.bandEnum ?: HealthBand.GOOD
    val bandColor = try { Color(android.graphics.Color.parseColor(band.colorHex)) }
                    catch (e: Exception) { Color(0xFF4CAF50) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = bandColor.copy(alpha = 0.08f))
    ) {
        Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column {
                    Text("Health Score", style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                    Text("${snapshot?.healthScore ?: 100}",
                        fontSize = 56.sp, fontWeight = FontWeight.ExtraBold, color = bandColor)
                    Surface(shape = RoundedCornerShape(50), color = bandColor.copy(alpha = 0.15f)) {
                        Text(band.label, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            color = bandColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Trust Score", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                    Text("${snapshot?.trustScore ?: 100}",
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface)
                    TrustLevelBadge(snapshot?.trustLevel ?: 1)
                }
            }

            Spacer(Modifier.height(12.dp))
            Text(band.description, style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))

            // Trend delta
            val delta = state.trend.healthScoreDelta
            if (delta != 0) {
                Spacer(Modifier.height(8.dp))
                TrendChip(delta, "vs last week")
            }
        }
    }
}

// ── Weekly Stats ──────────────────────────────────────────────────────────────
@Composable
private fun WeeklyStatsRow(state: AccountHealthUiState) {
    val s = state.currentSnapshot ?: return
    Text("This Week", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        WeeklyStatCard("Listings",  s.listingsThisWeek.toString(),  Icons.Default.Inventory,      Color(0xFF2196F3), state.trend.salesDelta, Modifier.weight(1f))
        WeeklyStatCard("Sales",     s.salesThisWeek.toString(),     Icons.Default.ShoppingCart,   Color(0xFF4CAF50), state.trend.salesDelta, Modifier.weight(1f))
        WeeklyStatCard("Revenue",   "£${"%.0f".format(s.revenueThisWeek)}", Icons.Default.AttachMoney, Color(0xFFFFB300), 0, Modifier.weight(1f))
    }
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        WeeklyStatCard("Reviews",   s.reviewsReceived.toString(),  Icons.Default.Star,           Color(0xFFFFB300), 0, Modifier.weight(1f))
        WeeklyStatCard("Rating",    if (s.avgRatingThisWeek > 0) "${"%.1f".format(s.avgRatingThisWeek)}★" else "—",
                                                                   Icons.Default.Grade,          Color(0xFFFFB300), 0, Modifier.weight(1f))
        WeeklyStatCard("Warnings",  s.activeWarnings.toString(),   Icons.Default.Warning,        Color(0xFFF44336), state.trend.warningsDelta, Modifier.weight(1f))
    }
}

@Composable
private fun WeeklyStatCard(
    label: String, value: String, icon: ImageVector, color: Color, delta: Int, modifier: Modifier = Modifier
) {
    Card(modifier = modifier, shape = RoundedCornerShape(10.dp)) {
        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
            Spacer(Modifier.height(4.dp))
            Text(value, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text(label, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
            if (delta != 0) TrendChip(delta, "")
        }
    }
}

// ── Verification Card ─────────────────────────────────────────────────────────
@Composable
private fun VerificationCard(status: VerificationStatus) {
    val color = try { Color(android.graphics.Color.parseColor(status.colorHex)) }
                catch (e: Exception) { Color(0xFF9E9E9E) }
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                when (status) {
                    VerificationStatus.VERIFIED  -> Icons.Default.Verified
                    VerificationStatus.PENDING   -> Icons.Default.HourglassEmpty
                    VerificationStatus.REJECTED  -> Icons.Default.Cancel
                    else                         -> Icons.Default.Help
                },
                contentDescription = null, tint = color, modifier = Modifier.size(28.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Verification Status", fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyMedium)
                Text(status.label, color = color, style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold)
            }
            when (status) {
                VerificationStatus.UNVERIFIED ->
                    FilledTonalButton(onClick = {}, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                        Text("Verify", fontSize = 12.sp)
                    }
                VerificationStatus.PENDING ->
                    Text("Under review", style = MaterialTheme.typography.bodySmall,
                        color = color, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
                else -> {}
            }
        }
    }
}

// ── Active Warnings Card ──────────────────────────────────────────────────────
@Composable
private fun ActiveWarningsCard(warnings: List<AccountWarning>) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFF44336).copy(alpha = 0.06f))) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, null, tint = Color(0xFFF44336), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Active Warnings (${warnings.size})", fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleSmall)
            }
            Spacer(Modifier.height(8.dp))
            warnings.take(3).forEach { warning ->
                val wColor = try { Color(android.graphics.Color.parseColor(warning.severityColor)) }
                             catch (e: Exception) { Color(0xFFFF9800) }
                Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
                    Box(Modifier.size(8.dp).clip(androidx.compose.foundation.shape.CircleShape)
                        .background(wColor).align(Alignment.CenterVertically))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(warning.title, fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.bodySmall)
                        Text(warning.description, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
                    }
                }
            }
        }
    }
}

// ── Moderation History Card ───────────────────────────────────────────────────
@Composable
private fun ModerationHistoryCard(history: List<ModerationHistoryItem>) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Gavel, null, modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("Moderation History", fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleSmall)
            }
            if (history.isEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text("No moderation actions on record",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f))
            } else {
                Spacer(Modifier.height(8.dp))
                history.take(5).forEach { item ->
                    val dColor = try { Color(android.graphics.Color.parseColor(item.decisionColor)) }
                                 catch (e: Exception) { Color(0xFF9E9E9E) }
                    Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(androidx.compose.foundation.shape.CircleShape)
                            .background(dColor))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${item.contentType.uppercase()} — ${item.decision.replace("_", " ").uppercase()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = dColor, fontWeight = FontWeight.SemiBold)
                            item.reason?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                    maxLines = 1)
                            }
                        }
                        Text(item.decidedAt.take(10), style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
                    }
                    HorizontalDivider(Modifier.padding(start = 18.dp), thickness = 0.5.dp)
                }
            }
        }
    }
}

// ── Recommendations Card ──────────────────────────────────────────────────────
@Composable
private fun RecommendationsCard(recommendations: List<String>) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Lightbulb, null, modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.width(8.dp))
                Text("Recommendations", fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Spacer(Modifier.height(8.dp))
            recommendations.forEach { rec ->
                Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
                    Text("•", modifier = Modifier.padding(end = 8.dp),
                        color = MaterialTheme.colorScheme.secondary)
                    Text(rec, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
        }
    }
}

// ── Health Trend Card ─────────────────────────────────────────────────────────
@Composable
private fun HealthTrendCard(history: List<AccountHealthSnapshot>, trend: HealthTrend) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text("8-Week Trend", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                TrendStat("Trust",  "${trend.trustScoreDelta.let { if (it >= 0) "+$it" else "$it" }}", trend.trustScoreDelta >= 0)
                TrendStat("Sales",  "${trend.salesDelta.let { if (it >= 0) "+$it" else "$it" }}",      trend.salesDelta >= 0)
                TrendStat("Rating", "${"%.1f".format(trend.ratingDelta).let { if (trend.ratingDelta >= 0) "+$it" else it }}★", trend.ratingDelta >= 0)
                TrendStat("Health", "${trend.healthScoreDelta.let { if (it >= 0) "+$it" else "$it" }}", trend.healthScoreDelta >= 0)
            }
        }
    }
}

@Composable
private fun TrendStat(label: String, value: String, positive: Boolean) {
    val color = if (positive) Color(0xFF4CAF50) else Color(0xFFF44336)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontWeight = FontWeight.Bold, color = color, fontSize = 16.sp)
        Text(label, style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
    }
}

// ── Shared components ─────────────────────────────────────────────────────────
@Composable
private fun TrustLevelBadge(level: Int) {
    val color = when (level) {
        1 -> Color(0xFF9E9E9E); 2 -> Color(0xFF2196F3)
        3 -> Color(0xFF4CAF50); 4 -> Color(0xFFFFB300); else -> Color(0xFF9E9E9E)
    }
    Surface(shape = RoundedCornerShape(50), color = color.copy(alpha = 0.15f)) {
        Text("Level $level", modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun TrendChip(delta: Int, suffix: String) {
    val positive = delta >= 0
    val color = if (positive) Color(0xFF4CAF50) else Color(0xFFF44336)
    val icon  = if (positive) Icons.Default.TrendingUp else Icons.Default.TrendingDown
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = color, modifier = Modifier.size(12.dp))
        Text(" ${if (positive) "+$delta" else "$delta"} $suffix".trim(),
            fontSize = 10.sp, color = color, fontWeight = FontWeight.Medium)
    }
}
