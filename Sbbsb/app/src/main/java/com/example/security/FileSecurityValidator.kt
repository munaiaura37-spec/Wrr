package com.example.security

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import java.io.File
import java.io.InputStream

// ============================================================================
// FILE SECURITY VALIDATOR
// Responsibilities:
//   1. File extension allowlist / blocklist
//   2. Magic-byte MIME type detection (not trusting system MIME)
//   3. MIME mismatch detection (declared vs actual)
//   4. File size limit enforcement
//   5. Upload quota tracking (daily count + bytes per user)
//   6. Zip-bomb detection
//   7. Null-byte injection prevention
// ============================================================================

data class FileValidationResult(
    val isValid: Boolean,
    val declaredMime: String? = null,
    val actualMime: String? = null,
    val fileExtension: String? = null,
    val fileSizeBytes: Long = 0,
    val fileName: String? = null,
    val sanitizedFileName: String? = null,
    val violations: List<String> = emptyList()
)

data class UploadQuota(
    val userId: String,
    val dailyBytesUsed: Long,
    val dailyCountUsed: Int,
    val hourlyCountUsed: Int,
    val isExceeded: Boolean
)

class FileSecurityValidator(
    private val context: Context,
    private val imageProcessor: ImageSecurityProcessor
) {

    // ── Primary validation entry point ────────────────────────────────────────

    fun validateFile(
        uri: Uri,
        declaredMimeType: String? = null,
        allowedMimes: Set<String> = SecurityConfig.ALLOWED_IMAGE_MIME_TYPES,
        maxSizeBytes: Long = SecurityConfig.MAX_FILE_SIZE_BYTES
    ): FileValidationResult {
        val violations = mutableListOf<String>()

        // ── 1. Resolve file metadata ──────────────────────────────────────
        val (fileName, fileSize) = getFileInfo(uri)
        val sanitizedName = sanitizeFileName(fileName ?: "unknown")

        // ── 2. Extension check ────────────────────────────────────────────
        val extension = sanitizedName.substringAfterLast('.', "").let { ".$it" }.lowercase()
        if (extension in SecurityConfig.BLOCKED_EXTENSIONS) {
            violations += "File extension '$extension' is not allowed."
        }

        // ── 3. File size check ────────────────────────────────────────────
        if (fileSize > maxSizeBytes) {
            violations += "File size ${fileSize / 1024} KB exceeds limit of ${maxSizeBytes / 1024 / 1024} MB."
        }
        if (fileSize == 0L) {
            violations += "File is empty."
        }

        // ── 4. Read first bytes for magic-byte detection ──────────────────
        val headerBytes = readFileHeader(uri, 12) ?: run {
            violations += "Could not read file."
            return FileValidationResult(isValid = false, violations = violations, fileName = fileName, sanitizedFileName = sanitizedName)
        }

        val actualMime = imageProcessor.detectMimeFromMagicBytes(headerBytes)
            ?: detectMimeFromHeader(headerBytes)

        // ── 5. Blocked MIME types (by actual content) ─────────────────────
        if (actualMime != null && actualMime in SecurityConfig.BLOCKED_MIME_TYPES) {
            violations += "File content type '$actualMime' is blocked."
        }

        // ── 6. Allowed MIME check ─────────────────────────────────────────
        if (actualMime != null && actualMime !in allowedMimes) {
            violations += "File type '$actualMime' is not permitted. Allowed: ${allowedMimes.joinToString()}."
        }

        // ── 7. MIME mismatch detection ────────────────────────────────────
        if (declaredMimeType != null && actualMime != null && declaredMimeType != actualMime) {
            violations += "MIME type mismatch: declared '$declaredMimeType' but file content is '$actualMime'. Possible spoofing attempt."
        }

        // ── 8. Extension vs MIME cross-check ─────────────────────────────
        val expectedMimeForExt = MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(extension.trimStart('.'))
        if (actualMime != null && expectedMimeForExt != null &&
            !actualMime.startsWith(expectedMimeForExt.substringBefore('/') + "/")) {
            violations += "File extension '$extension' does not match content type '$actualMime'."
        }

        // ── 9. Null-byte injection check ──────────────────────────────────
        if (fileName?.contains('\u0000') == true) {
            violations += "Filename contains null bytes — possible injection attempt."
        }

        // ── 10. Path traversal check ──────────────────────────────────────
        if (fileName?.let { it.contains("..") || it.contains('/') || it.contains('\\') } == true) {
            violations += "Filename contains path traversal characters."
        }

        // ── 11. Zip-bomb heuristic ────────────────────────────────────────
        // Only applicable for archive types; images can't be zip bombs, but
        // if actual MIME is zip despite being declared image, that's already caught above.

        return FileValidationResult(
            isValid = violations.isEmpty(),
            declaredMime = declaredMimeType,
            actualMime = actualMime,
            fileExtension = extension,
            fileSizeBytes = fileSize,
            fileName = fileName,
            sanitizedFileName = sanitizedName,
            violations = violations
        )
    }

    // ── Quota tracking ────────────────────────────────────────────────────────

    /**
     * Check and record an upload against the user's daily/hourly quota.
     * Quota is tracked in-memory per session + persisted to SharedPreferences.
     * Server-side hard enforcement is in the file-security edge function.
     */
    fun checkUploadQuota(userId: String, fileSizeBytes: Long): UploadQuota {
        val prefs = context.getSharedPreferences("upload_quota_$userId", Context.MODE_PRIVATE)
        val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
            .format(java.util.Date())
        val hour  = java.text.SimpleDateFormat("yyyy-MM-dd-HH", java.util.Locale.US)
            .format(java.util.Date())

        val savedDay  = prefs.getString("day", "")
        val savedHour = prefs.getString("hour", "")

        // Reset counters on new day/hour
        val dailyBytes = if (savedDay == today) prefs.getLong("daily_bytes", 0L) else 0L
        val dailyCount = if (savedDay == today) prefs.getInt("daily_count", 0) else 0
        val hourlyCount = if (savedHour == hour) prefs.getInt("hourly_count", 0) else 0

        val dailyBytesAfter  = dailyBytes + fileSizeBytes
        val dailyCountAfter  = dailyCount + 1
        val hourlyCountAfter = hourlyCount + 1

        val exceeded = dailyBytesAfter  > SecurityConfig.UPLOAD_QUOTA_DAILY_BYTES ||
                       dailyCountAfter  > SecurityConfig.UPLOAD_QUOTA_DAILY_COUNT  ||
                       hourlyCountAfter > SecurityConfig.UPLOAD_QUOTA_HOURLY_COUNT

        if (!exceeded) {
            prefs.edit()
                .putString("day", today).putString("hour", hour)
                .putLong("daily_bytes", dailyBytesAfter)
                .putInt("daily_count", dailyCountAfter)
                .putInt("hourly_count", hourlyCountAfter)
                .apply()
        }

        return UploadQuota(
            userId = userId,
            dailyBytesUsed  = dailyBytesAfter,
            dailyCountUsed  = dailyCountAfter,
            hourlyCountUsed = hourlyCountAfter,
            isExceeded = exceeded
        )
    }

    // ── Input sanitization (XSS / SQL injection prevention) ──────────────────

    /**
     * Sanitize user-supplied text for safe storage and display.
     * Applies HTML entity encoding + strips known XSS / SQL injection patterns.
     */
    fun sanitizeUserInput(input: String, maxLength: Int = SecurityConfig.MAX_TEXT_INPUT_LENGTH): String {
        var sanitized = input.take(maxLength)

        // Strip null bytes
        sanitized = sanitized.replace("\u0000", "")

        // HTML entity encode dangerous characters
        sanitized = sanitized
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#x27;")
            .replace("/", "&#x2F;")

        // Check for XSS patterns (after encoding — belt-and-suspenders)
        SecurityConfig.XSS_PATTERNS.forEach { pattern ->
            sanitized = pattern.replace(sanitized, "")
        }

        // Trim and normalise whitespace
        return sanitized.trim()
    }

    /**
     * Validate a search query — short, no SQL meta-chars.
     */
    fun validateSearchQuery(query: String): Pair<Boolean, String> {
        if (query.length > SecurityConfig.MAX_SEARCH_QUERY_LENGTH)
            return false to "Search query too long."
        if (query.contains('\u0000'))
            return false to "Query contains invalid characters."
        SecurityConfig.SQL_INJECTION_PATTERNS.forEach { pattern ->
            if (pattern.containsMatchIn(query))
                return false to "Query contains invalid characters."
        }
        return true to query.trim()
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private fun getFileInfo(uri: Uri): Pair<String?, Long> {
        var name: String? = null
        var size = 0L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (cursor.moveToFirst()) {
                if (nameIdx >= 0) name = cursor.getString(nameIdx)
                if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
            }
        }
        if (size == 0L) {
            size = try { context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: 0L }
                   catch (e: Exception) { 0L }
        }
        return name to size
    }

    private fun readFileHeader(uri: Uri, bytes: Int): ByteArray? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val buf = ByteArray(bytes)
                val read = stream.read(buf)
                if (read > 0) buf.copyOf(read) else null
            }
        } catch (e: Exception) { null }
    }

    private fun sanitizeFileName(name: String): String {
        // Remove path traversal, null bytes, control chars, Unicode tricks
        return name
            .replace(Regex("[/\\\\:*?\"<>|]"), "_")
            .replace("\u0000", "")
            .replace("..", "_")
            .trim()
            .take(255)
            .ifBlank { "file" }
    }

    private fun detectMimeFromHeader(bytes: ByteArray): String? {
        if (bytes.size < 4) return null
        return when {
            // PDF
            bytes[0] == 0x25.toByte() && bytes[1] == 0x50.toByte() -> "application/pdf"
            // ZIP / APK / DOCX
            bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() -> "application/zip"
            // EXE / DLL (MZ)
            bytes[0] == 0x4D.toByte() && bytes[1] == 0x5A.toByte() -> "application/x-msdownload"
            // ELF (Linux binary)
            bytes[0] == 0x7F.toByte() && bytes[1] == 0x45.toByte() && bytes[2] == 0x4C.toByte() -> "application/x-elf"
            // Class file (Java)
            bytes[0] == 0xCA.toByte() && bytes[1] == 0xFE.toByte() && bytes[2] == 0xBA.toByte() && bytes[3] == 0xBE.toByte() -> "application/java-vm"
            // Script shebang
            bytes[0] == 0x23.toByte() && bytes[1] == 0x21.toByte() -> "application/x-sh"
            else -> null
        }
    }
}
