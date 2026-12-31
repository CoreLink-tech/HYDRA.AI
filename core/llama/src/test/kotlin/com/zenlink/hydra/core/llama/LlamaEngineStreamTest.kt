package com.zenlink.hydra.core.llama

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Proves the engine reassembles byte chunks that split a character, before the UI ever sees them. */
class LlamaEngineStreamTest {

    private class FakeGateway(
        private val chunks: List<ByteArray>,
        private val stopReason: String = "end",
    ) : NativeGateway {
        var sawChunkCount = 0
            private set

        override fun load(path: String, config: LoadConfig): String = ""

        override fun generate(
            prompt: String,
            config: SampleConfig,
            onToken: (ByteArray) -> Boolean,
        ): String {
            for (chunk in chunks) {
                sawChunkCount++
                if (!onToken(chunk)) return "cancelled"
            }
            return stopReason
        }

        override fun cancel() = Unit
        override fun release() = Unit
    }

    private suspend fun loaded(engine: LlamaEngine) = engine.load("/dev/null", LoadConfig())

    @Test
    fun emojiSplitAcrossTokensStreamsAsOneCharacter() = runTest {
        val emoji = "🙂".toByteArray()
        val gateway = FakeGateway(
            listOf("hi ".toByteArray(), emoji.copyOfRange(0, 2), emoji.copyOfRange(2, 4)),
        )
        val engine = LlamaEngine(gateway)
        assertEquals(null, loaded(engine))

        val events = engine.generate("p", SampleConfig()).toList()
        val text = events.filterIsInstance<GenerationEvent.Token>().joinToString("") { it.text }

        assertEquals("hi 🙂", text)
        assertTrue("no replacement characters expected", !text.contains('\uFFFD'))
        assertEquals(GenerationEvent.Done(StopReason.END), events.last())
    }

    @Test
    fun everyByteAsItsOwnChunkStillProducesTheFullReply() = runTest {
        val reply = "Ünïcödé 日本語 🙂 done"
        val gateway = FakeGateway(reply.toByteArray().map { byteArrayOf(it) })
        val engine = LlamaEngine(gateway)
        loaded(engine)

        val events = engine.generate("p", SampleConfig()).toList()
        val text = events.filterIsInstance<GenerationEvent.Token>().joinToString("") { it.text }

        assertEquals(reply, text)
    }

    @Test
    fun lengthStopIsReportedAfterTheTerminalEvent() = runTest {
        val gateway = FakeGateway(listOf("ok".toByteArray()), stopReason = "length")
        val engine = LlamaEngine(gateway)
        loaded(engine)

        val events = engine.generate("p", SampleConfig()).toList()
        assertEquals(GenerationEvent.Done(StopReason.LENGTH), events.last())
    }

    @Test
    fun unknownNativeReasonBecomesAFailureEvent() = runTest {
        val gateway = FakeGateway(emptyList(), stopReason = "decode failed")
        val engine = LlamaEngine(gateway)
        loaded(engine)

        val events = engine.generate("p", SampleConfig()).toList()
        assertEquals(GenerationEvent.Failed("decode failed"), events.last())
    }
}
