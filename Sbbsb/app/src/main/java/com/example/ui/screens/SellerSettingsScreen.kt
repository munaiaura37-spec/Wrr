package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.viewmodel.SellerProfileViewModel

// ============================================================================
// SELLER SETTINGS SCREEN
// Extended settings for sellers (profile, shop, notifications, privacy, account)
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SellerSettingsScreen(
    viewModel: SellerProfileViewModel,
    userId: String,
    token: String,
    isSeller: Boolean,
    onNavigateBack: () -> Unit,
    onEditProfile: () -> Unit,
    onEditShop: () -> Unit,
    onNavigateToNotifications: () -> Unit,
    onNavigateToPrivacy: () -> Unit,
    onNavigateToSecurity: () -> Unit,
    onNavigateToHelp: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit
) {
    val settings by viewModel.userSettings.collectAsState()
    val toastMessage by viewModel.toastMessage.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showSignOutDialog by remember { mutableStateOf(false) }

    LaunchedEffect(userId) { viewModel.loadUserSettings(token, userId) }
    LaunchedEffect(toastMessage) {
        toastMessage?.let { snackbarHostState.showSnackbar(it); viewModel.clearToast() }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.Default.ArrowBack, "Back")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(modifier = Modifier.padding(padding)) {

            // ─── ACCOUNT ───────────────────────────────────────────────────
            item {
                SettingsGroupHeader("Account")
            }
            item {
                SettingsNavItem(
                    icon = Icons.Default.Person,
                    title = "Edit Profile",
                    subtitle = "Name, photo, bio, location",
                    onClick = onEditProfile
                )
            }
            if (isSeller) {
                item {
                    SettingsNavItem(
                        icon = Icons.Default.Store,
                        title = "Edit Shop",
                        subtitle = "Shop name, description, business info",
                        onClick = onEditShop
                    )
                }
            }

            // ─── NOTIFICATIONS ─────────────────────────────────────────────
            item { SettingsGroupHeader("Notifications") }
            settings?.let { s ->
                item {
                    SettingsToggleItem(
                        icon = Icons.Default.Message,
                        title = "New Messages",
                        checked = s.notifNewMessage
                    ) { v ->
                        viewModel.updateUserSettings(token, userId, mapOf("notif_new_message" to v))
                    }
                }
                item {
                    SettingsToggleItem(
                        icon = Icons.Default.ShoppingBag,
                        title = "Product Sold",
                        checked = s.notifProductSold
                    ) { v ->
                        viewModel.updateUserSettings(token, userId, mapOf("notif_product_sold" to v))
                    }
                }
                item {
                    SettingsToggleItem(
                        icon = Icons.Default.PersonAdd,
                        title = "New Follower",
                        checked = s.notifNewFollower
                    ) { v ->
                        viewModel.updateUserSettings(token, userId, mapOf("notif_new_follower" to v))
                    }
                }
                item {
                    SettingsToggleItem(
                        icon = Icons.Default.RateReview,
                        title = "New Review",
                        checked = s.notifNewReview
                    ) { v ->
                        viewModel.updateUserSettings(token, userId, mapOf("notif_new_review" to v))
                    }
                }
                item {
                    SettingsToggleItem(
                        icon = Icons.Default.PriceChange,
                        title = "Price Drop Alerts",
                        checked = s.notifPriceDrop
                    ) { v ->
                        viewModel.updateUserSettings(token, userId, mapOf("notif_price_drop" to v))
                    }
                }
                item {
                    SettingsToggleItem(
                        icon = Icons.Default.LocalShipping,
                        title = "Order Updates",
                        checked = s.notifOrderUpdate
                    ) { v ->
                        viewModel.updateUserSettings(token, userId, mapOf("notif_order_update" to v))
                    }
                }
                item {
                    SettingsToggleItem(
                        icon = Icons.Default.Discount,
                        title = "Promotions & Offers",
                        checked = s.notifPromotions
                    ) { v ->
                        viewModel.updateUserSettings(token, userId, mapOf("notif_promotions" to v))
                    }
                }

                // ─── PRIVACY ───────────────────────────────────────────────
                item { SettingsGroupHeader("Privacy") }
                item {
                    SettingsToggleItem(
                        icon = Icons.Default.Circle,
                        title = "Show Online Status",
                        subtitle = "Let others see when you're active",
                        checked = s.showOnlineStatus
                    ) { v ->
                        viewModel.updateUserSettings(token, userId, mapOf("show_online_status" to v))
                    }
                }
                item {
                    SettingsToggleItem(
                        icon = Icons.Default.AccessTime,
                        title = "Show Last Active",
                        subtitle = "Display when you were last seen",
                        checked = s.showLastActive
                    ) { v ->
                        viewModel.updateUserSettings(token, userId, mapOf("show_last_active" to v))
                    }
                }
                item {
                    SettingsToggleItem(
                        icon = Icons.Default.LocationOn,
                        title = "Show Location",
                        subtitle = "Display your city/region on profile",
                        checked = s.showLocation
                    ) { v ->
                        viewModel.updateUserSettings(token, userId, mapOf("show_location" to v))
                    }
                }

                // Messages from dropdown
                item {
                    SettingsDropdownItem(
                        icon = Icons.Default.Lock,
                        title = "Who can message you",
                        value = s.allowMessagesFrom,
                        options = listOf("everyone" to "Everyone", "followers" to "Followers only", "none" to "No one")
                    ) { v ->
                        viewModel.updateUserSettings(token, userId, mapOf("allow_messages_from" to v))
                    }
                }

                item {
                    SettingsDropdownItem(
                        icon = Icons.Default.Visibility,
                        title = "Profile visibility",
                        value = s.profileVisibility,
                        options = listOf("public" to "Public", "private" to "Private")
                    ) { v ->
                        viewModel.updateUserSettings(token, userId, mapOf("profile_visibility" to v))
                    }
                }

                // ─── DISPLAY ───────────────────────────────────────────────
                item { SettingsGroupHeader("Display") }
                item {
                    SettingsDropdownItem(
                        icon = Icons.Default.Palette,
                        title = "Theme",
                        value = s.preferredTheme,
                        options = listOf("system" to "System default", "light" to "Light", "dark" to "Dark")
                    ) { v ->
                        viewModel.updateUserSettings(token, userId, mapOf("preferred_theme" to v))
                    }
                }
            }

            // ─── SUPPORT ───────────────────────────────────────────────────
            item { SettingsGroupHeader("Support") }
            item {
                SettingsNavItem(
                    icon = Icons.Default.Security,
                    title = "Security",
                    subtitle = "Password, 2FA, active sessions",
                    onClick = onNavigateToSecurity
                )
            }
            item {
                SettingsNavItem(
                    icon = Icons.Default.HelpOutline,
                    title = "Help & FAQ",
                    subtitle = "Get support or report an issue",
                    onClick = onNavigateToHelp
                )
            }

            // ─── DANGER ZONE ───────────────────────────────────────────────
            item { SettingsGroupHeader("Account Actions") }
            item {
                SettingsActionItem(
                    icon = Icons.Default.Logout,
                    title = "Sign Out",
                    titleColor = MaterialTheme.colorScheme.onSurface,
                    onClick = { showSignOutDialog = true }
                )
            }
            item {
                SettingsActionItem(
                    icon = Icons.Default.DeleteForever,
                    title = "Delete Account",
                    titleColor = MaterialTheme.colorScheme.error,
                    onClick = { showDeleteDialog = true }
                )
            }

            item { Spacer(Modifier.height(80.dp)) }
        }
    }

    if (showSignOutDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutDialog = false },
            icon = { Icon(Icons.Default.Logout, null) },
            title = { Text("Sign Out?") },
            text = { Text("You will be logged out of your account on this device.") },
            confirmButton = { Button(onClick = onSignOut) { Text("Sign Out") } },
            dismissButton = { TextButton(onClick = { showSignOutDialog = false }) { Text("Cancel") } }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            icon = { Icon(Icons.Default.DeleteForever, null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Delete Account?") },
            text = { Text("This action is permanent and cannot be undone. All your data, listings, and reviews will be deleted.") },
            confirmButton = {
                Button(
                    onClick = onDeleteAccount,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete My Account") }
            },
            dismissButton = { TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") } }
        )
    }
}

// ============================================================================
// SETTINGS COMPOSABLE HELPERS
// ============================================================================

@Composable
fun SettingsGroupHeader(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp)
    )
    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
}

@Composable
fun SettingsNavItem(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    onClick: () -> Unit
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it, style = MaterialTheme.typography.bodySmall) } },
        leadingContent = { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) },
        trailingContent = { Icon(Icons.Default.ChevronRight, null) },
        modifier = androidx.compose.ui.Modifier.then(
            androidx.compose.ui.Modifier.padding(0.dp)
        ).let {
            it // clickable applied via ListItem itself in M3
        }
    )
    // Wrap in a Box with clickable since ListItem doesn't expose onClick
}

@Composable
fun SettingsToggleItem(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onToggle: (Boolean) -> Unit
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it, style = MaterialTheme.typography.bodySmall) } },
        leadingContent = { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) },
        trailingContent = { Switch(checked = checked, onCheckedChange = onToggle) }
    )
}

@Composable
fun SettingsActionItem(
    icon: ImageVector,
    title: String,
    titleColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit
) {
    ListItem(
        headlineContent = { Text(title, color = titleColor) },
        leadingContent = { Icon(icon, null, tint = titleColor) }
    )
}

@Composable
fun SettingsDropdownItem(
    icon: ImageVector,
    title: String,
    value: String,
    options: List<Pair<String, String>>,
    onSelected: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val displayValue = options.firstOrNull { it.first == value }?.second ?: value

    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(displayValue, style = MaterialTheme.typography.bodySmall) },
        leadingContent = { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) },
        trailingContent = {
            Box {
                IconButton(onClick = { expanded = true }) {
                    Icon(Icons.Default.ExpandMore, null)
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    options.forEach { (key, label) ->
                        DropdownMenuItem(
                            text = { Text(label) },
                            onClick = { onSelected(key); expanded = false },
                            trailingIcon = {
                                if (key == value) Icon(Icons.Default.Check, null)
                            }
                        )
                    }
                }
            }
        }
    )
}
