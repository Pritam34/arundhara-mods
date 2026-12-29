package com.arundharamods.detector.checks

import android.content.Context
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class LogSummary(
    val id: Int,
    val timestampLocal: String,
    val phaseTriggered: Int,
    val overallScore: Int,
    val overallClean: Boolean,
    val phasesCount: Int
)

/**
 * Rolling FIFO diagnostic log store (strictly capped at MAX_LOGS = 4).
 * When entry #31 is recorded, entry #1 is deleted automatically so local storage stays bounded.
 * Supports plain-text export (SAF / Share Sheet) and optional HTTPS server POST relay.
 * Never embeds any GitHub write token inside the public APK.
 */
object LogStore {
    const val MAX_LOGS = 4
    private const val FILE_NAME = "diagnostic_logs_fifo.json"
    private const val PREFS_NAME = "arundhara_prefs"
    private const val KEY_SEQ = "log_seq_counter"
    private const val KEY_PRUNED = "log_pruned_counter"

    private val lock = Any()

    private fun storeFile(context: Context): File = File(context.filesDir, FILE_NAME)

    private fun utcIso(now: Date): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(now)

    private fun localStamp(now: Date): String =
        SimpleDateFormat("dd MMM HH:mm:ss", Locale.US).format(now)

    private fun readArrayLocked(context: Context): JSONArray {
        val f = storeFile(context)
        if (!f.exists()) return JSONArray()
        return runCatching { JSONArray(f.readText()) }.getOrElse { JSONArray() }
    }

    private fun writeArrayLocked(context: Context, arr: JSONArray) {
        val f = storeFile(context)
        val tmp = File(context.filesDir, "$FILE_NAME.tmp")
        tmp.writeText(arr.toString())
        if (!tmp.renameTo(f)) {
            f.writeText(arr.toString())
            tmp.delete()
        }
    }

    fun count(context: Context): Int = synchronized(lock) {
        readArrayLocked(context).length()
    }

    fun prunedCount(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getInt(KEY_PRUNED, 0)

    fun listSummaries(context: Context): List<LogSummary> = synchronized(lock) {
        val arr = readArrayLocked(context)
        val out = ArrayList<LogSummary>(arr.length())
        for (i in arr.length() - 1 downTo 0) {
            val o = arr.optJSONObject(i) ?: continue
            out += LogSummary(
                id = o.optInt("id", i + 1),
                timestampLocal = o.optString("timestampLocal", o.optString("timestampIso")),
                phaseTriggered = o.optInt("phaseTriggered", 1),
                overallScore = o.optInt("overallScore", 0),
                overallClean = o.optBoolean("overallClean", false),
                phasesCount = o.optJSONArray("phases")?.length() ?: 0
            )
        }
        out
    }

    fun recordScan(
        context: Context,
        phaseTriggered: Int,
        allResults: Map<Int, PhaseResult>
    ): Int = synchronized(lock) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val nextId = prefs.getInt(KEY_SEQ, 0) + 1
        var pruned = prefs.getInt(KEY_PRUNED, 0)

        val now = Date()
        val ordered = allResults.entries.sortedBy { it.key }
        val overallScore = if (ordered.isNotEmpty()) ordered.minOf { it.value.score } else 0
        val overallClean = ordered.isNotEmpty() && ordered.all { it.value.clean }

        val deviceObj = JSONObject().apply {
            put("brand", Build.BRAND.orEmpty())
            put("manufacturer", Build.MANUFACTURER.orEmpty())
            put("model", Build.MODEL.orEmpty())
            put("codename", Build.DEVICE.orEmpty())
            put("hardware", Build.HARDWARE.orEmpty())
            put("socLabel", Phase3Attestation.detectedSocLabel())
            put("isMediaTek", Phase3Attestation.isMediaTekDevice())
            put("androidRelease", Build.VERSION.RELEASE.orEmpty())
            put("sdkInt", Build.VERSION.SDK_INT)
            put("securityPatch", Build.VERSION.SECURITY_PATCH.orEmpty())
            put("fingerprint", Build.FINGERPRINT.orEmpty())
            put("nativeLoaded", NativeBridge.isLoaded)
        }

        val phasesArr = JSONArray()
        for ((p, res) in ordered) {
            val itemsArr = JSONArray()
            for (item in res.items) {
                itemsArr.put(
                    JSONObject().apply {
                        put("title", item.title)
                        put("status", item.status.name)
                        put("value", item.value)
                        put("detail", item.detail)
                    }
                )
            }
            phasesArr.put(
                JSONObject().apply {
                    put("phase", p)
                    put("score", res.score)
                    put("clean", res.clean)
                    put("items", itemsArr)
                }
            )
        }

        val entry = JSONObject().apply {
            put("id", nextId)
            put("timestampIso", utcIso(now))
            put("timestampLocal", localStamp(now))
            put("appVersion", UpdateChecker.currentVersion(context))
            put("phaseTriggered", phaseTriggered)
            put("overallScore", overallScore)
            put("overallClean", overallClean)
            put("device", deviceObj)
            put("phases", phasesArr)
        }

        val arr = readArrayLocked(context)
        arr.put(entry)
        // Strict FIFO retention: entry #31 automatically drops oldest (#1)
        while (arr.length() > MAX_LOGS) {
            arr.remove(0)
            pruned++
        }
        writeArrayLocked(context, arr)
        prefs.edit().putInt(KEY_SEQ, nextId).putInt(KEY_PRUNED, pruned).apply()
        arr.length()
    }

    fun clear(context: Context) = synchronized(lock) {
        runCatching { storeFile(context).delete() }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_PRUNED, 0)
            .apply()
    }

    fun suggestedFileName(): String {
        val code = Build.DEVICE.orEmpty().lowercase().replace(Regex("[^a-z0-9_-]"), "").ifBlank { "device" }
        val day = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
        return "arundhara-logs-$code-$day.txt"
    }

    fun exportAllText(context: Context): String = synchronized(lock) {
        val arr = readArrayLocked(context)
        val sb = StringBuilder()
        sb.appendLine("==============================================")
        sb.appendLine("  ARUNDHARA MODS — DIAGNOSTIC LOG BUNDLE")
        sb.appendLine("  App Version : v${UpdateChecker.currentVersion(context)}")
        sb.appendLine("  Contact     : Telegram @arundhara (https://t.me/arundhara)")
        sb.appendLine("  Device      : ${Build.BRAND} ${Build.MODEL} (${Build.DEVICE})")
        sb.appendLine("  Android     : ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · Patch ${Build.VERSION.SECURITY_PATCH}")
        sb.appendLine("  SoC / HW    : ${Phase3Attestation.detectedSocLabel()} / ${Build.HARDWARE} · MTK=${Phase3Attestation.isMediaTekDevice()}")
        sb.appendLine("  Retention   : ${arr.length()} / $MAX_LOGS active logs (FIFO — #${MAX_LOGS + 1} auto-deletes #1)")
        sb.appendLine("  Pruned      : ${prunedCount(context)} older entr${if (prunedCount(context) == 1) "y" else "ies"} evicted")
        sb.appendLine("  Exported    : ${utcIso(Date())}")
        sb.appendLine("==============================================")

        if (arr.length() == 0) {
            sb.appendLine()
            sb.appendLine("(No active scan logs saved yet. Run Phase 1, 2, or 3 to record logs.)")
            return sb.toString()
        }

        for (i in arr.length() - 1 downTo 0) {
            val o = arr.optJSONObject(i) ?: continue
            sb.appendLine()
            val verdict = if (o.optBoolean("overallClean")) "CLEAN" else "FLAGGED"
            sb.appendLine("--- LOG #${o.optInt("id")} | ${o.optString("timestampIso")} | Trigger: P${o.optInt("phaseTriggered")} | Overall: ${o.optInt("overallScore")}/100 ($verdict) ---")
            val dev = o.optJSONObject("device")
            if (dev != null) {
                sb.appendLine("Device: ${dev.optString("brand")} ${dev.optString("model")} (${dev.optString("codename")}) · SoC: ${dev.optString("socLabel")} · Native: ${dev.optBoolean("nativeLoaded")}")
            }
            val phases = o.optJSONArray("phases") ?: continue
            for (pIdx in 0 until phases.length()) {
                val p = phases.optJSONObject(pIdx) ?: continue
                sb.appendLine("  [Phase ${p.optInt("phase")}] ${p.optInt("score")}/100 · ${if (p.optBoolean("clean")) "CLEAN" else "FLAGGED"}")
                val items = p.optJSONArray("items") ?: continue
                for (j in 0 until items.length()) {
                    val it = items.optJSONObject(j) ?: continue
                    sb.appendLine("    - [${it.optString("status")}] ${it.optString("title")}: ${it.optString("value")}")
                    val detail = it.optString("detail")
                    if (detail.isNotBlank()) {
                        sb.appendLine("      $detail")
                    }
                }
            }
        }
        sb.toString()
    }

    fun latestPayloadJson(context: Context): String? = synchronized(lock) {
        val arr = readArrayLocked(context)
        if (arr.length() == 0) return null
        val latest = arr.optJSONObject(arr.length() - 1) ?: return null
        JSONObject().apply {
            put("schema", "arundhara.diagnostic.v1")
            put("maxLogs", MAX_LOGS)
            put("activeCount", arr.length())
            put("log", latest)
        }.toString()
    }

    fun uploadLatestToServer(context: Context, serverUrlRaw: String): Result<String> {
        val url = serverUrlRaw.trim()
        if (url.isBlank()) return Result.failure(IllegalArgumentException("Enter an HTTPS log server URL first."))
        if (!url.startsWith("https://", ignoreCase = true)) {
            return Result.failure(IllegalArgumentException("Only HTTPS URLs are allowed."))
        }
        val payload = latestPayloadJson(context)
            ?: return Result.failure(IllegalStateException("Run at least one scan phase before uploading."))

        return runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 5000
                readTimeout = 7000
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("User-Agent", "ArundharaMods/${UpdateChecker.currentVersion(context)}")
            }
            conn.outputStream.use { os -> os.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            conn.disconnect()
            if (code in 200..299) {
                "Uploaded latest log (HTTP $code · server maxLogs=$MAX_LOGS)."
            } else {
                throw IllegalStateException("Server returned HTTP $code")
            }
        }
    }
}
