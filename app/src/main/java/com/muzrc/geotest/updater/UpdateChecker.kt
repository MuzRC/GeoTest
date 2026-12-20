package com.muzrc.geotest.updater

import android.os.Build
import com.muzrc.geotest.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

object UpdateChecker {

    private const val LATEST_RELEASE_URL =
        "https://api.github.com/repos/MuzRC/GeoTest/releases/latest"

    // Ordered so x86_64 is checked before x86 to prevent substring collisions
    private val KNOWN_ABI_TOKENS = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")

    sealed class Result {
        data class UpdateAvailable(val release: UpdateReleaseInfo) : Result()
        data object UpToDate : Result()
        data object NoReleasesYet : Result()
        data object RateLimited : Result()
        data class Failure(val reason: UpdateErrorReason, val detail: String? = null) : Result()
    }

    suspend fun checkLatestRelease(
        currentVersionName: String = BuildConfig.VERSION_NAME
    ): Result = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(LATEST_RELEASE_URL)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "GeoTest/$currentVersionName")
            .build()

        try {
            UpdateHttpClient.apiClient.newCall(request).execute().use { response ->
                when (response.code) {
                    404 -> return@withContext Result.NoReleasesYet
                    403, 429 -> return@withContext Result.RateLimited
                }
                if (!response.isSuccessful) {
                    return@withContext Result.Failure(
                        reason = UpdateErrorReason.NETWORK,
                        detail = "HTTP ${response.code}"
                    )
                }

                val body = response.body?.string().orEmpty()
                if (body.isBlank()) {
                    return@withContext Result.Failure(
                        reason = UpdateErrorReason.NETWORK,
                        detail = "Empty response"
                    )
                }

                val json = JSONObject(body)
                val tagName = json.optString("tag_name", "").trim()
                val versionName = UpdateInstallerHelper.normalizeVersion(tagName)
                if (versionName.isBlank()) {
                    return@withContext Result.Failure(
                        reason = UpdateErrorReason.NETWORK,
                        detail = "Missing release tag"
                    )
                }

                if (UpdateInstallerHelper.compareVersions(versionName, currentVersionName) <= 0) {
                    return@withContext Result.UpToDate
                }

                val releaseTitle = json.optString("name", "").trim().ifBlank { tagName }
                val rawReleaseNotes = json.optString("body", "").trim()
                val releaseNotes = cleanReleaseNotes(rawReleaseNotes)
                val htmlUrl = json.optString("html_url", "").trim()

                val assets = json.optJSONArray("assets")
                val supportedAbis = Build.SUPPORTED_ABIS?.toList().orEmpty()
                val chosenApk = selectBestApkAsset(assets, supportedAbis)

                if (chosenApk == null) {
                    val primaryAbi = supportedAbis.firstOrNull().orEmpty()
                    val detail = if (primaryAbi.isNotBlank()) "$tagName ($primaryAbi)" else tagName
                    return@withContext Result.Failure(
                        reason = UpdateErrorReason.NO_APK_ASSET,
                        detail = detail
                    )
                }

                val apkUrl = chosenApk.optString("browser_download_url", "").trim()
                val apkName = chosenApk.optString("name", "GeoTest-$tagName.apk").trim()
                val apkSize = chosenApk.optLong("size", 0L).coerceAtLeast(0L)
                if (apkUrl.isBlank()) {
                    return@withContext Result.Failure(
                        reason = UpdateErrorReason.NO_APK_ASSET,
                        detail = tagName
                    )
                }

                Result.UpdateAvailable(
                    UpdateReleaseInfo(
                        versionName = versionName,
                        tagName = tagName,
                        releaseTitle = releaseTitle,
                        releaseNotes = releaseNotes,
                        apkName = apkName,
                        apkUrl = apkUrl,
                        apkSizeBytes = apkSize,
                        htmlUrl = htmlUrl
                    )
                )
            }
        } catch (e: JSONException) {
            Result.Failure(UpdateErrorReason.NETWORK, e.message)
        } catch (e: IOException) {
            Result.Failure(UpdateErrorReason.NETWORK, e.message)
        } catch (e: Exception) {
            Result.Failure(UpdateErrorReason.NETWORK, e.message)
        }
    }

    private fun selectBestApkAsset(
        assets: JSONArray?,
        supportedAbis: List<String>
    ): JSONObject? {
        if (assets == null || assets.length() == 0) return null

        val apkCandidates = ArrayList<Pair<JSONObject, String?>>()
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name", "")
            if (!name.endsWith(".apk", ignoreCase = true)) continue
            val detectedAbi = detectAbiToken(name)
            apkCandidates.add(asset to detectedAbi)
        }

        if (apkCandidates.isEmpty()) return null

        // 1. Prefer the highest-priority ABI supported by this phone
        for (abi in supportedAbis) {
            val matching = apkCandidates.filter { it.second.equals(abi, ignoreCase = true) }
            if (matching.isNotEmpty()) {
                return pickPreferredReleaseAsset(matching.map { it.first })
            }
        }

        // 2. Fall back only to untagged/universal APKs (never pick an incompatible ABI)
        val universal = apkCandidates.filter { it.second == null }.map { it.first }
        if (universal.isNotEmpty()) {
            return pickPreferredReleaseAsset(universal)
        }

        return null
    }

    private fun detectAbiToken(fileName: String): String? {
        val lower = fileName.lowercase()
        for (token in KNOWN_ABI_TOKENS) {
            if (lower.contains(token)) return token
        }
        return null
    }

    private fun pickPreferredReleaseAsset(candidates: List<JSONObject>): JSONObject {
        return candidates.firstOrNull {
            val n = it.optString("name", "")
            n.contains("signed", ignoreCase = true) || n.contains("release", ignoreCase = true)
        } ?: candidates.first()
    }

    private fun cleanReleaseNotes(raw: String): String {
        if (raw.isBlank()) return ""
        val lines = raw.lines()
        val out = ArrayList<String>(lines.size)
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed == "---") break
            val cleaned = trimmed
                .replace(Regex("^#{1,6}\\s+"), "")
                .replace("**", "")
                .replace("`", "")
                .trim()
            if (cleaned.isNotEmpty()) {
                out.add(cleaned)
            }
        }
        return out.joinToString("\n")
    }
}
