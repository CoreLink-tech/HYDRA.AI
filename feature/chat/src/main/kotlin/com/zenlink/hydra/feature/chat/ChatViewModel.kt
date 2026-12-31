package com.zenlink.hydra.feature.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zenlink.hydra.core.database.repo.ChatRepository
import com.zenlink.hydra.core.database.repo.ModelRepository
import com.zenlink.hydra.core.database.repo.SettingsRepository
import com.zenlink.hydra.core.llama.LlamaEngine
import com.zenlink.hydra.core.llama.LoadConfig
import com.zenlink.hydra.core.llama.SampleConfig
import com.zenlink.hydra.core.model.ChatMessage
import com.zenlink.hydra.core.model.ChatSummary
import com.zenlink.hydra.core.model.ChatTemplateFamily
import com.zenlink.hydra.core.model.MessageRole
import com.zenlink.hydra.core.model.MessageStatus
import com.zenlink.hydra.core.model.ModelCatalog
import com.zenlink.hydra.core.model.ModelDescriptor
import com.zenlink.hydra.core.model.ModelSpecialty
import com.zenlink.hydra.core.model.ModelState
import com.zenlink.hydra.core.model.SpecialtyPrompts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ChatUiState(
    val chatId: Long? = null,
    val messages: List<ChatMessage> = emptyList(),
    val generating: Boolean = false,
    val modelName: String? = null,
    /** Shown above the input when a reply cannot be made (no model, load failure, generation error). */
    val notice: String? = null,
)

/**
 * Drives one chat. History comes from core:database; the reply being streamed is shown live from
 * [ReplyState] and written back to the database on a throttle and when it finishes or is stopped.
 */
class ChatViewModel(
    private val chats: ChatRepository,
    private val models: ModelRepository,
    private val settings: SettingsRepository,
    private val engine: LlamaEngine,
    initialChatId: Long?,
) : ViewModel() {

    private val _state = MutableStateFlow(ChatUiState(chatId = initialChatId))
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    private var turn: Job? = null
    private var historyJob: Job? = null
    private var liveId: Long? = null
    private var liveReply: ReplyState? = null
    private var dbMessages: List<ChatMessage> = emptyList()
    private var lastPersistMs = 0L
    private val _recents = MutableStateFlow<List<ChatSummary>>(emptyList())

    /** The model actually loaded, so the turn uses its template, stops and temperature. */
    private var activeDescriptor: ModelDescriptor? = null

    init {
        initialChatId?.let { observeHistory(it) }
        viewModelScope.launch {
            settings.observe().collect { value ->
                val activeName = value.activeModelId?.let { ModelCatalog.byId(it)?.displayName }
                _state.update { it.copy(modelName = activeName) }
            }
        }
        viewModelScope.launch { chats.observeChats().collect { _recents.value = it } }
        viewModelScope.launch { resumeLastChat(initialChatId) }
        // Load and warm the model while the user is still looking at the screen, so the first
        // message does not pay for reading a ~500 MB file off flash.
        viewModelScope.launch { preloadModel() }
    }

    /** Past conversations, newest first, for the drawer. */
    val recents: StateFlow<List<ChatSummary>> get() = _recents

    /**
     * Reopens the conversation the user was last in. Without this the app always starts blank and
     * saved history looks like it was never written, even though every message is in the database.
     */
    private suspend fun resumeLastChat(initialChatId: Long?) {
        if (initialChatId != null) return
        val id = settings.observe().first().lastChatId
            ?: chats.observeChats().first().firstOrNull()?.id
            ?: return
        // Don't stomp on a chat the user already started or sent into.
        if (_state.value.chatId != null || _state.value.messages.isNotEmpty()) return
        _state.update { it.copy(chatId = id) }
        observeHistory(id)
    }

    private suspend fun preloadModel() {
        if (!ensureModelLoaded(quiet = true)) return
        engine.prime()
    }

    fun send(text: String) {
        val prompt = text.trim()
        if (!ChatTurnPolicy.canSend(prompt, _state.value.generating)) return
        turn = viewModelScope.launch { runTurn(prompt) }
    }

    /** Stops the reply in progress. The partial text is kept and marked STOPPED. */
    fun stop() {
        if (_state.value.generating) turn?.cancel()
    }

    /** Starts a fresh conversation without removing any saved messages. */
    fun startNewChat() {
        turn?.cancel()
        historyJob?.cancel()
        historyJob = null
        liveId = null
        liveReply = null
        dbMessages = emptyList()
        lastPersistMs = 0L
        _state.value = ChatUiState(modelName = _state.value.modelName)
        viewModelScope.launch { settings.setLastChatId(null) }
    }

    /** Reopens a saved conversation from the drawer. Messages are already in the database. */
    fun openChat(chatId: Long) {
        if (_state.value.chatId == chatId) return
        turn?.cancel()
        historyJob?.cancel()
        liveId = null
        liveReply = null
        dbMessages = emptyList()
        lastPersistMs = 0L
        _state.value = ChatUiState(chatId = chatId, modelName = _state.value.modelName)
        observeHistory(chatId)
        viewModelScope.launch { settings.setLastChatId(chatId) }
    }

    fun dismissNotice() = _state.update { it.copy(notice = null) }

    private fun observeHistory(chatId: Long) {
        historyJob?.cancel()
        historyJob = viewModelScope.launch {
            chats.observeMessages(chatId).collect { list ->
                dbMessages = list
                publish()
            }
        }
    }

    /** Merges the database history with the live reply so the streaming bubble updates in place. */
    private fun publish() {
        val live = liveReply
        val id = liveId
        val merged = if (live != null && id != null) {
            dbMessages.map { m -> if (m.id == id) m.copy(content = live.text, status = live.status) else m }
        } else {
            dbMessages
        }
        _state.update { it.copy(messages = merged) }
    }

    private suspend fun runTurn(prompt: String) {
        _state.update { it.copy(generating = true, notice = null) }
        var assistantId: Long? = null
        var chatIdForPersist: Long? = null
        var reply = ReplyState()
        try {
            if (!ensureModelLoaded()) return

            val chatId = _state.value.chatId ?: withContext(NonCancellable) {
                val activeId = settings.observe().first().activeModelId
                chats.createChat(activeId).also { id ->
                    _state.update { it.copy(chatId = id) }
                    observeHistory(id)
                    settings.setLastChatId(id)
                }
            }
            chatIdForPersist = chatId
            withContext(NonCancellable) {
                chats.appendMessage(chatId, MessageRole.USER, prompt, MessageStatus.COMPLETE)
                chats.autoTitleIfNew(chatId, prompt)
            }
            val newId = chats.appendMessage(chatId, MessageRole.ASSISTANT, "", MessageStatus.STREAMING)
            assistantId = newId
            liveId = newId
            liveReply = ReplyState()

            val history = chats.messagesFor(chatId)
                .filter { it.id != newId }
                // Failed and empty replies are not context: feeding them back teaches the model
                // to repeat the failure, and they are dropped from storage below as well.
                .filter { it.status != MessageStatus.FAILED && it.content.isNotBlank() }
            val descriptor = activeDescriptor
            val today = Today.formatted()
            val systemPrompt = descriptor?.systemPrompt(today)
                ?: SpecialtyPrompts.systemPrompt(ModelSpecialty.CHAT, today)
            // Cap the history: prefill cost grows with it, so an uncapped chat slows down over time.
            val fullPrompt = engine.buildPrompt(
                history = ChatPromptBudget.select(history),
                family = descriptor?.template ?: ChatTemplateFamily.QWEN2_5,
                systemPrompt = systemPrompt,
                today = today,
            )
            val mode = settings.observe().first().performanceMode
            val sample = SampleConfig(
                temperature = descriptor?.temperature ?: SpecialtyPrompts.temperature(ModelSpecialty.CHAT),
                maxNewTokens = mode.maxNewTokens,
                repetitionPenalty = SpecialtyPrompts.REPETITION_PENALTY,
                repetitionWindow = SpecialtyPrompts.REPETITION_WINDOW,
            )

            engine.generate(fullPrompt, sample, descriptor?.stopTokens ?: emptyList()).collect { event ->
                reply = ReplyAssembler.apply(reply, event)
                liveReply = reply
                publish()
                maybePersistThrottled(chatId, newId, reply)
            }
        } catch (e: CancellationException) {
            // User tapped stop. Keep what was streamed and mark it STOPPED.
            reply = reply.copy(status = MessageStatus.STOPPED, finished = true)
            throw e
        } finally {
            withContext(NonCancellable) {
                val id = assistantId
                val chatId = chatIdForPersist
                if (id != null && chatId != null) {
                    val finalReply = if (reply.finished) reply else reply.copy(status = MessageStatus.STOPPED)
                    if (finalReply.status == MessageStatus.FAILED || finalReply.text.isBlank()) {
                        // Nothing worth keeping: remove the placeholder so history has no dead rows.
                        chats.deleteMessage(id)
                    } else {
                        persist(chatId, id, finalReply)
                    }
                    if (finalReply.error != null) _state.update { it.copy(notice = finalReply.error) }
                }
                liveId = null
                liveReply = null
                _state.update { it.copy(generating = false) }
                publish()
            }
        }
    }

    /**
     * @param quiet suppresses the user-facing notices. Background preload uses this so a fresh
     *   install with no model downloaded does not open on a "pick a model" banner.
     */
    private suspend fun ensureModelLoaded(quiet: Boolean = false): Boolean {
        val s = settings.observe().first()
        val id = s.activeModelId
        val record = id?.let { models.find(it) }
        val descriptor = id?.let { ModelCatalog.byId(it) }
        val path = record?.localPath
        if (record == null || descriptor == null || record.state != ModelState.INSTALLED || path == null) {
            if (!quiet) _state.update { it.copy(notice = "No model is ready yet. Pick one in Models.") }
            return false
        }
        // Already resident and it is the model the user picked: nothing to pay for.
        if (engine.isLoaded && engine.loadedModelPath == path) {
            activeDescriptor = descriptor
            return true
        }
        val error = engine.load(
            path,
            LoadConfig(contextTokens = descriptor.contextTokens, threads = s.performanceMode.threads),
        )
        if (error != null) {
            if (!quiet) _state.update { it.copy(notice = "Could not load the model: $error") }
            return false
        }
        activeDescriptor = descriptor
        _state.update { it.copy(modelName = descriptor.displayName) }
        return true
    }

    private suspend fun maybePersistThrottled(chatId: Long, assistantId: Long, reply: ReplyState) {
        val now = System.currentTimeMillis()
        if (now - lastPersistMs < PERSIST_THROTTLE_MS) return
        lastPersistMs = now
        persist(chatId, assistantId, reply)
    }

    /** Writes text back, keeping the original createdAtMs so history order never changes. */
    private suspend fun persist(chatId: Long, assistantId: Long, reply: ReplyState) {
        val createdAt = dbMessages.firstOrNull { it.id == assistantId }?.createdAtMs
            ?: chats.messagesFor(chatId).firstOrNull { it.id == assistantId }?.createdAtMs
            ?: return
        chats.updateMessage(
            ChatMessage(assistantId, chatId, MessageRole.ASSISTANT, reply.text, reply.status, createdAt),
        )
    }

    companion object {
        const val PERSIST_THROTTLE_MS = 500L
    }
}
