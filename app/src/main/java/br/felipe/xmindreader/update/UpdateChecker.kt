package br.felipe.xmindreader.update

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** A newer release found on GitHub. */
data class AvailableUpdate(
    val tagName: String,
    /** Tag without the leading "v", e.g. "1.2.0". */
    val versionName: String,
    val releaseName: String,
    val releaseUrl: String,
    /** Direct APK asset URL, when the release ships one. */
    val apkUrl: String?,
    val publishedAt: String,
)

sealed interface UpdateCheckResult {
    /** The latest GitHub release is not newer than the installed version. */
    data class UpToDate(val currentVersion: String, val latestTag: String?) : UpdateCheckResult

    data class Available(val currentVersion: String, val update: AvailableUpdate) : UpdateCheckResult

    data class Failed(val message: String) : UpdateCheckResult
}

/**
 * Checks the newest GitHub Release of this project and compares it with
 * the installed version.
 *
 * Uses the public REST endpoint `GET /repos/{owner}/{repo}/releases/latest`
 * through [HttpURLConnection] (no extra dependency); unauthenticated
 * requests are rate-limited to 60/hour per IP, which is plenty here.
 */
object UpdateChecker {

    const val REPO_OWNER = "HornetoMano"
    const val REPO_NAME = "xmind-reader-android"
    const val LATEST_RELEASE_API_URL =
        "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
    const val RELEASES_PAGE_URL = "https://github.com/$REPO_OWNER/$REPO_NAME/releases"

    private const val TIMEOUT_MS = 10_000

    /** Blocking network call — always invoke from `Dispatchers.IO`. */
    fun checkLatest(currentVersionName: String): UpdateCheckResult {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(LATEST_RELEASE_API_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "$REPO_NAME-android")
            }
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                return UpdateCheckResult.Failed(
                    "O GitHub respondeu HTTP $code. Tente novamente mais tarde.",
                )
            }
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val latest = parseLatestRelease(body)
                ?: return UpdateCheckResult.Failed("Resposta inesperada do GitHub (sem tag de versão).")
            if (compareVersions(latest.versionName, currentVersionName) > 0) {
                UpdateCheckResult.Available(currentVersionName, latest)
            } else {
                UpdateCheckResult.UpToDate(currentVersionName, latest.tagName)
            }
        } catch (e: Exception) {
            UpdateCheckResult.Failed("Sem conexão com o GitHub: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            connection?.disconnect()
        }
    }

    /**
     * Parses the JSON of `GET .../releases/latest`. Extracted from the
     * network call so it can be unit-tested with a fixture.
     */
    fun parseLatestRelease(json: String): AvailableUpdate? {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
        val tag = root.optString("tag_name").trim()
        if (tag.isEmpty()) return null

        var apkUrl: String? = null
        val assets = root.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val url = asset.optString("browser_download_url")
                val assetName = asset.optString("name")
                if (url.isNotEmpty() && (assetName.endsWith(".apk", ignoreCase = true) || url.endsWith(".apk", ignoreCase = true))) {
                    apkUrl = url
                    break
                }
            }
        }

        val publishedAt = root.optString("published_at").takeIf { it != "null" }.orEmpty()
        return AvailableUpdate(
            tagName = tag,
            versionName = tag.removePrefix("v").removePrefix("V"),
            releaseName = root.optString("name").ifBlank { tag },
            releaseUrl = root.optString("html_url").ifBlank { RELEASES_PAGE_URL },
            apkUrl = apkUrl,
            publishedAt = publishedAt,
        )
    }

    /**
     * Numeric dotted-version comparison: `"1.10.0" > "1.9.9"`, `"v1.2" == "1.2.0"`.
     * Non-numeric suffixes (`1.2.0-beta`) are ignored beyond their numeric prefix.
     *
     * @return negative if [a] < [b], 0 if equal, positive if [a] > [b].
     */
    fun compareVersions(a: String, b: String): Int {
        val partsA = versionParts(a)
        val partsB = versionParts(b)
        val length = maxOf(partsA.size, partsB.size)
        for (i in 0 until length) {
            val diff = (partsA.getOrElse(i) { 0 } - partsB.getOrElse(i) { 0 })
            if (diff != 0) return diff
        }
        return 0
    }

    private fun versionParts(version: String): List<Int> =
        version.trim()
            .removePrefix("v").removePrefix("V")
            .substringBefore('-')
            .split('.')
            .map { segment -> segment.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
}
