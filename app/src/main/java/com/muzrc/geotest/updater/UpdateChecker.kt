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
    private const val FALLBACK_VERSION_JSON_URL =
        "https://raw.githubusercontent.com/MuzRC/GeoTest/main/version.json"

    private val KNOWN_ABI_TOKENS = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")

    sealed class Result {
        data class UpdateAvailable(val release: UpdateReleaseInfo) : Result()
        data object UpToDate : Result()
        data object NoReleasesYet : Result()
        data object RateLimited : Result()
        data class Failure(val reason: UpdateErrorReason, val detail: String? = null) : Result()
    }

    suspend fun checkLatestRelease(
        currentVersionName: String = BuildConfig.VERSION_NAME,
        currentVersionCode: Int = BuildConfig.VERSION_CODE
    ): Result = withContext(Dispatchers.IO) {
        val primaryResult = checkViaGitHubReleasesApi(currentVersionName)
        when (primaryResult) {
            is Result.UpdateAvailable,
            is Result.UpToDate -> return@withContext primaryResult
            is Result.NoReleasesYet -> {
                val fallback = checkViaVersionJson(currentVersionName, currentVersionCode)
                return@withContext if (fallback is Result.UpdateAvailable || fallback is Result.UpToDate) {
                    fallback
                } else {
                    primaryResult
                }
            }
            is Result.RateLimited,
            is Result.Failure -> {
                // Automatic fallback to raw version.json when GitHub API is rate-limited or unreachable
                val fallback = checkViaVersionJson(currentVersionName, currentVersionCode)
                return@withContext if (fallback is Result.UpdateAvailable || fallback is Result.UpToDate) {
                    fallback
                } else {
                    primaryResult
                }
            }
        }
    }

    private fun checkViaGitHubReleasesApi(currentVersionName: String): Result {
        val request = Request.Builder()
            .url(LATEST_RELEASE_URL)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "GeoTest/$currentVersionName")
            .build()

        return try {
            UpdateHttpClient.apiClient.newCall(request).execute().use { response ->
                when (response.code) {
                    404 -> return Result.NoReleasesYet
                    403, 429 -> return Result.RateLimited
                }
                if (!response.isSuccessful) {
                    return Result.Failure(UpdateErrorReason.NETWORK, "HTTP ${response.code}")
                }

                val body = response.body?.string().orEmpty()
                if (body.isBlank()) {
                    return Result.Failure(UpdateErrorReason.NETWORK, "Empty response")
                }

                val json = JSONObject(body)
                val tagName = json.optString("tag_name", "").trim()
                val versionName = UpdateInstallerHelper.normalizeVersion(tagName)
                if (versionName.isBlank()) {
                    return Result.Failure(UpdateErrorReason.NETWORK, "Missing release tag")
                }

                if (UpdateInstallerHelper.compareVersions(versionName, currentVersionName) <= 0) {
                    return Result.UpToDate
                }

                val releaseTitle = json.optString("name", "").trim().ifBlank { tagName }
                val releaseNotes = cleanReleaseNotes(json.optString("body", "").trim())
                val htmlUrl = json.optString("html_url", "").trim()

                val assets = json.optJSONArray("assets")
                val supportedAbis = Build.SUPPORTED_ABIS?.toList().orEmpty()
                val chosenApk = selectBestApkAsset(assets, supportedAbis)

                if (chosenApk == null) {
                    val primaryAbi = supportedAbis.firstOrNull().orEmpty()
                    val detail = if (primaryAbi.isNotBlank()) "$tagName ($primaryAbi)" else tagName
                    return Result.Failure(UpdateErrorReason.NO_APK_ASSET, detail)
                }

                val apkUrl = chosenApk.optString("browser_download_url", "").trim()
                val apkName = chosenApk.optString("name", "GeoTest-$tagName.apk").trim()
                val apkSize = chosenApk.optLong("size", 0L).coerceAtLeast(0L)
                if (apkUrl.isBlank()) {
                    return Result.Failure(UpdateErrorReason.NO_APK_ASSET, tagName)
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
                        htmlUrl = htmlUrl,
                        fromFallbackManifest = false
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

    private fun checkViaVersionJson(
        currentVersionName: String,
        currentVersionCode: Int
    ): Result {
        val request = Request.Builder()
            .url(FALLBACK_VERSION_JSON_URL)
            .header("Accept", "application/json")
            .header("Cache-Control", "no-cache")
            .header("User-Agent", "GeoTest/$currentVersionName")
            .build()

        return try {
            UpdateHttpClient.apiClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return Result.Failure(UpdateErrorReason.NETWORK, "version.json HTTP ${response.code}")
                }
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) {
                    return Result.Failure(UpdateErrorReason.NETWORK, "Empty version.json")
                }

                val json = JSONObject(body)
                val latestVer = UpdateInstallerHelper.normalizeVersion(json.optString("latestVersion", ""))
                val latestCode = json.optInt("versionCode", 0)
                if (latestVer.isBlank()) {
                    return Result.Failure(UpdateErrorReason.NETWORK, "Missing latestVersion")
                }

                val isNewer = UpdateInstallerHelper.compareVersions(latestVer, currentVersionName) > 0 ||
                    (latestCode > 0 && latestCode > currentVersionCode)
                if (!isNewer) {
                    return Result.UpToDate
                }

                val supportedAbis = Build.SUPPORTED_ABIS?.toList().orEmpty()
                val downloadUrlsObj = json.optJSONObject("downloadUrls")
                var chosenUrl = ""
                if (downloadUrlsObj != null) {
                    for (abi in supportedAbis) {
                        val candidate = downloadUrlsObj.optString(abi, "").trim()
                        if (candidate.isNotBlank()) {
                            chosenUrl = candidate
                            break
                        }
                    }
                }
                if (chosenUrl.isBlank()) {
                    val singleUrl = json.optString("downloadUrl", "").trim()
                    val singleAbi = detectAbiToken(singleUrl)
                    if (singleUrl.isNotBlank() &&
                        (singleAbi == null || supportedAbis.any { it.equals(singleAbi, ignoreCase = true) })
                    ) {
                        chosenUrl = singleUrl
                    }
                }

                if (chosenUrl.isBlank()) {
                    return Result.Failure(UpdateErrorReason.NO_APK_ASSET, "v$latestVer (version.json)")
                }

                val tagName = "v$latestVer"
                val apkName = chosenUrl.substringAfterLast("/").ifBlank { "GeoTest-$tagName.apk" }
                val notes = cleanReleaseNotes(json.optString("releaseNotes", "").trim())

                Result.UpdateAvailable(
                    UpdateReleaseInfo(
                        versionName = latestVer,
                        tagName = tagName,
                        releaseTitle = "GeoTest $tagName",
                        releaseNotes = notes,
                        apkName = apkName,
                        apkUrl = chosenUrl,
                        apkSizeBytes = 0L,
                        htmlUrl = "https://github.com/MuzRC/GeoTest/releases/tag/$tagName",
                        fromFallbackManifest = true
                    )
                )
            }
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
            apkCandidates.add(asset to detectAbiToken(name))
        }

        if (apkCandidates.isEmpty()) return null

        for (abi in supportedAbis) {
            val matching = apkCandidates.filter { it.second.equals(abi, ignoreCase = true) }
            if (matching.isNotEmpty()) {
                return pickPreferredReleaseAsset(matching.map { it.first })
            }
        }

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
