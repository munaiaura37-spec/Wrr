package com.example.trust

import android.content.Context
import com.example.trust.ai.GroqModerationClient
import com.example.trust.device.DeviceBehaviorAnalyzer
import com.example.trust.device.DeviceRiskAssessment
import com.example.trust.feed.FeedMonitor
import com.example.trust.login.LoginBehaviorAnalyzer
import com.example.trust.models.*
import com.example.trust.posting.PostingBehaviorAnalyzer
import com.example.trust.product.ProductModerationPipeline
import com.example.trust.product.SellerFeedback
import com.example.trust.review.ReviewModerationEngine
import com.example.trust.seller.SellerCooldownManager
import com.example.trust.signup.SignupBehaviorAnalyzer
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.SharedFlow

// ============================================================================
// TRUST & SAFETY ENGINE — MAIN ORCHESTRATOR
//
// Single entry point for all trust & safety operations.
// Coordinates: device analysis, login analysis, signup analysis,
// posting behavior, product moderation, review moderation,
// seller cooldowns, trust level progression, feed monitoring.
// ============================================================================

class TrustSafetyEngine(
    private val context: Context,
    private val groqApiKey: String,
    private val supabaseEdgeFunctionUrl: String,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
) {

    // ── Sub-engines ───────────────────────────────────────────────────────────
    val deviceAnalyzer  = DeviceBehaviorAnalyzer(context)
    val feedMonitor     = FeedMonitor()
    val groqClient      = GroqModerationClient(groqApiKey, supabaseEdgeFunctionUrl)
    val productPipeline = ProductModerationPipeline(groqClient)
    val reviewEngine    = ReviewModerationEngine(groqClient)

    // Feed events stream (UI can collect this)
    val feedEvents: SharedFlow<FeedMonitorEvent> = feedMonitor.events

    // ── DEVICE ANALYSIS ───────────────────────────────────────────────────────
    suspend fun analyzeDevice(
        deviceInfo: DeviceInfo,
        currentLocation: LocationSnapshot?,
        previousLocation: LocationSnapshot?,
        accountsOnDevice: Int,
        isVpn: Boolean = false,
        isProxy: Boolean = false,
        isTor: Boolean = false
    ): DeviceRiskAssessment {
        val assessment = deviceAnalyzer.computeDeviceRisk(
            deviceInfo, currentLocation, previousLocation,
            accountsOnDevice, isVpn, isProxy, isTor
        )
        scope.launch {
            feedMonitor.onDeviceDetected(deviceInfo.deviceId, deviceInfo.deviceId, assessment.riskScore)
        }
        return assessment
    }

    // ── LOGIN ANALYSIS ────────────────────────────────────────────────────────
    fun analyzeLogin(
        userId: String,
        recentAttempts: List<LoginBehaviorAnalyzer.LoginAttempt>,
        currentAttempt: LoginBehaviorAnalyzer.LoginAttempt,
        knownDevices: Set<String>,
        knownCountries: Set<String>,
        activeCountriesNow: List<String>
    ): LoginBehaviorAnalyzer.LoginAnalysisResult {
        val result = LoginBehaviorAnalyzer.analyze(
            recentAttempts, currentAttempt, knownDevices, knownCountries, activeCountriesNow
        )
        scope.launch {
            feedMonitor.onLoginAttempt(userId + "_${System.currentTimeMillis()}", userId, result.riskScore)
        }
        return result
    }

    // ── SIGNUP ANALYSIS ───────────────────────────────────────────────────────
    fun analyzeSignup(
        email: String,
        username: String?,
        deviceAccountCount: Int,
        ipAccountCount: Int,
        signupVelocity24h: Int,
        completionTimeMs: Long,
        hasProfilePhoto: Boolean
    ): SignupBehaviorAnalyzer.SignupAnalysisResult {
        val result = SignupBehaviorAnalyzer.analyze(
            email, username, deviceAccountCount, ipAccountCount,
            signupVelocity24h, completionTimeMs, hasProfilePhoto
        )
        scope.launch {
            feedMonitor.onSignupDetected(email, email, result.riskScore)
        }
        return result
    }

    // ── PRODUCT MODERATION ────────────────────────────────────────────────────
    suspend fun moderateProduct(
        listingId: String,
        sellerId: String,
        title: String,
        description: String,
        category: String?,
        tags: List<String>,
        price: Double?,
        sellerTrustLevel: TrustLevel,
        sellerViolationCount: Int,
        recentSellerListings: List<PostingBehaviorAnalyzer.RecentListing>
    ): Pair<ProductModerationResult, SellerFeedback> {
        val result = productPipeline.moderate(
            listingId, sellerId, title, description, category,
            tags, price, sellerTrustLevel, sellerViolationCount, recentSellerListings
        )
        val feedback = productPipeline.sellerFeedback(result)
        scope.launch {
            feedMonitor.onProductPosted(listingId, sellerId, result.riskScore)
        }
        return Pair(result, feedback)
    }

    // ── POSTING BEHAVIOR ANALYSIS ─────────────────────────────────────────────
    fun analyzePosting(
        title: String,
        description: String,
        price: Double?,
        recentListings: List<PostingBehaviorAnalyzer.RecentListing>,
        trustLevel: TrustLevel,
        listingsThisHour: Int,
        listingsToday: Int,
        totalListingCount: Int
    ): PostingBehaviorAnalyzer.PostingAnalysisResult {
        return PostingBehaviorAnalyzer.analyze(
            title, description, price, recentListings,
            trustLevel, listingsThisHour, listingsToday, totalListingCount
        )
    }

    // ── REVIEW MODERATION ─────────────────────────────────────────────────────
    suspend fun moderateReview(
        reviewId: String,
        reviewerId: String,
        reviewedEntityId: String,
        reviewedEntityType: String,
        content: String,
        rating: Int,
        reviewerTrustScore: Int,
        reviewerAccountAgeDays: Int,
        reviewerPreviousViolations: Int,
        hasVerifiedPurchase: Boolean,
        reviewsPostedLast24h: Int
    ): ReviewModerationEngine.ReviewAnalysisResult {
        val result = reviewEngine.moderate(
            reviewId, reviewerId, reviewedEntityId, reviewedEntityType,
            content, rating, reviewerTrustScore, reviewerAccountAgeDays,
            reviewerPreviousViolations, hasVerifiedPurchase, reviewsPostedLast24h
        )
        scope.launch {
            feedMonitor.onReviewCreated(reviewId, reviewerId, result.riskScore)
        }
        return result
    }

    // ── SELLER COOLDOWN ───────────────────────────────────────────────────────
    fun evaluateCooldown(
        trustLevel: TrustLevel,
        currentListingCount: Int,
        lastListingAt: String?,
        violationCount: Int = 0,
        adminOverrideHours: Int? = null
    ): SellerCooldownManager.CooldownDecision {
        return SellerCooldownManager.evaluate(
            trustLevel, currentListingCount, lastListingAt, violationCount, adminOverrideHours
        )
    }

    // ── TRUST LEVEL PROGRESSION ───────────────────────────────────────────────
    fun evaluateTrustUpgrade(
        current: TrustLevel,
        approvedListings: Int,
        totalSales: Int,
        avgRating: Float,
        violationCount: Int,
        isIdentityVerified: Boolean
    ): TrustLevel {
        return SellerCooldownManager.shouldUpgradeTrustLevel(
            current, approvedListings, totalSales, avgRating, violationCount, isIdentityVerified
        )
    }

    // ── COMPOSITE RISK SCORE COMPUTATION ──────────────────────────────────────
    fun computeComprehensiveScore(
        userId: String,
        deviceRiskScore: Int,
        loginRiskScore: Int,
        sellerRiskScore: Int,
        buyerRiskScore: Int,
        listingRiskScore: Int,
        reviewRiskScore: Int,
        accountAgeDays: Int,
        isVerified: Boolean,
        totalViolations: Int
    ): ComprehensiveRiskScore {
        // Account risk = weighted average of all risk signals
        val accountRiskScore = (
            deviceRiskScore * 0.2 +
            loginRiskScore  * 0.2 +
            sellerRiskScore * 0.15 +
            buyerRiskScore  * 0.1 +
            listingRiskScore * 0.2 +
            reviewRiskScore * 0.15
        ).toInt().coerceIn(0, 100)

        // Trust score inversely correlates with risk, boosted by good standing
        val ageBenefit   = minOf(10, accountAgeDays / 30)
        val verifyBenefit = if (isVerified) 10 else 0
        val violationPenalty = minOf(40, totalViolations * 8)

        val trustScore = (100 - accountRiskScore + ageBenefit + verifyBenefit - violationPenalty)
            .coerceIn(0, 100)

        val overallRisk = ((accountRiskScore + violationPenalty / 2).coerceIn(0, 100))

        return ComprehensiveRiskScore(
            userId = userId,
            trustScore = trustScore,
            accountRiskScore = accountRiskScore,
            sellerRiskScore = sellerRiskScore,
            buyerRiskScore = buyerRiskScore,
            listingRiskScore = listingRiskScore,
            reviewRiskScore = reviewRiskScore,
            deviceRiskScore = deviceRiskScore,
            overallRiskScore = overallRisk,
            isFlagged = overallRisk >= 50,
            isSuspended = overallRisk >= 75,
            isBanned = overallRisk >= 90 && totalViolations >= 5
        )
    }

    fun cancel() {
        scope.cancel()
    }
}
