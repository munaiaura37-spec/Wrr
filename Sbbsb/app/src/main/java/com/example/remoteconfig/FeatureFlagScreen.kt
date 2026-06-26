package com.example.remoteconfig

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ============================================================================
// FEATURE FLAG DEBUG SCREEN (shown only when feature_flags_ui flag is enabled)
// Lets internal testers see current flag state. Read-only — admin changes via
// Supabase Table Editor or the separate admin dashboard website.
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeatureFlagDebugScreen(
    manager: FeatureFlagManager,
    onBack: () -> Unit
) {
    val allKeys = listOf(
        FeatureKeys.ENHANCED_LISTING,
        FeatureKeys.AI_PRICE_SUGGESTIONS,
        FeatureKeys.BUYER_PROTECTION_V2,
        FeatureKeys.NEW_TRUST_DASHBOARD,
        FeatureKeys.QUESTIONNAIRE,
        FeatureKeys.PUSH_NOTIFICATIONS,
        FeatureKeys.DATA_EXPORT,
        FeatureKeys.ACTIVITY_TIMELINE,
        FeatureKeys.ACCOUNT_HEALTH,
        FeatureKeys.FLAGS_DEBUG_UI
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Feature Flags", fontWeight = FontWeight.Bold)
                        Text("Debug view — read only", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Back") }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize().padding(padding)
        ) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Info, null,
                            tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Flags are controlled by your admin. Changes take effect on next app launch.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                }
            }

            items(allKeys) { key ->
                FlagRow(flagKey = key, enabled = manager.isEnabled(key), config = manager.getConfig(key))
            }
        }
    }
}

@Composable
private fun FlagRow(flagKey: String, enabled: Boolean, config: Map<String, Any>) {
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(10.dp)
                    .background(
                        if (enabled) Color(0xFF4CAF50) else Color(0xFF9E9E9E),
                        RoundedCornerShape(50)
                    )
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(flagKey, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                if (config.isNotEmpty()) {
                    Text("Config: ${config.entries.take(2).joinToString { "${it.key}=${it.value}" }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f))
                }
            }
            Text(if (enabled) "ON" else "OFF",
                fontWeight = FontWeight.Bold, fontSize = 11.sp,
                color = if (enabled) Color(0xFF4CAF50) else Color(0xFF9E9E9E))
        }
    }
}
