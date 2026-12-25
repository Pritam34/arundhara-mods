package com.arundharamods.detector.checks

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

sealed class UpdateState {
    data object Idle : UpdateState()
    data object Checking : UpdateState()
    data class UpToDate(val current: String) : UpdateState()
    data class Available(
        val tag: String,
        val title: String,
        val notes: String,
        val url: String
    ) : UpdateState()
    data class NotFound(val repo: String) : UpdateState()
    data class Error(val message: String) : UpdateState()
}

object UpdateChecker {
    const val DEFAULT_REPO = "Pritam34/arundhara-mods"

    fun normalizeRepo(input: String): String {
        val raw = input.trim()
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .removePrefix("github.com/")
            .removeSuffix(".git")
            .trim('/')
        return raw.ifBlank { DEFAULT_REPO }
    }

    fun repoWebUrl(input: String): String = "https://github.com/${normalizeRepo(input)}"

    fun currentVersion(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0.0"
    }.getOrDefault("1.0.0")

    fun checkLatest(context: Context, repoInput: String): UpdateState {
        val repo = normalizeRepo(repoInput)
        val current = currentVersion(context)
        return runCatching {
            val conn = (URL("https://api.github.com/repos/$repo/releases/latest").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4500
                readTimeout = 5000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "ArundharaMods/$current")
            }
            val code = conn.responseCode
            when (code) {
                200 -> {
                    val body = conn.inputStream.bufferedReader().readText()
                    val json = JSONObject(body)
                    val tag = json.optString("tag_name").trim()
                    val name = json.optString("name").ifBlank { tag }
                    val notes = json.optString("body").ifBlank { "A new release is available on GitHub." }.take(380)
                    val htmlUrl = json.optString("html_url").ifBlank { "${repoWebUrl(repo)}/releases/latest" }
                    if (isNewerVersion(tag, current)) {
                        UpdateState.Available(tag, name, notes, htmlUrl)
                    } else {
                        UpdateState.UpToDate(current)
                    }
                }
                404 -> UpdateState.NotFound(repo)
                else -> UpdateState.Error("GitHub returned HTTP $code")
            }
        }.getOrElse {
            UpdateState.Error(it.message?.take(60) ?: "Offline")
        }
    }

    private fun isNewerVersion(remoteRaw: String, localRaw: String): Boolean {
        val r = remoteRaw.trim().removePrefix("v").removePrefix("V").split('.', '-', '+').mapNotNull { it.toIntOrNull() }
        val l = localRaw.trim().removePrefix("v").removePrefix("V").split('.', '-', '+').mapNotNull { it.toIntOrNull() }
        val len = maxOf(r.size, l.size)
        for (i in 0 until len) {
            val rv = r.getOrElse(i) { 0 }
            val lv = l.getOrElse(i) { 0 }
            if (rv != lv) return rv > lv
        }
        return false
    }
}
