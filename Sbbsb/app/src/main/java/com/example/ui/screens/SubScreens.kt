package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.viewmodel.MarketplaceViewModel

// ============================================================================
// JOB DETAILS SCREEN
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JobDetailsScreen(
    jobId: String,
    viewModel: MarketplaceViewModel,
    chatViewModel: com.example.viewmodel.ChatViewModel,
    onChatNavigate: (String, String) -> Unit,
    isSignedIn: Boolean,
    onBackClick: () -> Unit
) {
    val jobs by viewModel.jobs.collectAsState()
    val job = jobs.find { it.id == jobId }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Job Description") },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        modifier = Modifier.testTag("job_details_screen")
    ) { innerPadding ->
        if (job == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Job details could not be found.")
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp)
            ) {
                Text(job.title, fontWeight = FontWeight.Bold, fontSize = 24.sp, color = MaterialTheme.colorScheme.primary)
                Text(job.companyName, fontWeight = FontWeight.Medium, fontSize = 18.sp, modifier = Modifier.padding(top = 4.dp))
                Text("Location: ${job.locationCity}", color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))

                Spacer(modifier = Modifier.height(16.dp))

                // Salary Card Tag
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f))
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Payments, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text("Estimated Salary Scale", fontSize = 12.sp, color = Color.Gray, fontWeight = FontWeight.Bold)
                            val minVal = job.salaryMin?.let { viewModel.formatPrice(it, job.currencyCode) }
                            val maxVal = job.salaryMax?.let { viewModel.formatPrice(it, job.currencyCode) }
                            
                            val displayStr = if (minVal != null && maxVal != null) {
                                "$minVal - $maxVal"
                            } else if (minVal != null) {
                                "From $minVal"
                            } else {
                                "Negotiable Contract"
                            }
                            Text(displayStr, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                Text("Job Category / Arrangement", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(job.jobType.replace("_", " ").uppercase(), fontWeight = FontWeight.Black, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp))

                Spacer(modifier = Modifier.height(16.dp))

                Text("Duties & Responsibilities", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(job.description ?: "Detail outline not specified.", fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 6.dp))

                Spacer(modifier = Modifier.height(16.dp))

                Text("Applicant Requirements", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(job.requirements ?: "General background.", fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 6.dp))

                Spacer(modifier = Modifier.height(24.dp))

                Divider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                Spacer(modifier = Modifier.height(16.dp))

                Text("Application Channel Details", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("To apply for this vacancy, follow standard company guidelines by contacting the hiring manager immediately via:", fontSize = 13.sp, color = Color.Gray, modifier = Modifier.padding(top = 4.dp))
                
                Card(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Email, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(job.applicationMethod, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                Button(
                    onClick = {
                        if (isSignedIn) {
                            chatViewModel.startChatForJob(job.id, job.posterId) { roomId ->
                                onChatNavigate(roomId, job.companyName)
                            }
                        } else {
                            viewModel.fetchJobs() // triggers reload state, bringing Auth view
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("apply_job_chat_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.QuestionAnswer, null)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(if (isSignedIn) "Chat & Apply Instantly" else "Sign In to Message Recruiter", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
        }
    }
}


// ============================================================================
// SAVED / FAVORITES ITEMS INDEX SCREEN
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedItemsScreen(
    viewModel: MarketplaceViewModel,
    onProductClick: (String) -> Unit,
    onBackClick: () -> Unit
) {
    val savedProducts by viewModel.savedProducts.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.fetchSavedProducts()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Saved / Favorites List") },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        modifier = Modifier.testTag("saved_items_screen")
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (savedProducts.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.FavoriteBorder, null, modifier = Modifier.size(64.dp), tint = Color.LightGray)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("No saved bookmarks or favorites yet.", color = Color.Gray)
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp)
                ) {
                    items(savedProducts) { product ->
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

