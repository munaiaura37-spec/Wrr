package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.example.data.model.*
import com.example.viewmodel.SellerShopManagementViewModel

// ============================================================================
// SELLER SHOP MANAGEMENT HUB
// Navigation entry point for all shop management sections
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SellerShopManagementScreen(
    viewModel: SellerShopManagementViewModel,
    sellerId: String,
    shopId: String,
    token: String,
    onNavigateBack: () -> Unit,
    onNavigateTo: (String) -> Unit   // route names
) {
    val state by viewModel.state.collectAsState()
    val toast by viewModel.toast.collectAsState()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(sellerId) { viewModel.loadAll(token, sellerId, shopId) }
    LaunchedEffect(toast) { toast?.let { snackbar.showSnackbar(it); viewModel.clearToast() } }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("Shop Management") },
                navigationIcon = { IconButton(onClick = onNavigateBack) { Icon(Icons.Default.ArrowBack, null) } }
            )
        }
    ) { padding ->
        LazyColumn(modifier = Modifier.padding(padding)) {

            // Vacation Mode quick toggle card
            item {
                VacationModeBanner(
                    vacationMode = state.vacationMode,
                    onEnable = { onNavigateTo("vacation") },
                    onDisable = { viewModel.disableVacationMode(token, shopId) }
                )
            }

            item { SectionHeader("Store Configuration") }
            item { ManagementNavCard(Icons.Default.Gavel, "Store Policies", "Return policy, payment, disputes") { onNavigateTo("policies") } }
            item { ManagementNavCard(Icons.Default.LocalShipping, "Delivery Information", "Pickup, delivery, shipping") { onNavigateTo("delivery") } }
            item { ManagementNavCard(Icons.Default.Schedule, "Business Hours", "Set your open/closed hours") { onNavigateTo("hours") } }
            item { ManagementNavCard(Icons.Default.QrCode2, "Shop QR Code", "Shareable QR for your store") { onNavigateTo("qr") } }
            item { ManagementNavCard(Icons.Default.BeachAccess, "Vacation Mode", "Temporarily hide all listings") { onNavigateTo("vacation") } }

            item { SectionHeader("AI & Automation") }
            item { ManagementNavCard(Icons.Default.SmartToy, "Auto Reply Messages", "${if (state.autoReplyConfig?.isEnabled == true) "ON" else "OFF"} — ${state.aiKeys.count { it.isVerified }} key(s) verified") { onNavigateTo("autoreply") } }
            item { ManagementNavCard(Icons.Default.Key, "AI API Keys", "${state.aiKeys.size} saved — Gemini, OpenAI, Groq, DeepSeek") { onNavigateTo("aikeys") } }

            item { SectionHeader("Performance & Trust") }
            item {
                val score = state.trustMetrics?.trustScore ?: 0
                ManagementNavCard(Icons.Default.Shield, "Trust Score", "$score/100 — ${state.trustMetrics?.trustLevel ?: "Calculating…"}") { onNavigateTo("trust") }
            }
            item { ManagementNavCard(Icons.Default.EmojiEvents, "Seller Achievements", "${state.achievements.count { it.isUnlocked }} unlocked") { onNavigateTo("achievements") } }
            item { ManagementNavCard(Icons.Default.History, "Recently Sold", "${state.recentlySold.size} items") { onNavigateTo("recentsold") } }

            item { Spacer(Modifier.height(80.dp)) }
        }
    }
}

// ============================================================================
// VACATION MODE SCREEN
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VacationModeScreen(
    viewModel: SellerShopManagementViewModel,
    shopId: String,
    token: String,
    onNavigateBack: () -> Unit
) {
    val state by viewModel.state.collectAsState()
    val vm = state.vacationMode
    val toast by viewModel.toast.collectAsState()
    val snackbar = remember { SnackbarHostState() }

    var message by remember { mutableStateOf(vm?.message ?: "I'm currently on vacation. Back soon!") }
    var startDate by remember { mutableStateOf(vm?.startDate ?: "") }
    var endDate by remember { mutableStateOf(vm?.endDate ?: "") }
    var hideListings by remember { mutableStateOf(vm?.hideListings ?: true) }
    var autoReplyEnabled by remember { mutableStateOf(vm?.autoReplyEnabled ?: true) }

    LaunchedEffect(vm) {
        vm?.let {
            message = it.message ?: message
            startDate = it.startDate ?: ""
            endDate = it.endDate ?: ""
            hideListings = it.hideListings
            autoReplyEnabled = it.autoReplyEnabled
        }
    }
    LaunchedEffect(toast) { toast?.let { snackbar.showSnackbar(it); viewModel.clearToast() } }

    val isActive = vm?.isActive == true

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = { TopAppBar(title = { Text("Vacation Mode") }, navigationIcon = { IconButton(onClick = onNavigateBack) { Icon(Icons.Default.ArrowBack, null) } }) }
    ) { padding ->
        LazyColumn(modifier = Modifier.padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {

            item {
                Card(colors = CardDefaults.cardColors(
                    containerColor = if (isActive) Color(0xFFFFF3E0) else MaterialTheme.colorScheme.surfaceVariant
                )) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text(if (isActive) "Vacation Mode is ON" else "Vacation Mode is OFF", fontWeight = FontWeight.Bold)
                            Text(if (isActive) "All listings are hidden from buyers" else "Your shop is visible and active",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            vm?.activatedAt?.let { Text("Active since: $it", style = MaterialTheme.typography.labelSmall) }
                        }
                        Icon(if (isActive) Icons.Default.BeachAccess else Icons.Default.Store,
                            null, Modifier.size(32.dp),
                            tint = if (isActive) Color(0xFFFF9800) else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            item {
                OutlinedTextField(value = message, onValueChange = { message = it },
                    label = { Text("Vacation message") },
                    supportingText = { Text("Shown to buyers who view your profile") },
                    modifier = Modifier.fillMaxWidth(), maxLines = 3)
            }
            item {
                OutlinedTextField(value = startDate, onValueChange = { startDate = it },
                    label = { Text("Start date (YYYY-MM-DD, optional)") }, modifier = Modifier.fillMaxWidth())
            }
            item {
                OutlinedTextField(value = endDate, onValueChange = { endDate = it },
                    label = { Text("Return date (YYYY-MM-DD, optional)") }, modifier = Modifier.fillMaxWidth())
            }
            item {
                ListItem(
                    headlineContent = { Text("Hide all listings") },
                    supportingContent = { Text("Listings become hidden while on vacation") },
                    trailingContent = { Switch(checked = hideListings, onCheckedChange = { hideListings = it }) }
                )
            }
            item {
                ListItem(
                    headlineContent = { Text("Auto-reply to messages") },
                    supportingContent = { Text("Send vacation message automatically to buyers") },
                    trailingContent = { Switch(checked = autoReplyEnabled, onCheckedChange = { autoReplyEnabled = it }) }
                )
            }
            item {
                if (!isActive) {
                    Button(
                        onClick = {
                            viewModel.enableVacationMode(token, shopId, message,
                                startDate.takeIf { it.isNotBlank() }, endDate.takeIf { it.isNotBlank() }, hideListings)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF9800))
                    ) {
                        Icon(Icons.Default.BeachAccess, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Enable Vacation Mode")
                    }
                } else {
                    OutlinedButton(
                        onClick = { viewModel.disableVacationMode(token, shopId) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Store, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Disable — Reopen Shop")
                    }
                }
            }
        }
    }
}

// ============================================================================
// AI KEYS SCREEN
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiKeysScreen(
    viewModel: SellerShopManagementViewModel,
    token: String,
    onNavigateBack: () -> Unit
) {
    val state by viewModel.state.collectAsState()
    val toast by viewModel.toast.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    var showAddDialog by remember { mutableStateOf(false) }

    LaunchedEffect(toast) { toast?.let { snackbar.showSnackbar(it); viewModel.clearToast() } }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("AI API Keys") },
                navigationIcon = { IconButton(onClick = onNavigateBack) { Icon(Icons.Default.ArrowBack, null) } },
                actions = { IconButton(onClick = { showAddDialog = true }) { Icon(Icons.Default.Add, "Add key") } }
            )
        }
    ) { padding ->
        LazyColumn(modifier = Modifier.padding(padding)) {
            item {
                Card(modifier = Modifier.fillMaxWidth().padding(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Encrypted & Secure", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                        Text("Your API keys are encrypted with AES-256 before storage. Keys are never returned to the client after saving.",
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }

            // Provider info cards
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(AiProvider.values()) { provider ->
                        val saved = state.aiKeys.find { it.provider == provider.key }
                        AiProviderCard(provider = provider, savedKey = saved,
                            onTest = { saved?.id?.let { viewModel.testAiKey(token, it) } },
                            onDelete = { saved?.id?.let { viewModel.deleteAiKey(token, it) } },
                            onAdd = { showAddDialog = true }
                        )
                    }
                }
            }

            if (state.aiKeys.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.Key, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(8.dp))
                            Text("No API keys saved yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            TextButton(onClick = { showAddDialog = true }) { Text("Add your first key") }
                        }
                    }
                }
            } else {
                items(state.aiKeys) { key ->
                    AiKeyListItem(
                        key = key,
                        onTest = { viewModel.testAiKey(token, key.id!!) },
                        onDelete = { viewModel.deleteAiKey(token, key.id!!) }
                    )
                }
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }

    if (showAddDialog) {
        AddAiKeyDialog(
            onDismiss = { showAddDialog = false },
            onSave = { provider, apiKeyValue, label ->
                viewModel.saveAiKey(token, provider, apiKeyValue, label)
                showAddDialog = false
            }
        )
    }
}

@Composable
fun AiProviderCard(
    provider: AiProvider,
    savedKey: SellerAiKey?,
    onTest: () -> Unit,
    onDelete: () -> Unit,
    onAdd: () -> Unit
) {
    val isSaved = savedKey != null
    val isVerified = savedKey?.isVerified == true
    val testStatus = savedKey?.testStatus ?: "untested"

    Card(modifier = Modifier.width(160.dp)) {
        Column(Modifier.padding(12.dp)) {
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(provider.displayName, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                if (isSaved) {
                    Icon(
                        when (testStatus) { "ok" -> Icons.Default.CheckCircle; "failed" -> Icons.Default.Error; else -> Icons.Default.RadioButtonUnchecked },
                        null, Modifier.size(16.dp),
                        tint = when (testStatus) { "ok" -> Color(0xFF4CAF50); "failed" -> MaterialTheme.colorScheme.error; else -> MaterialTheme.colorScheme.onSurfaceVariant }
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(provider.defaultModel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(provider.freeTierNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 2.dp))
            Spacer(Modifier.height(8.dp))
            if (isSaved) {
                Text("Saved ${savedKey?.label ?: ""}", style = MaterialTheme.typography.labelSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onTest, contentPadding = PaddingValues(0.dp)) { Text("Test", style = MaterialTheme.typography.labelSmall) }
                    TextButton(onClick = onDelete, contentPadding = PaddingValues(0.dp)) { Text("Delete", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error) }
                }
            } else {
                Button(onClick = onAdd, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 4.dp)) {
                    Text("Add Key", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
fun AiKeyListItem(key: SellerAiKey, onTest: () -> Unit, onDelete: () -> Unit) {
    val statusColor = when (key.testStatus) { "ok" -> Color(0xFF4CAF50); "failed" -> MaterialTheme.colorScheme.error; else -> MaterialTheme.colorScheme.onSurfaceVariant }
    ListItem(
        headlineContent = { Text("${key.provider.replaceFirstChar { it.uppercase() }} — ${key.label ?: ""}") },
        supportingContent = {
            Text("Status: ${key.testStatus} ${if (key.isVerified) "✓" else ""}", color = statusColor, style = MaterialTheme.typography.bodySmall)
        },
        leadingContent = { Icon(Icons.Default.Key, null, tint = statusColor) },
        trailingContent = {
            Row {
                TextButton(onClick = onTest) { Text("Test") }
                IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) }
            }
        }
    )
    HorizontalDivider()
}

@Composable
fun AddAiKeyDialog(onDismiss: () -> Unit, onSave: (provider: String, apiKey: String, label: String?) -> Unit) {
    var selectedProvider by remember { mutableStateOf(AiProvider.GEMINI) }
    var apiKey by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(20.dp)) {
                Text("Add AI API Key", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))

                Text("Provider", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(4.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(AiProvider.values()) { p ->
                        FilterChip(selected = selectedProvider == p, onClick = { selectedProvider = p }, label = { Text(p.displayName) })
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(selectedProvider.freeTierNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                Text("Default model: ${selectedProvider.defaultModel}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API Key") },
                    placeholder = { Text("Paste your key here") },
                    modifier = Modifier.fillMaxWidth(),
                    visualTransformation = if (showKey) androidx.compose.ui.text.input.VisualTransformation.None
                    else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility, null)
                        }
                    }
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Label (optional)") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { if (apiKey.isNotBlank()) onSave(selectedProvider.key, apiKey, label.takeIf { it.isNotBlank() }) },
                        enabled = apiKey.isNotBlank()) { Text("Save & Encrypt") }
                }
            }
        }
    }
}

// ============================================================================
// AUTO REPLY SCREEN
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoReplyScreen(
    viewModel: SellerShopManagementViewModel,
    shopId: String,
    token: String,
    onNavigateBack: () -> Unit,
    onNavigateToAiKeys: () -> Unit
) {
    val state by viewModel.state.collectAsState()
    val config = state.autoReplyConfig
    val toast by viewModel.toast.collectAsState()
    val snackbar = remember { SnackbarHostState() }

    var isEnabled by remember { mutableStateOf(config?.isEnabled ?: false) }
    var manualMessage by remember { mutableStateOf(config?.manualMessage ?: "Thanks for your message! I'll get back to you soon.") }
    var useAi by remember { mutableStateOf(config?.useAi ?: false) }
    var aiProvider by remember { mutableStateOf(config?.aiProvider ?: "gemini") }
    var systemPrompt by remember { mutableStateOf(config?.aiSystemPrompt ?: "You are a helpful marketplace seller assistant. Reply professionally and concisely.") }
    var selectedKeyId by remember { mutableStateOf(config?.aiKeyId ?: "") }
    var triggerFirstMsg by remember { mutableStateOf(config?.triggerOnFirstMessage ?: true) }
    var triggerOutsideHours by remember { mutableStateOf(config?.triggerOutsideHours ?: false) }
    var triggerVacation by remember { mutableStateOf(config?.triggerOnVacation ?: true) }

    LaunchedEffect(config) {
        config?.let {
            isEnabled = it.isEnabled
            manualMessage = it.manualMessage
            useAi = it.useAi
            aiProvider = it.aiProvider
            systemPrompt = it.aiSystemPrompt ?: systemPrompt
            selectedKeyId = it.aiKeyId ?: ""
            triggerFirstMsg = it.triggerOnFirstMessage
            triggerOutsideHours = it.triggerOutsideHours
            triggerVacation = it.triggerOnVacation
        }
    }
    LaunchedEffect(toast) { toast?.let { snackbar.showSnackbar(it); viewModel.clearToast() } }

    val verifiedKeys = state.aiKeys.filter { it.isVerified }

    fun saveConfig() {
        viewModel.updateAutoReply(token, shopId, buildMap {
            put("is_enabled", isEnabled)
            put("manual_message", manualMessage)
            put("use_ai", useAi)
            put("ai_provider", aiProvider)
            put("ai_system_prompt", systemPrompt)
            if (selectedKeyId.isNotBlank()) put("ai_key_id", selectedKeyId)
            put("trigger_on_first_message", triggerFirstMsg)
            put("trigger_outside_hours", triggerOutsideHours)
            put("trigger_on_vacation", triggerVacation)
        })
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("Auto Reply") },
                navigationIcon = { IconButton(onClick = onNavigateBack) { Icon(Icons.Default.ArrowBack, null) } },
                actions = { TextButton(onClick = { saveConfig() }) { Text("Save") } }
            )
        }
    ) { padding ->
        LazyColumn(modifier = Modifier.padding(padding)) {
            item {
                ListItem(
                    headlineContent = { Text("Enable Auto Reply") },
                    supportingContent = { Text("Automatically respond to buyer messages") },
                    leadingContent = { Icon(Icons.Default.SmartToy, null, tint = MaterialTheme.colorScheme.primary) },
                    trailingContent = { Switch(checked = isEnabled, onCheckedChange = { isEnabled = it }) }
                )
                HorizontalDivider()
            }

            if (isEnabled) {
                item { SectionHeader("Trigger Conditions") }
                item {
                    ListItem(headlineContent = { Text("On first message") }, trailingContent = { Switch(checked = triggerFirstMsg, onCheckedChange = { triggerFirstMsg = it }) })
                    ListItem(headlineContent = { Text("Outside business hours") }, trailingContent = { Switch(checked = triggerOutsideHours, onCheckedChange = { triggerOutsideHours = it }) })
                    ListItem(headlineContent = { Text("During vacation mode") }, trailingContent = { Switch(checked = triggerVacation, onCheckedChange = { triggerVacation = it }) })
                }

                item { SectionHeader("Reply Message") }
                item {
                    Column(Modifier.padding(16.dp)) {
                        OutlinedTextField(value = manualMessage, onValueChange = { manualMessage = it },
                            label = { Text("Manual reply message") }, modifier = Modifier.fillMaxWidth(), maxLines = 4)
                    }
                }

                item { SectionHeader("AI Reply (Optional)") }
                item {
                    ListItem(
                        headlineContent = { Text("Use AI to generate replies") },
                        supportingContent = { Text("AI crafts context-aware responses using your store info") },
                        leadingContent = { Icon(Icons.Default.AutoAwesome, null, tint = Color(0xFF9C27B0)) },
                        trailingContent = { Switch(checked = useAi, onCheckedChange = { useAi = it }) }
                    )
                }

                if (useAi) {
                    item {
                        Column(Modifier.padding(horizontal = 16.dp)) {
                            if (verifiedKeys.isEmpty()) {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                                ) {
                                    Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Warning, null, tint = MaterialTheme.colorScheme.onErrorContainer)
                                        Column {
                                            Text("No verified AI keys", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onErrorContainer)
                                            TextButton(onClick = onNavigateToAiKeys) { Text("Add & verify an API key") }
                                        }
                                    }
                                }
                            } else {
                                Text("Select AI Provider & Key", style = MaterialTheme.typography.labelMedium)
                                Spacer(Modifier.height(4.dp))
                                verifiedKeys.forEach { key ->
                                    Row(
                                        Modifier.fillMaxWidth().clickable { aiProvider = key.provider; selectedKeyId = key.id ?: "" }.padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(selected = selectedKeyId == key.id, onClick = { aiProvider = key.provider; selectedKeyId = key.id ?: "" })
                                        Text("${key.provider.replaceFirstChar { it.uppercase() }} — ${key.label ?: ""}")
                                        Spacer(Modifier.width(4.dp))
                                        Icon(Icons.Default.CheckCircle, null, Modifier.size(14.dp), tint = Color(0xFF4CAF50))
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = systemPrompt,
                                    onValueChange = { systemPrompt = it },
                                    label = { Text("AI system prompt") },
                                    modifier = Modifier.fillMaxWidth(),
                                    maxLines = 5
                                )
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }
}

// ============================================================================
// STORE POLICIES SCREEN
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorePoliciesScreen(
    viewModel: SellerShopManagementViewModel,
    shopId: String,
    token: String,
    onNavigateBack: () -> Unit
) {
    val state by viewModel.state.collectAsState()
    val policies = state.storePolicies
    val toast by viewModel.toast.collectAsState()
    val snackbar = remember { SnackbarHostState() }

    var returnsAccepted by remember { mutableStateOf(policies?.returnsAccepted ?: true) }
    var returnDays by remember { mutableStateOf("${policies?.returnWindowDays ?: 7}") }
    var returnConditions by remember { mutableStateOf(policies?.returnConditions ?: "") }
    var whoPayReturn by remember { mutableStateOf(policies?.whoPayReturn ?: "buyer") }
    var generalPolicy by remember { mutableStateOf(policies?.generalPolicy ?: "") }
    var disputePolicy by remember { mutableStateOf(policies?.disputePolicy ?: "") }

    LaunchedEffect(policies) {
        policies?.let {
            returnsAccepted = it.returnsAccepted
            returnDays = "${it.returnWindowDays ?: 7}"
            returnConditions = it.returnConditions ?: ""
            whoPayReturn = it.whoPayReturn
            generalPolicy = it.generalPolicy ?: ""
            disputePolicy = it.disputePolicy ?: ""
        }
    }
    LaunchedEffect(toast) { toast?.let { snackbar.showSnackbar(it); viewModel.clearToast() } }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("Store Policies") },
                navigationIcon = { IconButton(onClick = onNavigateBack) { Icon(Icons.Default.ArrowBack, null) } },
                actions = {
                    TextButton(onClick = {
                        viewModel.updateStorePolicies(token, shopId, buildMap {
                            put("returns_accepted", returnsAccepted)
                            put("return_window_days", returnDays.toIntOrNull() ?: 7)
                            put("return_conditions", returnConditions.takeIf { it.isNotBlank() })
                            put("who_pays_return", whoPayReturn)
                            put("general_policy", generalPolicy.takeIf { it.isNotBlank() })
                            put("dispute_policy", disputePolicy.takeIf { it.isNotBlank() })
                        })
                    }) { Text("Save") }
                }
            )
        }
    ) { padding ->
        LazyColumn(modifier = Modifier.padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { SectionTitle("Return Policy") }
            item {
                ListItem(
                    headlineContent = { Text("Accept Returns") },
                    trailingContent = { Switch(checked = returnsAccepted, onCheckedChange = { returnsAccepted = it }) }
                )
            }
            if (returnsAccepted) {
                item {
                    OutlinedTextField(value = returnDays, onValueChange = { returnDays = it },
                        label = { Text("Return window (days)") }, modifier = Modifier.fillMaxWidth())
                }
                item {
                    Text("Who pays return shipping?", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("buyer" to "Buyer", "seller" to "Seller", "negotiable" to "Negotiable").forEach { (k, v) ->
                            FilterChip(selected = whoPayReturn == k, onClick = { whoPayReturn = k }, label = { Text(v) })
                        }
                    }
                }
                item {
                    OutlinedTextField(value = returnConditions, onValueChange = { returnConditions = it },
                        label = { Text("Return conditions") }, modifier = Modifier.fillMaxWidth(), maxLines = 3)
                }
            }
            item { SectionTitle("General Policy") }
            item {
                OutlinedTextField(value = generalPolicy, onValueChange = { generalPolicy = it },
                    label = { Text("Store policy") }, placeholder = { Text("Describe your shop rules, expectations, etc.") },
                    modifier = Modifier.fillMaxWidth(), maxLines = 6)
            }
            item { SectionTitle("Dispute Policy") }
            item {
                OutlinedTextField(value = disputePolicy, onValueChange = { disputePolicy = it },
                    label = { Text("Dispute resolution policy") },
                    modifier = Modifier.fillMaxWidth(), maxLines = 4)
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }
}

// ============================================================================
// DELIVERY INFO SCREEN
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeliveryInfoScreen(
    viewModel: SellerShopManagementViewModel,
    shopId: String,
    token: String,
    onNavigateBack: () -> Unit
) {
    val state by viewModel.state.collectAsState()
    val delivery = state.deliveryInfo
    val toast by viewModel.toast.collectAsState()
    val snackbar = remember { SnackbarHostState() }

    var offersDelivery by remember { mutableStateOf(delivery?.offersDelivery ?: false) }
    var offersPickup by remember { mutableStateOf(delivery?.offersPickup ?: true) }
    var offersShipping by remember { mutableStateOf(delivery?.offersShipping ?: false) }
    var radiusKm by remember { mutableStateOf("${delivery?.deliveryRadiusKm ?: ""}") }
    var feeFlat by remember { mutableStateOf("${delivery?.deliveryFeeFlat ?: ""}") }
    var freeAbove by remember { mutableStateOf("${delivery?.freeDeliveryAbove ?: ""}") }
    var daysMin by remember { mutableStateOf("${delivery?.estimatedDaysMin ?: 1}") }
    var daysMax by remember { mutableStateOf("${delivery?.estimatedDaysMax ?: 3}") }
    var deliveryNotes by remember { mutableStateOf(delivery?.deliveryNotes ?: "") }
    var pickupAddress by remember { mutableStateOf(delivery?.pickupAddress ?: "") }
    var pickupInstructions by remember { mutableStateOf(delivery?.pickupInstructions ?: "") }
    var shipsInternationally by remember { mutableStateOf(delivery?.shipsInternationally ?: false) }

    LaunchedEffect(toast) { toast?.let { snackbar.showSnackbar(it); viewModel.clearToast() } }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("Delivery Information") },
                navigationIcon = { IconButton(onClick = onNavigateBack) { Icon(Icons.Default.ArrowBack, null) } },
                actions = {
                    TextButton(onClick = {
                        viewModel.updateDeliveryInfo(token, shopId, buildMap {
                            put("offers_delivery", offersDelivery)
                            put("offers_pickup", offersPickup)
                            put("offers_shipping", offersShipping)
                            radiusKm.toIntOrNull()?.let { put("delivery_radius_km", it) }
                            feeFlat.toDoubleOrNull()?.let { put("delivery_fee_flat", it) }
                            freeAbove.toDoubleOrNull()?.let { put("free_delivery_above", it) }
                            put("estimated_days_min", daysMin.toIntOrNull() ?: 1)
                            put("estimated_days_max", daysMax.toIntOrNull() ?: 3)
                            if (deliveryNotes.isNotBlank()) put("delivery_notes", deliveryNotes)
                            if (pickupAddress.isNotBlank()) put("pickup_address", pickupAddress)
                            if (pickupInstructions.isNotBlank()) put("pickup_instructions", pickupInstructions)
                            put("ships_internationally", shipsInternationally)
                        })
                    }) { Text("Save") }
                }
            )
        }
    ) { padding ->
        LazyColumn(modifier = Modifier.padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { SectionTitle("Fulfillment Options") }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = offersPickup, onClick = { offersPickup = !offersPickup }, label = { Text("Pickup") }, leadingIcon = { Icon(Icons.Default.Store, null, Modifier.size(14.dp)) })
                    FilterChip(selected = offersDelivery, onClick = { offersDelivery = !offersDelivery }, label = { Text("Delivery") }, leadingIcon = { Icon(Icons.Default.TwoWheeler, null, Modifier.size(14.dp)) })
                    FilterChip(selected = offersShipping, onClick = { offersShipping = !offersShipping }, label = { Text("Shipping") }, leadingIcon = { Icon(Icons.Default.LocalShipping, null, Modifier.size(14.dp)) })
                }
            }

            if (offersDelivery) {
                item { SectionTitle("Local Delivery") }
                item { OutlinedTextField(value = radiusKm, onValueChange = { radiusKm = it }, label = { Text("Delivery radius (km)") }, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(value = feeFlat, onValueChange = { feeFlat = it }, label = { Text("Delivery fee (flat)") }, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(value = freeAbove, onValueChange = { freeAbove = it }, label = { Text("Free delivery above amount") }, modifier = Modifier.fillMaxWidth()) }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = daysMin, onValueChange = { daysMin = it }, label = { Text("Min days") }, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = daysMax, onValueChange = { daysMax = it }, label = { Text("Max days") }, modifier = Modifier.weight(1f))
                    }
                }
                item { OutlinedTextField(value = deliveryNotes, onValueChange = { deliveryNotes = it }, label = { Text("Delivery notes") }, modifier = Modifier.fillMaxWidth(), maxLines = 3) }
            }

            if (offersPickup) {
                item { SectionTitle("Pickup") }
                item { OutlinedTextField(value = pickupAddress, onValueChange = { pickupAddress = it }, label = { Text("Pickup address") }, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(value = pickupInstructions, onValueChange = { pickupInstructions = it }, label = { Text("Pickup instructions") }, modifier = Modifier.fillMaxWidth(), maxLines = 3) }
            }

            if (offersShipping) {
                item { SectionTitle("Shipping") }
                item { ListItem(headlineContent = { Text("Ships internationally") }, trailingContent = { Switch(checked = shipsInternationally, onCheckedChange = { shipsInternationally = it }) }) }
            }

            item { Spacer(Modifier.height(80.dp)) }
        }
    }
}

// ============================================================================
// BUSINESS HOURS SCREEN
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BusinessHoursScreen(
    viewModel: SellerShopManagementViewModel,
    token: String,
    onNavigateBack: () -> Unit
) {
    val state by viewModel.state.collectAsState()
    val toast by viewModel.toast.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(toast) { toast?.let { snackbar.showSnackbar(it); viewModel.clearToast() } }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = { TopAppBar(title = { Text("Business Hours") }, navigationIcon = { IconButton(onClick = onNavigateBack) { Icon(Icons.Default.ArrowBack, null) } }) }
    ) { padding ->
        LazyColumn(modifier = Modifier.padding(padding)) {
            if (state.businessHours.isEmpty()) {
                item { Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
            } else {
                items(state.businessHours) { hour ->
                    BusinessHourRow(hour = hour, onUpdate = { id, fields -> viewModel.updateBusinessHour(token, id, fields) })
                    HorizontalDivider()
                }
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }
}

@Composable
fun BusinessHourRow(hour: BusinessHour, onUpdate: (id: String, fields: Map<String, Any?>) -> Unit) {
    var isOpen by remember(hour) { mutableStateOf(hour.isOpen) }
    var opens by remember(hour) { mutableStateOf(hour.opensAt ?: "09:00") }
    var closes by remember(hour) { mutableStateOf(hour.closesAt ?: "18:00") }
    var expanded by remember { mutableStateOf(false) }

    Column {
        ListItem(
            headlineContent = { Text(hour.dayName, fontWeight = FontWeight.SemiBold) },
            supportingContent = {
                if (isOpen) Text("$opens – $closes") else Text("Closed", color = MaterialTheme.colorScheme.onSurfaceVariant)
            },
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = isOpen, onCheckedChange = { v ->
                        isOpen = v
                        hour.id?.let { onUpdate(it, mapOf("is_open" to v)) }
                    })
                    IconButton(onClick = { expanded = !expanded }) {
                        Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                    }
                }
            }
        )
        if (expanded && isOpen) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = opens, onValueChange = { opens = it },
                    label = { Text("Opens") }, modifier = Modifier.weight(1f),
                    trailingIcon = { IconButton(onClick = { hour.id?.let { onUpdate(it, mapOf("opens_at" to opens)) } }) { Icon(Icons.Default.Check, null) } })
                OutlinedTextField(value = closes, onValueChange = { closes = it },
                    label = { Text("Closes") }, modifier = Modifier.weight(1f),
                    trailingIcon = { IconButton(onClick = { hour.id?.let { onUpdate(it, mapOf("closes_at" to closes)) } }) { Icon(Icons.Default.Check, null) } })
            }
        }
    }
}

// ============================================================================
// TRUST SCORE SCREEN
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrustScoreScreen(
    viewModel: SellerShopManagementViewModel,
    sellerId: String,
    token: String,
    onNavigateBack: () -> Unit
) {
    val state by viewModel.state.collectAsState()
    val metrics = state.trustMetrics
    val toast by viewModel.toast.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(toast) { toast?.let { snackbar.showSnackbar(it); viewModel.clearToast() } }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("Trust Score") },
                navigationIcon = { IconButton(onClick = onNavigateBack) { Icon(Icons.Default.ArrowBack, null) } },
                actions = {
                    IconButton(onClick = { viewModel.calculateTrustScore(sellerId) }) {
                        Icon(Icons.Default.Refresh, "Recalculate")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(modifier = Modifier.padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {

            item {
                // Big trust score circle
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(24.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        val score = metrics?.trustScore ?: 0
                        val color = Color(metrics?.trustLevelColor ?: 0xFF9E9E9E)
                        Box(contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(progress = { score / 100f }, modifier = Modifier.size(120.dp), strokeWidth = 10.dp, color = color, trackColor = MaterialTheme.colorScheme.surfaceVariant)
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("$score", fontSize = 36.sp, fontWeight = FontWeight.Bold, color = color)
                                Text("/ 100", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(metrics?.trustLevel ?: "Calculating…", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = color)
                        Text(metrics?.joinedBadgeLabel ?: "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            item { SectionTitle("Score Breakdown") }
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        TrustScoreBar("Identity Verification", metrics?.identityVerificationScore ?: 0, 25, Color(0xFF1877F2))
                        TrustScoreBar("Reviews & Ratings", metrics?.reviewScore ?: 0, 30, Color(0xFFFBBC04))
                        TrustScoreBar("Activity & Response", metrics?.activityScore ?: 0, 20, Color(0xFF4CAF50))
                        TrustScoreBar("Sales & Tenure", metrics?.completionScore ?: 0, 25, Color(0xFFFF9800))
                    }
                }
            }

            item { SectionTitle("Key Metrics") }
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        PerformanceRow("Customer Satisfaction", "${metrics?.customerSatisfactionPct?.let { "%.1f".format(it) } ?: "—"}%")
                        PerformanceRow("Repeat Buyers", "${metrics?.repeatBuyerCount ?: 0}")
                        PerformanceRow("Total Unique Buyers", "${metrics?.totalUniqueBuyers ?: 0}")
                        PerformanceRow("Days on Platform", "${metrics?.daysOnPlatform ?: 0} days")
                        PerformanceRow("Joined Badge", metrics?.joinedBadgeLabel ?: "—")
                    }
                }
            }

            item { SectionTitle("Identity Verification") }
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        VerificationRow("Email", metrics?.emailVerified == true, "+5 pts")
                        VerificationRow("Phone Number", metrics?.phoneVerified == true, "+5 pts")
                        VerificationRow("ID Document", metrics?.idDocumentVerified == true, "+10 pts")
                        VerificationRow("Address", metrics?.addressVerified == true, "+5 pts")
                    }
                }
            }

            item {
                Text("Trust score recalculates automatically when you receive reviews, complete sales, and verify your identity.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center)
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }
}

// ============================================================================
// ACHIEVEMENTS SCREEN
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AchievementsScreen(
    viewModel: SellerShopManagementViewModel,
    sellerId: String,
    token: String,
    onNavigateBack: () -> Unit
) {
    val state by viewModel.state.collectAsState()
    val toast by viewModel.toast.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(toast) { toast?.let { snackbar.showSnackbar(it); viewModel.clearToast() } }

    val unlocked = state.achievements.filter { it.isUnlocked }
    val locked = state.achievements.filter { !it.isUnlocked }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("Achievements") },
                navigationIcon = { IconButton(onClick = onNavigateBack) { Icon(Icons.Default.ArrowBack, null) } },
                actions = { IconButton(onClick = { viewModel.refreshAchievements(token, sellerId) }) { Icon(Icons.Default.Refresh, null) } }
            )
        }
    ) { padding ->
        LazyColumn(modifier = Modifier.padding(padding)) {
            // Summary
            item {
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    StatCell(Icons.Default.EmojiEvents, "${unlocked.size}", "Unlocked")
                    StatCell(Icons.Default.Lock, "${locked.size}", "Locked")
                    StatCell(Icons.Default.Stars, "${state.achievements.size}", "Total")
                }
            }

            if (unlocked.isNotEmpty()) {
                item { SectionHeader("Unlocked 🏆") }
                items(unlocked) { progress ->
                    AchievementListItem(progress = progress, unlocked = true)
                }
            }

            if (locked.isNotEmpty()) {
                item { SectionHeader("Locked — Keep Going!") }
                items(locked) { progress ->
                    AchievementListItem(progress = progress, unlocked = false)
                }
            }

            item { Spacer(Modifier.height(80.dp)) }
        }
    }
}

@Composable
fun AchievementListItem(progress: SellerAchievementProgress, unlocked: Boolean) {
    val def = progress.definition
    val iconColor = try { Color(android.graphics.Color.parseColor(def?.iconColor ?: "#1877F2")) }
    catch (e: Exception) { Color(0xFF1877F2) }
    val target = def?.target
    val pct = if (target != null && target > 0) progress.currentValue.toFloat() / target else if (unlocked) 1f else 0f

    ListItem(
        headlineContent = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(def?.title ?: "", fontWeight = if (unlocked) FontWeight.Bold else FontWeight.Normal,
                    color = if (unlocked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                if (unlocked) Icon(Icons.Default.CheckCircle, null, Modifier.size(14.dp), tint = Color(0xFF4CAF50))
            }
        },
        supportingContent = {
            Column {
                Text(def?.description ?: "", style = MaterialTheme.typography.bodySmall)
                if (!unlocked && target != null) {
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(progress = { pct.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)))
                    Text("${progress.currentValue} / $target", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                progress.unlockedAt?.let { Text("Unlocked: $it", style = MaterialTheme.typography.labelSmall, color = Color(0xFF4CAF50)) }
            }
        },
        leadingContent = {
            Box(
                Modifier.size(40.dp).background(if (unlocked) iconColor.copy(alpha = 0.15f) else Color.Gray.copy(alpha = 0.1f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.EmojiEvents, null, Modifier.size(20.dp), tint = if (unlocked) iconColor else Color.Gray)
            }
        }
    )
    HorizontalDivider()
}

// ============================================================================
// RECENTLY SOLD SCREEN
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecentlySoldScreen(
    viewModel: SellerShopManagementViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToProduct: (String) -> Unit
) {
    val state by viewModel.state.collectAsState()

    Scaffold(
        topBar = { TopAppBar(title = { Text("Recently Sold") }, navigationIcon = { IconButton(onClick = onNavigateBack) { Icon(Icons.Default.ArrowBack, null) } }) }
    ) { padding ->
        if (state.recentlySold.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.ShoppingBag, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    Text("No sold items yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            LazyColumn(modifier = Modifier.padding(padding)) {
                items(state.recentlySold) { item ->
                    RecentlySoldItem(item = item, onClick = { item.productId.let(onNavigateToProduct) })
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
fun RecentlySoldItem(item: RecentlySoldItem, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(item.products?.title ?: "Product", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Column {
                Text("Sold: ${item.soldAt.take(10)}", style = MaterialTheme.typography.bodySmall)
                item.salePrice?.let { Text("${item.currencyCode} ${it}", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary) }
            }
        },
        leadingContent = {
            val img = item.products?.productImages?.firstOrNull()?.storagePath
            AsyncImage(model = img, contentDescription = null,
                modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp)),
                contentScale = ContentScale.Crop)
        },
        trailingContent = { Icon(Icons.Default.ChevronRight, null) },
        modifier = Modifier.clickable(onClick = onClick)
    )
}

// ============================================================================
// QR CODE SCREEN
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShopQrCodeScreen(
    viewModel: SellerShopManagementViewModel,
    shopId: String,
    shopSlug: String,
    token: String,
    onNavigateBack: () -> Unit
) {
    val state by viewModel.state.collectAsState()
    val qr = state.qrCode
    val toast by viewModel.toast.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(toast) { toast?.let { snackbar.showSnackbar(it); viewModel.clearToast() } }

    val targetUrl = qr?.targetUrl ?: "https://sellora.app/shop/$shopSlug"

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = { TopAppBar(title = { Text("Shop QR Code") }, navigationIcon = { IconButton(onClick = onNavigateBack) { Icon(Icons.Default.ArrowBack, null) } }) }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("Share your shop with a QR code", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)

            Card(modifier = Modifier.size(220.dp)) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (qr?.qrDataUrl != null) {
                        AsyncImage(model = qr.qrDataUrl, contentDescription = "QR Code", modifier = Modifier.fillMaxSize().padding(16.dp))
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.QrCode2, null, Modifier.size(80.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("QR not generated yet", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                        }
                    }
                }
            }

            Text("Points to:", style = MaterialTheme.typography.labelMedium)
            SelectionContainer { Text(targetUrl, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center) }
            Text("Scanned ${qr?.scanCount ?: 0} times", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Button(onClick = {
                // In the app, generate QR using a library (e.g. zxing-android-embedded) and save data URL
                // viewModel.saveQrCodeDataUrl(token, shopId, generatedDataUrl)
            }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.QrCode2, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Generate / Refresh QR Code")
            }
            OutlinedButton(onClick = { /* share intent */ }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Share, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Share QR Code")
            }
        }
    }
}

// ============================================================================
// HELPERS
// ============================================================================

@Composable
fun VacationModeBanner(vacationMode: VacationMode?, onEnable: () -> Unit, onDisable: () -> Unit) {
    if (vacationMode?.isActive == true) {
        Card(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3E0))
        ) {
            Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.BeachAccess, null, tint = Color(0xFFFF9800))
                    Column {
                        Text("Vacation Mode Active", fontWeight = FontWeight.Bold, color = Color(0xFFE65100))
                        Text("Listings are hidden from buyers", style = MaterialTheme.typography.bodySmall, color = Color(0xFFBF360C))
                    }
                }
                TextButton(onClick = onDisable) { Text("Disable", color = Color(0xFFE65100)) }
            }
        }
    }
}

@Composable
fun ManagementNavCard(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title, fontWeight = FontWeight.SemiBold) },
        supportingContent = { Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) },
        leadingContent = { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) },
        trailingContent = { Icon(Icons.Default.ChevronRight, null) },
        modifier = Modifier.clickable(onClick = onClick)
    )
    HorizontalDivider()
}

@Composable
fun TrustScoreBar(label: String, score: Int, max: Int, color: Color) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Text("$score / $max", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = color)
        }
        Spacer(Modifier.height(2.dp))
        LinearProgressIndicator(
            progress = { (score.toFloat() / max).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
            color = color
        )
    }
}

@Composable
fun VerificationRow(label: String, verified: Boolean, points: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (verified) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, null,
                Modifier.size(18.dp), tint = if (verified) Color(0xFF4CAF50) else MaterialTheme.colorScheme.onSurfaceVariant)
            Text(label, style = MaterialTheme.typography.bodyMedium)
        }
        Text(points, style = MaterialTheme.typography.bodySmall, color = if (verified) Color(0xFF4CAF50) else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun SelectionContainer(content: @Composable () -> Unit) {
    // Compose SelectionContainer for copyable text
    androidx.compose.foundation.text.selection.SelectionContainer { content() }
}
