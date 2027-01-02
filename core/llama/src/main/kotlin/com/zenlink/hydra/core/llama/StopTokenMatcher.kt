package com.zenlink.hydra.core.llama

/**
 * Watches streamed text for stop strings and cuts the reply at the first one.
 *
 * The native loop already stops on the vocabulary's end-of-generation token, but that is not
 * enough for every family: Phi-3.5 closes a turn with `<|end|>`, which is not its EOS token, so
 * without this the model runs on into an invented next turn.
 *
 * A stop string can arrive split across chunks, so a tail that could still become one is held
 * back until it either completes or is ruled out. Nothing that is part of a stop string is ever
 * emitted to the UI.
 */
class StopTokenMatcher(stopTokens: List<String>) {

    private val stops: List<String> = stopTokens.filter { it.isNotEmpty() }
    private val maxStopLength: Int = stops.maxOfOrNull { it.length } ?: 0
    private val pending = StringBuilder()
    private var stopped = false

    data class Chunk(val emit: String, val stopped: Boolean)

    fun feed(piece: String): Chunk {
        if (stopped) return Chunk("", true)
        pending.append(piece)

        var cut = -1
        for (stop in stops) {
            val at = pending.indexOf(stop)
            if (at >= 0 && (cut < 0 || at < cut)) cut = at
        }
        if (cut >= 0) {
            val emit = pending.substring(0, cut)
            pending.setLength(0)
            stopped = true
            return Chunk(emit, true)
        }

        val hold = heldBackLength()
        val emitLength = pending.length - hold
        val emit = pending.substring(0, emitLength)
        pending.delete(0, emitLength)
        return Chunk(emit, false)
    }

    /** Whatever is left when generation ends normally; a partial stop prefix is still real text. */
    fun flush(): String {
        val rest = pending.toString()
        pending.setLength(0)
        return rest
    }

    /** Longest suffix of the buffer that is a proper prefix of some stop string. */
    private fun heldBackLength(): Int {
        val limit = minOf(maxStopLength - 1, pending.length)
        for (length in limit downTo 1) {
            val start = pending.length - length
            var matches = false
            for (stop in stops) {
                if (stop.length > length && stop.regionMatches(0, pending, start, length)) {
                    matches = true
                    break
                }
            }
            if (matches) return length
        }
        return 0
    }
}
