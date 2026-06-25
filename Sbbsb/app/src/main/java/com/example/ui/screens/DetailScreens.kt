package com.example.ui.screens

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.Product
import com.example.data.model.ProductComment
import com.example.viewmodel.ChatViewModel
import com.example.viewmodel.MarketplaceViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductDetailsScreen(
    productId: String,
    viewModel: MarketplaceViewModel,
    chatViewModel: ChatViewModel,
    onBackClick: () -> Unit,
    onSellerShopClick: (String) -> Unit, // Owner ID
    onChatNavigate: (String, String) -> Unit, // Chat ID , Partner Name
    isSignedIn: Boolean
) {
    val selectedProduct by viewModel.selectedProduct.collectAsState()
    val activeComments by viewModel.activeComments.collectAsState()
    val detailLoading by viewModel.detailLoading.collectAsState()
    val savedProductIds by viewModel.savedProductIds.collectAsState()
    val error by viewModel.error.collectAsState()
    val success by viewModel.success.collectAsState()

    var commentText by remember { mutableStateOf("") }
    var showReportDialog by remember { mutableStateOf(false) }

    LaunchedEffect(productId) {
        viewModel.loadProductDetails(productId)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Product Details", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    // Save toggle
                    IconButton(onClick = { viewModel.toggleSave(productId) }) {
                        val isSaved = savedProductIds.contains(productId)
                        Icon(
                            imageVector = if (isSaved) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = null,
                            tint = if (isSaved) Color.Red else MaterialTheme.colorScheme.onSurface
                        )
                    }

                    // Report button
                    IconButton(onClick = { showReportDialog = true }) {
                        Icon(Icons.Default.Report, contentDescription = "Report", tint = MaterialTheme.colorScheme.error)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        modifier = Modifier.testTag("product_details_screen")
    ) { innerPadding ->
        if (detailLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (selectedProduct == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Search listing item could not be retrieved from the database.")
            }
        } else {
            val product = selectedProduct!!
            val isSaved = savedProductIds.contains(product.id)
            val sellerName = product.profiles?.username ?: product.profiles?.email?.substringBefore("@") ?: "Verified Seller"

            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 72.dp) // Leave padding for the sticky CTA at the bottom
                ) {
                    // Image banner
                    val imageUrl = product.productImages?.firstOrNull()?.storagePath
                    if (!imageUrl.isNullOrEmpty()) {
                        AsyncImage(
                            model = imageUrl,
                            contentDescription = null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp)
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Image, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(64.dp))
                        }
                    }

                    // Main info
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = product.title,
                            fontWeight = FontWeight.Bold,
                            fontSize = 24.sp,
                            lineHeight = 30.sp,
                            modifier = Modifier.testTag("product_details_title")
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                // Dynamic local currency displayed
                                Text(
                                    text = viewModel.formatPrice(product.priceAmount, product.currencyCode),
                                    fontWeight = FontWeight.Black,
                                    fontSize = 26.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.testTag("product_details_price")
                                )
                                // Indicating base billing
                                if (product.currencyCode != viewModel.currentCurrency.value) {
                                    Text(
                                        "Original: ${product.priceAmount} ${product.currencyCode}",
                                        fontSize = 12.sp,
                                        color = Color.Gray,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }

                            // Condition Badge
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = product.condition.replace("_", " ").uppercase(),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }

                        Divider(modifier = Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                        // Regional Geo information
                        Text("Listing Details", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Spacer(modifier = Modifier.height(8.dp))
                        
                        DetailRow(icon = Icons.Default.PinDrop, label = "Region location", value = "${product.city}, ${product.countryName}")
                        DetailRow(icon = Icons.Default.Category, label = "Classification", value = "Marketplace Listing")
                        DetailRow(icon = Icons.Default.HourglassEmpty, label = "Stock units available", value = "${product.quantity} unit(s)")

                        Divider(modifier = Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                        // Description
                        Text("Seller Description", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = product.description ?: "No description provided.",
                            fontSize = 15.sp,
                            lineHeight = 22.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                        )

                        Divider(modifier = Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                        // Seller/Vendor profile quick panel
                        Text("Seller Profile", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Spacer(modifier = Modifier.height(10.dp))
                        
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSellerShopClick(product.sellerId) },
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(sellerName.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold)
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(sellerName, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                    Text("Joined Sellora", fontSize = 11.sp, color = Color.Gray)
                                }
                                Text("Visit Shop", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        Divider(modifier = Modifier.padding(vertical = 24.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                        // Comments Area
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Q&A Comments (${activeComments.size})", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        }

                        if (!product.commentsEnabled) {
                            Text("Comments are disabled for this product listing.", color = Color.Gray, fontSize = 13.sp)
                        } else {
                            // Leave Comment text block
                            if (isSignedIn) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = commentText,
                                        onValueChange = { commentText = it },
                                        placeholder = { Text("Ask seller a public question...") },
                                        modifier = Modifier.weight(1f).testTag("comment_input"),
                                        shape = RoundedCornerShape(20.dp),
                                        trailingIcon = {
                                            IconButton(
                                                onClick = {
                                                    viewModel.postComment(product.id, commentText)
                                                    commentText = ""
                                                }
                                            ) {
                                                Icon(Icons.AutoMirrored.Filled.Send, null, tint = MaterialTheme.colorScheme.primary)
                                            }
                                        }
                                    )
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.1f))
                                        .padding(12.dp)
                                ) {
                                    Text(
                                        "Please sign in/register to ask questions about the product qualities.",
                                        color = MaterialTheme.colorScheme.primary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                Spacer(modifier = Modifier.height(16.dp))
                            }

                            if (activeComments.isEmpty()) {
                                Text("No public questions posted on this product yet.", fontSize = 13.sp, color = Color.Gray, modifier = Modifier.padding(vertical = 8.dp))
                            } else {
                                activeComments.forEach { comment ->
                                    val authName = comment.profiles?.username ?: comment.profiles?.email?.substringBefore("@") ?: "Sellora Buyer"
                                    Column(modifier = Modifier.padding(bottom = 12.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(authName, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                                            Text(comment.createdAt, fontSize = 10.sp, color = Color.Gray)
                                        }
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(comment.content, fontSize = 14.sp)
                                        Divider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.08f), modifier = Modifier.padding(top = 8.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                // Sticky Contact CTA banner at the button
                Card(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(68.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                    shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Listing Price", fontSize = 11.sp, color = Color.Gray, fontWeight = FontWeight.Bold)
                            Text(viewModel.formatPrice(product.priceAmount, product.currencyCode), fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = MaterialTheme.colorScheme.primary)
                        }

                        Button(
                            onClick = {
                                if (!isSignedIn) {
                                    viewModel.loadProductDetails(product.id) // Reload/trigger login popups context
                                } else {
                                    chatViewModel.startChatWithSeller(product.id, product.sellerId) { roomId ->
                                        onChatNavigate(roomId, sellerName)
                                    }
                                }
                            },
                            modifier = Modifier
                                .width(180.dp)
                                .height(44.dp)
                                .testTag("start_chat_button"),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                        ) {
                            Icon(Icons.Default.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Chat with Seller", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
    }

    // Modal Report UI Dialog box
    if (showReportDialog) {
        var reportReason by remember { mutableStateOf("scam_fraud") }
        var reportDetails by remember { mutableStateOf("") }
        var expandedDropdown by remember { mutableStateOf(false) }

        val reportReasonsMap = mapOf(
            "scam_fraud" to "Scam or Fraudulent Listing",
            "prohibited" to "Prohibited/Illegal Item",
            "spam" to "Spam/Duplicate Postings",
            "misleading" to "Misleading description details",
            "abusive" to "Harassment or Abusive content",
            "other" to "Other Reason"
        )

        AlertDialog(
            onDismissRequest = { showReportDialog = false },
            title = { Text("Report Product Listing") },
            text = {
                Column {
                    Text("Select report category classification:")
                    Spacer(modifier = Modifier.height(12.dp))

                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { expandedDropdown = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(reportReasonsMap[reportReason] ?: "Select Reason")
                            Icon(Icons.Default.ArrowDropDown, null)
                        }
                        DropdownMenu(expanded = expandedDropdown, onDismissRequest = { expandedDropdown = false }) {
                            reportReasonsMap.forEach { (key, value) ->
                                DropdownMenuItem(
                                    text = { Text(value) },
                                    onClick = {
                                        reportReason = key
                                        expandedDropdown = false
                                    }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = reportDetails,
                        onValueChange = { reportDetails = it },
                        placeholder = { Text("Explain why this listing is being flagged...") },
                        modifier = Modifier.fillMaxWidth().height(100.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.submitReport(productId, reportReason, reportDetails)
                        showReportDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Submit Flag Report")
                }
            },
            dismissButton = {
                TextButton(onClick = { showReportDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun DetailRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, modifier = Modifier.size(16.dp), tint = Color.Gray)
        Spacer(modifier = Modifier.width(8.dp))
        Text("$label: ", fontSize = 13.sp, color = Color.Gray)
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}


// ============================================================================
// SELLER / SHOP VENDOR PROFILE SCREEN
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SellerShopScreen(
    ownerId: String,
    viewModel: MarketplaceViewModel,
    onProductClick: (String) -> Unit,
    onBackClick: () -> Unit
) {
    val activeShop by viewModel.activeShop.collectAsState()
    val activeSellerProducts by viewModel.activeSellerProducts.collectAsState()
    val detailLoading by viewModel.detailLoading.collectAsState()
    val currentProfile by viewModel.currentProfile.collectAsState()
    val wallet by viewModel.userWallet.collectAsState()

    val isOwnShop = currentProfile?.id == ownerId

    LaunchedEffect(ownerId) {
        viewModel.loadSellerShopAndProducts(ownerId)
        if (isOwnShop) {
            viewModel.loadRewardsAndReferrals(ownerId)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(activeShop?.shopName ?: "Vendor Shop") },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        if (detailLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
            ) {
                // Header details
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                (activeShop?.shopName ?: "V").take(1).uppercase(),
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 28.sp
                            )
                        }
                    }
                }

                if (isOwnShop) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFE8F5E9)),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF8BC34A)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Bolt, "Premium Boosts", tint = Color(0xFF2E7D32))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Vendor Promotion Hub", fontWeight = FontWeight.Bold, color = Color(0xFF2E7D32))
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                "Unlock ultimate listing visibility! You have ${wallet?.boostCredits ?: 0} Free Boost credits in your rewards wallet. Select any item below to spend 1 credit and instantly sponsor its rank.",
                                fontSize = 12.sp,
                                color = Color.DarkGray
                            )
                        }
                    }
                }

                Column(modifier = Modifier.padding(16.dp)) {
                    Text(activeShop?.shopName ?: "Sellora Verified Merchant", fontWeight = FontWeight.Bold, fontSize = 22.sp)
                    Text("Location: ${activeShop?.city ?: "Global Merchant"}", color = Color.Gray, fontSize = 12.sp)
                    
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(activeShop?.description ?: "Welcome to our shop on Sellora. Buy with borderless confidence.", fontSize = 14.sp)

                    Divider(modifier = Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                    Text("Active Listings (${activeSellerProducts.size})", fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(bottom = 12.dp))

                    if (activeSellerProducts.isEmpty()) {
                        Text("This shop has currently no products listed model active.", color = Color.Gray, fontSize = 13.sp)
                    } else {
                        // Card row renderings
                        val rows = activeSellerProducts.chunked(2)
                        for (row in rows) {
                            Row(modifier = Modifier.fillMaxWidth()) {
                                for (item in row) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            ProductFeedItem(
                                                product = item,
                                                viewModel = viewModel,
                                                onClick = { onProductClick(item.id) }
                                            )
                                            if (isOwnShop) {
                                                Button(
                                                    onClick = {
                                                        viewModel.boostListing(item.id) { _ -> }
                                                    },
                                                    shape = RoundedCornerShape(8.dp),
                                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32)),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                                ) {
                                                    Icon(Icons.Default.Bolt, null, modifier = Modifier.size(14.dp))
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text("Boost Item", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                    }
                                }
                                if (row.size == 1) {
                                    Box(modifier = Modifier.weight(1f)) {}
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
