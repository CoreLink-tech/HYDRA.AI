package com.zenlink.hydra.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelCatalogTest {

    @Test
    fun catalogueHasNineModelsThreePerTier() {
        assertEquals(9, ModelCatalog.all.size)
        ModelTier.entries.forEach { tier ->
            assertEquals("tier $tier", 3, ModelCatalog.all.count { it.tier == tier })
        }
    }

    @Test
    fun eachTierCoversChatCodingAndResearch() {
        ModelTier.entries.forEach { tier ->
            val specialties = ModelCatalog.all.filter { it.tier == tier }.map { it.specialty }
            assertEquals(3, specialties.size)
            assertTrue("$tier missing coding", specialties.contains(ModelSpecialty.CODING))
            assertTrue(
                "$tier missing a chat specialty",
                specialties.contains(ModelSpecialty.CHAT) || specialties.contains(ModelSpecialty.SIMPLE_CHAT),
            )
            assertTrue(
                "$tier missing a research specialty",
                specialties.any {
                    it == ModelSpecialty.RESEARCH_STUDY || it == ModelSpecialty.RESEARCH_LONG_DOCS
                },
            )
        }
    }

    @Test
    fun idsAndFileNamesAreUnique() {
        assertEquals(9, ModelCatalog.all.map { it.id }.distinct().size)
        assertEquals(9, ModelCatalog.all.map { it.fileName }.distinct().size)
        assertEquals(9, ModelCatalog.all.map { it.downloadUrl }.distinct().size)
    }

    @Test
    fun everyEntryHasRealLookingHashSizeAndUrl() {
        ModelCatalog.all.forEach { m ->
            assertTrue("${m.id} sha256 must be 64 hex chars", m.sha256.matches(Regex("[0-9a-f]{64}")))
            assertTrue("${m.id} size must be positive", m.sizeBytes > 0)
            assertTrue("${m.id} fileName should end with .gguf", m.fileName.endsWith(".gguf"))
            assertTrue("${m.id} must be a Q4_K_M quant", m.fileName.contains("Q4_K_M", ignoreCase = true))
            assertTrue(
                "${m.id} url must point at the file on Hugging Face",
                m.downloadUrl.startsWith("https://huggingface.co/") &&
                    m.downloadUrl.endsWith("/resolve/main/${m.fileName}"),
            )
        }
    }

    /** The exact minimums requested, in MiB: 2.5, 5.5, 7.5 and 11.5 GB. */
    @Test
    fun minimumRamMatchesTheSpecifiedValues() {
        assertEquals(2560, ModelCatalog.byId(ModelCatalog.FAST_CHAT_ID)!!.minRamMb)
        assertEquals(2560, ModelCatalog.byId(ModelCatalog.FAST_CODING_ID)!!.minRamMb)
        assertEquals(2560, ModelCatalog.byId(ModelCatalog.FAST_RESEARCH_ID)!!.minRamMb)
        assertEquals(5632, ModelCatalog.byId(ModelCatalog.BALANCED_CHAT_ID)!!.minRamMb)
        assertEquals(5632, ModelCatalog.byId(ModelCatalog.BALANCED_CODING_ID)!!.minRamMb)
        assertEquals(5632, ModelCatalog.byId(ModelCatalog.BALANCED_RESEARCH_ID)!!.minRamMb)
        assertEquals(7680, ModelCatalog.byId(ModelCatalog.ADVANCED_CHAT_ID)!!.minRamMb)
        assertEquals(7680, ModelCatalog.byId(ModelCatalog.ADVANCED_RESEARCH_ID)!!.minRamMb)
        // The 7B coder is the one entry that needs more than its tier siblings.
        assertEquals(11776, ModelCatalog.byId(ModelCatalog.ADVANCED_CODING_ID)!!.minRamMb)
    }

    @Test
    fun storageHeadroomCoversTheInstalledFile() {
        ModelCatalog.all.forEach { m ->
            val installedMb = m.installedSizeBytes / (1024L * 1024L)
            assertTrue(
                "${m.id} needs at least its installed size free",
                m.minFreeStorageMb.toLong() >= installedMb,
            )
        }
    }

    /** Decision taken before gating was touched: everything is free for now. */
    @Test
    fun wholeCatalogueIsFreeForNow() {
        assertTrue(ModelCatalog.all.none { it.requiresPro })
        val free = ModelCatalog.byId(ModelCatalog.FREE_MODEL_ID)
        assertNotNull(free)
        assertFalse(free!!.requiresPro)
        assertEquals(ModelTier.FAST, free.tier)
    }

    @Test
    fun lfmCarriesItsRevenueConditionAndOthersDoNot() {
        val lfm = ModelCatalog.byId(ModelCatalog.FAST_RESEARCH_ID)!!
        assertEquals("LFM Open License v1.0", lfm.license)
        assertNotNull(lfm.licenseNote)
        assertTrue(lfm.licenseNote!!.contains("10,000,000"))
        ModelCatalog.all.filter { it.id != ModelCatalog.FAST_RESEARCH_ID }.forEach {
            assertNull("${it.id} should have no extra licence condition", it.licenseNote)
            assertTrue(
                "${it.id} should be a permissive licence",
                it.license == "Apache 2.0" || it.license == "MIT",
            )
        }
    }

    @Test
    fun templateFamiliesMatchTheModelFamilies() {
        assertEquals(ChatTemplateFamily.QWEN3_5, ModelCatalog.byId(ModelCatalog.FAST_CHAT_ID)!!.template)
        assertEquals(ChatTemplateFamily.QWEN3_5, ModelCatalog.byId(ModelCatalog.BALANCED_CHAT_ID)!!.template)
        assertEquals(ChatTemplateFamily.QWEN3_5, ModelCatalog.byId(ModelCatalog.ADVANCED_CHAT_ID)!!.template)
        assertEquals(ChatTemplateFamily.QWEN2_5, ModelCatalog.byId(ModelCatalog.FAST_CODING_ID)!!.template)
        assertEquals(ChatTemplateFamily.LFM2, ModelCatalog.byId(ModelCatalog.FAST_RESEARCH_ID)!!.template)
        assertEquals(ChatTemplateFamily.SMOLLM3, ModelCatalog.byId(ModelCatalog.BALANCED_RESEARCH_ID)!!.template)
        // Phi-3.5 is not ChatML; this was the bug in the single-template implementation.
        assertEquals(ChatTemplateFamily.PHI3, ModelCatalog.byId(ModelCatalog.ADVANCED_RESEARCH_ID)!!.template)
    }

    @Test
    fun everyModelHasStopTokensAndAColdEnoughCodingTemperature() {
        ModelCatalog.all.forEach { m ->
            assertTrue("${m.id} needs stop tokens", m.stopTokens.isNotEmpty())
        }
        ModelCatalog.all.filter { it.specialty == ModelSpecialty.CODING }.forEach {
            assertTrue("${it.id} coding should run cold", it.temperature <= 0.3f)
        }
        ModelCatalog.all.filter {
            it.specialty == ModelSpecialty.CHAT || it.specialty == ModelSpecialty.SIMPLE_CHAT
        }.forEach {
            assertTrue("${it.id} chat should run warmer than coding", it.temperature > 0.5f)
        }
    }

    @Test
    fun byTierGroupsInTierOrder() {
        val grouped = ModelCatalog.byTier()
        assertEquals(listOf(ModelTier.FAST, ModelTier.BALANCED, ModelTier.ADVANCED), grouped.map { it.first })
        grouped.forEach { (_, models) -> assertEquals(3, models.size) }
    }

    /** Phi-3.5 kept its id, url, size and hash, so an existing download stays usable. */
    @Test
    fun phiLegacyIdStillResolvesToTheSameFile() {
        val resolved = ModelCatalog.resolveId("phi-3.5-mini-instruct-q4km")
        assertEquals(ModelCatalog.ADVANCED_RESEARCH_ID, resolved)
        val phi = ModelCatalog.byId(resolved!!)!!
        assertEquals(2_393_232_672L, phi.sizeBytes)
        assertEquals("e4165e3a71af97f1b4820da61079826d8752a2088e313af0c7d346796c38eff5", phi.sha256)
    }

    /** The Qwen Instruct files were replaced by Coder files: different bytes, so no silent reuse. */
    @Test
    fun retiredQwenInstructIdsAreNotMappedToDifferentFiles() {
        assertNull(ModelCatalog.resolveId("qwen2.5-0.5b-instruct-q4km"))
        assertNull(ModelCatalog.resolveId("qwen2.5-1.5b-instruct-q4km"))
        assertTrue(ModelCatalog.retiredIds.contains("qwen2.5-0.5b-instruct-q4km"))
        assertTrue(ModelCatalog.retiredIds.contains("qwen2.5-1.5b-instruct-q4km"))
        assertEquals(
            "qwen2.5-0.5b-instruct-q4_k_m.gguf",
            ModelCatalog.retiredFileNames["qwen2.5-0.5b-instruct-q4km"],
        )
    }

    @Test
    fun resolveIdPassesThroughCurrentIdsAndNull() {
        assertEquals(ModelCatalog.FAST_CHAT_ID, ModelCatalog.resolveId(ModelCatalog.FAST_CHAT_ID))
        assertNull(ModelCatalog.resolveId(null))
        assertNull(ModelCatalog.resolveId("does-not-exist"))
    }

    @Test
    fun byIdReturnsNullForUnknown() {
        assertEquals(null, ModelCatalog.byId("does-not-exist"))
    }
}
