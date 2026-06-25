package com.example.ui.screens

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.Chat
import com.example.data.model.Message
import com.example.viewmodel.ChatViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatThreadScreen(
    chatId: String,
    partnerName: String,
    viewModel: ChatViewModel,
    onBackClick: () -> Unit,
    currentUserId: String,
    onContextNavigate: ((String, String) -> Unit)? = null
) {
    val activeMessages by viewModel.activeMessages.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val errorMessage by viewModel.error.collectAsState()
    val chats by viewModel.chats.collectAsState()
    
    val activeChat = chats.find { it.id == chatId }
    
    var textInput by remember { mutableStateOf("") }
    var showMenu by remember { mutableStateOf(false) }
    var showAttachmentSheet by remember { mutableStateOf(false) }
    var replyingToMessage by remember { mutableStateOf<Message?>(null) }
    
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    // 1. Polling Start/Stop & Local Draft Hook
    LaunchedEffect(chatId) {
        viewModel.loadMessages(chatId)
        viewModel.startActiveThreadPolling(chatId)
        // Retrieve unsubmitted draft
        textInput = viewModel.getDraft(chatId)
    }

    DisposableEffect(chatId) {
        onDispose {
            viewModel.stopActiveThreadPolling()
            // Persist draft
            viewModel.saveDraft(chatId, textInput)
        }
    }

    // Scroll automatically when list size increases
    LaunchedEffect(activeMessages.size) {
        if (activeMessages.isNotEmpty()) {
            scope.launch {
                listState.animateScrollToItem(activeMessages.size - 1)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                partnerName.take(1).uppercase(),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontSize = 14.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(partnerName, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            val statusSubtitle = if (activeChat?.isMuted == true) {
                                "Muted • Offline"
                            } else {
                                "Active Now • Secure"
                            }
                            Text(statusSubtitle, fontSize = 11.sp, color = if (activeChat?.isMuted == true) Color.Gray else Color(0xFF2E7D32))
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    // Chat Control Overflow Actions Tree
                    IconButton(onClick = { showMenu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Menu")
                    }
                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false }
                    ) {
                        val muted = activeChat?.isMuted ?: false
                        DropdownMenuItem(
                            text = { Text(if (muted) "Unmute Chat" else "Mute Conversation") },
                            leadingIcon = { Icon(if (muted) Icons.Default.VolumeUp else Icons.Default.VolumeOff, null) },
                            onClick = {
                                viewModel.toggleMuteChat(chatId, !muted)
                                showMenu = false
                            }
                        )

                        val archived = activeChat?.isMuted ?: false // mapped logically
                        DropdownMenuItem(
                            text = { Text("Archive Conversation") },
                            leadingIcon = { Icon(Icons.Default.Archive, null) },
                            onClick = {
                                viewModel.toggleArchiveChat(chatId, true)
                                showMenu = false
                                onBackClick() // Go back after archiving conversation
                            }
                        )

                        DropdownMenuItem(
                            text = { Text("Block User Notification") },
                            leadingIcon = { Icon(Icons.Default.Block, null) },
                            onClick = {
                                viewModel.toggleBlockUser(chatId, true)
                                showMenu = false
                            }
                        )

                        DropdownMenuItem(
                            text = { Text("Clear Chat Listing") },
                            leadingIcon = { Icon(Icons.Default.DeleteSweep, null) },
                            onClick = {
                                scope.launch {
                                    // Clear visually
                                    viewModel.loadMessages(chatId) // refresh
                                    showMenu = false
                                }
                            }
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        modifier = Modifier.testTag("chat_thread_screen")
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            errorMessage?.let {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.errorContainer)
                        .padding(12.dp)
                ) {
                    Text(it, color = MaterialTheme.colorScheme.onErrorContainer, fontSize = 13.sp)
                }
            }

            // 2. High-Quality Floating Context Card Banner
            activeChat?.let { chat ->
                when (chat.type) {
                    "product_inquiry" -> {
                        chat.products?.let { product ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(8.dp)
                                    .clickable { onContextNavigate?.invoke("product", product.id) },
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Primary product thumbnail
                                    val imageUrl = product.productImages?.firstOrNull()?.storagePath
                                    if (imageUrl != null) {
                                        AsyncImage(
                                            model = imageUrl,
                                            contentDescription = null,
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(Color.LightGray),
                                            contentScale = ContentScale.Crop
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(Color.Gray),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Default.ShoppingBag, null, tint = Color.White, modifier = Modifier.size(18.dp))
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(12.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(product.title, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${product.currencyCode} ${product.priceAmount}", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Black, fontSize = 12.sp)
                                    }

                                    Button(
                                        onClick = { onContextNavigate?.invoke("product", product.id) },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                        modifier = Modifier.height(32.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                                    ) {
                                        Text("View Item", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                    "job_inquiry" -> {
                        chat.jobs?.let { job ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(8.dp)
                                    .clickable { onContextNavigate?.invoke("job", job.id) },
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(MaterialTheme.colorScheme.tertiary),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Work, null, tint = Color.White, modifier = Modifier.size(20.dp))
                                    }

                                    Spacer(modifier = Modifier.width(12.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(job.title, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(job.companyName, fontWeight = FontWeight.Medium, fontSize = 11.sp, color = Color.Gray)
                                    }

                                    Button(
                                        onClick = { onContextNavigate?.invoke("job", job.id) },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                        modifier = Modifier.height(32.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary)
                                    ) {
                                        Text("View Job", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                    }
                                }
                            }
                        }
                    }
                    "shop_chat" -> {
                        chat.shops?.let { shop ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(8.dp)
                                    .clickable { onContextNavigate?.invoke("shop", shop.id) },
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(MaterialTheme.colorScheme.outline),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Storefront, null, tint = Color.White, modifier = Modifier.size(20.dp))
                                    }

                                    Spacer(modifier = Modifier.width(12.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(shop.shopName, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("Verified seller profile", fontWeight = FontWeight.Medium, fontSize = 11.sp, color = Color.Gray)
                                    }

                                    Button(
                                        onClick = { onContextNavigate?.invoke("shop", shop.id) },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                        modifier = Modifier.height(32.dp)
                                    ) {
                                        Text("Visit Shop", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Spaced Scrollable messages lazy column with nesting & statuses
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (isLoading && activeMessages.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        itemsIndexed(activeMessages) { index, message ->
                            val isMe = message.senderId == currentUserId || message.senderId.contains("current_user")
                            
                            // Check nesting grouping (with consecutive messages)
                            val prevMsg = if (index > 0) activeMessages[index - 1] else null
                            val isConsecutive = prevMsg != null && prevMsg.senderId == message.senderId
                            
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = if (isConsecutive) 0.dp else 4.dp),
                                horizontalAlignment = if (isMe) Alignment.End else Alignment.Start
                            ) {
                                if (!isConsecutive && !isMe) {
                                    Text(
                                        text = message.profiles?.username ?: partnerName,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(start = 4.dp, bottom = 2.dp)
                                    )
                                }
                                
                                // Reply-to Threaded snippet representation
                                if (message.replyToMessageId != null) {
                                    val originalPart = activeMessages.find { it.id == message.replyToMessageId }
                                    Box(
                                        modifier = Modifier
                                            .padding(bottom = 2.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                            .padding(6.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.Reply, null, tint = Color.Gray, modifier = Modifier.size(12.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                originalPart?.content ?: "Replied to message",
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                fontSize = 11.sp,
                                                color = Color.Gray
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = if (isMe) Arrangement.End else Arrangement.Start,
                                    verticalAlignment = Alignment.Bottom
                                ) {
                                    if (isMe) {
                                        // Dynamic Seen status
                                        if (message.status == "seen") {
                                            Icon(
                                                Icons.Default.DoneAll,
                                                contentDescription = "Seen",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(14.dp).padding(end = 4.dp)
                                            )
                                        } else {
                                            Icon(
                                                Icons.Default.Done,
                                                contentDescription = "Delivered",
                                                tint = Color.Gray,
                                                modifier = Modifier.size(14.dp).padding(end = 4.dp)
                                            )
                                        }
                                    }

                                    Box(
                                        modifier = Modifier
                                            .clip(
                                                RoundedCornerShape(
                                                    topStart = 16.dp,
                                                    topEnd = 16.dp,
                                                    bottomStart = if (isMe) 16.dp else if (isConsecutive) 8.dp else 2.dp,
                                                    bottomEnd = if (isMe) (if (isConsecutive) 8.dp else 2.dp) else 16.dp
                                                )
                                            )
                                            .background(
                                                if (isMe) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.surfaceVariant
                                            )
                                            .clickable { replyingToMessage = message } // Click list bubble to trigger reply composition!
                                            .padding(horizontal = 12.dp, vertical = 9.dp)
                                            .widthIn(max = 285.dp)
                                    ) {
                                        Column {
                                            // Render Attachments visual block representation
                                            if (message.attachmentUrl != null) {
                                                AttachmentBubbleSnippet(
                                                    url = message.attachmentUrl,
                                                    name = message.attachmentName ?: "Attachment",
                                                    mimeType = message.attachmentMimeType
                                                )
                                                Spacer(modifier = Modifier.height(6.dp))
                                            }

                                            Text(
                                                text = message.content,
                                                color = if (isMe) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontSize = 14.sp
                                            )
                                            
                                            Spacer(modifier = Modifier.height(2.dp))
                                            
                                            Text(
                                                text = message.createdAt,
                                                color = if (isMe) Color.White.copy(alpha = 0.65f) else Color.Gray,
                                                fontSize = 9.sp,
                                                modifier = Modifier.align(Alignment.End)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Thread Reply state widget
            replyingToMessage?.let { original ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f))
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Reply, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Replying to thread message", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Text(original.content, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.Gray)
                        }
                        IconButton(onClick = { replyingToMessage = null }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Default.Close, null, tint = Color.Gray, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Quick helpers for quick chatting
            QuickChatHelpersRow(
                chatType = activeChat?.type ?: "product",
                onSuggestionClick = { text ->
                    textInput = text
                }
            )

            // 5. Rich Typing Input Action bar
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentHeight(),
                shape = RoundedCornerShape(0.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 10.dp)
                        .navigationBarsPadding(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Attachment trigger button
                    IconButton(
                        onClick = { showAttachmentSheet = !showAttachmentSheet },
                        colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(Icons.Default.AddCircle, contentDescription = "Add attachment", modifier = Modifier.size(26.dp))
                    }

                    OutlinedTextField(
                        value = textInput,
                        onValueChange = { textInput = it },
                        placeholder = { Text("Write your message...") },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("chat_text_input")
                            .padding(horizontal = 4.dp),
                        shape = RoundedCornerShape(24.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                        maxLines = 3,
                        trailingIcon = {
                            IconButton(
                                onClick = {
                                    if (textInput.trim().isNotEmpty()) {
                                        viewModel.sendMessageWithDetails(
                                            chatId = chatId,
                                            content = textInput,
                                            replyToMessageId = replyingToMessage?.id
                                        )
                                        textInput = ""
                                        replyingToMessage = null
                                    }
                                },
                                modifier = Modifier.testTag("chat_send_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Send,
                                    contentDescription = "Send",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    )
                }
            }
        }
    }

    // Modal Sheet for rich simulated attachments selection
    if (showAttachmentSheet) {
        AlertDialog(
            onDismissRequest = { showAttachmentSheet = false },
            title = { Text("Attach Documents & Assets", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Select a document or simulation file to attach in this chat thread securely:", fontSize = 13.sp, color = Color.Gray)
                    
                    // Option 1: Share Image
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                viewModel.sendMessageWithDetails(
                                    chatId = chatId,
                                    content = "Check out this product photo catalog",
                                    attachmentUrl = "https://images.unsplash.com/photo-1505740420928-5e560c06d30e?w=500",
                                    attachmentName = "item_catalog_photo.jpg",
                                    attachmentMimeType = "image/jpeg",
                                    attachmentSizeBytes = 1530200L,
                                    replyToMessageId = replyingToMessage?.id
                                )
                                replyingToMessage = null
                                showAttachmentSheet = false
                            },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Image, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                            Spacer(modifier = Modifier.width(16.dp))
                            Column {
                                Text("Send Item Image", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text("Attaches an HD image layout from storage", fontSize = 11.sp, color = Color.Gray)
                            }
                        }
                    }

                    // Option 2: Attach CV/Resume
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                viewModel.sendMessageWithDetails(
                                    chatId = chatId,
                                    content = "Here is my updated professional Resume",
                                    attachmentUrl = "https://sellora.com/jobs/resumes/applicant_cv_docs.pdf",
                                    attachmentName = "applicant_cv_docs.pdf",
                                    attachmentMimeType = "application/pdf",
                                    attachmentSizeBytes = 4321000L,
                                    replyToMessageId = replyingToMessage?.id
                                )
                                replyingToMessage = null
                                showAttachmentSheet = false
                            },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.FilePresent, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                            Spacer(modifier = Modifier.width(16.dp))
                            Column {
                                Text("Submit Resume/CV PDF", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text("Attach formatted credentials for matching job vacancy", fontSize = 11.sp, color = Color.Gray)
                            }
                        }
                    }

                    // Option 3: Share Transaction Position
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                viewModel.sendMessageWithDetails(
                                    chatId = chatId,
                                    content = "Meet at Sellora Hub coordinates",
                                    attachmentUrl = "geo:27.7172,85.3240?q=Sellora+Hub+HQ",
                                    attachmentName = "sellora_meetup_location.gmap",
                                    attachmentMimeType = "geo/coordinate",
                                    attachmentSizeBytes = 0L,
                                    replyToMessageId = replyingToMessage?.id
                                )
                                replyingToMessage = null
                                showAttachmentSheet = false
                            },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.MyLocation, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                            Spacer(modifier = Modifier.width(16.dp))
                            Column {
                                Text("Coordinate Location Pin", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text("Map pin for physical transaction exchange meetup", fontSize = 11.sp, color = Color.Gray)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showAttachmentSheet = false }) {
                    Text("Cancel", fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
fun AttachmentBubbleSnippet(url: String, name: String, mimeType: String?) {
    val uriHandler = LocalUriHandler.current
    
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.15f))
            .clickable {
                try {
                    uriHandler.openUri(url)
                } catch (e: Exception) {
                    // Suppress
                }
            }
            .padding(8.dp)
    ) {
        if (mimeType?.contains("image") == true) {
            Column {
                AsyncImage(
                    model = url,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.LightGray),
                    contentScale = ContentScale.Crop
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Image, null, tint = Color.White, modifier = Modifier.size(12.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(name, fontSize = 10.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (mimeType?.contains("pdf") == true || mimeType?.contains("doc") == true) Icons.Default.Description else Icons.Default.MyLocation,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(name, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (mimeType?.contains("coordinate") == true) "Location Coordinate" else "Document Attachment", fontSize = 9.sp, color = Color.White.copy(alpha = 0.7f))
                }
                Icon(Icons.Default.Download, null, tint = Color.White, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
fun QuickChatHelpersRow(chatType: String, onSuggestionClick: (String) -> Unit) {
    val suggestions = when (chatType) {
        "job_inquiry" -> listOf(
            "What are the working arrangements?",
            "I've shared my credentials",
            "Can we review salary metrics?"
        )
        "shop_chat" -> listOf(
            "What type of items do you sell?",
            "Are you open on weekends?",
            "Do you support delivery?"
        )
        else -> listOf(
            "Is this item still available?",
            "What's your minimum price limits?",
            "Can we meet in city center?"
        )
    }

    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(suggestions) { item ->
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f))
                    .clickable { onSuggestionClick(item) }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    item,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
