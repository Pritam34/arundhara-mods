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
            // 1. Multi-syscall (faccessat / faccessat2 / newfstatat / openat O_PATH) + errno + libc prologue
            val sc = NativeBridge.parseKv(NativeBridge.probeDirectSyscalls())
            val rawFound = sc["raw_found"]?.toIntOrNull() ?: 0
            val mismatch = sc["mismatch"]?.toIntOrNull() ?: 0
            val errnoMismatch = sc["errno_mismatch"]?.toIntOrNull() ?: 0
            val susPathHit = sc["sus_path_hit"] == "1"
            val adbErr = sc["adb_errno"].orEmpty()
            val sysErr = sc["sys_errno"].orEmpty()
            val noneErr = sc["none_errno"].orEmpty()
            val adbNs = sc["adb_ns"]?.toLongOrNull() ?: 0L
            val sysNs = sc["sys_ns"]?.toLongOrNull() ?: 0L
            val noneNs = sc["none_ns"]?.toLongOrNull() ?: 0L
            val refNs = maxOf(sysNs, noneNs)
            val timingAnomaly = adbNs > 2500L && sysNs > 0L && noneNs > 0L &&
                adbNs >= (refNs * 2.4).toLong() && (adbNs - refNs) >= 3500L
            val libcHooks = sc["libc_hooks"].orEmpty()
            val arch = sc["arch"] ?: "syscall"
            val errnoMeta = "adb=[$adbErr] sys=[$sysErr] none=[$noneErr] ($adbNs/$sysNs/${noneNs}ns)"
            when {
                libcHooks.isNotBlank() -> {
                    penalty += 52
                    items.add(
                        CheckItem(
                            "Multi-Syscall & Hooks",
                            CheckStatus.ERROR,
                            "libc Hooked",
                            "[$arch] ARM64 branch trampoline detected at prologue of: $libcHooks."
                        )
                    )
                }
                mismatch > 0 -> {
                    penalty += 48
                    items.add(
                        CheckItem(
                            "Multi-Syscall & Hooks",
                            CheckStatus.ERROR,
                            "Diverged",
                            "[$arch] Raw syscalls disagreed with libc/stat/openat: ${sc["mismatch_paths"]} · $errnoMeta."
                        )
                    )
                }
                rawFound > 0 -> {
                    penalty += 50
                    items.add(
                        CheckItem(
                            "Multi-Syscall & Hooks",
                            CheckStatus.ERROR,
                            "Root Paths",
                            "[$arch] Direct kernel probe exposed: ${sc["raw_paths"]}."
                        )
                    )
                }
                susPathHit -> {
                    penalty += 42
                    items.add(
                        CheckItem(
                            "Multi-Syscall & Hooks",
                            CheckStatus.ERROR,
                            "sus_path?",
                            "[$arch] /data/adb returned fake ENOENT or readlinkat divergence vs /data/system (SuSFS sus_path signature) · $errnoMeta."
                        )
                    )
                }
                errnoMismatch > 0 -> {
                    penalty += 38
                    items.add(
                        CheckItem(
                            "Multi-Syscall & Hooks",
                            CheckStatus.ERROR,
                            "errno Diff",
                            "[$arch] EACCES vs ENOENT contradiction across syscalls: ${sc["errno_paths"]} · $errnoMeta."
                        )
                    )
                }
                timingAnomaly -> {
                    penalty += 26
                    val ratio = if (refNs > 0L) "%.1f".format(adbNs.toDouble() / refNs.toDouble()) else "?"
                    items.add(
                        CheckItem(
                            "Multi-Syscall & Hooks",
                            CheckStatus.WARN,
                            "Timing Hook",
                            "[$arch] Median faccessat(/data/adb) is ${ratio}x slower (+${adbNs - refNs}ns) than baseline /data/system & missing path — kernel tracepoint/SUSFS hook signature · $errnoMeta."
                        )
                    )
                }
                else -> {
                    items.add(
                        CheckItem(
                            "Multi-Syscall & Hooks",
                            CheckStatus.OK,
                            "Match",
                            "[$arch] faccessat, newfstatat, openat(O_PATH), readlinkat & libc prologues agree · $errnoMeta."
                        )
                    )
                }
            }

            // 2. isolatedProcess MountInfo vs in-process diff (tokens + SUSFS dangling parent_id + dup_sys + st_dev)
            val isoRaw = withTimeoutOrNull(2200L) { queryIsolatedMounts(context) }
            val appRaw = NativeBridge.scanMounts()
            val mountRaw = isoRaw ?: appRaw
            val srcTag = if (isoRaw != null) "isolatedProcess" else "in-process"
            val isoLines = isoRaw?.let { NativeBridge.parseSemicolonKv(it)["mount_lines"]?.toIntOrNull() }
            val appLines = NativeBridge.parseSemicolonKv(appRaw)["mount_lines"]?.toIntOrNull()
            val countNote = if (isoLines != null && appLines != null) " · iso/app=$isoLines/$appLines" else ""
            if (mountRaw == "unreadable") {
                items.add(
                    CheckItem(
                        "Mount Namespace",
                        CheckStatus.INFO,
                        "Restricted",
                        "Kernel blocked mountinfo read from $srcTag."
                    )
                )
            } else {
                val mv = NativeBridge.parseSemicolonKv(mountRaw)
                val susp = mv["suspicious"]?.toIntOrNull() ?: 0
                val ovl = mv["overlay_sys"]?.toIntOrNull() ?: 0
                val orphan = mv["orphan_parents"]?.toIntOrNull() ?: 0
                val dupSys = mv["dup_sys"]?.toIntOrNull() ?: 0
                val devMm = mv["dev_mismatch"]?.toIntOrNull() ?: 0
                val hits = mv["hits"].orEmpty()
                when {
                    susp > 0 || devMm > 0 -> {
                        penalty += 45
                        items.add(
                            CheckItem(
                                "Mount Namespace",
                                CheckStatus.ERROR,
                                "Anomaly",
                                "[$srcTag] Suspicious mounts=$susp, dev_mismatch=$devMm, hits=$hits (overlay=$ovl, orphan_parent=$orphan)$countNote."
                            )
                        )
                    }
                    orphan > 0 || dupSys > 0 -> {
                        penalty += 28
                        items.add(
                            CheckItem(
                                "Mount Namespace",
                                CheckStatus.WARN,
                                "Inconsistent",
                                "[$srcTag] mountinfo chain anomaly (orphan_parent=$orphan, dup_sys=$dupSys)$countNote — possible SUSFS mount hiding."
                            )
                        )
                    }
                    ovl > 0 -> {
                        penalty += 22
                        items.add(
                            CheckItem(
                                "Mount Namespace",
                                CheckStatus.WARN,
                                "OverlayFS",
                                "[$srcTag] Found $ovl overlay mount(s) over system/vendor/product/APEX partitions$countNote."
                            )
                        )
                    }
                    else -> {
                        items.add(
                            CheckItem(
                                "Mount Namespace",
                                CheckStatus.OK,
                                "Clean",
                                "[$srcTag] Mount table, parent-ID chain, and st_dev checks clean$countNote."
                            )
                        )
                    }
                }
            }

            // 3. Memory Maps, smaps Private_Dirty (defeats BreZygisk CSOLoader/unmapping), threads & TracerPid
            val mpRaw = NativeBridge.scanMaps()
            val rt = NativeBridge.parseKv(NativeBridge.probeRuntimeIntegrity())
            val smapsOk = rt["smaps_readable"] == "1"
            val dirtyKb = rt["dirty_exec_kb"]?.toIntOrNull() ?: 0
            val dirtyLibs = rt["dirty_libs"].orEmpty()
            val badThreads = rt["bad_threads"].orEmpty()
            val tracerPid = rt["tracer_pid"]?.toIntOrNull() ?: 0

            if (mpRaw == "unreadable") {
                items.add(
                    CheckItem(
                        "Memory, Hooks & Threads",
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
                    hits.isNotBlank() || badThreads.isNotBlank() -> {
                        penalty += 48
                        val parts = buildList {
                            if (hits.isNotBlank()) add("maps=[$hits]")
                            if (badThreads.isNotBlank()) add("threads=[$badThreads]")
                        }
                        items.add(
                            CheckItem(
                                "Memory, Hooks & Threads",
                                CheckStatus.ERROR,
                                "Injected",
                                "${parts.joinToString(" · ")} (rwx=$rwx, memfd=$memfd, dirty=${dirtyKb}kB)."
                            )
                        )
                    }
                    dirtyKb > 0 -> {
                        penalty += 34
                        items.add(
                            CheckItem(
                                "Memory, Hooks & Threads",
                                CheckStatus.ERROR,
                                "Dirty Code",
                                "Executable read-only code pages modified via COW ($dirtyKb kB: $dirtyLibs) — inline hook signature (LSPlant/Dobby/Vector/BreZygisk)."
                            )
                        )
                    }
                    tracerPid != 0 -> {
                        penalty += 35
                        items.add(
                            CheckItem(
                                "Memory, Hooks & Threads",
                                CheckStatus.ERROR,
                                "Traced",
                                "Non-zero TracerPid=$tracerPid in /proc/self/status."
                            )
                        )
                    }
                    memfd > 0 || rwx > 3 -> {
                        penalty += 22
                        items.add(
                            CheckItem(
                                "Memory, Hooks & Threads",
                                CheckStatus.WARN,
                                "Suspicious",
                                "Found anonymous rwxp=$rwx, non-JIT executable memfd=$memfd."
                            )
                        )
                    }
                    else -> {
                        items.add(
                            CheckItem(
                                "Memory, Hooks & Threads",
                                CheckStatus.OK,
                                "Clean",
                                "No Zygisk/ReZygisk/Vector/Frida tokens, dirty code pages, bad threads, or TracerPid (smaps_readable=$smapsOk)."
                            )
                        )
                    }
                }
            }

            // 4. Kernel, SELinux, SuSFS, KSU/FinaSU/UKSU prctl & uname spoof cross-check
            val kp = NativeBridge.parseKv(NativeBridge.probeKernelAndProps())
            val selinux = kp["selinux"].orEmpty()
            val ktags = kp["kernel_tags"].orEmpty()
            val builderStatus = kp["builder_status"]?.toIntOrNull() ?: 0
            val procReadable = kp["proc_readable"] == "1"
            val unameMismatchProp = kp["uname_prop_mismatch"] == "1"
            val ksuPrctlHit = kp["ksu_prctl_hit"] == "1"
            val ksuPrctlVer = kp["ksu_prctl_ver"].orEmpty()
            val romProps = kp["custom_rom_props"].orEmpty()
            val vbs = kp["verified_boot_state"].orEmpty()
            val locked = kp["flash_locked"].orEmpty()
            val vbState = kp["vbmeta_state"].orEmpty()
            val warrantyBit = kp["warranty_bit"].orEmpty()
            val debuggable = kp["debuggable"].orEmpty()
            val secure = kp["secure"].orEmpty()
            val buildTags = kp["build_tags"].orEmpty()
            val vbDigest = kp["vbmeta_digest"].orEmpty()
            val rel = kp["uname_rel"].orEmpty()
            val roKernel = kp["ro_kernel_ver"].orEmpty()
            val javaOsVer = runCatching { System.getProperty("os.version").orEmpty() }.getOrDefault("")
            val procVer = kp["proc_version"].orEmpty()
            val bUser = kp["build_user"].orEmpty()
            val bHost = kp["build_host"].orEmpty()

            if (ksuPrctlHit) {
                penalty += 55
                items.add(
                    CheckItem(
                        "KSU / FinaSU / UKSU",
                        CheckStatus.ERROR,
                        "Detected",
                        "Kernel responded to KSU magic prctl (0xDEADBEEF, ver=$ksuPrctlVer)."
                    )
                )
            } else {
                items.add(
                    CheckItem(
                        "KSU / FinaSU / UKSU",
                        CheckStatus.OK,
                        "No Hook",
                        "Legacy KSU prctl rejected (note: tracepoint syscall redirect / SUSFS can mask this from app UIDs)."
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
                kIssues.add("kernel tags=$ktags")
                kSeverity = CheckStatus.ERROR
                penalty += 42
            } else if (builderStatus == 0 && rel.isNotBlank()) {
                kIssues.add("non-OEM kernel builder")
                if (kSeverity == CheckStatus.OK) kSeverity = CheckStatus.WARN
                penalty += 24
            }
            val javaUnameDiff = javaOsVer.isNotBlank() && rel.isNotBlank() && javaOsVer != rel
            if (unameMismatchProp || javaUnameDiff) {
                kIssues.add("uname mismatch (uname=$rel, os.version=$javaOsVer, ro.kernel=$roKernel)")
                kSeverity = CheckStatus.ERROR
                penalty += 38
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
            val procNote = when {
                procReadable -> procVer.take(90)
                builderStatus == 2 -> "/proc/version hidden (GKI -ab uname unverified)"
                else -> "/proc/version hidden"
            }
            items.add(
                CheckItem(
                    "Kernel, SELinux & vbmeta",
                    kSeverity,
                    when (kSeverity) {
                        CheckStatus.OK -> if (builderStatus == 2) "Unverified" else if (selinux == "1") "Enforcing" else "Stock"
                        CheckStatus.WARN -> "Custom"
                        else -> "Modified"
                    },
                    if (kIssues.isEmpty()) {
                        "$rel · $procNote · vbmeta=$digestShort."
                    } else {
                        "Flags: ${kIssues.joinToString(" · ")} · $procNote · vbmeta=$digestShort."
                    }
                )
            )

            // 5. Boot Prop & Custom ROM Spoof Contradictions
            val claimsLockedGreen = vbs.equals("green", true) && locked == "1" && vbState.equals("locked", true)
            val internalContradiction = (locked == "1" && vbState.equals("unlocked", true)) ||
                (warrantyBit == "1" && locked == "1") ||
                debuggable == "1" ||
                secure == "0"
            when {
                internalContradiction -> {
                    penalty += 48
                    items.add(
                        CheckItem(
                            "Boot Prop Consistency",
                            CheckStatus.ERROR,
                            "Contradiction",
                            "Contradictory boot props: locked=$locked, vbmeta=$vbState, warranty=$warrantyBit, debuggable=$debuggable, secure=$secure."
                        )
                    )
                }
                romProps.isNotBlank() && claimsLockedGreen -> {
                    penalty += 48
                    items.add(
                        CheckItem(
                            "Boot Prop Consistency",
                            CheckStatus.ERROR,
                            "Spoofed",
                            "Custom ROM props ($romProps, builder $bUser@$bHost) contradict locked/green boot props."
                        )
                    )
                }
                romProps.isNotBlank() -> {
                    penalty += 30
                    items.add(
                        CheckItem(
                            "Boot Prop Consistency",
                            CheckStatus.WARN,
                            "Custom ROM",
                            "Detected non-stock ROM props: $romProps (builder $bUser@$bHost)."
                        )
                    )
                }
                else -> {
                    items.add(
                        CheckItem(
                            "Boot Prop Consistency",
                            CheckStatus.OK,
                            "Consistent",
                            "No ro.boot.* or custom ROM property contradictions found."
                        )
                    )
                }
            }
        }

        // 6. Framework / LSPosed / Vector / JingMatrix / LSPlant Check
        val xposedClasses = listOf(
            "de.robv.android.xposed.XposedBridge",
            "de.robv.android.xposed.XposedHelpers",
            "org.lsposed.lspd.core.Main",
            "org.matrix.vector.core.Main",
            "io.github.jingmatrix.vector.VectorBridge",
            "io.github.libxposed.api.XposedInterface"
        )
        val foundClasses = xposedClasses.filter { cls ->
            runCatching { Class.forName(cls, false, Phase2Checker::class.java.classLoader); true }.getOrDefault(false)
        }
        val stackHits = runCatching {
            Throwable().stackTrace.mapNotNull { it.className }
                .filter { c ->
                    val l = c.lowercase()
                    l.contains("xposed") || l.contains("lsposed") || l.contains("edxp") ||
                        l.contains("zygisk") || l.contains("rezygisk") || l.contains("brezygisk") ||
                        l.contains("frida") || l.contains("lsplant") || l.contains("jingmatrix") ||
                        l.contains("vectorbridge")
                }.distinct()
        }.getOrDefault(emptyList())

        if (foundClasses.isNotEmpty() || stackHits.isNotEmpty()) {
            penalty += 48
            items.add(
                CheckItem(
                    "Framework & Vector Check",
                    CheckStatus.ERROR,
                    "Hook Found",
                    "Detected classes/frames: ${(foundClasses + stackHits).joinToString(", ")}."
                )
            )
        } else {
            items.add(
                CheckItem(
                    "Framework & Vector Check",
                    CheckStatus.OK,
                    "Intact",
                    "No Xposed, LSPosed, Vector, LSPlant, or Zygisk frames in classloader or stack trace."
                )
            )
        }

        val score = (100 - penalty).coerceIn(5, 99)
        val clean = score >= 85 && items.none {
            it.status == CheckStatus.ERROR || (it.status == CheckStatus.WARN && it.title.startsWith("Kernel"))
        }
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
