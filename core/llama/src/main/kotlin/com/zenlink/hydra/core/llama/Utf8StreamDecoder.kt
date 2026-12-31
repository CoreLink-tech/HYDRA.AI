package com.zenlink.hydra.core.llama

import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/**
 * Turns a stream of UTF-8 byte chunks into text.
 *
 * llama.cpp emits one token at a time, and a multi-byte character (emoji, CJK, accents) routinely
 * arrives split across two tokens. Decoding each chunk on its own would replace the two halves with
 * U+FFFD, so any trailing incomplete sequence is held back until the rest of it shows up.
 *
 * Not thread-safe: one decoder per generation, fed from the generation thread only.
 */
class Utf8StreamDecoder(capacity: Int = DEFAULT_CAPACITY) {

    private val decoder = StandardCharsets.UTF_8.newDecoder()
        .onMalformedAction(CodingErrorAction.REPLACE)
        .onUnmappableAction(CodingErrorAction.REPLACE)

    private val buffer: ByteBuffer = ByteBuffer.allocate(capacity.coerceAtLeast(MIN_CAPACITY))

    /** Appends [length] bytes starting at [offset] and returns the text that is now complete. */
    fun feed(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size - offset): String {
        require(offset >= 0 && length >= 0 && offset + length <= bytes.size) { "slice out of range" }
        val out = StringBuilder()
        var cursor = offset
        var remaining = length
        while (remaining > 0) {
            var space = buffer.remaining()
            if (space == 0) {
                out.append(drain(endOfInput = false))
                space = buffer.remaining()
                // A valid incomplete tail is at most 3 bytes and invalid bytes are replaced, so a
                // full buffer after draining means something impossible. Throw rather than spin:
                // the JNI sink turns that into a clean end-of-generation, not a frozen UI.
                check(space > 0) { "utf-8 decoder made no progress" }
            }
            val chunk = minOf(remaining, space)
            buffer.put(bytes, cursor, chunk)
            cursor += chunk
            remaining -= chunk
            // Drain on every chunk so text reaches the UI token by token, not once a buffer fills.
            out.append(drain(endOfInput = false))
        }
        return out.toString()
    }

    /** Emits whatever is left. A truncated final sequence becomes U+FFFD instead of vanishing. */
    fun flush(): String {
        val out = drain(endOfInput = true)
        decoder.reset()
        buffer.clear()
        return out
    }

    /** Decodes everything decodable, leaving a trailing partial sequence in the buffer. */
    private fun drain(endOfInput: Boolean): String {
        buffer.flip()
        if (!buffer.hasRemaining()) {
            buffer.compact()
            return ""
        }
        val chars: CharBuffer = CharBuffer.allocate(buffer.remaining())
        decoder.decode(buffer, chars, endOfInput)
        buffer.compact()
        chars.flip()
        return chars.toString()
    }

    private companion object {
        /** A UTF-8 sequence is at most 4 bytes, so anything above this is headroom, not a limit. */
        const val MIN_CAPACITY = 16
        const val DEFAULT_CAPACITY = 4096
    }
}
