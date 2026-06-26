package com.example.privacy.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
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
import com.example.privacy.*

// ============================================================================
// DATA PRIVACY SCREEN — Export & Account Deletion (GDPR-compliant)
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataPrivacyScreen(
    userId: String,
    viewModel: PrivacyViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsState()

    LaunchedEffect(userId) { viewModel.load(userId) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Data & Privacy", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Back") } }
            )
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // ── Header ────────────────────────────────────────────────────────
            PrivacyHeader()

            // ── Your Data section ─────────────────────────────────────────────
            SectionTitle("Your Data", Icons.Default.Storage)

            DataRightsRow("View your profile",      "See all personal information we hold",   Icons.Default.Person,       Color(0xFF2196F3))
            DataRightsRow("Your listings",          "History of all your posted listings",    Icons.Default.Inventory,    Color(0xFF4CAF50))
            DataRightsRow("Your transactions",      "Purchase and sale history",              Icons.Default.Receipt,      Color(0xFFFF9800))
            DataRightsRow("Your reviews",           "Reviews you gave and received",          Icons.Default.Star,         Color(0xFFFFB300))
            DataRightsRow("Your messages",          "Conversation history",                   Icons.Default.Message,      Color(0xFF9C27B0))

            HorizontalDivider()

            // ── Export section ────────────────────────────────────────────────
            SectionTitle("Download Your Data", Icons.Default.Download)
            DataExportCard(
                request = state.exportRequest,
                isLoading = state.isExportLoading,
                success = state.exportSuccess,
                onRequest = { viewModel.requestDataExport() },
                onClearSuccess = { viewModel.clearExportSuccess() }
            )

            HorizontalDivider()

            // ── Deletion section ──────────────────────────────────────────────
            SectionTitle("Delete Account", Icons.Default.DeleteForever)
            AccountDeletionCard(
                request = state.deletionRequest,
                isLoading = state.isDeletionLoading,
                step = state.deletionStep,
                onStart = { viewModel.startDeletionFlow() },
                onCancel = { viewModel.cancelDeletion() }
            )
        }
    }

    // Deletion flow dialogs
    when (state.deletionStep) {
        DeletionStep.CONFIRM_REASON -> DeletionReasonDialog(
            onConfirm = { reason, feedback -> viewModel.confirmDeletion(reason, feedback) },
            onDismiss = { viewModel.dismissStep() }
        )
        DeletionStep.CONFIRM_FINAL  -> DeletionFinalDialog(
            onConfirm = { reason, feedback -> viewModel.submitDeletion(reason, feedback) },
            onDismiss = { viewModel.dismissStep() }
        )
        DeletionStep.SUBMITTED      -> DeletionSubmittedDialog(onDismiss = { viewModel.dismissStep() })
        DeletionStep.CANCELLED      -> DeletionCancelledSnack(onDismiss = { viewModel.dismissStep() })
        else                        -> {}
    }
}

// ── Privacy Header ────────────────────────────────────────────────────────────
@Composable
private fun PrivacyHeader() {
    Card(
        Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Default.PrivacyTip, null,
                tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Your privacy matters", fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text("You have the right to access, export, or permanently delete your Sellora data at any time in compliance with GDPR and applicable privacy laws.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
            }
        }
    }
}

// ── Section Title ─────────────────────────────────────────────────────────────
@Composable
private fun SectionTitle(title: String, icon: ImageVector) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(8.dp))
        Text(title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
    }
}

// ── Data Rights Row ───────────────────────────────────────────────────────────
@Composable
private fun DataRightsRow(title: String, subtitle: String, icon: ImageVector, color: Color) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
        }
        Icon(Icons.Default.ChevronRight, null,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
            modifier = Modifier.size(18.dp))
    }
}

// ── Data Export Card ──────────────────────────────────────────────────────────
@Composable
private fun DataExportCard(
    request: DataExportRequest?,
    isLoading: Boolean,
    success: Boolean,
    onRequest: () -> Unit,
    onClearSuccess: () -> Unit
) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text("Request a copy of your data", fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(4.dp))
            Text("We'll prepare a ZIP file containing all your Sellora data. You'll be notified when it's ready to download (usually within a few hours).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))

            Spacer(Modifier.height(12.dp))

            when {
                request?.isReady == true -> {
                    // Ready to download
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CheckCircle, null, tint = Color(0xFF4CAF50),
                            modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Your export is ready  •  ${request.displaySize}",
                            style = MaterialTheme.typography.bodySmall, color = Color(0xFF4CAF50))
                    }
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { /* open downloadUrl */ }, Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Download, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Download ZIP")
                    }
                    Text("Expires: ${request.expiresAt?.take(10) ?: "—"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                        modifier = Modifier.align(Alignment.CenterHorizontally))
                }
                request?.isPending == true -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Preparing your export…", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary)
                    }
                }
                else -> {
                    Button(
                        onClick = onRequest, modifier = Modifier.fillMaxWidth(),
                        enabled = !isLoading
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp),
                                color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text("Request Data Export")
                    }
                }
            }
        }
    }
}

// ── Account Deletion Card ─────────────────────────────────────────────────────
@Composable
private fun AccountDeletionCard(
    request: AccountDeletionRequest?,
    isLoading: Boolean,
    step: DeletionStep,
    onStart: () -> Unit,
    onCancel: () -> Unit
) {
    Card(
        Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFF44336).copy(alpha = 0.05f))
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, null, tint = Color(0xFFF44336),
                    modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Permanent Account Deletion", fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodyLarge, color = Color(0xFFF44336))
            }
            Spacer(Modifier.height(6.dp))
            Text("This will permanently delete your account and all associated data after a 30-day grace period. This action cannot be undone.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))

            Spacer(Modifier.height(12.dp))

            when {
                request?.isConfirmed == true -> {
                    Surface(shape = RoundedCornerShape(8.dp), color = Color(0xFFF44336).copy(alpha = 0.1f)) {
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            Text("Deletion scheduled for ${request.gracePeriodDisplay}",
                                color = Color(0xFFF44336), fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.bodySmall)
                            Text("You can cancel until then.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(onClick = onCancel, Modifier.fillMaxWidth()) {
                        Text("Cancel Deletion", color = Color(0xFF4CAF50))
                    }
                }
                request?.isPending == true -> {
                    Text("Deletion request pending confirmation…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                }
                else -> {
                    OutlinedButton(
                        onClick = onStart, modifier = Modifier.fillMaxWidth(),
                        enabled = !isLoading,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFF44336)),
                        border = BorderStroke(1.dp, Color(0xFFF44336))
                    ) {
                        Icon(Icons.Default.DeleteForever, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Request Account Deletion")
                    }
                }
            }
        }
    }
}

// ── Deletion Dialogs ──────────────────────────────────────────────────────────
@Composable
private fun DeletionReasonDialog(
    onConfirm: (String?, String?) -> Unit,
    onDismiss: () -> Unit
) {
    var reason   by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf("") }
    val reasons  = listOf("Privacy concerns", "No longer use Sellora", "Found a better platform",
                          "Account issues", "Too many notifications", "Other")
    var selected by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Why are you leaving?", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Your feedback helps us improve (optional).",
                    style = MaterialTheme.typography.bodySmall)
                reasons.forEach { r ->
                    Row(verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { selected = r }) {
                        RadioButton(selected = selected == r, onClick = { selected = r })
                        Text(r, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                OutlinedTextField(
                    value = feedback, onValueChange = { feedback = it },
                    label = { Text("Additional feedback (optional)") },
                    modifier = Modifier.fillMaxWidth(), maxLines = 3
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(selected.ifBlank { null }, feedback.ifBlank { null }) }) {
                Text("Continue")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun DeletionFinalDialog(
    onConfirm: (String?, String?) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.DeleteForever, null, tint = Color(0xFFF44336),
            modifier = Modifier.size(36.dp)) },
        title = { Text("This cannot be undone", fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center) },
        text = {
            Text("Your account and all data will be permanently deleted after a 30-day grace period. Active listings will be removed immediately.",
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium)
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(null, null) },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF44336))
            ) { Text("Yes, delete my account") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun DeletionSubmittedDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.CheckCircle, null, tint = Color(0xFF4CAF50),
            modifier = Modifier.size(36.dp)) },
        title = { Text("Deletion Scheduled", fontWeight = FontWeight.Bold) },
        text = {
            Text("Your account is scheduled for deletion in 30 days. You can cancel any time before then. We've sent a confirmation to your email.",
                style = MaterialTheme.typography.bodyMedium)
        },
        confirmButton = { Button(onClick = onDismiss) { Text("OK") } }
    )
}

@Composable
private fun DeletionCancelledSnack(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Deletion Cancelled") },
        text = { Text("Your account deletion has been cancelled. Welcome back!") },
        confirmButton = { Button(onClick = onDismiss) { Text("OK") } }
    )
}
