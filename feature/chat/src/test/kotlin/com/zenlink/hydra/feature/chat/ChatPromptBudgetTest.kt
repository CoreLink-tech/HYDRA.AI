package com.zenlink.hydra.feature.chat

import com.zenlink.hydra.core.model.ChatMessage
import com.zenlink.hydra.core.model.MessageRole
import com.zenlink.hydra.core.model.MessageStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatPromptBudgetTest {

    private fun msg(id: Long, content: String, role: MessageRole = MessageRole.USER) =
        ChatMessage(id, 1L, role, content, MessageStatus.COMPLETE, id)

    @Test
    fun emptyHistoryStaysEmpty() {
        assertEquals(emptyList<ChatMessage>(), ChatPromptBudget.select(emptyList()))
    }

    @Test
    fun everythingIsKeptWhenItFits() {
        val history = listOf(msg(1, "hi"), msg(2, "hello there", MessageRole.ASSISTANT), msg(3, "again"))
        val kept = ChatPromptBudget.select(history, maxChars = 1000)
        assertEquals(3, kept.size)
        assertSame(history[0], kept[0])
    }

    /** The point of the budget: newest turns survive, oldest ones are dropped. */
    @Test
    fun oldestMessagesAreDroppedFirst() {
        val history = (1..50).map { msg(it.toLong(), "message number $it with some padding text") }
        val kept = ChatPromptBudget.select(history, maxChars = 200)
        assertTrue("expected fewer messages than the input", kept.size < history.size)
        assertSame(history.last(), kept.last())
        // What survives is a contiguous newest suffix, in order.
        val expectedTail = history.takeLast(kept.size)
        assertEquals(expectedTail, kept)
    }

    @Test
    fun theNewestMessageIsNeverDroppedEvenWhenOversized() {
        val huge = msg(9, "x".repeat(50_000))
        val history = listOf(msg(1, "old"), huge)
        val kept = ChatPromptBudget.select(history, maxChars = 10)
        assertEquals(1, kept.size)
        assertSame(huge, kept[0])
    }

    @Test
    fun assistantTurnsCountTowardTheBudget() {
        val history = listOf(
            msg(1, "a".repeat(400), MessageRole.ASSISTANT),
            msg(2, "b".repeat(400), MessageRole.ASSISTANT),
            msg(3, "short"),
        )
        // 5 + 400 fits inside 500, the third 400-char turn does not: assistant content is counted
        // exactly like user content, so long replies shrink the window just like long questions do.
        val kept = ChatPromptBudget.select(history, maxChars = 500)
        assertEquals(listOf(2L, 3L), kept.map { it.id })
    }

    @Test
    fun aSingleOversizedAssistantTurnLeavesOnlyTheNewestMessage() {
        val history = listOf(
            msg(1, "old question"),
            msg(2, "b".repeat(900), MessageRole.ASSISTANT),
        )
        val kept = ChatPromptBudget.select(history, maxChars = 100)
        assertEquals(listOf(2L), kept.map { it.id })
    }

    @Test
    fun resultIsAlwaysChronological() {
        val history = (1..30).map { msg(it.toLong(), "t".repeat(100)) }
        val kept = ChatPromptBudget.select(history, maxChars = 350)
        assertEquals(kept.map { it.id }, kept.map { it.id }.sorted())
    }

    @Test
    fun nonPositiveBudgetIsRejected() {
        var threw = false
        try {
            ChatPromptBudget.select(listOf(msg(1, "hi")), maxChars = 0)
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
    }
}
