package com.example.security

import android.content.Context
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

// ============================================================================
// TOKEN MANAGER
// Responsibilities:
//   1. Secure storage of JWT access + refresh tokens (EncryptedSharedPreferences
//      backed by Android Keystore AES-256-GCM)
//   2. Automatic access token refresh before expiry
//   3. Refresh token rotation (invalidate old, store new)
//   4. Token revocation on logout
//   5. JWT parsing (claims extraction without library dependency)
//   6. Token expiry awareness
// ============================================================================

class TokenManager(context: Context) {

    // ── EncryptedSharedPreferences (AES-256-GCM, RSA-2048 key wrapping) ───────
    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val securePrefs = EncryptedSharedPreferences.create(
        context,
        SecurityConfig.ENCRYPTED_PREFS_NAME,
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    // ── Token storage ─────────────────────────────────────────────────────────

    fun storeTokens(accessToken: String, refreshToken: String, expiresAt: Long) {
        securePrefs.edit()
            .putString(SecurityConfig.ACCESS_TOKEN_PREFS_KEY, accessToken)
            .putString(SecurityConfig.REFRESH_TOKEN_PREFS_KEY, refreshToken)
            .putLong(SecurityConfig.TOKEN_EXPIRY_PREFS_KEY, expiresAt)
            .apply()
    }

    fun getAccessToken(): String? = securePrefs.getString(SecurityConfig.ACCESS_TOKEN_PREFS_KEY, null)

    fun getRefreshToken(): String? = securePrefs.getString(SecurityConfig.REFRESH_TOKEN_PREFS_KEY, null)

    fun getExpiresAt(): Long = securePrefs.getLong(SecurityConfig.TOKEN_EXPIRY_PREFS_KEY, 0L)

    fun clearTokens() {
        securePrefs.edit()
            .remove(SecurityConfig.ACCESS_TOKEN_PREFS_KEY)
            .remove(SecurityConfig.REFRESH_TOKEN_PREFS_KEY)
            .remove(SecurityConfig.TOKEN_EXPIRY_PREFS_KEY)
            .apply()
    }

    // ── Expiry checks ─────────────────────────────────────────────────────────

    fun isAccessTokenValid(): Boolean {
        val token = getAccessToken() ?: return false
        val expiry = getExpiresAt()
        if (expiry == 0L) {
            // Try parsing expiry from JWT
            val claims = parseJwtClaims(token) ?: return false
            val exp = claims.optLong("exp", 0L)
            return exp > System.currentTimeMillis() / 1000 + 60
        }
        return System.currentTimeMillis() < expiry - SecurityConfig.TOKEN_REFRESH_THRESHOLD_MS
    }

    fun needsRefresh(): Boolean {
        val expiry = getExpiresAt()
        return expiry > 0 && System.currentTimeMillis() >= expiry - SecurityConfig.TOKEN_REFRESH_THRESHOLD_MS
    }

    // ── JWT Claims parsing (Base64 decode, no verification — verification is server-side) ──

    fun parseJwtClaims(token: String): JSONObject? {
        return try {
            val parts = token.split(".")
            if (parts.size != 3) return null
            // Add padding
            var payload = parts[1]
            while (payload.length % 4 != 0) payload += "="
            val decoded = Base64.decode(
                payload.replace('-', '+').replace('_', '/'),
                Base64.DEFAULT
            )
            JSONObject(String(decoded, Charsets.UTF_8))
        } catch (e: Exception) { null }
    }

    fun getUserIdFromToken(): String? = parseJwtClaims(getAccessToken() ?: return null)?.optString("sub")
    fun getRoleFromToken(): String? = parseJwtClaims(getAccessToken() ?: return null)?.optString("role")
    fun getEmailFromToken(): String? = parseJwtClaims(getAccessToken() ?: return null)?.optString("email")

    // ── Refresh token rotation ────────────────────────────────────────────────

    /**
     * Exchanges the current refresh token for a new access + refresh token pair.
     * Old refresh token is invalidated server-side (Supabase handles rotation).
     * MUST be called on Dispatchers.IO.
     */
    suspend fun refreshAccessToken(supabaseUrl: String, anonKey: String): Boolean =
        withContext(Dispatchers.IO) {
            val refreshToken = getRefreshToken() ?: return@withContext false

            val client = OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .build()

            val body = """{"refresh_token":"$refreshToken"}"""
                .toRequestBody("application/json".toMediaType())

            val request = Request.Builder()
                .url("$supabaseUrl/auth/v1/token?grant_type=refresh_token")
                .header("apikey", anonKey)
                .header("Content-Type", "application/json")
                .post(body)
                .build()

            try {
                val response = client.newCall(request).execute()
                if (!response.isSuccessful) {
                    // Refresh token invalid — clear session
                    clearTokens()
                    return@withContext false
                }

                val json = JSONObject(response.body?.string() ?: return@withContext false)
                val newAccess  = json.optString("access_token")
                val newRefresh = json.optString("refresh_token")
                val expiresIn  = json.optLong("expires_in", 3600L)

                if (newAccess.isBlank() || newRefresh.isBlank()) {
                    clearTokens()
                    return@withContext false
                }

                // Rotate: store new pair, old refresh is now invalid server-side
                storeTokens(
                    accessToken  = newAccess,
                    refreshToken = newRefresh,
                    expiresAt    = System.currentTimeMillis() + (expiresIn * 1000)
                )
                true
            } catch (e: Exception) {
                false
            }
        }

    /**
     * Get a valid access token, refreshing if necessary.
     * Returns null if refresh fails (user must re-authenticate).
     */
    suspend fun getValidAccessToken(supabaseUrl: String, anonKey: String): String? {
        if (isAccessTokenValid()) return getAccessToken()
        if (getRefreshToken() != null) {
            val refreshed = refreshAccessToken(supabaseUrl, anonKey)
            if (refreshed) return getAccessToken()
        }
        return null
    }

    // ── Logout + token revocation ─────────────────────────────────────────────

    suspend fun logout(supabaseUrl: String, anonKey: String) = withContext(Dispatchers.IO) {
        val token = getAccessToken()
        if (token != null) {
            try {
                val client = OkHttpClient.Builder().connectTimeout(5, TimeUnit.SECONDS).build()
                val req = Request.Builder()
                    .url("$supabaseUrl/auth/v1/logout")
                    .header("apikey", anonKey)
                    .header("Authorization", "Bearer $token")
                    .post("".toRequestBody("application/json".toMediaType()))
                    .build()
                client.newCall(req).execute()
            } catch (_: Exception) {}
        }
        clearTokens()
    }
}
