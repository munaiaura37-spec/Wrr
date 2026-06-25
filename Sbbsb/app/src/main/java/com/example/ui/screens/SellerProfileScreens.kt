package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.example.data.model.*
import com.example.viewmodel.SellerProfileViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

// ============================================================================
// SELLER PROFILE SCREEN (root entry point)
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SellerProfileScreen(
    viewModel: SellerProfileViewModel,
    sellerId: String,
    currentUserId: String?,
    token: String?,
    onNavigateBack: () -> Unit,
    onNavigateToProduct: (String) -> Unit,
    onNavigateToChat: (String) -> Unit,
    onNavigateToShop: (String) -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val reviews by viewModel.reviews.collectAsState()
    val badges by viewModel.badges.collectAsState()
    val performance by viewModel.performance.collectAsState()
    val activeListings by viewModel.activeListings.collectAsState()
    val soldListings by viewModel.soldListings.collectAsState()
    val featuredListings by viewModel.featuredListings.collectAsState()
    val toastMessage by viewModel.toastMessage.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by remember { mutableIntStateOf(0) }
    var showReportDialog by remember { mutableStateOf(false) }
    var showBlockDialog by remember { mutableStateOf(false) }
    var showReviewDialog by remember { mutableStateOf(false) }
    var showShareSheet by remember { mutableStateOf(false) }
    var sortOrder by remember { mutableStateOf(ProductSortOrder.NEWEST) }
    val clipboardManager = LocalClipboardManager.current

    LaunchedEffect(sellerId) {
        viewModel.loadSellerProfile(sellerId, currentUserId, token)
    }

    LaunchedEffect(toastMessage) {
        toastMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearToast()
        }
    }

    val isSuspended = uiState.suspensions.isNotEmpty()

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        uiState.profile?.username?.let { "@$it" } ?: "Seller Profile",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showShareSheet = true }) {
                        Icon(Icons.Default.Share, contentDescription = "Share")
                    }
                    IconButton(onClick = {}) {
                        Icon(Icons.Default.MoreVert, contentDescription = "More")
                    }
                }
            )
        }
    ) { paddingValues ->

        if (uiState.isLoading) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.Center
            ) { CircularProgressIndicator() }
            return@Scaffold
        }

        uiState.error?.let { err ->
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.Center
            ) {
                Text(err, color = MaterialTheme.colorScheme.error)
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {

            // --- SUSPENSION WARNING BANNER ---
            if (isSuspended) {
                item {
                    SuspensionBanner(uiState.suspensions.first())
                }
            }

            // --- COVER + AVATAR + IDENTITY ---
            item {
                SellerIdentityHeader(
                    profile = uiState.profile,
                    shop = uiState.shop,
                    badges = badges,
                    isFollowing = uiState.isFollowing,
                    isFavorited = uiState.isFavorited,
                    isBlocked = uiState.isBlocked,
                    isOwner = currentUserId == sellerId,
                    onFollow = {
                        if (currentUserId != null && token != null)
                            viewModel.toggleFollow(token, currentUserId, sellerId)
                    },
                    onFavorite = {
                        if (currentUserId != null && token != null)
                            viewModel.toggleFavorite(token, currentUserId, sellerId)
                    },
                    onMessage = { onNavigateToChat(sellerId) },
                    onViewShop = { uiState.shop?.id?.let(onNavigateToShop) },
                    onShare = { showShareSheet = true },
                    onCopyLink = {
                        clipboardManager.setText(AnnotatedString("https://sellora.app/seller/$sellerId"))
                    },
                    onReport = { showReportDialog = true },
                    onBlock = { showBlockDialog = true },
                    onUnblock = {
                        if (currentUserId != null && token != null)
                            viewModel.unblockSeller(token, currentUserId, sellerId)
                    }
                )
            }

            // --- ABOUT SELLER ---
            item {
                AboutSellerSection(profile = uiState.profile, shop = uiState.shop)
            }

            // --- TRUST & REPUTATION ---
            item {
                TrustReputationSection(
                    shop = uiState.shop,
                    performance = performance
                )
            }

            // --- SHOP STATISTICS ---
            item {
                ShopStatisticsSection(
                    shop = uiState.shop,
                    performance = performance,
                    activeCount = activeListings.size,
                    soldCount = soldListings.size
                )
            }

            // --- SELLER PERFORMANCE ---
            item {
                SellerPerformanceSection(performance = performance)
            }

            // --- TABS: Products / Reviews ---
            item {
                val tabs = listOf("Active (${activeListings.size})", "Sold", "Featured", "Reviews (${reviews.size})")
                ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 16.dp) {
                    tabs.forEachIndexed { idx, label ->
                        Tab(
                            selected = selectedTab == idx,
                            onClick = {
                                selectedTab = idx
                                if (idx == 1 && token != null)
                                    viewModel.loadSoldListings(token, sellerId)
                            },
                            text = { Text(label) }
                        )
                    }
                }
            }

            // Sort row (only for products tabs)
            if (selectedTab < 3) {
                item {
                    SortRow(selected = sortOrder) { newSort ->
                        sortOrder = newSort
                        viewModel.sortActiveListings(newSort, sellerId)
                    }
                }
            }

            // --- PRODUCTS TAB ---
            when (selectedTab) {
                0 -> {
                    if (activeListings.isEmpty()) {
                        item { EmptyTabPlaceholder("No active listings yet") }
                    } else {
                        items(activeListings.chunked(2)) { row ->
                            ProductGridRow(row, onNavigateToProduct)
                        }
                    }
                }
                1 -> {
                    if (soldListings.isEmpty()) {
                        item { EmptyTabPlaceholder("No sold listings") }
                    } else {
                        items(soldListings.chunked(2)) { row ->
                            ProductGridRow(row, onNavigateToProduct)
                        }
                    }
                }
                2 -> {
                    if (featuredListings.isEmpty()) {
                        item { EmptyTabPlaceholder("No featured listings") }
                    } else {
                        items(featuredListings.chunked(2)) { row ->
                            ProductGridRow(row, onNavigateToProduct)
                        }
                    }
                }
                3 -> {
                    if (reviews.isEmpty()) {
                        item { EmptyTabPlaceholder("No reviews yet") }
                    } else {
                        item {
                            RatingBreakdownCard(performance = performance)
                        }
                        items(reviews) { review ->
                            ReviewCard(
                                review = review,
                                isSellerView = currentUserId == sellerId,
                                token = token,
                                currentUserId = currentUserId,
                                onHelpfulVote = { reviewId ->
                                    if (currentUserId != null && token != null)
                                        viewModel.toggleHelpfulVote(token, currentUserId, reviewId)
                                },
                                onReply = { reviewId, text ->
                                    if (token != null)
                                        viewModel.addSellerReply(token, reviewId, text)
                                }
                            )
                        }
                    }
                    if (currentUserId != null && currentUserId != sellerId) {
                        item {
                            Button(
                                onClick = { showReviewDialog = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp)
                            ) { Text("Write a Review") }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(80.dp)) }
        }
    }

    // --- DIALOGS ---
    if (showReportDialog) {
        ReportSellerDialog(
            onDismiss = { showReportDialog = false },
            onSubmit = { reason, description ->
                if (currentUserId != null && token != null) {
                    viewModel.reportSeller(token, currentUserId, sellerId, reason, description)
                }
                showReportDialog = false
            }
        )
    }

    if (showBlockDialog) {
        BlockSellerDialog(
            sellerName = uiState.profile?.fullName ?: "this seller",
            onDismiss = { showBlockDialog = false },
            onConfirm = {
                if (currentUserId != null && token != null) {
                    viewModel.blockSeller(token, currentUserId, sellerId)
                }
                showBlockDialog = false
            }
        )
    }

    if (showReviewDialog && currentUserId != null && token != null) {
        WriteReviewDialog(
            onDismiss = { showReviewDialog = false },
            onSubmit = { rating, title, content ->
                viewModel.postReview(token, currentUserId, sellerId, null, rating, title, content)
                showReviewDialog = false
            }
        )
    }

    if (showShareSheet) {
        ShareProfileSheet(
            sellerId = sellerId,
            shopSlug = uiState.shop?.shopSlug,
            onDismiss = { showShareSheet = false },
            onCopyLink = {
                clipboardManager.setText(AnnotatedString("https://sellora.app/seller/$sellerId"))
                showShareSheet = false
            }
        )
    }
}

// ============================================================================
// SUSPENSION BANNER
// ============================================================================

@Composable
fun SuspensionBanner(suspension: SellerSuspension) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.Block,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer
            )
            Column {
                Text(
                    "Account Suspended",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    "Reason: ${suspension.reason}",
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodySmall
                )
                if (suspension.isPermanent) {
                    Text("This suspension is permanent.",
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall)
                } else {
                    suspension.expiresAt?.let { exp ->
                        Text("Expires: $exp",
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

// ============================================================================
// IDENTITY HEADER
// ============================================================================

@Composable
fun SellerIdentityHeader(
    profile: Profile?,
    shop: Shop?,
    badges: List<SellerBadgeAssignment>,
    isFollowing: Boolean,
    isFavorited: Boolean,
    isBlocked: Boolean,
    isOwner: Boolean,
    onFollow: () -> Unit,
    onFavorite: () -> Unit,
    onMessage: () -> Unit,
    onViewShop: () -> Unit,
    onShare: () -> Unit,
    onCopyLink: () -> Unit,
    onReport: () -> Unit,
    onBlock: () -> Unit,
    onUnblock: () -> Unit
) {
    var showMoreMenu by remember { mutableStateOf(false) }

    Column {
        // Cover / Banner image
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
        ) {
            if (shop?.bannerUrl != null) {
                AsyncImage(
                    model = shop.bannerUrl,
                    contentDescription = "Cover photo",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xFF1877F2), Color(0xFF00C6FF))
                            )
                        )
                )
            }

            // Avatar positioned at bottom-left overlapping the banner
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 16.dp)
                    .offset(y = 40.dp)
            ) {
                AsyncImage(
                    model = profile?.avatarUrl,
                    contentDescription = "Profile photo",
                    modifier = Modifier
                        .size(80.dp)
                        .clip(CircleShape)
                        .border(3.dp, MaterialTheme.colorScheme.surface, CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                    contentScale = ContentScale.Crop
                )

                // Online indicator
                if (profile?.isOnline == true) {
                    Box(
                        Modifier
                            .size(14.dp)
                            .align(Alignment.BottomEnd)
                            .background(Color(0xFF4CAF50), CircleShape)
                            .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape)
                    )
                }
            }
        }

        Spacer(Modifier.height(48.dp))

        // Name, username, badges row
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    profile?.fullName ?: "Unknown Seller",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                // Verification badges (show up to 3)
                badges.take(3).forEach { assignment ->
                    assignment.badge?.let { badge ->
                        SellerBadgeChip(badge = badge)
                    }
                }
            }

            profile?.username?.let {
                Text(
                    "@$it",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 4.dp)
            ) {
                // Member since
                profile?.createdAt?.let { ts ->
                    val year = try {
                        Instant.parse(ts).atZone(ZoneId.systemDefault()).year.toString()
                    } catch (e: Exception) { "" }
                    if (year.isNotBlank()) {
                        LabeledInfo(Icons.Outlined.CalendarToday, "Member since $year")
                    }
                }

                // Last active
                profile?.isOnline?.let { online ->
                    if (online) {
                        LabeledInfo(Icons.Filled.Circle, "Online now", color = Color(0xFF4CAF50))
                    } else {
                        profile.lastActiveAt?.let {
                            LabeledInfo(Icons.Outlined.AccessTime, "Recently active")
                        }
                    }
                }
            }

            // Location
            val locationParts = listOfNotNull(
                shop?.city ?: profile?.city,
                shop?.region,
                shop?.countryCode?.takeIf { it.isNotBlank() }
            )
            if (locationParts.isNotEmpty()) {
                LabeledInfo(
                    Icons.Outlined.LocationOn,
                    locationParts.joinToString(", "),
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }

        // Action buttons
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!isOwner) {
                // Follow / Unfollow
                Button(
                    onClick = onFollow,
                    modifier = Modifier.weight(1f),
                    colors = if (isFollowing) ButtonDefaults.outlinedButtonColors()
                    else ButtonDefaults.buttonColors()
                ) {
                    Icon(
                        if (isFollowing) Icons.Default.PersonRemove else Icons.Default.PersonAdd,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (isFollowing) "Following" else "Follow")
                }

                // Message
                OutlinedButton(
                    onClick = onMessage,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Message, contentDescription = null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Message")
                }

                // Favorite
                IconButton(onClick = onFavorite) {
                    Icon(
                        if (isFavorited) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = "Favorite",
                        tint = if (isFavorited) Color.Red else MaterialTheme.colorScheme.onSurface
                    )
                }

                // More
                Box {
                    IconButton(onClick = { showMoreMenu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "More options")
                    }
                    DropdownMenu(
                        expanded = showMoreMenu,
                        onDismissRequest = { showMoreMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("View Shop") },
                            leadingIcon = { Icon(Icons.Default.Store, null) },
                            onClick = { onViewShop(); showMoreMenu = false }
                        )
                        DropdownMenuItem(
                            text = { Text("Share Profile") },
                            leadingIcon = { Icon(Icons.Default.Share, null) },
                            onClick = { onShare(); showMoreMenu = false }
                        )
                        DropdownMenuItem(
                            text = { Text("Copy Shop Link") },
                            leadingIcon = { Icon(Icons.Default.Link, null) },
                            onClick = { onCopyLink(); showMoreMenu = false }
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text(if (isBlocked) "Unblock Seller" else "Block Seller") },
                            leadingIcon = { Icon(Icons.Default.Block, null) },
                            onClick = { if (isBlocked) onUnblock() else onBlock(); showMoreMenu = false }
                        )
                        DropdownMenuItem(
                            text = { Text("Report Seller", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Default.Flag, null, tint = MaterialTheme.colorScheme.error) },
                            onClick = { onReport(); showMoreMenu = false }
                        )
                    }
                }
            } else {
                OutlinedButton(onClick = onViewShop, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Store, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("View My Shop")
                }
            }
        }
    }
}

// ============================================================================
// BADGE CHIP
// ============================================================================

@Composable
fun SellerBadgeChip(badge: SellerBadge) {
    val color = try { Color(android.graphics.Color.parseColor(badge.colorHex)) }
    catch (e: Exception) { Color(0xFF1877F2) }

    val icon = when (badge.key) {
        "verified_seller" -> Icons.Default.Verified
        "top_seller" -> Icons.Default.WorkspacePremium
        "trusted_seller" -> Icons.Default.Shield
        "fast_responder" -> Icons.Default.Bolt
        "top_rated" -> Icons.Default.Star
        "new_seller" -> Icons.Default.FiberNew
        "premium_seller" -> Icons.Default.Diamond
        else -> Icons.Default.CheckCircle
    }

    Icon(
        imageVector = icon,
        contentDescription = badge.name,
        tint = color,
        modifier = Modifier.size(20.dp)
    )
}

// ============================================================================
// ABOUT SELLER SECTION
// ============================================================================

@Composable
fun AboutSellerSection(profile: Profile?, shop: Shop?) {
    val hasBio = !profile?.bio.isNullOrBlank()
    val hasShopDesc = !shop?.description.isNullOrBlank()
    val hasBusinessName = !shop?.businessName.isNullOrBlank()

    if (!hasBio && !hasShopDesc && !hasBusinessName) return

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            SectionTitle("About")

            hasBusinessName.let {
                if (it) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Business, null,
                            Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary)
                        Text(
                            shop?.businessName ?: "",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }

            shop?.businessCategory?.let { cat ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Category, null,
                        Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(cat, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(4.dp))
            }

            if (hasBio) {
                Text(
                    profile?.bio ?: "",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            if (hasBio && hasShopDesc) Spacer(Modifier.height(8.dp))
            if (hasShopDesc) {
                Text(
                    shop?.description ?: "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            shop?.businessRegistrationNo?.let { regNo ->
                if (regNo.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Reg. No: $regNo",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

// ============================================================================
// TRUST & REPUTATION SECTION
// ============================================================================

@Composable
fun TrustReputationSection(shop: Shop?, performance: SellerPerformance?) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            SectionTitle("Trust & Reputation")
            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                // Rating
                TrustStat(
                    value = performance?.avgRating?.let { String.format("%.1f", it) } ?: "—",
                    label = "Rating",
                    icon = Icons.Default.Star,
                    iconColor = Color(0xFFFBBC04)
                )
                // Reviews
                TrustStat(
                    value = "${performance?.totalReviews ?: 0}",
                    label = "Reviews",
                    icon = Icons.Default.RateReview,
                    iconColor = MaterialTheme.colorScheme.primary
                )
                // Response rate
                TrustStat(
                    value = "${performance?.responseRatePercent?.roundToInt() ?: 0}%",
                    label = "Response Rate",
                    icon = Icons.Default.Reply,
                    iconColor = Color(0xFF34A853)
                )
                // Transactions
                TrustStat(
                    value = "${shop?.successfulTransactions ?: 0}",
                    label = "Sales",
                    icon = Icons.Default.ShoppingBag,
                    iconColor = Color(0xFFFF6D00)
                )
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider()
            Spacer(Modifier.height(12.dp))

            // Verification status
            shop?.isVerified?.let { verified ->
                if (verified) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Verified, null,
                            Modifier.size(16.dp), tint = Color(0xFF1877F2))
                        Text("Verified Seller",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF1877F2),
                            fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }

            // Average response time
            performance?.avgResponseTimeMinutes?.let { mins ->
                val label = when {
                    mins < 60 -> "~$mins min"
                    mins < 1440 -> "~${mins / 60} hr"
                    else -> "~${mins / 1440} day"
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Timer, null, Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Avg. response time: $label",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // Years on platform
            shop?.yearsOnPlatform?.let { years ->
                if (years > 0) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.History, null, Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("$years ${if (years == 1) "year" else "years"} on Sellora",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

// ============================================================================
// SHOP STATISTICS SECTION
// ============================================================================

@Composable
fun ShopStatisticsSection(
    shop: Shop?,
    performance: SellerPerformance?,
    activeCount: Int,
    soldCount: Int
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            SectionTitle("Shop Statistics")
            Spacer(Modifier.height(8.dp))

            val stats = listOf(
                Triple(Icons.Default.Storefront, "$activeCount", "Active"),
                Triple(Icons.Default.CheckCircle, "$soldCount", "Sold"),
                Triple(Icons.Default.Visibility, "${performance?.totalProductViews ?: 0}", "Views"),
                Triple(Icons.Default.Group, "${shop?.totalFollowers ?: 0}", "Followers"),
                Triple(Icons.Default.PersonSearch, "${shop?.totalFollowing ?: 0}", "Following"),
                Triple(Icons.Default.Bookmark, "${shop?.totalSaves ?: 0}", "Saves")
            )

            stats.chunked(3).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    row.forEach { (icon, value, label) ->
                        StatCell(icon = icon, value = value, label = label)
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

// ============================================================================
// SELLER PERFORMANCE SECTION
// ============================================================================

@Composable
fun SellerPerformanceSection(performance: SellerPerformance?) {
    performance ?: return

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            SectionTitle("Seller Performance")
            Spacer(Modifier.height(8.dp))

            PerformanceRow("Response Rate", "${performance.responseRatePercent.roundToInt()}%")
            PerformanceRow("Avg Response Time",
                performance.avgResponseTimeMinutes.let { m ->
                    when { m < 60 -> "$m min"; m < 1440 -> "${m / 60} hr"; else -> "${m / 1440} day" }
                })
            PerformanceRow("Listings Approved", "${performance.listingsApprovedPercent.roundToInt()}%")
            PerformanceRow("Order Completion", "${performance.orderCompletionPercent.roundToInt()}%")
            PerformanceRow("Cancellation Rate", "${performance.cancellationRatePercent.roundToInt()}%")
        }
    }
}

// ============================================================================
// RATING BREAKDOWN CARD
// ============================================================================

@Composable
fun RatingBreakdownCard(performance: SellerPerformance?) {
    performance ?: return

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.width(80.dp)
                ) {
                    Text(
                        String.format("%.1f", performance.avgRating),
                        fontSize = 40.sp,
                        fontWeight = FontWeight.Bold
                    )
                    StarRow(rating = performance.avgRating.toFloat())
                    Text(
                        "${performance.totalReviews} reviews",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.width(16.dp))

                Column(modifier = Modifier.weight(1f)) {
                    listOf(
                        5 to performance.rating5Count,
                        4 to performance.rating4Count,
                        3 to performance.rating3Count,
                        2 to performance.rating2Count,
                        1 to performance.rating1Count
                    ).forEach { (star, count) ->
                        RatingBar(star = star, count = count, total = performance.totalReviews)
                    }
                }
            }
        }
    }
}

// ============================================================================
// REVIEW CARD
// ============================================================================

@Composable
fun ReviewCard(
    review: Review,
    isSellerView: Boolean,
    token: String?,
    currentUserId: String?,
    onHelpfulVote: (String) -> Unit,
    onReply: (String, String) -> Unit
) {
    var showReplyInput by remember { mutableStateOf(false) }
    var replyText by remember { mutableStateOf("") }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Reviewer info + rating
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = review.profiles?.avatarUrl,
                        contentDescription = null,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                        contentScale = ContentScale.Crop
                    )
                    Column {
                        Text(
                            review.profiles?.fullName ?: review.profiles?.username ?: "Buyer",
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (review.isVerifiedPurchase) {
                            Text(
                                "Verified Purchase",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF34A853)
                            )
                        }
                    }
                }
                StarRow(rating = review.rating.toFloat(), size = 14.dp)
            }

            Spacer(Modifier.height(8.dp))
            review.title?.let { Text(it, fontWeight = FontWeight.SemiBold) }
            review.content?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 4.dp))
            }

            // Review photos
            if (!review.photos.isNullOrEmpty()) {
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(review.photos) { photo ->
                        AsyncImage(
                            model = photo.storagePath,
                            contentDescription = null,
                            modifier = Modifier
                                .size(72.dp)
                                .clip(RoundedCornerShape(8.dp)),
                            contentScale = ContentScale.Crop
                        )
                    }
                }
            }

            // Date + helpful
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                review.createdAt?.let { ts ->
                    val date = try {
                        Instant.parse(ts)
                            .atZone(ZoneId.systemDefault())
                            .format(DateTimeFormatter.ofPattern("MMM dd, yyyy"))
                    } catch (e: Exception) { "" }
                    Text(date, style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                TextButton(
                    onClick = { review.id?.let(onHelpfulVote) }
                ) {
                    Icon(Icons.Default.ThumbUp, null, Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Helpful (${review.helpfulCount})", style = MaterialTheme.typography.labelSmall)
                }
            }

            // Seller reply
            review.sellerReply?.let { reply ->
                Spacer(Modifier.height(8.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("Seller Reply",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary)
                        Text(reply, style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }

            // Seller can add reply if none exists
            if (isSellerView && review.sellerReply == null && review.id != null) {
                Spacer(Modifier.height(8.dp))
                if (!showReplyInput) {
                    TextButton(onClick = { showReplyInput = true }) {
                        Text("Reply to this review")
                    }
                } else {
                    OutlinedTextField(
                        value = replyText,
                        onValueChange = { replyText = it },
                        label = { Text("Your reply") },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 4
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { showReplyInput = false }) { Text("Cancel") }
                        Button(onClick = {
                            if (replyText.isNotBlank()) {
                                onReply(review.id, replyText)
                                showReplyInput = false
                            }
                        }) { Text("Post Reply") }
                    }
                }
            }
        }
    }
}

// ============================================================================
// SORT ROW
// ============================================================================

@Composable
fun SortRow(selected: ProductSortOrder, onSortChanged: (ProductSortOrder) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(ProductSortOrder.values()) { sort ->
            FilterChip(
                selected = selected == sort,
                onClick = { onSortChanged(sort) },
                label = { Text(sort.label) }
            )
        }
    }
}

// ============================================================================
// PRODUCT GRID ROW
// ============================================================================

@Composable
fun ProductGridRow(products: List<Product>, onNavigateToProduct: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        products.forEach { product ->
            SellerProductCard(
                product = product,
                modifier = Modifier.weight(1f),
                onClick = { onNavigateToProduct(product.id) }
            )
        }
        if (products.size == 1) {
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
fun SellerProductCard(product: Product, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Card(modifier = modifier.clickable(onClick = onClick)) {
        Column {
            val firstImage = product.productImages?.firstOrNull()?.storagePath
            AsyncImage(
                model = firstImage,
                contentDescription = product.title,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp),
                contentScale = ContentScale.Crop
            )
            Column(modifier = Modifier.padding(8.dp)) {
                Text(
                    product.title,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "${product.currencyCode} ${product.priceAmount}",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                if (product.status == "sold") {
                    Text("SOLD", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

// ============================================================================
// REPORT SELLER DIALOG
// ============================================================================

@Composable
fun ReportSellerDialog(onDismiss: () -> Unit, onSubmit: (reason: String, description: String?) -> Unit) {
    var selectedReason by remember { mutableStateOf<SellerReportReason?>(null) }
    var description by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Card(shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text("Report Seller", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                Text("Why are you reporting this seller?", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))

                SellerReportReason.values().forEach { reason ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedReason = reason }
                            .padding(vertical = 4.dp)
                    ) {
                        RadioButton(selected = selectedReason == reason, onClick = { selectedReason = reason })
                        Text(reason.label, style = MaterialTheme.typography.bodyMedium)
                    }
                }

                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Additional details (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            selectedReason?.let { onSubmit(it.key, description.takeIf { d -> d.isNotBlank() }) }
                        },
                        enabled = selectedReason != null,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) { Text("Submit Report") }
                }
            }
        }
    }
}

// ============================================================================
// BLOCK SELLER DIALOG
// ============================================================================

@Composable
fun BlockSellerDialog(sellerName: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Block, null, tint = MaterialTheme.colorScheme.error) },
        title = { Text("Block $sellerName?") },
        text = { Text("Blocked sellers cannot message you or see your activity. You can unblock them anytime.") },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) { Text("Block") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

// ============================================================================
// WRITE REVIEW DIALOG
// ============================================================================

@Composable
fun WriteReviewDialog(onDismiss: () -> Unit, onSubmit: (rating: Int, title: String?, content: String?) -> Unit) {
    var rating by remember { mutableIntStateOf(0) }
    var title by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Card(shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text("Write a Review", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))

                // Star picker
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (1..5).forEach { star ->
                        Icon(
                            if (star <= rating) Icons.Filled.Star else Icons.Outlined.StarBorder,
                            contentDescription = "$star stars",
                            tint = Color(0xFFFBBC04),
                            modifier = Modifier
                                .size(36.dp)
                                .clickable { rating = star }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Review title") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("Your experience") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 5
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onSubmit(
                                rating,
                                title.takeIf { it.isNotBlank() },
                                content.takeIf { it.isNotBlank() }
                            )
                        },
                        enabled = rating > 0
                    ) { Text("Submit") }
                }
            }
        }
    }
}

// ============================================================================
// SHARE PROFILE SHEET
// ============================================================================

@Composable
fun ShareProfileSheet(
    sellerId: String,
    shopSlug: String?,
    onDismiss: () -> Unit,
    onCopyLink: () -> Unit
) {
    val context = LocalContext.current
    val shareUrl = "https://sellora.app/seller/$sellerId"

    Dialog(onDismissRequest = onDismiss) {
        Card(shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text("Share Seller Profile", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = shareUrl,
                    onValueChange = {},
                    readOnly = true,
                    trailingIcon = {
                        IconButton(onClick = onCopyLink) {
                            Icon(Icons.Default.ContentCopy, "Copy link")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(android.content.Intent.EXTRA_TEXT, shareUrl)
                        }
                        context.startActivity(android.content.Intent.createChooser(intent, "Share via"))
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Share, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Share via …")
                }

                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
            }
        }
    }
}

// ============================================================================
// USER SETTINGS SCREEN
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserSettingsScreen(
    viewModel: SellerProfileViewModel,
    userId: String,
    token: String,
    onNavigateBack: () -> Unit
) {
    val settings by viewModel.userSettings.collectAsState()
    val toastMessage by viewModel.toastMessage.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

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
            item { SectionHeader("Notifications") }

            settings?.let { s ->
                item {
                    SettingsToggle("New Messages", Icons.Default.Message, s.notifNewMessage) { v ->
                        viewModel.updateUserSettings(token, userId, mapOf("notif_new_message" to v))
                    }
                }
                item {
                    SettingsToggle("Product Sold", Icons.Default.ShoppingBag, s.notifProductSold) { v ->
                        viewModel.updateUserSettings(token, userId, mapOf("notif_product_sold" to v))
                    }
                }
                item {
                    SettingsToggle("New Follower", Icons.Default.PersonAdd, s.notifNewFollower) { v ->
                        viewModel.updateUserSettings(token, userId, mapOf("notif_new_follower" to v))
                    }
                }
                item {
                    SettingsToggle("New Review", Icons.Default.RateReview, s.notifNewReview) { v ->
                        viewModel.updateUserSettings(token, userId, mapOf("notif_new_review" to v))
                    }
                }
                item {
                    SettingsToggle("Price Drop Alerts", Icons.Default.PriceChange, s.notifPriceDrop) { v ->
                        viewModel.updateUserSettings(token, userId, mapOf("notif_price_drop" to v))
                    }
                }
                item {
                    SettingsToggle("Order Updates", Icons.Default.LocalShipping, s.notifOrderUpdate) { v ->
                        viewModel.updateUserSettings(token, userId, mapOf("notif_order_update" to v))
                    }
                }
                item {
                    SettingsToggle("Promotions", Icons.Default.Discount, s.notifPromotions) { v ->
                        viewModel.updateUserSettings(token, userId, mapOf("notif_promotions" to v))
                    }
                }

                item { SectionHeader("Privacy") }
                item {
                    SettingsToggle("Show Online Status", Icons.Default.Circle, s.showOnlineStatus) { v ->
                        viewModel.updateUserSettings(token, userId, mapOf("show_online_status" to v))
                    }
                }
                item {
                    SettingsToggle("Show Last Active", Icons.Default.AccessTime, s.showLastActive) { v ->
                        viewModel.updateUserSettings(token, userId, mapOf("show_last_active" to v))
                    }
                }
                item {
                    SettingsToggle("Show Location", Icons.Default.LocationOn, s.showLocation) { v ->
                        viewModel.updateUserSettings(token, userId, mapOf("show_location" to v))
                    }
                }
            } ?: item {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }

            item { Spacer(Modifier.height(80.dp)) }
        }
    }
}

// ============================================================================
// HELPERS / SHARED COMPOSABLES
// ============================================================================

@Composable
fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

@Composable
fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
    )
}

@Composable
fun LabeledInfo(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
    ) {
        Icon(icon, null,
            Modifier.size(14.dp),
            tint = if (color == Color.Unspecified) MaterialTheme.colorScheme.onSurfaceVariant else color)
        Text(text,
            style = MaterialTheme.typography.bodySmall,
            color = if (color == Color.Unspecified) MaterialTheme.colorScheme.onSurfaceVariant else color)
    }
}

@Composable
fun TrustStat(value: String, label: String, icon: ImageVector, iconColor: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(20.dp), tint = iconColor)
        Text(value, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
        Text(label, style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
fun StatCell(icon: ImageVector, value: String, label: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(80.dp)
    ) {
        Icon(icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        Text(value, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
        Text(label, style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
fun PerformanceRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun RatingBar(star: Int, count: Int, total: Int) {
    val fraction = if (total > 0) count.toFloat() / total else 0f
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("$star", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(12.dp))
        Icon(Icons.Filled.Star, null, Modifier.size(12.dp), tint = Color(0xFFFBBC04))
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier
                .weight(1f)
                .height(6.dp)
                .clip(RoundedCornerShape(4.dp)),
            color = Color(0xFFFBBC04)
        )
        Text("$count", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(24.dp))
    }
}

@Composable
fun StarRow(rating: Float, size: androidx.compose.ui.unit.Dp = 16.dp) {
    Row {
        (1..5).forEach { star ->
            Icon(
                if (star <= rating) Icons.Filled.Star else Icons.Outlined.StarBorder,
                null,
                Modifier.size(size),
                tint = Color(0xFFFBBC04)
            )
        }
    }
}

@Composable
fun EmptyTabPlaceholder(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
fun SettingsToggle(label: String, icon: ImageVector, checked: Boolean, onToggle: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(label) },
        leadingContent = { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) },
        trailingContent = {
            Switch(checked = checked, onCheckedChange = onToggle)
        }
    )
}

// Extension helper (needed because Profile doesn't have isOnline / lastActiveAt in original)
val Profile.isOnline: Boolean? get() = null
val Profile.lastActiveAt: String? get() = null
val Shop.businessName: String? get() = null
val Shop.businessCategory: String? get() = null
val Shop.businessRegistrationNo: String? get() = null
val Shop.region: String? get() = null
val Shop.isVerified: Boolean? get() = null
val Shop.successfulTransactions: Int? get() = null
val Shop.yearsOnPlatform: Int? get() = null
val Shop.totalFollowers: Int? get() = null
val Shop.totalFollowing: Int? get() = null
val Shop.totalSaves: Int? get() = null
