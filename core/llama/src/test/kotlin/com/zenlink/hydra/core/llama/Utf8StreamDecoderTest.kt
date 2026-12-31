package com.zenlink.hydra.core.llama

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * llama.cpp can end a token in the middle of a multi-byte character. Decoding each chunk alone
 * would turn those halves into U+FFFD, so the decoder has to hold a partial sequence back.
 */
class Utf8StreamDecoderTest {

    private val ESCAPED_REPLACEMENT = "\uFFFD"

    private fun bytesOf(text: String) = text.toByteArray(Charsets.UTF_8)

    private fun feedAll(decoder: Utf8StreamDecoder, chunks: List<ByteArray>): String {
        val out = StringBuilder()
        chunks.forEach { out.append(decoder.feed(it)) }
        out.append(decoder.flush())
        return out.toString()
    }

    @Test
    fun asciiPassesStraightThrough() {
        val decoder = Utf8StreamDecoder()
        assertEquals("hello", feedAll(decoder, listOf(bytesOf("hello"))))
    }

    /** The reported risk: an emoji split across two tokens must arrive as one character. */
    @Test
    fun emojiSplitAcrossTwoTokensIsReassembled() {
        val emoji = bytesOf("🙂") // F0 9F 99 82
        assertEquals(4, emoji.size)
        val decoder = Utf8StreamDecoder()
        assertEquals("", decoder.feed(emoji.copyOfRange(0, 2)))
        assertEquals("🙂", decoder.feed(emoji.copyOfRange(2, 4)))
        assertEquals("", decoder.flush())
    }

    @Test
    fun twoByteAccentSplitInHalfIsReassembled() {
        val accent = bytesOf("é") // C3 A9
        val decoder = Utf8StreamDecoder()
        assertEquals("", decoder.feed(accent.copyOfRange(0, 1)))
        assertEquals("é", decoder.feed(accent.copyOfRange(1, 2)))
    }

    @Test
    fun threeByteCharacterFedOneByteAtATime() {
        val cjk = bytesOf("中") // E4 B8 AD
        val decoder = Utf8StreamDecoder()
        val out = StringBuilder()
        cjk.forEach { out.append(decoder.feed(byteArrayOf(it))) }
        out.append(decoder.flush())
        assertEquals("中", out.toString())
    }

    @Test
    fun everyByteSeparatelyStillRebuildsTheWholeReply() {
        val reply = "Hi 你好, I found 3 errors 🙂🚀 in your Kotlin file — want me to fix them?"
        val raw = bytesOf(reply)
        val decoder = Utf8StreamDecoder()
        val out = StringBuilder()
        raw.forEach { out.append(decoder.feed(byteArrayOf(it))) }
        out.append(decoder.flush())
        assertEquals(reply, out.toString())
    }

    @Test
    fun noReplacementCharactersEverAppearForValidInput() {
        val reply = "Ünïcödé ✓ 日本語 🙂 emoji"
        val raw = bytesOf(reply)
        for (chunkSize in 1..7) {
            val decoder = Utf8StreamDecoder()
            val chunks = raw.toList().chunked(chunkSize).map { it.toByteArray() }
            val out = feedAll(decoder, chunks)
            assertEquals("chunk=$chunkSize", reply, out)
            assertTrue("chunk=$chunkSize produced U+FFFD", !out.contains(ESCAPED_REPLACEMENT))
        }
    }

    @Test
    fun inputLargerThanTheBufferIsNotTruncated() {
        val reply = "🙂".repeat(500) + " tail"
        val decoder = Utf8StreamDecoder(capacity = 16)
        assertEquals(reply, feedAll(decoder, listOf(bytesOf(reply))))
    }

    @Test
    fun truncatedSequenceAtTheEndBecomesReplacementNotSilentLoss() {
        val decoder = Utf8StreamDecoder()
        assertEquals("", decoder.feed(byteArrayOf(0xF0.toByte(), 0x9F.toByte())))
        val tail = decoder.flush()
        assertEquals(1, tail.length)
        assertEquals('\uFFFD', tail[0])
    }

    @Test
    fun invalidBytesBecomeReplacementsInsteadOfThrowing() {
        val decoder = Utf8StreamDecoder()
        val out = decoder.feed(byteArrayOf('a'.code.toByte(), 0xFF.toByte(), 'b'.code.toByte())) + decoder.flush()
        assertEquals(3, out.length)
        assertEquals('a', out[0])
        assertEquals('\uFFFD', out[1])
        assertEquals('b', out[2])
    }

    @Test
    fun offsetAndLengthAreHonoured() {
        val decoder = Utf8StreamDecoder()
        val padded = byteArrayOf(0, 0) + bytesOf("ok") + byteArrayOf(0, 0)
        assertEquals("ok", decoder.feed(padded, offset = 2, length = 2) + decoder.flush())
    }

    @Test
    fun decoderCanBeReusedAfterFlush() {
        val decoder = Utf8StreamDecoder()
        val emoji = bytesOf("🙂")
        assertEquals("🙂", feedAll(decoder, listOf(emoji.copyOfRange(0, 2), emoji.copyOfRange(2, 4))))
        assertEquals("🙂", feedAll(decoder, listOf(emoji.copyOfRange(0, 1), emoji.copyOfRange(1, 4))))
    }

    @Test
    fun emptyFeedsAreHarmless() {
        val decoder = Utf8StreamDecoder()
        assertEquals("", decoder.feed(ByteArray(0)))
        assertEquals("", decoder.feed(byteArrayOf(1, 2, 3), offset = 1, length = 0))
    }
}
