package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.data.api.RetrofitClient
import com.example.data.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Locale

class MarketplaceRepository(private val context: Context) {
    private val TAG = "MarketplaceRepository"
    private val api = RetrofitClient.apiService
    private val prefs = context.getSharedPreferences("sellora_prefs", Context.MODE_PRIVATE)

    // Observable authentication state
    private val _currentSession = MutableStateFlow<Session?>(null)
    val currentSession: StateFlow<Session?> = _currentSession.asStateFlow()

    private val _currentProfile = MutableStateFlow<Profile?>(null)
    val currentProfile: StateFlow<Profile?> = _currentProfile.asStateFlow()

    // Observable lists for UI State
    val savedProductIds = MutableStateFlow<Set<String>>(emptySet())
    val cachedJobs = MutableStateFlow<List<Job>>(emptyList())
    val cachedShops = MutableStateFlow<List<Shop>>(emptyList())

    // Observable Extended Profile Data
    private val _userAchievements = MutableStateFlow<List<UserAchievement>>(emptyList())
    val userAchievements: StateFlow<List<UserAchievement>> = _userAchievements.asStateFlow()

    private val _userReferralCode = MutableStateFlow<ReferralCode?>(null)
    val userReferralCode: StateFlow<ReferralCode?> = _userReferralCode.asStateFlow()

    private val _userReferrals = MutableStateFlow<List<Referral>>(emptyList())
    val userReferrals: StateFlow<List<Referral>> = _userReferrals.asStateFlow()

    private val _userWallet = MutableStateFlow<RewardWallet?>(null)
    val userWallet: StateFlow<RewardWallet?> = _userWallet.asStateFlow()

    private val _userTransactions = MutableStateFlow<List<RewardTransaction>>(emptyList())
    val userTransactions: StateFlow<List<RewardTransaction>> = _userTransactions.asStateFlow()

    private val _userPromoCodes = MutableStateFlow<List<UserPromoCode>>(emptyList())
    val userPromoCodes: StateFlow<List<UserPromoCode>> = _userPromoCodes.asStateFlow()

    // Cache of currency exchange rates
    var exchangeRates = listOf<ExchangeRate>()
        private set

    init {
        // Load persist token if exists on init
        val savedToken = prefs.getString("access_token", null)
        val savedEmail = prefs.getString("user_email", null)
        val savedUserId = prefs.getString("user_id", null)
        if (savedToken != null && savedEmail != null && savedUserId != null) {
            _currentSession.value = Session(
                accessToken = savedToken,
                refreshToken = prefs.getString("refresh_token", "") ?: "",
                expiresIn = 3600,
                user = User(id = savedUserId, email = savedEmail)
            )
            // Load loaded avatar/username
            _currentProfile.value = Profile(
                id = savedUserId,
                email = savedEmail,
                username = prefs.getString("username", savedEmail.substringBefore("@")),
                fullName = prefs.getString("full_name", ""),
                avatarUrl = prefs.getString("avatar_url", null),
                preferredCurrency = getPreferredCurrency()
            )
            // Fetch product saves
            getCurrentUserSaves()
        }
    }

    private fun getAuthHeader(): String {
        val token = _currentSession.value?.accessToken
        return if (token != null) "Bearer $token" else "Bearer ${RetrofitClient.supabaseAnonKey}"
    }

    // ============================================================================
    // REGIONAL CURRENCY & GEOLOCATION HELPER OPERATIONS
    // ============================================================================

    fun getPreferredCurrency(): String {
        return prefs.getString("preferred_currency", null) ?: run {
            try {
                val currency = java.util.Currency.getInstance(Locale.getDefault())
                currency.currencyCode
            } catch (e: Exception) {
                "USD"
            }
        }
    }

    fun setPreferredCurrency(currencyCode: String) {
        prefs.edit().putString("preferred_currency", currencyCode).apply()
        _currentProfile.value = _currentProfile.value?.copy(preferredCurrency = currencyCode)
    }

    fun getUserLocationCountry(): String {
        return prefs.getString("user_location_country", null) ?: run {
            try {
                val country = Locale.getDefault().displayCountry
                if (country.isNullOrEmpty()) "United States" else country
            } catch (e: Exception) {
                "United States"
            }
        }
    }

    fun getUserLocationCity(): String {
        return prefs.getString("user_location_city", "San Francisco") ?: "San Francisco"
    }

    fun setLocation(country: String, city: String) {
        prefs.edit()
            .putString("user_location_country", country)
            .putString("user_location_city", city)
            .apply()
    }

    fun isOnboardingCompleted(): Boolean {
        return prefs.getBoolean("onboarding_completed", false)
    }

    fun setOnboardingCompleted(completed: Boolean) {
        prefs.edit().putBoolean("onboarding_completed", completed).apply()
    }

    // Load exchange rates from database
    suspend fun loadExchangeRates() = withContext(Dispatchers.IO) {
        try {
            val response = api.getExchangeRates(RetrofitClient.supabaseAnonKey)
            if (response.isSuccessful && response.body() != null) {
                exchangeRates = response.body()!!
                Log.d(TAG, "Successfully cached ${exchangeRates.size} exchange rates from Supabase.")
            } else {
                Log.e(TAG, "Failed to load exchange rates: ${response.code()} ${response.message()}")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Network exception fetching exchange rates", e)
        }
    }

    // Conversion function with proper falling backs
    fun convertCurrency(amount: Double, from: String, to: String): Double {
        if (from == to) return amount
        if (exchangeRates.isEmpty()) return amount // No rates loaded, return original

        // Find rate from base 'from' currency to 'to' currency
        val directRate = exchangeRates.find { it.fromCurrency == from && it.toCurrency == to }?.rate
        if (directRate != null) {
            return amount * directRate
        }

        // Bridge via USD in case we have to
        val rateToUSD = if (from == "USD") 1.0 else exchangeRates.find { it.fromCurrency == from && it.toCurrency == "USD" }?.rate
        val rateFromUSD = if (to == "USD") 1.0 else exchangeRates.find { it.fromCurrency == "USD" && it.toCurrency == to }?.rate

        if (rateToUSD != null && rateFromUSD != null) {
            val amountInUSD = amount * rateToUSD
            return amountInUSD * rateFromUSD
        }

        return amount // Fallback
    }

    // Format currency display label
    fun formatDisplayPrice(amount: Double, fromCurrency: String): String {
        val targetCurrency = getPreferredCurrency()
        val convertedAmount = convertCurrency(amount, fromCurrency, targetCurrency)
        val symbol = when (targetCurrency) {
            "USD" -> "$"
            "EUR" -> "€"
            "GBP" -> "£"
            "NGN" -> "₦"
            "KES" -> "KSh "
            "INR" -> "₹"
            "CAD" -> "CA$"
            "AUD" -> "A$"
            else -> "$targetCurrency "
        }
        return String.format(Locale.getDefault(), "%s%.2f", symbol, convertedAmount)
    }

    // ============================================================================
    // AUTH LOGIC
    // ============================================================================

    suspend fun startSignup(email: String, password: String): Result<Profile> = withContext(Dispatchers.IO) {
        try {
            val signupData = mapOf("email" to email, "password" to password)
            val response = api.signup(RetrofitClient.supabaseAnonKey, signupData)
            if (response.isSuccessful && response.body() != null) {
                val authRes = response.body()!!
                
                // Construct Profile
                val mockProfile = Profile(
                    id = authRes.user?.id ?: "",
                    email = email,
                    username = email.substringBefore("@")
                )
                Result.success(mockProfile)
            } else {
                val errorMsg = response.errorBody()?.string() ?: "Signup failed"
                Result.failure(Exception(errorMsg))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun verifyOtp(email: String, otp: String, type: String = "signup"): Result<Session> = withContext(Dispatchers.IO) {
        try {
            val body = mapOf("email" to email, "token" to otp, "type" to type)
            val response = api.verifyOtp(RetrofitClient.supabaseAnonKey, body)
            if (response.isSuccessful && response.body() != null) {
                val session = response.body()!!
                saveSession(session)
                Result.success(session)
            } else {
                val errorMsg = response.errorBody()?.string() ?: "OTP verification failed"
                Result.failure(Exception(errorMsg))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun login(email: String, password: String): Result<Session> = withContext(Dispatchers.IO) {
        try {
            // Check device accounts creation limits client-side check fallback as well
            val userUuidCount = prefs.getInt("registered_accounts_count", 0)
            if (userUuidCount >= 2) {
                // If they are logging in that's fine, but if they try to switch/create etc they are capped
            }

            val body = mapOf("email" to email, "password" to password)
            val response = api.loginWithPassword(RetrofitClient.supabaseAnonKey, body = body)
            if (response.isSuccessful && response.body() != null) {
                val session = response.body()!!
                saveSession(session)
                loadProfile(session.user.id)
                getCurrentUserSaves()
                Result.success(session)
            } else {
                val errorMsg = response.errorBody()?.string() ?: "Login failed. Invalid credentials."
                Result.failure(Exception(errorMsg))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun loadProfile(userId: String) {
        try {
            val response = api.getProfile(RetrofitClient.supabaseAnonKey, getAuthHeader(), "eq.$userId")
            if (response.isSuccessful && !response.body().isNullOrEmpty()) {
                val profile = response.body()!![0]
                _currentProfile.value = profile
                
                prefs.edit()
                    .putString("username", profile.username ?: profile.email.substringBefore("@"))
                    .putString("full_name", profile.fullName ?: "")
                    .putString("avatar_url", profile.avatarUrl)
                    .apply()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed loading profile", e)
        }
    }

    private fun saveSession(session: Session) {
        _currentSession.value = session
        _currentProfile.value = Profile(
            id = session.user.id,
            email = session.user.email,
            username = session.user.email.substringBefore("@"),
            preferredCurrency = getPreferredCurrency()
        )
        prefs.edit()
            .putString("access_token", session.accessToken)
            .putString("refresh_token", session.refreshToken)
            .putString("user_email", session.user.email)
            .putString("user_id", session.user.id)
            .apply()
    }

    fun logout() {
        _currentSession.value = null
        _currentProfile.value = null
        savedProductIds.value = emptySet()
        prefs.edit()
            .remove("access_token")
            .remove("refresh_token")
            .remove("user_email")
            .remove("user_id")
            .remove("username")
            .remove("full_name")
            .remove("avatar_url")
            .apply()
    }

    // ============================================================================
    // MARKETPLACE GETTERS & SETTERS
    // ============================================================================

    suspend fun getProducts(
        categorySlug: String? = null,
        searchQuery: String? = null,
        ownerId: String? = null
    ): Result<List<Product>> = withContext(Dispatchers.IO) {
        try {
            val response = when {
                ownerId != null -> {
                    api.getProductsBySeller(RetrofitClient.supabaseAnonKey, ownerId)
                }
                categorySlug != null -> {
                    // Find actual category ID first
                    val catRes = api.getCategories(RetrofitClient.supabaseAnonKey)
                    val catId = if (catRes.isSuccessful) catRes.body()?.find { it.slug == categorySlug }?.id else null
                    if (catId != null) {
                        api.getProductsByCategory(RetrofitClient.supabaseAnonKey, catId)
                    } else {
                        return@withContext Result.failure(Exception("Category not found"))
                    }
                }
                searchQuery != null -> {
                    api.searchProducts(RetrofitClient.supabaseAnonKey, "ilike.*$searchQuery*")
                }
                else -> {
                    api.getProducts(RetrofitClient.supabaseAnonKey)
                }
            }

            if (response.isSuccessful && response.body() != null) {
                Result.success(response.body()!!)
            } else {
                Result.failure(Exception("Failed to fetch products: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getCategories(): Result<List<Category>> = withContext(Dispatchers.IO) {
        try {
            val response = api.getCategories(RetrofitClient.supabaseAnonKey)
            if (response.isSuccessful && response.body() != null) {
                Result.success(response.body()!!)
            } else {
                Result.failure(Exception("Failed to fetch categories"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getShopByOwner(ownerId: String): Result<Shop?> = withContext(Dispatchers.IO) {
        try {
            val response = api.getShopByOwner(RetrofitClient.supabaseAnonKey, "eq.$ownerId")
            if (response.isSuccessful) {
                val list = response.body()
                Result.success(if (!list.isNullOrEmpty()) list[0] else null)
            } else {
                Result.failure(Exception("Failed loading shop profile."))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getComments(productId: String): Result<List<ProductComment>> = withContext(Dispatchers.IO) {
        try {
            val response = api.getProductComments(RetrofitClient.supabaseAnonKey, productId)
            if (response.isSuccessful && response.body() != null) {
                Result.success(response.body()!!)
            } else {
                Result.failure(Exception("Failed getting comments"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun postComment(productId: String, text: String): Result<ProductComment> = withContext(Dispatchers.IO) {
        try {
            val profile = _currentProfile.value ?: return@withContext Result.failure(Exception("Auth required"))
            val payload = mapOf(
                "product_id" to productId,
                "user_id" to profile.id,
                "content" to text
            )
            val response = api.postComment(RetrofitClient.supabaseAnonKey, getAuthHeader(), payload)
            if (response.isSuccessful && !response.body().isNullOrEmpty()) {
                // Return comment with joined profiles added
                Result.success(response.body()!![0].copy(profiles = profile))
            } else {
                Result.failure(Exception("Failed to post comment"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ============================================================================
    // SAVES / FAVORITES
    // ============================================================================

    private fun getCurrentUserSaves() {
        val userId = _currentSession.value?.user?.id ?: return
        kotlinx.coroutines.GlobalScope.launch(Dispatchers.IO) {
            try {
                val response = api.getSavedProducts(RetrofitClient.supabaseAnonKey, getAuthHeader(), userId)
                if (response.isSuccessful && response.body() != null) {
                    savedProductIds.value = response.body()!!.map { it.productId }.toSet()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Fail Loading saves query", e)
            }
        }
    }

    suspend fun toggleSaveProduct(productId: String): Result<Boolean> = withContext(Dispatchers.IO) {
        val userId = _currentSession.value?.user?.id ?: return@withContext Result.failure(Exception("Authentication required"))
        val currentlySaved = savedProductIds.value.contains(productId)
        try {
            if (currentlySaved) {
                val res = api.unsaveProduct(RetrofitClient.supabaseAnonKey, getAuthHeader(), userId, productId)
                if (res.isSuccessful) {
                    savedProductIds.value = savedProductIds.value - productId
                    Result.success(false)
                } else {
                    Result.failure(Exception("Unsave failed"))
                }
            } else {
                val payload = mapOf("user_id" to userId, "product_id" to productId)
                val res = api.saveProduct(RetrofitClient.supabaseAnonKey, getAuthHeader(), payload)
                if (res.isSuccessful) {
                    savedProductIds.value = savedProductIds.value + productId
                    Result.success(true)
                } else {
                    Result.failure(Exception("Save failed"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getSavedProductsList(): Result<List<Product>> = withContext(Dispatchers.IO) {
        val userId = _currentSession.value?.user?.id ?: return@withContext Result.failure(Exception("Auth required"))
        try {
            val response = api.getSavedProducts(RetrofitClient.supabaseAnonKey, getAuthHeader(), userId)
            if (response.isSuccessful && response.body() != null) {
                // Map the ProductSave down to Products
                val list = response.body()!!.mapNotNull { it.products }
                Result.success(list)
            } else {
                Result.failure(Exception("Error loading saves: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ============================================================================
    // REPORT AD ABUSE
    // ============================================================================

    suspend fun submitReport(productId: String, reason: String, description: String?): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val userId = _currentSession.value?.user?.id
            val payload = mutableMapOf(
                "product_id" to productId,
                "reason" to reason,
                "description" to (description ?: "")
            )
            if (userId != null) {
                payload["reporter_id"] = userId
            }
            val res = api.submitReport(RetrofitClient.supabaseAnonKey, getAuthHeader(), payload)
            if (res.isSuccessful) {
                Result.success(Unit)
            } else {
                Result.failure(Exception("Submission unsuccessful"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ============================================================================
    // JOBS OPERATIONS
    // ============================================================================

    suspend fun getJobs(): Result<List<Job>> = withContext(Dispatchers.IO) {
        try {
            val response = api.getJobs(RetrofitClient.supabaseAnonKey)
            if (response.isSuccessful && response.body() != null) {
                val list = response.body()!!
                cachedJobs.value = list
                Result.success(list)
            } else {
                Result.failure(Exception("Failed fetching jobs list"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getShops(): Result<List<Shop>> = withContext(Dispatchers.IO) {
        try {
            val response = api.getShops(RetrofitClient.supabaseAnonKey)
            if (response.isSuccessful && response.body() != null) {
                val list = response.body()!!
                cachedShops.value = list
                Result.success(list)
            } else {
                Result.failure(Exception("Failed fetching shops list"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun createJob(
        title: String,
        companyName: String,
        description: String,
        requirements: String,
        jobType: String,
        minSalary: Double?,
        maxSalary: Double?,
        appMethod: String
    ): Result<Job> = withContext(Dispatchers.IO) {
        val userId = _currentSession.value?.user?.id ?: return@withContext Result.failure(Exception("User must be logged in"))
        try {
            val payload = mutableMapOf<String, Any>(
                "poster_id" to userId,
                "title" to title,
                "company_name" to companyName,
                "description" to description,
                "requirements" to requirements,
                "location_country" to getUserLocationCountry(),
                "location_city" to getUserLocationCity(),
                "job_type" to jobType,
                "application_method" to appMethod,
                "currency_code" to getPreferredCurrency(),
                "status" to "active"
            )
            if (minSalary != null) payload["salary_min"] = minSalary
            if (maxSalary != null) payload["salary_max"] = maxSalary

            val response = api.createJob(RetrofitClient.supabaseAnonKey, getAuthHeader(), payload)
            if (response.isSuccessful && !response.body().isNullOrEmpty()) {
                Result.success(response.body()!![0])
            } else {
                Result.failure(Exception("Job compilation query error"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ============================================================================
    // SELLER CREATE POSTINGS
    // ============================================================================

    suspend fun createProduct(
        title: String,
        description: String,
        categoryId: String,
        price: Double,
        condition: String,
        quantity: Int,
        commentsEnabled: Boolean,
        negotiable: Boolean,
        imageUrl: String?
    ): Result<Product> = withContext(Dispatchers.IO) {
        val userId = _currentSession.value?.user?.id ?: return@withContext Result.failure(Exception("Log in required"))
        try {
            val payload = mapOf(
                "seller_id" to userId,
                "title" to title,
                "description" to description,
                "category_id" to categoryId,
                "price_amount" to price,
                "currency_code" to getPreferredCurrency(),
                "country_code" to (if (getUserLocationCountry().contains("United States")) "US" else "INT"),
                "country_name" to getUserLocationCountry(),
                "city" to getUserLocationCity(),
                "condition" to condition,
                "quantity" to quantity,
                "comments_enabled" to commentsEnabled,
                "negotiable" to negotiable,
                "status" to "active"
            )

            val pRes = api.createProduct(RetrofitClient.supabaseAnonKey, getAuthHeader(), payload)
            if (pRes.isSuccessful && !pRes.body().isNullOrEmpty()) {
                val createdProd = pRes.body()!![0]
                
                // Add mapping for product image if exists
                if (!imageUrl.isNullOrEmpty()) {
                    val imgPayload = mapOf(
                        "product_id" to createdProd.id,
                        "storage_path" to imageUrl,
                        "sort_order" to 0
                    )
                    api.addProductImages(RetrofitClient.supabaseAnonKey, getAuthHeader(), imgPayload)
                }

                // Load product again with children
                val singlePRes = api.getProducts(RetrofitClient.supabaseAnonKey, select = "*,profiles(*),product_images(*)")
                val updatedProd = if (singlePRes.isSuccessful) {
                    singlePRes.body()?.find { it.id == createdProd.id } ?: createdProd
                } else createdProd

                Result.success(updatedProd)
            } else {
                Result.failure(Exception("Failed creating product listing"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ============================================================================
    // CHATS & SECURE CONVERSATIONS
    // ============================================================================

    suspend fun getChats(): Result<List<Chat>> = withContext(Dispatchers.IO) {
        try {
            val response = api.getUserChats(RetrofitClient.supabaseAnonKey, getAuthHeader())
            if (response.isSuccessful && response.body() != null) {
                val enhancedList = response.body()!!.map { enhanceChat(it) }
                Result.success(enhancedList)
            } else {
                Result.failure(Exception("Failed getting conversations list"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getMessages(chatId: String): Result<List<Message>> = withContext(Dispatchers.IO) {
        try {
            val response = api.getChatMessages(RetrofitClient.supabaseAnonKey, getAuthHeader(), chatId)
            if (response.isSuccessful && response.body() != null) {
                val parsedList = response.body()!!.map { parseMessage(it) }
                
                // Clear unread count when reading messages
                prefs.edit().putInt("chat_meta_${chatId}_unread_count", 0).apply()
                
                Result.success(parsedList)
            } else {
                Result.failure(Exception("Failed getting messages"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sendMessage(
        chatId: String,
        content: String,
        messageType: String = "text",
        replyToMessageId: String? = null,
        attachmentUrl: String? = null,
        attachmentName: String? = null,
        attachmentMimeType: String? = null,
        attachmentSizeBytes: Long? = null
    ): Result<Message> = withContext(Dispatchers.IO) {
        val userId = _currentSession.value?.user?.id ?: return@withContext Result.failure(Exception("Not authorized"))
        try {
            // Encode attachments inside content to stay robustly compatible with standard schema.sql Columns
            val finalContent = if (attachmentUrl != null) {
                "[attachment:url=$attachmentUrl;name=$attachmentName;mime=$attachmentMimeType;size=$attachmentSizeBytes] $content"
            } else {
                content
            }
            
            val payload = mapOf(
                "chat_id" to chatId,
                "sender_id" to userId,
                "content" to finalContent,
                "message_type" to "text"
            )
            val response = api.sendMessage(RetrofitClient.supabaseAnonKey, getAuthHeader(), payload)
            if (response.isSuccessful && !response.body().isNullOrEmpty()) {
                val rawMsg = response.body()!![0]
                val profile = _currentProfile.value
                val parsedMsg = parseMessage(rawMsg.copy(profiles = profile))
                
                // Track last message details globally in shared settings
                saveLastMsg(chatId, content, parsedMsg.createdAt)
                
                Result.success(parsedMsg)
            } else {
                Result.failure(Exception("Message send failure"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun createChat(productId: String, sellerId: String): Result<Chat> = withContext(Dispatchers.IO) {
        val buyerId = _currentSession.value?.user?.id ?: return@withContext Result.failure(Exception("Sign in required to chat with seller"))
        if (buyerId == sellerId) return@withContext Result.failure(Exception("You cannot chat with yourself about your own product"))
        try {
            // Check if chat already exists
            val existingChats = api.getUserChats(RetrofitClient.supabaseAnonKey, getAuthHeader())
            if (existingChats.isSuccessful && existingChats.body() != null) {
                val matches = existingChats.body()!!.find { chat ->
                    chat.productId == productId && chat.chatParticipants?.any { it.userId == sellerId } == true
                }
                if (matches != null) {
                    return@withContext Result.success(enhanceChat(matches))
                }
            }

            // Create new chat room
            val body = mapOf("product_id" to productId)
            val cRes = api.createChat(RetrofitClient.supabaseAnonKey, getAuthHeader(), body)
            if (cRes.isSuccessful && !cRes.body().isNullOrEmpty()) {
                val chat = cRes.body()!![0]
                
                // Add participants (buyer and seller)
                val p1 = mapOf("chat_id" to chat.id, "user_id" to buyerId)
                val p2 = mapOf("chat_id" to chat.id, "user_id" to sellerId)
                api.addChatParticipant(RetrofitClient.supabaseAnonKey, getAuthHeader(), p1)
                api.addChatParticipant(RetrofitClient.supabaseAnonKey, getAuthHeader(), p2)

                // Store metadata locally
                prefs.edit().apply {
                    putString("chat_meta_${chat.id}_type", "product_inquiry")
                    apply()
                }

                // Retrieve room again fully loaded
                val reload = api.getUserChats(RetrofitClient.supabaseAnonKey, getAuthHeader())
                val chatInList = reload.body()?.find { it.id == chat.id } ?: chat
                val completeChat = enhanceChat(chatInList)
                
                Result.success(completeChat)
            } else {
                Result.failure(Exception("Failed initializing chat room"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun createChatForJob(jobId: String, employerId: String): Result<Chat> = withContext(Dispatchers.IO) {
        val buyerId = _currentSession.value?.user?.id ?: return@withContext Result.failure(Exception("Sign in required to message employer"))
        if (buyerId == employerId) return@withContext Result.failure(Exception("You cannot chat with yourself about your own job posting"))
        try {
            // See if we have an existing job chat between these users for this job
            val existingChats = api.getUserChats(RetrofitClient.supabaseAnonKey, getAuthHeader())
            if (existingChats.isSuccessful && existingChats.body() != null) {
                val matches = existingChats.body()!!.find { chat ->
                    val isJobChat = prefs.getString("chat_meta_${chat.id}_type", "") == "job_inquiry"
                    val isSameJob = prefs.getString("chat_meta_${chat.id}_job_id", "") == jobId
                    isJobChat && isSameJob && chat.chatParticipants?.any { it.userId == employerId } == true
                }
                if (matches != null) {
                    val enhanced = enhanceChat(matches)
                    return@withContext Result.success(enhanced)
                }
            }

            // Create new generic chat room (productId = null)
            val body = emptyMap<String, String>()
            val cRes = api.createChat(RetrofitClient.supabaseAnonKey, getAuthHeader(), body)
            if (cRes.isSuccessful && !cRes.body().isNullOrEmpty()) {
                val chat = cRes.body()!![0]
                
                // Add participants (applicant and employer)
                val p1 = mapOf("chat_id" to chat.id, "user_id" to buyerId)
                val p2 = mapOf("chat_id" to chat.id, "user_id" to employerId)
                api.addChatParticipant(RetrofitClient.supabaseAnonKey, getAuthHeader(), p1)
                api.addChatParticipant(RetrofitClient.supabaseAnonKey, getAuthHeader(), p2)

                // Store metadata locally
                prefs.edit().apply {
                    putString("chat_meta_${chat.id}_type", "job_inquiry")
                    putString("chat_meta_${chat.id}_job_id", jobId)
                    apply()
                }

                // Retrieve room again fully loaded
                val reload = api.getUserChats(RetrofitClient.supabaseAnonKey, getAuthHeader())
                val chatInList = reload.body()?.find { it.id == chat.id } ?: chat
                val completeChat = enhanceChat(chatInList)
                
                Result.success(completeChat)
            } else {
                Result.failure(Exception("Failed initializing job inquiry chat"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun createChatForShop(shopId: String, ownerId: String): Result<Chat> = withContext(Dispatchers.IO) {
        val buyerId = _currentSession.value?.user?.id ?: return@withContext Result.failure(Exception("Sign in required to message shop"))
        if (buyerId == ownerId) return@withContext Result.failure(Exception("You cannot chat with yourself about your own shop"))
        try {
            // See if we have an existing shop chat between these users for this shop
            val existingChats = api.getUserChats(RetrofitClient.supabaseAnonKey, getAuthHeader())
            if (existingChats.isSuccessful && existingChats.body() != null) {
                val matches = existingChats.body()!!.find { chat ->
                    val isShopChat = prefs.getString("chat_meta_${chat.id}_type", "") == "shop_chat"
                    val isSameShop = prefs.getString("chat_meta_${chat.id}_shop_id", "") == shopId
                    isShopChat && isSameShop && chat.chatParticipants?.any { it.userId == ownerId } == true
                }
                if (matches != null) {
                    val enhanced = enhanceChat(matches)
                    return@withContext Result.success(enhanced)
                }
            }

            // Create new generic chat room (productId = null)
            val body = emptyMap<String, String>()
            val cRes = api.createChat(RetrofitClient.supabaseAnonKey, getAuthHeader(), body)
            if (cRes.isSuccessful && !cRes.body().isNullOrEmpty()) {
                val chat = cRes.body()!![0]
                
                // Add participants (buyer and shop owner)
                val p1 = mapOf("chat_id" to chat.id, "user_id" to buyerId)
                val p2 = mapOf("chat_id" to chat.id, "user_id" to ownerId)
                api.addChatParticipant(RetrofitClient.supabaseAnonKey, getAuthHeader(), p1)
                api.addChatParticipant(RetrofitClient.supabaseAnonKey, getAuthHeader(), p2)

                // Store metadata locally
                prefs.edit().apply {
                    putString("chat_meta_${chat.id}_type", "shop_chat")
                    putString("chat_meta_${chat.id}_shop_id", shopId)
                    apply()
                }

                // Retrieve room again fully loaded
                val reload = api.getUserChats(RetrofitClient.supabaseAnonKey, getAuthHeader())
                val chatInList = reload.body()?.find { it.id == chat.id } ?: chat
                val completeChat = enhanceChat(chatInList)
                
                Result.success(completeChat)
            } else {
                Result.failure(Exception("Failed initializing shop chat"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // Chat local preference modifiers
    fun toggleMuteChat(chatId: String, isMuted: Boolean) {
        prefs.edit().putBoolean("chat_meta_${chatId}_muted", isMuted).apply()
    }

    fun toggleArchiveChat(chatId: String, isArchived: Boolean) {
        prefs.edit().putBoolean("chat_meta_${chatId}_archived", isArchived).apply()
    }

    fun toggleBlockUser(chatId: String, isBlocked: Boolean) {
        prefs.edit().putBoolean("chat_meta_${chatId}_blocked", isBlocked).apply()
    }

    fun saveDraft(chatId: String, text: String) {
        prefs.edit().putString("chat_draft_${chatId}", text).apply()
    }

    fun getDraft(chatId: String): String {
        return prefs.getString("chat_draft_${chatId}", "") ?: ""
    }

    fun saveLastMsg(chatId: String, text: String, time: String) {
        prefs.edit().apply {
            putString("chat_meta_${chatId}_last_msg", text)
            putString("chat_meta_${chatId}_last_time", time)
            
            // Increment unread count for other recipient simulation if needed, or track locally
            val cur = prefs.getInt("chat_meta_${chatId}_unread_count", 0)
            putInt("chat_meta_${chatId}_unread_count", cur + 1)
            apply()
        }
    }

    fun enhanceChat(chat: Chat): Chat {
        val type = prefs.getString("chat_meta_${chat.id}_type", if (chat.productId != null) "product_inquiry" else "direct_message") ?: "direct_message"
        val shopId = prefs.getString("chat_meta_${chat.id}_shop_id", null)
        val jobId = prefs.getString("chat_meta_${chat.id}_job_id", null)
        val applicationId = prefs.getString("chat_meta_${chat.id}_app_id", null)
        val isMuted = prefs.getBoolean("chat_meta_${chat.id}_muted", false)
        val isArchived = prefs.getBoolean("chat_meta_${chat.id}_archived", false)
        val isBlocked = prefs.getBoolean("chat_meta_${chat.id}_blocked", false)
        val unreadCount = prefs.getInt("chat_meta_${chat.id}_unread_count", 0)
        
        // Find cached job/shop
        val matchedJob = cachedJobs.value.find { it.id == jobId }
        val matchedShop = cachedShops.value.find { it.id == shopId }
        
        // Fetch last message details from metadata
        val lastMessageText = prefs.getString("chat_meta_${chat.id}_last_msg", null)
        val lastMessageTimeStr = prefs.getString("chat_meta_${chat.id}_last_time", null)

        return chat.copy(
            type = type,
            shopId = shopId,
            jobId = jobId,
            applicationId = applicationId,
            shops = matchedShop,
            jobs = matchedJob,
            isMuted = isMuted,
            isArchived = isArchived,
            isBlocked = isBlocked,
            unreadCount = unreadCount,
            lastMessage = lastMessageText,
            lastMessageTime = lastMessageTimeStr
        )
    }

    fun parseMessage(msg: Message): Message {
        if (msg.content.startsWith("[attachment:")) {
            try {
                val closeBrace = msg.content.indexOf("]")
                if (closeBrace != -1) {
                    val metaStr = msg.content.substring(12, closeBrace)
                    val actualContent = msg.content.substring(closeBrace + 1).trim()
                    
                    var url: String? = null
                    var name: String? = null
                    var mime: String? = null
                    var size: Long? = null
                    
                    val parts = metaStr.split(";")
                    for (part in parts) {
                        val kv = part.split("=")
                        if (kv.size == 2) {
                            val k = kv[0]
                            val v = kv[1]
                            when (k) {
                                "url" -> url = v
                                "name" -> name = v
                                "mime" -> mime = v
                                "size" -> size = v.toLongOrNull()
                            }
                        }
                    }
                    
                    return msg.copy(
                        content = actualContent,
                        messageType = mime?.substringBefore("/") ?: "file",
                        attachmentUrl = url,
                        attachmentName = name,
                        attachmentMimeType = mime,
                        attachmentSizeBytes = size ?: 0L,
                        status = "seen"
                    )
                }
            } catch (e: Exception) {
                // Fallback to original
            }
        }
        return msg
    }

    suspend fun createShop(name: String, slug: String, description: String, city: String, countryCode: String): Result<Shop> = withContext(Dispatchers.IO) {
        val userId = _currentSession.value?.user?.id ?: return@withContext Result.failure(Exception("Authorization required"))
        try {
            val payload = mapOf(
                "owner_id" to userId,
                "shop_name" to name,
                "shop_slug" to slug,
                "description" to description,
                "city" to city,
                "country_code" to countryCode
            )
            val response = api.createShop(RetrofitClient.supabaseAnonKey, getAuthHeader(), payload)
            if (response.isSuccessful && !response.body().isNullOrEmpty()) {
                // Update profile as a seller locally too
                _currentProfile.value = _currentProfile.value?.copy(isSeller = true)
                Result.success(response.body()!![0])
            } else {
                Result.failure(Exception("Failed creating shop profile. Name may be taken."))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateProfile(username: String?, fullName: String?, bio: String?, avatarUrl: String?): Result<Profile> = withContext(Dispatchers.IO) {
        val userId = _currentSession.value?.user?.id ?: return@withContext Result.failure(Exception("Not logged in"))
        try {
            val payload = mutableMapOf<String, String>()
            if (username != null) payload["username"] = username
            if (fullName != null) payload["full_name"] = fullName
            if (bio != null) payload["bio"] = bio
            if (avatarUrl != null) payload["avatar_url"] = avatarUrl
            
            val response = api.updateProfile(RetrofitClient.supabaseAnonKey, getAuthHeader(), "eq.$userId", payload)
            if (response.isSuccessful && !response.body().isNullOrEmpty()) {
                val updated = response.body()!![0]
                _currentProfile.value = updated
                
                prefs.edit()
                    .putString("username", updated.username ?: updated.email.substringBefore("@"))
                    .putString("full_name", updated.fullName ?: "")
                    .putString("avatar_url", updated.avatarUrl)
                    .apply()
                
                // Trigger profile completion achievement
                if (!bio.isNullOrBlank()) {
                    incrementAchievementProgress("bio_completed", 1, "Storyteller", "Add a custom bio text outlining your seller story or professional expertise")
                }
                
                Result.success(updated)
            } else {
                Result.failure(Exception("Failed updating profile settings: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ============================================================================
    // EXTENDED PROFILE HUB SYSTEMS: CORES (REFERRALS, REWARDS, PROMOS, MILESTONES)
    // ============================================================================

    suspend fun loadRewardsAndReferrals(userId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val apiKey = RetrofitClient.supabaseAnonKey
            val authHeader = getAuthHeader()
            
            // 1. Fetch Referral Code or generate one if empty
            val refCodesRes = api.getReferralCodes(apiKey, authHeader, "eq.$userId")
            if (refCodesRes.isSuccessful) {
                val codes = refCodesRes.body()
                if (!codes.isNullOrEmpty()) {
                    _userReferralCode.value = codes[0]
                } else {
                    // Generate new code
                    val usernameClean = _currentProfile.value?.username?.replace("\\s+".toRegex(), "")?.uppercase() ?: "USER"
                    val generatedCode = "SELLORA-${usernameClean}-${(1000..9999).random()}"
                    try {
                        api.createReferralCode(apiKey, authHeader, mapOf("user_id" to userId, "code" to generatedCode))
                        _userReferralCode.value = ReferralCode(userId = userId, code = generatedCode)
                    } catch (e: Exception) {
                        _userReferralCode.value = ReferralCode(userId = userId, code = "SELLORA-${userId.take(5).uppercase()}")
                    }
                }
            }

            // 2. Fetch Wallet or create one if empty
            val walletRes = api.getRewardWallet(apiKey, authHeader, "eq.$userId")
            if (walletRes.isSuccessful) {
                val wallets = walletRes.body()
                if (!wallets.isNullOrEmpty()) {
                    _userWallet.value = wallets[0]
                } else {
                    // Create wallet
                    try {
                        api.createRewardWallet(apiKey, authHeader, mapOf("user_id" to userId, "boost_credits" to 0, "featured_listing_credits" to 0, "promo_credit_balance" to 0.0))
                        _userWallet.value = RewardWallet(userId = userId, boostCredits = 0, featuredListingCredits = 0, promoCreditBalance = 0.0)
                    } catch (e: Exception) {
                        // fallback
                        _userWallet.value = RewardWallet(userId = userId, boostCredits = 0, featuredListingCredits = 0, promoCreditBalance = 0.0)
                    }
                }
            }

            // 3. Fetch Referrals list
            val referralsRes = api.getReferrals(apiKey, authHeader, "eq.$userId")
            if (referralsRes.isSuccessful) {
                _userReferrals.value = referralsRes.body() ?: emptyList()
            }

            // 4. Fetch User achievements or initialize standard achievements
            val achievementsRes = api.getAchievements(apiKey, authHeader, "eq.$userId")
            if (achievementsRes.isSuccessful) {
                val loadedList = achievementsRes.body()
                if (!loadedList.isNullOrEmpty()) {
                    _userAchievements.value = loadedList
                } else {
                    // Initialize achievements
                    val initialList = listOf(
                        UserAchievement(userId = userId, achievementKey = "auth_created", title = "Account Hub Owner", description = "Successfully registered your account on Sellora Marketplace", progressCurrent = 1, progressTarget = 1, unlocked = true),
                        UserAchievement(userId = userId, achievementKey = "email_verified", title = "Credible Identity", description = "Verify your email address for account security and trust", progressCurrent = if (_currentProfile.value?.isEmailVerified == true) 1 else 0, progressTarget = 1, unlocked = _currentProfile.value?.isEmailVerified == true),
                        UserAchievement(userId = userId, achievementKey = "first_post", title = "First Listing Placed", description = "Post your first product marketplace listing for buyers", progressCurrent = 0, progressTarget = 1, unlocked = false),
                        UserAchievement(userId = userId, achievementKey = "first_comment", title = "Engaging Voice", description = "Post your first product question or comment", progressCurrent = 0, progressTarget = 1, unlocked = false),
                        UserAchievement(userId = userId, achievementKey = "first_chat", title = "Business Talk", description = "Initiate your first live chat discussion with a buyer or poster", progressCurrent = 0, progressTarget = 1, unlocked = false),
                        UserAchievement(userId = userId, achievementKey = "shop_completed", title = "Shopkeeper Onboarded", description = "Create your own customized shop setup profile", progressCurrent = if (_currentProfile.value?.isSeller == true) 1 else 0, progressTarget = 1, unlocked = _currentProfile.value?.isSeller == true),
                        UserAchievement(userId = userId, achievementKey = "refer_20_users", title = "Master Recruiter", description = "Unlock a free boost by successfully referring 20 registered users", progressCurrent = 0, progressTarget = 20, unlocked = false)
                    )
                    
                    for (ach in initialList) {
                        try {
                            api.insertAchievement(apiKey, authHeader, mapOf(
                                "user_id" to ach.userId,
                                "achievement_key" to ach.achievementKey,
                                "title" to ach.title,
                                "description" to ach.description,
                                "progress_current" to ach.progressCurrent,
                                "progress_target" to ach.progressTarget!!,
                                "unlocked" to ach.unlocked
                            ))
                        } catch (e: Exception) {
                            // ignore individual creation errors
                        }
                    }
                    _userAchievements.value = initialList
                }
            }

            // 5. Fetch transactions
            val txRes = api.getRewardTransactions(apiKey, authHeader, "eq.$userId")
            if (txRes.isSuccessful) {
                _userTransactions.value = txRes.body() ?: emptyList()
            }

            // 6. Fetch user promo codes
            val userPromosRes = api.getUserPromoCodes(apiKey, authHeader, "eq.$userId")
            if (userPromosRes.isSuccessful) {
                _userPromoCodes.value = userPromosRes.body() ?: emptyList()
            }

            // Trigger dynamic re-evaluation
            evaluateReferralsAndAchievementsLocally()

            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun evaluateReferralsAndAchievementsLocally() {
        val userId = _currentSession.value?.user?.id ?: return
        val apiKey = RetrofitClient.supabaseAnonKey
        val authHeader = getAuthHeader()

        // 1. Count qualified referrals (registered status)
        val totalQualified = _userReferrals.value.count { it.status == "registered" || it.status == "qualified" || it.status == "rewarded" }

        // Find the "refer_20_users" achievement
        val achievements = _userAchievements.value.toMutableList()
        val index = achievements.indexOfFirst { it.achievementKey == "refer_20_users" }
        if (index != -1) {
            val ach = achievements[index]
            val hasUnlockedNow = totalQualified >= 20 && !ach.unlocked
            if (ach.progressCurrent != totalQualified || hasUnlockedNow) {
                val updatedAch = ach.copy(
                    progressCurrent = totalQualified,
                    unlocked = totalQualified >= 20 || ach.unlocked,
                    unlockedAt = if (totalQualified >= 20 && !ach.unlocked) java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).format(java.util.Date()) else ach.unlockedAt
                )
                achievements[index] = updatedAch
                _userAchievements.value = achievements

                // Persist achievement update on database
                try {
                    api.updateAchievement(apiKey, authHeader, "eq.${ach.id ?: ""}", mapOf(
                        "progress_current" to totalQualified,
                        "unlocked" to updatedAch.unlocked
                    ))
                } catch (e: Exception) {
                    // ignore
                }

                // If unlocked just now, grant the 1 Free Boost reward!
                if (hasUnlockedNow) {
                    grantRewardBoost(userId, "referral_reward", "Completed Master Recruiter milestone (20 referrals)!")
                }
            }
        }
    }

    suspend fun grantRewardBoost(userId: String, sourceType: String, desc: String) {
        val apiKey = RetrofitClient.supabaseAnonKey
        val authHeader = getAuthHeader()

        // Increment boost_credits in wallet
        val wallet = _userWallet.value
        if (wallet != null) {
            val newCredits = wallet.boostCredits + 1
            _userWallet.value = wallet.copy(boostCredits = newCredits)
            try {
                api.updateRewardWallet(apiKey, authHeader, "eq.${wallet.id ?: ""}", mapOf(
                    "boost_credits" to newCredits
                ))
            } catch (e: Exception) {
                // ignore
            }
        }

        // Add reward transaction
        try {
            api.createRewardTransaction(apiKey, authHeader, mapOf(
                "user_id" to userId,
                "source_type" to sourceType,
                "reward_type" to "boost_credit",
                "amount" to 1,
                "description" to desc
            ))
            
            // Reload transaction list
            val txRes = api.getRewardTransactions(apiKey, authHeader, "eq.$userId")
            if (txRes.isSuccessful) {
                _userTransactions.value = txRes.body() ?: emptyList()
            }
        } catch (e: Exception) {
            // ignore
        }
    }

    suspend fun inviteFriendByEmail(email: String): Result<String> = withContext(Dispatchers.IO) {
        val userId = _currentSession.value?.user?.id ?: return@withContext Result.failure(Exception("Access denied. Please sign in."))
        val apiKey = RetrofitClient.supabaseAnonKey
        val authHeader = getAuthHeader()

        // 1. Validate email syntax
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            return@withContext Result.failure(Exception("Invalid email format. Please check your spelling."))
        }

        // 2. Prevent self-referrals
        if (email.lowercase() == _currentProfile.value?.email?.lowercase()) {
            return@withContext Result.failure(Exception("You cannot refer your own email address!"))
        }

        // 3. Prevent repeated invites to the same person
        if (_userReferrals.value.any { it.inviteeEmail.lowercase() == email.lowercase() }) {
            return@withContext Result.failure(Exception("You have already invited $email! Try inviting another friend."))
        }

        try {
            // Store referral row in Supabase
            val refCode = _userReferralCode.value?.code ?: "SELLORA-GUEST"
            val response = api.createReferral(apiKey, authHeader, mapOf(
                "inviter_user_id" to userId,
                "invitee_email" to email,
                "referral_code" to refCode,
                "status" to "email_sent", // simulating invitation sent
                "email_sent_at" to java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).format(java.util.Date())
            ))

            // Load referrals again
            val referralsRes = api.getReferrals(apiKey, authHeader, "eq.$userId")
            if (referralsRes.isSuccessful) {
                _userReferrals.value = referralsRes.body() ?: emptyList()
            }

            // Unlock invitation milestone locally/on-server
            incrementAchievementProgress("first_friend_invited", 1, "First Friend Invited", "Successfully sent your first email referral invitation to a friend")

            Result.success("Invitation successfully sent to $email!")
        } catch (e: Exception) {
            Result.failure(Exception("Error sending invitation. Connection issue."))
        }
    }

    suspend fun incrementAchievementProgress(key: String, increment: Int, defaultTitle: String, defaultDesc: String) {
        val userId = _currentSession.value?.user?.id ?: return
        val apiKey = RetrofitClient.supabaseAnonKey
        val authHeader = getAuthHeader()

        val achievements = _userAchievements.value.toMutableList()
        val index = achievements.indexOfFirst { it.achievementKey == key }
        if (index != -1) {
            val ach = achievements[index]
            val maxProg = ach.progressTarget ?: 1
            val newProg = (ach.progressCurrent + increment).coerceAtMost(maxProg)
            val isUnlockedNow = newProg >= maxProg && !ach.unlocked
            
            val updatedAch = ach.copy(
                progressCurrent = newProg,
                unlocked = if (isUnlockedNow) true else ach.unlocked,
                unlockedAt = if (isUnlockedNow) java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).format(java.util.Date()) else ach.unlockedAt
            )
            achievements[index] = updatedAch
            _userAchievements.value = achievements

            try {
                api.updateAchievement(apiKey, authHeader, "eq.${ach.id ?: ""}", mapOf(
                    "progress_current" to newProg,
                    "unlocked" to updatedAch.unlocked
                ))
            } catch (a: Exception) {
                // ignore
            }
        } else {
            // Pre-create achievement if not available
            val newAch = UserAchievement(
                userId = userId,
                achievementKey = key,
                title = defaultTitle,
                description = defaultDesc,
                progressCurrent = increment,
                progressTarget = 1,
                unlocked = increment >= 1,
                unlockedAt = if (increment >= 1) java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).format(java.util.Date()) else null
            )
            try {
                api.insertAchievement(apiKey, authHeader, mapOf(
                    "user_id" to userId,
                    "achievement_key" to key,
                    "title" to defaultTitle,
                    "description" to defaultDesc,
                    "progress_current" to increment,
                    "progress_target" to 1,
                    "unlocked" to (increment >= 1)
                ))
            } catch (ex: Exception) {
                // ignore
            }
            // reload
            val achievementsRes = api.getAchievements(apiKey, authHeader, "eq.$userId")
            if (achievementsRes.isSuccessful) {
                _userAchievements.value = achievementsRes.body() ?: emptyList()
            }
        }
    }

    suspend fun applyPromoCode(codeStr: String): Result<String> = withContext(Dispatchers.IO) {
        val userId = _currentSession.value?.user?.id ?: return@withContext Result.failure(Exception("Access denied. Please sign in."))
        val apiKey = RetrofitClient.supabaseAnonKey
        val authHeader = getAuthHeader()

        val pCode = codeStr.trim().uppercase()
        if (pCode.isEmpty()) {
            return@withContext Result.failure(Exception("Please enter a valid promo code string!"))
        }

        try {
            // Search database promos
            val promosRes = api.getPromoCodes(apiKey, authHeader)
            if (promosRes.isSuccessful) {
                val promos = promosRes.body()
                val matchedPromo = promos?.find { it.code.trim().uppercase() == pCode && it.isActive }
                if (matchedPromo != null) {
                    val userPromos = _userPromoCodes.value
                    if (userPromos.any { it.promoDetails?.code?.trim()?.uppercase() == pCode && it.status == "redeemed" }) {
                        return@withContext Result.failure(Exception("This promo code has already been successfully redeemed on your account!"))
                    }

                    when (matchedPromo.rewardType.lowercase()) {
                        "free_boost" -> {
                            grantRewardBoost(userId, "promo_code", "Redeemed Promo: $pCode")
                        }
                        "featured_listing" -> {
                            val wallet = _userWallet.value
                            if (wallet != null) {
                                val newFeatured = wallet.featuredListingCredits + 1
                                _userWallet.value = wallet.copy(featuredListingCredits = newFeatured)
                                try {
                                    api.updateRewardWallet(apiKey, authHeader, "eq.${wallet.id ?: ""}", mapOf("featured_listing_credits" to newFeatured))
                                } catch (e: Exception) {}
                            }
                            api.createRewardTransaction(apiKey, authHeader, mapOf(
                                "user_id" to userId,
                                "source_type" to "promo_code",
                                "reward_type" to "featured_credit",
                                "amount" to 1.0,
                                "description" to "Redeemed Featured Listing Promo: $pCode"
                            ))
                        }
                        "discount" -> {
                            val wallet = _userWallet.value
                            if (wallet != null) {
                                val newBalance = wallet.promoCreditBalance + 10.0
                                _userWallet.value = wallet.copy(promoCreditBalance = newBalance)
                                try {
                                    api.updateRewardWallet(apiKey, authHeader, "eq.${wallet.id ?: ""}", mapOf("promo_credit_balance" to newBalance))
                                } catch (e: Exception) {}
                            }
                            api.createRewardTransaction(apiKey, authHeader, mapOf(
                                "user_id" to userId,
                                "source_type" to "promo_code",
                                "reward_type" to "promo_credit",
                                "amount" to 10.0,
                                "description" to "Redeemed $10.00 Credit Promo: $pCode"
                            ))
                        }
                    }

                    try {
                        api.createUserPromoCode(apiKey, authHeader, mapOf(
                            "user_id" to userId,
                            "promo_code_id" to matchedPromo.id!!,
                            "status" to "redeemed",
                            "redeemed_at" to java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).format(java.util.Date())
                        ))
                    } catch (e: Exception) {}

                    val userPromosRes = api.getUserPromoCodes(apiKey, authHeader, "eq.$userId")
                    if (userPromosRes.isSuccessful) {
                        _userPromoCodes.value = userPromosRes.body() ?: emptyList()
                    }

                    val txRes = api.getRewardTransactions(apiKey, authHeader, "eq.$userId")
                    if (txRes.isSuccessful) {
                        _userTransactions.value = txRes.body() ?: emptyList()
                    }

                    return@withContext Result.success("Successfully redeemed promo code! Reward applied to your Wallet.")
                }
            }

            Result.failure(Exception("Invalid promo code. Please enter a valid, active promo code."))
        } catch (e: Exception) {
            Result.failure(Exception("Redemption error. Database offline."))
        }
    }

    suspend fun boostProductListing(productId: String): Result<String> = withContext(Dispatchers.IO) {
        val userId = _currentSession.value?.user?.id ?: return@withContext Result.failure(Exception("Access denied."))
        val apiKey = RetrofitClient.supabaseAnonKey
        val authHeader = getAuthHeader()

        val wallet = _userWallet.value ?: return@withContext Result.failure(Exception("Wallet not found."))
        if (wallet.boostCredits <= 0) {
            return@withContext Result.failure(Exception("You have 0 Free Boosts available. Refer friends or redeem promo codes to earn boosts!"))
        }

        try {
            // Deduct boost credit
            val newCredits = wallet.boostCredits - 1
            _userWallet.value = wallet.copy(boostCredits = newCredits)
            api.updateRewardWallet(apiKey, authHeader, "eq.${wallet.id ?: ""}", mapOf("boost_credits" to newCredits))

            // Add use transaction log
            api.createRewardTransaction(apiKey, authHeader, mapOf(
                "user_id" to userId,
                "source_type" to "boost_use",
                "reward_type" to "boost_credit",
                "amount" to -1.0,
                "description" to "Used 1 Boost Credit on Product Listing ID: $productId"
            ))

            // Reload transactions
            val txRes = api.getRewardTransactions(apiKey, authHeader, "eq.$userId")
            if (txRes.isSuccessful) {
                _userTransactions.value = txRes.body() ?: emptyList()
            }

            Result.success("Success! This listing has been successfully boosted for 7 days!")
        } catch (e: Exception) {
            Result.failure(Exception("Error boosting item: ${e.message}"))
        }
    }
}
