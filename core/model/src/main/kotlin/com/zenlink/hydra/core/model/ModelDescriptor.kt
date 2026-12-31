package com.zenlink.hydra.core.model

import kotlinx.serialization.Serializable

/** Plain-language model tiers shown to users. Users never pick raw model files. */
enum class ModelTier(val label: String, val blurb: String) {
    FAST("Fast", "Quick answers, summaries and rewrites on almost any phone"),
    BALANCED("Balanced", "The everyday assistant for writing, study and planning"),
    ADVANCED("Advanced", "Deeper, higher-quality answers for phones with plenty of memory"),
}

/**
 * A curated, versioned GGUF model entry. The catalogue is shipped in the app and can be
 * refreshed from the Hydra API later. [version] changes whenever the file, chat template
 * or metadata changes, so the app can offer an update instead of silently breaking.
 *
 * [sizeBytes] and [sha256] are taken from the Hugging Face LFS metadata for the exact file, never
 * estimated: the downloader verifies the hash before installing.
 */
@Serializable
data class ModelDescriptor(
    val id: String,
    val displayName: String,
    val publisher: String,
    val version: Int,
    val description: String,
    val fileName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val sha256: String,
    val tier: ModelTier,
    val contextTokens: Int,
    val minRamMb: Int,
    val minFreeStorageMb: Int,
    val minAndroidSdk: Int,
    val license: String,
    val licenseUrl: String,
    val strengths: List<String>,
    val limitations: List<String>,
    val requiresPro: Boolean,
    val specialty: ModelSpecialty = ModelSpecialty.CHAT,
    val template: ChatTemplateFamily = ChatTemplateFamily.QWEN2_5,
    /** Extra condition on top of [license], shown before download. Null when there is none. */
    val licenseNote: String? = null,
) {
    /** Space the installed file occupies, with a margin for temporary files during download. */
    val installedSizeBytes: Long get() = sizeBytes + sizeBytes / 10

    val stopTokens: List<String> get() = ChatTemplates.stopTokens(template)

    val temperature: Float get() = SpecialtyPrompts.temperature(specialty)

    fun systemPrompt(today: String): String = SpecialtyPrompts.systemPrompt(specialty, today)
}

/**
 * Launch catalogue: three tiers, three specialties each.
 *
 * Context is capped at 4096 tokens for every entry regardless of what the model supports
 * (Qwen3.5 advertises 262144). The cap is about KV-cache memory on a phone, not the model.
 */
object ModelCatalog {

    const val FAST_CHAT_ID = "qwen3.5-0.8b-q4km"
    const val FAST_CODING_ID = "qwen2.5-coder-0.5b-q4km"
    const val FAST_RESEARCH_ID = "lfm2.5-1.2b-instruct-q4km"
    const val BALANCED_CHAT_ID = "qwen3.5-2b-q4km"
    const val BALANCED_CODING_ID = "qwen2.5-coder-1.5b-q4km"
    const val BALANCED_RESEARCH_ID = "smollm3-3b-q4km"
    const val ADVANCED_CHAT_ID = "qwen3.5-4b-q4km"
    const val ADVANCED_CODING_ID = "qwen2.5-coder-7b-q4km"
    const val ADVANCED_RESEARCH_ID = "phi-3.5-mini-instruct-q4km"

    /** Kept for callers that just need a sensible default; the whole catalogue is free today. */
    const val FREE_MODEL_ID = FAST_CHAT_ID

    private const val APACHE = "Apache 2.0"
    private const val APACHE_URL = "https://www.apache.org/licenses/LICENSE-2.0"

    /**
     * LFM Open License v1.0 section 5 licenses commercial use only below the revenue threshold.
     * Surfaced in the picker so it is read before the file is downloaded, not after.
     */
    const val LFM_LICENSE_NOTE =
        "LFM Open License v1.0 allows commercial use only while your organisation's annual " +
            "revenue is under \$10,000,000. Above that you need a separate licence from Liquid AI."

    private const val CONTEXT = 4096
    private const val MIN_SDK = 26

    val all: List<ModelDescriptor> = listOf(
        ModelDescriptor(
            id = FAST_CHAT_ID,
            displayName = "Hydra Fast 1",
            publisher = "Qwen (Alibaba Cloud), quantized by unsloth",
            version = 1,
            description = "Small and quick. Good for short questions, summaries and rewriting.",
            fileName = "Qwen3.5-0.8B-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/unsloth/Qwen3.5-0.8B-GGUF/resolve/main/Qwen3.5-0.8B-Q4_K_M.gguf",
            sizeBytes = 532_517_120L,
            sha256 = "bd258782e35f7f458f8aced1adc053e6e92e89bc735ba3be89d38a06121dc517",
            tier = ModelTier.FAST,
            contextTokens = CONTEXT,
            minRamMb = 2560,
            minFreeStorageMb = 1200,
            minAndroidSdk = MIN_SDK,
            license = APACHE,
            licenseUrl = APACHE_URL,
            strengths = listOf("Very fast", "Light on battery", "Runs on older phones"),
            limitations = listOf("Simple reasoning only", "Can make factual mistakes"),
            requiresPro = false,
            specialty = ModelSpecialty.SIMPLE_CHAT,
            template = ChatTemplateFamily.QWEN3_5,
        ),
        ModelDescriptor(
            id = FAST_CODING_ID,
            displayName = "Hydra Fast 2",
            publisher = "Qwen (Alibaba Cloud)",
            version = 1,
            description = "Tiny coding helper for snippets, syntax and quick explanations.",
            fileName = "qwen2.5-coder-0.5b-instruct-q4_k_m.gguf",
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-Coder-0.5B-Instruct-GGUF/resolve/main/qwen2.5-coder-0.5b-instruct-q4_k_m.gguf",
            sizeBytes = 491_400_064L,
            sha256 = "1d9614638d18024d0fbb36575a15f1302a3adf044df10345688ec4f6e1c4ff32",
            tier = ModelTier.FAST,
            contextTokens = CONTEXT,
            minRamMb = 2560,
            minFreeStorageMb = 1100,
            minAndroidSdk = MIN_SDK,
            license = APACHE,
            licenseUrl = APACHE_URL,
            strengths = listOf("Fast code snippets", "Very small download"),
            limitations = listOf("Short answers only", "Weak on multi-file reasoning"),
            requiresPro = false,
            specialty = ModelSpecialty.CODING,
            template = ChatTemplateFamily.QWEN2_5,
        ),
        ModelDescriptor(
            id = FAST_RESEARCH_ID,
            displayName = "Hydra Fast 3",
            publisher = "Liquid AI",
            version = 1,
            description = "Study helper that explains topics and works through text you paste in.",
            fileName = "LFM2.5-1.2B-Instruct-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/LiquidAI/LFM2.5-1.2B-Instruct-GGUF/resolve/main/LFM2.5-1.2B-Instruct-Q4_K_M.gguf",
            sizeBytes = 730_895_168L,
            sha256 = "b1b3de114215d9507409a662a501a631095a479a419584e8a2ded6304b19b4f5",
            tier = ModelTier.FAST,
            contextTokens = CONTEXT,
            minRamMb = 2560,
            minFreeStorageMb = 1500,
            minAndroidSdk = MIN_SDK,
            license = "LFM Open License v1.0",
            licenseUrl = "https://huggingface.co/LiquidAI/LFM2.5-1.2B-Instruct-GGUF/blob/main/LICENSE",
            strengths = listOf("Good explanations for its size", "Efficient on battery"),
            limitations = listOf("No web access", "Commercial use is revenue-limited"),
            requiresPro = false,
            specialty = ModelSpecialty.RESEARCH_STUDY,
            template = ChatTemplateFamily.LFM2,
            licenseNote = LFM_LICENSE_NOTE,
        ),
        ModelDescriptor(
            id = BALANCED_CHAT_ID,
            displayName = "Hydra Balanced 1",
            publisher = "Qwen (Alibaba Cloud), quantized by unsloth",
            version = 1,
            description = "The everyday assistant for writing, conversation and planning.",
            fileName = "Qwen3.5-2B-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/unsloth/Qwen3.5-2B-GGUF/resolve/main/Qwen3.5-2B-Q4_K_M.gguf",
            sizeBytes = 1_280_835_840L,
            sha256 = "aaf42c8b7c3cab2bf3d69c355048d4a0ee9973d48f16c731c0520ee914699223",
            tier = ModelTier.BALANCED,
            contextTokens = CONTEXT,
            minRamMb = 5632,
            minFreeStorageMb = 2200,
            minAndroidSdk = MIN_SDK,
            license = APACHE,
            licenseUrl = APACHE_URL,
            strengths = listOf("Good writing quality", "Handles everyday questions well"),
            limitations = listOf("Needs a mid-range phone", "Can still be wrong on facts"),
            requiresPro = false,
            specialty = ModelSpecialty.CHAT,
            template = ChatTemplateFamily.QWEN3_5,
        ),
        ModelDescriptor(
            id = BALANCED_CODING_ID,
            displayName = "Hydra Balanced 2",
            publisher = "Qwen (Alibaba Cloud)",
            version = 1,
            description = "Coding help with explanations, debugging and small refactors.",
            fileName = "qwen2.5-coder-1.5b-instruct-q4_k_m.gguf",
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-Coder-1.5B-Instruct-GGUF/resolve/main/qwen2.5-coder-1.5b-instruct-q4_k_m.gguf",
            sizeBytes = 1_117_320_768L,
            sha256 = "cc324af070c2ecbfd324a30884d2f951a7ff756aba85cb811a6ec436933bb046",
            tier = ModelTier.BALANCED,
            contextTokens = CONTEXT,
            minRamMb = 5632,
            minFreeStorageMb = 2000,
            minAndroidSdk = MIN_SDK,
            license = APACHE,
            licenseUrl = APACHE_URL,
            strengths = listOf("Solid code help", "Explains code clearly"),
            limitations = listOf("Not a replacement for a full IDE assistant"),
            requiresPro = false,
            specialty = ModelSpecialty.CODING,
            template = ChatTemplateFamily.QWEN2_5,
        ),
        ModelDescriptor(
            id = BALANCED_RESEARCH_ID,
            displayName = "Hydra Balanced 3",
            publisher = "Hugging Face, quantized by ggml-org",
            version = 1,
            description = "Study and research helper for explaining and working through material.",
            fileName = "SmolLM3-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/ggml-org/SmolLM3-3B-GGUF/resolve/main/SmolLM3-Q4_K_M.gguf",
            sizeBytes = 1_915_305_312L,
            sha256 = "8334b850b7bd46238c16b0c550df2138f0889bf433809008cc17a8b05761863e",
            tier = ModelTier.BALANCED,
            contextTokens = CONTEXT,
            minRamMb = 5632,
            minFreeStorageMb = 3000,
            minAndroidSdk = MIN_SDK,
            license = APACHE,
            licenseUrl = APACHE_URL,
            strengths = listOf("Clear step-by-step explanations", "Good at structured answers"),
            limitations = listOf("Knowledge cutoff June 2025", "No web access"),
            requiresPro = false,
            specialty = ModelSpecialty.RESEARCH_STUDY,
            template = ChatTemplateFamily.SMOLLM3,
        ),
        ModelDescriptor(
            id = ADVANCED_CHAT_ID,
            displayName = "Hydra Advanced 1",
            publisher = "Qwen (Alibaba Cloud), quantized by unsloth",
            version = 1,
            description = "Higher-quality conversation and writing for phones with plenty of memory.",
            fileName = "Qwen3.5-4B-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/unsloth/Qwen3.5-4B-GGUF/resolve/main/Qwen3.5-4B-Q4_K_M.gguf",
            sizeBytes = 2_740_937_888L,
            sha256 = "00fe7986ff5f6b463e62455821146049db6f9313603938a70800d1fb69ef11a4",
            tier = ModelTier.ADVANCED,
            contextTokens = CONTEXT,
            minRamMb = 7680,
            minFreeStorageMb = 4000,
            minAndroidSdk = MIN_SDK,
            license = APACHE,
            licenseUrl = APACHE_URL,
            strengths = listOf("Stronger reasoning", "Better long-form writing"),
            limitations = listOf("Slower on mid-range phones", "Heavier on battery and heat"),
            requiresPro = false,
            specialty = ModelSpecialty.CHAT,
            template = ChatTemplateFamily.QWEN3_5,
        ),
        ModelDescriptor(
            id = ADVANCED_CODING_ID,
            displayName = "Hydra Advanced 2",
            publisher = "Qwen (Alibaba Cloud)",
            version = 1,
            description = "The strongest coding model here. Large download, needs a lot of memory.",
            fileName = "qwen2.5-coder-7b-instruct-q4_k_m.gguf",
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-Coder-7B-Instruct-GGUF/resolve/main/qwen2.5-coder-7b-instruct-q4_k_m.gguf",
            sizeBytes = 4_683_073_536L,
            sha256 = "509287f78cb4d4cf6b3843734733b914b2c158e43e22a7f4bf5e963800894d3c",
            tier = ModelTier.ADVANCED,
            contextTokens = CONTEXT,
            minRamMb = 11776,
            minFreeStorageMb = 6500,
            minAndroidSdk = MIN_SDK,
            license = APACHE,
            licenseUrl = APACHE_URL,
            strengths = listOf("Best code quality in the catalogue", "Handles longer problems"),
            limitations = listOf("Very large download", "Only for high-memory phones"),
            requiresPro = false,
            specialty = ModelSpecialty.CODING,
            template = ChatTemplateFamily.QWEN2_5,
        ),
        ModelDescriptor(
            id = ADVANCED_RESEARCH_ID,
            displayName = "Hydra Advanced 3",
            publisher = "Microsoft, quantized by bartowski",
            version = 1,
            description = "Summarises and answers questions about long documents you provide.",
            fileName = "Phi-3.5-mini-instruct-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/Phi-3.5-mini-instruct-GGUF/resolve/main/Phi-3.5-mini-instruct-Q4_K_M.gguf",
            sizeBytes = 2_393_232_672L,
            sha256 = "e4165e3a71af97f1b4820da61079826d8752a2088e313af0c7d346796c38eff5",
            tier = ModelTier.ADVANCED,
            contextTokens = CONTEXT,
            minRamMb = 7680,
            minFreeStorageMb = 3600,
            minAndroidSdk = MIN_SDK,
            license = "MIT",
            licenseUrl = "https://opensource.org/license/mit",
            strengths = listOf("Good with long supplied text", "Stronger reasoning"),
            limitations = listOf("Slower on mid-range phones", "No web access"),
            requiresPro = false,
            specialty = ModelSpecialty.RESEARCH_LONG_DOCS,
            template = ChatTemplateFamily.PHI3,
        ),
    )

    fun byId(id: String): ModelDescriptor? = all.firstOrNull { it.id == id }

    /** Grouped for the picker: tier order, then catalogue order inside the tier. */
    fun byTier(): List<Pair<ModelTier, List<ModelDescriptor>>> =
        ModelTier.entries.mapNotNull { tier ->
            val models = all.filter { it.tier == tier }
            if (models.isEmpty()) null else tier to models
        }

    /**
     * Old ids that still resolve to the *same file*. Phi-3.5 kept its id, url, size and hash, so an
     * existing download stays valid. The two Qwen2.5 **Instruct** models were replaced by the
     * **Coder** models: different files, different hashes, so they are deliberately not mapped and
     * their old downloads are surfaced as removable leftovers instead of being silently reused.
     */
    val legacyIdMap: Map<String, String> = mapOf(
        ADVANCED_RESEARCH_ID to ADVANCED_RESEARCH_ID,
    )

    /** Ids from catalogue v1 that no longer exist. Their files may still be on disk. */
    val retiredIds: Set<String> = setOf(
        "qwen2.5-0.5b-instruct-q4km",
        "qwen2.5-1.5b-instruct-q4km",
    )

    /** Resolves a stored id, following the legacy map. Null when the model is genuinely gone. */
    fun resolveId(storedId: String?): String? {
        storedId ?: return null
        byId(storedId)?.let { return it.id }
        return legacyIdMap[storedId]?.takeIf { byId(it) != null }
    }

    /** File names the app may still find on disk from catalogue v1, for cleanup. */
    val retiredFileNames: Map<String, String> = mapOf(
        "qwen2.5-0.5b-instruct-q4km" to "qwen2.5-0.5b-instruct-q4_k_m.gguf",
        "qwen2.5-1.5b-instruct-q4km" to "qwen2.5-1.5b-instruct-q4_k_m.gguf",
    )
}
