package com.arundharamods.detector.checks

object NativeBridge {
    val isLoaded: Boolean = try {
        System.loadLibrary("arundhara_native")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }

    external fun probeDirectSyscalls(): String
    external fun scanMaps(): String
    external fun scanMounts(): String
    external fun probeKernelAndProps(): String
    external fun probeRuntimeIntegrity(): String
    external fun probeFullSystemProps(): String
    external fun probeDeepRuntimeAndLibs(): String

    fun parseKv(raw: String): Map<String, String> =
        raw.lineSequence()
            .mapNotNull { line ->
                val idx = line.indexOf('=')
                if (idx <= 0) null else line.substring(0, idx).trim() to line.substring(idx + 1).trim()
            }
            .toMap()

    fun parseSemicolonKv(raw: String): Map<String, String> =
        raw.split(';')
            .mapNotNull { part ->
                val idx = part.indexOf('=')
                if (idx <= 0) null else part.substring(0, idx).trim() to part.substring(idx + 1).trim()
            }
            .toMap()
}
