package com.zenlink.hydra.core.llama

import com.zenlink.hydra.core.model.ChatMessage
import com.zenlink.hydra.core.model.ChatTemplateFamily
import com.zenlink.hydra.core.model.ChatTemplates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Settings for one load. Derived from the device profile and the chosen performance mode. */
data class LoadConfig(
    val contextTokens: Int = 4096,
    val threads: Int = 4,
    val batchTokens: Int = 512,
)

data class SampleConfig(
    val temperature: Float = 0.7f,
    val topP: Float = 0.9f,
    val topK: Int = 40,
    val maxNewTokens: Int = 768,
    val seed: Int = 0,
    /** Mild repeat penalty: small models otherwise loop. 1.0 disables it. */
    val repetitionPenalty: Float = 1.1f,
    /** How many recent tokens the penalty considers. */
    val repetitionWindow: Int = 64,
)

/** Streamed output from one generation. Exactly one [Done] or [Failed] ends the flow. */
sealed interface GenerationEvent {
    data class Token(val text: String) : GenerationEvent
    data class Done(val reason: StopReason) : GenerationEvent
    data class Failed(val message: String) : GenerationEvent
}

enum class StopReason { END, LENGTH, CANCELLED }

/** Coroutine facade over the native engine. One generation at a time, serialised by a mutex. */
class LlamaEngine(
    private val bridge: NativeGateway = JniGateway,
) {
    private val lock = Mutex()

    @Volatile
    var isLoaded: Boolean = false
        private set

    /**
     * Which model file is resident. Without this, `isLoaded` alone would let a model switch keep
     * answering from the previously loaded model.
     */
    @Volatile
    var loadedModelPath: String? = null
        private set

    /** Returns null on success, otherwise a message suitable for showing the user. */
    suspend fun load(path: String, config: LoadConfig = LoadConfig()): String? =
        withContext(Dispatchers.Default) {
            lock.withLock {
                val error = bridge.load(path, config)
                isLoaded = error.isEmpty()
                loadedModelPath = if (error.isEmpty()) path else null
                error.ifEmpty { null }
            }
        }

    suspend fun unload() = withContext(Dispatchers.Default) {
        lock.withLock {
            bridge.release()
            isLoaded = false
            loadedModelPath = null
        }
    }

    /**
     * Runs a throwaway generation so the first real reply does not pay for paging the weights in and
     * spinning up the thread pool. Cheap: it stops as soon as the first token is sampled.
     */
    suspend fun prime() = withContext(Dispatchers.Default) {
        lock.withLock {
            if (!isLoaded) return@withLock
            runCatching { bridge.generate("Hi", SampleConfig(maxNewTokens = 4)) { false } }
        }
    }

    /**
     * Renders the prompt with the model's own template family. Using ChatML for everything was
     * wrong: Phi-3.5 uses `<|system|>` / `<|user|>` / `<|assistant|>` turns closed by `<|end|>`.
     */
    fun buildPrompt(
        history: List<ChatMessage>,
        family: ChatTemplateFamily,
        systemPrompt: String,
        today: String,
    ): String = ChatTemplates.render(family, systemPrompt, history, today)

    /**
     * Streams tokens for [prompt]. If the collector stops early, the native cancel flag is set
     * so generation ends after the current token.
     */
    fun generate(
        prompt: String,
        config: SampleConfig = SampleConfig(),
        stopTokens: List<String> = emptyList(),
    ): Flow<GenerationEvent> =
        channelFlow {
            val worker = launch(Dispatchers.Default) {
                lock.withLock {
                    if (!isLoaded) {
                        trySend(GenerationEvent.Failed("model not loaded"))
                        return@withLock
                    }
                    // Native hands over raw bytes; a character may straddle two tokens, so decode
                    // incrementally and only emit characters that are complete.
                    val decoder = Utf8StreamDecoder()
                    val matcher = StopTokenMatcher(stopTokens)
                    var hitStop = false
                    val reason = bridge.generate(prompt, config) tokenSink@{ bytes ->
                        val text = decoder.feed(bytes)
                        if (text.isEmpty()) return@tokenSink true
                        val chunk = matcher.feed(text)
                        if (chunk.emit.isNotEmpty() && !trySend(GenerationEvent.Token(chunk.emit)).isSuccess) {
                            return@tokenSink false
                        }
                        if (chunk.stopped) {
                            hitStop = true
                            return@tokenSink false
                        }
                        true
                    }
                    if (!hitStop) {
                        val tail = matcher.feed(decoder.flush())
                        if (tail.emit.isNotEmpty()) trySend(GenerationEvent.Token(tail.emit))
                        val rest = matcher.flush()
                        if (rest.isNotEmpty()) trySend(GenerationEvent.Token(rest))
                    }
                    val event = when {
                        // A stop string ended the turn: that is a normal finish, not a cancel.
                        hitStop -> GenerationEvent.Done(StopReason.END)
                        reason == "end" -> GenerationEvent.Done(StopReason.END)
                        reason == "length" -> GenerationEvent.Done(StopReason.LENGTH)
                        reason == "cancelled" -> GenerationEvent.Done(StopReason.CANCELLED)
                        else -> GenerationEvent.Failed(reason)
                    }
                    trySend(event)
                }
            }
            try {
                worker.join()
            } finally {
                if (worker.isActive) bridge.cancel()
            }
        }.buffer(Channel.UNLIMITED)
}

/** Seam for tests: production uses [JniGateway], unit tests use a fake. */
interface NativeGateway {
    fun load(path: String, config: LoadConfig): String
    /** Delivers raw UTF-8 pieces; a code point may be split across two calls. */
    fun generate(prompt: String, config: SampleConfig, onToken: (ByteArray) -> Boolean): String
    fun cancel()
    fun release()
}

internal object JniGateway : NativeGateway {
    override fun load(path: String, config: LoadConfig): String =
        NativeBridge.nativeLoad(path, config.contextTokens, config.threads, config.batchTokens)

    override fun generate(prompt: String, config: SampleConfig, onToken: (ByteArray) -> Boolean): String =
        NativeBridge.nativeGenerate(
            prompt, config.temperature, config.topP, config.topK, config.maxNewTokens, config.seed,
            config.repetitionPenalty, config.repetitionWindow,
            TokenSink { onToken(it) },
        )

    override fun cancel() = NativeBridge.nativeCancel()

    override fun release() = NativeBridge.nativeRelease()
}
