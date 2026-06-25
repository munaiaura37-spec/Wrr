package com.example.trust.device

import android.content.Context
import android.os.Build
import com.example.trust.models.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.*

// ============================================================================
// DEVICE BEHAVIOR ANALYZER
// Detects: emulators, rooted devices, VPN/proxy, impossible travel,
// multi-account device abuse, device switching patterns.
// ============================================================================

class DeviceBehaviorAnalyzer(private val context: Context) {

    // ── Emulator Detection ────────────────────────────────────────────────────
    fun isEmulator(): Boolean {
        val build = Build.FINGERPRINT?.lowercase() ?: ""
        val product = Build.PRODUCT?.lowercase() ?: ""
        val model = Build.MODEL?.lowercase() ?: ""
        val manufacturer = Build.MANUFACTURER?.lowercase() ?: ""
        val brand = Build.BRAND?.lowercase() ?: ""
        val device = Build.DEVICE?.lowercase() ?: ""
        val hardware = Build.HARDWARE?.lowercase() ?: ""

        val suspiciousFingerprints = listOf(
            "generic", "unknown", "google_sdk", "emulator", "goldfish",
            "ranchu", "sdk_gphone", "sdk_google"
        )
        val suspiciousProducts = listOf(
            "sdk", "google_sdk", "sdk_x86", "sdk_gphone64_x86_64",
            "vbox86p", "emulator", "simulator"
        )
        val suspiciousHardware = listOf("goldfish", "ranchu", "vbox86")

        return suspiciousFingerprints.any { build.contains(it) }
            || suspiciousProducts.any { product.contains(it) }
            || model.contains("emulator") || model.contains("android sdk built")
            || suspiciousHardware.any { hardware.contains(it) }
            || manufacturer == "genymotion"
            || (brand.startsWith("generic") && device.startsWith("generic"))
            || checkEmulatorFiles()
    }

    private fun checkEmulatorFiles(): Boolean {
        val emulatorFiles = listOf(
            "/dev/socket/qemud",
            "/dev/qemu_pipe",
            "/system/lib/libc_malloc_debug_qemu.so",
            "/sys/qemu_trace",
            "/system/bin/qemu-props"
        )
        return emulatorFiles.any { File(it).exists() }
    }

    // ── Root Detection ────────────────────────────────────────────────────────
    fun isRooted(): Boolean {
        return checkRootFiles() || checkRootPackages() || checkBuildTags()
    }

    private fun checkRootFiles(): Boolean {
        val rootPaths = listOf(
            "/data/local/bin/su", "/data/local/su", "/data/local/xbin/su",
            "/sbin/su", "/su/bin/su", "/system/app/Superuser.apk",
            "/system/bin/.ext/.su", "/system/bin/failsafe/su", "/system/bin/su",
            "/system/etc/init.d/99SuperSUDaemon", "/system/sd/xbin/su",
            "/system/usr/we-need-root/su-backup", "/system/xbin/mu",
            "/system/xbin/su", "/system/sbin/su",
            "/data/local/tmp/busybox", "/system/bin/busybox"
        )
        return rootPaths.any { File(it).exists() }
    }

    private fun checkRootPackages(): Boolean {
        val rootPackages = listOf(
            "com.topjohnwu.magisk", "com.noshufou.android.su",
            "eu.chainfire.supersu", "com.koushikdutta.superuser",
            "com.thirdparty.superuser", "com.yellowes.su",
            "com.kingroot.kinguser", "com.kingo.root", "com.smedialink.oneclickroot"
        )
        return try {
            val pm = context.packageManager
            rootPackages.any { pkg ->
                runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess
            }
        } catch (e: Exception) { false }
    }

    private fun checkBuildTags(): Boolean {
        return Build.TAGS?.contains("test-keys") == true
    }

    // ── Impossible Travel Detection ────────────────────────────────────────────
    fun detectImpossibleTravel(
        prev: LocationSnapshot?,
        current: LocationSnapshot
    ): ImpossibleTravelResult {
        if (prev == null) return ImpossibleTravelResult(detected = false)
        if (prev.countryCode == current.countryCode) return ImpossibleTravelResult(detected = false)

        val prevLat = prev.latitude ?: return ImpossibleTravelResult(detected = false)
        val prevLon = prev.longitude ?: return ImpossibleTravelResult(detected = false)
        val curLat  = current.latitude ?: return ImpossibleTravelResult(detected = false)
        val curLon  = current.longitude ?: return ImpossibleTravelResult(detected = false)

        val distanceKm = haversineKm(prevLat, prevLon, curLat, curLon)
        val intervalMs = current.timestamp - prev.timestamp
        val intervalMinutes = intervalMs / 60_000L

        if (intervalMinutes <= 0) return ImpossibleTravelResult(detected = true,
            fromCountry = prev.countryCode, toCountry = current.countryCode, intervalMinutes = 0)

        val speedKmh = distanceKm / (intervalMs / 3_600_000.0)

        // Commercial flight max ~900 km/h, threshold at 800 km/h
        val detected = speedKmh > 800.0

        return ImpossibleTravelResult(
            detected = detected,
            speedKmh = speedKmh,
            fromCountry = prev.countryCode,
            toCountry = current.countryCode,
            intervalMinutes = intervalMinutes
        )
    }

    private fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0 // Earth radius km
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return r * 2 * atan2(sqrt(a), sqrt(1 - a))
    }

    // ── Compute Device Risk Score ──────────────────────────────────────────────
    suspend fun computeDeviceRisk(
        deviceInfo: DeviceInfo,
        currentLocation: LocationSnapshot?,
        previousLocation: LocationSnapshot?,
        accountsOnDevice: Int,
        isVpn: Boolean,
        isProxy: Boolean,
        isTor: Boolean
    ): DeviceRiskAssessment = withContext(Dispatchers.Default) {
        var score = 0
        val flags = mutableListOf<String>()

        val emulator = isEmulator()
        val rooted   = isRooted()

        if (emulator) { score += 40; flags += "EMULATOR_DETECTED" }
        if (rooted)   { score += 20; flags += "ROOTED_DEVICE" }
        if (isVpn)    { score += 15; flags += "VPN_ACTIVE" }
        if (isProxy)  { score += 20; flags += "PROXY_DETECTED" }
        if (isTor)    { score += 30; flags += "TOR_EXIT_NODE" }

        if (accountsOnDevice > 1) {
            val penalty = minOf(30, (accountsOnDevice - 1) * 10)
            score += penalty
            flags += "MULTI_ACCOUNT_DEVICE:$accountsOnDevice"
        }

        val travel = if (currentLocation != null)
            detectImpossibleTravel(previousLocation, currentLocation)
        else ImpossibleTravelResult(detected = false)

        if (travel.detected) {
            score += 35
            flags += "IMPOSSIBLE_TRAVEL:${travel.fromCountry}->${travel.toCountry}@${travel.speedKmh?.toInt()}kmh"
        }

        val isNewDevice = previousLocation == null && currentLocation != null
        if (isNewDevice) { score += 5; flags += "NEW_DEVICE_LOGIN" }

        DeviceRiskAssessment(
            deviceInfo = deviceInfo,
            riskScore = minOf(100, score),
            flags = flags,
            isEmulator = emulator,
            isRooted = rooted,
            isVpn = isVpn,
            isProxy = isProxy,
            isTor = isTor,
            impossibleTravel = travel,
            accountsOnDevice = accountsOnDevice,
            isNewDevice = isNewDevice
        )
    }
}

data class DeviceRiskAssessment(
    val deviceInfo: DeviceInfo,
    val riskScore: Int,
    val flags: List<String>,
    val isEmulator: Boolean,
    val isRooted: Boolean,
    val isVpn: Boolean,
    val isProxy: Boolean,
    val isTor: Boolean,
    val impossibleTravel: ImpossibleTravelResult,
    val accountsOnDevice: Int,
    val isNewDevice: Boolean
) {
    val riskBand get() = RiskBand.from(riskScore)
    val requiresAdminReview get() = riskScore >= 70 || isEmulator || isTor
    val requiresOtp get() = riskScore >= 40 || isNewDevice || impossibleTravel.detected
}
