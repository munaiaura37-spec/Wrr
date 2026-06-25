package com.example.ui.screens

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.trust.models.*
import com.example.viewmodel.TrustSafetyViewModel

// ============================================================================
// ADMIN MODERATION DASHBOARD
// Full-featured admin panel for Trust & Safety operations.
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminModerationDashboard(
    adminId: String,
    viewModel: TrustSafetyViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.adminState.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) { viewModel.loadAdminDashboard() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Moderation Dashboard", fontWeight = FontWeight.Bold)
                        Text("Admin Panel", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.loadAdminDashboard() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer
                )
            )
        }
    ) { padding ->
        if (state.isLoading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        Column(Modifier.fillMaxSize().padding(padding)) {
            // Stats row
            ModerationStatsRow(state.stats)

            // Tabs
            val tabs = listOf(
                "Queue (${state.stats.totalPending})",
                "Appeals (${state.stats.totalAppeals})",
                "History"
            )
            TabRow(selectedTabIndex = selectedTab) {
                tabs.forEachIndexed { i, tab ->
                    Tab(selected = selectedTab == i, onClick = { selectedTab = i },
                        text = { Text(tab, fontSize = 12.sp) })
                }
            }

            when (selectedTab) {
                0 -> ModerationQueueTab(state.pendingQueue, adminId, viewModel)
                1 -> PendingAppealsTab(state.pendingAppeals, adminId, viewModel)
                2 -> ModerationHistoryTab(state.recentDecisions)
            }
        }
    }
}

// ── Stats Row ─────────────────────────────────────────────────────────────────
@Composable
fun ModerationStatsRow(stats: ModerationStats) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AdminStatCard("Pending",  stats.totalPending.toString(),   Color(0xFFFF9800), Icons.Default.HourglassEmpty, Modifier.weight(1f))
        AdminStatCard("Approved", stats.totalApproved.toString(),  Color(0xFF4CAF50), Icons.Default.CheckCircle, Modifier.weight(1f))
        AdminStatCard("Rejected", stats.totalRejected.toString(),  Color(0xFFF44336), Icons.Default.Cancel, Modifier.weight(1f))
        AdminStatCard("Appeals",  stats.totalAppeals.toString(),   Color(0xFF9C27B0), Icons.Default.Gavel, Modifier.weight(1f))
    }
}

@Composable
fun AdminStatCard(label: String, value: String, color: Color, icon: ImageVector, modifier: Modifier = Modifier) {
    Card(modifier = modifier, shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.1f))) {
        Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
            Text(value, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = color)
            Text(label, fontSize = 10.sp, color = color.copy(alpha = 0.8f))
        }
    }
}

// ── Moderation Queue Tab ──────────────────────────────────────────────────────
@Composable
fun ModerationQueueTab(
    items: List<ModerationQueueItem>,
    adminId: String,
    viewModel: TrustSafetyViewModel
) {
    if (items.isEmpty()) {
        EmptyState("Queue is empty — all caught up!", Icons.Default.CheckCircle)
        return
    }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(items) { item ->
            ModerationQueueCard(item = item, adminId = adminId, onDecide = { decision ->
                viewModel.decideQueueItem(item.id ?: "", decision, adminId)
            })
        }
    }
}

@Composable
fun ModerationQueueCard(
    item: ModerationQueueItem,
    adminId: String,
    onDecide: (String) -> Unit
) {
    var showDetails by remember { mutableStateOf(false) }
    val riskColor = when {
        item.riskScore >= 70 -> Color(0xFFF44336)
        item.riskScore >= 40 -> Color(0xFFFF9800)
        else                 -> Color(0xFF4CAF50)
    }

    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "${item.contentType.uppercase()}  •  ID: ${item.contentId.take(8)}...",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                    )
                    Text("Priority: ${item.priority}", style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium)
                }
                RiskScorePill(item.riskScore, riskColor)
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = { showDetails = !showDetails }, modifier = Modifier.size(32.dp)) {
                    Icon(
                        if (showDetails) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null
                    )
                }
            }

            item.autoDecision?.let { auto ->
                Spacer(Modifier.height(4.dp))
                Text("AI recommendation: $auto",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary)
            }

            if (showDetails) {
                Spacer(Modifier.height(6.dp))
                Text("Submitted by: ${item.submitterId.take(16)}...",
                    style = MaterialTheme.typography.bodySmall)
                Text("Status: ${item.status}",
                    style = MaterialTheme.typography.bodySmall)
                item.createdAt?.let {
                    Text("Received: $it", style = MaterialTheme.typography.bodySmall)
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onDecide("approved") },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4CAF50))
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Approve", fontSize = 12.sp)
                }
                Button(
                    onClick = { onDecide("held_for_review") },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF9800))
                ) {
                    Icon(Icons.Default.HourglassEmpty, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Hold", fontSize = 12.sp)
                }
                Button(
                    onClick = { onDecide("rejected") },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF44336))
                ) {
                    Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reject", fontSize = 12.sp)
                }
            }
        }
    }
}

// ── Appeals Tab ───────────────────────────────────────────────────────────────
@Composable
fun PendingAppealsTab(
    appeals: List<ModerationAppeal>,
    adminId: String,
    viewModel: TrustSafetyViewModel
) {
    if (appeals.isEmpty()) {
        EmptyState("No pending appeals", Icons.Default.Gavel)
        return
    }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(appeals) { appeal ->
            AdminAppealCard(appeal = appeal, onResolve = { decision, note ->
                viewModel.resolveAppeal(appeal.id ?: "", decision, note, adminId)
            })
        }
    }
}

@Composable
fun AdminAppealCard(appeal: ModerationAppeal, onResolve: (String, String) -> Unit) {
    var showResolveDialog by remember { mutableStateOf(false) }
    var adminNote by remember { mutableStateOf("") }
    var selectedDecision by remember { mutableStateOf("approved") }

    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Gavel, contentDescription = null,
                    modifier = Modifier.size(18.dp), tint = Color(0xFF9C27B0))
                Spacer(Modifier.width(8.dp))
                Text("${appeal.contentType.uppercase()} Appeal",
                    fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.weight(1f))
                Text(appeal.createdAt?.take(10) ?: "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
            }
            Spacer(Modifier.height(8.dp))
            Text("Appellant: ${appeal.appellantId.take(16)}...",
                style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(4.dp))
            Text(appeal.appealReason, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f))
            appeal.additionalInfo?.let {
                Spacer(Modifier.height(4.dp))
                Text("Additional: $it", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { selectedDecision = "escalated"; showResolveDialog = true },
                    modifier = Modifier.weight(1f)
                ) { Text("Escalate", fontSize = 12.sp) }
                Button(
                    onClick = { selectedDecision = "rejected"; showResolveDialog = true },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF44336))
                ) { Text("Deny", fontSize = 12.sp) }
                Button(
                    onClick = { selectedDecision = "approved"; showResolveDialog = true },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4CAF50))
                ) { Text("Approve", fontSize = 12.sp) }
            }
        }
    }

    if (showResolveDialog) {
        AlertDialog(
            onDismissRequest = { showResolveDialog = false },
            title = { Text("Resolve Appeal") },
            text = {
                Column {
                    Text("Decision: ${selectedDecision.replaceFirstChar { it.uppercase() }}",
                        fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = adminNote,
                        onValueChange = { adminNote = it },
                        label = { Text("Admin Note (shown to user)") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onResolve(selectedDecision, adminNote)
                    showResolveDialog = false
                }) { Text("Confirm") }
            },
            dismissButton = {
                TextButton(onClick = { showResolveDialog = false }) { Text("Cancel") }
            }
        )
    }
}

// ── History Tab ───────────────────────────────────────────────────────────────
@Composable
fun ModerationHistoryTab(decisions: List<ModerationDecisionRecord>) {
    if (decisions.isEmpty()) {
        EmptyState("No decisions recorded yet", Icons.Default.History)
        return
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(decisions) { decision ->
            DecisionHistoryRow(decision)
        }
    }
}

@Composable
fun DecisionHistoryRow(decision: ModerationDecisionRecord) {
    val (color, icon) = when (decision.decision) {
        "approved"           -> Pair(Color(0xFF4CAF50), Icons.Default.CheckCircle)
        "rejected"           -> Pair(Color(0xFFF44336), Icons.Default.Cancel)
        "held_for_review"    -> Pair(Color(0xFFFF9800), Icons.Default.HourglassEmpty)
        else                 -> Pair(Color(0xFF9E9E9E), Icons.Default.Info)
    }
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("${decision.contentType.uppercase()}  •  ${decision.decision.uppercase()}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold, color = color)
                Text("By: ${decision.decidedBy}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
            }
            RiskScorePill(decision.finalRiskScore, color)
        }
    }
}
