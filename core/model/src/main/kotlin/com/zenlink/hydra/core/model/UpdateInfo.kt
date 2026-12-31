package com.zenlink.hydra.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Update discovery for sideloaded builds. GitHub's release API is the only source: the app asks for
 * the newest release (pre-releases included) and installs its APK. Pure parsing and comparison live
 * here so they are unit-testable; the network and the installer live in the layers that own them.
 */
@Serializable
data class GitHubAsset(
    val name: String = "",
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
    val size: Long = 0L,
    /** GitHub publishes "sha256:<hex>" for release assets. Optional, and verified when present. */
    val digest: String? = null,
)

@Serializable
data class GitHubRelease(
    @SerialName("tag_name") val tagName: String = "",
    val name: String? = null,
    val prerelease: Boolean = false,
    val draft: Boolean = false,
    val assets: List<GitHubAsset> = emptyList(),
)

/** The one release the app should offer to install. */
data class UpdateInfo(
    val versionName: String,
    /** Parsed from the asset name (`vc123`), which CI writes. Null for hand-made releases. */
    val versionCode: Int?,
    val downloadUrl: String,
    val assetName: String,
    val sizeBytes: Long,
    val sha256: String?,
    val isPrerelease: Boolean,
)

object SemanticVersion {

    /** Leading `v` is cosmetic. `-debug` is a build suffix, not a different version. */
    fun normalize(version: String): String =
        version.trim().removePrefix("v").removeSuffix("-debug")

    /** Negative when [a] is older, 0 when equal, positive when newer. */
    fun compare(a: String, b: String): Int {
        val (coreA, preA) = split(normalize(a))
        val (coreB, preB) = split(normalize(b))
        val partsA = coreA.split('.')
        val partsB = coreB.split('.')
        for (i in 0 until maxOf(partsA.size, partsB.size)) {
            val x = partsA.getOrNull(i)?.toIntOrNull() ?: 0
            val y = partsB.getOrNull(i)?.toIntOrNull() ?: 0
            if (x != y) return if (x > y) 1 else -1
        }
        // Same core: a release outranks its own pre-release (1.2.0 > 1.2.0-rc1).
        return when {
            preA.isEmpty() && preB.isEmpty() -> 0
            preA.isEmpty() -> 1
            preB.isEmpty() -> -1
            else -> preA.compareTo(preB)
        }
    }

    private fun split(version: String): Pair<String, String> {
        val dash = version.indexOf('-')
        return if (dash < 0) version to "" else version.substring(0, dash) to version.substring(dash + 1)
    }
}

object UpdateInfoParser {

    private val json = Json { ignoreUnknownKeys = true }

    private val versionCodeInName = Regex("""vc(\d+)""", RegexOption.IGNORE_CASE)
    private val versionInTag = Regex("""v?(\d+(?:\.\d+){1,3}(?:-[0-9A-Za-z.]+)?)""")

    fun releases(releasesJson: String): List<GitHubRelease> =
        runCatching {
            json.decodeFromString(ListSerializer(GitHubRelease.serializer()), releasesJson)
        }.getOrDefault(emptyList())

    /** Newest APK across all non-draft releases, pre-releases included. Null when none apply. */
    fun newestApk(releasesJson: String): UpdateInfo? =
        releases(releasesJson).asSequence()
            .filter { !it.draft }
            .mapNotNull { release -> release.assets.firstOrNull { isApk(it) }?.let { release to it } }
            .mapNotNull { (release, asset) -> toInfo(release, asset) }
            .fold(null as UpdateInfo?) { best, candidate ->
                when {
                    best == null -> candidate
                    isNewer(candidate, best) -> candidate
                    else -> best
                }
            }

    internal fun isApk(asset: GitHubAsset): Boolean =
        asset.name.endsWith(".apk", ignoreCase = true) && asset.browserDownloadUrl.isNotBlank()

    internal fun toInfo(release: GitHubRelease, asset: GitHubAsset): UpdateInfo? {
        val code = versionCodeInName.find(asset.name)?.groupValues?.get(1)?.toIntOrNull()
        val version = versionFrom(
            release.tagName.ifBlank { release.name.orEmpty() }.ifBlank { asset.name },
        ).orEmpty()
        // Test builds are tagged debug-build-<n>, which carries no semver at all. Those assets still
        // publish vc<N>, so they are usable — skipping them made the updater blind to every test
        // build and report "already newest" forever.
        if (version.isEmpty() && code == null) return null
        return UpdateInfo(
            versionName = version,
            versionCode = code,
            downloadUrl = asset.browserDownloadUrl,
            assetName = asset.name,
            sizeBytes = asset.size,
            sha256 = asset.digest?.substringAfter(':')?.takeIf { it.isNotBlank() && it.length >= 32 },
            isPrerelease = release.prerelease,
        )
    }

    internal fun versionFrom(text: String): String? =
        versionInTag.find(text.trim().removePrefix("v"))?.groupValues?.get(1)

    private fun isNewer(candidate: UpdateInfo, current: UpdateInfo): Boolean {
        val a = candidate.versionCode
        val b = current.versionCode
        // An asset that publishes vc<N> came from CI and is authoritative. A hand-made release with
        // no code must never outrank it just because its tag looks like a higher version.
        if (a != null && b == null) return true
        if (a == null && b != null) return false
        if (a != null && b != null && a != b) return a > b
        val byName = SemanticVersion.compare(candidate.versionName, current.versionName)
        if (byName != 0) return byName > 0
        return candidate.sizeBytes > current.sizeBytes
    }
}

/** Whether an update is worth offering for the running build. */
object UpdateDecision {

    fun shouldOffer(latest: UpdateInfo?, currentVersionName: String, currentVersionCode: Int): Boolean {
        latest ?: return false
        if (latest.downloadUrl.isBlank()) return false
        latest.versionCode?.let { return it > currentVersionCode }
        return SemanticVersion.compare(latest.versionName, currentVersionName) > 0
    }
}
