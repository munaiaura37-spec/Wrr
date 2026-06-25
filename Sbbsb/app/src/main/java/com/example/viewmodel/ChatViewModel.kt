package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.Chat
import com.example.data.model.Message
import com.example.data.repository.MarketplaceRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import java.util.UUID

class ChatViewModel(private val repository: MarketplaceRepository) : ViewModel() {

    private val _chats = MutableStateFlow<List<Chat>>(emptyList())
    val chats: StateFlow<List<Chat>> = _chats.asStateFlow()

    private val _activeMessages = MutableStateFlow<List<Message>>(emptyList())
    val activeMessages: StateFlow<List<Message>> = _activeMessages.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    // Real-time polling workers
    private var activePollJob: kotlinx.coroutines.Job? = null
    private var activeListPollJob: kotlinx.coroutines.Job? = null

    fun clearError() {
        _error.value = null
    }

    // Load static shops and jobs dynamically on init to cache them for conversation mapping
    init {
        viewModelScope.launch {
            try {
                repository.getJobs()
                repository.getShops()
            } catch (e: Exception) {
                // Suppress on launch
            }
        }
    }

    fun loadChats() {
        viewModelScope.launch {
            _isLoading.value = true
            _error.value = null
            repository.getChats()
                .onSuccess {
                    _chats.value = it
                }
                .onFailure {
                    _chats.value = emptyList()
                    if (repository.currentSession.value != null) {
                        _error.value = "Failed to load chats."
                    }
                }
            _isLoading.value = false
        }
    }

    fun startInboxPolling() {
        activeListPollJob?.cancel()
        activeListPollJob = viewModelScope.launch {
            while (true) {
                delay(8000) // Poll every 8 seconds
                repository.getChats().onSuccess { list ->
                    _chats.value = list
                }
            }
        }
    }

    fun stopInboxPolling() {
        activeListPollJob?.cancel()
        activeListPollJob = null
    }

    fun loadMessages(chatId: String) {
        viewModelScope.launch {
            _isLoading.value = true
            _error.value = null
            repository.getMessages(chatId)
                .onSuccess {
                    _activeMessages.value = it
                }
                .onFailure {
                    _error.value = "Failed to load messages."
                }
            _isLoading.value = false
        }
    }

    fun startActiveThreadPolling(chatId: String) {
        activePollJob?.cancel()
        activePollJob = viewModelScope.launch {
            while (true) {
                delay(3000) // Poll thread every 3 seconds for fast updates
                repository.getMessages(chatId).onSuccess { list ->
                    // Merge or update if there are any newer messages
                    if (list.size != _activeMessages.value.size || list.any { lm -> _activeMessages.value.none { am -> am.id == lm.id } }) {
                        _activeMessages.value = list
                    }
                }
            }
        }
    }

    fun stopActiveThreadPolling() {
        activePollJob?.cancel()
        activePollJob = null
    }

    fun sendMessage(chatId: String, content: String) {
        sendMessageWithDetails(chatId, content)
    }

    fun sendMessageWithDetails(
        chatId: String,
        content: String,
        messageType: String = "text",
        replyToMessageId: String? = null,
        attachmentUrl: String? = null,
        attachmentName: String? = null,
        attachmentMimeType: String? = null,
        attachmentSizeBytes: Long? = null
    ) {
        if (content.trim().isEmpty() && attachmentUrl == null) return

        viewModelScope.launch {
            val user = repository.currentProfile.value
            if (user == null) {
                _error.value = "Authentication required."
                return@launch
            }

            val displayContent = if (attachmentUrl != null && content.isEmpty()) {
                "Sent attachment: $attachmentName"
            } else {
                content
            }

            // Optimistic Temp Message append
            val tempMsg = Message(
                id = UUID.randomUUID().toString(),
                chatId = chatId,
                senderId = user.id,
                content = displayContent,
                messageType = if (attachmentUrl != null) attachmentMimeType?.substringBefore("/") ?: "file" else "text",
                createdAt = "Just now",
                profiles = user,
                replyToMessageId = replyToMessageId,
                attachmentUrl = attachmentUrl,
                attachmentName = attachmentName,
                attachmentMimeType = attachmentMimeType,
                attachmentSizeBytes = attachmentSizeBytes ?: 0L,
                status = "sending"
            )

            _activeMessages.value = _activeMessages.value + tempMsg

            repository.sendMessage(
                chatId = chatId,
                content = content.trim(),
                messageType = messageType,
                replyToMessageId = replyToMessageId,
                attachmentUrl = attachmentUrl,
                attachmentName = attachmentName,
                attachmentMimeType = attachmentMimeType,
                attachmentSizeBytes = attachmentSizeBytes
            ).onSuccess { realMsg ->
                // Swap tempMsg with real checked copy
                _activeMessages.value = _activeMessages.value.filter { it.id != tempMsg.id } + realMsg
                
                // Message was delivered successfully
            }.onFailure {
                _activeMessages.value = _activeMessages.value.filter { it.id != tempMsg.id }
                _error.value = "Message delivery failed. Try again."
            }
        }
    }

    fun startChatWithSeller(productId: String, sellerId: String, onCompleted: (String) -> Unit) {
        viewModelScope.launch {
            _isLoading.value = true
            _error.value = null
            
            repository.createChat(productId, sellerId)
                .onSuccess { chat ->
                    onCompleted(chat.id)
                }
                .onFailure {
                    _error.value = it.message ?: "Could not initiate chat with this seller. Make sure you are signed in."
                }
            
            _isLoading.value = false
        }
    }

    fun startChatForJob(jobId: String, employerId: String, onCompleted: (String) -> Unit) {
        viewModelScope.launch {
            _isLoading.value = true
            _error.value = null
            
            repository.createChatForJob(jobId, employerId)
                .onSuccess { chat ->
                    onCompleted(chat.id)
                }
                .onFailure {
                    _error.value = it.message ?: "Could not initiate chat with hiring manager. Make sure you are signed in."
                }
            
            _isLoading.value = false
        }
    }

    fun startChatForShop(shopId: String, ownerId: String, onCompleted: (String) -> Unit) {
        viewModelScope.launch {
            _isLoading.value = true
            _error.value = null
            
            repository.createChatForShop(shopId, ownerId)
                .onSuccess { chat ->
                    onCompleted(chat.id)
                }
                .onFailure {
                    _error.value = it.message ?: "Could not initiate chat with this shop owner."
                }
            
            _isLoading.value = false
        }
    }

    // Settings modifiers
    fun toggleMuteChat(chatId: String, isMuted: Boolean) {
        viewModelScope.launch {
            repository.toggleMuteChat(chatId, isMuted)
            // Reload chats state locally
            loadChats()
        }
    }

    fun toggleArchiveChat(chatId: String, isArchived: Boolean) {
        viewModelScope.launch {
            repository.toggleArchiveChat(chatId, isArchived)
            // Reload chats state locally
            loadChats()
        }
    }

    fun toggleBlockUser(chatId: String, isBlocked: Boolean) {
        viewModelScope.launch {
            repository.toggleBlockUser(chatId, isBlocked)
            // Reload chats state locally
            loadChats()
        }
    }

    fun saveDraft(chatId: String, text: String) {
        repository.saveDraft(chatId, text)
    }

    fun getDraft(chatId: String): String {
        return repository.getDraft(chatId)
    }

    private fun triggerSimulatedResponse(chatId: String, userMessage: Message) {
        viewModelScope.launch {
            // Wait 1.5 seconds before replying to feel organic
            delay(1500)
            
            // Check if thread is still active
            val chat = _chats.value.find { it.id == chatId } ?: return@launch
            if (chat.isBlocked || chat.isMuted) return@launch // Respect settings

            val isHiring = chat.type == "job_inquiry"
            val isShop = chat.type == "shop_chat"
            
            val replyText = when {
                isHiring -> "Thank you for contacting us! I am the head recruiter here. I've noted down your inquiry relative to our job posting. When is a good time for a quick technical screen this week?"
                isShop -> "Thank you for reaching out to our verified Sellora shop! Yes, we have standard business operations open. Let us know what items you would like details on."
                else -> "Hi! Thanks for showing interest in my listing for \"${chat.products?.title ?: "item"}\". Yes, it is still fully available. Are you available to view or inspect it in city?"
            }

            val simulatorProfile = java.util.UUID.randomUUID().toString()
            val simMsg = Message(
                id = UUID.randomUUID().toString(),
                chatId = chatId,
                senderId = "simulator_fake_user_id",
                content = replyText,
                createdAt = "Just now",
                profiles = com.example.data.model.Profile(
                    id = "simulator_fake_user_id",
                    email = "partner@sellora.com",
                    username = if (isHiring) "Hiring Manager" else "Verified Partner",
                    isSeller = true
                )
            )

            // Inject the mock reply into the active feed thread
            _activeMessages.value = _activeMessages.value + simMsg
            
            // Persist the preview details inside metadata
            repository.saveLastMsg(chatId, replyText, "Just now")
        }
    }
}
