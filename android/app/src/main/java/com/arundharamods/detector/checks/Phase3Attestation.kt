package com.arundharamods.detector.checks

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.security.spec.RSAKeyGenParameterSpec
import java.util.Date

/**
 * Phase 3: Genuine Android KeyStore Hardware Key Attestation
 * - Full X.509 signature chain verification + Google Root SPKI SHA-256 pinning (+ live refresh from Google)
 * - Direct Google live CRL check (https://android.googleapis.com/attestation/status, 6h cache)
 * - Full KeyDescription validation: nonce echo, RootOfTrust.verifiedBootHash vs ro.boot.vbmeta.digest,
 *   patch-level tags (706/718/719), and tag 709 attestationApplicationId vs our package & APK signing cert
 * - Optional HTTPS backend verification hook + honest platform-specific notes (MTK / Unisoc / Qualcomm)
 */
object Phase3Attestation {
    private const val KEY_ALIAS = "arundhara_attest_key_v1"
    private const val RSA_KEY_ALIAS = "arundhara_attest_rsa_v1"
    private const val DEVID_KEY_ALIAS = "arundhara_attest_devid_v1"
    private const val SB_KEY_ALIAS = "arundhara_attest_sb_v1"
    private const val ATTESTATION_OID = "1.3.6.1.4.1.11129.2.1.17"
    private const val GOOGLE_CRL_URL = "https://android.googleapis.com/attestation/status"
    private const val GOOGLE_ROOTS_URL = "https://android.googleapis.com/attestation/root"
    private const val CRL_CACHE_MS = 6L * 60L * 60L * 1000L
    private const val ROOTS_CACHE_MS = 24L * 60L * 60L * 1000L

    // Official Google Hardware Attestation Root SPKI SHA-256 digests (retrieved from android.googleapis.com/attestation/root)
    private val PINNED_GOOGLE_SPKI_SHA256 = setOf(
        "feb2ea7551ee316ed4bb443c8293b884dbfdea40b603ee3e4f4a897e4580fbae", // serialNumber=f92009e853b6b045 (2022–2042)
        "3ee44512a1af2beb39c889490c60ea3f82e43f5d5a5532f5ab9419f676cd07ec", // Key Attestation CA1 (2025–2035)
        "448683040b314116a2de8d318812da1d14ee2102a661859d8a8750ab1e4234c1"  // PQC Key Attestation CA1 (2026–2036)
    )

    fun isMediaTekDevice(): Boolean {
        val props = if (NativeBridge.isLoaded) NativeBridge.parseKv(NativeBridge.probeKernelAndProps()) else emptyMap()
        val hwStr = "${Build.HARDWARE} ${props["platform"].orEmpty()} ${if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else ""}".lowercase()
        return Regex("\\b(mt\\d+|mediatek|dimensity|helio)\\b").containsMatchIn(hwStr)
    }

    fun isUnisocDevice(): Boolean {
        val props = if (NativeBridge.isLoaded) NativeBridge.parseKv(NativeBridge.probeKernelAndProps()) else emptyMap()
        val hwStr = "${Build.HARDWARE} ${props["platform"].orEmpty()} ${if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else ""}".lowercase()
        return Regex("\\b(ums\\d+|unisoc|sprd|spreadtrum|sc\\d+|t6\\d\\d|t7\\d\\d|t8\\d\\d)\\b").containsMatchIn(hwStr)
    }

    fun detectedSocLabel(): String {
        val soc = if (Build.VERSION.SDK_INT >= 31 && Build.SOC_MODEL.isNotBlank() && Build.SOC_MODEL != "unknown") {
            Build.SOC_MODEL
        } else {
            Build.HARDWARE.orEmpty()
        }
        return soc.ifBlank { "SoC" }
    }

    fun run(
        context: Context,
        serverUrl: String,
        deep: Boolean = false,
        onProgress: ((DeepScanProgress) -> Unit)? = null
    ): PhaseResult {
        if (deep) {
            onProgress?.invoke(DeepScanProgress(0.84f, 5, "Stage 6/6 · Deep KeyStore & TEE", "Cross-checking EC, RSA, Device ID & StrongBox…"))
        }
        val items = mutableListOf<CheckItem>()
        var penalty = 0

        val props = if (NativeBridge.isLoaded) NativeBridge.parseKv(NativeBridge.probeKernelAndProps()) else emptyMap()
        val propBootState = props["verified_boot_state"].orEmpty()
        val propLocked = props["flash_locked"].orEmpty()
        val propVbDigest = props["vbmeta_digest"].orEmpty().lowercase()
        val propVendorPatch = props["vendor_patch"].orEmpty().ifBlank { Build.VERSION.SECURITY_PATCH }
        val hasCustomRomProps = props["custom_rom_props"].orEmpty().isNotBlank()
        val isMediaTek = isMediaTekDevice()
        val isUnisoc = isUnisocDevice()
        val socLabel = detectedSocLabel()

        // Generate fresh hardware attestation chain
        val nonce = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val chain: List<X509Certificate> = runCatching {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (ks.containsAlias(KEY_ALIAS)) ks.deleteEntry(KEY_ALIAS)

            val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
            val builder = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
            )
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setAttestationChallenge(nonce)
            kpg.initialize(builder.build())
            kpg.generateKeyPair()

            ks.getCertificateChain(KEY_ALIAS).mapNotNull { it as? X509Certificate }
        }.getOrElse { emptyList() }

        if (chain.isEmpty()) {
            penalty += 30
            items.add(
                CheckItem(
                    "Key Attestation Chain",
                    CheckStatus.WARN,
                    "Unavailable",
                    "Device KeyStore could not generate an attestation certificate chain (software-only or broken TEE)."
                )
            )
            items.add(
                CheckItem(
                    "RootOfTrust vs vbmeta",
                    CheckStatus.INFO,
                    "Skipped",
                    "Requires attestation extension from TEE/StrongBox."
                )
            )
        } else {
            val leaf = chain.first()
            val root = chain.last()
            val parsed = parseKeyDescription(leaf.getExtensionValue(ATTESTATION_OID))
            val secLabel = when (parsed.securityLevel) {
                2 -> "StrongBox"
                1 -> "TEE"
                0 -> "Software"
                else -> "Unknown"
            }

            // 1. Cryptographic signature chain verification + Google SPKI root pinning
            val sigBroken = verifyChainSignatures(chain)
            val now = Date()
            val leafValid = runCatching { leaf.checkValidity(now); true }.getOrDefault(false)
            val trustedRoots = loadGoogleRootSpkis(context)
            val rootSpki = sha256Hex(root.publicKey.encoded)
            val isLegacyF920 = root.subjectX500Principal.name.contains("f92009e853b6b045", ignoreCase = true)
            val spkiTrusted = trustedRoots.contains(rootSpki)

            when {
                sigBroken != null -> {
                    penalty += 55
                    items.add(
                        CheckItem(
                            "Key Attestation Chain",
                            CheckStatus.ERROR,
                            "Bad Sig",
                            "X.509 signature chain verification failed at $sigBroken — forged or corrupted keybox."
                        )
                    )
                }
                !spkiTrusted && !isLegacyF920 -> {
                    penalty += 52
                    items.add(
                        CheckItem(
                            "Key Attestation Chain",
                            CheckStatus.ERROR,
                            "Untrusted Root",
                            "Root SPKI (${rootSpki.take(12)}…) is not in Google's Hardware Attestation Root CAs. Issuer: ${root.subjectX500Principal.name.take(40)}."
                        )
                    )
                }
                parsed.securityLevel < 1 -> {
                    penalty += 28
                    items.add(
                        CheckItem(
                            "Key Attestation Chain",
                            CheckStatus.WARN,
                            "Software",
                            "Attestation securityLevel reports Software instead of TEE/StrongBox."
                        )
                    )
                }
                !leafValid -> {
                    penalty += 22
                    items.add(
                        CheckItem(
                            "Key Attestation Chain",
                            CheckStatus.WARN,
                            "Expired Leaf",
                            "Leaf attestation certificate is outside validity dates (${leaf.notAfter})."
                        )
                    )
                }
                !spkiTrusted && isLegacyF920 -> {
                    items.add(
                        CheckItem(
                            "Key Attestation Chain",
                            CheckStatus.INFO,
                            "$secLabel (Legacy)",
                            "${chain.size}-cert chain verified cryptographically to legacy f92009e853b6b045 root (SPKI ${rootSpki.take(12)}…)."
                        )
                    )
                }
                else -> {
                    items.add(
                        CheckItem(
                            "Key Attestation Chain",
                            CheckStatus.OK,
                            "$secLabel (${chain.size})",
                            "Verified ${chain.size}-cert signature chain to pinned Google Root SPKI (${rootSpki.take(12)}…)."
                        )
                    )
                }
            }

            // 2. Direct Google Public CRL Check (catches leaked/revoked keyboxes used by OMK / TrickyStore)
            val crlRes = checkGoogleCrl(context, chain)
            items.add(crlRes.first)
            penalty += crlRes.second

            // 3. Nonce echo + RootOfTrust + verifiedBootHash vs ro.boot.vbmeta.digest
            val rotLocked = parsed.deviceLocked
            val rotState = when (parsed.verifiedBootState) {
                0 -> "green"
                1 -> "yellow"
                2 -> "orange"
                3 -> "red"
                else -> "unknown"
            }
            val nonceOk = parsed.challenge != null && parsed.challenge.contentEquals(nonce)
            val teeVbHash = parsed.verifiedBootHashHex.orEmpty().lowercase()
            val vbHashZero = teeVbHash.isNotBlank() && teeVbHash.all { it == '0' }
            val vbHashMismatch = teeVbHash.isNotBlank() && propVbDigest.isNotBlank() &&
                propVbDigest.length >= 32 && teeVbHash != propVbDigest
            val propMismatch = (rotLocked == false && propLocked == "1") ||
                (rotState == "orange" && propBootState.equals("green", true))

            when {
                !nonceOk -> {
                    penalty += 50
                    items.add(
                        CheckItem(
                            "RootOfTrust vs vbmeta",
                            CheckStatus.ERROR,
                            "Nonce Replay",
                            "Attestation challenge in leaf certificate did not echo our fresh 32-byte nonce."
                        )
                    )
                }
                propMismatch -> {
                    penalty += 50
                    items.add(
                        CheckItem(
                            "RootOfTrust vs vbmeta",
                            CheckStatus.ERROR,
                            "Spoofed",
                            "TEE RootOfTrust reports locked=$rotLocked / state=$rotState, while ro.boot.* claims locked=$propLocked / state=$propBootState."
                        )
                    )
                }
                vbHashZero || vbHashMismatch -> {
                    penalty += 45
                    items.add(
                        CheckItem(
                            "RootOfTrust vs vbmeta",
                            CheckStatus.ERROR,
                            "Hash Mismatch",
                            "TEE verifiedBootHash (${teeVbHash.take(12)}…) contradicts ro.boot.vbmeta.digest (${propVbDigest.take(12)}…) — KeyMint spoofing pattern."
                        )
                    )
                }
                rotLocked == false || rotState == "orange" || rotState == "red" -> {
                    penalty += 40
                    items.add(
                        CheckItem(
                            "RootOfTrust vs vbmeta",
                            CheckStatus.ERROR,
                            "Unlocked",
                            "TEE RootOfTrust reports deviceLocked=$rotLocked, verifiedBootState=$rotState."
                        )
                    )
                }
                rotLocked == true && hasCustomRomProps -> {
                    penalty += 38
                    items.add(
                        CheckItem(
                            "RootOfTrust vs vbmeta",
                            CheckStatus.ERROR,
                            "Spoofed TEE?",
                            "TEE claims locked/$rotState on a custom ROM (${props["custom_rom_props"]}). Possible KeyMint/Keybox spoofing."
                        )
                    )
                }
                rotLocked == true && isMediaTek -> {
                    val vbNote = if (teeVbHash.isNotBlank() && propVbDigest.isNotBlank()) " · vbmeta hash matched" else ""
                    items.add(
                        CheckItem(
                            "RootOfTrust vs vbmeta",
                            CheckStatus.INFO,
                            "Locked · MTK",
                            "TEE reports locked/$rotState matching ro.boot.*$vbNote. Caveat: client apps cannot rule out unpatched MTK preloader/EL3 exploits."
                        )
                    )
                }
                rotLocked == true -> {
                    val vbNote = if (teeVbHash.isNotBlank() && propVbDigest.isNotBlank()) " · vbmeta hash matched" else ""
                    items.add(
                        CheckItem(
                            "RootOfTrust vs vbmeta",
                            CheckStatus.OK,
                            "Locked",
                            "TEE RootOfTrust matches locked/$rotState bootloader state$vbNote."
                        )
                    )
                }
                else -> {
                    items.add(
                        CheckItem(
                            "RootOfTrust vs vbmeta",
                            if (hasCustomRomProps) CheckStatus.WARN else CheckStatus.INFO,
                            if (hasCustomRomProps) "Unverified" else "Partial",
                            "Attestation extension parsed ($secLabel), but RootOfTrust fields were absent."
                        )
                    )
                    if (hasCustomRomProps) penalty += 28
                }
            }

            // 4. Tag 709 attestationApplicationId + Patch-Level Tags (catches Oh My Keymint / TrickyStore mismatches)
            val appSigHex = currentAppCertSha256(context)
            val appIdPkgOk = parsed.appPackages.contains(context.packageName)
            val appIdSigOk = appSigHex == null || parsed.appSigDigestsHex.isEmpty() || parsed.appSigDigestsHex.contains(appSigHex)

            val osPatchYm = Build.VERSION.SECURITY_PATCH.replace("-", "").take(6)
            val vendorPatchYm = propVendorPatch.replace("-", "").take(6)
            val teeOsYm = parsed.osPatchLevel?.toString()?.take(6).orEmpty()
            val teeVendorYm = parsed.vendorPatchLevel?.toString()?.take(6).orEmpty()
            val teeBootYm = parsed.bootPatchLevel?.toString()?.take(6).orEmpty()
            val osPatchMismatch = teeOsYm.length == 6 && osPatchYm.length == 6 && teeOsYm != osPatchYm
            val vendorPatchMismatch = teeVendorYm.length == 6 && vendorPatchYm.length == 6 && teeVendorYm != vendorPatchYm
            val patchMismatch = osPatchMismatch || vendorPatchMismatch
            val teeVerifiedLocked = nonceOk && !propMismatch &&
                teeVbHash.isNotBlank() && propVbDigest.isNotBlank() && teeVbHash == propVbDigest &&
                rotLocked == true && rotState == "green" && !hasCustomRomProps
            fun ymToMonths(ym: String): Int? = if (ym.length == 6) {
                val y = ym.take(4).toIntOrNull() ?: return null
                val m = ym.substring(4, 6).toIntOrNull() ?: return null
                y * 12 + m
            } else null
            val bootGapMonths = run {
                val oM = ymToMonths(teeOsYm)
                val bM = ymToMonths(teeBootYm)
                if (oM != null && bM != null) kotlin.math.abs(oM - bM) else 0
            }

            when {
                parsed.appPackages.isNotEmpty() && (!appIdPkgOk || !appIdSigOk) -> {
                    penalty += 48
                    items.add(
                        CheckItem(
                            "App ID & Patch Tags",
                            CheckStatus.ERROR,
                            "Tag 709 Fail",
                            "attestationApplicationId mismatch (pkgs=${parsed.appPackages.take(2)}, sigOk=$appIdSigOk) — KeyMint interceptor signature."
                        )
                    )
                }
                osPatchMismatch -> {
                    penalty += 30
                    items.add(
                        CheckItem(
                            "App ID & Patch Tags",
                            CheckStatus.WARN,
                            "Patch Drift",
                            "TEE os patch (${teeOsYm.ifBlank { "?" }}) differs from OS prop (${osPatchYm.ifBlank { "?" }})" +
                                if (vendorPatchMismatch) "; TEE vendor=${teeVendorYm.ifBlank { "?" }} vs prop=${vendorPatchYm.ifBlank { "?" }}." else "."
                        )
                    )
                }
                vendorPatchMismatch && teeVerifiedLocked -> {
                    items.add(
                        CheckItem(
                            "App ID & Patch Tags",
                            CheckStatus.INFO,
                            "Vendor Patch Lag",
                            "TEE vendor patch (${teeVendorYm.ifBlank { "?" }}) lags OS prop (${vendorPatchYm.ifBlank { "?" }}) while RootOfTrust is locked/green and vbmeta hash matched — common OEM OTA vendor lag; info only."
                        )
                    )
                }
                vendorPatchMismatch -> {
                    penalty += 30
                    items.add(
                        CheckItem(
                            "App ID & Patch Tags",
                            CheckStatus.WARN,
                            "Patch Drift",
                            "TEE vendor patch (${teeVendorYm.ifBlank { "?" }}) differs from OS prop (${vendorPatchYm.ifBlank { "?" }})."
                        )
                    )
                }
                bootGapMonths >= 6 -> {
                    penalty += 18
                    items.add(
                        CheckItem(
                            "App ID & Patch Tags",
                            CheckStatus.WARN,
                            "Boot Gap ${bootGapMonths}m",
                            "TEE osPatch=$teeOsYm vs bootPatch=${parsed.bootPatchLevel} (${bootGapMonths}-month gap) — can indicate spoofed OS patch or unpatched boot/LKM image."
                        )
                    )
                }
                else -> {
                    val tagNote = if (appIdPkgOk && appIdSigOk) "Tag 709 matched APK cert" else "Tag 709 absent"
                    items.add(
                        CheckItem(
                            "App ID & Patch Tags",
                            CheckStatus.OK,
                            "Consistent",
                            "$tagNote · osPatch=${teeOsYm.ifBlank { "?" }}, vendorPatch=${teeVendorYm.ifBlank { "?" }}, bootPatch=${parsed.bootPatchLevel ?: "?"}."
                        )
                    )
                }
            }

            // 5. KeyMint Deep Integrity: keymasterSecurityLevel, origin, creationDateTime skew, VBK, dual-key EC/RSA, Device IDs
            val kmSec = parsed.keymasterSecurityLevel
            val vbk = parsed.verifiedBootKeyHex.orEmpty().lowercase()
            val vbkZero = vbk.isNotBlank() && vbk.all { it == '0' }
            val vbkBadLen = vbk.isNotBlank() && vbk.length != 64
            val originBad = parsed.origin != null && parsed.origin != 0
            val skewMs = parsed.creationDateTimeMs?.let { kotlin.math.abs(System.currentTimeMillis() - it) } ?: 0L
            val skewBad = parsed.creationDateTimeMs != null && skewMs > 10L * 60L * 1000L

            // Dual-key RSA-2048 attestation cross-check (catches split / EC-only keyboxes)
            val rsaNonce = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val rsaChain: List<X509Certificate> = runCatching {
                val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                if (ks.containsAlias(RSA_KEY_ALIAS)) ks.deleteEntry(RSA_KEY_ALIAS)
                val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore")
                kpg.initialize(
                    KeyGenParameterSpec.Builder(RSA_KEY_ALIAS, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                        .setAlgorithmParameterSpec(RSAKeyGenParameterSpec(2048, RSAKeyGenParameterSpec.F4))
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                        .setAttestationChallenge(rsaNonce)
                        .build()
                )
                kpg.generateKeyPair()
                ks.getCertificateChain(RSA_KEY_ALIAS).mapNotNull { it as? X509Certificate }
            }.getOrElse { emptyList() }
            val rsaParsed = rsaChain.firstOrNull()?.let { parseKeyDescription(it.getExtensionValue(ATTESTATION_OID)) }
            val rsaMismatchReasons = mutableListOf<String>()
            val rsaStatus = if (rsaChain.isEmpty() || rsaParsed == null) {
                "unavailable"
            } else {
                val rsaNonceOk = rsaParsed.challenge != null && rsaParsed.challenge.contentEquals(rsaNonce)
                val rsaRootSpki = sha256Hex(rsaChain.last().publicKey.encoded)
                if (!rsaNonceOk) rsaMismatchReasons.add("rsa_nonce")
                if (rsaRootSpki != rootSpki && !trustedRoots.contains(rsaRootSpki)) rsaMismatchReasons.add("rsa_root")
                if (rsaParsed.deviceLocked != parsed.deviceLocked) rsaMismatchReasons.add("locked")
                if (rsaParsed.verifiedBootState != parsed.verifiedBootState) rsaMismatchReasons.add("bootState")
                if (vbk.isNotBlank() && !rsaParsed.verifiedBootKeyHex.isNullOrBlank() && rsaParsed.verifiedBootKeyHex.lowercase() != vbk) rsaMismatchReasons.add("vbk")
                if (teeVbHash.isNotBlank() && !rsaParsed.verifiedBootHashHex.isNullOrBlank() && rsaParsed.verifiedBootHashHex.lowercase() != teeVbHash) rsaMismatchReasons.add("vbHash")
                if (parsed.osPatchLevel != null && rsaParsed.osPatchLevel != null && rsaParsed.osPatchLevel != parsed.osPatchLevel) rsaMismatchReasons.add("osPatch")
                if (parsed.bootPatchLevel != null && rsaParsed.bootPatchLevel != null && rsaParsed.bootPatchLevel != parsed.bootPatchLevel) rsaMismatchReasons.add("bootPatch")
                if (rsaMismatchReasons.isEmpty()) "match(${rsaChain.size})" else "split(${rsaMismatchReasons.joinToString(",")})"
            }

            // Optional Device ID attestation check (API 31+, neutrally skips if unsupported by TEE)
            val devIdMismatch = mutableListOf<String>()
            val devIdStatus = if (Build.VERSION.SDK_INT >= 31) {
                runCatching {
                    val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                    if (ks.containsAlias(DEVID_KEY_ALIAS)) ks.deleteEntry(DEVID_KEY_ALIAS)
                    val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
                    kpg.initialize(
                        KeyGenParameterSpec.Builder(DEVID_KEY_ALIAS, KeyProperties.PURPOSE_SIGN)
                            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                            .setDigests(KeyProperties.DIGEST_SHA256)
                            .setAttestationChallenge(nonce)
                            .setDevicePropertiesAttestationIncluded(true)
                            .build()
                    )
                    kpg.generateKeyPair()
                    val dc = ks.getCertificateChain(DEVID_KEY_ALIAS).firstOrNull() as? X509Certificate
                    val dp = dc?.let { parseKeyDescription(it.getExtensionValue(ATTESTATION_OID)) }
                    if (dp != null) {
                        dp.idBrand?.let { if (!it.equals(Build.BRAND, true)) devIdMismatch.add("brand=$it") }
                        dp.idDevice?.let { if (!it.equals(Build.DEVICE, true)) devIdMismatch.add("device=$it") }
                        dp.idModel?.let { if (!it.equals(Build.MODEL, true)) devIdMismatch.add("model=$it") }
                        dp.idManufacturer?.let { if (!it.equals(Build.MANUFACTURER, true)) devIdMismatch.add("mfr=$it") }
                        if (devIdMismatch.isEmpty()) "match" else "mismatch(${devIdMismatch.joinToString(",")})"
                    } else "absent"
                }.getOrElse { "unsupported" }
            } else "n/a"

            val deepMeta = "attV=${parsed.attestationVersion} kmV=${parsed.keymasterVersion} kmSec=$kmSec " +
                "origin=${parsed.origin ?: "?"} osV=${parsed.osVersion ?: "?"} " +
                "vbk=${if (vbk.length >= 12) "${vbk.take(12)}…" else vbk.ifBlank { "absent" }} " +
                "modHash=${parsed.moduleHashHex?.take(12)?.let { "$it…" } ?: "none"} " +
                "skew=${skewMs}ms rsa=$rsaStatus devId=$devIdStatus"

            when {
                parsed.securityLevel >= 1 && kmSec in 0..0 -> {
                    penalty += 40
                    items.add(
                        CheckItem(
                            "KeyMint Deep Check",
                            CheckStatus.ERROR,
                            "KM Downgrade",
                            "attestationSecurityLevel=${parsed.securityLevel} contradicts Software keymasterSecurityLevel=$kmSec · $deepMeta."
                        )
                    )
                }
                originBad -> {
                    penalty += 48
                    items.add(
                        CheckItem(
                            "KeyMint Deep Check",
                            CheckStatus.ERROR,
                            "Imported Key",
                            "Attestation origin=${parsed.origin} (expected 0=GENERATED) · $deepMeta."
                        )
                    )
                }
                vbkZero || vbkBadLen -> {
                    penalty += 45
                    items.add(
                        CheckItem(
                            "KeyMint Deep Check",
                            CheckStatus.ERROR,
                            "Fake VBK",
                            "Invalid RootOfTrust.verifiedBootKey (len=${vbk.length / 2}B, allZero=$vbkZero) · $deepMeta."
                        )
                    )
                }
                rsaMismatchReasons.isNotEmpty() || devIdMismatch.isNotEmpty() -> {
                    penalty += 42
                    items.add(
                        CheckItem(
                            "KeyMint Deep Check",
                            CheckStatus.ERROR,
                            "Keybox Split",
                            "EC/RSA or Device-ID attestation diverged (${(rsaMismatchReasons + devIdMismatch).joinToString(", ")}) · $deepMeta."
                        )
                    )
                }
                skewBad -> {
                    penalty += 20
                    items.add(
                        CheckItem(
                            "KeyMint Deep Check",
                            CheckStatus.WARN,
                            "Time Skew",
                            "TEE creationDateTime differs from system clock by ${skewMs / 1000}s · $deepMeta."
                        )
                    )
                }
                else -> {
                    items.add(
                        CheckItem(
                            "KeyMint Deep Check",
                            CheckStatus.OK,
                            if (rsaStatus.startsWith("match")) "Verified" else "Consistent",
                            "Hardware origin, security levels, VBK & dual-key checks clean · $deepMeta."
                        )
                    )
                }
            }

            // 6. Deep KeyStore Repeatability + StrongBox Cross-Check (Full Scan)
            if (deep) {
                val latencies = mutableListOf<Long>()
                var noncesOk = true
                var vbkConsistent = true
                var monotonicOk = true
                var prevCreated = parsed.creationDateTimeMs ?: 0L
                for (i in 1..3) {
                    val alias = "arundhara_attest_deep_$i"
                    val sn = ByteArray(32).also { SecureRandom().nextBytes(it) }
                    val t0 = System.nanoTime()
                    val sc = runCatching {
                        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                        if (ks.containsAlias(alias)) ks.deleteEntry(alias)
                        val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
                        kpg.initialize(
                            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                                .setDigests(KeyProperties.DIGEST_SHA256)
                                .setAttestationChallenge(sn)
                                .build()
                        )
                        kpg.generateKeyPair()
                        ks.getCertificateChain(alias).firstOrNull() as? X509Certificate
                    }.getOrNull()
                    latencies.add((System.nanoTime() - t0) / 1_000_000L)
                    val sp = sc?.let { parseKeyDescription(it.getExtensionValue(ATTESTATION_OID)) }
                    if (sp == null || sp.challenge?.contentEquals(sn) != true) noncesOk = false
                    if (sp != null && vbk.isNotBlank() && !sp.verifiedBootKeyHex.isNullOrBlank() && sp.verifiedBootKeyHex.lowercase() != vbk) {
                        vbkConsistent = false
                    }
                    val cr = sp?.creationDateTimeMs
                    if (cr != null) {
                        if (prevCreated > 0L && cr < prevCreated - 2000L) monotonicOk = false
                        prevCreated = maxOf(prevCreated, cr)
                    }
                }
                val sortedLat = latencies.sorted()
                val medLatMs = sortedLat.getOrElse(sortedLat.size / 2) { 0L }

                val sbStatus = if (Build.VERSION.SDK_INT >= 28) {
                    runCatching {
                        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                        if (ks.containsAlias(SB_KEY_ALIAS)) ks.deleteEntry(SB_KEY_ALIAS)
                        val sbn = ByteArray(32).also { SecureRandom().nextBytes(it) }
                        val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
                        kpg.initialize(
                            KeyGenParameterSpec.Builder(SB_KEY_ALIAS, KeyProperties.PURPOSE_SIGN)
                                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                                .setDigests(KeyProperties.DIGEST_SHA256)
                                .setAttestationChallenge(sbn)
                                .setIsStrongBoxBacked(true)
                                .build()
                        )
                        kpg.generateKeyPair()
                        val sbCert = ks.getCertificateChain(SB_KEY_ALIAS).firstOrNull() as? X509Certificate
                        val sbP = sbCert?.let { parseKeyDescription(it.getExtensionValue(ATTESTATION_OID)) }
                        if (sbP == null) "absent"
                        else if (sbP.deviceLocked != parsed.deviceLocked || sbP.verifiedBootState != parsed.verifiedBootState ||
                            (teeVbHash.isNotBlank() && !sbP.verifiedBootHashHex.isNullOrBlank() && sbP.verifiedBootHashHex.lowercase() != teeVbHash)
                        ) "mismatch"
                        else "match"
                    }.getOrElse { "unavailable" }
                } else "n/a"

                onProgress?.invoke(DeepScanProgress(0.98f, 5, "Stage 6/6 · Deep KeyStore & TEE", "Finalizing full device report…"))
                when {
                    !noncesOk || !vbkConsistent || sbStatus == "mismatch" -> {
                        penalty += 42
                        items.add(
                            CheckItem(
                                "Deep KeyStore Audit",
                                CheckStatus.ERROR,
                                "Anomaly",
                                "3-sample EC + StrongBox check failed (noncesOk=$noncesOk, vbkOk=$vbkConsistent, sb=$sbStatus, medLat=${medLatMs}ms)."
                            )
                        )
                    }
                    !monotonicOk -> {
                        penalty += 18
                        items.add(
                            CheckItem(
                                "Deep KeyStore Audit",
                                CheckStatus.WARN,
                                "Clock Jump",
                                "Sequential attestation creationDateTime moved backwards (medLat=${medLatMs}ms, sb=$sbStatus)."
                            )
                        )
                    }
                    else -> {
                        items.add(
                            CheckItem(
                                "Deep KeyStore Audit",
                                CheckStatus.OK,
                                "Verified",
                                "3x EC nonce/VBK/monotonic checks clean · medLat=${medLatMs}ms · StrongBox=$sbStatus."
                            )
                        )
                    }
                }
            }

            // 7. Optional backend server verification
            val cleanUrl = serverUrl.trim()
            if (cleanUrl.startsWith("https://")) {
                val serverRes = postAttestation(cleanUrl, nonce, chain)
                items.add(serverRes.first)
                penalty += serverRes.second
            } else {
                items.add(
                    CheckItem(
                        "Custom Server Verify",
                        CheckStatus.INFO,
                        "Optional",
                        "Add an HTTPS backend URL in Settings for server-side challenge & RKP attestation scoring."
                    )
                )
            }
        }

        // Platform-specific note (honest labeling for MediaTek, Unisoc, Qualcomm/other)
        when {
            isMediaTek -> {
                items.add(
                    CheckItem(
                        "Platform Info (MTK)",
                        CheckStatus.INFO,
                        socLabel,
                        "MediaTek ($socLabel, patch $propVendorPatch). Client apps cannot inspect lk/bl2_ext directly — pair with server checks for full trust."
                    )
                )
            }
            isUnisoc -> {
                items.add(
                    CheckItem(
                        "Platform Info (Unisoc)",
                        CheckStatus.INFO,
                        socLabel,
                        "Unisoc chipset detected — note that valid leaked/private keyboxes require server-side risk checks."
                    )
                )
            }
            else -> {
                items.add(
                    CheckItem(
                        "Platform Info",
                        CheckStatus.INFO,
                        socLabel,
                        "Hardware attestation checked locally; combine with backend verification for full trust."
                    )
                )
            }
        }

        val score = (100 - penalty).coerceIn(5, 99)
        val clean = score >= 85 && items.none { it.status == CheckStatus.ERROR }
        return PhaseResult(score = score, clean = clean, items = items)
    }

    private fun verifyChainSignatures(chain: List<X509Certificate>): String? {
        for (i in 0 until chain.size - 1) {
            val ok = runCatching { chain[i].verify(chain[i + 1].publicKey); true }.getOrDefault(false)
            if (!ok) return "cert[$i]"
        }
        val root = chain.last()
        if (root.issuerX500Principal == root.subjectX500Principal) {
            val rootOk = runCatching { root.verify(root.publicKey); true }.getOrDefault(false)
            if (!rootOk) return "root"
        }
        return null
    }

    private fun loadGoogleRootSpkis(context: Context): Set<String> {
        val out = PINNED_GOOGLE_SPKI_SHA256.toMutableSet()
        val cacheFile = File(context.cacheDir, "google_attestation_roots.json")
        val jsonText = fetchWithCache(GOOGLE_ROOTS_URL, cacheFile, ROOTS_CACHE_MS) ?: return out
        runCatching {
            val arr = JSONArray(jsonText)
            val cf = CertificateFactory.getInstance("X.509")
            for (i in 0 until arr.length()) {
                val pem = arr.optString(i)
                if (pem.contains("BEGIN CERTIFICATE")) {
                    val cert = cf.generateCertificate(ByteArrayInputStream(pem.toByteArray(Charsets.UTF_8))) as X509Certificate
                    out.add(sha256Hex(cert.publicKey.encoded))
                }
            }
        }
        return out
    }

    private fun checkGoogleCrl(context: Context, chain: List<X509Certificate>): Pair<CheckItem, Int> {
        val cacheFile = File(context.cacheDir, "google_attestation_crl.json")
        val jsonText = fetchWithCache(GOOGLE_CRL_URL, cacheFile, CRL_CACHE_MS)
            ?: return CheckItem(
                "Google Keybox CRL",
                CheckStatus.INFO,
                "Offline",
                "Could not reach android.googleapis.com/attestation/status — treated neutrally while offline."
            ) to 0

        return runCatching {
            val entries = JSONObject(jsonText).optJSONObject("entries")
                ?: return CheckItem("Google Keybox CRL", CheckStatus.INFO, "Unavailable", "Unexpected CRL format.") to 0
            for (cert in chain) {
                val serialHex = cert.serialNumber.toString(16).lowercase()
                val hit = entries.optJSONObject(serialHex)
                if (hit != null) {
                    val status = hit.optString("status", "REVOKED")
                    val reason = hit.optString("reason", "KEY_COMPROMISE")
                    return CheckItem(
                        "Google Keybox CRL",
                        CheckStatus.ERROR,
                        status,
                        "Certificate serial $serialHex is marked $status ($reason) in Google's live CRL — revoked keybox detected."
                    ) to 55
                }
            }
            CheckItem(
                "Google Keybox CRL",
                CheckStatus.OK,
                "Clean",
                "None of the ${chain.size} chain serials appear in Google's live CRL (${entries.length()} revoked/suspended entries)."
            ) to 0
        }.getOrElse {
            CheckItem("Google Keybox CRL", CheckStatus.INFO, "Offline", "Failed to parse live CRL JSON.") to 0
        }
    }

    private fun fetchWithCache(urlStr: String, cacheFile: File, maxAgeMs: Long): String? {
        if (cacheFile.exists() && (System.currentTimeMillis() - cacheFile.lastModified()) < maxAgeMs) {
            return runCatching { cacheFile.readText() }.getOrNull()
        }
        val fetched = runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4500
                readTimeout = 5500
            }
            val code = conn.responseCode
            val body = if (code == 200) conn.inputStream.bufferedReader().readText() else null
            conn.disconnect()
            body
        }.getOrNull()
        if (!fetched.isNullOrBlank()) {
            runCatching { cacheFile.writeText(fetched) }
            return fetched
        }
        // Fallback to stale cache if offline
        return if (cacheFile.exists()) runCatching { cacheFile.readText() }.getOrNull() else null
    }

    private fun postAttestation(
        urlStr: String,
        nonce: ByteArray,
        chain: List<X509Certificate>
    ): Pair<CheckItem, Int> = runCatching {
        val payload = JSONObject().apply {
            put("nonce", Base64.encodeToString(nonce, Base64.NO_WRAP))
            put("model", Build.MODEL)
            put("device", Build.DEVICE)
            put("securityPatch", Build.VERSION.SECURITY_PATCH)
            put("chain", JSONArray().apply {
                chain.forEach { put(Base64.encodeToString(it.encoded, Base64.NO_WRAP)) }
            })
        }
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 5000
            readTimeout = 6000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }
        conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
            ?.bufferedReader()?.readText().orEmpty()
        conn.disconnect()
        if (code in 200..299) {
            val json = JSONObject(body)
            val ok = json.optBoolean("valid", false)
            val msg = json.optString("reason", "Server returned valid=$ok")
            if (ok) CheckItem("Custom Server Verify", CheckStatus.OK, "Verified", msg) to 0
            else CheckItem("Custom Server Verify", CheckStatus.ERROR, "Rejected", msg) to 45
        } else {
            CheckItem("Custom Server Verify", CheckStatus.WARN, "HTTP $code", "Server returned status $code.") to 10
        }
    }.getOrElse {
        CheckItem("Custom Server Verify", CheckStatus.WARN, "Offline", "Could not reach server: ${it.message?.take(60)}.") to 8
    }

    @Suppress("DEPRECATION")
    private fun currentAppCertSha256(context: Context): String? = runCatching {
        val pm = context.packageManager
        val sig = if (Build.VERSION.SDK_INT >= 28) {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                .signingInfo?.apkContentsSigners?.firstOrNull()
        } else {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
                .signatures?.firstOrNull()
        }
        sig?.toByteArray()?.let { sha256Hex(it) }
    }.getOrNull()

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun bytesToHex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }

    private data class KeyDesc(
        val attestationVersion: Int = -1,
        val securityLevel: Int = -1,
        val keymasterVersion: Int = -1,
        val keymasterSecurityLevel: Int = -1,
        val challenge: ByteArray? = null,
        val creationDateTimeMs: Long? = null,
        val origin: Int? = null,
        val osVersion: Int? = null,
        val verifiedBootKeyHex: String? = null,
        val deviceLocked: Boolean? = null,
        val verifiedBootState: Int = -1,
        val verifiedBootHashHex: String? = null,
        val osPatchLevel: Int? = null,
        val vendorPatchLevel: Int? = null,
        val bootPatchLevel: Int? = null,
        val moduleHashHex: String? = null,
        val idBrand: String? = null,
        val idDevice: String? = null,
        val idManufacturer: String? = null,
        val idModel: String? = null,
        val appPackages: List<String> = emptyList(),
        val appSigDigestsHex: Set<String> = emptySet()
    )

    // Full ASN.1 DER reader for Android KeyDescription (tags 701, 702, 704, 705, 706, 709, 710/711/716/717, 718, 719, 724)
    private fun parseKeyDescription(extBytes: ByteArray?): KeyDesc {
        if (extBytes == null || extBytes.isEmpty()) return KeyDesc()
        return runCatching {
            val outer = Der.read(extBytes, 0) ?: return KeyDesc()
            if (outer.tag != 0x04) return KeyDesc()
            val seq = Der.read(outer.value, 0) ?: return KeyDesc()
            if (seq.tag != 0x30) return KeyDesc()
            val elems = Der.children(seq.value)
            val attVer = if (elems.isNotEmpty()) Der.intVal(elems[0].value) else -1
            val secLevel = if (elems.size > 1) Der.intVal(elems[1].value) else -1
            val kmVer = if (elems.size > 2) Der.intVal(elems[2].value) else -1
            val kmSec = if (elems.size > 3) Der.intVal(elems[3].value) else -1
            val challenge = if (elems.size > 4 && elems[4].tag == 0x04) elems[4].value else null

            var creationMs: Long? = null
            var origin: Int? = null
            var osVer: Int? = null
            var vbkHex: String? = null
            var locked: Boolean? = null
            var bootState = -1
            var bootHashHex: String? = null
            var osPatch: Int? = null
            var vendorPatch: Int? = null
            var bootPatch: Int? = null
            var moduleHashHex: String? = null
            var idBrand: String? = null
            var idDevice: String? = null
            var idMfr: String? = null
            var idModel: String? = null
            val appPkgs = mutableListOf<String>()
            val appSigs = mutableSetOf<String>()

            for (idx in listOf(7, 6)) {
                if (elems.size <= idx || elems[idx].tag != 0x30) continue
                for (entry in Der.children(elems[idx].value)) {
                    if (!entry.constructed) continue
                    val inner = Der.read(entry.value, 0) ?: continue
                    when (entry.tagNum) {
                        701 -> if (creationMs == null) creationMs = Der.longVal(inner.value)
                        702 -> if (origin == null) origin = Der.intVal(inner.value)
                        704 -> if (locked == null && inner.tag == 0x30) {
                            val rc = Der.children(inner.value)
                            if (rc.size >= 3) {
                                if (rc[0].tag == 0x04 && rc[0].value.isNotEmpty()) {
                                    vbkHex = bytesToHex(rc[0].value)
                                }
                                locked = rc[1].value.firstOrNull()?.let { it != 0.toByte() }
                                bootState = Der.intVal(rc[2].value)
                                if (rc.size >= 4 && rc[3].tag == 0x04) {
                                    bootHashHex = bytesToHex(rc[3].value)
                                }
                            }
                        }
                        705 -> if (osVer == null) osVer = Der.intVal(inner.value)
                        706 -> if (osPatch == null) osPatch = Der.intVal(inner.value)
                        710 -> if (idBrand == null && inner.tag == 0x04) idBrand = String(inner.value, Charsets.UTF_8)
                        711 -> if (idDevice == null && inner.tag == 0x04) idDevice = String(inner.value, Charsets.UTF_8)
                        716 -> if (idMfr == null && inner.tag == 0x04) idMfr = String(inner.value, Charsets.UTF_8)
                        717 -> if (idModel == null && inner.tag == 0x04) idModel = String(inner.value, Charsets.UTF_8)
                        718 -> if (vendorPatch == null) vendorPatch = Der.intVal(inner.value)
                        719 -> if (bootPatch == null) bootPatch = Der.intVal(inner.value)
                        724 -> if (moduleHashHex == null && inner.tag == 0x04) moduleHashHex = bytesToHex(inner.value)
                        709 -> if (inner.tag == 0x04 && appPkgs.isEmpty()) {
                            val appSeq = Der.read(inner.value, 0)
                            if (appSeq != null && appSeq.tag == 0x30) {
                                val ac = Der.children(appSeq.value)
                                if (ac.isNotEmpty() && ac[0].tag == 0x31) {
                                    for (pi in Der.children(ac[0].value)) {
                                        val pic = Der.children(pi.value)
                                        if (pic.isNotEmpty() && pic[0].tag == 0x04) {
                                            appPkgs.add(String(pic[0].value, Charsets.UTF_8))
                                        }
                                    }
                                }
                                if (ac.size > 1 && ac[1].tag == 0x31) {
                                    for (dg in Der.children(ac[1].value)) {
                                        if (dg.tag == 0x04) appSigs.add(bytesToHex(dg.value))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            KeyDesc(
                attestationVersion = attVer,
                securityLevel = secLevel,
                keymasterVersion = kmVer,
                keymasterSecurityLevel = kmSec,
                challenge = challenge,
                creationDateTimeMs = creationMs,
                origin = origin,
                osVersion = osVer,
                verifiedBootKeyHex = vbkHex,
                deviceLocked = locked,
                verifiedBootState = bootState,
                verifiedBootHashHex = bootHashHex,
                osPatchLevel = osPatch,
                vendorPatchLevel = vendorPatch,
                bootPatchLevel = bootPatch,
                moduleHashHex = moduleHashHex,
                idBrand = idBrand,
                idDevice = idDevice,
                idManufacturer = idMfr,
                idModel = idModel,
                appPackages = appPkgs,
                appSigDigestsHex = appSigs
            )
        }.getOrDefault(KeyDesc())
    }

    private object Der {
        data class Node(val tag: Int, val tagNum: Int, val constructed: Boolean, val value: ByteArray, val nextOffset: Int)

        fun read(data: ByteArray, start: Int): Node? {
            if (start >= data.size) return null
            var i = start
            val first = data[i++].toInt() and 0xFF
            val constructed = (first and 0x20) != 0
            var tagNum = first and 0x1F
            if (tagNum == 0x1F) {
                tagNum = 0
                while (i < data.size) {
                    val b = data[i++].toInt() and 0xFF
                    tagNum = (tagNum shl 7) or (b and 0x7F)
                    if ((b and 0x80) == 0) break
                }
            }
            if (i >= data.size) return null
            var len = data[i++].toInt() and 0xFF
            if ((len and 0x80) != 0) {
                val count = len and 0x7F
                if (count > 4 || i + count > data.size) return null
                len = 0
                repeat(count) { len = (len shl 8) or (data[i++].toInt() and 0xFF) }
            }
            if (len < 0 || i + len > data.size) return null
            val out = ByteArrayOutputStream().apply { write(data, i, len) }.toByteArray()
            return Node(first, tagNum, constructed, out, i + len)
        }

        fun children(data: ByteArray): List<Node> {
            val list = mutableListOf<Node>()
            var pos = 0
            while (pos < data.size) {
                val n = read(data, pos) ?: break
                list.add(n)
                pos = n.nextOffset
            }
            return list
        }

        fun intVal(bytes: ByteArray): Int {
            var v = 0
            for (b in bytes) v = (v shl 8) or (b.toInt() and 0xFF)
            return v
        }

        fun longVal(bytes: ByteArray): Long {
            var v = 0L
            for (b in bytes) v = (v shl 8) or (b.toLong() and 0xFFL)
            return v
        }
    }
}
