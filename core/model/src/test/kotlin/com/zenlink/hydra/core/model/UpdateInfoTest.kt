package com.zenlink.hydra.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateInfoTest {

    private val sha = "e05503a2495614ea100b431619fbf11dd7f7bd90780feecea11150625fcc8b72"

    private val releasesJson = """
    [
      {
        "tag_name": "v0.1.0", "name": "Hydra.AI v0.1.0", "prerelease": false, "draft": false,
        "assets": [
          {"name": "hydra-v0.1.0-vc101-debug.apk", "size": 50000000,
           "browser_download_url": "https://github.com/x/y/releases/download/v0.1.0/a.apk",
           "digest": "sha256:$sha"}
        ]
      },
      {
        "tag_name": "v0.3.0", "name": "Hydra.AI v0.3.0", "prerelease": true, "draft": false,
        "assets": [
          {"name": "notes.txt", "size": 10, "browser_download_url": "https://example.invalid/n.txt"},
          {"name": "hydra-v0.3.0-vc127-debug.apk", "size": 73521766,
           "browser_download_url": "https://github.com/x/y/releases/download/v0.3.0/b.apk",
           "digest": "sha256:$sha"}
        ]
      },
      {
        "tag_name": "v9.9.9", "name": "never published", "prerelease": false, "draft": true,
        "assets": [
          {"name": "hydra-v9.9.9-vc999-debug.apk", "size": 1, "browser_download_url": "https://x/y/d.apk"}
        ]
      }
    ]
    """.trimIndent()

    @Test
    fun picksTheNewestApkAndSkipsDraftsAndNonApks() {
        val info = UpdateInfoParser.newestApk(releasesJson)
        assertTrue(info != null)
        assertEquals("0.3.0", info!!.versionName)
        assertEquals(127, info.versionCode)
        assertEquals(73521766L, info.sizeBytes)
        assertEquals(sha, info.sha256)
        assertTrue(info.isPrerelease)
        assertEquals("https://github.com/x/y/releases/download/v0.3.0/b.apk", info.downloadUrl)
    }

    @Test
    fun digestPrefixIsStrippedAndMissingDigestStaysNull() {
        val info = UpdateInfoParser.newestApk(releasesJson)!!
        assertEquals(64, info.sha256!!.length)
        val noDigest = """[{"tag_name":"v1.2.3","assets":[{"name":"a-vc5-debug.apk",
            "browser_download_url":"https://x/a.apk"}]}]"""
        assertNull(UpdateInfoParser.newestApk(noDigest)!!.sha256)
    }

    @Test
    fun malformedOrEmptyJsonIsHandledWithoutThrowing() {
        assertNull(UpdateInfoParser.newestApk(""))
        assertNull(UpdateInfoParser.newestApk("not json at all"))
        assertNull(UpdateInfoParser.newestApk("[]"))
        assertNull(UpdateInfoParser.newestApk("""{"tag_name":"v1.0.0"}"""))
        assertNull(UpdateInfoParser.newestApk("""[{"tag_name":"v1.0.0","assets":[]}]"""))
    }

    @Test
    fun releaseWithoutVersionInTagOrNameIsIgnored() {
        assertNull(UpdateInfoParser.newestApk(
            """[{"tag_name":"latest","assets":[{"name":"app.apk",
              "browser_download_url":"https://x/app.apk"}]}]""",
        ))
    }

    @Test
    fun versionCompareHandlesMinorTenAndSuffixes() {
        assertTrue(SemanticVersion.compare("0.3.0", "0.2.0") > 0)
        assertTrue(SemanticVersion.compare("0.10.0", "0.9.0") > 0)
        assertEquals(0, SemanticVersion.compare("v0.3.0", "0.3.0"))
        assertEquals(0, SemanticVersion.compare("0.3.0-debug", "0.3.0"))
        assertTrue(SemanticVersion.compare("0.3.0", "0.3.0-rc1") > 0)
        assertTrue(SemanticVersion.compare("0.3.0-rc2", "0.3.0-rc1") > 0)
        assertTrue(SemanticVersion.compare("1.0.0", "0.99.99") > 0)
        assertTrue(SemanticVersion.compare("0.2.0", "0.3.0") < 0)
    }

    @Test
    fun decisionPrefersVersionCodeWhenTheAssetPublishesOne() {
        val newer = UpdateInfo("0.3.0", 127, "https://x/b.apk", "b.apk", 1L, null, true)
        assertTrue(UpdateDecision.shouldOffer(newer, "0.2.0-debug", 126))
        // Same versionName but higher code still counts as newer, and equal code does not.
        assertTrue(UpdateDecision.shouldOffer(newer.copy(versionName = "0.2.0"), "0.2.0-debug", 126))
        assertFalse(UpdateDecision.shouldOffer(newer, "0.2.0-debug", 127))
        assertFalse(UpdateDecision.shouldOffer(newer, "0.2.0-debug", 128))
    }

    @Test
    fun decisionFallsBackToVersionNameWithoutAVersionCode() {
        val noCode = UpdateInfo("0.3.0", null, "https://x/b.apk", "b.apk", 1L, null, false)
        assertTrue(UpdateDecision.shouldOffer(noCode, "0.2.0-debug", 2))
        assertFalse(UpdateDecision.shouldOffer(noCode, "0.3.0-debug", 2))
        assertFalse(UpdateDecision.shouldOffer(null, "0.2.0-debug", 2))
    }

    /**
     * Test builds are tagged debug-build-<n>, which contains no semver. Skipping them made the
     * updater blind to every test build and report "already newest" forever.
     */
    @Test
    fun debugBuildTagsWithoutSemverAreStillOffered() {
        val json = """
        [
          {"tag_name":"v0.2.0","prerelease":false,"draft":false,"assets":[
            {"name":"hydra-v0.2.0-debug.apk","size":100,"browser_download_url":"https://x/a.apk"}]},
          {"tag_name":"debug-build-14","prerelease":true,"draft":false,"assets":[
            {"name":"hydra-debug-build-14-vc136-debug.apk","size":200,"browser_download_url":"https://x/b.apk"}]},
          {"tag_name":"debug-build-15","prerelease":true,"draft":false,"assets":[
            {"name":"hydra-debug-build-15-vc139-debug.apk","size":300,"browser_download_url":"https://x/c.apk"}]}
        ]
        """.trimIndent()
        val info = UpdateInfoParser.newestApk(json)
        assertTrue(info != null)
        assertEquals(139, info!!.versionCode)
        assertEquals("https://x/c.apk", info.downloadUrl)
        // The installed app is vc136, so 139 is an update; vc139 itself is not.
        assertTrue(UpdateDecision.shouldOffer(info, "0.4.0-debug", 136))
        assertFalse(UpdateDecision.shouldOffer(info, "0.4.0-debug", 139))
    }

    @Test
    fun ciBuiltAssetOutranksHandMadeReleaseWithoutVersionCode() {
        val json = """
        [
          {"tag_name":"v9.9.9","prerelease":false,"draft":false,"assets":[
            {"name":"handmade.apk","size":1,"browser_download_url":"https://x/h.apk"}]},
          {"tag_name":"debug-build-16","prerelease":true,"draft":false,"assets":[
            {"name":"hydra-debug-build-16-vc140-debug.apk","size":2,"browser_download_url":"https://x/ci.apk"}]}
        ]
        """.trimIndent()
        val info = UpdateInfoParser.newestApk(json)!!
        // A hand-made v9.9.9 with no vc<N> must not beat the CI artifact.
        assertEquals("https://x/ci.apk", info.downloadUrl)
        assertEquals(140, info.versionCode)
    }

    @Test
    fun releaseWithoutSemverAndWithoutVersionCodeIsIgnored() {
        // No semver in the tag and no vc<N> in the asset: nothing to compare on, so skip it.
        assertNull(UpdateInfoParser.newestApk(
            """[{"tag_name":"latest","assets":[{"name":"app.apk",
              "browser_download_url":"https://x/app.apk"}]}]""",
        ))
    }

    @Test
    fun blankDownloadUrlIsNeverOffered() {
        val broken = UpdateInfo("1.0.0", 999, "", "a.apk", 1L, null, false)
        assertFalse(UpdateDecision.shouldOffer(broken, "0.2.0-debug", 2))
    }
}
