package com.muzrc.geotest.updater

import com.muzrc.geotest.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

object UpdateChecker {

    private const val LATEST_RELEASE_URL =
        "https://api.github.com/repos/MuzRC/GeoTest/releases/latest"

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
                val releaseNotes = json.optString("body", "").trim()
                val htmlUrl = json.optString("html_url", "").trim()

                val assets = json.optJSONArray("assets")
                var chosenApk: JSONObject? = null
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        val name = asset.optString("name", "")
                        if (!name.endsWith(".apk", ignoreCase = true)) continue
                        if (chosenApk == null) {
                            chosenApk = asset
                        } else if (name.contains("release", ignoreCase = true)) {
                            chosenApk = asset
                        }
                    }
                }

                if (chosenApk == null) {
                    return@withContext Result.Failure(
                        reason = UpdateErrorReason.NO_APK_ASSET,
                        detail = tagName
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
}
