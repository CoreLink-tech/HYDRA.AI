package com.zenlink.hydra.core.llama

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StopTokenMatcherTest {

    private fun run(stops: List<String>, chunks: List<String>): Pair<String, Boolean> {
        val matcher = StopTokenMatcher(stops)
        val out = StringBuilder()
        var stopped = false
        for (chunk in chunks) {
            val result = matcher.feed(chunk)
            out.append(result.emit)
            if (result.stopped) {
                stopped = true
                break
            }
        }
        if (!stopped) out.append(matcher.flush())
        return out.toString() to stopped
    }

    @Test
    fun plainTextPassesThrough() {
        val (text, stopped) = run(listOf("<|end|>"), listOf("Hello", " there"))
        assertEquals("Hello there", text)
        assertFalse(stopped)
    }

    @Test
    fun stopStringCutsTheReplyAndIsNotEmitted() {
        val (text, stopped) = run(listOf("<|end|>"), listOf("Answer<|end|><|user|>next"))
        assertEquals("Answer", text)
        assertTrue(stopped)
    }

    /** A stop can straddle two chunks; no part of it may reach the UI. */
    @Test
    fun stopSplitAcrossChunksIsStillCaught() {
        val (text, stopped) = run(listOf("<|end|>"), listOf("Answer<|en", "d|>trailing"))
        assertEquals("Answer", text)
        assertTrue(stopped)
    }

    @Test
    fun stopSplitOneCharacterAtATime() {
        val stop = "<|im_end|>"
        val chunks = "Answer".map { it.toString() } + stop.map { it.toString() } + listOf("junk")
        val (text, stopped) = run(listOf(stop), chunks)
        assertEquals("Answer", text)
        assertTrue(stopped)
    }

    @Test
    fun earliestStopWins() {
        val (text, stopped) = run(listOf("<|user|>", "<|end|>"), listOf("A<|end|>B<|user|>C"))
        assertEquals("A", text)
        assertTrue(stopped)
    }

    @Test
    fun aPrefixThatNeverCompletesIsEventuallyEmitted() {
        val (text, stopped) = run(listOf("<|end|>"), listOf("cost is <|en", "ough"))
        assertEquals("cost is <|enough", text)
        assertFalse(stopped)
    }

    @Test
    fun trailingPartialPrefixIsFlushedAsText() {
        val matcher = StopTokenMatcher(listOf("<|end|>"))
        val first = matcher.feed("value <|en")
        assertEquals("value ", first.emit)
        assertFalse(first.stopped)
        assertEquals("<|en", matcher.flush())
    }

    @Test
    fun noStopsConfiguredIsAPassThrough() {
        val (text, stopped) = run(emptyList(), listOf("a<|end|>b"))
        assertEquals("a<|end|>b", text)
        assertFalse(stopped)
    }

    @Test
    fun feedingAfterStopEmitsNothing() {
        val matcher = StopTokenMatcher(listOf("<|end|>"))
        assertTrue(matcher.feed("x<|end|>").stopped)
        val after = matcher.feed("more")
        assertEquals("", after.emit)
        assertTrue(after.stopped)
        assertEquals("", matcher.flush())
    }

    @Test
    fun phiStopsAtEndOfTurn() {
        val stops = listOf("<|end|>", "<|endoftext|>", "<|user|>", "<|assistant|>", "<|system|>")
        val (text, stopped) = run(stops, listOf("Paris is the capital.<|end|>\n<|user|>\n"))
        assertEquals("Paris is the capital.", text)
        assertTrue(stopped)
    }

    @Test
    fun emptyStopStringsAreIgnored() {
        val (text, stopped) = run(listOf("", "<|end|>"), listOf("ok<|end|>"))
        assertEquals("ok", text)
        assertTrue(stopped)
    }
}
