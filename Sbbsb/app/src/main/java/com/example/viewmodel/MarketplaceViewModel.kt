package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.*
import com.example.data.repository.MarketplaceRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class MarketplaceViewModel(private val repository: MarketplaceRepository) : ViewModel() {

    // Global loading indicators (for Skeletons)
    private val _homeLoading = MutableStateFlow(false)
    val homeLoading: StateFlow<Boolean> = _homeLoading.asStateFlow()

    private val _searchLoading = MutableStateFlow(false)
    val searchLoading: StateFlow<Boolean> = _searchLoading.asStateFlow()

    private val _detailLoading = MutableStateFlow(false)
    val detailLoading: StateFlow<Boolean> = _detailLoading.asStateFlow()

    private val _jobsLoading = MutableStateFlow(false)
    val jobsLoading: StateFlow<Boolean> = _jobsLoading.asStateFlow()

    private val _isSubmitting = MutableStateFlow(false)
    val isSubmitting: StateFlow<Boolean> = _isSubmitting.asStateFlow()

    // Lists
    private val _categories = MutableStateFlow<List<Category>>(emptyList())
    val categories: StateFlow<List<Category>> = _categories.asStateFlow()

    private val _products = MutableStateFlow<List<Product>>(emptyList())
    val products: StateFlow<List<Product>> = _products.asStateFlow()

    private val _searchResults = MutableStateFlow<List<Product>>(emptyList())
    val searchResults: StateFlow<List<Product>> = _searchResults.asStateFlow()

    private val _jobs = MutableStateFlow<List<Job>>(emptyList())
    val jobs: StateFlow<List<Job>> = _jobs.asStateFlow()

    // Active screen targets
    private val _selectedProduct = MutableStateFlow<Product?>(null)
    val selectedProduct: StateFlow<Product?> = _selectedProduct.asStateFlow()

    private val _activeComments = MutableStateFlow<List<ProductComment>>(emptyList())
    val activeComments: StateFlow<List<ProductComment>> = _activeComments.asStateFlow()

    private val _savedProducts = MutableStateFlow<List<Product>>(emptyList())
    val savedProducts: StateFlow<List<Product>> = _savedProducts.asStateFlow()

    private val _activeShop = MutableStateFlow<Shop?>(null)
    val activeShop: StateFlow<Shop?> = _activeShop.asStateFlow()

    private val _activeSellerProducts = MutableStateFlow<List<Product>>(emptyList())
    val activeSellerProducts: StateFlow<List<Product>> = _activeSellerProducts.asStateFlow()

    // Currency and region configurations
    private val _currentCurrency = MutableStateFlow("USD")
    val currentCurrency: StateFlow<String> = _currentCurrency.asStateFlow()

    private val _currentCountry = MutableStateFlow("United States")
    val currentCountry: StateFlow<String> = _currentCountry.asStateFlow()

    private val _currentCity = MutableStateFlow("San Francisco")
    val currentCity: StateFlow<String> = _currentCity.asStateFlow()

    val savedProductIds: StateFlow<Set<String>> = repository.savedProductIds
    val currentProfile: StateFlow<Profile?> = repository.currentProfile

    // Error and Success states
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _success = MutableStateFlow<String?>(null)
    val success: StateFlow<String?> = _success.asStateFlow()

    // Shops list and Search History integrations
    private val _allShops = MutableStateFlow<List<Shop>>(emptyList())
    val allShops: StateFlow<List<Shop>> = _allShops.asStateFlow()

    private val _searchHistory = MutableStateFlow<List<String>>(emptyList())
    val searchHistory: StateFlow<List<String>> = _searchHistory.asStateFlow()

    val nearbyProducts: StateFlow<List<Product>> = combine(_products, _allShops, _currentCity, _currentCountry) { productsList, shopsList, city, country ->
        val cityShops = shopsList.filter { it.city?.equals(city, ignoreCase = true) == true }
        val citySellerIds = cityShops.map { it.ownerId }.toSet()
        val filtered = productsList.filter { it.sellerId in citySellerIds }
        if (filtered.isNotEmpty()) {
            filtered
        } else {
            val userCountryCode = if (country.contains("United States")) "US" else "INT"
            productsList.filter { it.countryCode.equals(userCountryCode, ignoreCase = true) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun loadAllShops() {
        viewModelScope.launch {
            repository.getShops()
                .onSuccess { _allShops.value = it }
                .onFailure { /* silent fallback */ }
        }
    }

    fun addSearchQuery(query: String) {
        if (query.isBlank()) return
        val trimmed = query.trim()
        val current = _searchHistory.value.toMutableList()
        current.remove(trimmed)
        current.add(0, trimmed)
        _searchHistory.value = current.take(15)
    }

    fun removeSearchQuery(query: String) {
        val current = _searchHistory.value.toMutableList()
        current.remove(query)
        _searchHistory.value = current
    }

    fun clearSearchHistory() {
        _searchHistory.value = emptyList()
    }

    init {
        _currentCurrency.value = repository.getPreferredCurrency()
        _currentCountry.value = repository.getUserLocationCountry()
        _currentCity.value = repository.getUserLocationCity()

        // Core initialization
        viewModelScope.launch {
            repository.loadExchangeRates()
            fetchCategories()
            loadAllShops()
            fetchHomeFeed()
            fetchJobs()
        }
    }

    fun clearMessages() {
        _error.value = null
        _success.value = null
    }

    fun fetchCategories() {
        viewModelScope.launch {
            repository.getCategories()
                .onSuccess { _categories.value = it }
                .onFailure { _error.value = "Failed to load categories" }
        }
    }

    fun fetchHomeFeed() {
        viewModelScope.launch {
            _homeLoading.value = true
            _error.value = null
            repository.getProducts()
                .onSuccess {
                    _products.value = it
                }
                .onFailure {
                    _error.value = "Could not fetch listings. Make sure your local internet is active."
                }
            _homeLoading.value = false
        }
    }

    fun search(query: String, categorySlug: String? = null) {
        if (query.isNotEmpty()) {
            addSearchQuery(query)
        }
        viewModelScope.launch {
            _searchLoading.value = true
            _error.value = null
            repository.getProducts(categorySlug = categorySlug, searchQuery = query.ifEmpty { null })
                .onSuccess {
                    _searchResults.value = it
                }
                .onFailure {
                    _error.value = "Search error: ${it.message}"
                }
            _searchLoading.value = false
        }
    }

    fun loadProductDetails(productId: String) {
        viewModelScope.launch {
            _detailLoading.value = true
            _error.value = null
            
            // Re-fetch products from list or network detail query
            val found = _products.value.find { it.id == productId } 
                ?: _searchResults.value.find { it.id == productId }
                ?: _savedProducts.value.find { it.id == productId }
                ?: _activeSellerProducts.value.find { it.id == productId }

            if (found != null) {
                _selectedProduct.value = found
                loadComments(productId)
            } else {
                // Network query fallback
                repository.getProducts()
                    .onSuccess { list ->
                        val remoteFound = list.find { it.id == productId }
                        _selectedProduct.value = remoteFound
                        if (remoteFound != null) loadComments(productId)
                    }
                    .onFailure { _error.value = "Product details error" }
            }
            _detailLoading.value = false
        }
    }

    private fun loadComments(productId: String) {
        viewModelScope.launch {
            repository.getComments(productId)
                .onSuccess { _activeComments.value = it }
                .onFailure { _activeComments.value = emptyList() }
        }
    }

    fun postComment(productId: String, text: String) {
        if (text.trim().isEmpty()) return
        
        viewModelScope.launch {
            // Optimistic UI updates
            val activeUser = repository.currentProfile.value
            if (activeUser == null) {
                _error.value = "Auth required"
                return@launch
            }

            val tempComment = ProductComment(
                id = java.util.UUID.randomUUID().toString(),
                productId = productId,
                userId = activeUser.id,
                content = text,
                createdAt = "Just now",
                profiles = activeUser
            )
            // Add to screen list optimistically
            _activeComments.value = _activeComments.value + tempComment

            repository.postComment(productId, text.trim())
                .onSuccess { realComment ->
                    // Replace temp with database version
                    _activeComments.value = _activeComments.value.filter { it.id != tempComment.id } + realComment
                }
                .onFailure {
                    // Revert on failure
                    _activeComments.value = _activeComments.value.filter { it.id != tempComment.id }
                    _error.value = "Failed to submit comment. Authenticate first!"
                }
        }
    }

    fun toggleSave(productId: String) {
        viewModelScope.launch {
            val originallySaved = savedProductIds.value.contains(productId)
            // Optimistic updates on repository variable
            repository.toggleSaveProduct(productId)
                .onSuccess { saved ->
                    _success.value = if (saved) "Added to Saved Items" else "Removed from Saved Items"
                    fetchSavedProducts() // Refresh lists
                }
                .onFailure {
                    _error.value = "Failed to save item. Authentication required."
                }
        }
    }

    fun fetchSavedProducts() {
        viewModelScope.launch {
            repository.getSavedProductsList()
                .onSuccess { _savedProducts.value = it }
                .onFailure { _savedProducts.value = emptyList() }
        }
    }

    fun loadSellerShopAndProducts(ownerId: String) {
        viewModelScope.launch {
            _detailLoading.value = true
            
            // Get Shop
            repository.getShopByOwner(ownerId)
                .onSuccess { _activeShop.value = it }
                .onFailure { _activeShop.value = null }

            // Get Products
            repository.getProducts(ownerId = ownerId)
                .onSuccess { _activeSellerProducts.value = it }
                .onFailure { _activeSellerProducts.value = emptyList() }

            _detailLoading.value = false
        }
    }

    fun submitReport(productId: String, reason: String, description: String) {
        viewModelScope.launch {
            _isSubmitting.value = true
            repository.submitReport(productId, reason, description.ifEmpty { null })
                .onSuccess {
                    _success.value = "Report filed successfully. Thank you for making Sellora secure."
                }
                .onFailure {
                    _error.value = "Report submission failed."
                }
            _isSubmitting.value = false
        }
    }

    // ============================================================================
    // JOBS FEED & CREATION
    // ============================================================================

    fun fetchJobs() {
        viewModelScope.launch {
            _jobsLoading.value = true
            repository.getJobs()
                .onSuccess { _jobs.value = it }
                .onFailure { _error.value = "Could not fetch jobs" }
            _jobsLoading.value = false
        }
    }

    fun createJob(
        title: String,
        company: String,
        requirements: String,
        description: String,
        type: String,
        minSalary: Double?,
        maxSalary: Double?,
        appMethod: String,
        onSuccess: () -> Unit
    ) {
        if (title.isEmpty() || company.isEmpty() || description.isEmpty() || appMethod.isEmpty()) {
            _error.value = "Please fill in all mandatory job parameters."
            return
        }

        viewModelScope.launch {
            _isSubmitting.value = true
            repository.createJob(title, company, description, requirements, type, minSalary, maxSalary, appMethod)
                .onSuccess {
                    _success.value = "Job opening published successfully!"
                    fetchJobs()
                    onSuccess()
                }
                .onFailure {
                    _error.value = "Job publication error: ${it.message}"
                }
            _isSubmitting.value = false
        }
    }

    // ============================================================================
    // CREATE LISTING
    // ============================================================================

    fun createProduct(
        title: String,
        description: String,
        categoryName: String,
        price: Double,
        condition: String,
        quantity: Int,
        commentsEnabled: Boolean,
        negotiable: Boolean,
        imageUrl: String?,
        onSuccess: () -> Unit
    ) {
        if (title.isEmpty() || description.isEmpty() || price <= 0) {
            _error.value = "Please complete all mandatory product fields. Price must be positive."
            return
        }

        viewModelScope.launch {
            _isSubmitting.value = true
            
            // Map category name to ID
            val matchedCat = _categories.value.find { it.name == categoryName }
            if (matchedCat == null) {
                _error.value = "Select a valid product category first."
                _isSubmitting.value = false
                return@launch
            }

            repository.createProduct(
                title = title,
                description = description,
                categoryId = matchedCat.id,
                price = price,
                condition = condition,
                quantity = quantity,
                commentsEnabled = commentsEnabled,
                negotiable = negotiable,
                imageUrl = imageUrl
            ).onSuccess {
                _success.value = "Product listing has been created!"
                fetchHomeFeed()
                onSuccess()
            }.onFailure {
                _error.value = "Error posting product: ${it.message}"
            }
            _isSubmitting.value = false
        }
    }

    fun registerShop(name: String, slug: String, description: String, city: String, countryCode: String, onSuccess: () -> Unit) {
        if (name.isEmpty() || slug.isEmpty()) {
            _error.value = "Name and Web Slug are mandatory."
            return
        }

        viewModelScope.launch {
            _isSubmitting.value = true
            repository.createShop(name, slug, description, city, countryCode)
                .onSuccess {
                    _success.value = "Shop details registered successfully!"
                    onSuccess()
                }
                .onFailure {
                    _error.value = "Error registering shop profile. Slug is likely used."
                }
            _isSubmitting.value = false
        }
    }

    // ============================================================================
    // CURRENCY SWITCHING OPERATIONS
    // ============================================================================

    fun setPreferredCurrency(code: String) {
        repository.setPreferredCurrency(code)
        _currentCurrency.value = code
        // Refresh feeds
        fetchHomeFeed()
        fetchJobs()
    }

    fun updateLocation(country: String, city: String) {
        repository.setLocation(country, city)
        _currentCountry.value = country
        _currentCity.value = city
        // Refresh feeds
        fetchHomeFeed()
    }

    fun formatPrice(amount: Double, originalCurrency: String): String {
        return repository.formatDisplayPrice(amount, originalCurrency)
    }

    fun getCurrencyChoices(): List<String> = listOf("USD", "EUR", "GBP", "NGN", "KES", "INR", "CAD", "AUD")

    fun getCountryChoices(): List<String> = listOf("United States", "Nigeria", "Kenya", "India", "United Kingdom", "Germany", "Canada", "Australia")

    // Onboarding management
    fun isOnboardingCompleted() = repository.isOnboardingCompleted()
    fun setOnboardingCompleted() = repository.setOnboardingCompleted(true)

    // ============================================================================
    // EXTENDED PROFILE & REWARDS & REFERRALS VIEWMODEL BINDINGS
    // ============================================================================

    val userAchievements: StateFlow<List<UserAchievement>> = repository.userAchievements
    val userReferralCode: StateFlow<ReferralCode?> = repository.userReferralCode
    val userReferrals: StateFlow<List<Referral>> = repository.userReferrals
    val userWallet: StateFlow<RewardWallet?> = repository.userWallet
    val userTransactions: StateFlow<List<RewardTransaction>> = repository.userTransactions
    val userPromoCodes: StateFlow<List<UserPromoCode>> = repository.userPromoCodes

    fun updateProfileInfo(username: String, fullName: String, bio: String, avatarUrl: String) {
        viewModelScope.launch {
            _isSubmitting.value = true
            repository.updateProfile(username, fullName, bio, avatarUrl)
                .onSuccess {
                    _success.value = "Profile settings saved successfully!"
                    loadRewardsAndReferrals(it.id)
                }
                .onFailure {
                    _error.value = "Failed saving profile: ${it.message}"
                }
            _isSubmitting.value = false
        }
    }

    fun loadRewardsAndReferrals(userId: String) {
        viewModelScope.launch {
            repository.loadRewardsAndReferrals(userId)
        }
    }

    fun inviteFriend(email: String) {
        viewModelScope.launch {
            _isSubmitting.value = true
            repository.inviteFriendByEmail(email)
                .onSuccess {
                    _success.value = it
                    // Trigger refresh
                    val uid = repository.currentProfile.value?.id
                    if (uid != null) repository.loadRewardsAndReferrals(uid)
                }
                .onFailure {
                    _error.value = it.message
                }
            _isSubmitting.value = false
        }
    }

    fun redeemPromo(codeStr: String) {
        viewModelScope.launch {
            _isSubmitting.value = true
            repository.applyPromoCode(codeStr)
                .onSuccess {
                    _success.value = it
                    // Refresh payload
                    val uid = repository.currentProfile.value?.id
                    if (uid != null) repository.loadRewardsAndReferrals(uid)
                }
                .onFailure {
                    _error.value = it.message
                }
            _isSubmitting.value = false
        }
    }

    fun incrementAchievementProgress(key: String, increment: Int, title: String, desc: String) {
        viewModelScope.launch {
            repository.incrementAchievementProgress(key, increment, title, desc)
        }
    }

    fun boostListing(productId: String, onFinished: (String) -> Unit) {
        viewModelScope.launch {
            _isSubmitting.value = true
            repository.boostProductListing(productId)
                .onSuccess {
                    _success.value = it
                    onFinished(it)
                    // Refresh payload
                    val uid = repository.currentProfile.value?.id
                    if (uid != null) repository.loadRewardsAndReferrals(uid)
                }
                .onFailure {
                    _error.value = it.message
                }
            _isSubmitting.value = false
        }
    }
}
