package com.example.trust.login

import com.example.trust.models.*

// ============================================================================
// LOGIN BEHAVIOR ANALYZER
// Detects: brute force, credential stuffing, impossible travel,
// new device/location logins, account sharing.
// ============================================================================

object LoginBehaviorAnalyzer {

    // Thresholds
    private const val FAILED_ATTEMPTS_SOFT = 3
    private const val FAILED_ATTEMPTS_HARD = 7
    private const val RAPID_LOGIN_WINDOW_MS = 60_000L       // 1 minute
    private const val RAPID_LOGIN_THRESHOLD = 5
    private const val CRED_STUFFING_WINDOW_MS = 300_000L    // 5 minutes
    private const val CRED_STUFFING_THRESHOLD = 3
    private const val ACCOUNT_SHARING_LOCATIONS = 3         // 3+ simultaneous countries

    data class LoginAttempt(
        val success: Boolean,
        val timestamp: Long = System.currentTimeMillis(),
        val countryCode: String? = null,
        val deviceId: String? = null,
        val ipAddress: String? = null
    )

    data class LoginAnalysisResult(
        val riskScore: Int,
        val flags: List<String>,
        val actionRequired: LoginAction,
        val requiresOtp: Boolean,
        val isCredentialStuffing: Boolean,
        val isBruteForce: Boolean,
        val isAccountSharing: Boolean,
        val isNewLocation: Boolean,
        val isNewDevice: Boolean
    )

    enum class LoginAction(val label: String) {
        NONE("Allow"),
        OTP_CHALLENGE("Require OTP"),
        TEMP_RESTRICTION("Temporary Restriction"),
        ADMIN_REVIEW("Flag for Admin Review"),
        BLOCK("Block Login")
    }

    fun analyze(
        recentAttempts: List<LoginAttempt>,
        currentAttempt: LoginAttempt,
        knownDevices: Set<String>,
        knownCountries: Set<String>,
        activeCountriesNow: List<String>  // countries with active sessions right now
    ): LoginAnalysisResult {
        var score = 0
        val flags = mutableListOf<String>()

        // ── Brute Force / Failed Login Detection ──────────────────────────────
        val now = System.currentTimeMillis()
        val recentFailed = recentAttempts.filter {
            !it.success && (now - it.timestamp) < 3_600_000L
        }
        if (recentFailed.size >= FAILED_ATTEMPTS_HARD) {
            score += 50; flags += "BRUTE_FORCE:${recentFailed.size}_FAILED"
        } else if (recentFailed.size >= FAILED_ATTEMPTS_SOFT) {
            score += 25; flags += "FAILED_LOGINS:${recentFailed.size}"
        }

        // ── Rapid Login Detection ─────────────────────────────────────────────
        val rapidAttempts = recentAttempts.filter {
            (now - it.timestamp) < RAPID_LOGIN_WINDOW_MS
        }
        if (rapidAttempts.size >= RAPID_LOGIN_THRESHOLD) {
            score += 30; flags += "RAPID_LOGIN_BURST:${rapidAttempts.size}"
        }

        // ── Credential Stuffing Detection ─────────────────────────────────────
        val recentWindow = recentAttempts.filter {
            (now - it.timestamp) < CRED_STUFFING_WINDOW_MS
        }
        val uniqueIps = recentWindow.mapNotNull { it.ipAddress }.distinct()
        val credStuffing = uniqueIps.size >= CRED_STUFFING_THRESHOLD && recentFailed.size > 2
        if (credStuffing) { score += 45; flags += "CREDENTIAL_STUFFING" }

        // ── New Device ────────────────────────────────────────────────────────
        val isNewDevice = currentAttempt.deviceId != null &&
                !knownDevices.contains(currentAttempt.deviceId)
        if (isNewDevice) { score += 10; flags += "NEW_DEVICE" }

        // ── New Location ──────────────────────────────────────────────────────
        val isNewLocation = currentAttempt.countryCode != null &&
                !knownCountries.contains(currentAttempt.countryCode)
        if (isNewLocation) { score += 10; flags += "NEW_LOCATION:${currentAttempt.countryCode}" }

        // ── Account Sharing (simultaneous sessions in multiple countries) ──────
        val simultaneousCountries = activeCountriesNow.distinct()
        val isAccountSharing = simultaneousCountries.size >= ACCOUNT_SHARING_LOCATIONS
        if (isAccountSharing) {
            score += 35
            flags += "ACCOUNT_SHARING:${simultaneousCountries.joinToString(",")}"
        }

        // ── Determine Action ──────────────────────────────────────────────────
        val action = when {
            score >= 80 || credStuffing  -> LoginAction.BLOCK
            score >= 60                  -> LoginAction.ADMIN_REVIEW
            score >= 40                  -> LoginAction.TEMP_RESTRICTION
            score >= 20 || isNewDevice
                    || isNewLocation     -> LoginAction.OTP_CHALLENGE
            else                         -> LoginAction.NONE
        }

        val requiresOtp = action == LoginAction.OTP_CHALLENGE ||
                action == LoginAction.TEMP_RESTRICTION ||
                action == LoginAction.ADMIN_REVIEW

        return LoginAnalysisResult(
            riskScore = minOf(100, score),
            flags = flags,
            actionRequired = action,
            requiresOtp = requiresOtp,
            isCredentialStuffing = credStuffing,
            isBruteForce = recentFailed.size >= FAILED_ATTEMPTS_HARD,
            isAccountSharing = isAccountSharing,
            isNewLocation = isNewLocation,
            isNewDevice = isNewDevice
        )
    }

    fun shouldBlockLogin(result: LoginAnalysisResult): Boolean =
        result.actionRequired == LoginAction.BLOCK

    fun loginActionMessage(action: LoginAction): String = when (action) {
        LoginAction.NONE             -> ""
        LoginAction.OTP_CHALLENGE    -> "For your security, please verify your identity with a one-time code."
        LoginAction.TEMP_RESTRICTION -> "Your account has been temporarily restricted due to suspicious login activity."
        LoginAction.ADMIN_REVIEW     -> "Your account is under review. Please contact support if you believe this is an error."
        LoginAction.BLOCK            -> "Login blocked due to suspicious activity. Please contact support."
    }
}
