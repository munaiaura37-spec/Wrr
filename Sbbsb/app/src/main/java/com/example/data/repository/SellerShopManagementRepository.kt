package com.example.data.repository

import com.example.data.api.SellerProfileApiServiceV2
import com.example.data.model.*
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * Repository for seller shop management features (v2):
 * Vacation Mode, AI Keys, Auto Reply, Store Policies,
 * Delivery Info, Business Hours, QR Code, Achievements,
 * Recently Sold, Trust Metrics.
 *
 * Source of truth: Supabase only — no local cache, no mock data.
 */
class SellerShopManagementRepository(
    private val api: SellerProfileApiServiceV2,
    private val apiKey: String
) {

    // =========================================================================
    // VACATION MODE
    // =========================================================================

    suspend fun getVacationMode(shopId: String): Result<VacationMode?> = runCatching {
        api.getVacationMode(apiKey, "eq.$shopId").body()?.firstOrNull()
    }

    suspend fun enableVacationMode(
        token: String,
        shopId: String,
        message: String? = null,
        startDate: String? = null,
        endDate: String? = null,
        hideListings: Boolean = true,
        autoReplyEnabled: Boolean = true
    ): Result<Map<String, Any>> = runCatching {
        val body = VacationModeRequest(
            shopId = shopId,
            action = "enable",
            message = message,
            startDate = startDate,
            endDate = endDate,
            hideListings = hideListings,
            autoReplyEnabled = autoReplyEnabled
        )
        api.vacationModeAction(apiKey, "Bearer $token", body).body()
            ?: error("Failed to enable vacation mode")
    }

    suspend fun disableVacationMode(token: String, shopId: String): Result<Map<String, Any>> = runCatching {
        val body = VacationModeRequest(shopId = shopId, action = "disable")
        api.vacationModeAction(apiKey, "Bearer $token", body).body()
            ?: error("Failed to disable vacation mode")
    }

    // =========================================================================
    // AI KEYS
    // =========================================================================

    suspend fun listAiKeys(token: String): Result<List<SellerAiKey>> = runCatching {
        @Suppress("UNCHECKED_CAST")
        val resp = api.manageAiKeys(apiKey, "Bearer $token", mapOf("action" to "list")).body()
        val keysList = resp?.get("keys") as? List<Map<String, Any?>> ?: emptyList()
        keysList.map { m ->
            SellerAiKey(
                id = m["id"] as? String,
                provider = m["provider"] as? String ?: "",
                label = m["label"] as? String,
                isActive = m["is_active"] as? Boolean ?: true,
                isVerified = m["is_verified"] as? Boolean ?: false,
                testStatus = m["test_status"] as? String ?: "untested",
                lastTestedAt = m["last_tested_at"] as? String,
                createdAt = m["created_at"] as? String
            )
        }
    }

    suspend fun saveAiKey(
        token: String,
        provider: String,
        apiKeyValue: String,
        label: String? = null
    ): Result<SellerAiKey> = runCatching {
        val resp = api.manageAiKeys(apiKey, "Bearer $token", buildMap {
            put("action", "save")
            put("provider", provider)
            put("api_key", apiKeyValue)
            if (label != null) put("label", label)
        }).body() ?: error("Save failed")
        @Suppress("UNCHECKED_CAST")
        val keyData = resp["key"] as? Map<String, Any?> ?: error("No key returned")
        SellerAiKey(
            id = keyData["id"] as? String,
            provider = keyData["provider"] as? String ?: provider,
            label = keyData["label"] as? String,
            isActive = keyData["is_active"] as? Boolean ?: true,
            testStatus = keyData["test_status"] as? String ?: "untested"
        )
    }

    suspend fun deleteAiKey(token: String, keyId: String): Result<Unit> = runCatching {
        api.manageAiKeys(apiKey, "Bearer $token", mapOf("action" to "delete", "key_id" to keyId))
        Unit
    }

    suspend fun testAiKey(token: String, keyId: String? = null, provider: String? = null): Result<AiKeyTestResult> = runCatching {
        val body = buildMap<String, Any?> {
            put("action", "test")
            if (keyId != null) put("key_id", keyId)
            if (provider != null) put("provider", provider)
        }
        val resp = api.manageAiKeys(apiKey, "Bearer $token", body).body() ?: error("Test failed")
        AiKeyTestResult(
            provider = resp["provider"] as? String ?: "",
            model = resp["model"] as? String,
            testStatus = resp["test_status"] as? String ?: "failed",
            error = resp["error"] as? String,
            message = resp["message"] as? String
        )
    }

    // =========================================================================
    // AUTO REPLY CONFIG
    // =========================================================================

    suspend fun getAutoReplyConfig(token: String, shopId: String): Result<AutoReplyConfig?> = runCatching {
        api.getAutoReplyConfig(apiKey, "Bearer $token", "eq.$shopId").body()?.firstOrNull()
    }

    suspend fun updateAutoReplyConfig(
        token: String,
        shopId: String,
        fields: Map<String, Any?>
    ): Result<AutoReplyConfig> = runCatching {
        val resp = api.updateAutoReplyConfig(apiKey, "Bearer $token", "eq.$shopId", fields)
        resp.body()?.firstOrNull() ?: error("Update failed")
    }

    // =========================================================================
    // STORE POLICIES
    // =========================================================================

    suspend fun getStorePolicies(shopId: String): Result<StorePolicies?> = runCatching {
        api.getStorePolicies(apiKey, "eq.$shopId").body()?.firstOrNull()
    }

    suspend fun updateStorePolicies(
        token: String,
        shopId: String,
        fields: Map<String, Any?>
    ): Result<StorePolicies> = runCatching {
        api.updateStorePolicies(apiKey, "Bearer $token", "eq.$shopId", fields)
            .body()?.firstOrNull() ?: error("Update failed")
    }

    // =========================================================================
    // DELIVERY INFO
    // =========================================================================

    suspend fun getDeliveryInfo(shopId: String): Result<DeliveryInfo?> = runCatching {
        api.getDeliveryInfo(apiKey, "eq.$shopId").body()?.firstOrNull()
    }

    suspend fun updateDeliveryInfo(
        token: String,
        shopId: String,
        fields: Map<String, Any?>
    ): Result<DeliveryInfo> = runCatching {
        api.updateDeliveryInfo(apiKey, "Bearer $token", "eq.$shopId", fields)
            .body()?.firstOrNull() ?: error("Update failed")
    }

    // =========================================================================
    // BUSINESS HOURS
    // =========================================================================

    suspend fun getBusinessHours(shopId: String): Result<List<BusinessHour>> = runCatching {
        api.getBusinessHours(apiKey, "eq.$shopId").body() ?: emptyList()
    }

    suspend fun updateBusinessHour(
        token: String,
        hourId: String,
        fields: Map<String, Any?>
    ): Result<BusinessHour> = runCatching {
        api.updateBusinessHour(apiKey, "Bearer $token", "eq.$hourId", fields)
            .body()?.firstOrNull() ?: error("Update failed")
    }

    // =========================================================================
    // QR CODE
    // =========================================================================

    suspend fun getQrCode(shopId: String): Result<ShopQrCode?> = runCatching {
        api.getShopQrCode(apiKey, "eq.$shopId").body()?.firstOrNull()
    }

    suspend fun updateQrCode(
        token: String,
        shopId: String,
        qrDataUrl: String
    ): Result<ShopQrCode> = runCatching {
        api.updateQrCode(apiKey, "Bearer $token", "eq.$shopId", mapOf(
            "qr_data_url" to qrDataUrl,
            "updated_at" to java.time.Instant.now().toString()
        )).body()?.firstOrNull() ?: error("QR update failed")
    }

    suspend fun incrementQrScanCount(shopId: String): Result<Unit> = runCatching {
        // Read current count then update (raw SQL would be cleaner but this works via REST)
        val current = api.getShopQrCode(apiKey, "eq.$shopId").body()?.firstOrNull()
        val newCount = (current?.scanCount ?: 0) + 1
        api.updateQrCode(apiKey, "", "eq.$shopId", mapOf(
            "scan_count" to newCount,
            "last_scanned_at" to java.time.Instant.now().toString()
        ))
        Unit
    }

    // =========================================================================
    // ACHIEVEMENTS
    // =========================================================================

    suspend fun getAchievements(sellerId: String): Result<List<SellerAchievementProgress>> = runCatching {
        api.getAchievements(apiKey, "eq.$sellerId").body() ?: emptyList()
    }

    suspend fun getAllAchievementDefs(): Result<List<SellerAchievementDef>> = runCatching {
        api.getAllAchievementDefs(apiKey).body() ?: emptyList()
    }

    suspend fun refreshAchievements(token: String, sellerId: String): Result<AchievementsResponse> = runCatching {
        api.refreshAchievements(apiKey, "Bearer $token", mapOf("seller_id" to sellerId))
            .body() ?: error("Achievement refresh failed")
    }

    // =========================================================================
    // RECENTLY SOLD
    // =========================================================================

    suspend fun getRecentlySold(sellerId: String, limit: Int = 20): Result<List<RecentlySoldItem>> = runCatching {
        api.getRecentlySold(apiKey, "eq.$sellerId", limit = limit).body() ?: emptyList()
    }

    // =========================================================================
    // TRUST METRICS
    // =========================================================================

    suspend fun getTrustMetrics(sellerId: String): Result<SellerTrustMetrics?> = runCatching {
        api.getTrustMetrics(apiKey, "eq.$sellerId").body()?.firstOrNull()
    }

    suspend fun calculateTrustScore(sellerId: String): Result<TrustScoreResponse> = runCatching {
        api.calculateTrustScore(apiKey, mapOf("seller_id" to sellerId))
            .body() ?: error("Trust score calculation failed")
    }

    suspend fun markVerification(
        token: String,
        sellerId: String,
        phoneVerified: Boolean? = null,
        idDocumentVerified: Boolean? = null,
        addressVerified: Boolean? = null
    ): Result<SellerTrustMetrics> = runCatching {
        val fields = buildMap<String, Any?> {
            if (phoneVerified != null) put("phone_verified", phoneVerified)
            if (idDocumentVerified != null) put("id_document_verified", idDocumentVerified)
            if (addressVerified != null) put("address_verified", addressVerified)
            put("updated_at", java.time.Instant.now().toString())
        }
        api.updateTrustMetrics(apiKey, "Bearer $token", "eq.$sellerId", fields)
            .body()?.firstOrNull() ?: error("Update failed")
    }

    // =========================================================================
    // LOAD ALL SHOP MANAGEMENT DATA (parallel)
    // =========================================================================

    suspend fun loadShopManagementData(
        token: String,
        sellerId: String,
        shopId: String
    ): SellerShopManagementState = coroutineScope {
        val vacationDeferred     = async { getVacationMode(shopId) }
        val autoReplyDeferred    = async { getAutoReplyConfig(token, shopId) }
        val aiKeysDeferred       = async { listAiKeys(token) }
        val policiesDeferred     = async { getStorePolicies(shopId) }
        val deliveryDeferred     = async { getDeliveryInfo(shopId) }
        val hoursDeferred        = async { getBusinessHours(shopId) }
        val qrDeferred           = async { getQrCode(shopId) }
        val achievementsDeferred = async { getAchievements(sellerId) }
        val recentlyDeferred     = async { getRecentlySold(sellerId) }
        val trustDeferred        = async { getTrustMetrics(sellerId) }

        SellerShopManagementState(
            vacationMode      = vacationDeferred.await().getOrNull(),
            autoReplyConfig   = autoReplyDeferred.await().getOrNull(),
            aiKeys            = aiKeysDeferred.await().getOrDefault(emptyList()),
            storePolicies     = policiesDeferred.await().getOrNull(),
            deliveryInfo      = deliveryDeferred.await().getOrNull(),
            businessHours     = hoursDeferred.await().getOrDefault(emptyList()),
            qrCode            = qrDeferred.await().getOrNull(),
            achievements      = achievementsDeferred.await().getOrDefault(emptyList()),
            recentlySold      = recentlyDeferred.await().getOrDefault(emptyList()),
            trustMetrics      = trustDeferred.await().getOrNull()
        )
    }
}
