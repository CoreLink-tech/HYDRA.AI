package com.zenlink.hydra.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadNetworkModesTest {

    @Test
    fun freshInstallDefaultsToWifiOnly() {
        assertEquals(DownloadNetworkMode.WIFI_ONLY, DownloadNetworkModes.fromStorage(null, null))
        assertEquals(DownloadNetworkMode.WIFI_ONLY, DownloadNetworkModes.fromStorage(null, "true"))
    }

    @Test
    fun legacyDataAllowedUpgradesToBoth() {
        // Older builds stored only "wifi_only_downloads=false", which already meant mobile data was fine.
        assertEquals(DownloadNetworkMode.WIFI_OR_DATA, DownloadNetworkModes.fromStorage(null, "false"))
    }

    @Test
    fun storedModeRoundTrips() {
        DownloadNetworkMode.entries.forEach { mode ->
            assertEquals(mode, DownloadNetworkModes.fromStorage(mode.name, "true"))
        }
    }

    @Test
    fun unknownStoredValueFallsBackToLegacy() {
        assertEquals(DownloadNetworkMode.WIFI_OR_DATA, DownloadNetworkModes.fromStorage("TELEPATHY", "false"))
        assertEquals(DownloadNetworkMode.WIFI_ONLY, DownloadNetworkModes.fromStorage("", "true"))
    }

    @Test
    fun wifiOnlyFlagIsDerivedFromTheMode() {
        assertTrue(AppSettings(downloadNetworkMode = DownloadNetworkMode.WIFI_ONLY).wifiOnlyDownloads)
        assertFalse(AppSettings(downloadNetworkMode = DownloadNetworkMode.DATA_ONLY).wifiOnlyDownloads)
        assertFalse(AppSettings(downloadNetworkMode = DownloadNetworkMode.WIFI_OR_DATA).wifiOnlyDownloads)
    }

    @Test
    fun everyModeHasUserFacingCopy() {
        DownloadNetworkMode.entries.forEach {
            assertTrue(it.label.isNotBlank())
            assertTrue(it.detail.isNotBlank())
        }
    }
}
