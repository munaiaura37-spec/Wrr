package com.example.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.Category
import com.example.data.model.Chat
import com.example.data.model.Job
import com.example.data.model.Product
import com.example.viewmodel.ChatViewModel
import com.example.viewmodel.MarketplaceViewModel
import kotlinx.coroutines.launch
import java.util.Locale

// ============================================================================
// REUSABLE SKELETON LOADERS
// ============================================================================

@Composable
fun ShimmerBrush(): Brush {
    val shimmerColors = listOf(
        Color.LightGray.copy(alpha = 0.6f),
        Color.LightGray.copy(alpha = 0.2f),
        Color.LightGray.copy(alpha = 0.6f)
    )
    val transition = rememberInfiniteTransition(label = "")
    val translateAnim = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1000f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = ""
    )
    return Brush.linearGradient(
        colors = shimmerColors,
        start = Offset.Zero,
        end = Offset(x = translateAnim.value, y = translateAnim.value)
    )
}

@Composable
fun ProductCardSkeleton() {
    val brush = ShimmerBrush()
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(240.dp)
            .padding(4.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .background(brush)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.7f)
                    .height(16.dp)
                    .padding(horizontal = 12.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(brush)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.4f)
                    .height(14.dp)
                    .padding(horizontal = 12.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(brush)
            )
        }
    }
}

// ============================================================================
// 1. HOME SCREEN IMPLEMENTATION
// ============================================================================

@Composable
fun LucideShortcutItem(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    color: Color,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(8.dp)
            .width(68.dp)
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .background(color.copy(alpha = 0.12f), shape = CircleShape)
                .border(1.dp, color.copy(alpha = 0.35f), shape = CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = color,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = title,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: MarketplaceViewModel,
    onProductClick: (String) -> Unit,
    onJobClick: (String) -> Unit,
    onCategoryClick: (String) -> Unit,
    onSearchClick: () -> Unit
) {
    val categories by viewModel.categories.collectAsState()
    val products by viewModel.products.collectAsState()
    val jobs by viewModel.jobs.collectAsState()
    val homeLoading by viewModel.homeLoading.collectAsState()
    val error by viewModel.error.collectAsState()

    val currentCurrency by viewModel.currentCurrency.collectAsState()
    val currentCountry by viewModel.currentCountry.collectAsState()
    val currentCity by viewModel.currentCity.collectAsState()

    var showLocationDialog by remember { mutableStateOf(false) }
    var locationCityInput by remember { mutableStateOf(currentCity) }
    var locationCountryInput by remember { mutableStateOf(currentCountry) }

    var showCurrencyDialog by remember { mutableStateOf(false) }

    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            Column(modifier = Modifier.background(MaterialTheme.colorScheme.surface)) {
                // Geo & Location Header Area
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Location selection
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .clickable { showLocationDialog = true }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("$currentCity, $currentCountry", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                        Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(16.dp))
                    }

                    // Currency display / selector
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .clickable { showCurrencyDialog = true }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Payments, contentDescription = null, tint = Color(0xFF2E7D32), modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(currentCurrency, fontSize = 13.sp, fontWeight = FontWeight.Black)
                        Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                }

                // Search trigger bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .height(52.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .clickable { onSearchClick() }
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Search products, categories, jobs...", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f), fontSize = 14.sp)
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
        },
        modifier = Modifier.testTag("home_screen")
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(scrollState)
        ) {
            // Quick Shortcuts with beautiful Lucide-style icons
            Text(
                "Quick Shortcuts",
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp)
            )
            Text(
                "Browse curated products & local jobs instantly",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                modifier = Modifier.padding(start = 16.dp, bottom = 12.dp)
            )

            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    LucideShortcutItem(
                        title = "Electronics",
                        icon = Icons.Default.Tv,
                        color = Color(0xFF1E88E5)
                    ) {
                        onCategoryClick("electronics")
                    }
                }
                item {
                    LucideShortcutItem(
                        title = "Fashion",
                        icon = Icons.Default.ShoppingBag,
                        color = Color(0xFFE91E63)
                    ) {
                        onCategoryClick("fashion")
                    }
                }
                item {
                    LucideShortcutItem(
                        title = "Home",
                        icon = Icons.Default.Home,
                        color = Color(0xFF4CAF50)
                    ) {
                        onCategoryClick("home-garden")
                    }
                }
                item {
                    LucideShortcutItem(
                        title = "Vehicles",
                        icon = Icons.Default.DirectionsCar,
                        color = Color(0xFFFF9800)
                    ) {
                        onCategoryClick("vehicles")
                    }
                }
                item {
                    LucideShortcutItem(
                        title = "Jobs",
                        icon = Icons.Default.Work,
                        color = Color(0xFF9C27B0)
                    ) {
                        coroutineScope.launch {
                            scrollState.animateScrollTo(scrollState.maxValue)
                        }
                    }
                }
                item {
                    LucideShortcutItem(
                        title = "Services",
                        icon = Icons.Default.Build,
                        color = Color(0xFF00BCD4)
                    ) {
                        onCategoryClick("services")
                    }
                }
                item {
                    LucideShortcutItem(
                        title = "Properties",
                        icon = Icons.Default.Apartment,
                        color = Color(0xFF795548)
                    ) {
                        onCategoryClick("real-estate")
                    }
                }
                item {
                    LucideShortcutItem(
                        title = "Pets",
                        icon = Icons.Default.Pets,
                        color = Color(0xFF673AB7)
                    ) {
                        onCategoryClick("pets")
                    }
                }
            }

            Divider(modifier = Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.12f))

            // Category Slider Row
            Text(
                "Popular Categories",
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 12.dp)
            )

            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(categories) { category ->
                    CategoryItemChip(category = category, onClick = { onCategoryClick(category.slug) })
                }
            }

            // Error notifications
            error?.let {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.errorContainer)
                        .padding(12.dp)
                ) {
                    Text(text = it, color = MaterialTheme.colorScheme.onErrorContainer, fontSize = 13.sp)
                }
            }

            // Products list
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Featured Listings", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                IconButton(onClick = { viewModel.fetchHomeFeed() }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                }
            }

            if (homeLoading) {
                // Skeleton grid loading
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.height(480.dp).padding(horizontal = 12.dp),
                    userScrollEnabled = false
                ) {
                    items(4) { ProductCardSkeleton() }
                }
            } else if (products.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("No listings found of this location filter.", color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f))
                }
            } else {
                // Grid representation
                Column(modifier = Modifier.padding(horizontal = 8.dp)) {
                    val rows = products.chunked(2)
                    for (row in rows) {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            for (item in row) {
                                Box(modifier = Modifier.weight(1f)) {
                                    ProductFeedItem(
                                        product = item,
                                        viewModel = viewModel,
                                        onClick = { onProductClick(item.id) }
                                    )
                                }
                            }
                            if (row.size == 1) {
                                Box(modifier = Modifier.weight(1f)) {}
                            }
                        }
                    }
                }
            }

            // Nearby Jobs Preview Section
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f))
                    .padding(16.dp)
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Regional Opportunities", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = MaterialTheme.colorScheme.primary)
                        Text("Jobs Module", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 8.dp, vertical = 2.dp).clip(RoundedCornerShape(4.dp)))
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    
                    if (jobs.isEmpty()) {
                        Text("No vacancies posted around $currentCountry.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        jobs.take(3).forEach { job ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onJobClick(job.id) }
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(job.title, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    Text("${job.companyName} • ${job.locationCity}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(
                                    text = if (job.salaryMin != null) viewModel.formatPrice(job.salaryMin, job.currencyCode) else "Contract",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Divider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
                        }
                    }
                }
            }
        }
    }

    // Modal Location Dialog
    if (showLocationDialog) {
        AlertDialog(
            onDismissRequest = { showLocationDialog = false },
            title = { Text("Select Region/Location") },
            text = {
                Column {
                    Text("Customize your browse filters:")
                    Spacer(modifier = Modifier.height(12.dp))
                    
                    // City Input
                    OutlinedTextField(
                        value = locationCityInput,
                        onValueChange = { locationCityInput = it },
                        label = { Text("City / Region") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    var expandedCountry by remember { mutableStateOf(false) }
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { expandedCountry = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(locationCountryInput)
                            Icon(Icons.Default.ArrowDropDown, null)
                        }
                        DropdownMenu(expanded = expandedCountry, onDismissRequest = { expandedCountry = false }) {
                            viewModel.getCountryChoices().forEach { country ->
                                DropdownMenuItem(
                                    text = { Text(country) },
                                    onClick = {
                                        locationCountryInput = country
                                        expandedCountry = false
                                    }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.updateLocation(locationCountryInput, locationCityInput)
                        showLocationDialog = false
                    }
                ) {
                    Text("Apply Changes")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLocationDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Modal Currency Dialog
    if (showCurrencyDialog) {
        AlertDialog(
            onDismissRequest = { showCurrencyDialog = false },
            title = { Text("Set Display Currency") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text("Prices automatically convert based on live tables indices.", fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(12.dp))
                    
                    viewModel.getCurrencyChoices().forEach { currency ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.setPreferredCurrency(currency)
                                    showCurrencyDialog = false
                                }
                                .padding(vertical = 12.dp, horizontal = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(currency, fontWeight = FontWeight.Bold)
                            if (currentCurrency == currency) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        Divider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                    }
                }
            },
            confirmButton = {}
        )
    }
}

@Composable
fun CategoryItemChip(category: Category, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .clickable { onClick() }
            .testTag("category_chip_${category.slug}"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val icon = when (category.icon) {
                "devices" -> Icons.Default.Devices
                "directions_car" -> Icons.Default.DirectionsCar
                "home_work" -> Icons.Default.HomeWork
                "work" -> Icons.Default.Work
                "face" -> Icons.Default.Face
                "shopping_bag" -> Icons.Default.ShoppingBag
                "build" -> Icons.Default.Build
                else -> Icons.Default.Category
            }
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(category.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

@Composable
fun ProductFeedItem(
    product: Product,
    viewModel: MarketplaceViewModel,
    onClick: () -> Unit
) {
    val savedProductIds by viewModel.savedProductIds.collectAsState()
    val isSaved = savedProductIds.contains(product.id)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(4.dp)
            .clickable { onClick() }
            .testTag("product_feed_card"),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column {
            Box {
                val imageUrl = product.productImages?.firstOrNull()?.storagePath
                if (!imageUrl.isNullOrEmpty()) {
                    AsyncImage(
                        model = imageUrl,
                        contentDescription = null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(130.dp),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(130.dp)
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Image, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                }

                // Saved / Heart toggle icon
                IconButton(
                    onClick = { viewModel.toggleSave(product.id) },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(32.dp)
                        .background(Color.White.copy(alpha = 0.75f), CircleShape)
                        .testTag("save_button")
                ) {
                    Icon(
                        imageVector = if (isSaved) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = "Save Option",
                        tint = if (isSaved) Color.Red else Color.Gray,
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Region Tag
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                        .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(product.city, fontSize = 10.sp, color = Color.White, fontWeight = FontWeight.Bold)
                }
            }

            Column(modifier = Modifier.padding(8.dp)) {
                Text(
                    text = product.title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                
                Spacer(modifier = Modifier.height(2.dp))
                
                // Conversional Auto Display Value
                Text(
                    text = viewModel.formatPrice(product.priceAmount, product.currencyCode),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.primary
                )

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = "Condition: ${product.condition.replace("_", " ").replaceFirstChar { it.uppercase() }}",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}


// ============================================================================
// 2. SEARCH SCREEN IMPLEMENTATION
// ============================================================================

@Composable
fun SearchScreen(
    viewModel: MarketplaceViewModel,
    onProductClick: (String) -> Unit
) {
    var queryInput by remember { mutableStateOf("") }
    val searchResults by viewModel.searchResults.collectAsState()
    val searchLoading by viewModel.searchLoading.collectAsState()
    val categories by viewModel.categories.collectAsState()
    
    var selectedCategorySlug by remember { mutableStateOf<String?>(null) }
    var selectedCondition by remember { mutableStateOf<String?>(null) }

    var searchTab by remember { mutableStateOf(0) }
    val searchHistory by viewModel.searchHistory.collectAsState()
    val nearbyProducts by viewModel.nearbyProducts.collectAsState()
    val currentCity by viewModel.currentCity.collectAsState()
    val currentCountry by viewModel.currentCountry.collectAsState()

    LaunchedEffect(queryInput, selectedCategorySlug) {
        viewModel.search(queryInput, selectedCategorySlug)
    }

    Scaffold(
        topBar = {
            if (searchTab == 0) {
                Column(modifier = Modifier.background(MaterialTheme.colorScheme.surface)) {
                    OutlinedTextField(
                        value = queryInput,
                        onValueChange = { queryInput = it },
                        placeholder = { Text("Search listings...") },
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                        trailingIcon = {
                            if (queryInput.isNotEmpty()) {
                                IconButton(onClick = { queryInput = "" }) {
                                    Icon(Icons.Default.Clear, null)
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(16.dp)
                            .testTag("search_text_input"),
                        shape = RoundedCornerShape(12.dp),
                        colors = TextFieldDefaults.colors(
                            focusedIndicatorColor = MaterialTheme.colorScheme.primary,
                            unfocusedIndicatorColor = MaterialTheme.colorScheme.outline
                        )
                    )

                    // Category selection Chips lazy list
                    LazyRow(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item {
                            FilterChip(
                                selected = selectedCategorySlug == null,
                                onClick = { selectedCategorySlug = null },
                                label = { Text("All") }
                            )
                        }
                        items(categories) { category ->
                            FilterChip(
                                selected = selectedCategorySlug == category.slug,
                                onClick = { selectedCategorySlug = category.slug },
                                label = { Text(category.name) }
                            )
                        }
                    }
                }
            } else {
                Spacer(modifier = Modifier.statusBarsPadding())
            }
        },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 8.dp,
                modifier = Modifier.testTag("search_bottom_nav")
            ) {
                NavigationBarItem(
                    selected = searchTab == 0,
                    onClick = { searchTab = 0 },
                    icon = { Icon(Icons.Default.Category, contentDescription = "Categories") },
                    label = { Text("Categories", fontSize = 11.sp) },
                    modifier = Modifier.testTag("search_tab_categories")
                )
                NavigationBarItem(
                    selected = searchTab == 1,
                    onClick = { searchTab = 1 },
                    icon = { Icon(Icons.Default.History, contentDescription = "History") },
                    label = { Text("History", fontSize = 11.sp) },
                    modifier = Modifier.testTag("search_tab_history")
                )
                NavigationBarItem(
                    selected = searchTab == 2,
                    onClick = { searchTab = 2 },
                    icon = { Icon(Icons.Default.NearMe, contentDescription = "Nearby") },
                    label = { Text("Nearby", fontSize = 11.sp) },
                    modifier = Modifier.testTag("search_tab_nearby")
                )
            }
        },
        modifier = Modifier.testTag("search_screen")
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (searchTab) {
                0 -> {
                    // CATEGORIES & ACTIVE SEARCH
                    if (searchLoading) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)
                        ) {
                            items(4) { ProductCardSkeleton() }
                        }
                    } else if (queryInput.isEmpty() && selectedCategorySlug == null) {
                        // Empty state: Show category grid!
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp)
                        ) {
                            Text(
                                "Explore Categories",
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                            Text(
                                "Select a category to browse listings directly",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                modifier = Modifier.padding(bottom = 16.dp)
                            )
                            
                            val gridCategories = listOf(
                                Triple("Electronics", "electronics", Icons.Default.Tv),
                                Triple("Fashion", "fashion", Icons.Default.ShoppingBag),
                                Triple("Home & Garden", "home-garden", Icons.Default.Home),
                                Triple("Vehicles", "vehicles", Icons.Default.DirectionsCar),
                                Triple("Jobs", "jobs", Icons.Default.Work),
                                Triple("Services", "services", Icons.Default.Build),
                                Triple("Properties", "real-estate", Icons.Default.Apartment),
                                Triple("Pets & Hobbies", "pets", Icons.Default.Pets)
                            )
                            
                            val rows = gridCategories.chunked(2)
                            for (row in rows) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    for (item in row) {
                                        Card(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable { 
                                                    if (item.second == "jobs") {
                                                        queryInput = "job"
                                                    } else {
                                                        selectedCategorySlug = item.second 
                                                    }
                                                },
                                            colors = CardDefaults.cardColors(
                                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                                            ),
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.12f))
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(16.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(40.dp)
                                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), CircleShape),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(item.third, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                                }
                                                Spacer(modifier = Modifier.width(12.dp))
                                                Text(item.first, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else if (searchResults.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.SearchOff, null, modifier = Modifier.size(48.dp), tint = Color.Gray)
                                Spacer(modifier = Modifier.height(12.dp))
                                Text("No matching items found.", color = Color.Gray)
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp)
                        ) {
                            items(searchResults) { product ->
                                ProductFeedItem(
                                    product = product,
                                    viewModel = viewModel,
                                    onClick = { onProductClick(product.id) }
                                )
                            }
                        }
                    }
                }
                1 -> {
                    // SEARCH HISTORY
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Recent Searches",
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (searchHistory.isNotEmpty()) {
                                TextButton(onClick = { viewModel.clearSearchHistory() }) {
                                    Text("Clear All", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                        
                        Spacer(modifier = Modifier.height(12.dp))
                        
                        if (searchHistory.isEmpty()) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Default.History, null, modifier = Modifier.size(48.dp), tint = Color.Gray)
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text("No recent searches yet.", color = Color.Gray)
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(searchHistory) { query ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { 
                                                queryInput = query
                                                searchTab = 0
                                            }
                                            .padding(vertical = 12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.History, null, tint = Color.Gray, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Text(query, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                        }
                                        IconButton(
                                            onClick = { viewModel.removeSearchQuery(query) },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(Icons.Default.Close, null, tint = Color.Gray, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                    Divider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.1f))
                                }
                            }
                        }
                    }
                }
                2 -> {
                    // NEARBY SELLERS
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp)
                    ) {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f)
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.LocationOn,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        "Products Nearby",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        "Location: $currentCity, $currentCountry",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        
                        if (nearbyProducts.isEmpty()) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Default.LocationOff, null, modifier = Modifier.size(48.dp), tint = Color.Gray)
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text("No nearby products found in $currentCity.", color = Color.Gray)
                                    Text("Sellers will appear once listings are registered here.", fontSize = 12.sp, color = Color.Gray)
                                }
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(2),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(nearbyProducts) { product ->
                                    ProductFeedItem(
                                        product = product,
                                        viewModel = viewModel,
                                        onClick = { onProductClick(product.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}


// ============================================================================
// 3. CHAT LISTS SCREEN (Categorical Search Inbox)
// ============================================================================

@Composable
fun ChatListScreen(
    viewModel: ChatViewModel,
    onChatClick: (String, String) -> Unit, // Room ID , Partner Name
    onPromptSignIn: () -> Unit,
    isSignedIn: Boolean
) {
    val chats by viewModel.chats.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    
    var searchQuery by remember { mutableStateOf("") }
    var selectedTab by remember { mutableStateOf(0) } // 0: All, 1: Products, 2: Jobs, 3: Archived

    LaunchedEffect(isSignedIn) {
        if (isSignedIn) {
            viewModel.loadChats()
            viewModel.startInboxPolling()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.stopInboxPolling()
        }
    }

    Scaffold(
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text("Conversations", fontWeight = FontWeight.Black, fontSize = 28.sp, color = MaterialTheme.colorScheme.onSurface)
                
                if (isSignedIn) {
                    Spacer(modifier = Modifier.height(10.dp))
                    // Real-time Search inputs
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("chat_search_query"),
                        placeholder = { Text("Search by user, product, or company...", fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Default.Search, null, modifier = Modifier.size(18.dp)) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Close, null, modifier = Modifier.size(16.dp))
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                        )
                    )
                }
            }
        },
        modifier = Modifier.testTag("chat_list_screen")
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (!isSignedIn) {
                // Auth Prompts inside chat page
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Default.ChatBubbleOutline, null, modifier = Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.height(16.dp))
                    Text("Chat and Negotiate", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Sign in with your email to start conversations with sellers or reply to inquiries immediately.", textAlign = TextAlign.Center, color = Color.Gray, fontSize = 14.sp)
                    Spacer(modifier = Modifier.height(24.dp))
                    Button(onClick = onPromptSignIn, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(12.dp)) {
                        Text("Sign In Now", fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    // M3 Row categories tabs
                    TabRow(
                        selectedTabIndex = selectedTab,
                        divider = { Divider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.1f)) }
                    ) {
                        Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }) {
                            Box(modifier = Modifier.padding(14.dp)) { Text("All", fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Medium, fontSize = 13.sp) }
                        }
                        Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }) {
                            Box(modifier = Modifier.padding(14.dp)) { Text("Products", fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Medium, fontSize = 13.sp) }
                        }
                        Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }) {
                            Box(modifier = Modifier.padding(14.dp)) { Text("Jobs", fontWeight = if (selectedTab == 2) FontWeight.Bold else FontWeight.Medium, fontSize = 13.sp) }
                        }
                        Tab(selected = selectedTab == 3, onClick = { selectedTab = 3 }) {
                            Box(modifier = Modifier.padding(14.dp)) { Text("Archived", fontWeight = if (selectedTab == 3) FontWeight.Bold else FontWeight.Medium, fontSize = 13.sp) }
                        }
                    }

                    if (isLoading && chats.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize().weight(1f), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    } else {
                        // Filter the chat list down
                        val filteredChats = chats.filter { chat ->
                            val matchesTab = when (selectedTab) {
                                0 -> !chat.isArchived // exclude archived from general
                                1 -> chat.type == "product_inquiry" && !chat.isArchived
                                2 -> chat.type == "job_inquiry" && !chat.isArchived
                                3 -> chat.isArchived
                                else -> true
                            }
                            
                            val partnerParticipant = chat.chatParticipants?.find { !it.userId.contains("current_user") }
                            val partnerName = partnerParticipant?.profiles?.username ?: "Sellora User"
                            
                            val matchesSearch = if (searchQuery.isNotEmpty()) {
                                partnerName.contains(searchQuery, ignoreCase = true) ||
                                (chat.products?.title?.contains(searchQuery, ignoreCase = true) == true) ||
                                (chat.jobs?.title?.contains(searchQuery, ignoreCase = true) == true)
                            } else {
                                true
                            }
                            
                            matchesTab && matchesSearch
                        }

                        if (filteredChats.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .weight(1f)
                                    .padding(32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Default.Inbox, null, modifier = Modifier.size(56.dp), tint = Color.LightGray)
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text("No messages match this selection.", color = Color.Gray, fontSize = 14.sp)
                                    if (searchQuery.isNotEmpty()) {
                                        Text("Try clearing your search filters.", color = Color.Gray, fontSize = 12.sp)
                                    }
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .weight(1f)
                            ) {
                                items(filteredChats) { chat ->
                                    val partnerParticipant = chat.chatParticipants?.find { !it.userId.contains("current_user") }
                                    val partnerName = partnerParticipant?.profiles?.username ?: "Sellora User"
                                    
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onChatClick(chat.id, partnerName) }
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        // Avatar block
                                        Box(
                                            modifier = Modifier
                                                .size(52.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (chat.unreadCount > 0) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) 
                                                    else MaterialTheme.colorScheme.surfaceVariant
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                partnerName.take(1).uppercase(),
                                                fontWeight = FontWeight.Bold,
                                                color = if (chat.unreadCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontSize = 18.sp
                                            )
                                        }

                                        Spacer(modifier = Modifier.width(14.dp))

                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = partnerName,
                                                    fontWeight = if (chat.unreadCount > 0) FontWeight.ExtraBold else FontWeight.Bold,
                                                    fontSize = 15.sp,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                
                                                if (chat.isMuted) {
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Icon(Icons.Default.VolumeOff, null, tint = Color.LightGray, modifier = Modifier.size(14.dp))
                                                }
                                            }
                                            
                                            Spacer(modifier = Modifier.height(2.dp))

                                            // Latest message content preview
                                            val previewText = chat.lastMessage ?: when (chat.type) {
                                                "job_inquiry" -> "Review job application"
                                                "shop_chat" -> "Connect with vendor"
                                                else -> "Shared item listing info"
                                            }
                                            
                                            Text(
                                                text = previewText,
                                                color = if (chat.unreadCount > 0) MaterialTheme.colorScheme.onSurface else Color.Gray,
                                                fontStyle = if (chat.lastMessage == null) androidx.compose.ui.text.font.FontStyle.Italic else androidx.compose.ui.text.font.FontStyle.Normal,
                                                fontWeight = if (chat.unreadCount > 0) FontWeight.Bold else FontWeight.Medium,
                                                fontSize = 13.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )

                                            Spacer(modifier = Modifier.height(4.dp))

                                            // Subtitle reference tag badge
                                            val badgeText = when (chat.type) {
                                                "product_inquiry" -> "Product: ${chat.products?.title ?: "Listing"}"
                                                "job_inquiry" -> "Recruiting: ${chat.jobs?.title ?: "Opportunity"}"
                                                "shop_chat" -> "Shop: ${chat.shops?.shopName ?: "Vendor"}"
                                                else -> "General DM"
                                            }

                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(
                                                        when (chat.type) {
                                                            "job_inquiry" -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f)
                                                            else -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                                                        }
                                                    )
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = badgeText,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = when (chat.type) {
                                                        "job_inquiry" -> MaterialTheme.colorScheme.onTertiaryContainer
                                                        else -> MaterialTheme.colorScheme.onSecondaryContainer
                                                    },
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }

                                        // Badge count or Arrow Trail
                                        Column(horizontalAlignment = Alignment.End) {
                                            if (chat.lastMessageTime != null) {
                                                Text(chat.lastMessageTime, fontSize = 10.sp, color = Color.Gray)
                                                Spacer(modifier = Modifier.height(4.dp))
                                            }

                                            if (chat.unreadCount > 0) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(20.dp)
                                                        .clip(CircleShape)
                                                        .background(MaterialTheme.colorScheme.primary),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = chat.unreadCount.toString(),
                                                        color = Color.White,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            } else {
                                                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = Color.LightGray)
                                            }
                                        }
                                    }
                                    Divider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.08f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}


// ============================================================================
// 4. PROFILE DASHBOARD SCREEN
// ============================================================================

@Composable
fun ProfileScreen(
    viewModel: MarketplaceViewModel,
    onPromptSignIn: () -> Unit,
    onShopSettingsClick: () -> Unit,
    onSavedItemsClick: () -> Unit,
    onLogoutClick: () -> Unit,
    profile: com.example.data.model.Profile?
) {
    var activeTab by remember { mutableStateOf(0) } // 0: Dashboard/Achievements, 1: Wallet & Promo, 2: Referrals Pro

    // Observe all reward/referral structures
    val achievements by viewModel.userAchievements.collectAsState()
    val referralCode by viewModel.userReferralCode.collectAsState()
    val referrals by viewModel.userReferrals.collectAsState()
    val wallet by viewModel.userWallet.collectAsState()
    val transactions by viewModel.userTransactions.collectAsState()
    val errorMsg by viewModel.error.collectAsState()
    val successMsg by viewModel.success.collectAsState()

    val currentCurrency by viewModel.currentCurrency.collectAsState()
    val currentCountry by viewModel.currentCountry.collectAsState()

    // Email Invite Inputs
    var inviteEmailInput by remember { mutableStateOf("") }
    // Promo input Code
    var promoInput by remember { mutableStateOf("") }

    // Dialog sheets
    var showEditProfileDialog by remember { mutableStateOf(false) }
    var editUsername by remember { mutableStateOf("") }
    var editFullName by remember { mutableStateOf("") }
    var editBio by remember { mutableStateOf("") }
    var editAvatarUrl by remember { mutableStateOf("") }

    // Initialize state on load
    LaunchedEffect(profile?.id) {
        profile?.id?.let { uid ->
            viewModel.loadRewardsAndReferrals(uid)
            editUsername = profile.username ?: ""
            editFullName = profile.fullName ?: ""
            editBio = profile.bio ?: ""
            editAvatarUrl = profile.avatarUrl ?: ""
        }
    }

    // Dismiss snackbar alert/messages on view change
    LaunchedEffect(successMsg, errorMsg) {
        if (successMsg != null || errorMsg != null) {
            kotlinx.coroutines.delay(4000)
            viewModel.clearMessages()
        }
    }

    Scaffold(
        topBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Account Hub", fontWeight = FontWeight.Black, fontSize = 26.sp, letterSpacing = (-0.5).sp)
                    if (profile != null) {
                        IconButton(
                            onClick = { showEditProfileDialog = true },
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit Profile Info", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        },
        modifier = Modifier.testTag("profile_screen")
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
        ) {
            // Toast Alerts
            if (successMsg != null) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFE8F5E9), contentColor = Color(0xFF2E7D32)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CheckCircle, null, modifier = Modifier.size(20.dp), tint = Color(0xFF2E7D32))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(successMsg!!, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            if (errorMsg != null) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Warning, null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.error)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(errorMsg!!, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (profile == null) {
                // Guest Prompt Screen
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.AccountCircle, null, modifier = Modifier.size(44.dp), tint = MaterialTheme.colorScheme.primary)
                            }
                            Spacer(modifier = Modifier.height(16.dp))
                            Text("Welcome to Sellora", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                "Create or check in to your registered account to begin posting items, comments, reporting items, and chatting with buyers/sellers.",
                                textAlign = TextAlign.Center,
                                fontSize = 13.sp,
                                color = Color.Gray,
                                style = androidx.compose.ui.text.TextStyle(lineHeight = 18.sp)
                            )
                            Spacer(modifier = Modifier.height(24.dp))
                            Button(
                                onClick = onPromptSignIn,
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Sign In / Create Account", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            } else {
                // AUTHENTICATED PROFILE HOME PANEL
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                    
                    // CARD 1: Passport details (Header)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!profile.avatarUrl.isNullOrEmpty()) {
                            AsyncImage(
                                model = profile.avatarUrl,
                                contentDescription = "Profile Photo",
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(CircleShape)
                                    .background(Color.LightGray),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    (profile.username ?: profile.email).take(1).uppercase(),
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    fontSize = 28.sp
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(16.dp))

                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = profile.fullName ?: profile.username ?: profile.email.substringBefore("@"),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 19.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                if (profile.isEmailVerified) {
                                    Icon(Icons.Default.Verified, "Verified User", tint = Color(0xFF2E7D32), modifier = Modifier.size(16.dp))
                                }
                            }
                            Text(
                                text = profile.email,
                                fontSize = 13.sp,
                                color = Color.Gray
                            )
                            Spacer(modifier = Modifier.height(6.dp))

                            // Role badges
                            Row {
                                if (profile.isSeller) {
                                    RoleBadge("Shop Owner", Color(0xFFFFECE0), Color(0xFFE65100))
                                } else {
                                    RoleBadge("Buyer", Color(0xFFE8F5E9), Color(0xFF2E7D32))
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                RoleBadge("Client Pro", Color(0xFFE3F2FD), Color(0xFF1565C0))
                            }
                        }
                    }

                    if (!profile.bio.isNullOrBlank()) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                        ) {
                            Text(
                                profile.bio,
                                fontSize = 12.sp,
                                color = Color.DarkGray,
                                fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // CARD 2: Progress Tracker calculation on user checklist
                    // Calculate dynamic completion score
                    val trackingScore = remember(profile, achievements) {
                        var score = 20 // 20% for registration
                        if (!profile.avatarUrl.isNullOrEmpty()) score += 15
                        if (profile.isEmailVerified) score += 15
                        if (!profile.bio.isNullOrBlank()) score += 15
                        if (profile.isSeller) score += 15
                        if (achievements.any { it.achievementKey == "first_post" && it.unlocked }) score += 20
                        score.coerceAtMost(100)
                    }

                    Card(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.TaskAlt, null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Profile Setup Complete", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                }
                                Text("$trackingScore%", fontWeight = FontWeight.Black, fontSize = 15.sp, color = MaterialTheme.colorScheme.primary)
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            LinearProgressIndicator(
                                progress = { trackingScore / 100f },
                                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            
                            // Remaining list
                            val remainingDetails = mutableListOf<String>()
                            if (profile.avatarUrl.isNullOrEmpty()) remainingDetails.add("Add a profile photo")
                            if (!profile.isEmailVerified) remainingDetails.add("Verify email address")
                            if (profile.bio.isNullOrBlank()) remainingDetails.add("Add a personal bio story")
                            if (!profile.isSeller) remainingDetails.add("Setup shop profile")
                            if (achievements.none { it.achievementKey == "first_post" && it.unlocked }) remainingDetails.add("Post your first marketplace item")

                            if (remainingDetails.isNotEmpty()) {
                                Text(
                                    "Next Steps: ${remainingDetails.take(2).joinToString(", ")}",
                                    fontSize = 11.sp,
                                    color = Color.Gray,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else {
                                Text("🎉 Congratulations, your Sellora Profile Hub is completely optimized!", fontSize = 11.sp, color = Color(0xFF2E7D32), fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // SECTION 3: Tab Selector Layout switching
                    ScrollableTabRow(
                        selectedTabIndex = activeTab,
                        edgePadding = 0.dp,
                        containerColor = Color.Transparent,
                        divider = {},
                        indicator = { tabPositions ->
                            if (activeTab < tabPositions.size) {
                                TabRowDefaults.SecondaryIndicator(
                                    modifier = Modifier.tabIndicatorOffset(tabPositions[activeTab]),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    ) {
                        Tab(
                            selected = activeTab == 0,
                            onClick = { activeTab = 0 },
                            text = { Text("Dashboard", fontWeight = FontWeight.Bold, fontSize = 14.sp) }
                        )
                        Tab(
                            selected = activeTab == 1,
                            onClick = { activeTab = 1 },
                            text = { Text("Wallet & Promos", fontWeight = FontWeight.Bold, fontSize = 14.sp) }
                        )
                        Tab(
                            selected = activeTab == 2,
                            onClick = { activeTab = 2 },
                            text = { Text("Referrals Pro", fontWeight = FontWeight.Bold, fontSize = 14.sp) }
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // SECTION 4: Rendering correct tab content
                    when (activeTab) {
                        0 -> {
                            // TAB 0: DASHBOARD & ACHIEVEMENTS PANEL
                            Text("My Activity Shortcuts", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(bottom = 8.dp))
                            
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                ShortcutCard(
                                    title = if (profile.isSeller) "Shop Manager" else "Start My Shop",
                                    icon = Icons.Default.Storefront,
                                    desc = "Manage items",
                                    modifier = Modifier.weight(1f),
                                    onClick = onShopSettingsClick
                                )
                                ShortcutCard(
                                    title = "Saves / Favorites",
                                    icon = Icons.Default.Favorite,
                                    desc = "Saved listings",
                                    modifier = Modifier.weight(1f),
                                    onClick = onSavedItemsClick
                                )
                            }

                            Spacer(modifier = Modifier.height(20.dp))

                            Text("My Achievement Milestones", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(bottom = 4.dp))
                            Text("Unlock accomplishments to earn store reward boosts and credit perks.", fontSize = 11.sp, color = Color.Gray, modifier = Modifier.padding(bottom = 12.dp))

                            if (achievements.isEmpty()) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
                            } else {
                                achievements.forEach { ach ->
                                    AchievementRowItem(ach)
                                }
                            }

                            Spacer(modifier = Modifier.height(16.dp))
                            Divider(modifier = Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
                            RegionalSettingsSection(profile, viewModel, currentCountry, currentCurrency)
                        }

                        1 -> {
                            // TAB 1: WALLET & PROMO CODES
                            WalletEmeraldCard(wallet)

                            Spacer(modifier = Modifier.height(16.dp))

                            Text("Apply Store Promo Code", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text("Enter a promotional code to claim your rewards or boosting credits.", fontSize = 11.sp, color = Color.Gray)
                            Spacer(modifier = Modifier.height(8.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth().height(56.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = promoInput,
                                    onValueChange = { promoInput = it },
                                    placeholder = { Text("E.g., BOOSTNEW", fontSize = 13.sp) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                                        unfocusedBorderColor = MaterialTheme.colorScheme.outline
                                    ),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Button(
                                    onClick = {
                                        viewModel.redeemPromo(promoInput)
                                        promoInput = ""
                                    },
                                    modifier = Modifier.fillMaxHeight(),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                                ) {
                                    Text("Redeem", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                            }

                            Spacer(modifier = Modifier.height(20.dp))

                            Text("Reward Credit Ledger", fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(bottom = 8.dp))
                            if (transactions.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("No reward transactions logged yet.", color = Color.LightGray, fontSize = 13.sp)
                                }
                            } else {
                                transactions.sortedByDescending { it.createdAt }.forEach { tx ->
                                    TransactionItem(tx)
                                }
                            }
                        }

                        2 -> {
                            // TAB 2: REFERRALS PRO PANEL
                            Text("My Referral Credentials", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text("Share this unique code to start collecting qualified signups.", fontSize = 11.sp, color = Color.Gray)
                            Spacer(modifier = Modifier.height(10.dp))

                            val uniqueCode = referralCode?.code ?: "SELLORA-MEMBER"
                            val clipboardManager = androidx.compose.ui.platform.LocalClipboardManager.current
                            
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(16.dp).fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text("SHARE CODE", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, fontSize = 9.sp, letterSpacing = 1.sp)
                                        Text(uniqueCode, fontWeight = FontWeight.Black, fontSize = 18.sp)
                                    }
                                    Button(
                                        onClick = {
                                            clipboardManager.setText(androidx.compose.ui.text.AnnotatedString(uniqueCode))
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                                    ) {
                                        Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Copy Team Link", fontSize = 12.sp)
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(20.dp))

                            Text("Invite Friends by Email", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text("Send invitations to friends to start their seller shop or place listings.", fontSize = 11.sp, color = Color.Gray)
                            Spacer(modifier = Modifier.height(8.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth().height(56.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = inviteEmailInput,
                                    onValueChange = { inviteEmailInput = it },
                                    placeholder = { Text("E.g., friend@email.com", fontSize = 13.sp) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                                        unfocusedBorderColor = MaterialTheme.colorScheme.outline
                                    ),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Button(
                                    onClick = {
                                        viewModel.inviteFriend(inviteEmailInput)
                                        inviteEmailInput = ""
                                    },
                                    modifier = Modifier.fillMaxHeight(),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                                ) {
                                    Text("Invite", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                            }

                            Spacer(modifier = Modifier.height(24.dp))

                            // PROGRESS METER FOR MILSTONE UNLOCK: 20 REFERRALS FOR FREE BOOST
                            val progressCount = referrals.count { it.status == "registered" || it.status == "qualified" || it.status == "rewarded" }
                            Card(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                colors = CardDefaults.cardColors(containerColor = Color(0xFFF9FBE7)),
                                border = BorderStroke(1.dp, Color(0xFFCDDC39).copy(alpha = 0.5f)),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text("RECRUITMENT PROGRESS", fontWeight = FontWeight.Bold, color = Color(0xFF558B2F), fontSize = 10.sp)
                                            Text("Refer 20 Friends Milestone", fontWeight = FontWeight.Black, fontSize = 14.sp)
                                        }
                                        Text("$progressCount / 20 Registered", fontWeight = FontWeight.Black, fontSize = 13.sp, color = Color(0xFF2E7D32))
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    LinearProgressIndicator(
                                        progress = { (progressCount / 20f).coerceAtMost(1f) },
                                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                                        color = Color(0xFF8BC34A),
                                        trackColor = Color(0xFFDCEDC8)
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text("Reward Milestone: Unlocks 1 Free Listing Boost when reached!", fontSize = 11.sp, color = Color.Gray)
                                }
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            Text("Team Signups Status (${referrals.size})", fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(bottom = 8.dp))
                            if (referrals.isEmpty()) {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("No referral invitations sent yet.", color = Color.LightGray, fontSize = 13.sp)
                                }
                            } else {
                                referrals.forEach { ref ->
                                    ReferralStatusRowItem(ref)
                                }
                            }
                        }
                    }

                    Divider(modifier = Modifier.padding(vertical = 24.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))

                    // Log out Button
                    Button(
                        onClick = onLogoutClick,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Logout, null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Log Out Securely", fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(32.dp))
                }
            }
        }
    }

    // Modal Edit Profile Details dialog
    if (showEditProfileDialog) {
        AlertDialog(
            onDismissRequest = { showEditProfileDialog = false },
            title = { Text("Account Management", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("Modify your public display identity card.", fontSize = 12.sp, color = Color.Gray, modifier = Modifier.padding(bottom = 12.dp))
                    OutlinedTextField(
                        value = editUsername,
                        onValueChange = { editUsername = it },
                        label = { Text("Niche Username") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = editFullName,
                        onValueChange = { editFullName = it },
                        label = { Text("Full Legal Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = editAvatarUrl,
                        onValueChange = { editAvatarUrl = it },
                        label = { Text("Avatar Photo URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = editBio,
                        onValueChange = { editBio = it },
                        label = { Text("Seller Bio / About Me") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.updateProfileInfo(editUsername, editFullName, editBio, editAvatarUrl)
                    showEditProfileDialog = false
                }) {
                    Text("Save Changes")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditProfileDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun RoleBadge(text: String, containerColor: Color, contentColor: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(containerColor)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = contentColor)
    }
}

@Composable
fun ShortcutCard(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Card(
        modifier = modifier.clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, modifier = Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text(desc, fontSize = 10.sp, color = Color.Gray)
            }
        }
    }
}

@Composable
fun AchievementRowItem(ach: com.example.data.model.UserAchievement) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (ach.unlocked) Color(0xFFF1F8E9) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
        ),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (ach.unlocked) Color(0xFF8BC34A) else Color.LightGray),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (ach.unlocked) Icons.Default.EmojiEvents else Icons.Default.Lock,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = ach.title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = if (ach.unlocked) Color(0xFF33691E) else Color.Unspecified
                )
                Text(ach.description, fontSize = 11.sp, color = Color.Gray, modifier = Modifier.padding(top = 2.dp))
                if (ach.progressTarget != null && ach.progressTarget!! > 1) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Progress: ${ach.progressCurrent} / ${ach.progressTarget}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
            }
            if (ach.unlocked) {
                RoleBadge("Unlocked", Color(0xFFDCEDC8), Color(0xFF33691E))
            } else {
                RoleBadge("Locked", Color.Transparent, Color.Gray)
            }
        }
    }
}

@Composable
fun TransactionItem(tx: com.example.data.model.RewardTransaction) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)),
        shape = RoundedCornerShape(10.dp)
    ) {
        Row(
            modifier = Modifier.padding(12.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(
                    imageVector = when {
                        tx.amount > 0 -> Icons.Default.AddCircle
                        else -> Icons.Default.RemoveCircle
                    },
                    contentDescription = null,
                    tint = if (tx.amount > 0) Color(0xFF2E7D32) else Color(0xFFC62828),
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(tx.description ?: "Transaction record", fontWeight = FontWeight.Medium, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Source: ${tx.sourceType.uppercase()}", fontSize = 9.sp, color = Color.Gray)
                }
            }
            Text(
                text = "${if (tx.amount > 0) "+" else ""}${tx.amount.toInt()} credits",
                fontWeight = FontWeight.Black,
                fontSize = 13.sp,
                color = if (tx.amount > 0) Color(0xFF2E7D32) else Color(0xFFC62828)
            )
        }
    }
}

@Composable
fun ReferralStatusRowItem(ref: com.example.data.model.Referral) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f))
    ) {
        Row(
            modifier = Modifier.padding(12.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.MailOutline, null, tint = Color.Gray, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(ref.inviteeEmail, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Text("Invited through code: ${ref.referralCode ?: "Direct"}", fontSize = 10.sp, color = Color.LightGray)
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(
                        when (ref.status) {
                            "registered", "qualified" -> Color(0xFFE8F5E9)
                            "rewarded" -> Color(0xFFFFF9C4)
                            else -> Color(0xFFECEFF1)
                        }
                    )
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = ref.status.uppercase(),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Black,
                    color = when (ref.status) {
                        "registered", "qualified" -> Color(0xFF2E7D32)
                        "rewarded" -> Color(0xFFF57F17)
                        else -> Color(0xFF37474F)
                    }
                )
            }
        }
    }
}

@Composable
fun WalletEmeraldCard(wallet: com.example.data.model.RewardWallet?) {
    val boostCount = wallet?.boostCredits ?: 0
    val featuredCount = wallet?.featuredListingCredits ?: 0
    val promoBalance = wallet?.promoCreditBalance ?: 0.0

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1B5E20)), // Rich forest emerald
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AccountBalanceWallet, null, tint = Color(0xFF81C784), modifier = Modifier.size(22.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Store Premium Wallet", color = Color(0xFFC8E6C9), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFFFFB300))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text("PLATINUM CLUB", color = Color.Black, fontSize = 9.sp, fontWeight = FontWeight.Black)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("BOOST CREDITS", color = Color(0xFFA5D6A7), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Text("$boostCount", color = Color.White, fontWeight = FontWeight.Black, fontSize = 32.sp)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("FEATURED REFS", color = Color(0xFFA5D6A7), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Text("$featuredCount", color = Color.White, fontWeight = FontWeight.Black, fontSize = 32.sp)
                }
                Column(modifier = Modifier.weight(1.2f)) {
                    Text("PROMO DISCOUNT", color = Color(0xFFA5D6A7), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Text("$${"%.2f".format(promoBalance)}", color = Color.White, fontWeight = FontWeight.Black, fontSize = 32.sp)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Divider(color = Color.White.copy(alpha = 0.2f))
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                "Spend boosts inside item controls to elevate listing visibility above normal categories.",
                color = Color(0xFFC8E6C9),
                fontSize = 11.sp,
                style = androidx.compose.ui.text.TextStyle(lineHeight = 16.sp)
            )
        }
    }
}

@Composable
fun RegionalSettingsSection(
    profile: com.example.data.model.Profile,
    viewModel: MarketplaceViewModel,
    selectedCountry: String,
    selectedCurrency: String
) {
    var showCountryMenu by remember { mutableStateOf(false) }
    var showCurrencyMenu by remember { mutableStateOf(false) }

    Text("Regional Configuration", fontSize = 12.sp, color = Color.Gray, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth())
    Spacer(modifier = Modifier.height(8.dp))

    // Country Row Selector
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { showCountryMenu = true }
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Language, null, tint = Color.Gray, modifier = Modifier.size(24.dp))
            Spacer(modifier = Modifier.width(16.dp))
            Text("Country / Residence")
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(selectedCountry, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
            Icon(Icons.Default.ArrowDropDown, null, tint = Color.LightGray)
        }
    }
    
    // Country Dropdown
    DropdownMenu(expanded = showCountryMenu, onDismissRequest = { showCountryMenu = false }) {
        viewModel.getCountryChoices().forEach { country ->
            DropdownMenuItem(
                text = { Text(country) },
                onClick = {
                    viewModel.updateLocation(country, profile.city ?: "San Francisco")
                    showCountryMenu = false
                }
            )
        }
    }

    Divider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.1f))

    // Currency Row Selector
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { showCurrencyMenu = true }
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Payment, null, tint = Color.Gray, modifier = Modifier.size(24.dp))
            Spacer(modifier = Modifier.width(16.dp))
            Text("Preferred Trade Currency")
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(selectedCurrency, fontWeight = FontWeight.Bold, color = Color(0xFF2E7D32), fontSize = 13.sp)
            Icon(Icons.Default.ArrowDropDown, null, tint = Color.LightGray)
        }
    }

    // Currency Dropdown
    DropdownMenu(expanded = showCurrencyMenu, onDismissRequest = { showCurrencyMenu = false }) {
        viewModel.getCurrencyChoices().forEach { curr ->
            DropdownMenuItem(
                text = { Text(curr) },
                onClick = {
                    viewModel.setPreferredCurrency(curr)
                    showCurrencyMenu = false
                }
            )
        }
    }

    Divider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
}
