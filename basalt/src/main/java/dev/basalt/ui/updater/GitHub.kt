package dev.basalt.ui.updater

import org.json.JSONObject

/** Pure release logic, shared in spirit with basalt-flutter's github.dart. */
object GitHub {
    private val versionRe = Regex("""^v?(\d+)(?:\.(\d+))?(?:\.(\d+))?""")
    private val knownAbis = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
    private val hex64 = Regex("^[0-9a-f]{64}$")

    /** Parse "v1.2.3", "1.2.3+4", "1.2.3-beta" into [major, minor, patch]. */
    fun parseVersion(input: String): List<Int>? {
        val m = versionRe.find(input.trim()) ?: return null
        return listOf(m.groupValues[1].toInt(), m.groupValues[2].ifEmpty { "0" }.toInt(), m.groupValues[3].ifEmpty { "0" }.toInt())
    }

    /** 1 if a > b, -1 if a < b, 0 if equal or either is unparseable. */
    fun compareVersions(a: String, b: String): Int {
        val pa = parseVersion(a) ?: return 0
        val pb = parseVersion(b) ?: return 0
        for (i in 0 until 3) {
            if (pa[i] > pb[i]) return 1
            if (pa[i] < pb[i]) return -1
        }
        return 0
    }

    fun isNewer(candidate: String, current: String) = compareVersions(candidate, current) == 1

    fun parseRelease(json: String): Release? = try {
        val j = JSONObject(json)
        val tag = j.optString("tag_name", "")
        val assets = j.optJSONArray("assets")
        if (tag.isEmpty() || assets == null) null else Release(
            tag = tag,
            notes = j.optString("body", "").trim().let { if (it == "null") "" else it },
            pageUrl = j.optString("html_url", ""),
            draft = j.optBoolean("draft", false),
            prerelease = j.optBoolean("prerelease", false),
            assets = (0 until assets.length()).mapNotNull { i ->
                val a = assets.optJSONObject(i) ?: return@mapNotNull null
                ReleaseAsset(
                    name = a.optString("name", ""),
                    size = a.optLong("size", 0),
                    url = a.optString("browser_download_url", ""),
                    digest = if (a.isNull("digest")) null else a.optString("digest").ifEmpty { null },
                )
            },
        )
    } catch (_: Exception) {
        null
    }

    /** Releases ship one APK per processor type. Pick this phone's, else a universal one. */
    fun pickApk(assets: List<ReleaseAsset>, abis: List<String>): ReleaseAsset? {
        val apks = assets.filter { it.name.lowercase().endsWith(".apk") }
        for (abi in abis) {
            apks.firstOrNull { it.name.lowercase().contains("-${abi.lowercase()}.apk") }?.let { return it }
        }
        apks.firstOrNull { a -> knownAbis.none { a.name.lowercase().contains("-$it.apk") } }?.let { return it }
        return if (abis.isEmpty()) apks.firstOrNull() else null
    }

    /** Turn a release into an update decision. [sidecar] is the text of `<apk>.sha256`, if fetched. */
    fun evaluate(release: Release, current: String, sidecar: String? = null, abis: List<String> = emptyList()): CheckResult {
        if (release.draft || release.prerelease) return CheckResult.UpToDate
        if (!isNewer(release.tag, current)) return CheckResult.UpToDate
        val apk = pickApk(release.assets, abis) ?: return CheckResult.Unavailable(Reason.NoApk)
        val fromApi = apk.digest?.lowercase()?.removePrefix("sha256:")
        val fromSidecar = sidecar?.trim()?.split(Regex("\\s+"))?.firstOrNull()?.lowercase()
        val candidate = fromApi ?: fromSidecar
        return CheckResult.Available(
            UpdateInfo(
                version = release.tag.removePrefix("v"),
                notes = release.notes,
                pageUrl = release.pageUrl,
                apkUrl = apk.url,
                apkName = apk.name,
                sizeBytes = apk.size,
                sha256 = candidate?.takeIf { hex64.matches(it) },
            ),
        )
    }

    fun formatBytes(bytes: Long): String = when {
        bytes <= 0 -> "0 B"
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    }
}

data class ReleaseAsset(val name: String, val size: Long, val url: String, val digest: String? = null)

data class Release(
    val tag: String,
    val notes: String,
    val pageUrl: String,
    val assets: List<ReleaseAsset>,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
)

data class UpdateInfo(
    val version: String,
    val notes: String,
    val pageUrl: String,
    val apkUrl: String,
    val apkName: String,
    val sizeBytes: Long,
    val sha256: String?,
)

enum class Reason { Offline, RateLimited, NoRelease, NoApk, ServerError }

sealed interface CheckResult {
    data object UpToDate : CheckResult
    data class Available(val update: UpdateInfo) : CheckResult
    data class Unavailable(val reason: Reason) : CheckResult
}
