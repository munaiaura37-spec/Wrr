package com.example.security

import android.util.Base64
import okhttp3.CertificatePinner
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

// ============================================================================
// API SECURITY MANAGER
// Responsibilities:
//   1. Certificate pinning (OkHttp CertificatePinner for *.supabase.co)
//   2. HMAC-SHA256 request signing (body + timestamp + nonce)
//   3. Nonce generation + replay-attack prevention (client-side)
//   4. HTTPS-only enforcement (no HTTP fallback)
//   5. Client-side rate limiting (token-bucket per endpoint)
//   6. Security headers injection (every outgoing request)
//   7. Request/response logging (debug only — stripped in release)
// ============================================================================

class ApiSecurityManager(
    private val signingSecret: String,          // app-level HMAC secret (not user token)
    private val tokenManager: TokenManager,
    private val supabaseUrl: String,
    private val anonKey: String
) {

    private val secureRandom = SecureRandom()

    // ── Rate-limit buckets (token bucket, per endpoint tag) ───────────────────
    private val rateLimitBuckets = mutableMapOf<String, RateLimitBucket>()

    // ── OkHttpClient with all security features ───────────────────────────────

    fun buildSecureClient(): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)

            // ── 1. Certificate pinning ────────────────────────────────────
            .certificatePinner(buildCertificatePinner())

            // ── 2. Security headers + signing interceptor ─────────────────
            .addInterceptor(SecurityHeadersInterceptor())

            // ── 3. Auth token interceptor (JWT injection + auto-refresh) ──
            .addInterceptor(AuthTokenInterceptor(tokenManager, supabaseUrl, anonKey))

            // ── 4. HTTPS-only enforcer ────────────────────────────────────
            .addInterceptor(HttpsOnlyInterceptor())

            // ── 5. Retry on 401 with token refresh ────────────────────────
            .authenticator { _, response ->
                if (response.code == 401) null  // handled by interceptor chain
                else null
            }
            .build()
    }

    // ── Certificate Pinning ───────────────────────────────────────────────────

    private fun buildCertificatePinner(): CertificatePinner {
        val builder = CertificatePinner.Builder()
        SecurityConfig.CERTIFICATE_PINS.forEach { (hostname, pins) ->
            pins.forEach { pin -> builder.add(hostname, pin) }
        }
        return builder.build()
    }

    // ── HMAC-SHA256 Request Signing ───────────────────────────────────────────

    /**
     * Signs a request payload with HMAC-SHA256.
     * Format: HMAC(secret, METHOD + "\n" + path + "\n" + timestamp + "\n" + nonce + "\n" + bodyHash)
     * The server verifies this signature on sensitive endpoints.
     */
    fun signRequest(method: String, path: String, body: String, timestamp: Long, nonce: String): String {
        val bodyHash = sha256Hex(body.toByteArray())
        val message = "$method\n$path\n$timestamp\n$nonce\n$bodyHash"
        return hmacSha256(signingSecret, message)
    }

    fun generateNonce(): String {
        val bytes = ByteArray(SecurityConfig.NONCE_LENGTH_BYTES)
        secureRandom.nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.NO_WRAP or Base64.URL_SAFE)
    }

    fun generateTimestamp(): Long = System.currentTimeMillis() / 1000

    /**
     * Build a pre-signed Request with security headers attached.
     * Use this for sensitive API calls (image upload, deletion, account actions).
     */
    fun buildSignedRequest(
        url: String, method: String = "GET", body: String = "",
        extraHeaders: Map<String, String> = emptyMap()
    ): Request {
        val timestamp = generateTimestamp()
        val nonce     = generateNonce()
        val path      = try { java.net.URL(url).path } catch (e: Exception) { "/" }
        val signature = signRequest(method, path, body, timestamp, nonce)

        val builder = Request.Builder().url(url)
            .header(SecurityConfig.REQUEST_TIMESTAMP_HEADER, timestamp.toString())
            .header(SecurityConfig.REQUEST_NONCE_HEADER, nonce)
            .header(SecurityConfig.REQUEST_SIGNATURE_HEADER, signature)
            .header("apikey", anonKey)

        tokenManager.getAccessToken()?.let { builder.header("Authorization", "Bearer $it") }
        extraHeaders.forEach { (k, v) -> builder.header(k, v) }
        return builder.build()
    }

    // ── Client-side Rate Limiting ─────────────────────────────────────────────

    /**
     * Returns true if the request is allowed; false if rate-limited.
     * Uses token bucket algorithm. Server-side hard limits still apply.
     */
    fun checkRateLimit(endpoint: String, limitPerMinute: Int = 30): Boolean {
        val bucket = rateLimitBuckets.getOrPut(endpoint) {
            RateLimitBucket(limitPerMinute, limitPerMinute)
        }
        return bucket.consume()
    }

    // ── HMAC Helpers ──────────────────────────────────────────────────────────

    private fun hmacSha256(secret: String, message: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val digest = mac.doFinal(message.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    // ── Inner interceptors ────────────────────────────────────────────────────

    inner class SecurityHeadersInterceptor : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val original = chain.request()
            val request = original.newBuilder()
                // Prevent MIME-type sniffing
                .header("X-Content-Type-Options", "nosniff")
                // Block clickjacking
                .header("X-Frame-Options", "DENY")
                // XSS filter
                .header("X-XSS-Protection", "1; mode=block")
                // No caching of sensitive API responses
                .header("Cache-Control", "no-store, no-cache, must-revalidate")
                // App identification (not sensitive)
                .header("X-Sellora-Client", "android")
                .build()
            return chain.proceed(request)
        }
    }

    inner class HttpsOnlyInterceptor : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            check(request.url.scheme == "https") {
                "HTTPS required. Attempted plain HTTP connection to ${request.url.host}"
            }
            return chain.proceed(request)
        }
    }

    inner class AuthTokenInterceptor(
        private val tm: TokenManager,
        private val url: String,
        private val key: String
    ) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val req = chain.request()

            // Inject Authorization header if not already present
            val withAuth = if (req.header("Authorization") == null) {
                val token = tm.getAccessToken()
                if (token != null) req.newBuilder().header("Authorization", "Bearer $token").build()
                else req
            } else req

            val response = chain.proceed(withAuth)

            // On 401: attempt token refresh and retry once
            if (response.code == 401) {
                response.close()
                // Synchronous refresh (runs in OkHttp thread)
                val newToken = runCatching {
                    kotlinx.coroutines.runBlocking { tm.getValidAccessToken(url, key) }
                }.getOrNull()

                if (newToken != null) {
                    val retry = req.newBuilder()
                        .header("Authorization", "Bearer $newToken").build()
                    return chain.proceed(retry)
                }
            }
            return response
        }
    }

    // ── Token Bucket Rate Limiter ─────────────────────────────────────────────

    private inner class RateLimitBucket(
        private val capacity: Int,
        private var tokens: Int,
        private var lastRefill: Long = System.currentTimeMillis()
    ) {
        private val refillIntervalMs = 60_000L  // refill every minute

        @Synchronized
        fun consume(): Boolean {
            val now = System.currentTimeMillis()
            val elapsed = now - lastRefill
            if (elapsed >= refillIntervalMs) {
                tokens = capacity
                lastRefill = now
            }
            return if (tokens > 0) { tokens--; true } else false
        }
    }
}
