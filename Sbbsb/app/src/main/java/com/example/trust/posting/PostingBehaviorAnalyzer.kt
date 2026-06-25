package com.example.trust.posting

import com.example.trust.models.TrustLevel

// ============================================================================
// POSTING BEHAVIOR ANALYZER
// Detects: spam bursts, duplicate listings, bulk uploads,
// repeated descriptions/images, scam/fraud patterns.
// ============================================================================

object PostingBehaviorAnalyzer {

    // Thresholds
    private const val MAX_LISTINGS_PER_HOUR_UNVERIFIED = 3
    private const val MAX_LISTINGS_PER_DAY_UNVERIFIED  = 10
    private const val MAX_LISTINGS_PER_HOUR_VERIFIED   = 10
    private const val MAX_LISTINGS_PER_DAY_VERIFIED    = 50
    private const val DUPLICATE_TITLE_THRESHOLD        = 0.85   // 85% similarity
    private const val BULK_UPLOAD_WINDOW_MIN           = 5       // 5 minutes
    private const val BULK_UPLOAD_COUNT                = 5       // 5+ in 5 min = bulk

    data class PostingAnalysisResult(
        val riskScore: Int,
        val flags: List<String>,
        val isSpamBurst: Boolean,
        val isDuplicate: Boolean,
        val isBulkUpload: Boolean,
        val isScamPattern: Boolean,
        val cooldownRequired: Boolean,
        val suggestedCooldownHours: Int
    )

    data class RecentListing(
        val id: String,
        val title: String,
        val description: String,
        val timestampMs: Long = System.currentTimeMillis()
    )

    fun analyze(
        newTitle: String,
        newDescription: String,
        newPrice: Double?,
        recentListings: List<RecentListing>,
        trustLevel: TrustLevel,
        listingsThisHour: Int,
        listingsToday: Int,
        totalListingCount: Int
    ): PostingAnalysisResult {
        var score = 0
        val flags = mutableListOf<String>()

        // ── Posting velocity ─────────────────────────────────────────────────
        val maxPerHour = when (trustLevel) {
            TrustLevel.NEW_SELLER      -> MAX_LISTINGS_PER_HOUR_UNVERIFIED
            TrustLevel.VERIFIED_SELLER -> MAX_LISTINGS_PER_HOUR_VERIFIED
            TrustLevel.TRUSTED_SELLER  -> 20
            TrustLevel.TOP_SELLER      -> 50
        }
        val maxPerDay = when (trustLevel) {
            TrustLevel.NEW_SELLER      -> MAX_LISTINGS_PER_DAY_UNVERIFIED
            TrustLevel.VERIFIED_SELLER -> MAX_LISTINGS_PER_DAY_VERIFIED
            TrustLevel.TRUSTED_SELLER  -> 100
            TrustLevel.TOP_SELLER      -> 500
        }

        if (listingsThisHour >= maxPerHour) {
            score += 30
            flags += "HOURLY_LIMIT_EXCEEDED:$listingsThisHour/$maxPerHour"
        }
        if (listingsToday >= maxPerDay) {
            score += 40
            flags += "DAILY_LIMIT_EXCEEDED:$listingsToday/$maxPerDay"
        }

        // ── Bulk upload detection ────────────────────────────────────────────
        val nowMs = System.currentTimeMillis()
        val recentFiveMin = recentListings.filter {
            (nowMs - it.timestampMs) < BULK_UPLOAD_WINDOW_MIN * 60_000L
        }
        val isBulk = recentFiveMin.size >= BULK_UPLOAD_COUNT
        if (isBulk) {
            score += 25
            flags += "BULK_UPLOAD:${recentFiveMin.size}_IN_5MIN"
        }

        // ── Duplicate detection (title similarity) ────────────────────────────
        val normalizedNew = normalizeText(newTitle)
        var isDuplicate = false
        for (existing in recentListings) {
            val sim = cosineSimilarity(normalizedNew, normalizeText(existing.title))
            if (sim >= DUPLICATE_TITLE_THRESHOLD) {
                isDuplicate = true
                score += 20
                flags += "DUPLICATE_TITLE:${(sim * 100).toInt()}%_MATCH"
                break
            }
        }

        // ── Description duplicate ─────────────────────────────────────────────
        val normalizedDesc = normalizeText(newDescription)
        for (existing in recentListings) {
            val sim = cosineSimilarity(normalizedDesc, normalizeText(existing.description))
            if (sim >= DUPLICATE_TITLE_THRESHOLD) {
                score += 15
                flags += "DUPLICATE_DESCRIPTION:${(sim * 100).toInt()}%_MATCH"
                break
            }
        }

        // ── Scam/fraud pattern detection in title/description ─────────────────
        val combined = "${newTitle.lowercase()} ${newDescription.lowercase()}"
        val scamPatterns = detectScamPatterns(combined, newPrice)
        if (scamPatterns.isNotEmpty()) {
            score += scamPatterns.sumOf { it.second }
            flags.addAll(scamPatterns.map { it.first })
        }

        val isScam = scamPatterns.any { it.second >= 30 }
        val isSpamBurst = listingsThisHour >= maxPerHour || isBulk

        val cooldownRequired = score >= 25 && trustLevel == TrustLevel.NEW_SELLER
        val suggestedHours = when {
            score >= 70  -> 8
            score >= 50  -> 5
            score >= 30  -> 2
            else         -> 0
        }

        return PostingAnalysisResult(
            riskScore = minOf(100, score),
            flags = flags,
            isSpamBurst = isSpamBurst,
            isDuplicate = isDuplicate,
            isBulkUpload = isBulk,
            isScamPattern = isScam,
            cooldownRequired = cooldownRequired,
            suggestedCooldownHours = suggestedHours
        )
    }

    private fun detectScamPatterns(text: String, price: Double?): List<Pair<String, Int>> {
        val found = mutableListOf<Pair<String, Int>>()

        val patterns = mapOf(
            Regex("whatsapp|telegram|instagram|facebook|contact.*outside") to Pair("OFF_PLATFORM_MENTION", 35),
            Regex("western union|money order|wire transfer|moneygram") to Pair("SUSPICIOUS_PAYMENT", 40),
            Regex("gift card|bitcoin|btc|crypto|usdt") to Pair("SCAM_PAYMENT_METHOD", 40),
            Regex("advance pay|pay first|send deposit|upfront") to Pair("ADVANCE_FEE_SCAM", 45),
            Regex("guaranteed|100%.*profit|risk.*free|double.*money") to Pair("INVESTMENT_SCAM", 40),
            Regex("\\+?\\d[\\s.\\-]?\\d{9,}") to Pair("PHONE_IN_LISTING", 30),
            Regex("[a-zA-Z0-9._%+\\-]+@[a-zA-Z0-9.\\-]+\\.[a-zA-Z]{2,}") to Pair("EMAIL_IN_LISTING", 25),
            Regex("http[s]?://(?!sellora)") to Pair("EXTERNAL_LINK", 30),
            Regex("call me|text me|dm me|message me|contact me directly") to Pair("OFF_PLATFORM_REDIRECT", 35)
        )

        patterns.forEach { (regex, violation) ->
            if (regex.containsMatchIn(text)) {
                found += violation
            }
        }

        // Suspiciously low price for category (generic heuristic)
        if (price != null && price < 0.01) {
            found += Pair("SUSPICIOUS_PRICE:${price}", 20)
        }

        return found
    }

    private fun normalizeText(text: String): String =
        text.lowercase().replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ").trim()

    private fun cosineSimilarity(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val aWords = a.split(" ").filter { it.length > 2 }.toSet()
        val bWords = b.split(" ").filter { it.length > 2 }.toSet()
        val intersection = aWords.intersect(bWords).size.toDouble()
        return intersection / sqrt(aWords.size.toDouble() * bWords.size.toDouble())
    }

    private fun sqrt(d: Double): Double = Math.sqrt(d)
}
