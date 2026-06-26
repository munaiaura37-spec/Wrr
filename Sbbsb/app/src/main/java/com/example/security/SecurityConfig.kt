package com.example.security

// ============================================================================
// SECURITY CONFIGURATION — Central constants for all security subsystems
// ============================================================================

object SecurityConfig {

    // ── Image Security ────────────────────────────────────────────────────────
    const val MAX_IMAGE_SIZE_BYTES      = 10 * 1024 * 1024L  // 10 MB
    const val MAX_IMAGE_DIMENSION_PX    = 4096
    const val MAX_IMAGES_PER_LISTING    = 10
    const val IMAGE_JPEG_QUALITY        = 85                  // Re-encode quality after EXIF strip

    val ALLOWED_IMAGE_MIME_TYPES = setOf(
        "image/jpeg", "image/png", "image/webp"
    )
    val ALLOWED_IMAGE_EXTENSIONS = setOf(
        ".jpg", ".jpeg", ".png", ".webp"
    )
    // Magic bytes (file signatures) for allowed image types
    val IMAGE_MAGIC_BYTES = mapOf(
        "image/jpeg" to listOf(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())),
        "image/png"  to listOf(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)),
        "image/webp" to listOf(byteArrayOf(0x52, 0x49, 0x46, 0x46))  // "RIFF"
    )

    // ── File Security ─────────────────────────────────────────────────────────
    const val MAX_FILE_SIZE_BYTES        = 25 * 1024 * 1024L  // 25 MB
    const val UPLOAD_QUOTA_DAILY_BYTES   = 100 * 1024 * 1024L // 100 MB / day per user
    const val UPLOAD_QUOTA_DAILY_COUNT   = 50                  // max 50 uploads / day
    const val UPLOAD_QUOTA_HOURLY_COUNT  = 10                  // max 10 uploads / hour

    val BLOCKED_EXTENSIONS = setOf(
        ".exe", ".bat", ".cmd", ".sh", ".ps1", ".vbs", ".js", ".jar",
        ".apk", ".dex", ".so", ".dll", ".com", ".scr", ".pif", ".hta",
        ".msi", ".reg", ".inf", ".lnk", ".url", ".ws", ".wsf", ".wsc",
        ".php", ".asp", ".aspx", ".jsp", ".cgi", ".pl", ".py", ".rb",
        ".zip", ".tar", ".gz", ".rar", ".7z"   // archives blocked to prevent zip bombs
    )

    val BLOCKED_MIME_TYPES = setOf(
        "application/x-msdownload", "application/x-msdos-program",
        "application/x-sh", "application/x-bash", "application/x-csh",
        "application/java-archive", "application/x-java-archive",
        "text/javascript", "application/javascript",
        "application/x-httpd-php", "text/x-php",
        "application/octet-stream"  // generic binary — reject; caller should know MIME
    )

    // ── API Security ──────────────────────────────────────────────────────────
    const val REQUEST_SIGNATURE_HEADER  = "X-Sellora-Signature"
    const val REQUEST_TIMESTAMP_HEADER  = "X-Sellora-Timestamp"
    const val REQUEST_NONCE_HEADER      = "X-Sellora-Nonce"
    const val MAX_REQUEST_AGE_MS        = 5 * 60 * 1000L       // 5-minute window
    const val NONCE_LENGTH_BYTES        = 16

    // Rate limits (client-side soft enforcement; hard limits enforced server-side)
    const val RATE_LIMIT_SEARCH_PER_MIN = 30
    const val RATE_LIMIT_UPLOAD_PER_MIN = 5
    const val RATE_LIMIT_AUTH_PER_MIN   = 10

    // ── Token Security ────────────────────────────────────────────────────────
    const val ACCESS_TOKEN_PREFS_KEY    = "sellora_access_token"
    const val REFRESH_TOKEN_PREFS_KEY   = "sellora_refresh_token"
    const val TOKEN_EXPIRY_PREFS_KEY    = "sellora_token_expiry"
    const val ENCRYPTED_PREFS_NAME      = "sellora_secure_prefs"
    const val TOKEN_REFRESH_THRESHOLD_MS = 5 * 60 * 1000L      // refresh 5 min before expiry

    // ── Certificate Pinning ───────────────────────────────────────────────────
    // SHA-256 pins for *.supabase.co
    // Run: openssl s_client -connect YOUR_PROJECT.supabase.co:443 | openssl x509 -pubkey -noout | openssl pkey -pubin -outform der | openssl dgst -sha256 -binary | base64
    // Update these with your actual project's certificate pins before releasing to production.
    val CERTIFICATE_PINS = mapOf(
        "*.supabase.co" to listOf(
            "sha256/p51goejPCgGH+Oog/MU2k6PObcEfTrrr73jUcuWJ7w0=",  // Replace with real pin
            "sha256/kIdp6NNEd8wsugYyyIYFsi1ylMCED3hZbSR8ZFsa/A4="   // Backup pin
        )
    )

    // ── SQL / Input Safety ────────────────────────────────────────────────────
    const val MAX_TEXT_INPUT_LENGTH    = 10_000
    const val MAX_SEARCH_QUERY_LENGTH  = 200
    const val MAX_USERNAME_LENGTH      = 50
    const val MAX_LISTING_TITLE_LENGTH = 200
    const val MAX_LISTING_DESC_LENGTH  = 5_000

    // Characters that must be escaped / stripped from user input
    val SQL_INJECTION_PATTERNS = listOf(
        Regex("""('|--|;|/\*|\*/|xp_|EXEC\s|UNION\s|SELECT\s|DROP\s|INSERT\s|DELETE\s|UPDATE\s|ALTER\s|CREATE\s|TRUNCATE\s)""", RegexOption.IGNORE_CASE)
    )

    val XSS_PATTERNS = listOf(
        Regex("""<script[\s\S]*?>[\s\S]*?</script>""", RegexOption.IGNORE_CASE),
        Regex("""javascript\s*:""", RegexOption.IGNORE_CASE),
        Regex("""on\w+\s*=\s*["']?[\s\S]*?["']?""", RegexOption.IGNORE_CASE),
        Regex("""<\s*iframe""", RegexOption.IGNORE_CASE),
        Regex("""data:\s*text/html""", RegexOption.IGNORE_CASE)
    )
}
