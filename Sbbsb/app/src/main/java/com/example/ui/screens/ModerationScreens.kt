package com.example.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.example.data.model.*
import com.example.moderation.RiskScorer
import com.example.viewmodel.ModerationViewModel

// ============================================================================
// MODERATION SCREENS — Compose UI
// ============================================================================

// ── Sellora brand colors ──────────────────────────────────────────────────────
private val SelloraPrimary  = Color(0xFF1A237E)
private val SelloraAccent   = Color(0xFFFFB300)
private val DangerRed       = Color(0xFFD32F2F)
private val WarningOrange   = Color(0xFFF57C00)
private val SafeGreen       = Color(0xFF2E7D32)
private val SurfaceGray     = Color(0xFFF5F5F5)

// ============================================================================
// 1. REMOVED MESSAGE BUBBLE
// Replaces a removed message in the chat list
// ============================================================================

@Composable
fun RemovedMessageBubble(
    messageId: String,
    isSender: Boolean,
    onTapLearnWhy: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val alignment = if (isSender) Alignment.CenterEnd else Alignment.CenterStart
    Box(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        contentAlignment = alignment
    ) {
        Column(
            horizontalAlignment = if (isSender) Alignment.End else Alignment.Start
        ) {
            Surface(
                shape = RoundedCornerShape(
                    topStart = 16.dp, topEnd = 16.dp,
                    bottomStart = if (isSender) 16.dp else 4.dp,
                    bottomEnd   = if (isSender) 4.dp  else 16.dp
                ),
                color  = Color(0xFFEEEEEE),
                border = BorderStroke(1.dp, Color(0xFFE0E0E0))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Shield,
                        contentDescription = null,
                        tint = Color(0xFF9E9E9E),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "This message was removed by Sellora.",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = Color(0xFF757575),
                            fontStyle = FontStyle.Italic
                        )
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            TextButton(
                onClick = { onTapLearnWhy(messageId) },
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
            ) {
                Text(
                    "Tap to learn why",
                    style = MaterialTheme.typography.labelSmall,
                    color = SelloraPrimary,
                    textDecoration = TextDecoration.Underline
                )
            }
        }
    }
}

// ============================================================================
// 2. MESSAGE STATUS INDICATOR
// Small label under a message showing moderation status
// ============================================================================

@Composable
fun MessageStatusIndicator(
    status: ModerationStatus,
    modifier: Modifier = Modifier
) {
    if (status == ModerationStatus.APPROVED || status == ModerationStatus.DELIVERED) return

    val (label, color) = when (status) {
        ModerationStatus.PENDING      -> "Pending Verification" to Color(0xFF9E9E9E)
        ModerationStatus.FLAGGED      -> "Flagged for Review"   to WarningOrange
        ModerationStatus.UNDER_REVIEW -> "Under Review"         to WarningOrange
        ModerationStatus.REMOVED      -> "Removed"              to DangerRed
        else                          -> return
    }

    Row(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (status == ModerationStatus.PENDING) {
            val infiniteTransition = rememberInfiniteTransition(label = "pulse")
            val alpha by infiniteTransition.animateFloat(
                initialValue = 0.3f, targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
                label = "alpha"
            )
            Icon(Icons.Filled.AccessTime, null, tint = color.copy(alpha = alpha), modifier = Modifier.size(10.dp))
        } else {
            Icon(Icons.Filled.Info, null, tint = color, modifier = Modifier.size(10.dp))
        }
        Text(label, style = MaterialTheme.typography.labelSmall, color = color)
    }
}

// ============================================================================
// 3. VIOLATION REASON MODAL
// Shown when user taps "Tap to learn why"
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViolationReasonModal(
    violations: List<Violation>,
    logId: String?,
    onDismiss: () -> Unit,
    onAppeal: (logId: String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryViolation = violations.maxByOrNull { it.severity }
    val category = primaryViolation?.let { ViolationCategory.from(it.category) } ?: ViolationCategory.OFF_PLATFORM

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = DangerRed.copy(alpha = 0.1f),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Shield, null, tint = DangerRed, modifier = Modifier.size(22.dp))
                    }
                }
                Column {
                    Text(
                        "Message Removed by Sellora",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF212121)
                    )
                    Text(
                        "Sellora Safety & Trust",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF9E9E9E)
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
            Divider()
            Spacer(Modifier.height(20.dp))

            // Violation reason
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = DangerRed.copy(alpha = 0.05f),
                border = BorderStroke(1.dp, DangerRed.copy(alpha = 0.2f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    InfoRow("Reason",         category.displayName)
                    Spacer(Modifier.height(8.dp))
                    InfoRow("Rule violated",  "Sellora Messaging Policy")
                }
            }

            Spacer(Modifier.height(16.dp))

            // Explanation
            Text(
                ViolationCategory.removalMessage(category.key),
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFF424242),
                lineHeight = 22.sp
            )

            Spacer(Modifier.height(20.dp))

            // Additional violations
            if (violations.size > 1) {
                Text(
                    "Additional violations detected:",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFF757575)
                )
                Spacer(Modifier.height(8.dp))
                violations.drop(1).forEach { v ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Circle, null, tint = WarningOrange, modifier = Modifier.size(6.dp))
                        Text(
                            ViolationCategory.from(v.category).displayName,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF616161)
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }

            Divider()
            Spacer(Modifier.height(16.dp))

            // Policy link
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.OpenInNew, null, tint = SelloraPrimary, modifier = Modifier.size(16.dp))
                Text(
                    "View Sellora Marketplace Policies",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SelloraPrimary,
                    textDecoration = TextDecoration.Underline,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(Modifier.height(20.dp))

            // Appeal button
            OutlinedButton(
                onClick = { onAppeal(logId) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.5.dp, SelloraPrimary)
            ) {
                Icon(Icons.Outlined.Flag, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Appeal This Decision", color = SelloraPrimary, fontWeight = FontWeight.SemiBold)
            }

            Spacer(Modifier.height(8.dp))

            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SelloraPrimary)
            ) {
                Text("Got it", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

// ============================================================================
// 4. SUSPENSION BANNER
// Shown at top of inbox when user is suspended
// ============================================================================

@Composable
fun SuspensionBanner(
    suspension: UserSuspension,
    modifier: Modifier = Modifier
) {
    val remaining = suspension.remainingDisplay()

    AnimatedVisibility(
        visible = suspension.isActive && suspension.remainingMillis() > 0,
        enter   = slideInVertically() + fadeIn(),
        exit    = slideOutVertically() + fadeOut()
    ) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            color = DangerRed
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Lock, null, tint = Color.White, modifier = Modifier.size(20.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Messaging temporarily restricted.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Time remaining: $remaining",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
            }
        }
    }
}

// ============================================================================
// 5. MESSAGING RESTRICTION SCREEN
// Shown when user tries to compose during suspension
// ============================================================================

@Composable
fun MessagingRestrictedScreen(
    suspension: UserSuspension,
    onViewPolicy: () -> Unit,
    onAppeal: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize().background(Color.White)) {
        Column(
            modifier = Modifier.align(Alignment.Center).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = null,
                tint = DangerRed,
                modifier = Modifier.size(64.dp)
            )
            Text(
                "Messaging Restricted",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF212121),
                textAlign = TextAlign.Center
            )
            Text(
                suspension.remainingDisplay(),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = DangerRed
            )
            Text(
                "You can still browse the marketplace and read messages.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFF757575),
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = SurfaceGray
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    InfoRow("Reason",          suspension.reason)
                    Spacer(Modifier.height(6.dp))
                    InfoRow("Offense",         RiskScorer.suspensionLabel(suspension.offenseNumber))
                    Spacer(Modifier.height(6.dp))
                    InfoRow("Duration",        "${suspension.durationHours}h restriction")
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onAppeal,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) { Text("Appeal This Restriction") }
            TextButton(onClick = onViewPolicy) {
                Text("View Sellora Policies", color = SelloraPrimary)
            }
        }
    }
}

// ============================================================================
// 6. APPEAL SCREEN
// ============================================================================

@Composable
fun AppealScreen(
    logId: String?,
    actionId: String?,
    onSubmit: (reason: String, additionalInfo: String) -> Unit,
    onBack: () -> Unit,
    isLoading: Boolean = false,
    modifier: Modifier = Modifier
) {
    var selectedReason by remember { mutableStateOf("") }
    var additionalInfo by remember { mutableStateOf("") }

    val reasons = listOf(
        "I believe this was a mistake",
        "My message was misidentified",
        "I was sharing legitimate information",
        "I am disputing this policy violation",
        "Other"
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Appeal Decision") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, "Back")
                    }
                }
            )
        },
        modifier = modifier
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                "Tell us why you think this decision was wrong.",
                style = MaterialTheme.typography.bodyLarge,
                color = Color(0xFF424242)
            )

            reasons.forEach { reason ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { selectedReason = reason }
                        .border(
                            BorderStroke(
                                if (selectedReason == reason) 2.dp else 1.dp,
                                if (selectedReason == reason) SelloraPrimary else Color(0xFFE0E0E0)
                            ),
                            RoundedCornerShape(12.dp)
                        )
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    RadioButton(
                        selected = selectedReason == reason,
                        onClick  = { selectedReason = reason },
                        colors   = RadioButtonDefaults.colors(selectedColor = SelloraPrimary)
                    )
                    Text(reason, style = MaterialTheme.typography.bodyMedium)
                }
            }

            OutlinedTextField(
                value = additionalInfo,
                onValueChange = { additionalInfo = it },
                label = { Text("Additional details (optional)") },
                modifier = Modifier.fillMaxWidth().height(120.dp),
                shape = RoundedCornerShape(12.dp),
                maxLines = 5
            )

            Spacer(Modifier.height(8.dp))

            Button(
                onClick = { if (selectedReason.isNotBlank()) onSubmit(selectedReason, additionalInfo) },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SelloraPrimary),
                enabled = selectedReason.isNotBlank() && !isLoading
            ) {
                if (isLoading) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(20.dp))
                } else {
                    Text("Submit Appeal", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            }
        }
    }
}

// ============================================================================
// 7. TRUST SCORE CARD
// ============================================================================

@Composable
fun TrustScoreCard(
    riskScore: UserRiskScore,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = SurfaceGray,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Trust Score", style = MaterialTheme.typography.labelLarge, color = Color(0xFF9E9E9E))
                    Text(
                        "${riskScore.trustScore}",
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.Bold,
                        color = Color(RiskScorer.trustColor(riskScore.trustScore))
                    )
                    Text(
                        riskScore.trustLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(RiskScorer.trustColor(riskScore.trustScore)),
                        fontWeight = FontWeight.Medium
                    )
                }
                LinearProgressIndicator(
                    progress = { riskScore.trustScore / 100f },
                    modifier = Modifier.width(80.dp).height(8.dp).clip(CircleShape),
                    color = Color(RiskScorer.trustColor(riskScore.trustScore)),
                    trackColor = Color(0xFFE0E0E0)
                )
            }

            Spacer(Modifier.height(16.dp))
            Divider()
            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                ScoreChip("Spam",    riskScore.spamScore)
                ScoreChip("Fraud",   riskScore.fraudScore)
                ScoreChip("Abuse",   riskScore.abuseScore)
            }
        }
    }
}

@Composable
private fun ScoreChip(label: String, score: Int) {
    val color = when {
        score >= 61 -> DangerRed
        score >= 31 -> WarningOrange
        else        -> SafeGreen
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$score", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = color)
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color(0xFF9E9E9E))
    }
}

// ============================================================================
// 8. VIOLATION HISTORY LIST
// ============================================================================

@Composable
fun ViolationHistoryList(
    violations: List<ViolationHistoryItem>,
    modifier: Modifier = Modifier
) {
    LazyColumn(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(violations) { item ->
            ViolationHistoryRow(item)
        }
    }
}

@Composable
private fun ViolationHistoryRow(item: ViolationHistoryItem) {
    val cat = ViolationCategory.from(item.violationCategory)
    val borderColor = if (item.isSevere) DangerRed else WarningOrange

    Surface(
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, borderColor.copy(alpha = 0.3f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(shape = CircleShape, color = borderColor.copy(alpha = 0.1f), modifier = Modifier.size(36.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Warning, null, tint = borderColor, modifier = Modifier.size(18.dp))
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(cat.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "${item.contentType.replaceFirstChar { it.uppercase() }} • ${item.actionTaken ?: "flagged"}",
                    style = MaterialTheme.typography.bodySmall, color = Color(0xFF9E9E9E)
                )
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (item.isSevere) DangerRed.copy(alpha = 0.1f) else SurfaceGray
            ) {
                Text(
                    "Severity ${item.severity}",
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (item.isSevere) DangerRed else Color(0xFF757575)
                )
            }
        }
    }
}

// ============================================================================
// 9. TERMS & SAFETY CENTER SCREEN
// ============================================================================

@Composable
fun TermsSafetyCenterScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Safety & Policies") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "Back") } }
            )
        },
        modifier = modifier
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { PolicySection("📵 Messaging Policy", listOf(
                "All communication must remain within the Sellora app.",
                "Sharing phone numbers, email addresses, or social media handles is not permitted.",
                "Links to external websites are not allowed in messages.",
                "Violating this policy will result in message removal and account restrictions."
            )) }
            item { PolicySection("🚫 Prohibited Payments", listOf(
                "Payments must only be made through Sellora's secure checkout.",
                "Requesting payment via bank transfer, crypto, gift cards, or wire transfer is prohibited.",
                "Advance deposits outside the app are not permitted.",
                "Western Union and similar money transfer services are banned."
            )) }
            item { PolicySection("🛡 Anti-Scam Policy", listOf(
                "Investment schemes and guaranteed profit promises are prohibited.",
                "Fake listing scams will result in immediate account suspension.",
                "Phishing links and account verification scams are strictly forbidden.",
                "Counterfeit goods listings will be permanently removed."
            )) }
            item { PolicySection("💬 Community Standards", listOf(
                "Harassment, bullying, threats, and hate speech are zero tolerance.",
                "Discrimination of any kind is not permitted.",
                "Abusive or intimidating language will result in suspension.",
                "Sellers and buyers are expected to communicate respectfully."
            )) }
            item { PolicySection("🔁 Appeals Process", listOf(
                "Every removed message or suspended account can be appealed.",
                "Appeals are reviewed within 48 hours by the Trust & Safety team.",
                "Decisions are based on the specific violation and account history.",
                "Approved appeals result in immediate restoration of access."
            )) }
            item { PolicySection("⏱ Suspension Ladder", listOf(
                "1st offense: 8 hour messaging restriction",
                "2nd offense: 24 hour messaging restriction",
                "3rd offense: 72 hour messaging restriction",
                "4th offense: 7 day messaging restriction",
                "5th+ offense: Permanent account review"
            )) }
        }
    }
}

@Composable
private fun PolicySection(title: String, items: List<String>) {
    Surface(shape = RoundedCornerShape(16.dp), color = SurfaceGray, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            items.forEach { item ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("•", color = SelloraPrimary, fontWeight = FontWeight.Bold)
                    Text(item, style = MaterialTheme.typography.bodySmall, color = Color(0xFF616161))
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

// ============================================================================
// 10. REPORT USER DIALOG
// ============================================================================

@Composable
fun ReportUserDialog(
    reportedUserId: String,
    onSubmit: (reason: String, description: String) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedReason by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }

    val reasons = listOf("spam", "scam", "harassment", "hate_speech", "fake_listing", "off_platform", "counterfeit", "other")
    val reasonLabels = mapOf(
        "spam" to "Spam", "scam" to "Scam or fraud", "harassment" to "Harassment",
        "hate_speech" to "Hate speech", "fake_listing" to "Fake listing",
        "off_platform" to "Trying to move off-platform", "counterfeit" to "Counterfeit item",
        "other" to "Other"
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Report User", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Why are you reporting this user?", style = MaterialTheme.typography.bodyMedium)
                reasons.forEach { reason ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .clickable { selectedReason = reason }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedReason == reason, onClick = { selectedReason = reason },
                            colors = RadioButtonDefaults.colors(selectedColor = SelloraPrimary)
                        )
                        Text(reasonLabels[reason] ?: reason, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                OutlinedTextField(
                    value = description, onValueChange = { description = it },
                    label = { Text("Additional details") },
                    modifier = Modifier.fillMaxWidth().height(80.dp),
                    shape = RoundedCornerShape(8.dp), maxLines = 3
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (selectedReason.isNotBlank()) onSubmit(selectedReason, description) },
                enabled = selectedReason.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
            ) { Text("Submit Report") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

// ── Shared helper ─────────────────────────────────────────────────────────────
@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = Color(0xFF9E9E9E))
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = Color(0xFF424242))
    }
}
