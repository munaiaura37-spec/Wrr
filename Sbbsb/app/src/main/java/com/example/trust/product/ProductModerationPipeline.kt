package com.example.trust.product

import com.example.trust.ai.GroqModerationClient
import com.example.trust.models.*
import com.example.trust.posting.PostingBehaviorAnalyzer
import kotlinx.coroutines.*

// ============================================================================
// PRODUCT MODERATION PIPELINE
//
// Flow (target: 30-60 seconds):
//   1. Product saved as "pending_review" — hidden from marketplace
//   2. Rule-based scan: keywords, patterns, metadata, obfuscation
//   3. AI scan via Groq
//   4. Final risk score = weighted combination
//   5. Decision: approve | reduce_visibility | hold | reject
//   6. Seller notified with reason + appeal option
// ============================================================================

class ProductModerationPipeline(
    private val groqClient: GroqModerationClient
) {

    // ── Keyword blocklists ────────────────────────────────────────────────────
    private val PROHIBITED_KEYWORDS = listOf(
        "gun", "weapon", "firearm", "pistol", "rifle", "ammo", "ammunition",
        "drugs", "cocaine", "heroin", "meth", "marijuana", "weed", "cannabis",
        "counterfeit", "fake passport", "stolen", "replica watch",
        "human trafficking", "escort", "prostitut",
        "malware", "hack tool", "phishing kit", "exploit",
        "stolen card", "cvv dump", "credit card dump"
    )

    private val SCAM_KEYWORDS = listOf(
        "pay outside", "contact whatsapp", "pay via telegram",
        "western union only", "moneygram only", "gift card payment",
        "cryptocurrency only", "bitcoin only", "no returns",
        "advance fee", "pay upfront", "guaranteed 100%", "double your money",
        "risk free investment", "no questions asked"
    )

    private val OFF_PLATFORM_KEYWORDS = listOf(
        "whatsapp", "telegram", "instagram dm", "facebook messenger",
        "@gmail", "@yahoo", "@hotmail", "call me on", "text me on",
        "my number is", "contact me directly"
    )

    private val OBFUSCATION_PATTERNS = listOf(
        Regex("[wW][hH][aA4@][tT7][sS5][aA4@][pP]"),           // whatsapp
        Regex("[tT][eE3][lL1][eE3][gG9][rR][aA4@][mM]"),        // telegram
        Regex("[a-z](\\s|\\.|,|-|_)+[a-z](\\s|\\.|,|-|_)+[a-z]"), // s p a c e d text
        Regex("\\d[\\s.\\-]?\\d[\\s.\\-]?\\d{4,}"),             // spaced phone
        Regex("[a-zA-Z0-9._%+\\-]+@[a-zA-Z0-9.\\-]+\\.[a-zA-Z]{2,}") // email
    )

    // ── Main pipeline entry point ─────────────────────────────────────────────
    suspend fun moderate(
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
    ): ProductModerationResult = withContext(Dispatchers.Default) {

        val startMs = System.currentTimeMillis()
        val violations = mutableListOf<String>()
        var ruleScore = 0

        // ── Step 1: Keyword scan ─────────────────────────────────────────────
        val combined = "${title.lowercase()} ${description.lowercase()} ${tags.joinToString(" ").lowercase()}"

        PROHIBITED_KEYWORDS.forEach { kw ->
            if (combined.contains(kw)) {
                violations += "PROHIBITED:$kw"
                ruleScore += 50
            }
        }

        SCAM_KEYWORDS.forEach { kw ->
            if (combined.contains(kw)) {
                violations += "SCAM:$kw"
                ruleScore += 40
            }
        }

        OFF_PLATFORM_KEYWORDS.forEach { kw ->
            if (combined.contains(kw)) {
                violations += "OFF_PLATFORM:$kw"
                ruleScore += 30
            }
        }

        // ── Step 2: Obfuscation detection ────────────────────────────────────
        var obfuscationDetected = false
        OBFUSCATION_PATTERNS.forEach { pattern ->
            if (pattern.containsMatchIn(combined)) {
                violations += "OBFUSCATION:${pattern.pattern.take(20)}"
                ruleScore += 25
                obfuscationDetected = true
            }
        }

        // ── Step 3: Posting behavior scan ────────────────────────────────────
        val postingResult = PostingBehaviorAnalyzer.analyze(
            newTitle = title,
            newDescription = description,
            newPrice = price,
            recentListings = recentSellerListings,
            trustLevel = sellerTrustLevel,
            listingsThisHour = recentSellerListings.count {
                (System.currentTimeMillis() - it.timestampMs) < 3_600_000L
            },
            listingsToday = recentSellerListings.count {
                (System.currentTimeMillis() - it.timestampMs) < 86_400_000L
            },
            totalListingCount = recentSellerListings.size
        )
        ruleScore += postingResult.riskScore / 3  // posting behavior contributes 1/3 weight
        violations.addAll(postingResult.flags)

        // ── Step 4: Seller history risk boost ────────────────────────────────
        if (sellerViolationCount > 0) {
            val boost = minOf(30, sellerViolationCount * 10)
            ruleScore += boost
        }
        if (sellerTrustLevel == TrustLevel.NEW_SELLER) ruleScore += 5

        ruleScore = minOf(100, ruleScore)

        // ── Step 5: AI moderation (Groq) ──────────────────────────────────────
        val aiResponse = try {
            groqClient.moderateListing(
                GroqModerationRequest(
                    title = title,
                    description = description,
                    category = category,
                    sellerTrustLevel = sellerTrustLevel.level,
                    sellerViolations = sellerViolationCount,
                    tags = tags
                )
            )
        } catch (e: Exception) { null }

        val aiScore = aiResponse?.riskScore ?: 0
        val aiReason = aiResponse?.moderationReason
        val aiAction = aiResponse?.recommendedAction ?: "approve"

        // ── Step 6: Final score = weighted combination ────────────────────────
        // Rule score: 60% weight, AI score: 40% weight
        val finalScore = (ruleScore * 0.6 + aiScore * 0.4).toInt()
            .coerceIn(0, 100)

        // ── Step 7: Decision ─────────────────────────────────────────────────
        val decision = makeDecision(finalScore, violations, aiAction, sellerTrustLevel)

        val processingMs = System.currentTimeMillis() - startMs

        ProductModerationResult(
            listingId = listingId,
            decision = decision,
            riskScore = finalScore,
            ruleViolations = violations.distinct(),
            aiScore = aiScore,
            aiReason = aiReason,
            rejectionReason = buildRejectionReason(violations, decision),
            processingMs = processingMs
        )
    }

    private fun makeDecision(
        score: Int,
        violations: List<String>,
        aiAction: String,
        trustLevel: TrustLevel
    ): ProductModerationDecision {
        // Critical: prohibited items always reject
        if (violations.any { it.startsWith("PROHIBITED:") }) {
            return ProductModerationDecision.REJECTED
        }

        // AI says reject → reject (unless Top Seller and low rule score)
        if (aiAction == "reject" && (score >= 50 || trustLevel != TrustLevel.TOP_SELLER)) {
            return ProductModerationDecision.REJECTED
        }

        return when {
            score >= 75 -> ProductModerationDecision.REJECTED
            score >= 50 -> ProductModerationDecision.HELD_FOR_REVIEW
            score >= 25 -> {
                if (trustLevel == TrustLevel.TOP_SELLER || trustLevel == TrustLevel.TRUSTED_SELLER)
                    ProductModerationDecision.APPROVED
                else
                    ProductModerationDecision.REDUCED_VISIBILITY
            }
            else -> ProductModerationDecision.APPROVED
        }
    }

    private fun buildRejectionReason(violations: List<String>, decision: ProductModerationDecision): String? {
        if (decision == ProductModerationDecision.APPROVED) return null
        return when {
            violations.any { it.startsWith("PROHIBITED:") } ->
                "This listing contains prohibited items that cannot be sold on Sellora."
            violations.any { it.startsWith("SCAM:") } ->
                "This listing shows patterns associated with fraudulent activity."
            violations.any { it.startsWith("OFF_PLATFORM:") } ->
                "This listing attempts to redirect buyers to external platforms, which violates Sellora's policies."
            violations.any { it.startsWith("OBFUSCATION:") } ->
                "This listing contains obfuscated content attempting to bypass moderation."
            else ->
                "This listing may violate Sellora's marketplace policies."
        }
    }

    // ── Generate seller feedback message ──────────────────────────────────────
    fun sellerFeedback(result: ProductModerationResult): SellerFeedback {
        val suggestedFixes = mutableListOf<String>()

        result.ruleViolations.forEach { v ->
            when {
                v.startsWith("OFF_PLATFORM") -> suggestedFixes += "Remove any contact information or external platform mentions."
                v.startsWith("SCAM")         -> suggestedFixes += "Remove payment instructions from the listing description."
                v.startsWith("PROHIBITED")   -> suggestedFixes += "This category of item cannot be listed on Sellora."
                v.startsWith("DUPLICATE")    -> suggestedFixes += "Avoid posting duplicate listings. Edit your existing listing instead."
                v.startsWith("OBFUSCATION")  -> suggestedFixes += "Remove any hidden or obfuscated text from your listing."
            }
        }

        return SellerFeedback(
            decision = result.decision,
            message = result.decision.userMessage,
            ruleViolated = result.ruleViolations.firstOrNull(),
            rejectionReason = result.rejectionReason,
            suggestedFixes = suggestedFixes.distinct(),
            canAppeal = result.decision == ProductModerationDecision.REJECTED ||
                        result.decision == ProductModerationDecision.HELD_FOR_REVIEW
        )
    }
}

data class SellerFeedback(
    val decision: ProductModerationDecision,
    val message: String,
    val ruleViolated: String?,
    val rejectionReason: String?,
    val suggestedFixes: List<String>,
    val canAppeal: Boolean
)
