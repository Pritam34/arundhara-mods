package com.arundharamods.detector.checks

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Base64
import com.google.android.play.core.integrity.IntegrityManagerFactory
import com.google.android.play.core.integrity.IntegrityTokenRequest
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import kotlin.coroutines.resume

data class PlayIntegrityResult(
    val headline: String,
    val subtitle: String,
    val basic: Boolean?,
    val device: Boolean?,
    val strong: Boolean?,
    val playStorePresent: Boolean,
    val gmsPresent: Boolean,
    val isLiveApiVerdict: Boolean,
    val isError: Boolean
)

/**
 * Official Google Play Integrity API client (com.google.android.play:integrity).
 * Requests a nonce-bound encrypted token from Google Play Services using the
 * developer's Cloud Project Number and sends it to an HTTPS backend to decrypt
 * MEETS_BASIC_INTEGRITY, MEETS_DEVICE_INTEGRITY, and MEETS_STRONG_INTEGRITY.
 */
object PlayIntegrityApi {
    @Suppress("DEPRECATION")
    private fun isPkgInstalled(context: Context, pkg: String): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= 33) {
            context.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
        } else {
            context.packageManager.getPackageInfo(pkg, 0)
        }
        true
    }.getOrDefault(false)

    fun initialStatus(context: Context, cloudProjectRaw: String, verifyUrlRaw: String): PlayIntegrityResult {
        val playStore = isPkgInstalled(context, "com.android.vending")
        val gms = isPkgInstalled(context, "com.google.android.gms")
        val configured = verifyUrlRaw.trim().startsWith("https://", ignoreCase = true)
        return PlayIntegrityResult(
            headline = when {
                !playStore || !gms -> "PLAY SERVICES MISSING"
                configured -> "READY TO CHECK"
                else -> "ONLINE API READY"
            },
            subtitle = when {
                !playStore || !gms -> "Google Play Store or Play Services is not installed on this device."
                configured -> "Tap Check Play Integrity to request a live Google Play Integrity verdict."
                else -> "Play Integrity backend URL is not configured in BuildConfig yet. Use Offline mode or add PLAY_VERIFY_URL."
            },
            basic = null,
            device = null,
            strong = null,
            playStorePresent = playStore,
            gmsPresent = gms,
            isLiveApiVerdict = false,
            isError = false
        )
    }

    suspend fun check(
        context: Context,
        cloudProjectRaw: String,
        verifyUrlRaw: String
    ): PlayIntegrityResult {
        val playStore = isPkgInstalled(context, "com.android.vending")
        val gms = isPkgInstalled(context, "com.google.android.gms")
        if (!playStore || !gms) {
            return initialStatus(context, cloudProjectRaw, verifyUrlRaw)
        }

        val cloudProject = cloudProjectRaw.trim().toLongOrNull() ?: 0L
        val verifyUrl = verifyUrlRaw.trim()
        if (!verifyUrl.startsWith("https://", ignoreCase = true)) {
            return PlayIntegrityResult(
                headline = "BACKEND URL REQUIRED",
                subtitle = "Set PLAY_VERIFY_URL in local.properties (1nikolas/play-integrity-checker-server) for live online verdicts, or switch to Offline.",
                basic = null,
                device = null,
                strong = null,
                playStorePresent = true,
                gmsPresent = true,
                isLiveApiVerdict = false,
                isError = true
            )
        }

        val nonceBytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val nonce = Base64.encodeToString(nonceBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

        val tokenRes = requestToken(context, cloudProject, nonce)
        val token = tokenRes.getOrElse { err ->
            return PlayIntegrityResult(
                headline = "PLAY API ERROR",
                subtitle = err.message ?: "Google Play Services failed to issue an integrity token.",
                basic = null,
                device = null,
                strong = null,
                playStorePresent = true,
                gmsPresent = true,
                isLiveApiVerdict = false,
                isError = true
            )
        }

        return postToken(context, verifyUrl, nonce, token, playStore, gms)
    }

    private suspend fun requestToken(
        context: Context,
        cloudProjectNumber: Long,
        nonce: String
    ): Result<String> = suspendCancellableCoroutine { cont ->
        runCatching {
            val mgr = IntegrityManagerFactory.create(context.applicationContext)
            val reqBuilder = IntegrityTokenRequest.builder().setNonce(nonce)
            if (cloudProjectNumber > 0L) {
                reqBuilder.setCloudProjectNumber(cloudProjectNumber)
            }
            val req = reqBuilder.build()
            mgr.requestIntegrityToken(req)
                .addOnSuccessListener { resp ->
                    if (cont.isActive) cont.resume(Result.success(resp.token()))
                }
                .addOnFailureListener { e ->
                    if (cont.isActive) cont.resume(Result.failure(e))
                }
        }.onFailure { e ->
            if (cont.isActive) cont.resume(Result.failure(e))
        }
    }

    private fun postToken(
        context: Context,
        verifyUrl: String,
        nonce: String,
        token: String,
        playStore: Boolean,
        gms: Boolean
    ): PlayIntegrityResult = runCatching {
        val trimmed = verifyUrl.trimEnd('/')
        val useNikolasGet = trimmed.endsWith("/api/check") || !trimmed.substringAfter("://").contains("/")
        val conn = if (useNikolasGet) {
            val target = if (trimmed.endsWith("/api/check")) {
                "$trimmed?token=${java.net.URLEncoder.encode(token, "UTF-8")}"
            } else {
                "$trimmed/api/check?token=${java.net.URLEncoder.encode(token, "UTF-8")}"
            }
            (URL(target).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 7000
                readTimeout = 9000
                setRequestProperty("User-Agent", "ArundharaMods/${UpdateChecker.currentVersion(context)}")
            }
        } else {
            val bodyJson = JSONObject().apply {
                put("token", token)
                put("nonce", nonce)
                put("packageName", context.packageName)
                put("model", Build.MODEL)
                put("device", Build.DEVICE)
            }
            (URL(verifyUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 7000
                readTimeout = 9000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("User-Agent", "ArundharaMods/${UpdateChecker.currentVersion(context)}")
                outputStream.use { it.write(bodyJson.toString().toByteArray(Charsets.UTF_8)) }
            }
        }
        val code = conn.responseCode
        val respText = (if (code in 200..299) conn.inputStream else conn.errorStream)
            ?.bufferedReader()?.readText().orEmpty()
        conn.disconnect()

        if (code !in 200..299) {
            return PlayIntegrityResult(
                headline = "BACKEND HTTP $code",
                subtitle = "Play token issued, but verification server returned HTTP $code.",
                basic = null,
                device = null,
                strong = null,
                playStorePresent = playStore,
                gmsPresent = gms,
                isLiveApiVerdict = false,
                isError = true
            )
        }

        val json = JSONObject(respText)
        if (json.has("error") && !json.isNull("error")) {
            return PlayIntegrityResult(
                headline = "GOOGLE API ERROR",
                subtitle = json.optString("error"),
                basic = null,
                device = null,
                strong = null,
                playStorePresent = playStore,
                gmsPresent = gms,
                isLiveApiVerdict = false,
                isError = true
            )
        }
        val labels = mutableSetOf<String>()
        val payload = json.optJSONObject("tokenPayloadExternal") ?: json
        val arr = payload.optJSONObject("deviceIntegrity")?.optJSONArray("deviceRecognitionVerdict")
            ?: payload.optJSONArray("deviceRecognitionVerdict")
        if (arr != null) {
            for (i in 0 until arr.length()) labels.add(arr.optString(i))
        }
        val hasBasic = json.optBoolean("basic", labels.contains("MEETS_BASIC_INTEGRITY"))
        val hasDevice = json.optBoolean("device", labels.contains("MEETS_DEVICE_INTEGRITY"))
        val hasStrong = json.optBoolean("strong", labels.contains("MEETS_STRONG_INTEGRITY"))

        val headline = when {
            hasStrong -> "MEETS_STRONG_INTEGRITY"
            hasDevice -> "MEETS_DEVICE_INTEGRITY"
            hasBasic -> "MEETS_BASIC_INTEGRITY"
            else -> "NO_INTEGRITY_VERDICT"
        }
        val subtitle = json.optString("detail").ifBlank {
            when {
                hasStrong -> "Google Play Integrity verified: Basic, Device, and Strong passed."
                hasDevice -> "Google Play Integrity verified: Basic and Device passed."
                hasBasic -> "Google Play Integrity verified: Basic passed only."
                else -> "Google Play Integrity did not pass Basic, Device, or Strong."
            }
        }
        PlayIntegrityResult(
            headline = headline,
            subtitle = subtitle,
            basic = hasBasic,
            device = hasDevice,
            strong = hasStrong,
            playStorePresent = playStore,
            gmsPresent = gms,
            isLiveApiVerdict = true,
            isError = false
        )
    }.getOrElse { err ->
        PlayIntegrityResult(
            headline = "SERVER ERROR",
            subtitle = err.message ?: "Could not reach Play Integrity verification server.",
            basic = null,
            device = null,
            strong = null,
            playStorePresent = playStore,
            gmsPresent = gms,
            isLiveApiVerdict = false,
            isError = true
        )
    }

    private fun readProp(key: String): String = runCatching {
        val cls = Class.forName("android.os.SystemProperties")
        cls.getMethod("get", String::class.java, String::class.java).invoke(null, key, "") as? String ?: ""
    }.getOrDefault("").trim()

    fun offlineReadyStatus(context: Context): PlayIntegrityResult {
        val playStore = isPkgInstalled(context, "com.android.vending")
        val gms = isPkgInstalled(context, "com.google.android.gms")
        return PlayIntegrityResult(
            headline = "OFFLINE CHECK READY",
            subtitle = "Tap Check Play Integrity to run local hardware, verified boot, and Play Services integrity checks offline.",
            basic = null,
            device = null,
            strong = null,
            playStorePresent = playStore,
            gmsPresent = gms,
            isLiveApiVerdict = false,
            isError = false
        )
    }

    fun checkOffline(context: Context): PlayIntegrityResult {
        val playStore = isPkgInstalled(context, "com.android.vending")
        val gms = isPkgInstalled(context, "com.google.android.gms")
        val bootState = readProp("ro.boot.verifiedbootstate").lowercase()
        val flashLocked = readProp("ro.boot.flash.locked")
        val debuggable = readProp("ro.debuggable") == "1"
        val testKeys = Build.TAGS?.contains("test-keys") == true
        val suFound = listOf(
            "/system/bin/su", "/system/xbin/su", "/sbin/su",
            "/vendor/bin/su", "/data/local/xbin/su", "/data/local/bin/su"
        ).any { java.io.File(it).exists() }

        val basic = playStore && gms && !suFound && !debuggable
        val device = basic && !testKeys && (bootState == "green" || bootState.isEmpty())
        val strong = device && bootState == "green" && flashLocked == "1"

        val headline = when {
            strong -> "OFFLINE · STRONG PASS"
            device -> "OFFLINE · DEVICE PASS"
            basic -> "OFFLINE · BASIC PASS"
            else -> "OFFLINE · FLAGGED"
        }
        val subtitle = buildString {
            append("Local offline estimate (no Google server): ")
            append("boot=").append(bootState.ifEmpty { "unknown" })
            append(", locked=").append(if (flashLocked == "1") "yes" else if (flashLocked == "0") "no" else "unknown")
            if (suFound) append(", su binary found")
            if (testKeys) append(", test-keys build")
        }
        return PlayIntegrityResult(
            headline = headline,
            subtitle = subtitle,
            basic = basic,
            device = device,
            strong = strong,
            playStorePresent = playStore,
            gmsPresent = gms,
            isLiveApiVerdict = false,
            isError = false
        )
    }
}
