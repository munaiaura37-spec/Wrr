package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.*
import com.example.data.repository.SellerProfileRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SellerProfileViewModel(
    private val repo: SellerProfileRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(SellerProfileUiState())
    val uiState: StateFlow<SellerProfileUiState> = _uiState.asStateFlow()

    private val _reviews = MutableStateFlow<List<Review>>(emptyList())
    val reviews: StateFlow<List<Review>> = _reviews.asStateFlow()

    private val _badges = MutableStateFlow<List<SellerBadgeAssignment>>(emptyList())
    val badges: StateFlow<List<SellerBadgeAssignment>> = _badges.asStateFlow()

    private val _performance = MutableStateFlow<SellerPerformance?>(null)
    val performance: StateFlow<SellerPerformance?> = _performance.asStateFlow()

    private val _activeListings = MutableStateFlow<List<Product>>(emptyList())
    val activeListings: StateFlow<List<Product>> = _activeListings.asStateFlow()

    private val _soldListings = MutableStateFlow<List<Product>>(emptyList())
    val soldListings: StateFlow<List<Product>> = _soldListings.asStateFlow()

    private val _featuredListings = MutableStateFlow<List<Product>>(emptyList())
    val featuredListings: StateFlow<List<Product>> = _featuredListings.asStateFlow()

    private val _userSettings = MutableStateFlow<UserSettings?>(null)
    val userSettings: StateFlow<UserSettings?> = _userSettings.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    // =========================================================================
    // LOAD FULL SELLER PROFILE (parallel fetches)
    // =========================================================================

    fun loadSellerProfile(
        sellerId: String,
        currentUserId: String?,
        token: String?
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }

            try {
                // Fire all independent requests in parallel
                val profileDeferred = async { repo.getSellerProfile(sellerId) }
                val shopDeferred = async { repo.getShopBySeller(sellerId) }
                val badgesDeferred = async { repo.getSellerBadges(sellerId) }
                val performanceDeferred = async { repo.getSellerPerformance(sellerId) }
                val activeDeferred = async { repo.getSellerActiveListings(sellerId) }
                val featuredDeferred = async { repo.getSellerFeaturedListings(sellerId) }
                val reviewsDeferred = async { repo.getSellerReviews(sellerId) }
                val suspensionsDeferred = async { repo.getActiveSuspensions(sellerId) }

                val isFollowing = if (currentUserId != null && token != null) {
                    async { repo.isFollowing(token, currentUserId, sellerId) }
                } else null
                val isFavorited = if (currentUserId != null && token != null) {
                    async { repo.isFavorited(token, currentUserId, sellerId) }
                } else null
                val isBlocked = if (currentUserId != null && token != null) {
                    async { repo.isBlocked(token, currentUserId, sellerId) }
                } else null

                val profile = profileDeferred.await().getOrNull()
                val shop = shopDeferred.await().getOrNull()
                val assignedBadges = badgesDeferred.await().getOrDefault(emptyList())
                val perf = performanceDeferred.await().getOrNull()
                val active = activeDeferred.await().getOrDefault(emptyList())
                val featured = featuredDeferred.await().getOrDefault(emptyList())
                val reviewList = reviewsDeferred.await().getOrDefault(emptyList())
                val suspensions = suspensionsDeferred.await().getOrDefault(emptyList())

                _badges.value = assignedBadges
                _performance.value = perf
                _activeListings.value = active
                _featuredListings.value = featured
                _reviews.value = reviewList

                _uiState.update {
                    it.copy(
                        profile = profile,
                        shop = shop,
                        badges = assignedBadges,
                        performance = perf,
                        activeListings = active,
                        featuredListings = featured,
                        reviews = reviewList,
                        suspensions = suspensions,
                        isFollowing = isFollowing?.await()?.getOrElse { false } ?: false,
                        isFavorited = isFavorited?.await()?.getOrElse { false } ?: false,
                        isBlocked = isBlocked?.await()?.getOrElse { false } ?: false,
                        isLoading = false
                    )
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, error = e.message) }
            }
        }
    }

    fun loadSoldListings(token: String, sellerId: String) {
        viewModelScope.launch {
            repo.getSellerSoldListings(token, sellerId)
                .onSuccess { _soldListings.value = it }
        }
    }

    fun sortActiveListings(sortOrder: ProductSortOrder, sellerId: String) {
        viewModelScope.launch {
            repo.getSellerActiveListings(sellerId, sortOrder.queryParam)
                .onSuccess { _activeListings.value = it }
        }
    }

    // =========================================================================
    // FOLLOW / UNFOLLOW
    // =========================================================================

    fun toggleFollow(token: String, currentUserId: String, sellerId: String) {
        viewModelScope.launch {
            val current = _uiState.value.isFollowing
            if (current) {
                repo.unfollowSeller(token, currentUserId, sellerId)
                    .onSuccess {
                        _uiState.update { it.copy(isFollowing = false) }
                        _toastMessage.value = "Unfollowed seller"
                    }
                    .onFailure { _toastMessage.value = "Failed to unfollow" }
            } else {
                repo.followSeller(token, currentUserId, sellerId)
                    .onSuccess {
                        _uiState.update { it.copy(isFollowing = true) }
                        _toastMessage.value = "Now following seller"
                    }
                    .onFailure { _toastMessage.value = "Failed to follow" }
            }
        }
    }

    // =========================================================================
    // FAVORITE / UNFAVORITE
    // =========================================================================

    fun toggleFavorite(token: String, userId: String, sellerId: String) {
        viewModelScope.launch {
            val current = _uiState.value.isFavorited
            if (current) {
                repo.unfavoriteSeller(token, userId, sellerId)
                    .onSuccess { _uiState.update { it.copy(isFavorited = false) } }
            } else {
                repo.favoriteSeller(token, userId, sellerId)
                    .onSuccess { _uiState.update { it.copy(isFavorited = true) } }
            }
        }
    }

    // =========================================================================
    // BLOCK / UNBLOCK
    // =========================================================================

    fun blockSeller(token: String, blockerId: String, blockedId: String, reason: String? = null) {
        viewModelScope.launch {
            repo.blockSeller(token, blockerId, blockedId, reason)
                .onSuccess {
                    _uiState.update { it.copy(isBlocked = true) }
                    _toastMessage.value = "Seller blocked"
                }
                .onFailure { _toastMessage.value = "Could not block seller" }
        }
    }

    fun unblockSeller(token: String, blockerId: String, blockedId: String) {
        viewModelScope.launch {
            repo.unblockSeller(token, blockerId, blockedId)
                .onSuccess {
                    _uiState.update { it.copy(isBlocked = false) }
                    _toastMessage.value = "Seller unblocked"
                }
                .onFailure { _toastMessage.value = "Could not unblock seller" }
        }
    }

    // =========================================================================
    // REPORT SELLER
    // =========================================================================

    fun reportSeller(
        token: String,
        reporterId: String,
        reportedSellerId: String,
        reason: String,
        description: String? = null
    ) {
        viewModelScope.launch {
            repo.reportSeller(token, reporterId, reportedSellerId, reason, description)
                .onSuccess { _toastMessage.value = "Report submitted. Thank you." }
                .onFailure { _toastMessage.value = "Report failed. Try again." }
        }
    }

    // =========================================================================
    // REVIEWS
    // =========================================================================

    fun postReview(
        token: String,
        reviewerId: String,
        sellerId: String,
        productId: String?,
        rating: Int,
        title: String?,
        content: String?
    ) {
        viewModelScope.launch {
            repo.postReview(token, reviewerId, sellerId, productId, rating, title, content)
                .onSuccess { review ->
                    _reviews.update { listOf(review) + it }
                    _toastMessage.value = "Review submitted"
                }
                .onFailure { _toastMessage.value = "Could not submit review" }
        }
    }

    fun addSellerReply(token: String, reviewId: String, reply: String) {
        viewModelScope.launch {
            val now = java.time.Instant.now().toString()
            repo.addSellerReply(token, reviewId, reply, now)
                .onSuccess {
                    _reviews.update { list ->
                        list.map { r -> if (r.id == reviewId) r.copy(sellerReply = reply, sellerRepliedAt = now) else r }
                    }
                    _toastMessage.value = "Reply posted"
                }
                .onFailure { _toastMessage.value = "Could not post reply" }
        }
    }

    fun toggleHelpfulVote(token: String, voterId: String, reviewId: String) {
        viewModelScope.launch {
            repo.voteReviewHelpful(token, voterId, reviewId)
        }
    }

    // =========================================================================
    // PRODUCT VIEWS
    // =========================================================================

    fun logProductView(productId: String, viewerId: String?, sessionId: String?) {
        viewModelScope.launch {
            repo.logProductView(productId, viewerId, sessionId)
        }
    }

    // =========================================================================
    // USER SETTINGS
    // =========================================================================

    fun loadUserSettings(token: String, userId: String) {
        viewModelScope.launch {
            repo.getUserSettings(token, userId)
                .onSuccess { _userSettings.value = it }
        }
    }

    fun updateUserSettings(token: String, userId: String, fields: Map<String, Any>) {
        viewModelScope.launch {
            repo.updateUserSettings(token, userId, fields)
                .onSuccess { _userSettings.value = it }
                .onFailure { _toastMessage.value = "Settings update failed" }
        }
    }

    // =========================================================================
    // TOAST CLEAR
    // =========================================================================

    fun clearToast() { _toastMessage.value = null }
}
