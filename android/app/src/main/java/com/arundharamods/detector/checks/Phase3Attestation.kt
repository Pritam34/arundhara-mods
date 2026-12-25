package com.arundharamods.detector.checks

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec

/**
 * Phase 3: Genuine Android KeyStore Hardware Key Attestation + RootOfTrust parser
 * + optional backend verification hook + MediaTek EL3 (bl2_ext / fenrir) risk caveat.
 */
object Phase3Attestation {
    private const val KEY_ALIAS = "arundhara_attest_key_v1"
    private const val ATTESTATION_OID = "1.3.6.1.4.1.11129.2.1.17"

    fun isMediaTekDevice(): Boolean {
        val props = if (NativeBridge.isLoaded) NativeBridge.parseKv(NativeBridge.probeKernelAndProps()) else emptyMap()
        val hwStr = "${Build.HARDWARE} ${props["platform"].orEmpty()} ${if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else ""}".lowercase()
        return Regex("\\b(mt\\d+|mediatek|dimensity|helio)\\b").containsMatchIn(hwStr)
    }

    fun detectedSocLabel(): String {
        val soc = if (Build.VERSION.SDK_INT >= 31 && Build.SOC_MODEL.isNotBlank() && Build.SOC_MODEL != "unknown") {
            Build.SOC_MODEL
        } else {
            Build.HARDWARE.orEmpty()
        }
        return soc.ifBlank { "SoC" }
    }

    fun run(serverUrl: String): PhaseResult {
        val items = mutableListOf<CheckItem>()
        var penalty = 0

        val props = if (NativeBridge.isLoaded) NativeBridge.parseKv(NativeBridge.probeKernelAndProps()) else emptyMap()
        val propBootState = props["verified_boot_state"].orEmpty()
        val propLocked = props["flash_locked"].orEmpty()
        val hasCustomRomProps = props["custom_rom_props"].orEmpty().isNotBlank()
        val isMediaTek = isMediaTekDevice()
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
                    "Hardware Key Attestation",
                    CheckStatus.WARN,
                    "Unavailable",
                    "Device KeyStore could not generate an attestation certificate chain (software-only or broken TEE)."
                )
            )
            items.add(
                CheckItem(
                    "RootOfTrust vs ro.boot.*",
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
            val googleRootHint = root.issuerX500Principal.name.contains("f92009e853b6b045", ignoreCase = true) ||
                root.subjectX500Principal.name.contains("Google", ignoreCase = true)

            if (parsed.securityLevel >= 1) {
                items.add(
                    CheckItem(
                        "Key Attestation Chain",
                        CheckStatus.OK,
                        "$secLabel (${chain.size})",
                        "Generated ${chain.size}-cert X.509 chain backed by $secLabel. Root hint: ${if (googleRootHint) "Google-like issuer" else root.issuerX500Principal.name.take(36)} (full crypto check requires server)."
                    )
                )
            } else {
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

            // RootOfTrust vs ro.boot.*
            val rotLocked = parsed.deviceLocked
            val rotState = when (parsed.verifiedBootState) {
                0 -> "green"
                1 -> "yellow"
                2 -> "orange"
                3 -> "red"
                else -> "unknown"
            }
            val propMismatch = (rotLocked == false && propLocked == "1") ||
                (rotState == "orange" && propBootState.equals("green", true))

            when {
                propMismatch -> {
                    penalty += 50
                    items.add(
                        CheckItem(
                            "RootOfTrust vs ro.boot.*",
                            CheckStatus.ERROR,
                            "Spoofed",
                            "TEE RootOfTrust reports locked=$rotLocked / state=$rotState, while ro.boot.* claims locked=$propLocked / state=$propBootState (lkpatcher/resetprop pattern)."
                        )
                    )
                }
                rotLocked == false || rotState == "orange" || rotState == "red" -> {
                    penalty += 40
                    items.add(
                        CheckItem(
                            "RootOfTrust vs ro.boot.*",
                            CheckStatus.ERROR,
                            "Unlocked",
                            "TEE RootOfTrust reports deviceLocked=$rotLocked, verifiedBootState=$rotState."
                        )
                    )
                }
                rotLocked == true && hasCustomRomProps -> {
                    penalty += 35
                    items.add(
                        CheckItem(
                            "RootOfTrust vs ro.boot.*",
                            CheckStatus.ERROR,
                            "Spoofed TEE?",
                            "TEE claims locked/$rotState on a custom ROM (${props["custom_rom_props"]}). Verify certificate chain on server for Keybox/TrickyStore spoofing or self-signed AVB key."
                        )
                    )
                }
                rotLocked == true && isMediaTek -> {
                    penalty += 15
                    items.add(
                        CheckItem(
                            "RootOfTrust vs ro.boot.*",
                            CheckStatus.WARN,
                            "EL3 Caveat",
                            "TEE reports locked/$rotState, matching ro.boot.* — caveat: preloader/EL3 exploits (bl2_ext/fenrir) can spoof state before TEE boots on unpatched MTK."
                        )
                    )
                }
                rotLocked == true -> {
                    items.add(
                        CheckItem(
                            "RootOfTrust vs ro.boot.*",
                            CheckStatus.OK,
                            "Locked",
                            "TEE RootOfTrust matches locked/$rotState bootloader state."
                        )
                    )
                }
                else -> {
                    if (hasCustomRomProps) {
                        penalty += 28
                        items.add(
                            CheckItem(
                                "RootOfTrust vs ro.boot.*",
                                CheckStatus.WARN,
                                "Unverified",
                                "RootOfTrust field absent ($secLabel) on a custom ROM (${props["custom_rom_props"]}). Server-side chain verification required."
                            )
                        )
                    } else {
                        items.add(
                            CheckItem(
                                "RootOfTrust vs ro.boot.*",
                                CheckStatus.INFO,
                                "Partial",
                                "Attestation extension parsed ($secLabel), but RootOfTrust fields were absent."
                            )
                        )
                    }
                }
            }

            // Optional backend server verification
            val cleanUrl = serverUrl.trim()
            if (cleanUrl.startsWith("https://")) {
                val serverRes = postAttestation(cleanUrl, nonce, chain)
                items.add(serverRes.first)
                penalty += serverRes.second
            } else {
                items.add(
                    CheckItem(
                        "Server CA & Live CRL",
                        CheckStatus.INFO,
                        "Local Only",
                        "No HTTPS attestation backend set in Settings. Add your server URL to verify Google Root CA signatures and live keybox CRL revocations."
                    )
                )
            }
        }

        // MediaTek-only EL3 bootchain risk check (hidden automatically on Snapdragon / non-MTK phones)
        if (isMediaTek) {
            val vendorPatch = props["vendor_patch"].orEmpty().ifBlank { Build.VERSION.SECURITY_PATCH }
            items.add(
                CheckItem(
                    "MTK Bootchain Exploit Risk",
                    CheckStatus.WARN,
                    "MTK Review",
                    "Detected MediaTek platform ($socLabel, patch $vendorPatch). Client apps cannot read lk/bl2_ext directly — pair with server risk scoring."
                )
            )
            penalty += 10
        }

        val score = (100 - penalty).coerceIn(5, 99)
        val clean = penalty < 25 && items.none { it.status == CheckStatus.ERROR }
        return PhaseResult(score = score, clean = clean, items = items)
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
        if (code in 200..299) {
            val json = JSONObject(body)
            val ok = json.optBoolean("valid", false)
            val msg = json.optString("reason", "Server returned valid=$ok")
            if (ok) {
                CheckItem("Server CA & Live CRL", CheckStatus.OK, "Verified", msg) to 0
            } else {
                CheckItem("Server CA & Live CRL", CheckStatus.ERROR, "Rejected", msg) to 45
            }
        } else {
            CheckItem("Server CA & Live CRL", CheckStatus.WARN, "HTTP $code", "Server returned status $code.") to 10
        }
    }.getOrElse {
        CheckItem("Server CA & Live CRL", CheckStatus.WARN, "Offline", "Could not reach server: ${it.message?.take(60)}.") to 8
    }

    private data class KeyDesc(
        val securityLevel: Int = -1,
        val deviceLocked: Boolean? = null,
        val verifiedBootState: Int = -1
    )

    // Minimal DER reader for KeyDescription (attestationSecurityLevel + teeEnforced tag 704 RootOfTrust)
    private fun parseKeyDescription(extBytes: ByteArray?): KeyDesc {
        if (extBytes == null || extBytes.isEmpty()) return KeyDesc()
        return runCatching {
            val outer = Der.read(extBytes, 0) ?: return KeyDesc()
            if (outer.tag != 0x04) return KeyDesc() // OCTET STRING wrapper
            val seq = Der.read(outer.value, 0) ?: return KeyDesc()
            if (seq.tag != 0x30) return KeyDesc() // KeyDescription SEQUENCE
            val elems = Der.children(seq.value)
            val secLevel = if (elems.size > 1) Der.intVal(elems[1].value) else -1
            var locked: Boolean? = null
            var bootState = -1
            // Check both teeEnforced [7] and softwareEnforced [6] for RootOfTrust tag [704]
            for (idx in listOf(7, 6)) {
                if (locked != null) break
                if (elems.size > idx && elems[idx].tag == 0x30) {
                    for (entry in Der.children(elems[idx].value)) {
                        if (entry.tagNum == 704 && entry.constructed) {
                            val rotSeq = Der.read(entry.value, 0)
                            if (rotSeq != null && rotSeq.tag == 0x30) {
                                val rc = Der.children(rotSeq.value)
                                if (rc.size >= 3) {
                                    locked = rc[1].value.firstOrNull()?.let { it != 0.toByte() }
                                    bootState = Der.intVal(rc[2].value)
                                    break
                                }
                            }
                        }
                    }
                }
            }
            KeyDesc(secLevel, locked, bootState)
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
    }
}
