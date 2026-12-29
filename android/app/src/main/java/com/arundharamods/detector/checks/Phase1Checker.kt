package com.arundharamods.detector.checks

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.InputMethodManager
import java.io.File

object Phase1Checker {
    private val KNOWN_ROOT_AND_HIDER_PKGS = listOf(
        // Magisk & forks
        "com.topjohnwu.magisk" to "Magisk",
        "io.github.vvb2060.magisk" to "Magisk Alpha",
        "io.github.huskydg.magisk" to "Magisk Delta/Kitsune",
        "io.github.huskydg.magisk.canary" to "Kitsune Canary",
        "eu.chainfire.supersu" to "SuperSU",
        // KernelSU & all verified community forks
        "me.weishu.kernelsu" to "KernelSU",
        "com.rifsxd.ksunext" to "KernelSU Next",
        "com.sukisu.ultra" to "SukiSU Ultra",
        "com.sukisu.nova" to "SukiSU Nova",
        "io.github.shirkneko.sukisu" to "SukiSU",
        "com.resukisu.resukisu" to "ReSukiSU",
        "com.resukisu.manager" to "ReSukiSU",
        "org.bakasu.bakasu" to "BakaSU",
        "me.yuki.fina" to "FinaSU",
        "com.finasu.manager" to "FinaSU",
        "org.finasu.manager" to "FinaSU",
        "org.rouyashiki.yukisu" to "YukiSU",
        "com.anatdx.yukisu" to "YukiSU",
        "com.kazesu.manager" to "KazeSU",
        "com.kazesu.manager.pr" to "KazeSU PR",
        "com.twj.wksu" to "Wild KSU",
        "com.wildksu.manager" to "Wild KSU",
        "com.kowx712.supermanager" to "KowSU / SuperManager",
        "com.uksu.manager" to "UKSU",
        // APatch / KernelPatch forks
        "me.bmax.apatch" to "APatch",
        "me.garfieldhan.apatch.next" to "APatch Next",
        "me.yuki.folk" to "FolkPatch",
        "com.folkpatch.manager" to "FolkPatch",
        "me.yuki.aster" to "Aster",
        // Xposed / LSPosed / Vector / TaiChi / App Hiders / Stealth Companions
        "com.tsng.hidemyapplist" to "Hide My Applist",
        "org.frknkrc44.hma_oss" to "HMA-OSS",
        "org.lsposed.manager" to "LSPosed Manager",
        "io.github.lsposed.manager" to "LSPosed Manager",
        "io.github.jingmatrix.lsposed" to "JingMatrix LSPosed",
        "org.matrix.vector.manager" to "Vector Manager",
        "io.github.jingmatrix.vector" to "Vector Manager",
        "de.robv.android.xposed.installer" to "Xposed Installer",
        "me.weishu.exp" to "TaiChi / VirtualXposed",
        "com.nix24.susdock" to "SusDock",
        "io.github.jamesclef.omk" to "Oh My Keymint"
    )

    private val SU_PATHS = listOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/system/sbin/su",
        "/debug_ramdisk/su",
        "/system/bin/failsafe/su",
        "/su/bin/su"
    )

    @Suppress("DEPRECATION")
    fun run(
        context: Context,
        deep: Boolean = false,
        onProgress: ((DeepScanProgress) -> Unit)? = null
    ): PhaseResult {
        val tStartMs = SystemClock.elapsedRealtime()
        val pm = context.packageManager
        val items = mutableListOf<CheckItem>()
        var penalty = 0
        if (deep) {
            onProgress?.invoke(DeepScanProgress(0.03f, 0, "Stage 1/6 · Full Package Audit", "Enumerating managers, metadata & native libs…"))
        }

        // 1. Known Root / Hider Manager Packages
        val foundPkgs = mutableListOf<String>()
        for ((pkg, label) in KNOWN_ROOT_AND_HIDER_PKGS) {
            val present = runCatching {
                if (Build.VERSION.SDK_INT >= 33) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                } else {
                    pm.getPackageInfo(pkg, 0)
                }
                true
            }.getOrDefault(false)
            if (present) foundPkgs.add(label)
        }
        if (foundPkgs.isEmpty()) {
            items.add(
                CheckItem(
                    "Root & Hider Managers",
                    CheckStatus.OK,
                    "None",
                    "No known Magisk, KernelSU, FinaSU, SukiSU, APatch, Vector, LSPosed, or HMA manager packages visible."
                )
            )
        } else {
            penalty += 55
            items.add(
                CheckItem(
                    "Root & Hider Managers",
                    CheckStatus.ERROR,
                    "${foundPkgs.size} Found",
                    "Visible packages: ${foundPkgs.distinct().joinToString(", ")}."
                )
            )
        }

        // 2. HMA / HMA-OSS Cross-API Consistency + getPackagesForUid sweep + IPC latency diff
        val t0 = SystemClock.elapsedRealtimeNanos()
        val pkgs = runCatching { pm.getInstalledPackages(0).map { it.packageName }.toSet() }.getOrDefault(emptySet())
        val t1 = SystemClock.elapsedRealtimeNanos()
        val pkgsUninst = runCatching {
            pm.getInstalledPackages(PackageManager.MATCH_UNINSTALLED_PACKAGES).map { it.packageName }.toSet()
        }.getOrDefault(pkgs)
        val apps = runCatching { pm.getInstalledApplications(0).map { it.packageName }.toSet() }.getOrDefault(emptySet())
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val launchers = runCatching {
            pm.queryIntentActivities(launcherIntent, 0).map { it.activityInfo.packageName }.toSet()
        }.getOrDefault(emptySet())
        val svcIntent = Intent(Intent.ACTION_MAIN)
        val services = runCatching {
            pm.queryIntentServices(svcIntent, 0).map { it.serviceInfo.packageName }.toSet()
        }.getOrDefault(emptySet())

        // Include declared static/shared libraries (e.g. trichromelibrary_*) so they don't trigger false UID leaks
        val staticLibs: Set<String> = if (Build.VERSION.SDK_INT >= 26) {
            runCatching {
                pm.getSharedLibraries(0).mapNotNull { it.declaringPackage?.packageName }.toSet()
            }.getOrDefault(emptySet())
        } else emptySet()
        val knownVisiblePkgs = pkgs + pkgsUninst + staticLibs

        // Cross-check LauncherApps, AppWidgetManager, permissions, providers, receivers & https VIEW (catches HMA-OSS!)
        val launcherAppsPkgs: Set<String> = runCatching {
            val la = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
            la?.getActivityList(null, Process.myUserHandle())?.map { it.componentName.packageName }?.toSet().orEmpty()
        }.getOrDefault(emptySet())
        val widgetPkgs: Set<String> = runCatching {
            AppWidgetManager.getInstance(context).installedProviders?.map { it.provider.packageName }?.toSet().orEmpty()
        }.getOrDefault(emptySet())
        val internetPermPkgs: Set<String> = runCatching {
            pm.getPackagesHoldingPermissions(arrayOf(Manifest.permission.INTERNET), 0).map { it.packageName }.toSet()
        }.getOrDefault(emptySet())
        val bootReceiverPkgs: Set<String> = runCatching {
            pm.queryBroadcastReceivers(Intent(Intent.ACTION_BOOT_COMPLETED), 0).mapNotNull { it.activityInfo?.packageName }.toSet()
        }.getOrDefault(emptySet())
        val webViewPkgs: Set<String> = runCatching {
            pm.queryIntentActivities(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")), 0).mapNotNull { it.activityInfo?.packageName }.toSet()
        }.getOrDefault(emptySet())
        val providerPkgs: Set<String> = runCatching {
            pm.queryContentProviders(null, Process.myUid(), 0).mapNotNull { it.packageName }.toSet()
        }.getOrDefault(emptySet())

        // Some OEM ROMs (e.g. ColorOS/realme UI 11) hide a handful of preinstalled
        // system apps from PackageManager list APIs while LauncherApps / providers /
        // permissions still expose them. Only treat a hidden package as an OEM
        // visibility quirk when it is confirmed to be a stock system app and is not
        // a known root/hider manager; hidden user apps still count as an HMA leak.
        val knownHiderNames = KNOWN_ROOT_AND_HIDER_PKGS.map { it.first }.toSet()
        val knownOemHiddenStockPkgs = setOf(
            "com.coloros.phonemanager",
            "com.coloros.safecenter",
            "com.redteamobile.roaming"
        )
        val oemIdentity = "${Build.MANUFACTURER} ${Build.BRAND} ${Build.DISPLAY}".lowercase()
        val isColorOsFamily = listOf("oppo", "realme", "oneplus").any { tok ->
            Regex("(^|[^a-z0-9])${Regex.escape(tok)}([^a-z0-9]|$)").containsMatchIn(oemIdentity)
        }
        val trustedSystemPrefixes = listOf("/system/", "/system_ext/", "/product/", "/vendor/", "/apex/")
        val hiddenSystemCache = mutableMapOf<String, Boolean>()
        val oemHiddenSystemPkgs = mutableSetOf<String>()
        fun isBenignHiddenSystemPkg(pkg: String): Boolean {
            if (pkg.isBlank() || pkg in knownHiderNames) return false
            return hiddenSystemCache.getOrPut(pkg) {
                val la = runCatching {
                    context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
                }.getOrNull()
                val ai = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
                    ?: runCatching { la?.getApplicationInfo(pkg, 0, Process.myUserHandle()) }.getOrNull()
                if (ai != null) {
                    val flags = ai.flags
                    val hasSystemFlag = (flags and (
                        ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
                    )) != 0
                    val isUpdatedSystem = (flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                    val src = (ai.sourceDir ?: "").substringBefore('!')
                    val pub = (ai.publicSourceDir ?: "").substringBefore('!')
                    val pathTrusted = trustedSystemPrefixes.any { src.startsWith(it) || pub.startsWith(it) }
                    // A user-installed app cannot become FLAG_SYSTEM without root; reject
                    // renamed/user-installed masquerades that live under /data/app.
                    val isSystem = hasSystemFlag && (pathTrusted || isUpdatedSystem)
                    if (isSystem) oemHiddenSystemPkgs.add(pkg)
                    isSystem
                } else {
                    // Completely hidden from PMS (the original ColorOS quirk): only fall
                    // back to the hardcoded names on ColorOS-family firmware.
                    val knownColorOemHidden = isColorOsFamily && pkg in knownOemHiddenStockPkgs
                    if (knownColorOemHidden) oemHiddenSystemPkgs.add(pkg)
                    knownColorOemHidden
                }
            }
        }

        val sideChannelLeaks = ((launcherAppsPkgs + widgetPkgs + internetPermPkgs + bootReceiverPkgs + webViewPkgs + providerPkgs) - knownVisiblePkgs)
            .filterNot { it.startsWith("com.google.android.trichromelibrary") }
            .filterNot { isBenignHiddenSystemPkg(it) }
            .toSet()

        // UID sweep: catches filters that strip getInstalledPackages/Apps but miss getPackagesForUid
        val maxUid = if (deep) 19999 else 11500
        val uidLeaks = mutableSetOf<String>()
        val shellUidPkgs = runCatching { pm.getPackagesForUid(2000)?.toList().orEmpty() }.getOrDefault(emptyList())
        for (p in shellUidPkgs) {
            if (p.isNotBlank() && pkgs.size > 40 && !knownVisiblePkgs.contains(p) && !isBenignHiddenSystemPkg(p)) uidLeaks.add(p)
        }
        var uidsChecked = 1
        for (uid in 10000..maxUid) {
            uidsChecked++
            if (deep && uid % 500 == 0) {
                val frac = 0.22f + 0.14f * ((uid - 10000).toFloat() / (maxUid - 10000).toFloat())
                onProgress?.invoke(
                    DeepScanProgress(
                        fraction = frac,
                        stageIndex = 1,
                        stageLabel = "Stage 2/6 · Full UID Sweep",
                        detail = "Swept $uidsChecked / ${maxUid - 10000 + 2} UIDs (${uidLeaks.size} leaks)"
                    )
                )
            }
            val arr = runCatching { pm.getPackagesForUid(uid) }.getOrNull() ?: continue
            for (p in arr) {
                if (p.isBlank() || knownVisiblePkgs.contains(p)) continue
                // Skip versioned static shared libs like com.google.android.trichromelibrary_661312733
                if (p.startsWith("com.google.android.trichromelibrary")) continue
                if (isBenignHiddenSystemPkg(p)) continue
                uidLeaks.add(p)
            }
        }

        // Core system package check: com.android.shell (UID 2000) is always visible on stock Android
        val shellByInfo = runCatching { pm.getPackageInfo("com.android.shell", 0); true }.getOrDefault(false)
        val shellHidden = pkgs.size > 40 && (!pkgs.contains("com.android.shell") || !shellByInfo)

        // Differential latency: baseline nonexistent package vs target root/hider package queries
        val baseNs = medianQueryNs(pm, "com.zzz.arundhara.nonexistent.x91")
        val targetPkgs = listOf(
            "com.topjohnwu.magisk",
            "org.frknkrc44.hma_oss",
            "me.yuki.fina",
            "com.android.shell",
            "bin.mt.plus",
            "com.valhalla.thor",
            "me.weishu.kernelsu"
        )
        val worstTargetNs = targetPkgs.maxOfOrNull { medianQueryNs(pm, it) } ?: 0L
        val latencyRatio = if (baseNs > 0L) worstTargetNs.toDouble() / baseNs.toDouble() else 1.0

        val missingInPkgs = ((apps - pkgs) + (services - pkgsUninst))
            .filterNot { isBenignHiddenSystemPkg(it) }.size
        val missingInApps = (launchers - apps).filterNot { isBenignHiddenSystemPkg(it) }.size
        val listLatencyMs = (t1 - t0) / 1_000_000.0
        when {
            shellHidden -> {
                penalty += 48
                items.add(
                    CheckItem(
                        "App-List & HMA Check",
                        CheckStatus.ERROR,
                        "Shell Hidden",
                        "Core system package com.android.shell (UID 2000) is missing from getInstalledPackages — strong HMA-OSS / app-hider signature."
                    )
                )
            }
            sideChannelLeaks.isNotEmpty() -> {
                penalty += 44
                val preview = sideChannelLeaks.take(4).joinToString(", ")
                items.add(
                    CheckItem(
                        "App-List & HMA Check",
                        CheckStatus.ERROR,
                        "HMA Leak",
                        "Cross-API queries (LauncherApps/Widgets/Permissions/Providers/Receivers) exposed ${sideChannelLeaks.size} package(s) hidden from PackageManager: $preview."
                    )
                )
            }
            uidLeaks.isNotEmpty() -> {
                penalty += 42
                val preview = uidLeaks.take(4).joinToString(", ")
                items.add(
                    CheckItem(
                        "App-List & HMA Check",
                        CheckStatus.ERROR,
                        "UID Leak",
                        "getPackagesForUid revealed ${uidLeaks.size} package(s) hidden from getInstalledPackages: $preview."
                    )
                )
            }
            missingInPkgs > 2 || missingInApps > 2 -> {
                penalty += 35
                items.add(
                    CheckItem(
                        "App-List & HMA Check",
                        CheckStatus.ERROR,
                        "Mismatch",
                        "PackageManager lists diverge (apps/svc-pkgs=$missingInPkgs, launch-apps=$missingInApps). Possible HMA-OSS filtering."
                    )
                )
            }
            listLatencyMs > 220.0 || (latencyRatio > 4.2 && worstTargetNs > 4_500_000L) -> {
                penalty += 18
                items.add(
                    CheckItem(
                        "App-List & HMA Check",
                        CheckStatus.WARN,
                        "Slow IPC",
                        "list=${"%.1f".format(listLatencyMs)}ms, target/base ratio=${"%.1f".format(latencyRatio)}x. Elevated IPC overhead can accompany Zygisk app-list hooks."
                    )
                )
            }
            else -> {
                val oemNote = if (oemHiddenSystemPkgs.isNotEmpty()) {
                    " · ${oemHiddenSystemPkgs.size} OEM-hidden system package(s) ignored (${oemHiddenSystemPkgs.take(3).joinToString(", ")})"
                } else ""
                items.add(
                    CheckItem(
                        "App-List & HMA Check",
                        CheckStatus.OK,
                        "Consistent",
                        "Installed (${pkgs.size}), Applications (${apps.size}), Launcher (${launchers.size}), and UID sweep agree$oemNote."
                    )
                )
            }
        }

        // 3. System Package Sanity (Play Store visibility — de-Googled safe guard)
        val vendingByInfo = runCatching { pm.getPackageInfo("com.android.vending", 0); true }.getOrDefault(false)
        val vendingInList = pkgs.contains("com.android.vending")
        val gmsInInfo = runCatching { pm.getPackageInfo("com.google.android.gms", 0); true }.getOrDefault(false)
        when {
            vendingByInfo != vendingInList -> {
                penalty += 30
                items.add(
                    CheckItem(
                        "System Package Sanity",
                        CheckStatus.ERROR,
                        "Filtered",
                        "com.android.vending disagrees between getPackageInfo ($vendingByInfo) and list query ($vendingInList)."
                    )
                )
            }
            !vendingByInfo && !gmsInInfo -> {
                items.add(
                    CheckItem(
                        "System Package Sanity",
                        CheckStatus.INFO,
                        "De-Googled",
                        "Neither Play Store nor GMS present — treated neutrally to avoid false positives."
                    )
                )
            }
            !vendingByInfo && gmsInInfo -> {
                penalty += 18
                items.add(
                    CheckItem(
                        "System Package Sanity",
                        CheckStatus.WARN,
                        "Store Missing",
                        "GMS is visible but com.android.vending is hidden — check HMA/template rules."
                    )
                )
            }
            else -> {
                items.add(
                    CheckItem(
                        "System Package Sanity",
                        CheckStatus.OK,
                        "Normal",
                        "Play Store and core Google services are consistently visible."
                    )
                )
            }
        }

        // 4. Classic su Binary Probe
        val foundSu = SU_PATHS.filter { runCatching { File(it).exists() }.getOrDefault(false) }
        val pathSu = System.getenv("PATH")?.split(':')
            ?.any { dir -> runCatching { File(dir, "su").exists() }.getOrDefault(false) } == true
        if (foundSu.isNotEmpty() || pathSu) {
            penalty += 50
            items.add(
                CheckItem(
                    "su Binary Check",
                    CheckStatus.ERROR,
                    "Present",
                    "Detected su binary at: ${(foundSu + if (pathSu) listOf("PATH/su") else emptyList()).distinct().joinToString(", ")}."
                )
            )
        } else {
            items.add(
                CheckItem(
                    "su Binary Check",
                    CheckStatus.OK,
                    "Not Found",
                    "No classic su binary exposed on standard paths or PATH."
                )
            )
        }

        // 5. Custom ROM / System Overlay Packages
        val romPrefixes = listOf(
            "org.lineageos.", "lineageos.platform", "org.zeroone.", "zeroone.platform",
            "org.crdroid.", "org.evolution.", "org.pixelos.", "org.derpfest.",
            "org.rising.", "org.aospa.", "com.android.axion.", "org.omnirom.",
            "org.paranoid.", "com.fakhrads.zeroengine"
        )
        val romMatches = pkgs.filter { p -> romPrefixes.any { p.startsWith(it) } }.sorted()
        if (romMatches.isNotEmpty()) {
            penalty += 32
            val preview = romMatches.take(4).joinToString(", ") +
                if (romMatches.size > 4) " (+${romMatches.size - 4} more)" else ""
            items.add(
                CheckItem(
                    "Custom ROM Packages",
                    CheckStatus.WARN,
                    "${romMatches.size} Found",
                    "Detected non-stock OS packages/overlays: $preview."
                )
            )
        } else {
            items.add(
                CheckItem(
                    "Custom ROM Packages",
                    CheckStatus.OK,
                    "Stock OS",
                    "No LineageOS, ZeroOne, crDroid, Evolution, or other custom ROM package traces found."
                )
            )
        }

        // 6. Settings Spoof Cross-Check (catches HMA-OSS applySettingsPresets: accessibility / input_method)
        val a11yLive = runCatching {
            val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)?.size ?: 0
        }.getOrDefault(0)
        val a11ySetting = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        }.getOrDefault("")
        val imeLive = runCatching {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.enabledInputMethodList?.size ?: 0
        }.getOrDefault(0)
        val imeSetting = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_INPUT_METHODS).orEmpty()
        }.getOrDefault("")
        val defaultImeSetting = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty()
        }.getOrDefault("")
        val a11ySpoof = a11yLive > 0 && a11ySetting.isBlank()
        val imeBlank = imeLive > 0 && (imeSetting.isBlank() || defaultImeSetting.isBlank())
        val imeSpoofLegacy = imeBlank && Build.VERSION.SDK_INT <= 34
        when {
            a11ySpoof || imeSpoofLegacy -> {
                penalty += if (a11ySpoof && imeSpoofLegacy) 34 else if (a11ySpoof) 20 else 22
                val reasons = buildList {
                    if (a11ySpoof) add("accessibility live=$a11yLive vs Settings blank")
                    if (imeSpoofLegacy) add("IME live=$imeLive vs Settings blank on API ${Build.VERSION.SDK_INT}")
                }.joinToString("; ")
                items.add(
                    CheckItem(
                        "Settings Integrity",
                        CheckStatus.WARN,
                        if (a11ySpoof && imeSpoofLegacy) "Spoofed" else if (a11ySpoof) "A11y Diff" else "IME Spoof",
                        "Live system services contradict Settings.Secure ($reasons) — possible HMA-OSS settings preset spoofing."
                    )
                )
            }
            imeBlank -> {
                items.add(
                    CheckItem(
                        "Settings Integrity",
                        CheckStatus.INFO,
                        "Restricted",
                        "IME Settings.Secure returned blank while live IME count=$imeLive (restricted on Android 15+ / some OEM ROMs; info only)."
                    )
                )
            }
            else -> {
                items.add(
                    CheckItem(
                        "Settings Integrity",
                        CheckStatus.OK,
                        "Consistent",
                        "Accessibility ($a11yLive) and IME ($imeLive) live lists match Settings.Secure."
                    )
                )
            }
        }

        // 7. Developer Options (Benign / INFO only)
        val devOn = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
        }.getOrNull()
        val adbOn = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
        }.getOrNull()
        items.add(
            CheckItem(
                "Developer Options",
                CheckStatus.INFO,
                when (devOn) {
                    null -> "Unavailable"
                    true -> if (adbOn == true) "On + ADB" else "On"
                    false -> "Off"
                },
                "Informational only — never flagged as root alone, and degrades gracefully if restricted."
            )
        )

        val powerTools = listOf(
            "bin.mt.plus" to "MT Manager",
            "bin.mt.plus.canary" to "MT Manager Canary",
            "com.termux" to "Termux",
            "com.valhalla.thor" to "Thor App Manager",
            "ru.sxbu.luckypatcher" to "Lucky Patcher",
            "com.chelpus.lackypatch" to "Lucky Patcher"
        ).filter { (pkg, _) -> pkgs.contains(pkg) }.map { it.second }
        if (powerTools.isNotEmpty()) {
            items.add(
                CheckItem(
                    "Power-User Tools",
                    CheckStatus.INFO,
                    "${powerTools.size} Installed",
                    "Detected ${powerTools.joinToString(", ")} — logged as info only."
                )
            )
        }

        // 8. Deep Full-Package Audit (full scan: scans metadata, native libs, and repackaged labels)
        if (deep) {
            val allMeta = runCatching {
                pm.getInstalledPackages(PackageManager.GET_META_DATA)
            }.getOrDefault(emptyList())
            val xposedMods = mutableListOf<String>()
            val nativeLibHits = mutableListOf<String>()
            val repackLabels = mutableListOf<String>()
            // Only match actual root-hook framework libraries. Broad prefixes such as
            // "libmagisk" / "libfrida" false-positive on stock banking & finance apps that
            // ship anti-tamper detection SDKs (e.g. Angel One's libmagisk-lib.so and
            // libfrida-detect-lib.so).
            val badNativePrefixes = ROOT_FRAMEWORK_NATIVE_PREFIXES
            val labelTokens = listOf(
                "magisk", "kernelsu", "ksunext", "sukisu", "resukisu", "finasu",
                "yukisu", "kazesu", "originsu", "wildksu", "bakasu", "apatch",
                "folkpatch", "hide my applist", "hma-oss", "lsposed", "tricky store", "shamiko"
            )
            val totalMeta = allMeta.size.coerceAtLeast(1)
            allMeta.forEachIndexed { idx, pi ->
                if (idx % 25 == 0) {
                    val frac = 0.05f + 0.16f * (idx.toFloat() / totalMeta.toFloat())
                    onProgress?.invoke(
                        DeepScanProgress(
                            fraction = frac,
                            stageIndex = 0,
                            stageLabel = "Stage 1/6 · Full Package Audit",
                            detail = "Inspected ${idx + 1} / $totalMeta packages (metadata & .so libs)"
                        )
                    )
                }
                val ai = pi.applicationInfo ?: return@forEachIndexed
                val isSystem = (ai.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
                if (pi.packageName == context.packageName) return@forEachIndexed
                val md = ai.metaData
                if (md != null && (md.containsKey("xposedmodule") || md.containsKey("xposedminversion") || md.containsKey("lspatched"))) {
                    xposedMods.add(pi.packageName)
                }
                if (!isSystem) {
                    val libDir = ai.nativeLibraryDir
                    if (!libDir.isNullOrBlank()) {
                        runCatching {
                            File(libDir).listFiles()?.forEach { f ->
                                val nl = f.name.lowercase()
                                if (badNativePrefixes.any { nl.startsWith(it) }) {
                                    nativeLibHits.add("${pi.packageName}:${f.name}")
                                }
                            }
                        }
                    }
                    val lbl = runCatching { pm.getApplicationLabel(ai).toString().lowercase() }.getOrDefault("")
                    if (lbl.isNotBlank() && labelTokens.any { lbl.contains(it) }) {
                        repackLabels.add("${pi.packageName} ($lbl)")
                    }
                }
            }
            val elapsed = SystemClock.elapsedRealtime() - tStartMs
            when {
                nativeLibHits.isNotEmpty() || repackLabels.isNotEmpty() -> {
                    penalty += 38
                    val parts = buildList {
                        if (nativeLibHits.isNotEmpty()) add("libs=${nativeLibHits.take(4).joinToString(",")}")
                        if (repackLabels.isNotEmpty()) add("repack=${repackLabels.take(4).joinToString(",")}")
                        if (xposedMods.isNotEmpty()) add("xposed=${xposedMods.take(4).joinToString(",")}")
                    }
                    items.add(
                        CheckItem(
                            "Deep Package Audit",
                            CheckStatus.ERROR,
                            "Suspicious",
                            "Scanned ${allMeta.size} pkgs & $uidsChecked UIDs in ${elapsed}ms · ${parts.joinToString(" · ")}."
                        )
                    )
                }
                xposedMods.isNotEmpty() -> {
                    penalty += 22
                    items.add(
                        CheckItem(
                            "Deep Package Audit",
                            CheckStatus.WARN,
                            "${xposedMods.size} Xposed",
                            "Found Xposed/LSPosed module metadata in: ${xposedMods.take(5).joinToString(", ")} (${allMeta.size} pkgs, $uidsChecked UIDs, ${elapsed}ms)."
                        )
                    )
                }
                else -> {
                    items.add(
                        CheckItem(
                            "Deep Package Audit",
                            CheckStatus.OK,
                            "${allMeta.size} Pkgs",
                            "Full metadata, nativeLibraryDir, label & $uidsChecked-UID sweep clean (${elapsed}ms)."
                        )
                    )
                }
            }
        }

        val score = (100 - penalty).coerceIn(5, 99)
        val clean = score >= 85 && items.none { it.status == CheckStatus.ERROR }
        return PhaseResult(score = score, clean = clean, items = items)
    }

    private val ROOT_FRAMEWORK_NATIVE_PREFIXES = listOf(
        // Magisk app native libraries (not "-lib.so" anti-tamper detectors)
        "libmagisk32", "libmagisk64", "libmagiskinit", "libmagiskpolicy", "libmagiskboot", "libmagisk.so",
        "libbusybox", "libksud", "libkernelsu", "libapatch",
        "libzygisk", "liblsplant", "libxposed", "libsusfs", "libtricky",
        // Frida instrumentation gadget/agent (not libfrida-detect-*.so detectors)
        "libfrida-gadget", "libfrida-agent", "libfrida-core"
    )

    private fun medianQueryNs(pm: PackageManager, pkg: String): Long {
        val samples = LongArray(5)
        for (i in samples.indices) {
            val s = SystemClock.elapsedRealtimeNanos()
            runCatching { pm.getPackageInfo(pkg, 0) }
            samples[i] = SystemClock.elapsedRealtimeNanos() - s
        }
        samples.sort()
        return samples[2]
    }
}
