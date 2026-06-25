package com.example.ui.screens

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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.trust.models.*
import com.example.viewmodel.TrustSafetyViewModel

// ============================================================================
// TRUST & SAFETY SCREENS — USER-FACING
// ============================================================================

// ── Main Trust Dashboard ──────────────────────────────────────────────────────
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrustDashboardScreen(
    userId: String,
    viewModel: TrustSafetyViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) }

    LaunchedEffect(userId) { viewModel.loadUserTrustData(userId) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Trust & Safety", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.loadUserTrustData(userId) }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh")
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

        Column(Modifier.fillMaxSize().padding(padding)) {
            // Trust Score Hero
            state.riskScores?.let { scores ->
                TrustScoreHero(scores)
            }

            // Tabs
            val tabs = listOf("Overview", "Devices", "Listings", "Appeals")
            ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 16.dp) {
                tabs.forEachIndexed { i, tab ->
                    Tab(selected = selectedTab == i, onClick = { selectedTab = i },
                        text = { Text(tab) })
                }
            }

            when (selectedTab) {
                0 -> TrustOverviewTab(state, viewModel, userId)
                1 -> DeviceLogsTab(state.deviceLogs)
                2 -> ListingLogsTab(state.listingLogs)
                3 -> AppealsTab(state.appeals, userId, viewModel)
            }
        }
    }
}

@Composable
fun TrustScoreHero(scores: ComprehensiveRiskScore) {
    val trustColor = when {
        scores.trustScore >= 70 -> Color(0xFF4CAF50)
        scores.trustScore >= 50 -> Color(0xFFFF9800)
        scores.trustScore >= 30 -> Color(0xFFF44336)
        else                    -> Color(0xFF9C27B0)
    }

    Card(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(
            Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "${scores.trustScore}",
                fontSize = 64.sp,
                fontWeight = FontWeight.ExtraBold,
                color = trustColor
            )
            Text(
                text = "Trust Score  •  ${scores.trustBand}",
                style = MaterialTheme.typography.titleMedium,
                color = trustColor
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = scores.trustLevelEnum.label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
            )

            Spacer(Modifier.height(16.dp))

            // Risk Score Grid
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                MiniScoreChip("Account", scores.accountRiskScore, isRisk = true)
                MiniScoreChip("Seller",  scores.sellerRiskScore,  isRisk = true)
                MiniScoreChip("Device",  scores.deviceRiskScore,  isRisk = true)
                MiniScoreChip("Review",  scores.reviewRiskScore,  isRisk = true)
            }

            if (scores.isSuspended) {
                Spacer(Modifier.height(12.dp))
                StatusChip("Account Restricted", Color(0xFFF44336))
            } else if (scores.isFlagged) {
                Spacer(Modifier.height(12.dp))
                StatusChip("Under Monitoring", Color(0xFFFF9800))
            }
        }
    }
}

@Composable
fun MiniScoreChip(label: String, score: Int, isRisk: Boolean) {
    val color = if (isRisk) {
        when { score >= 70 -> Color(0xFFF44336); score >= 40 -> Color(0xFFFF9800); else -> Color(0xFF4CAF50) }
    } else {
        when { score >= 70 -> Color(0xFF4CAF50); score >= 40 -> Color(0xFFFF9800); else -> Color(0xFFF44336) }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = "$score", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = color)
        Text(text = label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
    }
}

@Composable
fun StatusChip(text: String, color: Color) {
    Surface(shape = RoundedCornerShape(50), color = color.copy(alpha = 0.15f)) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Warning, contentDescription = null,
                tint = color, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

// ── Overview Tab ──────────────────────────────────────────────────────────────
@Composable
fun TrustOverviewTab(
    state: TrustSafetyUiState,
    viewModel: TrustSafetyViewModel,
    userId: String
) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Seller Trust Level
        state.sellerTrustLevel?.let { level ->
            item { SellerTrustLevelCard(level) }
        }

        // Score breakdown
        state.riskScores?.let { scores ->
            item {
                RiskScoreBreakdownCard(scores)
            }
        }

        // Recent flagged activity
        val flaggedListings = state.listingLogs.filter { it.finalRiskScore >= 50 }.take(3)
        if (flaggedListings.isNotEmpty()) {
            item {
                SectionHeader("Recent Flagged Listings", Icons.Default.Warning)
                flaggedListings.forEach { log ->
                    ListingRiskRow(log)
                }
            }
        }
    }
}

@Composable
fun SellerTrustLevelCard(level: SellerTrustLevel) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Star, contentDescription = null,
                    tint = Color(0xFFFFB300), modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Seller Trust Level", fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.weight(1f))
                LevelBadge(level.trustLevelEnum)
            }
            Spacer(Modifier.height(12.dp))

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                StatItem("Approved", level.approvedListings.toString())
                StatItem("Rejected", level.rejectedListings.toString())
                StatItem("Sales", level.totalSales.toString())
                StatItem("Rating", if (level.avgRating > 0) "%.1f".format(level.avgRating) else "—")
            }

            if (!level.canPostNow) {
                Spacer(Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFFF44336).copy(alpha = 0.1f)
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Schedule, contentDescription = null,
                            tint = Color(0xFFF44336), modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Cooldown: ${level.cooldownDisplay()}",
                            color = Color(0xFFF44336), fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun LevelBadge(level: TrustLevel) {
    val color = when (level) {
        TrustLevel.NEW_SELLER      -> Color(0xFF9E9E9E)
        TrustLevel.VERIFIED_SELLER -> Color(0xFF2196F3)
        TrustLevel.TRUSTED_SELLER  -> Color(0xFF4CAF50)
        TrustLevel.TOP_SELLER      -> Color(0xFFFFB300)
    }
    Surface(shape = RoundedCornerShape(50), color = color.copy(alpha = 0.15f)) {
        Text(
            text = "Level ${level.level}  •  ${level.label}",
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun StatItem(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
        Text(label, style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
    }
}

@Composable
fun RiskScoreBreakdownCard(scores: ComprehensiveRiskScore) {
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text("Risk Score Breakdown", fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))

            ScoreBar("Trust Score",    scores.trustScore,        Color(0xFF4CAF50), isPositive = true)
            ScoreBar("Account Risk",   scores.accountRiskScore,  Color(0xFFF44336))
            ScoreBar("Seller Risk",    scores.sellerRiskScore,   Color(0xFFFF9800))
            ScoreBar("Buyer Risk",     scores.buyerRiskScore,    Color(0xFFFF9800))
            ScoreBar("Listing Risk",   scores.listingRiskScore,  Color(0xFFF44336))
            ScoreBar("Review Risk",    scores.reviewRiskScore,   Color(0xFF9C27B0))
            ScoreBar("Device Risk",    scores.deviceRiskScore,   Color(0xFF2196F3))
        }
    }
}

@Composable
fun ScoreBar(label: String, score: Int, color: Color, isPositive: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.width(100.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
        LinearProgressIndicator(
            progress = { score / 100f },
            modifier = Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)),
            color = color,
            trackColor = color.copy(alpha = 0.1f)
        )
        Spacer(Modifier.width(8.dp))
        Text("$score", style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold, color = color, modifier = Modifier.width(28.dp))
    }
}

// ── Device Logs Tab ───────────────────────────────────────────────────────────
@Composable
fun DeviceLogsTab(logs: List<DeviceRiskLog>) {
    if (logs.isEmpty()) {
        EmptyState("No device events recorded", Icons.Default.PhoneAndroid)
        return
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(logs) { log -> DeviceRiskCard(log) }
    }
}

@Composable
fun DeviceRiskCard(log: DeviceRiskLog) {
    val riskColor = when {
        log.riskScore >= 70 -> Color(0xFFF44336)
        log.riskScore >= 40 -> Color(0xFFFF9800)
        else                -> Color(0xFF4CAF50)
    }
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.PhoneAndroid, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(log.deviceId.take(16) + "...",
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Spacer(Modifier.weight(1f))
                RiskScorePill(log.riskScore, riskColor)
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(log.riskFlags, riskColor)
            log.ipAddress?.let {
                Text("IP: $it  •  ${log.countryCode ?: ""}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
            }
        }
    }
}

// ── Listing Logs Tab ──────────────────────────────────────────────────────────
@Composable
fun ListingLogsTab(logs: List<ListingRiskLog>) {
    if (logs.isEmpty()) {
        EmptyState("No listing events recorded", Icons.Default.Inventory)
        return
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(logs) { log -> ListingRiskRow(log) }
    }
}

@Composable
fun ListingRiskRow(log: ListingRiskLog) {
    val (color, icon) = when (log.decision) {
        "approved"           -> Pair(Color(0xFF4CAF50), Icons.Default.CheckCircle)
        "rejected"           -> Pair(Color(0xFFF44336), Icons.Default.Cancel)
        "held_for_review"    -> Pair(Color(0xFFFF9800), Icons.Default.HourglassEmpty)
        "reduced_visibility" -> Pair(Color(0xFF9C27B0), Icons.Default.VisibilityOff)
        else                 -> Pair(Color(0xFF9E9E9E), Icons.Default.Info)
    }
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(log.title, style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium, maxLines = 1)
                Text(log.decision.replace("_", " ").uppercase(),
                    style = MaterialTheme.typography.labelSmall, color = color)
            }
            RiskScorePill(log.finalRiskScore, color)
        }
    }
}

// ── Appeals Tab ───────────────────────────────────────────────────────────────
@Composable
fun AppealsTab(
    appeals: List<ModerationAppeal>,
    userId: String,
    viewModel: TrustSafetyViewModel
) {
    var showSubmitDialog by remember { mutableStateOf(false) }

    Column {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("My Appeals", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            FilledTonalButton(onClick = { showSubmitDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("New Appeal")
            }
        }

        if (appeals.isEmpty()) {
            EmptyState("No appeals submitted", Icons.Default.Gavel)
        } else {
            LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(appeals) { appeal -> AppealCard(appeal) }
            }
        }
    }

    if (showSubmitDialog) {
        SubmitAppealDialog(
            userId = userId,
            onSubmit = { appeal ->
                viewModel.submitAppeal(appeal)
                showSubmitDialog = false
            },
            onDismiss = { showSubmitDialog = false }
        )
    }
}

@Composable
fun AppealCard(appeal: ModerationAppeal) {
    val statusColor = when (appeal.status) {
        "approved"     -> Color(0xFF4CAF50)
        "rejected"     -> Color(0xFFF44336)
        "pending"      -> Color(0xFFFF9800)
        "escalated"    -> Color(0xFF9C27B0)
        else           -> Color(0xFF9E9E9E)
    }
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(appeal.contentType.replaceFirstChar { it.uppercase() },
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Spacer(Modifier.weight(1f))
                Surface(shape = RoundedCornerShape(50), color = statusColor.copy(alpha = 0.15f)) {
                    Text(appeal.statusDisplay,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        color = statusColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(appeal.appealReason, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), maxLines = 2)
            appeal.adminNote?.let {
                Spacer(Modifier.height(4.dp))
                Text("Admin: $it", style = MaterialTheme.typography.bodySmall,
                    color = statusColor, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
            }
        }
    }
}

@Composable
fun SubmitAppealDialog(
    userId: String,
    onSubmit: (ModerationAppeal) -> Unit,
    onDismiss: () -> Unit
) {
    var decisionId by remember { mutableStateOf("") }
    var contentType by remember { mutableStateOf("listing") }
    var contentId by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var info by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Submit Appeal", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Explain why you believe this decision should be reversed.",
                    style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = contentId,
                    onValueChange = { contentId = it },
                    label = { Text("Listing ID") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Reason for Appeal *") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 5
                )
                OutlinedTextField(
                    value = info,
                    onValueChange = { info = it },
                    label = { Text("Additional Information") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 4
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (reason.isNotBlank()) {
                        onSubmit(ModerationAppeal(
                            decisionId = decisionId.ifBlank { "manual" },
                            appellantId = userId,
                            contentType = contentType,
                            contentId = contentId,
                            appealReason = reason,
                            additionalInfo = info.ifBlank { null }
                        ))
                    }
                },
                enabled = reason.isNotBlank()
            ) { Text("Submit Appeal") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

// ── Product Rejection Screen ──────────────────────────────────────────────────
@Composable
fun ProductRejectionScreen(
    listingTitle: String,
    rejectionReason: String?,
    ruleViolated: String?,
    suggestedFixes: List<String>,
    canAppeal: Boolean,
    onAppeal: () -> Unit,
    onBack: () -> Unit
) {
    Scaffold(
        topBar = {
            @OptIn(ExperimentalMaterial3Api::class)
            TopAppBar(
                title = { Text("Listing Not Published") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(24.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(16.dp))
            Icon(Icons.Default.Cancel, contentDescription = null,
                tint = Color(0xFFF44336), modifier = Modifier.size(64.dp))
            Spacer(Modifier.height(16.dp))
            Text("Your product could not be published",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text("because it may violate marketplace policies.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                textAlign = TextAlign.Center)

            Spacer(Modifier.height(24.dp))

            // Reason card
            rejectionReason?.let { reason ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = Color(0xFFF44336).copy(alpha = 0.08f)
                    )
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Why was it rejected?",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(6.dp))
                        Text(reason, style = MaterialTheme.typography.bodySmall)
                        ruleViolated?.let {
                            Spacer(Modifier.height(4.dp))
                            Text("Rule: ${it.replace("_", " ").lowercase()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFF44336))
                        }
                    }
                }
            }

            // Suggested fixes
            if (suggestedFixes.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("How to fix it", fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(8.dp))
                        suggestedFixes.forEach { fix ->
                            Row(Modifier.padding(vertical = 3.dp)) {
                                Text("•", modifier = Modifier.padding(end = 8.dp))
                                Text(fix, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(32.dp))

            if (canAppeal) {
                Button(onClick = onAppeal, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Gavel, contentDescription = null,
                        modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Appeal This Decision")
                }
                Spacer(Modifier.height(8.dp))
            }

            OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
                Text("Edit Listing")
            }
        }
    }
}

// ── Seller Cooldown Screen ────────────────────────────────────────────────────
@Composable
fun SellerCooldownScreen(
    cooldownDisplay: String,
    cooldownReason: String,
    trustLevel: TrustLevel,
    onViewTrustBenefits: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.Schedule, contentDescription = null,
            tint = Color(0xFFFF9800), modifier = Modifier.size(72.dp))
        Spacer(Modifier.height(24.dp))
        Text("Posting Cooldown", style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(cooldownDisplay, style = MaterialTheme.typography.headlineSmall,
            color = Color(0xFFFF9800), fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(16.dp))
        Text(cooldownReason, style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
        Spacer(Modifier.height(32.dp))
        FilledTonalButton(onClick = onViewTrustBenefits) {
            Text("How to unlock faster posting")
        }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onBack) { Text("Go Back") }
    }
}

// ── Trust Level Benefits Screen ───────────────────────────────────────────────
@Composable
fun TrustLevelBenefitsScreen(currentLevel: TrustLevel, onBack: () -> Unit) {
    @OptIn(ExperimentalMaterial3Api::class)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Trust Levels") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(padding)
        ) {
            items(TrustLevel.entries) { level ->
                TrustLevelCard(level = level, isCurrent = level == currentLevel)
            }
        }
    }
}

@Composable
fun TrustLevelCard(level: TrustLevel, isCurrent: Boolean) {
    val levelColor = when (level) {
        TrustLevel.NEW_SELLER      -> Color(0xFF9E9E9E)
        TrustLevel.VERIFIED_SELLER -> Color(0xFF2196F3)
        TrustLevel.TRUSTED_SELLER  -> Color(0xFF4CAF50)
        TrustLevel.TOP_SELLER      -> Color(0xFFFFB300)
    }
    val benefits = com.example.trust.seller.SellerCooldownManager.trustLevelBenefits(level)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        border = if (isCurrent) BorderStroke(2.dp, levelColor) else null
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(32.dp).clip(CircleShape).background(levelColor),
                    contentAlignment = Alignment.Center
                ) {
                    Text("${level.level}", color = Color.White, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(level.label, fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleSmall)
                    Text(level.description, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                }
                if (isCurrent) {
                    Spacer(Modifier.weight(1f))
                    Surface(shape = RoundedCornerShape(50), color = levelColor.copy(alpha = 0.15f)) {
                        Text("Current", modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            color = levelColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            benefits.forEach { benefit ->
                Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Check, contentDescription = null,
                        tint = levelColor, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(benefit, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

// ── Shared components ─────────────────────────────────────────────────────────

@Composable
fun RiskScorePill(score: Int, color: Color) {
    Surface(shape = RoundedCornerShape(50), color = color.copy(alpha = 0.15f)) {
        Text("$score", modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
            color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun FlowRow(flags: List<String>, color: Color) {
    if (flags.isEmpty()) return
    Row(modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        flags.take(5).forEach { flag ->
            Surface(shape = RoundedCornerShape(4.dp), color = color.copy(alpha = 0.1f)) {
                Text(flag.take(22), modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    fontSize = 10.sp, color = color)
            }
        }
        if (flags.size > 5) {
            Text("+${flags.size - 5} more", fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
        }
    }
}

@Composable
fun SectionHeader(title: String, icon: ImageVector) {
    Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(8.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun EmptyState(message: String, icon: ImageVector) {
    Column(
        Modifier.fillMaxWidth().padding(48.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = null,
            modifier = Modifier.size(48.dp),
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f))
        Spacer(Modifier.height(12.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
            textAlign = TextAlign.Center)
    }
}
