package com.example.security

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.sqrt

// ============================================================================
// IMAGE SECURITY PROCESSOR
// Responsibilities:
//   1. EXIF metadata removal (all tags)
//   2. GPS metadata removal (strict — double-checked after strip)
//   3. Magic-byte MIME type validation
//   4. Image re-encoding (eliminate steganographic payloads)
//   5. SHA-256 exact-hash computation
//   6. Perceptual hash (dHash) for near-duplicate detection
//   7. Dimension + size enforcement
// ============================================================================

data class ImageSecurityResult(
    val isValid: Boolean,
    val cleanBytes: ByteArray? = null,
    val sha256Hash: String? = null,
    val perceptualHash: String? = null,
    val mimeType: String? = null,
    val widthPx: Int = 0,
    val heightPx: Int = 0,
    val sizeBytes: Long = 0,
    val violations: List<String> = emptyList(),
    val exifStripped: Boolean = false,
    val gpsStripped: Boolean = false,
    val reEncoded: Boolean = false
)

class ImageSecurityProcessor(private val context: Context) {

    // ── Public entry point ────────────────────────────────────────────────────

    /**
     * Process an image from a file path.
     * Validates, strips EXIF/GPS, re-encodes, and computes hashes.
     * Returns a clean byte array ready for upload.
     */
    fun processImage(sourceFile: File): ImageSecurityResult {
        val bytes = try { sourceFile.readBytes() } catch (e: Exception) {
            return invalid("Could not read file: ${e.message}")
        }
        return processImageBytes(bytes)
    }

    fun processImage(inputStream: InputStream): ImageSecurityResult {
        val bytes = try { inputStream.readBytes() } catch (e: Exception) {
            return invalid("Could not read stream: ${e.message}")
        }
        return processImageBytes(bytes)
    }

    fun processImageBytes(rawBytes: ByteArray): ImageSecurityResult {
        val violations = mutableListOf<String>()

        // ── 1. File size check ─────────────────────────────────────────────
        if (rawBytes.size > SecurityConfig.MAX_IMAGE_SIZE_BYTES) {
            violations += "Image exceeds max size of ${SecurityConfig.MAX_IMAGE_SIZE_BYTES / 1_048_576} MB"
        }

        // ── 2. Magic-byte MIME validation ──────────────────────────────────
        val detectedMime = detectMimeFromMagicBytes(rawBytes)
        if (detectedMime == null || detectedMime !in SecurityConfig.ALLOWED_IMAGE_MIME_TYPES) {
            violations += "File type not allowed: ${detectedMime ?: "unknown"}. Only JPEG, PNG, WebP accepted."
            return ImageSecurityResult(isValid = false, violations = violations)
        }

        // ── 3. Decode bitmap (validates that file is a real image) ─────────
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts)
        val width  = opts.outWidth
        val height = opts.outHeight

        if (width <= 0 || height <= 0) {
            violations += "Image could not be decoded — possibly corrupt or malicious payload."
            return ImageSecurityResult(isValid = false, violations = violations)
        }

        if (width > SecurityConfig.MAX_IMAGE_DIMENSION_PX || height > SecurityConfig.MAX_IMAGE_DIMENSION_PX) {
            violations += "Image dimensions ${width}x${height} exceed max ${SecurityConfig.MAX_IMAGE_DIMENSION_PX}px"
        }

        // ── 4. EXIF & GPS strip ────────────────────────────────────────────
        val (strippedBytes, exifStripped, gpsStripped) = stripExifAndGps(rawBytes, detectedMime)

        // ── 5. Re-encode (decode → encode fresh bitmap, eliminates appended data / steganography) ──
        val bitmap = BitmapFactory.decodeByteArray(strippedBytes, 0, strippedBytes.size)
            ?: return ImageSecurityResult(isValid = false,
                violations = violations + "Bitmap decode failed after EXIF strip")

        // Correct orientation from EXIF before stripping (already stripped, but apply last known orientation)
        val cleanBitmap = correctOrientation(bitmap, rawBytes)
        val cleanBytes  = encodeBitmap(cleanBitmap, detectedMime)
        cleanBitmap.recycle()
        bitmap.recycle()

        // ── 6. GPS double-check: verify no GPS tags survive ───────────────
        val gpsDoubleCheckPassed = verifyNoGps(cleanBytes)
        if (!gpsDoubleCheckPassed) {
            violations += "GPS data could not be fully removed — upload blocked."
            return ImageSecurityResult(isValid = false, violations = violations)
        }

        // ── 7. SHA-256 hash ────────────────────────────────────────────────
        val sha256 = sha256Hex(cleanBytes)

        // ── 8. Perceptual hash (dHash 8x8 → 64-bit) ───────────────────────
        val dHash = computeDHash(cleanBytes)

        return ImageSecurityResult(
            isValid = violations.isEmpty(),
            cleanBytes = cleanBytes,
            sha256Hash = sha256,
            perceptualHash = dHash,
            mimeType = detectedMime,
            widthPx = width,
            heightPx = height,
            sizeBytes = cleanBytes.size.toLong(),
            violations = violations,
            exifStripped = exifStripped,
            gpsStripped = gpsStripped,
            reEncoded = true
        )
    }

    // ── EXIF / GPS Strip ──────────────────────────────────────────────────────

    private data class StripResult(val bytes: ByteArray, val exifStripped: Boolean, val gpsStripped: Boolean)

    private fun stripExifAndGps(bytes: ByteArray, mimeType: String): StripResult {
        if (mimeType != "image/jpeg") {
            // PNG and WebP have no standard EXIF; re-encode is sufficient
            return StripResult(bytes, exifStripped = false, gpsStripped = false)
        }

        return try {
            val tempFile = File.createTempFile("sellora_strip_", ".jpg", context.cacheDir)
            tempFile.writeBytes(bytes)

            val exif = ExifInterface(tempFile.absolutePath)
            val hadGps = exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE) != null

            // ── Strip every known EXIF tag ────────────────────────────────
            val allTags = listOf(
                // GPS
                ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF,
                ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
                ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF,
                ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_DATESTAMP,
                ExifInterface.TAG_GPS_SPEED, ExifInterface.TAG_GPS_SPEED_REF,
                ExifInterface.TAG_GPS_TRACK, ExifInterface.TAG_GPS_TRACK_REF,
                ExifInterface.TAG_GPS_IMG_DIRECTION, ExifInterface.TAG_GPS_IMG_DIRECTION_REF,
                ExifInterface.TAG_GPS_DEST_LATITUDE, ExifInterface.TAG_GPS_DEST_LATITUDE_REF,
                ExifInterface.TAG_GPS_DEST_LONGITUDE, ExifInterface.TAG_GPS_DEST_LONGITUDE_REF,
                ExifInterface.TAG_GPS_MAP_DATUM, ExifInterface.TAG_GPS_AREA_INFORMATION,
                ExifInterface.TAG_GPS_PROCESSING_METHOD,
                // Camera / device
                ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL,
                ExifInterface.TAG_SOFTWARE, ExifInterface.TAG_DATETIME,
                ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED,
                ExifInterface.TAG_HOST_COMPUTER,
                // Lens & settings
                ExifInterface.TAG_FOCAL_LENGTH, ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
                ExifInterface.TAG_APERTURE_VALUE, ExifInterface.TAG_SHUTTER_SPEED_VALUE,
                ExifInterface.TAG_EXPOSURE_TIME, ExifInterface.TAG_ISO_SPEED_RATINGS,
                ExifInterface.TAG_FLASH, ExifInterface.TAG_METERING_MODE,
                ExifInterface.TAG_WHITE_BALANCE, ExifInterface.TAG_EXPOSURE_MODE,
                ExifInterface.TAG_EXPOSURE_PROGRAM, ExifInterface.TAG_SCENE_TYPE,
                ExifInterface.TAG_SENSING_METHOD, ExifInterface.TAG_SUBJECT_AREA,
                ExifInterface.TAG_SUBJECT_DISTANCE, ExifInterface.TAG_SUBJECT_DISTANCE_RANGE,
                // Image
                ExifInterface.TAG_IMAGE_DESCRIPTION, ExifInterface.TAG_USER_COMMENT,
                ExifInterface.TAG_COPYRIGHT, ExifInterface.TAG_ARTIST,
                ExifInterface.TAG_CAMERA_OWNER_NAME, ExifInterface.TAG_BODY_SERIAL_NUMBER,
                ExifInterface.TAG_LENS_MAKE, ExifInterface.TAG_LENS_MODEL,
                ExifInterface.TAG_LENS_SERIAL_NUMBER,
                // Thumbnail
                ExifInterface.TAG_THUMBNAIL_IMAGE_LENGTH, ExifInterface.TAG_THUMBNAIL_IMAGE_WIDTH,
                // XP tags (Windows metadata)
                ExifInterface.TAG_XP_TITLE, ExifInterface.TAG_XP_COMMENT,
                ExifInterface.TAG_XP_AUTHOR, ExifInterface.TAG_XP_KEYWORDS, ExifInterface.TAG_XP_SUBJECT,
                // Unique IDs
                ExifInterface.TAG_IMAGE_UNIQUE_ID, ExifInterface.TAG_MAKER_NOTE,
            )

            allTags.forEach { tag -> exif.setAttribute(tag, null) }
            exif.saveAttributes()

            val strippedBytes = tempFile.readBytes()
            tempFile.delete()

            StripResult(strippedBytes, exifStripped = true, gpsStripped = hadGps)
        } catch (e: Exception) {
            // If strip fails, fall back to raw bytes — re-encode will clean further
            StripResult(bytes, exifStripped = false, gpsStripped = false)
        }
    }

    private fun verifyNoGps(bytes: ByteArray): Boolean {
        if (!isJpeg(bytes)) return true  // PNG/WebP: no EXIF GPS possible
        return try {
            val temp = File.createTempFile("sellora_verify_", ".jpg", context.cacheDir)
            temp.writeBytes(bytes)
            val exif = ExifInterface(temp.absolutePath)
            val lat  = exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE)
            val lon  = exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE)
            temp.delete()
            lat == null && lon == null
        } catch (e: Exception) { true }
    }

    private fun correctOrientation(bitmap: Bitmap, originalBytes: ByteArray): Bitmap {
        if (!isJpeg(originalBytes)) return bitmap
        return try {
            val temp = File.createTempFile("sellora_orient_", ".jpg")
            temp.writeBytes(originalBytes)
            val exif = ExifInterface(temp.absolutePath)
            temp.delete()
            val orientation = exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90    -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180   -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270   -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL   -> matrix.preScale(1f, -1f)
                else -> return bitmap
            }
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            rotated
        } catch (e: Exception) { bitmap }
    }

    private fun encodeBitmap(bitmap: Bitmap, mimeType: String): ByteArray {
        val out = ByteArrayOutputStream()
        val format = when (mimeType) {
            "image/png"  -> Bitmap.CompressFormat.PNG
            "image/webp" -> Bitmap.CompressFormat.WEBP_LOSSLESS
            else         -> Bitmap.CompressFormat.JPEG
        }
        val quality = if (format == Bitmap.CompressFormat.PNG) 100 else SecurityConfig.IMAGE_JPEG_QUALITY
        bitmap.compress(format, quality, out)
        return out.toByteArray()
    }

    // ── Magic Byte MIME Detection ─────────────────────────────────────────────

    fun detectMimeFromMagicBytes(bytes: ByteArray): String? {
        if (bytes.size < 12) return null
        return when {
            // JPEG: FF D8 FF
            bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte() -> "image/jpeg"
            // PNG: 89 50 4E 47 0D 0A 1A 0A
            bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte() -> "image/png"
            // WebP: 52 49 46 46 ?? ?? ?? ?? 57 45 42 50
            bytes[0] == 0x52.toByte() && bytes[1] == 0x49.toByte() &&
            bytes[2] == 0x46.toByte() && bytes[3] == 0x46.toByte() &&
            bytes[8] == 0x57.toByte() && bytes[9] == 0x45.toByte() &&
            bytes[10] == 0x42.toByte() && bytes[11] == 0x50.toByte() -> "image/webp"
            // GIF (blocked)
            bytes[0] == 0x47.toByte() && bytes[1] == 0x49.toByte() && bytes[2] == 0x46.toByte() -> "image/gif"
            // PDF (blocked)
            bytes[0] == 0x25.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x44.toByte() && bytes[3] == 0x46.toByte() -> "application/pdf"
            // ZIP (blocked — also covers DOCX/XLSX/APK)
            bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() && bytes[2] == 0x03.toByte() && bytes[3] == 0x04.toByte() -> "application/zip"
            // EXE/DLL (MZ header)
            bytes[0] == 0x4D.toByte() && bytes[1] == 0x5A.toByte() -> "application/x-msdownload"
            // ELF (Linux executable)
            bytes[0] == 0x7F.toByte() && bytes[1] == 0x45.toByte() && bytes[2] == 0x4C.toByte() && bytes[3] == 0x46.toByte() -> "application/x-elf"
            else -> null
        }
    }

    private fun isJpeg(bytes: ByteArray) = bytes.size >= 3 &&
        bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()

    // ── Hashing ───────────────────────────────────────────────────────────────

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(bytes).joinToString("") { "%02x".format(it) }
    }

    /**
     * dHash (difference hash) — 8x8 greyscale grid → 64-bit hash as hex string.
     * Images with hamming distance ≤ 10 are considered near-duplicates.
     */
    fun computeDHash(bytes: ByteArray): String {
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: return "0".repeat(16)
        return try {
            // Scale to 9x8 (9 wide for 8 horizontal differences)
            val scaled = Bitmap.createScaledBitmap(bitmap, 9, 8, true)
            var hash = 0L
            for (y in 0 until 8) {
                for (x in 0 until 8) {
                    val leftPixel  = greyOf(scaled.getPixel(x, y))
                    val rightPixel = greyOf(scaled.getPixel(x + 1, y))
                    if (leftPixel > rightPixel) hash = hash or (1L shl (y * 8 + x))
                }
            }
            scaled.recycle()
            "%016x".format(hash)
        } finally {
            bitmap.recycle()
        }
    }

    private fun greyOf(pixel: Int): Int {
        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8)  and 0xFF
        val b = pixel           and 0xFF
        return (0.299 * r + 0.587 * g + 0.114 * b).toInt()
    }

    /**
     * Hamming distance between two perceptual hashes (hex strings).
     * ≤ 10 → near-duplicate; 0 → identical.
     */
    fun hammingDistance(hashA: String, hashB: String): Int {
        if (hashA.length != hashB.length) return Int.MAX_VALUE
        val a = hashA.toLongOrNull(16) ?: return Int.MAX_VALUE
        val b = hashB.toLongOrNull(16) ?: return Int.MAX_VALUE
        return java.lang.Long.bitCount(a xor b)
    }

    fun isNearDuplicate(hashA: String, hashB: String, threshold: Int = 10): Boolean =
        hammingDistance(hashA, hashB) <= threshold

    // ── Helpers ───────────────────────────────────────────────────────────────

    private fun invalid(reason: String) =
        ImageSecurityResult(isValid = false, violations = listOf(reason))
}
