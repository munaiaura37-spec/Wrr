package com.example.moderation

import com.example.data.model.RiskLevel
import com.example.data.model.UserRiskScore
import com.example.data.model.ViolationHistoryItem

// ============================================================================
// RISK SCORER
// Computes composite risk scores from violation history.
// Mirrors the server-side calculate-risk Edge Function.
// ============================================================================

object RiskScorer {

    // ── Suspension duration ladder ────────────────────────────────────────────
    val SUSPENSION_LADDER_HOURS = listOf(8, 24, 72, 168, 87600)

    fun nextSuspensionHours(currentSevereCount: Int): Int {
        val idx = minOf(currentSevereCount, SUSPENSION_LADDER_HOURS.size - 1)
        return SUSPENSION_LADDER_HOURS[idx]
    }

    fun isEffectivePermanent(hours: Int) = hours >= 87600

    fun suspensionLabel(offenseNumber: Int): String = when (offenseNumber) {
        1    -> "First offense — 8 hour messaging restriction"
        2    -> "Second offense — 24 hour messaging restriction"
        3    -> "Third offense — 72 hour messaging restriction"
        4    -> "Fourth offense — 7 day messaging restriction"
        else -> "Repeated offenses — Account under permanent review"
    }

    // ── Score computation (client-side, mirrors Edge Function) ─────────────────
    data class ComputedScores(
        val spamScore: Int,
        val fraudScore: Int,
        val abuseScore: Int,
        val sellerRiskScore: Int,
        val trustScore: Int,
        val riskLevel: RiskLevel,
        val totalViolations: Int,
        val severeViolations: Int
    )

    fun compute(
        violations: List<ViolationHistoryItem>,
        accountAgeDays: Int = 0,
        avgRating: Float = 0f,
        successfulTransactions: Int = 0
    ): ComputedScores {
        val now = System.currentTimeMillis()

        val spamV       = violations.filter { it.violationCategory == "spam" }
        val fraudV      = violations.filter { it.violationCategory in listOf("scam", "fraud", "phishing") }
        val abuseV      = violations.filter { it.violationCategory in listOf("harassment", "hate_speech") }
        val offPlatV    = violations.filter { it.violationCategory == "off_platform" }

        fun decayedScore(vList: List<ViolationHistoryItem>): Int {
            if (vList.isEmpty()) return 0
            val total = vList.sumOf { v ->
                val ageMs   = try { now - parseIso(v.createdAt) } catch (e: Exception) { 0L }
                val ageDays = ageMs / 86_400_000.0
                val decay   = maxOf(0.2, 1.0 - ageDays / 90.0)
                v.severity * decay * 0.5
            }
            return minOf(100, total.toInt())
        }

        val spamScore       = decayedScore(spamV)
        val fraudScore      = decayedScore(fraudV)
        val abuseScore      = decayedScore(abuseV)
        val sellerRiskScore = decayedScore(offPlatV)

        val severe      = violations.count { it.isSevere }
        val total       = violations.size
        val ageBonusCap = minOf(10, accountAgeDays / 30)
        val ratingBonus = if (avgRating > 0) minOf(10, ((avgRating - 1) / 4 * 10).toInt()) else 0
        val txBonus     = minOf(10, successfulTransactions / 5)

        val trust = maxOf(0, minOf(100,
            100
            - (spamScore  * 0.2).toInt()
            - (fraudScore * 0.4).toInt()
            - (abuseScore * 0.3).toInt()
            - (severe * 5)
            + ageBonusCap + ratingBonus + txBonus
        ))

        val level = when {
            fraudScore >= 81 || abuseScore >= 81 || spamScore >= 81 -> RiskLevel.CRITICAL
            fraudScore >= 61 || abuseScore >= 61 || spamScore >= 61 -> RiskLevel.HIGH
            fraudScore >= 31 || abuseScore >= 31 || spamScore >= 31 -> RiskLevel.MEDIUM
            else                                                     -> RiskLevel.LOW
        }

        return ComputedScores(spamScore, fraudScore, abuseScore, sellerRiskScore, trust, level, total, severe)
    }

    // ── Risk action thresholds ─────────────────────────────────────────────────
    sealed class RiskAction {
        object Allow                               : RiskAction()
        data class Warn(val message: String)       : RiskAction()
        data class RemoveAndWarn(val message: String, val suspensionHours: Int? = null) : RiskAction()
        data class SuspendAndReview(val hours: Int, val isPermanent: Boolean) : RiskAction()
    }

    fun decideAction(overallScore: Int, severeViolationCount: Int): RiskAction {
        return when {
            overallScore >= 81 -> {
                val h = nextSuspensionHours(severeViolationCount)
                RiskAction.SuspendAndReview(h, isEffectivePermanent(h))
            }
            overallScore >= 61 -> RiskAction.RemoveAndWarn(
                "Your account has been temporarily restricted due to policy violations.",
                nextSuspensionHours(severeViolationCount)
            )
            overallScore >= 31 -> RiskAction.RemoveAndWarn(
                "This message was removed because it violated Sellora's policies.",
                null
            )
            overallScore >= 1  -> RiskAction.Warn("Please review Sellora's messaging policies.")
            else               -> RiskAction.Allow
        }
    }

    // ── Trust score display ────────────────────────────────────────────────────
    fun trustLabel(score: Int): String = when {
        score >= 90 -> "Excellent"
        score >= 70 -> "Good"
        score >= 50 -> "Fair"
        score >= 30 -> "Poor"
        else        -> "Critical"
    }

    fun trustColor(score: Int): Long = when {
        score >= 70 -> 0xFF4CAF50L
        score >= 50 -> 0xFFFF9800L
        score >= 30 -> 0xFFF44336L
        else        -> 0xFF9C27B0L
    }

    private fun parseIso(iso: String): Long {
        return java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
            .parse(iso.take(19))?.time ?: 0L
    }
}
