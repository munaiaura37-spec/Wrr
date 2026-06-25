package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.*
import com.example.data.repository.SellerShopManagementRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SellerShopManagementViewModel(
    private val repo: SellerShopManagementRepository
) : ViewModel() {

    private val _state = MutableStateFlow(SellerShopManagementState())
    val state: StateFlow<SellerShopManagementState> = _state.asStateFlow()

    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast.asStateFlow()

    // ─── LOAD ALL ─────────────────────────────────────────────────────────────

    fun loadAll(token: String, sellerId: String, shopId: String) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            try {
                val s = repo.loadShopManagementData(token, sellerId, shopId)
                _state.value = s.copy(isLoading = false)
            } catch (e: Exception) {
                _state.update { it.copy(isLoading = false, error = e.message) }
            }
        }
    }

    // ─── VACATION MODE ────────────────────────────────────────────────────────

    fun enableVacationMode(
        token: String, shopId: String,
        message: String? = null, startDate: String? = null, endDate: String? = null,
        hideListings: Boolean = true
    ) {
        viewModelScope.launch {
            repo.enableVacationMode(token, shopId, message, startDate, endDate, hideListings)
                .onSuccess {
                    repo.getVacationMode(shopId).onSuccess { vm ->
                        _state.update { it.copy(vacationMode = vm) }
                    }
                    _toast.value = "Vacation mode enabled. Listings are now hidden."
                }
                .onFailure { _toast.value = "Failed: ${it.message}" }
        }
    }

    fun disableVacationMode(token: String, shopId: String) {
        viewModelScope.launch {
            repo.disableVacationMode(token, shopId)
                .onSuccess {
                    repo.getVacationMode(shopId).onSuccess { vm ->
                        _state.update { it.copy(vacationMode = vm) }
                    }
                    _toast.value = "Vacation mode off. Listings restored."
                }
                .onFailure { _toast.value = "Failed: ${it.message}" }
        }
    }

    // ─── AI KEYS ──────────────────────────────────────────────────────────────

    fun saveAiKey(token: String, provider: String, apiKeyValue: String, label: String? = null) {
        viewModelScope.launch {
            repo.saveAiKey(token, provider, apiKeyValue, label)
                .onSuccess { newKey ->
                    _state.update { it.copy(aiKeys = listOf(newKey) + it.aiKeys.filter { k -> k.provider != provider || k.label != label }) }
                    _toast.value = "Key saved. Tap 'Test' to verify it works."
                }
                .onFailure { _toast.value = "Save failed: ${it.message}" }
        }
    }

    fun deleteAiKey(token: String, keyId: String) {
        viewModelScope.launch {
            repo.deleteAiKey(token, keyId)
                .onSuccess {
                    _state.update { it.copy(aiKeys = it.aiKeys.filter { k -> k.id != keyId }) }
                    _toast.value = "API key deleted"
                }
                .onFailure { _toast.value = "Delete failed: ${it.message}" }
        }
    }

    fun testAiKey(token: String, keyId: String) {
        viewModelScope.launch {
            _toast.value = "Testing key…"
            repo.testAiKey(token, keyId = keyId)
                .onSuccess { result ->
                    _state.update { s ->
                        s.copy(aiKeys = s.aiKeys.map { k ->
                            if (k.id == keyId) k.copy(
                                testStatus = result.testStatus,
                                isVerified = result.testStatus == "ok"
                            ) else k
                        })
                    }
                    _toast.value = result.message ?: if (result.testStatus == "ok") "Key is working" else "Key failed"
                }
                .onFailure { _toast.value = "Test failed: ${it.message}" }
        }
    }

    fun refreshAiKeys(token: String) {
        viewModelScope.launch {
            repo.listAiKeys(token)
                .onSuccess { _state.update { s -> s.copy(aiKeys = it) } }
        }
    }

    // ─── AUTO REPLY ───────────────────────────────────────────────────────────

    fun updateAutoReply(token: String, shopId: String, fields: Map<String, Any?>) {
        viewModelScope.launch {
            repo.updateAutoReplyConfig(token, shopId, fields + mapOf("updated_at" to java.time.Instant.now().toString()))
                .onSuccess { updated -> _state.update { it.copy(autoReplyConfig = updated) }; _toast.value = "Auto-reply updated" }
                .onFailure { _toast.value = "Update failed: ${it.message}" }
        }
    }

    // ─── STORE POLICIES ───────────────────────────────────────────────────────

    fun updateStorePolicies(token: String, shopId: String, fields: Map<String, Any?>) {
        viewModelScope.launch {
            repo.updateStorePolicies(token, shopId, fields + mapOf("updated_at" to java.time.Instant.now().toString()))
                .onSuccess { updated -> _state.update { it.copy(storePolicies = updated) }; _toast.value = "Policies saved" }
                .onFailure { _toast.value = "Save failed: ${it.message}" }
        }
    }

    // ─── DELIVERY ─────────────────────────────────────────────────────────────

    fun updateDeliveryInfo(token: String, shopId: String, fields: Map<String, Any?>) {
        viewModelScope.launch {
            repo.updateDeliveryInfo(token, shopId, fields + mapOf("updated_at" to java.time.Instant.now().toString()))
                .onSuccess { updated -> _state.update { it.copy(deliveryInfo = updated) }; _toast.value = "Delivery info saved" }
                .onFailure { _toast.value = "Save failed: ${it.message}" }
        }
    }

    // ─── BUSINESS HOURS ───────────────────────────────────────────────────────

    fun updateBusinessHour(token: String, hourId: String, fields: Map<String, Any?>) {
        viewModelScope.launch {
            repo.updateBusinessHour(token, hourId, fields)
                .onSuccess { updated ->
                    _state.update { s ->
                        s.copy(businessHours = s.businessHours.map { h -> if (h.id == hourId) updated else h })
                    }
                }
                .onFailure { _toast.value = "Update failed: ${it.message}" }
        }
    }

    // ─── QR CODE ──────────────────────────────────────────────────────────────

    fun saveQrCodeDataUrl(token: String, shopId: String, qrDataUrl: String) {
        viewModelScope.launch {
            repo.updateQrCode(token, shopId, qrDataUrl)
                .onSuccess { updated -> _state.update { it.copy(qrCode = updated) }; _toast.value = "QR code saved" }
                .onFailure { _toast.value = "QR save failed: ${it.message}" }
        }
    }

    // ─── ACHIEVEMENTS ─────────────────────────────────────────────────────────

    fun refreshAchievements(token: String, sellerId: String) {
        viewModelScope.launch {
            repo.refreshAchievements(token, sellerId)
                .onSuccess { resp ->
                    _state.update { it.copy(achievements = resp.achievements) }
                    if (resp.newlyUnlocked.isNotEmpty()) {
                        _toast.value = "🏆 New achievement unlocked: ${resp.newlyUnlocked.joinToString(", ")}"
                    }
                }
                .onFailure { _toast.value = "Achievement refresh failed" }
        }
    }

    // ─── TRUST SCORE ──────────────────────────────────────────────────────────

    fun calculateTrustScore(sellerId: String) {
        viewModelScope.launch {
            repo.calculateTrustScore(sellerId)
                .onSuccess { resp ->
                    _state.update { it.copy(trustMetrics = resp.metrics) }
                    _toast.value = "Trust score updated: ${resp.trustScore}/100"
                }
                .onFailure { _toast.value = "Trust score calculation failed" }
        }
    }

    fun clearToast() { _toast.value = null }
}
