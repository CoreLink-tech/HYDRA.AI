package com.zenlink.hydra.core.download

import com.zenlink.hydra.core.model.DownloadFailure
import com.zenlink.hydra.core.model.DownloadNetworkMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The network decision that used to silently pin a download at 0%. */
class NetworkPolicyTest {

    @Test
    fun wifiOnlyProceedsOnWifiEvenWithoutCellular() {
        assertEquals(
            NetworkPolicy.Decision.PROCEED,
            NetworkPolicy.decide(DownloadNetworkMode.WIFI_ONLY, onWifi = true, onCellular = false),
        )
    }

    @Test
    fun wifiOnlyWaitsForWifiWhenOnlyCellularIsUp() {
        assertEquals(
            NetworkPolicy.Decision.WAIT_FOR_WIFI,
            NetworkPolicy.decide(DownloadNetworkMode.WIFI_ONLY, onWifi = false, onCellular = true),
        )
        assertEquals(
            DownloadFailure.WAITING_FOR_WIFI,
            NetworkPolicy.blockingFailure(NetworkPolicy.Decision.WAIT_FOR_WIFI),
        )
    }

    @Test
    fun dataOnlyProceedsOnCellularAndWaitsWhenOnlyWifiIsUp() {
        assertEquals(
            NetworkPolicy.Decision.PROCEED,
            NetworkPolicy.decide(DownloadNetworkMode.DATA_ONLY, onWifi = false, onCellular = true),
        )
        assertEquals(
            NetworkPolicy.Decision.WAIT_FOR_MOBILE_DATA,
            NetworkPolicy.decide(DownloadNetworkMode.DATA_ONLY, onWifi = true, onCellular = false),
        )
    }

    @Test
    fun eitherModeRunsOnAnyConnection() {
        assertTrue(
            NetworkPolicy.decide(DownloadNetworkMode.WIFI_OR_DATA, onWifi = true, onCellular = false) ==
                NetworkPolicy.Decision.PROCEED,
        )
        assertTrue(
            NetworkPolicy.decide(DownloadNetworkMode.WIFI_OR_DATA, onWifi = false, onCellular = true) ==
                NetworkPolicy.Decision.PROCEED,
        )
    }

    @Test
    fun noConnectionIsNamedForEveryMode() {
        DownloadNetworkMode.entries.forEach { mode ->
            val decision = NetworkPolicy.decide(mode, onWifi = false, onCellular = false)
            assertEquals(NetworkPolicy.Decision.NO_CONNECTION, decision)
            assertEquals(DownloadFailure.NO_NETWORK, NetworkPolicy.blockingFailure(decision))
        }
    }

    @Test
    fun onlyProceedHasNoBlockingFailure() {
        assertNull(NetworkPolicy.blockingFailure(NetworkPolicy.Decision.PROCEED))
    }

    @Test
    fun waitingTextAlwaysExplainsWhatHappensNext() {
        listOf(
            DownloadFailure.WAITING_FOR_WIFI,
            DownloadFailure.WAITING_FOR_MOBILE_DATA,
            DownloadFailure.NO_NETWORK,
            null,
        ).forEach { reason ->
            val text = NetworkPolicy.waitingText(reason)
            assertTrue(text, text.startsWith("Waiting") || text.startsWith("No connection"))
            assertTrue(text, text.contains("."))
        }
    }

    @Test
    fun meteredModesWarnAboutDataUsage() {
        assertNull(NetworkPolicy.dataWarning(DownloadNetworkMode.WIFI_ONLY))
        assertNotNull(NetworkPolicy.dataWarning(DownloadNetworkMode.DATA_ONLY))
        assertTrue(
            NetworkPolicy.dataWarning(DownloadNetworkMode.WIFI_OR_DATA)!!.contains("mobile data"),
        )
    }
}
