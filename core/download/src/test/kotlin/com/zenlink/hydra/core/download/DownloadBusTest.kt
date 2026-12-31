package com.zenlink.hydra.core.download

import com.zenlink.hydra.core.model.DownloadFailure
import com.zenlink.hydra.core.model.InstalledModel
import com.zenlink.hydra.core.model.ModelState
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The bus is the only thing a download screen can read while a job runs, so it has to answer
 * *after* the fact as well as during — that is what [DownloadBus.snapshots] is for.
 */
class DownloadBusTest {

    @After
    fun tearDown() {
        DownloadBus.clear("m")
        DownloadBus.recordStore = null
    }

    @Test
    fun progressIsReadableByALateCollector() = runTest {
        DownloadBus.progress("m", 250, 1000)
        val snapshot = DownloadBus.snapshots.value.getValue("m")
        assertEquals(DownloadBus.Phase.RUNNING, snapshot.phase)
        assertEquals(250L, snapshot.downloaded)
        assertEquals(1000L, snapshot.total)
    }

    @Test
    fun waitingKeepsTheReasonAndStaysVisible() {
        DownloadBus.waitingForNetwork("m", DownloadFailure.WAITING_FOR_WIFI, 1000)
        val snapshot = DownloadBus.snapshots.value.getValue("m")
        assertEquals(DownloadBus.Phase.WAITING_FOR_NETWORK, snapshot.phase)
        assertEquals(DownloadFailure.WAITING_FOR_WIFI, snapshot.reason)
        assertEquals(0L, snapshot.downloaded)
    }

    @Test
    fun queuedThenVerifyingTracksThePhasesInOrder() {
        DownloadBus.queued("m")
        assertEquals(DownloadBus.Phase.QUEUED, DownloadBus.snapshots.value.getValue("m").phase)
        DownloadBus.progress("m", 10, 100)
        DownloadBus.verifying("m", 100)
        val snapshot = DownloadBus.snapshots.value.getValue("m")
        assertEquals(DownloadBus.Phase.VERIFYING, snapshot.phase)
        assertEquals(100L, snapshot.downloaded)
    }

    @Test
    fun terminalEventsDropTheLiveRowSoTheRecordTakesOver() {
        DownloadBus.progress("m", 100, 100)
        DownloadBus.installed("m")
        assertNull(DownloadBus.snapshots.value["m"])
        DownloadBus.progress("m", 10, 100)
        DownloadBus.failed("m", DownloadFailure.CHECKSUM_MISMATCH)
        assertNull(DownloadBus.snapshots.value["m"])
    }

    @Test
    fun cancelClearsTheLiveRowWithoutLeavingAStalePhase() {
        DownloadBus.queued("m")
        DownloadBus.clear("m")
        assertNull(DownloadBus.snapshots.value["m"])
    }

    @Test
    fun persistWritesThroughTheInstalledStore() = runTest {
        val saved = mutableListOf<InstalledModel>()
        val forgotten = mutableListOf<String>()
        DownloadBus.recordStore = object : DownloadRecordStore {
            override suspend fun save(record: InstalledModel) {
                saved += record
            }

            override suspend fun forget(modelId: String) {
                forgotten += modelId
            }
        }
        DownloadBus.persist(InstalledModel("m", 1, ModelState.DOWNLOADING, 10, 100, null, null))
        DownloadBus.forget("m")
        assertEquals(1, saved.size)
        assertEquals(ModelState.DOWNLOADING, saved.first().state)
        assertEquals(listOf("m"), forgotten)
    }

    @Test
    fun aThrowingStoreNeverBreaksTheDownload() = runTest {
        DownloadBus.recordStore = object : DownloadRecordStore {
            override suspend fun save(record: InstalledModel) = error("db locked")
            override suspend fun forget(modelId: String) = error("db locked")
        }
        DownloadBus.persist(InstalledModel("m", 1, ModelState.INSTALLED, 100, 100, "/p", null))
        DownloadBus.forget("m")
    }

    @Test
    fun persistIsANoOpWithoutAStore() = runTest {
        DownloadBus.recordStore = null
        DownloadBus.persist(InstalledModel("m", 1, ModelState.FAILED, 0, 100, null, "boom"))
    }
}
