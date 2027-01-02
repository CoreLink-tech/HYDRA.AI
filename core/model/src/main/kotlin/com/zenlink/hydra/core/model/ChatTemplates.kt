package com.zenlink.hydra.core.model

/**
 * Prompt rendering per model family.
 *
 * Each GGUF ships its own Jinja `tokenizer.chat_template`. llama.cpp's `llama_chat_apply_template`
 * is documented as *not* a Jinja parser — it only matches a fixed list of known templates — and
 * these templates use macros, vision branches and metadata blocks it cannot be relied on to
 * render. So the no-thinking, no-tools path of each stored template is reproduced here, exactly,
 * and covered by tests. The templates were read out of the GGUF metadata itself, not guessed.
 *
 * Thinking is deliberately off for Qwen3.5 and SmolLM3: on a phone the reasoning block costs
 * seconds of latency and battery before any answer appears. Both templates express "off" by
 * pre-filling an empty think block, which is what these renderers emit.
 */
enum class ChatTemplateFamily {
    /** Qwen3.5: ChatML plus an empty think block to disable reasoning. No BOS. */
    QWEN3_5,

    /** Qwen2.5 / Qwen2.5-Coder: plain ChatML. No BOS (GGUF sets add_bos_token=false). */
    QWEN2_5,

    /** LFM2.5: ChatML preceded by <|startoftext|> (GGUF sets add_bos_token=true). */
    LFM2,

    /** SmolLM3: ChatML with a metadata header, /no_think mode and empty think blocks. */
    SMOLLM3,

    /** Phi-3.5: <|system|> / <|user|> / <|assistant|> turns closed by <|end|>. Not ChatML. */
    PHI3,
}

object ChatTemplates {

    /**
     * Stop strings per family. The engine also stops on the vocab's end-of-generation token, but
     * that is not enough: Phi-3.5 ends a turn with `<|end|>`, which is *not* its EOS token, so
     * without this the model runs straight into the next turn.
     */
    fun stopTokens(family: ChatTemplateFamily): List<String> = when (family) {
        ChatTemplateFamily.QWEN3_5, ChatTemplateFamily.QWEN2_5 ->
            listOf("<|im_end|>", "<|im_start|>", "<|endoftext|>")

        ChatTemplateFamily.LFM2 ->
            listOf("<|im_end|>", "<|im_start|>", "<|endoftext|>")

        ChatTemplateFamily.SMOLLM3 ->
            listOf("<|im_end|>", "<|im_start|>", "<|end_of_text|>")

        ChatTemplateFamily.PHI3 ->
            listOf("<|end|>", "<|endoftext|>", "<|user|>", "<|assistant|>", "<|system|>")
    }

    /**
     * @param today formatted like "01 January 2027"; SmolLM3's own template injects the date, and
     *   the other system prompts include it too so the model does not invent one.
     */
    fun render(
        family: ChatTemplateFamily,
        systemPrompt: String,
        history: List<ChatMessage>,
        today: String,
    ): String = buildString {
        when (family) {
            ChatTemplateFamily.QWEN3_5 -> {
                chatMl(systemPrompt, history)
                append("<|im_start|>assistant\n")
                // Empty think block: this is how the stored template disables reasoning.
                append("<think>\n\n</think>\n\n")
            }

            ChatTemplateFamily.QWEN2_5 -> {
                chatMl(systemPrompt, history)
                append("<|im_start|>assistant\n")
            }

            ChatTemplateFamily.LFM2 -> {
                append("<|startoftext|>")
                chatMl(systemPrompt, history)
                append("<|im_start|>assistant\n")
            }

            ChatTemplateFamily.SMOLLM3 -> {
                append("<|im_start|>system\n")
                append("## Metadata\n\n")
                append("Knowledge Cutoff Date: June 2025\n")
                append("Today Date: ").append(today).append('\n')
                append("Reasoning Mode: /no_think\n\n")
                append("## Custom Instructions\n\n")
                append(systemPrompt).append("\n\n")
                append("<|im_end|>\n")
                history.forEach { message ->
                    when (message.role) {
                        MessageRole.USER -> {
                            append("<|im_start|>user\n").append(message.content).append("<|im_end|>\n")
                        }

                        MessageRole.ASSISTANT -> {
                            append("<|im_start|>assistant\n")
                            append("<think>\n\n</think>\n")
                            append(message.content.trimStart('\n')).append("<|im_end|>\n")
                        }
                    }
                }
                append("<|im_start|>assistant\n")
                append("<think>\n\n</think>\n")
            }

            ChatTemplateFamily.PHI3 -> {
                if (systemPrompt.isNotBlank()) {
                    append("<|system|>\n").append(systemPrompt).append("<|end|>\n")
                }
                history.forEach { message ->
                    when (message.role) {
                        MessageRole.USER -> append("<|user|>\n")
                        MessageRole.ASSISTANT -> append("<|assistant|>\n")
                    }
                    append(message.content).append("<|end|>\n")
                }
                append("<|assistant|>\n")
            }
        }
    }

    private fun StringBuilder.chatMl(systemPrompt: String, history: List<ChatMessage>) {
        if (systemPrompt.isNotBlank()) {
            append("<|im_start|>system\n").append(systemPrompt).append("<|im_end|>\n")
        }
        history.forEach { message ->
            val role = if (message.role == MessageRole.USER) "user" else "assistant"
            append("<|im_start|>").append(role).append('\n')
            append(message.content).append("<|im_end|>\n")
        }
    }
}
