package com.arundharamods.detector.checks

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

object Phase2Checker {
    suspend fun run(context: Context): PhaseResult {
        val items = mutableListOf<CheckItem>()
        var penalty = 0

        if (!NativeBridge.isLoaded) {
            items.add(
                CheckItem(
                    "Native Engine (NDK)",
                    CheckStatus.WARN,
                    "Unavailable",
                    "libarundhara_native.so failed to load for this ABI; running Java/Kotlin checks only."
                )
            )
            penalty += 15
        } else {
            // 1. Direct ARM64 svc #0 syscall vs libc consistency
            val sc = NativeBridge.parseKv(NativeBridge.probeDirectSyscalls())
            val rawFound = sc["raw_found"]?.toIntOrNull() ?: 0
            val mismatch = sc["mismatch"]?.toIntOrNull() ?: 0
            val arch = sc["arch"] ?: "syscall"
            when {
                mismatch > 0 -> {
                    penalty += 45
                    items.add(
                        CheckItem(
                            "Direct Syscall vs libc",
                            CheckStatus.ERROR,
                            "Hooked",
                            "[$arch] Direct syscall disagreed with libc access() on ${sc["mismatch_paths"]}."
                        )
                    )
                }
                rawFound > 0 -> {
                    penalty += 50
                    items.add(
                        CheckItem(
                            "Direct Syscall vs libc",
                            CheckStatus.ERROR,
                            "Root Paths",
                            "[$arch] Direct kernel probe found: ${sc["raw_paths"]}."
                        )
                    )
                }
                else -> {
                    items.add(
                        CheckItem(
                            "Direct Syscall vs libc",
                            CheckStatus.OK,
                            "Match",
                            "[$arch] Raw kernel faccessat agrees with libc across 10 sensitive paths."
                        )
                    )
                }
            }

            // 2. isolatedProcess MountInfo check (falls back to in-process if bind times out)
            val isoRaw = withTimeoutOrNull(2200L) { queryIsolatedMounts(context) }
            val mountRaw = isoRaw ?: NativeBridge.scanMounts()
            val srcTag = if (isoRaw != null) "isolatedProcess" else "in-process"
            if (mountRaw == "unreadable") {
                items.add(
                    CheckItem(
                        "isolatedProcess MountInfo",
                        CheckStatus.INFO,
                        "Restricted",
                        "Kernel blocked mountinfo read from $srcTag."
                    )
                )
            } else {
                val mv = NativeBridge.parseSemicolonKv(mountRaw)
                val susp = mv["suspicious"]?.toIntOrNull() ?: 0
                val ovl = mv["overlay_sys"]?.toIntOrNull() ?: 0
                val hits = mv["hits"].orEmpty()
                when {
                    susp > 0 -> {
                        penalty += 42
                        items.add(
                            CheckItem(
                                "isolatedProcess MountInfo",
                                CheckStatus.ERROR,
                                "Anomaly",
                                "[$srcTag] Detected $susp suspicious mount token(s): $hits (overlay_sys=$ovl)."
                            )
                        )
                    }
                    ovl > 0 -> {
                        penalty += 22
                        items.add(
                            CheckItem(
                                "isolatedProcess MountInfo",
                                CheckStatus.WARN,
                                "OverlayFS",
                                "[$srcTag] Found $ovl overlay mount(s) over system/vendor/product partitions."
                            )
                        )
                    }
                    else -> {
                        items.add(
                            CheckItem(
                                "isolatedProcess MountInfo",
                                CheckStatus.OK,
                                "Clean",
                                "[$srcTag] No magisk, KSU, APatch, or shadow overlay leaks visible."
                            )
                        )
                    }
                }
            }

            // 3. Zygisk & Memory Maps
            val mpRaw = NativeBridge.scanMaps()
            if (mpRaw == "unreadable") {
                items.add(
                    CheckItem(
                        "Zygisk & Memory Maps",
                        CheckStatus.INFO,
                        "Restricted",
                        "Could not read /proc/self/maps."
                    )
                )
            } else {
                val mp = NativeBridge.parseSemicolonKv(mpRaw)
                val rwx = mp["rwx_anon"]?.toIntOrNull() ?: 0
                val memfd = mp["memfd_exec"]?.toIntOrNull() ?: 0
                val hits = mp["hits"].orEmpty()
                when {
                    hits.isNotBlank() -> {
                        penalty += 45
                        items.add(
                            CheckItem(
                                "Zygisk & Memory Maps",
                                CheckStatus.ERROR,
                                "Injected",
                                "Suspicious library/mapping token(s) in process maps: $hits (rwx_anon=$rwx, memfd=$memfd)."
                            )
                        )
                    }
                    memfd > 0 || rwx > 3 -> {
                        penalty += 24
                        items.add(
                            CheckItem(
                                "Zygisk & Memory Maps",
                                CheckStatus.WARN,
                                "Suspicious",
                                "Found anonymous rwxp=$rwx, non-JIT executable memfd=$memfd."
                            )
                        )
                    }
                    else -> {
                        items.add(
                            CheckItem(
                                "Zygisk & Memory Maps",
                                CheckStatus.OK,
                                "Clean",
                                "No injected Zygisk, Frida, LSPosed, or abnormal memfd mappings detected."
                            )
                        )
                    }
                }
            }

            // 4. Kernel, SELinux, SuSFS, KSU prctl & Custom ROM / Spoofed Boot Props
            val kp = NativeBridge.parseKv(NativeBridge.probeKernelAndProps())
            val selinux = kp["selinux"].orEmpty()
            val ktags = kp["kernel_tags"].orEmpty()
            val officialBuilder = kp["official_kernel_builder"] == "1"
            val ksuPrctlHit = kp["ksu_prctl_hit"] == "1"
            val ksuPrctlVer = kp["ksu_prctl_ver"].orEmpty()
            val romProps = kp["custom_rom_props"].orEmpty()
            val vbs = kp["verified_boot_state"].orEmpty()
            val locked = kp["flash_locked"].orEmpty()
            val vbState = kp["vbmeta_state"].orEmpty()
            val buildTags = kp["build_tags"].orEmpty()
            val vbDigest = kp["vbmeta_digest"].orEmpty()
            val rel = kp["uname_rel"].orEmpty()
            val procVer = kp["proc_version"].orEmpty()
            val bUser = kp["build_user"].orEmpty()
            val bHost = kp["build_host"].orEmpty()

            if (ksuPrctlHit) {
                penalty += 55
                items.add(
                    CheckItem(
                        "KernelSU / SukiSU prctl",
                        CheckStatus.ERROR,
                        "Detected",
                        "Kernel responded to KSU magic prctl (0xDEADBEEF, ver=$ksuPrctlVer)."
                    )
                )
            } else {
                items.add(
                    CheckItem(
                        "KernelSU / SukiSU prctl",
                        CheckStatus.OK,
                        "No Hook",
                        "Kernel rejected KSU prctl probe (expected on stock or patched-prctl kernels)."
                    )
                )
            }

            val kIssues = mutableListOf<String>()
            var kSeverity = CheckStatus.OK
            if (selinux == "0") {
                kIssues.add("SELinux Permissive")
                kSeverity = CheckStatus.ERROR
                penalty += 40
            }
            if (ktags.isNotBlank()) {
                kIssues.add("custom kernel tags=$ktags")
                kSeverity = CheckStatus.ERROR
                penalty += 40
            } else if (!officialBuilder && rel.isNotBlank()) {
                kIssues.add("non-OEM kernel builder")
                if (kSeverity == CheckStatus.OK) kSeverity = CheckStatus.WARN
                penalty += 22
            }
            if (vbs.equals("orange", true) || locked == "0") {
                kIssues.add("bootState=${vbs.ifBlank { "?" }}, flash.locked=${locked.ifBlank { "?" }}")
                if (kSeverity != CheckStatus.ERROR) kSeverity = CheckStatus.WARN
                penalty += 26
            }
            if (buildTags.contains("test-keys")) {
                kIssues.add("test-keys build")
                if (kSeverity == CheckStatus.OK) kSeverity = CheckStatus.WARN
                penalty += 18
            }
            val digestShort = if (vbDigest.length >= 12) "${vbDigest.take(12)}…" else vbDigest.ifBlank { "hidden" }
            items.add(
                CheckItem(
                    "Kernel, SELinux & vbmeta",
                    kSeverity,
                    when (kSeverity) {
                        CheckStatus.OK -> if (selinux == "1") "Enforcing" else "Stock"
                        CheckStatus.WARN -> "Custom"
                        else -> "Modified"
                    },
                    if (kIssues.isEmpty()) {
                        "Kernel $rel · SELinux=${if (selinux == "1") "Enforcing" else selinux.ifBlank { "hidden" }} · vbmeta=$digestShort."
                    } else {
                        "Flags: ${kIssues.joinToString(" · ")} · $procVer · vbmeta=$digestShort."
                    }
                )
            )

            // 5. Custom ROM & Spoofed Verified-Boot Prop Contradiction
            val claimsLockedGreen = vbs.equals("green", true) && locked == "1" && vbState.equals("locked", true)
            if (romProps.isNotBlank() && claimsLockedGreen) {
                penalty += 48
                items.add(
                    CheckItem(
                        "Boot Prop Spoof Check",
                        CheckStatus.ERROR,
                        "Spoofed",
                        "Custom ROM props ($romProps, builder $bUser@$bHost) contradict ro.boot.verifiedbootstate=green / flash.locked=1 / vbmeta=locked — props appear spoofed."
                    )
                )
            } else if (romProps.isNotBlank()) {
                penalty += 30
                items.add(
                    CheckItem(
                        "Custom ROM Properties",
                        CheckStatus.WARN,
                        "Custom ROM",
                        "Detected non-stock ROM props: $romProps (builder $bUser@$bHost)."
                    )
                )
            } else {
                items.add(
                    CheckItem(
                        "Boot Prop Spoof Check",
                        CheckStatus.OK,
                        "Consistent",
                        "No custom ROM property contradiction against ro.boot.*."
                    )
                )
            }
        }

        // 5. Framework / LSPosed / Xposed Reflection & Stack Trace
        val xposedClasses = listOf(
            "de.robv.android.xposed.XposedBridge",
            "de.robv.android.xposed.XposedHelpers",
            "org.lsposed.lspd.core.Main",
            "io.github.libxposed.api.XposedInterface"
        )
        val foundClasses = xposedClasses.filter { cls ->
            runCatching { Class.forName(cls, false, Phase2Checker::class.java.classLoader); true }.getOrDefault(false)
        }
        val stackHits = runCatching {
            Throwable().stackTrace.mapNotNull { it.className }
                .filter { c ->
                    val l = c.lowercase()
                    l.contains("xposed") || l.contains("lsposed") || l.contains("edxp") || l.contains("zygisk") || l.contains("frida")
                }.distinct()
        }.getOrDefault(emptyList())

        if (foundClasses.isNotEmpty() || stackHits.isNotEmpty()) {
            penalty += 48
            items.add(
                CheckItem(
                    "Framework & LSPosed Check",
                    CheckStatus.ERROR,
                    "Hook Found",
                    "Detected classes/frames: ${(foundClasses + stackHits).joinToString(", ")}."
                )
            )
        } else {
            items.add(
                CheckItem(
                    "Framework & LSPosed Check",
                    CheckStatus.OK,
                    "Intact",
                    "No XposedBridge, LSPosed, or Zygisk frames found in classloader or stack trace."
                )
            )
        }

        val score = (100 - penalty).coerceIn(5, 99)
        val clean = penalty < 25 && items.none { it.status == CheckStatus.ERROR }
        return PhaseResult(score = score, clean = clean, items = items)
    }

    private suspend fun queryIsolatedMounts(context: Context): String? =
        suspendCancellableCoroutine { cont ->
            var bound = false
            lateinit var conn: ServiceConnection
            conn = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                    val remote = Messenger(service)
                    val replyHandler = object : Handler(Looper.getMainLooper()) {
                        override fun handleMessage(msg: Message) {
                            if (msg.what == IsolatedProbeService.MSG_SCAN_MOUNTS_REPLY) {
                                val res = msg.data.getString(IsolatedProbeService.KEY_RESULT)
                                runCatching { context.unbindService(conn) }
                                if (cont.isActive) cont.resume(res)
                            }
                        }
                    }
                    val req = Message.obtain(null, IsolatedProbeService.MSG_SCAN_MOUNTS).apply {
                        replyTo = Messenger(replyHandler)
                    }
                    runCatching { remote.send(req) }.onFailure {
                        runCatching { context.unbindService(conn) }
                        if (cont.isActive) cont.resume(null)
                    }
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    if (cont.isActive) cont.resume(null)
                }
            }
            val intent = Intent(context, IsolatedProbeService::class.java)
            bound = runCatching {
                context.bindService(intent, conn, Context.BIND_AUTO_CREATE)
            }.getOrDefault(false)
            if (!bound && cont.isActive) {
                cont.resume(null)
            }
            cont.invokeOnCancellation {
                if (bound) runCatching { context.unbindService(conn) }
            }
        }
}
