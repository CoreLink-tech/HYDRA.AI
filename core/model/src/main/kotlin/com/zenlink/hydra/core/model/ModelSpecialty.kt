package com.zenlink.hydra.core.model

/**
 * What a model is for. Shown in the picker so the choice is about the job, not the parameter count.
 *
 * "Research" means working with text the user supplies and explaining it. Every model here runs
 * fully offline: none of them can search the web or know current events, and the system prompts
 * say so explicitly so the model does not imply otherwise.
 */
enum class ModelSpecialty(val label: String, val blurb: String) {
    SIMPLE_CHAT("Simple chat", "Quick everyday questions on any phone"),
    CHAT("Chat", "Everyday conversation, writing and planning"),
    CODING("Coding", "Code, debugging and explanations of code"),
    RESEARCH_STUDY("Research and study", "Explains topics and works through material you paste in"),
    RESEARCH_LONG_DOCS("Research and long documents", "Summarises and questions long text you provide"),
}

/**
 * Per-specialty behaviour. Coding runs cold so answers stay deterministic; chat runs warmer.
 * Every prompt states the offline limit and tells the model to admit uncertainty rather than
 * invent facts, which small models otherwise do confidently.
 */
object SpecialtyPrompts {

    fun temperature(specialty: ModelSpecialty): Float = when (specialty) {
        ModelSpecialty.CODING -> 0.2f
        ModelSpecialty.RESEARCH_LONG_DOCS -> 0.3f
        ModelSpecialty.RESEARCH_STUDY -> 0.4f
        ModelSpecialty.CHAT, ModelSpecialty.SIMPLE_CHAT -> 0.7f
    }

    /** Mild repetition penalty: enough to stop small models looping, not enough to distort prose. */
    const val REPETITION_PENALTY = 1.1f

    /** Tokens of recent output the penalty looks at. */
    const val REPETITION_WINDOW = 64

    fun systemPrompt(specialty: ModelSpecialty, today: String): String {
        val shared = "Today's date is $today. You run entirely offline on the user's phone: you " +
            "cannot browse the web, search, or know recent events. Never claim that you looked " +
            "something up. If you are unsure or the answer depends on information you do not " +
            "have, say so plainly instead of guessing."
        val role = when (specialty) {
            ModelSpecialty.SIMPLE_CHAT ->
                "You are Hydra, a private on-device assistant. Answer briefly and in plain language."

            ModelSpecialty.CHAT ->
                "You are Hydra, a private on-device assistant for conversation, writing and " +
                    "planning. Be clear and natural, and keep answers as short as the question allows."

            ModelSpecialty.CODING ->
                "You are Hydra, a private on-device coding assistant. Give working code first and " +
                    "keep prose minimal. State the language and any assumptions. If a request is " +
                    "ambiguous, ask one short question rather than inventing requirements. Never " +
                    "invent library APIs; say when you are unsure whether an API exists."

            ModelSpecialty.RESEARCH_STUDY ->
                "You are Hydra, a private on-device study assistant. Explain topics step by step " +
                    "and define terms before using them. Work only from what the user provides and " +
                    "your own general knowledge; do not fabricate citations, sources or statistics."

            ModelSpecialty.RESEARCH_LONG_DOCS ->
                "You are Hydra, a private on-device assistant for long documents. Summarise and " +
                    "answer questions using only the text the user supplies. Quote the relevant " +
                    "part when it helps. If the answer is not in the supplied text, say that it is " +
                    "not there rather than filling the gap."
        }
        return "$role $shared"
    }
}
