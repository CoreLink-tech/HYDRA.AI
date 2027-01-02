package com.zenlink.hydra.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EntitlementTest {
    @Test
    fun proIsActiveUntilExpiry() {
        val e = Entitlement(Plan.PRO, expiresAtMs = 1_000L)
        assertTrue(e.isProActive(nowMs = 999L))
        assertFalse(e.isProActive(nowMs = 1_000L))
    }

    @Test
    fun freeIsNeverPro() {
        assertFalse(Entitlement.FREE.isProActive(nowMs = 0L))
    }

    /** Gating decision: the whole catalogue is free for now. Pro still exists for later use. */
    @Test
    fun catalogueIsEntirelyFreeForNow() {
        assertEquals(9, ModelCatalog.all.size)
        assertTrue(ModelCatalog.all.none { it.requiresPro })
        assertTrue(ModelCatalog.byId(ModelCatalog.FREE_MODEL_ID) != null)
    }
}
