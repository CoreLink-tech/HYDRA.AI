package com.zenlink.hydra.core.llama

/**
 * Turns a stream of UTF-8 byte chunks into text.
 *
 * llama.cpp emits one token at a time, and a multi-byte character (emoji, CJK, accents) routinely
 * arrives split across two tokens. Decoding each chunk on its own would replace the two halves with
 * U+FFFD, so a trailing incomplete sequence is held back until the rest of it shows up.
 *
 * Written without java.nio.charset.CharsetDecoder: Android's CharsetDecoder has no
 * onMalformedAction/onUnmappableAction, so a CharsetDecoder-based version would not even compile on
 * device. This scans sequence boundaries itself and hands whole sequences to String(byte[], UTF_8),
 * which replaces genuinely invalid bytes. Same behaviour on Android and on the JVM, so the unit
 * tests describe what ships.
 *
 * Not thread-safe: one decoder per generation.
 */
class Utf8StreamDecoder(capacity: Int = DEFAULT_CAPACITY) {

    private var bytes: ByteArray = ByteArray(capacity.coerceAtLeast(MIN_CAPACITY))
    private var size = 0

    /** Appends [length] bytes from [offset] and returns the text whose code points are complete. */
    fun feed(input: ByteArray, offset: Int = 0, length: Int = input.size - offset): String {
        require(offset >= 0 && length >= 0 && offset + length <= input.size) { "slice out of range" }
        if (length == 0) return ""
        if (length > MAX_SLICE) {
            // Bound memory: decode in slices. At most 3 bytes carry over between them.
            val out = StringBuilder()
            var from = offset
            var left = length
            while (left > 0) {
                val chunk = minOf(left, MAX_SLICE)
                out.append(feed(input, from, chunk))
                from += chunk
                left -= chunk
            }
            return out.toString()
        }
        ensureRoom(length)
        input.copyInto(bytes, size, offset, offset + length)
        size += length

        val complete = completePrefixLength()
        if (complete == 0) return ""
        val text = String(bytes, 0, complete, Charsets.UTF_8)
        val remaining = size - complete
        bytes.copyInto(bytes, 0, complete, size)
        size = remaining
        return text
    }

    /** Emits whatever is left. A truncated final sequence becomes U+FFFD instead of vanishing. */
    fun flush(): String {
        if (size == 0) return ""
        val text = String(bytes, 0, size, Charsets.UTF_8)
        size = 0
        return text
    }

    /** Length of the prefix made of complete sequences; anything unfinished stays buffered. */
    private fun completePrefixLength(): Int {
        var i = 0
        while (i < size) {
            val len = sequenceLength(bytes[i].toInt() and 0xFF)
            if (len == 0) {
                // Stray continuation byte or invalid lead: let the decoder replace it.
                i += 1
                continue
            }
            if (i + len > size) {
                // Truncated at the end. A valid tail is at most 3 bytes; anything longer is
                // garbage, so decode it as-is rather than buffering forever.
                return if (size - i > MAX_PARTIAL) size else i
            }
            i += len
        }
        return i
    }

    private fun sequenceLength(firstByte: Int): Int = when {
        firstByte and 0x80 == 0 -> 1
        firstByte and 0xE0 == 0xC0 -> 2
        firstByte and 0xF0 == 0xE0 -> 3
        firstByte and 0xF8 == 0xF0 -> 4
        else -> 0
    }

    private fun ensureRoom(extra: Int) {
        val needed = size + extra
        if (needed <= bytes.size) return
        var capacity = bytes.size
        while (capacity < needed) capacity *= 2
        val grown = ByteArray(capacity.coerceAtMost(MAX_BUFFER))
        bytes.copyInto(grown, 0, 0, size)
        bytes = grown
    }

    private companion object {
        const val MIN_CAPACITY = 16
        const val DEFAULT_CAPACITY = 4096

        /** A complete code point is at most 4 bytes, so an unfinished tail is at most 3. */
        const val MAX_PARTIAL = 3
        const val MAX_SLICE = 1 shl 16
        const val MAX_BUFFER = 1 shl 20
    }
}
