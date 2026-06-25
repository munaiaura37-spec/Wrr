package com.example.trust.review

import com.example.trust.ai.GroqModerationClient
import com.example.trust.models.ReviewRiskLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ============================================================================
// REVIEW MODERATION ENGINE
// Scans reviews before publishing.
// Detects: fake reviews, manipulation, spam, harassment, threats.
// Computes: reviewer_score, review_authenticity_score
// ============================================================================

class ReviewModerationEngine(
    private val groqClient: GroqModerationClient
) {

    private val SPAM_PATTERNS = listOf(
        Regex("buy.*(here|now|cheap|discount|deal)", RegexOption.IGNORE_CASE),
        Regex("visit.*website|check.*my.*profile", RegexOption.IGNORE_CASE),
        Regex("http[s]?://", RegexOption.IGNORE_CASE),
        Regex("(.)\\1{5,}"),  // aaaaaa
        Regex("\\b(\\w+)\\b(.*\\b\\1\\b){3,}")  // same word 4+ times
    )

    private val HARASSMENT_PATTERNS = listOf(
        Regex("(kill|hurt|destroy|find|beat|attack).*(you|him|her|them)", RegexOption.IGNORE_CASE),
        Regex("you.*(stupid|idiot|moron|garbage|worthless|trash|scammer|fraud)", RegexOption.IGNORE_CASE),
        Regex("i.will.report.you|going.to.sue", RegexOption.IGNORE_CASE),
        Regex("(terrible|horrible|worst|awful).*(person|human|seller|buyer)", RegexOption.IGNORE_CASE)
    )

    private val FAKE_REVIEW_SIGNALS = listOf(
        Regex("perfect.*10/10|best.*ever|absolutely.*amazing|five.*stars.*everyone", RegexOption.IGNORE_CASE),
        Regex("worst.*ever.*avoid|do.*not.*buy.*scam|total.*scam.*fraud", RegexOption.IGNORE_CASE),
        Regex("paid.*for.*review|compensated.*review|given.*product.*free", RegexOption.IGNORE_CASE)
    )

    data class ReviewAnalysisResult(
        val reviewId: String,
        val reviewerScore: Int,          // 0-100 reviewer credibility
        val authenticityScore: Int,      // 0-100 review authenticity (100 = very authentic)
        val riskScore: Int,              // 0-100 (higher = riskier)
        val isSpam: Boolean,
        val isFakeReview: Boolean,
        val isHarassment: Boolean,
        val isManipulated: Boolean,
        val violations: List<String>,
        val decision: ReviewDecision,
        val aiReason: String?
    )

    enum class ReviewDecision(val label: String) {
        APPROVED("Published"),
        HELD_FOR_REVIEW("Pending Review"),
        REJECTED("Removed");
    }

    suspend fun moderate(
        reviewId: String,
        reviewerId: String,
        reviewedEntityId: String,
        reviewedEntityType: String,
        content: String,
        rating: Int,
        reviewerTrustScore: Int,         // 0-100 from trust_scores table
        reviewerAccountAgeDays: Int,
        reviewerPreviousViolations: Int,
        hasVerifiedPurchase: Boolean,
        reviewsPostedLast24h: Int
    ): ReviewAnalysisResult = withContext(Dispatchers.Default) {

        var score = 0
        val violations = mutableListOf<String>()

        // ── Spam detection ───────────────────────────────────────────────────
        var spamDetected = false
        SPAM_PATTERNS.forEach { pattern ->
            if (pattern.containsMatchIn(content)) {
                score += 30; violations += "SPAM:${pattern.pattern.take(20)}"
                spamDetected = true
            }
        }

        // ── Harassment detection ─────────────────────────────────────────────
        var harassmentDetected = false
        HARASSMENT_PATTERNS.forEach { pattern ->
            if (pattern.containsMatchIn(content)) {
                score += 45; violations += "HARASSMENT"
                harassmentDetected = true
            }
        }

        // ── Fake review signals ──────────────────────────────────────────────
        var fakeDetected = false
        FAKE_REVIEW_SIGNALS.forEach { pattern ->
            if (pattern.containsMatchIn(content)) {
                score += 25; violations += "FAKE_REVIEW_SIGNAL"
                fakeDetected = true
            }
        }

        // ── Review velocity (spam burst) ─────────────────────────────────────
        if (reviewsPostedLast24h >= 5) {
            score += 30; violations += "REVIEW_SPAM_BURST:$reviewsPostedLast24h"
        }

        // ── Extremely short or generic content ───────────────────────────────
        val wordCount = content.trim().split(Regex("\\s+")).size
        if (wordCount < 3 && rating in listOf(1, 5)) {
            score += 15; violations += "GENERIC_REVIEW:$wordCount_WORDS"
        }

        // ── New account leaving extreme reviews ───────────────────────────────
        if (reviewerAccountAgeDays < 7 && rating in listOf(1, 5)) {
            score += 20; violations += "NEW_ACCOUNT_EXTREME_REVIEW:${reviewerAccountAgeDays}d"
        }

        // ── No verified purchase ──────────────────────────────────────────────
        if (!hasVerifiedPurchase) {
            score += 10; violations += "NO_VERIFIED_PURCHASE"
        }

        // ── Reviewer trust score adjustment ──────────────────────────────────
        if (reviewerTrustScore < 40) {
            score += 15; violations += "LOW_TRUST_REVIEWER"
        }

        // ── AI moderation ─────────────────────────────────────────────────────
        val aiResponse = try {
            groqClient.moderateReview(
                content = content,
                rating = rating,
                reviewerTrustScore = reviewerTrustScore,
                previousViolations = reviewerPreviousViolations
            )
        } catch (e: Exception) { null }

        val aiScore = aiResponse?.riskScore ?: 0
        val aiReason = aiResponse?.moderationReason

        val finalScore = (score * 0.65 + aiScore * 0.35).toInt().coerceIn(0, 100)

        // ── Authenticity score (inverse of fake signals) ──────────────────────
        val authenticityScore = maxOf(0, 100
            - (if (fakeDetected) 30 else 0)
            - (if (!hasVerifiedPurchase) 15 else 0)
            - (if (reviewerAccountAgeDays < 7) 20 else 0)
            - (if (reviewerTrustScore < 50) 15 else 0)
            - (if (reviewsPostedLast24h >= 5) 20 else 0)
        )

        // ── Reviewer credibility score ────────────────────────────────────────
        val reviewerScore = maxOf(0, reviewerTrustScore
            - (reviewerPreviousViolations * 10)
            + (if (hasVerifiedPurchase) 10 else 0)
            + (minOf(10, reviewerAccountAgeDays / 30))
        ).coerceIn(0, 100)

        // ── Decision ──────────────────────────────────────────────────────────
        val decision = when {
            harassmentDetected || finalScore >= 70 -> ReviewDecision.REJECTED
            finalScore >= 40 || spamDetected       -> ReviewDecision.HELD_FOR_REVIEW
            else                                   -> ReviewDecision.APPROVED
        }

        ReviewAnalysisResult(
            reviewId = reviewId,
            reviewerScore = reviewerScore,
            authenticityScore = authenticityScore,
            riskScore = finalScore,
            isSpam = spamDetected,
            isFakeReview = fakeDetected,
            isHarassment = harassmentDetected,
            isManipulated = false,  // set by pattern of reviews on same entity
            violations = violations.distinct(),
            decision = decision,
            aiReason = aiReason
        )
    }

    fun toRiskLog(
        reviewId: String,
        reviewerId: String,
        reviewedEntityId: String,
        reviewedEntityType: String,
        rating: Int,
        content: String,
        result: ReviewAnalysisResult
    ) = ReviewRiskLog(
        reviewId = reviewId,
        reviewerId = reviewerId,
        reviewedEntityId = reviewedEntityId,
        reviewedEntityType = reviewedEntityType,
        rating = rating,
        content = content,
        reviewerScore = result.reviewerScore,
        authenticityScore = result.authenticityScore,
        spamDetected = result.isSpam,
        fakeReviewDetected = result.isFakeReview,
        abuseDetected = result.isHarassment,
        manipulationDetected = result.isManipulated,
        riskScore = result.riskScore,
        decision = result.decision.name.lowercase()
    )
}
