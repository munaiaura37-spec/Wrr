package com.example.trust.signup

import com.example.trust.models.SignupRiskLog

// ============================================================================
// SIGNUP BEHAVIOR ANALYZER
// Detects: disposable emails, multi-account device/IP abuse,
// automated registrations, fake profiles, rapid signups.
// ============================================================================

object SignupBehaviorAnalyzer {

    // Known disposable/temp email providers
    private val DISPOSABLE_DOMAINS = setOf(
        "mailinator.com", "guerrillamail.com", "temp-mail.org", "throwam.com",
        "dispostable.com", "fakeinbox.com", "maildrop.cc", "sharklasers.com",
        "guerrillamailblock.com", "grr.la", "guerrillamail.info", "guerrillamail.biz",
        "guerrillamail.de", "guerrillamail.net", "guerrillamail.org",
        "spam4.me", "trashmail.at", "trashmail.com", "trashmail.io",
        "trashmail.me", "trashmail.net", "trashmail.xyz",
        "yopmail.com", "yopmail.fr", "cool.fr.nf", "jetable.fr.nf",
        "nospam.ze.tc", "nomail.xl.cx", "mega.zik.dj", "speed.1s.fr",
        "courriel.fr.nf", "moncourrier.fr.nf", "monemail.fr.nf",
        "monmail.fr.nf", "10minutemail.com", "10minutemail.net",
        "minutemail.com", "mailnull.com", "throwam.com", "tempail.com",
        "temp-mail.io", "getnada.com", "discard.email",
        "filzmail.com", "mailboxy.fun", "spamgourmet.com",
        "trashmail.fr", "crazymailing.com", "sharedmailbox.org",
        "objectmail.com", "protonmail.com"  // legitimate but high-risk context
    )

    private val SUSPICIOUS_USERNAME_PATTERNS = listOf(
        Regex("[a-z]{3,6}\\d{4,8}"),         // abc12345
        Regex("user\\d+", RegexOption.IGNORE_CASE),
        Regex("test.*\\d+", RegexOption.IGNORE_CASE),
        Regex("^[a-z]\\d{6,}"),               // a123456789
        Regex("noreply|no-reply|donotreply", RegexOption.IGNORE_CASE)
    )

    data class SignupAnalysisResult(
        val riskScore: Int,
        val flags: List<String>,
        val isDisposableEmail: Boolean,
        val isTempEmail: Boolean,
        val isAutomated: Boolean,
        val isFakeProfile: Boolean,
        val actionRequired: SignupAction
    )

    enum class SignupAction(val label: String) {
        ALLOW("Allow"),
        EMAIL_VERIFY("Require Email Verification"),
        CAPTCHA("Require CAPTCHA"),
        HOLD_FOR_REVIEW("Hold for Review"),
        BLOCK("Block Registration")
    }

    fun isDisposableEmail(email: String): Boolean {
        val domain = email.substringAfterLast("@").lowercase().trim()
        return DISPOSABLE_DOMAINS.contains(domain)
    }

    fun isTempEmail(email: String): Boolean {
        val domain = email.substringAfterLast("@").lowercase().trim()
        return domain.contains("temp") || domain.contains("trash") ||
                domain.contains("disposable") || domain.contains("throwaway") ||
                domain.contains("fake") || domain.contains("spam") ||
                domain.contains("10min") || domain.contains("mailinator")
    }

    fun hasSuspiciousUsername(username: String): Boolean =
        SUSPICIOUS_USERNAME_PATTERNS.any { it.containsMatchIn(username) }

    fun analyze(
        email: String,
        username: String?,
        deviceAccountCount: Int,
        ipAccountCount: Int,
        signupVelocity24h: Int,   // how many signups from same IP in last 24h
        completionTimeMs: Long,   // how fast the form was filled
        hasProfilePhoto: Boolean
    ): SignupAnalysisResult {
        var score = 0
        val flags = mutableListOf<String>()

        val disposable = isDisposableEmail(email)
        val temp       = isTempEmail(email)

        if (disposable) { score += 30; flags += "DISPOSABLE_EMAIL:${email.substringAfterLast("@")}" }
        if (temp && !disposable) { score += 20; flags += "TEMP_EMAIL_PATTERN" }

        if (deviceAccountCount > 1) {
            val p = minOf(40, (deviceAccountCount - 1) * 15)
            score += p
            flags += "MULTI_ACCOUNT_DEVICE:$deviceAccountCount"
        }

        if (ipAccountCount > 3) {
            val p = minOf(35, (ipAccountCount - 3) * 10)
            score += p
            flags += "MULTI_ACCOUNT_IP:$ipAccountCount"
        }

        if (signupVelocity24h > 5) {
            score += 40
            flags += "HIGH_SIGNUP_VELOCITY:$signupVelocity24h/24h"
        }

        // Form completed in under 5 seconds — likely automated
        val automated = completionTimeMs < 5_000L
        if (automated) { score += 50; flags += "AUTOMATED_REGISTRATION" }

        // Suspicious username
        if (username != null && hasSuspiciousUsername(username)) {
            score += 10; flags += "SUSPICIOUS_USERNAME"
        }

        // No profile photo (alone is low signal, combined with others raises score)
        if (!hasProfilePhoto && score > 20) {
            score += 5; flags += "NO_PROFILE_PHOTO"
        }

        val isFakeProfile = score >= 50

        val action = when {
            automated || score >= 70 -> SignupAction.BLOCK
            score >= 50              -> SignupAction.HOLD_FOR_REVIEW
            score >= 30              -> SignupAction.CAPTCHA
            disposable || temp       -> SignupAction.EMAIL_VERIFY
            else                     -> SignupAction.ALLOW
        }

        return SignupAnalysisResult(
            riskScore = minOf(100, score),
            flags = flags,
            isDisposableEmail = disposable,
            isTempEmail = temp,
            isAutomated = automated,
            isFakeProfile = isFakeProfile,
            actionRequired = action
        )
    }

    fun toRiskLog(
        email: String,
        userId: String?,
        deviceId: String?,
        ipAddress: String?,
        result: SignupAnalysisResult,
        velocity24h: Int,
        deviceAccountCount: Int,
        ipAccountCount: Int
    ) = SignupRiskLog(
        userId = userId,
        email = email,
        deviceId = deviceId,
        ipAddress = ipAddress,
        isDisposableEmail = result.isDisposableEmail,
        isTempEmail = result.isTempEmail,
        accountsThisDevice = deviceAccountCount,
        accountsThisIp = ipAccountCount,
        signupVelocity24h = velocity24h,
        isAutomated = result.isAutomated,
        isFakeProfile = result.isFakeProfile,
        riskScore = result.riskScore,
        actionTaken = result.actionRequired.name.lowercase()
    )
}
