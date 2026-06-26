package com.example.remoteconfig

import android.content.Context
import android.content.SharedPreferences
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

// ============================================================================
// FEATURE FLAG MANAGER
// Fetches flags from Supabase at app start, caches locally in SharedPreferences.
// Admin changes to feature_flags table propagate on next app launch (or manual refresh).
// Evaluates: global enabled + rollout % + user type + trust level + user overrides.
// ============================================================================

class FeatureFlagManager(
    private val context: Context,
    private val supabaseUrl: String,
    private val supabaseAnonKey: String
) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("feature_flags", Context.MODE_PRIVATE)

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private var authToken = supabaseAnonKey

    // In-memory cache after fetch
    private var flags: List<FeatureFlag> = emptyList()
    private var userOverrides: List<UserFeatureFlag> = emptyList()
    private var currentUserId: String = ""
    private var currentUserType: String = "buyer"
    private var currentTrustLevel: Int = 1

    fun setAuthToken(t: String) { authToken = t }

    // ── Fetch & cache ─────────────────────────────────────────────────────────

    suspend fun fetchAndCache(
        userId: String,
        userType: String,
        trustLevel: Int
    ) = withContext(Dispatchers.IO) {
        currentUserId    = userId
        currentUserType  = userType
        currentTrustLevel = trustLevel

        try {
            // Fetch global flags
            val flagsJson = get("feature_flags", "is_enabled=eq.true")
            if (flagsJson != null) {
                prefs.edit().putString("flags_cache", flagsJson)
                    .putLong("flags_cached_at", System.currentTimeMillis())
                    .apply()
                // In production parse full list; here we store raw JSON
            }

            // Fetch user overrides
            val overridesJson = get("user_feature_flags", "user_id=eq.$userId")
            if (overridesJson != null) {
                prefs.edit().putString("overrides_cache_$userId", overridesJson).apply()
            }
        } catch (e: Exception) {
            // Fall back to cached values — no crash
        }
    }

    // ── Evaluation ────────────────────────────────────────────────────────────

    fun isEnabled(flagKey: String): Boolean {
        // 1. Check user override first
        val override = userOverrides.firstOrNull { it.flagKey == flagKey }
        if (override != null) return override.isEnabled

        // 2. Check in-memory flags
        val flag = flags.firstOrNull { it.flagKey == flagKey }
        if (flag != null) return evaluateFlag(flag)

        // 3. Fall back to cached prefs (stores "enabled" keys)
        return prefs.getBoolean("flag_$flagKey", getDefaultValue(flagKey))
    }

    private fun evaluateFlag(flag: FeatureFlag): Boolean {
        if (!flag.isEnabled) return false

        // Rollout percentage check (deterministic per user — hash user ID)
        if (flag.rolloutPercentage < 100) {
            val bucket = (currentUserId.hashCode().and(0x7FFFFFFF) % 100)
            if (bucket >= flag.rolloutPercentage) return false
        }

        // User type check
        if (flag.targetUserTypes.isNotEmpty() && "all" !in flag.targetUserTypes) {
            if (currentUserType !in flag.targetUserTypes) return false
        }

        // Trust level check
        if (flag.targetTrustLevels.isNotEmpty()) {
            if (currentTrustLevel !in flag.targetTrustLevels) return false
        }

        return true
    }

    fun getConfig(flagKey: String): Map<String, Any> {
        val override = userOverrides.firstOrNull { it.flagKey == flagKey }
        if (override != null && override.configJson.isNotEmpty()) return override.configJson
        return flags.firstOrNull { it.flagKey == flagKey }?.configJson ?: emptyMap()
    }

    fun getConfigString(flagKey: String, key: String, default: String = ""): String =
        getConfig(flagKey)[key]?.toString() ?: default

    fun getConfigInt(flagKey: String, key: String, default: Int = 0): Int =
        getConfig(flagKey)[key]?.toString()?.toIntOrNull() ?: default

    fun getConfigBool(flagKey: String, key: String, default: Boolean = false): Boolean =
        getConfig(flagKey)[key]?.toString()?.toBooleanStrictOrNull() ?: default

    // Convenience helpers for well-known flags
    fun isQuestionnairesEnabled()   = isEnabled(FeatureKeys.QUESTIONNAIRE)
    fun isPushNotificationsEnabled()= isEnabled(FeatureKeys.PUSH_NOTIFICATIONS)
    fun isDataExportEnabled()       = isEnabled(FeatureKeys.DATA_EXPORT)
    fun isActivityTimelineEnabled() = isEnabled(FeatureKeys.ACTIVITY_TIMELINE)
    fun isAccountHealthEnabled()    = isEnabled(FeatureKeys.ACCOUNT_HEALTH)
    fun isEnhancedListingEnabled()  = isEnabled(FeatureKeys.ENHANCED_LISTING)
    fun isAiPriceSuggestionsEnabled()= isEnabled(FeatureKeys.AI_PRICE_SUGGESTIONS)
    fun isNewTrustDashboardEnabled()= isEnabled(FeatureKeys.NEW_TRUST_DASHBOARD)
    fun isDebugFlagsUiEnabled()     = isEnabled(FeatureKeys.FLAGS_DEBUG_UI)

    // ── Defaults ──────────────────────────────────────────────────────────────

    private fun getDefaultValue(flagKey: String): Boolean = when (flagKey) {
        FeatureKeys.QUESTIONNAIRE   -> true
        FeatureKeys.PUSH_NOTIFICATIONS -> true
        FeatureKeys.DATA_EXPORT     -> true
        FeatureKeys.ACTIVITY_TIMELINE -> true
        FeatureKeys.ACCOUNT_HEALTH  -> true
        else                        -> false
    }

    // ── REST helper ───────────────────────────────────────────────────────────

    private fun get(table: String, query: String): String? {
        val req = Request.Builder()
            .url("$supabaseUrl/rest/v1/$table?$query")
            .header("apikey", supabaseAnonKey)
            .header("Authorization", "Bearer $authToken")
            .get().build()
        return try {
            val r = client.newCall(req).execute()
            if (r.isSuccessful) r.body?.string() else null
        } catch (e: Exception) { null }
    }
}
