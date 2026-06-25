package com.example.trust.seller

import com.example.trust.models.*
import java.text.SimpleDateFormat
import java.util.*

// ============================================================================
// SELLER COOLDOWN MANAGER
// Manages listing cooldowns based on trust level and listing number.
//
// UNVERIFIED:
//   Listing #1  — instant (if low risk)
//   Listing #2  — 2h cooldown
//   Listing #3  — 5h cooldown
//   Listing #4+ — 8h cooldown (admin configurable)
//
// VERIFIED:    #1-2 instant, #3 1h, #4+ 2h
// TRUSTED:     #1-5 instant, #6+ 1h
// TOP SELLER:  always instant
// ============================================================================

object SellerCooldownManager {

    private val ISO_FORMAT = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }

    fun getCooldownHours(trustLevel: TrustLevel, listingNumber: Int): Int = when (trustLevel) {
        TrustLevel.NEW_SELLER       -> CooldownConfig.forUnverified(listingNumber)
        TrustLevel.VERIFIED_SELLER  -> CooldownConfig.forVerified(listingNumber)
        TrustLevel.TRUSTED_SELLER   -> CooldownConfig.forTrusted(listingNumber)
        TrustLevel.TOP_SELLER       -> CooldownConfig.forTop(listingNumber)
    }

    fun computeNextAllowedAt(cooldownHours: Int): String? {
        if (cooldownHours <= 0) return null
        val nextTime = System.currentTimeMillis() + cooldownHours * 3_600_000L
        return ISO_FORMAT.format(Date(nextTime))
    }

    data class CooldownDecision(
        val canPostNow: Boolean,
        val cooldownHours: Int,
        val nextAllowedAt: String?,
        val cooldownDisplay: String,
        val reason: String
    )

    fun evaluate(
        trustLevel: TrustLevel,
        currentListingCount: Int,   // how many listings seller has posted (historical total)
        lastListingAt: String?,     // ISO timestamp of most recent listing
        violationCount: Int = 0,
        adminOverrideHours: Int? = null  // admin can set custom cooldown
    ): CooldownDecision {
        val nextListingNumber = currentListingCount + 1

        // Admin override takes priority
        val cooldownHours = adminOverrideHours ?: run {
            val base = getCooldownHours(trustLevel, nextListingNumber)
            // Add violation penalty: each violation adds 2 hours
            (base + violationCount * 2).coerceAtMost(48)
        }

        if (cooldownHours == 0) {
            return CooldownDecision(
                canPostNow = true,
                cooldownHours = 0,
                nextAllowedAt = null,
                cooldownDisplay = "Ready to post",
                reason = ""
            )
        }

        // Check if last listing cooldown has expired
        if (lastListingAt != null) {
            val lastMs = try {
                ISO_FORMAT.parse(lastListingAt.take(19))?.time ?: 0L
            } catch (e: Exception) { 0L }

            val cooldownExpireMs = lastMs + cooldownHours * 3_600_000L
            val remainingMs = cooldownExpireMs - System.currentTimeMillis()

            if (remainingMs > 0) {
                val h = remainingMs / 3_600_000
                val m = (remainingMs % 3_600_000) / 60_000
                val display = if (h > 0) "${h}h ${m}m remaining" else "${m}m remaining"
                return CooldownDecision(
                    canPostNow = false,
                    cooldownHours = cooldownHours,
                    nextAllowedAt = ISO_FORMAT.format(Date(cooldownExpireMs)),
                    cooldownDisplay = display,
                    reason = buildCooldownReason(trustLevel, nextListingNumber, cooldownHours)
                )
            }
        }

        return CooldownDecision(
            canPostNow = true,
            cooldownHours = 0,
            nextAllowedAt = null,
            cooldownDisplay = "Ready to post",
            reason = ""
        )
    }

    private fun buildCooldownReason(
        trustLevel: TrustLevel,
        listingNumber: Int,
        cooldownHours: Int
    ): String = when (trustLevel) {
        TrustLevel.NEW_SELLER ->
            "New sellers have a posting cooldown to protect the marketplace. " +
            "Verify your account to unlock faster posting. Wait ${cooldownHours}h between listings."
        TrustLevel.VERIFIED_SELLER ->
            "Verified sellers have a reduced ${cooldownHours}h cooldown between listings."
        TrustLevel.TRUSTED_SELLER ->
            "Trusted sellers may post freely with a short ${cooldownHours}h cooldown."
        TrustLevel.TOP_SELLER ->
            "No posting restrictions."
    }

    // ── Trust level progression thresholds ────────────────────────────────────
    fun shouldUpgradeTrustLevel(
        current: TrustLevel,
        approvedListings: Int,
        totalSales: Int,
        avgRating: Float,
        violationCount: Int,
        isIdentityVerified: Boolean
    ): TrustLevel {
        if (violationCount > 5) return current  // No upgrades with many violations

        return when (current) {
            TrustLevel.NEW_SELLER -> {
                if (isIdentityVerified && approvedListings >= 3 && avgRating >= 3.5f && violationCount == 0)
                    TrustLevel.VERIFIED_SELLER else current
            }
            TrustLevel.VERIFIED_SELLER -> {
                if (approvedListings >= 20 && totalSales >= 10 && avgRating >= 4.0f && violationCount <= 1)
                    TrustLevel.TRUSTED_SELLER else current
            }
            TrustLevel.TRUSTED_SELLER -> {
                if (approvedListings >= 100 && totalSales >= 50 && avgRating >= 4.5f && violationCount == 0)
                    TrustLevel.TOP_SELLER else current
            }
            TrustLevel.TOP_SELLER -> current
        }
    }

    fun trustLevelBenefits(level: TrustLevel): List<String> = when (level) {
        TrustLevel.NEW_SELLER -> listOf(
            "Standard listing cooldowns apply",
            "Products reviewed within 60 seconds",
            "Basic marketplace access"
        )
        TrustLevel.VERIFIED_SELLER -> listOf(
            "Reduced posting cooldowns",
            "Higher trust threshold — fewer holds",
            "Verified badge on listings",
            "Priority in search results"
        )
        TrustLevel.TRUSTED_SELLER -> listOf(
            "Near-instant approvals",
            "Minimal cooldowns",
            "Trusted Seller badge",
            "Enhanced search visibility",
            "Early access to new features"
        )
        TrustLevel.TOP_SELLER -> listOf(
            "Instant approvals — no cooldowns",
            "Top Seller badge with special styling",
            "Maximum search visibility",
            "Dedicated seller support",
            "Featured placement opportunities",
            "All platform benefits unlocked"
        )
    }
}
