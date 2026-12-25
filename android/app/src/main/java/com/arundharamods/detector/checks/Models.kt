package com.arundharamods.detector.checks

enum class CheckStatus { OK, WARN, ERROR, INFO }

enum class PhaseState { IDLE, SCANNING, DONE }

enum class DesignStyle(val label: String, val desc: String) {
    HYPEROS("HyperOS", "Your extracted #FF2E79 / #FF5734 raised-edge default palette with espresso depth."),
    HYBRID("Hybrid", "HyperOS rose structure blended with Material You softer tonal surfaces."),
    MATERIAL("Material You", "Android 12+ wallpaper colors or pick any dynamic seed below.")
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
    ROSE("BGMI Rose (Default)", 0xFFFF2E79, 0xFFFF5734, 0xFFC41153, 0xFF5A1822, 0xFF18060C, 0xFFFFEAF0, 0xFF17060B, 0xFFFFF0F4),
    INDIGO("Electric Indigo", 0xFF4F46E5, 0xFF06B6D4, 0xFF3730A3, 0xFF1E1B4B, 0xFF0C1018, 0xFFF3F5F4, 0xFF070B18, 0xFFEEF2FF),
    EMERALD("Cyber Emerald", 0xFF059669, 0xFF14B8A6, 0xFF047857, 0xFF064E3B, 0xFF071411, 0xFFECFDF5, 0xFF05120E, 0xFFECFDF5),
    VIOLET("Royal Violet", 0xFF7C3AED, 0xFFEC4899, 0xFF6D28D9, 0xFF3B0764, 0xFF12081C, 0xFFFAF5FF, 0xFF0D0618, 0xFFF5F3FF)
}

enum class BearMood { IDLE, SCAN, OK, WARN, ERR }

data class CheckItem(
    val title: String,
    val status: CheckStatus,
    val value: String,
    val detail: String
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
