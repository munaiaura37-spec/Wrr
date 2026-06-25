package com.example.ui.screens

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.viewmodel.MarketplaceViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PostHubScreen(
    viewModel: MarketplaceViewModel,
    onPromptSignIn: () -> Unit,
    isSignedIn: Boolean,
    profile: com.example.data.model.Profile?
) {
    if (!isSignedIn) {
        // Guest blocker
        Scaffold(
            modifier = Modifier.testTag("post_hub_screen")
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Default.AddBox, null, modifier = Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.height(16.dp))
                Text("Publish to Sellora", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Spacer(modifier = Modifier.height(8.dp))
                Text("Signed-in merchants can publish physical products, list properties, or post regional vacancies countrywide.", textAlign = TextAlign.Center, color = Color.Gray, fontSize = 14.sp)
                Spacer(modifier = Modifier.height(24.dp))
                Button(onClick = onPromptSignIn, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(12.dp)) {
                    Text("Sign In to Create Posting", fontWeight = FontWeight.Bold)
                }
            }
        }
    } else {
        // Post hub choices
        var currentTab by remember { mutableStateOf(0) } // 0 = Product, 1 = Job Opening, 2 = Shop configuration
        val scrollState = rememberScrollState()

        val successMessage by viewModel.success.collectAsState()
        val errorMessage by viewModel.error.collectAsState()
        val isSubmitting by viewModel.isSubmitting.collectAsState()

        Scaffold(
            topBar = {
                Column(modifier = Modifier.background(MaterialTheme.colorScheme.surface)) {
                    Box(modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text("Create Posting", fontWeight = FontWeight.Black, fontSize = 28.sp)
                    }

                    // Tabs row
                    TabRow(selectedTabIndex = currentTab) {
                        Tab(selected = currentTab == 0, onClick = { currentTab = 0 }) {
                            Text("Product", modifier = Modifier.padding(14.dp), fontWeight = FontWeight.Bold)
                        }
                        Tab(selected = currentTab == 1, onClick = { currentTab = 1 }) {
                            Text("Job Opening", modifier = Modifier.padding(14.dp), fontWeight = FontWeight.Bold)
                        }
                        Tab(selected = currentTab == 2, onClick = { currentTab = 2 }) {
                            Text("Merchant Shop", modifier = Modifier.padding(14.dp), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            },
            modifier = Modifier.testTag("post_hub_screen")
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(scrollState)
                    .padding(24.dp)
            ) {
                // Success / Error status toasts
                successMessage?.let {
                    Box(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFFE8F5E9)).padding(12.dp)) {
                        Text(it, color = Color(0xFF2E7D32), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }

                errorMessage?.let {
                    Box(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.errorContainer).padding(12.dp)) {
                        Text(it, color = MaterialTheme.colorScheme.onErrorContainer, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }

                when (currentTab) {
                    0 -> ProductPostingForm(viewModel, isSubmitting)
                    1 -> JobPostingForm(viewModel, isSubmitting)
                    2 -> ShopSetupForm(viewModel, isSubmitting, profile)
                }
            }
        }
    }
}

// 1. PRODUCT CREATING DESIGN PANEL
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProductPostingForm(viewModel: MarketplaceViewModel, isSubmitting: Boolean) {
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var priceText by remember { mutableStateOf("") }
    var quantityText by remember { mutableStateOf("1") }
    
    var condition by remember { mutableStateOf("good") }
    var selectedCategoryName by remember { mutableStateOf("Electronics & Mobile") }
    var expandedCategories by remember { mutableStateOf(false) }

    var commentsEnabled by remember { mutableStateOf(true) }
    var negotiable by remember { mutableStateOf(false) }

    // Removed mock image URL input

    val categories by viewModel.categories.collectAsState()

    Column(modifier = Modifier.fillMaxWidth()) {
        Text("Listing Core Details", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(bottom = 12.dp))

        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("Product Title / Heading") },
            modifier = Modifier.fillMaxWidth().testTag("add_product_title"),
            shape = RoundedCornerShape(10.dp)
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Select Category Menu
        Box(modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = { expandedCategories = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
                Text("Category: $selectedCategoryName")
                Icon(Icons.Default.ArrowDropDown, null)
            }
            DropdownMenu(expanded = expandedCategories, onDismissRequest = { expandedCategories = false }) {
                categories.forEach { category ->
                    DropdownMenuItem(
                        text = { Text(category.name) },
                        onClick = {
                            selectedCategoryName = category.name
                            expandedCategories = false
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = priceText,
                onValueChange = { priceText = it },
                label = { Text("Price (original)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f).testTag("add_product_price"),
                shape = RoundedCornerShape(10.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            OutlinedTextField(
                value = quantityText,
                onValueChange = { quantityText = it },
                label = { Text("Retail Units") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(0.5f),
                shape = RoundedCornerShape(10.dp)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text("Product Condition", fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(bottom = 6.dp))
        
        // Condition rows
        val conditionsMap = mapOf(
            "new" to "NEW",
            "like_new" to "LIKE NEW",
            "good" to "GOOD",
            "fair" to "FAIR",
            "poor" to "POOR"
        )
        FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            conditionsMap.forEach { (key, label) ->
                FilterChip(
                    selected = condition == key,
                    onClick = { condition = key },
                    label = { Text(label) }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = description,
            onValueChange = { description = it },
            label = { Text("Detailed Specifications Description") },
            modifier = Modifier.fillMaxWidth().height(120.dp),
            shape = RoundedCornerShape(10.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text)
        )

        Spacer(modifier = Modifier.height(12.dp))


        // Switches
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Enable Public Q&A Comments", fontWeight = FontWeight.Medium)
            Switch(checked = commentsEnabled, onCheckedChange = { commentsEnabled = it })
        }

        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Negotiable Price", fontWeight = FontWeight.Medium)
            Switch(checked = negotiable, onCheckedChange = { negotiable = it })
        }

        Spacer(modifier = Modifier.height(24.dp))

        Button(
            onClick = {
                val price = priceText.toDoubleOrNull() ?: 0.0
                val quantity = quantityText.toIntOrNull() ?: 1
                viewModel.clearMessages()
                viewModel.createProduct(
                    title = title,
                    description = description,
                    categoryName = selectedCategoryName,
                    price = price,
                    condition = condition,
                    quantity = quantity,
                    commentsEnabled = commentsEnabled,
                    negotiable = negotiable,
                    imageUrl = null // Removed mock/fallback image
                ) {
                    // Clear fields
                    title = ""
                    description = ""
                    priceText = ""
                    quantityText = "1"
                }
            },
            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("publish_product_submit_button"),
            shape = RoundedCornerShape(12.dp),
            enabled = !isSubmitting,
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
        ) {
            if (isSubmitting) {
                CircularProgressIndicator(color = Color.White, modifier = Modifier.size(24.dp))
            } else {
                Text("Publish Listing Active", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}


// 2. JOBS CREATION DESIGN PANEL
@Composable
fun JobPostingForm(viewModel: MarketplaceViewModel, isSubmitting: Boolean) {
    var title by remember { mutableStateOf("") }
    var company by remember { mutableStateOf("") }
    var requirements by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var minSalaryText by remember { mutableStateOf("") }
    var maxSalaryText by remember { mutableStateOf("") }
    var jobType by remember { mutableStateOf("full_time") }
    var applicationMethod by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text("Company & Vacancy Specs", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(bottom = 12.dp))

        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("Job Position Title") },
            modifier = Modifier.fillMaxWidth().testTag("add_job_title"),
            shape = RoundedCornerShape(10.dp)
        )

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = company,
            onValueChange = { company = it },
            label = { Text("Hiring Company / Branding Name") },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp)
        )

        Spacer(modifier = Modifier.height(12.dp))

        Row(modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = minSalaryText,
                onValueChange = { minSalaryText = it },
                label = { Text("Salary scale (Min)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            OutlinedTextField(
                value = maxSalaryText,
                onValueChange = { maxSalaryText = it },
                label = { Text("Salary scale (Max)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text("Employment Category Type", fontWeight = FontWeight.Bold, fontSize = 14.sp)
        val typeMap = mapOf(
            "full_time" to "Full Time",
            "part_time" to "Part Time",
            "contract" to "Contract",
            "freelance" to "Freelance",
            "remote" to "100% Remote"
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            typeMap.forEach { (key, label) ->
                FilterChip(
                    selected = jobType == key,
                    onClick = { jobType = key },
                    label = { Text(label) }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = description,
            onValueChange = { description = it },
            label = { Text("Position Duties & Descriptions") },
            modifier = Modifier.fillMaxWidth().height(100.dp),
            shape = RoundedCornerShape(10.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text)
        )

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = requirements,
            onValueChange = { requirements = it },
            label = { Text("General Candidate Requirements summary") },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp)
        )

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = applicationMethod,
            onValueChange = { applicationMethod = it },
            label = { Text("Application channel (URL or Email)") },
            placeholder = { Text("e.g., jobs@company.com") },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp)
        )

        Spacer(modifier = Modifier.height(24.dp))

        Button(
            onClick = {
                val minScale = minSalaryText.toDoubleOrNull()
                val maxScale = maxSalaryText.toDoubleOrNull()
                viewModel.clearMessages()
                viewModel.createJob(
                    title = title,
                    company = company,
                    requirements = requirements,
                    description = description,
                    type = jobType,
                    minSalary = minScale,
                    maxSalary = maxScale,
                    appMethod = applicationMethod
                ) {
                    title = ""
                    company = ""
                    requirements = ""
                    description = ""
                    minSalaryText = ""
                    maxSalaryText = ""
                    applicationMethod = ""
                }
            },
            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("publish_job_submit_button"),
            shape = RoundedCornerShape(12.dp),
            enabled = !isSubmitting,
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
        ) {
            if (isSubmitting) {
                CircularProgressIndicator(color = Color.White, modifier = Modifier.size(24.dp))
            } else {
                Text("Publish Vacancy", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}


// 3. MERCHANT SHOP SETUP PANEL
@Composable
fun ShopSetupForm(viewModel: MarketplaceViewModel, isSubmitting: Boolean, profile: com.example.data.model.Profile?) {
    var shopName by remember { mutableStateOf("") }
    var slugName by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("Berlin") }

    if (profile?.isSeller == true) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f))
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.VerifiedUser, null, modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.height(12.dp))
                Text("Your merchant shop profile is globally active!", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Text("You can now manage listings and process transactions confidently under Sellora trade system guidelines.", fontSize = 13.sp, color = Color.Gray)
            }
        }
    } else {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text("Register Sellora Storefront", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = MaterialTheme.colorScheme.primary)
            Text("Publishing catalog units requires active store details registrations.", fontSize = 13.sp, color = Color.Gray, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp))

            OutlinedTextField(
                value = shopName,
                onValueChange = { shopName = it },
                label = { Text("Storefront Visual Name") },
                modifier = Modifier.fillMaxWidth().testTag("add_shop_name"),
                shape = RoundedCornerShape(10.dp)
            )

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = slugName,
                onValueChange = { slugName = it },
                label = { Text("Web Slug URL (unique)") },
                placeholder = { Text("e.g. digital-gear-deals") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp)
            )

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = city,
                onValueChange = { city = it },
                label = { Text("Corporate Headquarter City") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp)
            )

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("Merchant trade manifesto description") },
                modifier = Modifier.fillMaxWidth().height(100.dp),
                shape = RoundedCornerShape(10.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text)
            )

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = {
                    val code = if (viewModel.currentCountry.value.contains("United States")) "US" else "DE"
                    viewModel.clearMessages()
                    viewModel.registerShop(shopName, slugName, description, city, code) {
                        shopName = ""
                        slugName = ""
                        description = ""
                    }
                },
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("publish_shop_submit_button"),
                shape = RoundedCornerShape(12.dp),
                enabled = !isSubmitting,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(24.dp))
                } else {
                    Text("Register Merchant Account", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
