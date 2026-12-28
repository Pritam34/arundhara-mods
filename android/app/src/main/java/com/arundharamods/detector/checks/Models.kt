package com.arundharamods.detector.checks

enum class CheckStatus { OK, WARN, ERROR, INFO }

enum class PhaseState { IDLE, SCANNING, DONE }

enum class DesignStyle(val label: String, val desc: String) {
    CALM("Calm", "Minimal flat hairlines, matte neutral surfaces, and one restrained accent."),
    HYPEROS("Soft Glass", "iOS-style Liquid Glass: frosted translucent cards, specular rims, ambient color refraction and soft depth."),
    MATERIAL("Material You", "Uses Android 12+ wallpaper colors automatically — or tap a preset swatch to override.")
}

enum class ScanLoadingStyle(val label: String, val desc: String) {
    HEXDUMP("Hex Inspector", "Streaming hex + ASCII memory dump with active stage highlighted, live telemetry and ✓ ● ○ stage marks.")
}

enum class PalettePreset(
    val displayName: String,
    val c1: Long,
    val c2: Long,
    val deep: Long,
    val wine: Long,
    val plate: Long,
    val dot: Long,
    val darkBg: Long,
    val lightBg: Long
) {
    ROSE("Rose Pink (Default)", 0xFFE05A84, 0xFFEA7B9E, 0xFFB83E66, 0xFF3A1E29, 0xFF171115, 0xFFF2E6EA, 0xFF110D10, 0xFFFBF5F7),
    SLATE("Slate", 0xFF5A8DEE, 0xFF7FA6F2, 0xFF3A67C2, 0xFF1F2A3A, 0xFF12161C, 0xFFE5EAF0, 0xFF0C0F14, 0xFFF4F6F9),
    SAGE("Sage", 0xFF3FA382, 0xFF63BA9C, 0xFF2B7A60, 0xFF1C2D27, 0xFF101614, 0xFFE3EEEA, 0xFF0B100E, 0xFFF2F6F4),
    MONO("Monochrome", 0xFFB8C1CC, 0xFFD6DCE4, 0xFF6F7A87, 0xFF242930, 0xFF111316, 0xFFE8ECEF, 0xFF0B0C0E, 0xFFF5F6F7)
}

enum class BearMood { IDLE, SCAN, OK, WARN, ERR }

data class CheckItem(
    val title: String,
    val status: CheckStatus,
    val value: String,
    val detail: String
)

data class DeepScanProgress(
    val fraction: Float = 0f,
    val stageIndex: Int = 0, // 0..5 -> PKGS, UIDS, PROPS, SMAPS, SYSCALL, TEE
    val stageLabel: String = "",
    val detail: String = ""
)

data class PhaseResult(
    val score: Int,
    val clean: Boolean,
    val items: List<CheckItem>
) {
    val mood: BearMood
        get() = when {
            score >= 85 && clean -> BearMood.OK
            score >= 55 -> BearMood.WARN
            else -> BearMood.ERR
        }
}
