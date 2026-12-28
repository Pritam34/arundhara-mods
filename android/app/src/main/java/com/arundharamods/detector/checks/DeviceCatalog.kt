package com.arundharamods.detector.checks

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class DeviceCatalogEntry(
    val name: String? = null,
    val brand: String? = null,
    val socName: String? = null,
    val widthMm: Float? = null,
    val heightMm: Float? = null,
    val rearCameras: Int? = null,
    val displaySummary: String? = null,
    val imagePath: String? = null,
    val metadataSource: String = "local"
)

data class RemoteDeviceAsset(
    val entry: DeviceCatalogEntry? = null,
    val bitmap: Bitmap? = null,
    val source: String = "procedural"
)

/**
 * Automatic, zero-key, zero-scraping device metadata & image loader:
 *  1) Checks optional self-hosted GitHub repo (devices.json + device-images/<codename>.png)
 *  2) Automatically queries GetTechAPI/TechAPI (~2 KB per phone, CC-BY-SA 4.0, no key)
 *     for real friendly SoC name, exact height_mm x width_mm ratio, display Hz & rear camera count.
 *  3) Caches everything locally on disk so it works instantly offline after first fetch.
 */
object DeviceCatalog {
    private const val IMAGE_CACHE_MS = 24L * 60L * 60L * 1000L
    private const val TECHAPI_CACHE_MS = 14L * 24L * 60L * 60L * 1000L

    fun load(context: Context, repoInput: String, deviceCode: String = Build.DEVICE.orEmpty()): RemoteDeviceAsset {
        val rawCode = deviceCode.trim()
        val code = rawCode.lowercase()
        if (code.isBlank()) return RemoteDeviceAsset()
        val repo = UpdateChecker.normalizeRepo(repoInput)
        val rawBase = "https://raw.githubusercontent.com/$repo/main"

        val cacheDir = File(context.cacheDir, "device_catalog").apply { mkdirs() }
        val jsonCache = File(cacheDir, "devices.json")
        val imgCache = File(cacheDir, "$code.img")
        val techCache = File(cacheDir, "${code}_techapi.json")

        // 1. Optional self-hosted GitHub devices.json
        val jsonText = fetchTextWithCache("$rawBase/devices.json", jsonCache, IMAGE_CACHE_MS)
        val ghEntry = jsonText?.let { parseGitHubEntry(it, rawCode) }

        // 2. Automatic GetTechAPI/TechAPI (~2 KB) lookup for real SoC, mm dimensions & camera count
        val techEntry = loadTechApi(code, techCache, ghEntry?.name)

        // Merge GitHub entry + TechAPI (GitHub overrides if present, TechAPI fills missing specs!)
        val merged = when {
            ghEntry != null && techEntry != null -> DeviceCatalogEntry(
                name = ghEntry.name ?: techEntry.name,
                brand = ghEntry.brand ?: techEntry.brand,
                socName = techEntry.socName,
                widthMm = ghEntry.widthMm ?: techEntry.widthMm,
                heightMm = ghEntry.heightMm ?: techEntry.heightMm,
                rearCameras = techEntry.rearCameras,
                displaySummary = techEntry.displaySummary,
                imagePath = ghEntry.imagePath,
                metadataSource = "github+techapi"
            )
            techEntry != null -> techEntry
            else -> ghEntry
        }

        // 3. Optional real photo from GitHub device-images/<image path>
        val candidatePaths = buildList {
            ghEntry?.imagePath?.trim('/')?.ifBlank { null }?.let { add(it) }
            if (isEmpty()) {
                add("device-images/$rawCode.png")
                if (code != rawCode) add("device-images/$code.png")
            }
        }
        val bmp = candidatePaths.firstNotNullOfOrNull { path ->
            val imgBytes = fetchBytesWithCache("$rawBase/$path", imgCache, IMAGE_CACHE_MS)
            imgBytes?.let { decodeScaled(it, 720) }
        }
        return if (bmp != null) {
            RemoteDeviceAsset(entry = merged, bitmap = bmp, source = "github")
        } else {
            RemoteDeviceAsset(entry = merged, bitmap = null, source = if (techEntry != null) "techapi" else "procedural")
        }
    }

    private fun loadTechApi(code: String, cacheFile: File, hintName: String?): DeviceCatalogEntry? {
        val now = System.currentTimeMillis()
        if (cacheFile.exists() && (now - cacheFile.lastModified() < TECHAPI_CACHE_MS)) {
            val cached = runCatching { cacheFile.readText(Charsets.UTF_8) }.getOrNull()
            if (!cached.isNullOrBlank()) return parseTechApi(cached)
        }

        val props = if (NativeBridge.isLoaded) NativeBridge.parseKv(NativeBridge.probeKernelAndProps()) else emptyMap()
        val market = props["market_name"].orEmpty().trim()
        val brand = Build.BRAND.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()

        val candidates = linkedSetOf<String>()
        listOfNotNull(
            market.takeIf { it.isNotBlank() },
            if (brand.isNotBlank() && market.isNotBlank() && !market.startsWith(brand, true)) "$brand $market" else null,
            hintName,
            model.takeIf { it.isNotBlank() },
            if (brand.isNotBlank() && model.isNotBlank() && !model.startsWith(brand, true)) "$brand $model" else null
        ).forEach { raw ->
            val slug = raw.lowercase()
                .replace("(", " ")
                .replace(")", " ")
                .replace(Regex("[^a-z0-9]+"), "-")
                .trim('-')
            if (slug.length >= 3) candidates.add(slug)
        }

        for (slug in candidates) {
            val bytes = httpGetBytes("https://gettechapi.github.io/TechAPI/v1/smartphones/$slug/index.json") ?: continue
            val text = String(bytes, Charsets.UTF_8)
            val parsed = parseTechApi(text)
            if (parsed != null) {
                runCatching { cacheFile.writeBytes(bytes) }
                return parsed
            }
        }
        return if (cacheFile.exists()) {
            runCatching { parseTechApi(cacheFile.readText(Charsets.UTF_8)) }.getOrNull()
        } else null
    }

    private fun parseTechApi(raw: String): DeviceCatalogEntry? = runCatching {
        val obj = JSONObject(raw)
        val name = obj.optString("name").ifBlank { null }
        val brand = obj.optJSONObject("brand")?.optString("name")?.ifBlank { null }
        val socName = obj.optJSONObject("soc")?.optString("name")?.ifBlank { null }
        val dims = obj.optJSONObject("dimensions")
        val w = dims?.optDouble("width_mm", Double.NaN)?.takeIf { !it.isNaN() && it > 25.0 }?.toFloat()
        val h = dims?.optDouble("height_mm", Double.NaN)?.takeIf { !it.isNaN() && it > 50.0 }?.toFloat()

        var rearCount = 0
        val cams = obj.optJSONArray("cameras")
        if (cams != null) {
            for (i in 0 until cams.length()) {
                val t = cams.optJSONObject(i)?.optString("type").orEmpty().lowercase()
                if (t.isNotBlank() && t != "selfie" && t != "front") rearCount++
            }
        }

        val disp = obj.optJSONObject("display")
        val sizeIn = disp?.optDouble("size_inch", Double.NaN)?.takeIf { !it.isNaN() }
        val hz = disp?.optInt("refresh_hz", 0)?.takeIf { it > 0 }
        val dispSummary = buildString {
            if (sizeIn != null) append("${"%.2f".format(sizeIn)}\"")
            if (hz != null) {
                if (isNotEmpty()) append(" · ")
                append("${hz}Hz")
            }
        }.ifBlank { null }

        DeviceCatalogEntry(
            name = name,
            brand = brand,
            socName = socName,
            widthMm = w,
            heightMm = h,
            rearCameras = rearCount.takeIf { it > 0 },
            displaySummary = dispSummary,
            metadataSource = "techapi"
        )
    }.getOrNull()

    private fun parseGitHubEntry(raw: String, code: String): DeviceCatalogEntry? = runCatching {
        val root = JSONObject(raw)
        // Catalog codenames preserve OEM casing (e.g. Infinix-X6833B, TECNO-KJ5)
        // while some ROMs report Build.DEVICE in another case, so match
        // case-insensitively instead of relying on an exact lowercased key.
        val target = code.lowercase()
        val obj = root.optJSONObject(code)
            ?: root.optJSONObject(target)
            ?: root.keys().asSequence()
                .firstOrNull { it.lowercase() == target }
                ?.let { root.optJSONObject(it) }
            ?: return null
        val w = obj.optDouble("widthMm", Double.NaN).takeIf { !it.isNaN() && it > 25.0 }?.toFloat()
        val h = obj.optDouble("heightMm", Double.NaN).takeIf { !it.isNaN() && it > 50.0 }?.toFloat()
        DeviceCatalogEntry(
            name = obj.optString("name").ifBlank { null },
            brand = obj.optString("brand").ifBlank { null },
            widthMm = w,
            heightMm = h,
            imagePath = obj.optString("image").ifBlank { null },
            metadataSource = "github"
        )
    }.getOrNull()

    private fun fetchTextWithCache(urlStr: String, cacheFile: File, maxAgeMs: Long): String? {
        val now = System.currentTimeMillis()
        if (cacheFile.exists() && (now - cacheFile.lastModified() < maxAgeMs)) {
            return runCatching { cacheFile.readText(Charsets.UTF_8) }.getOrNull()
        }
        val fetched = httpGetBytes(urlStr)
        if (fetched != null) {
            runCatching { cacheFile.writeBytes(fetched) }
            return String(fetched, Charsets.UTF_8)
        }
        return if (cacheFile.exists()) runCatching { cacheFile.readText(Charsets.UTF_8) }.getOrNull() else null
    }

    private fun fetchBytesWithCache(urlStr: String, cacheFile: File, maxAgeMs: Long): ByteArray? {
        val now = System.currentTimeMillis()
        if (cacheFile.exists() && cacheFile.length() > 128L && (now - cacheFile.lastModified() < maxAgeMs)) {
            return runCatching { cacheFile.readBytes() }.getOrNull()
        }
        val fetched = httpGetBytes(urlStr)
        if (fetched != null && fetched.size > 128) {
            runCatching { cacheFile.writeBytes(fetched) }
            return fetched
        }
        return if (cacheFile.exists() && cacheFile.length() > 128L) runCatching { cacheFile.readBytes() }.getOrNull() else null
    }

    private fun httpGetBytes(urlStr: String): ByteArray? = runCatching {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 4000
            readTimeout = 4500
            setRequestProperty("User-Agent", "ArundharaMods-Catalog/1.0")
        }
        if (conn.responseCode in 200..299) {
            conn.inputStream.use { it.readBytes() }
        } else null
    }.getOrNull()

    private fun decodeScaled(bytes: ByteArray, maxDim: Int): Bitmap? = runCatching {
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val longest = maxOf(raw.width, raw.height)
        if (longest > maxDim) {
            val scale = maxDim.toFloat() / longest.toFloat()
            Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt(), (raw.height * scale).toInt(), true)
        } else raw
    }.getOrNull()
}
