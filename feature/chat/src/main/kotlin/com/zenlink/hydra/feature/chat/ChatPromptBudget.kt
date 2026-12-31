package com.zenlink.hydra.feature.chat

import com.zenlink.hydra.core.model.ChatMessage

/**
 * Keeps the prompt small enough that prefill stays fast.
 *
 * Prefill time grows with every message in the prompt, so a long-running chat would get slower and
 * slower — the opposite of "almost instantly". The newest messages are kept and older ones dropped.
 * The most recent message is never dropped, even if it alone exceeds the budget: a reply with no
 * context is still better than a reply to nothing.
 *
 * Character count is used deliberately: it needs no tokenizer, so this stays a cheap pure function
 * that runs on every turn.
 */
object ChatPromptBudget {

    /** Roughly 1500 English tokens of history; the system prompt and reply room are separate. */
    const val DEFAULT_MAX_CHARS = 6000

    /** [history] is oldest-first. Returns the newest suffix that fits [maxChars]. */
    fun select(history: List<ChatMessage>, maxChars: Int = DEFAULT_MAX_CHARS): List<ChatMessage> {
        if (history.isEmpty()) return emptyList()
        require(maxChars > 0) { "maxChars must be positive" }
        val kept = ArrayList<ChatMessage>()
        var used = 0
        for (index in history.indices.reversed()) {
            val message = history[index]
            val cost = message.content.length
            // Always keep at least the newest message, however big it is.
            if (kept.isNotEmpty() && used + cost > maxChars) break
            kept += message
            used += cost
        }
        kept.reverse()
        return kept
    }
}
