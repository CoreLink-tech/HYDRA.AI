package com.zenlink.hydra.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Expectations here come from the `tokenizer.chat_template` stored inside each GGUF, read out of
 * the file metadata, not from memory of how a family "usually" looks.
 */
class ChatTemplatesTest {

    // Built from escapes: the literal angle-bracket token was being dropped when this file was
    // written, which silently weakened these expectations.
    private val thinkOpen = "\u003Cthink\u003E"
    private val thinkClose = "\u003C/think\u003E"
    private val emptyThink get() = "$thinkOpen\n\n$thinkClose\n"

    private val today = "01 January 2027"
    private val history = listOf(
        ChatMessage(1, 1, MessageRole.USER, "hi", MessageStatus.COMPLETE, 1),
        ChatMessage(2, 1, MessageRole.ASSISTANT, "hello", MessageStatus.COMPLETE, 2),
        ChatMessage(3, 1, MessageRole.USER, "again", MessageStatus.COMPLETE, 3),
    )

    private fun render(family: ChatTemplateFamily, system: String = "S") =
        ChatTemplates.render(family, system, history, today)

    @Test
    fun qwen35IsChatMlWithAnEmptyThinkBlock() {
        val prompt = render(ChatTemplateFamily.QWEN3_5)
        assertEquals(
            "<|im_start|>system\nS<|im_end|>\n" +
                "<|im_start|>user\nhi<|im_end|>\n" +
                "<|im_start|>assistant\nhello<|im_end|>\n" +
                "<|im_start|>user\nagain<|im_end|>\n" +
                "<|im_start|>assistant\n" + emptyThink + "\n",
            prompt,
        )
    }

    /** Thinking must be off: an open think block with no close would make the model reason aloud. */
    @Test
    fun qwen35NeverLeavesAnOpenThinkBlock() {
        val prompt = render(ChatTemplateFamily.QWEN3_5)
        assertTrue(prompt.endsWith(emptyThink + "\n"))
        assertEquals(1, Regex(thinkOpen).findAll(prompt).count())
        assertEquals(1, Regex(thinkClose).findAll(prompt).count())
    }

    @Test
    fun qwen25IsPlainChatMlWithoutAnyThinkBlock() {
        val prompt = render(ChatTemplateFamily.QWEN2_5)
        assertTrue(prompt.endsWith("<|im_start|>assistant\n"))
        assertFalse(prompt.contains("think"))
        assertFalse(prompt.contains("<|startoftext|>"))
    }

    @Test
    fun lfm2PrependsItsStartOfTextToken() {
        val prompt = render(ChatTemplateFamily.LFM2)
        assertTrue(prompt.startsWith("<|startoftext|><|im_start|>system\n"))
        assertTrue(prompt.endsWith("<|im_start|>assistant\n"))
    }

    @Test
    fun smolLm3CarriesMetadataNoThinkAndTheDate() {
        val prompt = render(ChatTemplateFamily.SMOLLM3)
        assertTrue(prompt.startsWith("<|im_start|>system\n## Metadata\n\n"))
        assertTrue(prompt.contains("Knowledge Cutoff Date: June 2025\n"))
        assertTrue(prompt.contains("Today Date: $today\n"))
        assertTrue(prompt.contains("Reasoning Mode: /no_think\n"))
        assertTrue(prompt.contains("## Custom Instructions\n\nS\n\n"))
        // Past assistant turns and the generation prompt both get an empty think block.
        assertTrue(prompt.contains("<|im_start|>assistant\n" + emptyThink + "hello<|im_end|>\n"))
        assertTrue(prompt.endsWith("<|im_start|>assistant\n" + emptyThink))
        assertFalse(prompt.contains("/think\n"))
    }

    /** The original bug: ChatML was used for Phi-3.5, which does not understand it. */
    @Test
    fun phi3UsesItsOwnTurnMarkersAndNotChatMl() {
        val prompt = render(ChatTemplateFamily.PHI3)
        assertEquals(
            "<|system|>\nS<|end|>\n" +
                "<|user|>\nhi<|end|>\n" +
                "<|assistant|>\nhello<|end|>\n" +
                "<|user|>\nagain<|end|>\n" +
                "<|assistant|>\n",
            prompt,
        )
        assertFalse(prompt.contains("<|im_start|>"))
        assertFalse(prompt.contains("<|im_end|>"))
    }

    @Test
    fun phi3OmitsAnEmptySystemTurn() {
        val prompt = ChatTemplates.render(ChatTemplateFamily.PHI3, "", history, today)
        assertTrue(prompt.startsWith("<|user|>\nhi<|end|>\n"))
    }

    @Test
    fun blankSystemIsOmittedForChatMlFamiliesToo() {
        listOf(ChatTemplateFamily.QWEN3_5, ChatTemplateFamily.QWEN2_5, ChatTemplateFamily.LFM2)
            .forEach { family ->
                val prompt = ChatTemplates.render(family, "", history, today)
                assertFalse("$family should not emit an empty system turn", prompt.contains("system\n<|im_end|>"))
            }
    }

    @Test
    fun historyOrderIsPreserved() {
        val prompt = render(ChatTemplateFamily.QWEN2_5)
        assertTrue(prompt.indexOf("hi") < prompt.indexOf("hello"))
        assertTrue(prompt.indexOf("hello") < prompt.indexOf("again"))
    }

    @Test
    fun emptyHistoryStillEndsReadyForTheAssistant() {
        assertEquals(
            "<|im_start|>system\nS<|im_end|>\n<|im_start|>assistant\n",
            ChatTemplates.render(ChatTemplateFamily.QWEN2_5, "S", emptyList(), today),
        )
        assertEquals(
            "<|assistant|>\n",
            ChatTemplates.render(ChatTemplateFamily.PHI3, "", emptyList(), today),
        )
    }

    /** Phi ends a turn with <|end|>, which is not its EOS token, so it must be an explicit stop. */
    @Test
    fun stopTokensCoverEachFamily() {
        assertTrue(ChatTemplates.stopTokens(ChatTemplateFamily.PHI3).contains("<|end|>"))
        assertTrue(ChatTemplates.stopTokens(ChatTemplateFamily.PHI3).contains("<|endoftext|>"))
        listOf(
            ChatTemplateFamily.QWEN3_5,
            ChatTemplateFamily.QWEN2_5,
            ChatTemplateFamily.LFM2,
            ChatTemplateFamily.SMOLLM3,
        ).forEach { family ->
            val stops = ChatTemplates.stopTokens(family)
            assertTrue("$family", stops.contains("<|im_end|>"))
            assertTrue("$family", stops.contains("<|im_start|>"))
        }
        ChatTemplateFamily.entries.forEach { family ->
            assertTrue(ChatTemplates.stopTokens(family).isNotEmpty())
        }
    }

    /** No model may be told it can browse: everything here runs offline. */
    @Test
    fun everySpecialtyPromptStatesTheOfflineLimitAndTheDate() {
        ModelSpecialty.entries.forEach { specialty ->
            val prompt = SpecialtyPrompts.systemPrompt(specialty, today)
            assertTrue("$specialty date", prompt.contains(today))
            assertTrue("$specialty offline", prompt.contains("offline"))
            assertTrue("$specialty no browsing", prompt.contains("cannot browse the web"))
            assertTrue("$specialty uncertainty", prompt.contains("unsure"))
        }
    }

    @Test
    fun codingRunsColderThanChatAndPenaltyIsMild() {
        assertTrue(
            SpecialtyPrompts.temperature(ModelSpecialty.CODING) <
                SpecialtyPrompts.temperature(ModelSpecialty.CHAT),
        )
        assertTrue(SpecialtyPrompts.REPETITION_PENALTY > 1.0f)
        assertTrue(SpecialtyPrompts.REPETITION_PENALTY <= 1.2f)
        assertTrue(SpecialtyPrompts.REPETITION_WINDOW > 0)
    }
}
