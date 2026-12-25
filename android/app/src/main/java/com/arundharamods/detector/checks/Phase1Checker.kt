package com.arundharamods.detector.checks

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import java.io.File

object Phase1Checker {
    private val KNOWN_ROOT_AND_HIDER_PKGS = listOf(
        "com.topjohnwu.magisk" to "Magisk",
        "io.github.vvb2060.magisk" to "Magisk Alpha",
        "io.github.huskydg.magisk" to "Magisk Delta/Kitsune",
        "me.weishu.kernelsu" to "KernelSU",
        "com.rifsxd.ksunext" to "KernelSU Next",
        "com.sukisu.ultra" to "SukiSU Ultra",
        "me.bmax.apatch" to "APatch",
        "com.tsng.hidemyapplist" to "Hide My Applist",
        "org.frknkrc44.hma_oss" to "HMA-OSS",
        "org.lsposed.manager" to "LSPosed Manager",
        "io.github.lsposed.manager" to "LSPosed Manager",
        "de.robv.android.xposed.installer" to "Xposed Installer",
        "eu.chainfire.supersu" to "SuperSU"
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
    fun run(context: Context): PhaseResult {
        val pm = context.packageManager
        val items = mutableListOf<CheckItem>()
        var penalty = 0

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
                    "No known Magisk, KernelSU, APatch, LSPosed, or HMA manager packages visible."
                )
            )
        } else {
            penalty += 55
            items.add(
                CheckItem(
                    "Root & Hider Managers",
                    CheckStatus.ERROR,
                    "${foundPkgs.size} Found",
                    "Visible packages: ${foundPkgs.joinToString(", ")}."
                )
            )
        }

        // 2. HMA / HMA-OSS Cross-API Consistency + IPC latency check
        val t0 = SystemClock.elapsedRealtimeNanos()
        val pkgs = runCatching { pm.getInstalledPackages(0).map { it.packageName }.toSet() }.getOrDefault(emptySet())
        val t1 = SystemClock.elapsedRealtimeNanos()
        val apps = runCatching { pm.getInstalledApplications(0).map { it.packageName }.toSet() }.getOrDefault(emptySet())
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val launchers = runCatching {
            pm.queryIntentActivities(launcherIntent, 0).map { it.activityInfo.packageName }.toSet()
        }.getOrDefault(emptySet())

        val missingInPkgs = (apps - pkgs).size
        val missingInApps = (launchers - apps).size
        val listLatencyMs = (t1 - t0) / 1_000_000.0
        when {
            missingInPkgs > 2 || missingInApps > 2 -> {
                penalty += 35
                items.add(
                    CheckItem(
                        "HMA Cross-API Consistency",
                        CheckStatus.ERROR,
                        "Mismatch",
                        "PackageManager lists diverge (apps-pkgs=$missingInPkgs, launch-apps=$missingInApps). Possible app-list filtering."
                    )
                )
            }
            listLatencyMs > 180.0 -> {
                penalty += 15
                items.add(
                    CheckItem(
                        "HMA Cross-API Consistency",
                        CheckStatus.WARN,
                        "Slow IPC",
                        "Package query took ${"%.1f".format(listLatencyMs)} ms; APIs matched, but elevated IPC latency can accompany hooking."
                    )
                )
            }
            else -> {
                items.add(
                    CheckItem(
                        "HMA Cross-API Consistency",
                        CheckStatus.OK,
                        "Consistent",
                        "getInstalledPackages (${pkgs.size}), Applications (${apps.size}), and Launcher (${launchers.size}) agree."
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

        // 5. Custom ROM / System Overlay Packages (real-world non-stock OS detection)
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
                    "Custom ROM / OS Packages",
                    CheckStatus.WARN,
                    "${romMatches.size} Found",
                    "Detected non-stock OS packages/overlays: $preview."
                )
            )
        } else {
            items.add(
                CheckItem(
                    "Custom ROM / OS Packages",
                    CheckStatus.OK,
                    "Stock OS",
                    "No LineageOS, ZeroOne, crDroid, Evolution, or other custom ROM package traces found."
                )
            )
        }

        // 6. Developer Options (Benign / INFO only — low false-positive policy)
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
                    true -> if (adbOn == true) "On + ADB" else "On (Benign)"
                    false -> "Off"
                },
                "Informational only — hidden/blocked on some Android betas, and never flagged as root alone."
            )
        )

        val powerTools = listOf(
            "bin.mt.plus" to "MT Manager",
            "bin.mt.plus.canary" to "MT Manager Canary",
            "com.termux" to "Termux",
            "ru.sxbu.luckypatcher" to "Lucky Patcher",
            "com.chelpus.lackypatch" to "Lucky Patcher"
        ).filter { (pkg, _) -> pkgs.contains(pkg) }.map { it.second }
        if (powerTools.isNotEmpty()) {
            items.add(
                CheckItem(
                    "Power-User Tools",
                    CheckStatus.INFO,
                    "${powerTools.size} Installed",
                    "Detected ${powerTools.joinToString(", ")} — logged as info only (not root by itself)."
                )
            )
        }

        val score = (100 - penalty).coerceIn(5, 99)
        val clean = penalty < 25 && items.none { it.status == CheckStatus.ERROR }
        return PhaseResult(score = score, clean = clean, items = items)
    }
}
