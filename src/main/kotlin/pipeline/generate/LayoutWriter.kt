package io.github.clacy44.creative.pipeline.generate

/**
 * What a call is known to have come to, beyond its answer, as the provider reported it; every field is null when the
 * provider did not say. [schemaRefusal] is the provider's own message when it refused the plan's schema, as one line of
 * at most 300 characters with its links removed (a third party's text: the studio removes the configured keys from it
 * before it is shown or stored). [status] is the reply's status as one word. The four counts are the reply's usage
 * numbers exactly as it sent them, each only when it was a non-negative whole number: none is computed.
 */
data class LayoutCallFacts(
    val schemaRefusal: String? = null,
    val status: String? = null,
    val inputTokens: Long? = null,
    val outputTokens: Long? = null,
    val thoughtTokens: Long? = null,
    val totalTokens: Long? = null
)

/**
 * What a model answered when asked for a layout plan. [schemaDropped] is true when the provider refused the plan's
 * schema and the answer was asked for again without it, so that the history can say so; the strict reading of the plan
 * is the gate either way.
 */
sealed interface LayoutReply {
    val schemaDropped: Boolean
    val facts: LayoutCallFacts
}

/** The text of an answer that ran to its end. */
data class LayoutText(
    val text: String,
    override val schemaDropped: Boolean,
    override val facts: LayoutCallFacts = LayoutCallFacts()
) : LayoutReply

/** The text of an answer that stopped before its end, whatever there was of it. */
data class LayoutCutOff(
    val text: String,
    override val schemaDropped: Boolean,
    override val facts: LayoutCallFacts = LayoutCallFacts()
) : LayoutReply

/**
 * The provider would not answer; [sentence] says so in words a person may read. A writer answers with it only when its
 * provider's reply has a place where the model refuses: the Gemini reply has none (a status of "failed" or "cancelled"
 * is a failed call, and a completed answer with no text is [LayoutNone]), so no writer produces it today.
 */
data class LayoutDeclined(
    val sentence: String,
    override val schemaDropped: Boolean,
    override val facts: LayoutCallFacts = LayoutCallFacts()
) : LayoutReply

/** The provider answered with no text at all. */
data class LayoutNone(
    override val schemaDropped: Boolean,
    override val facts: LayoutCallFacts = LayoutCallFacts()
) : LayoutReply

/**
 * A call that failed after the provider refused the plan's schema and the question was asked again without it:
 * [original] is the failure the call came to, whatever it was, and the type says that the schema was dropped, so that
 * the history can say so although no reply came. It is an [ImageGenerationException] whose cause is [original].
 * [schemaRefusal] is the provider's message when this call's own schema was refused (see [LayoutCallFacts]); null when
 * the schema was not asked for because an earlier call of the same writer had it refused.
 */
class SchemaDroppedFailure(
    val original: Exception,
    val schemaRefusal: String? = null
) : ImageGenerationException(original.message.orEmpty()) {

    init {
        initCause(original)
    }
}

/**
 * A picture that goes with a request: its [bytes] as the provider takes them (PNG), its [mimeType], and a [label] that
 * names it for the records (never the bytes, a path or an asset id). The pictures of a request follow its text, one
 * block each, in the order of the list.
 */
class PromptPicture(
    val bytes: ByteArray,
    val mimeType: String,
    val label: String
)

/**
 * The seam between the studio and any provider that writes layout plans, so a provider is one new file and tests need
 * no network. A call that fails (no reply, a status that is not 200, a reply that cannot be read or is too large, no
 * answer in time) throws [ImageGenerationException], whose cause is the [ProviderFailure] that holds only what a person
 * may be told.
 */
interface LayoutWriter {
    /** Names the provider in events and files, for example "gemini". */
    val id: String

    /** The provider's model name. */
    val model: String

    /**
     * How much the model thinks before it answers, as the provider names the level; null when the writer has no such
     * setting.
     */
    val thinkingLevel: String? get() = null

    /**
     * Asks for one layout plan: [system] holds the standing instructions, [prompt] this request, and [pictures] go with
     * it, after the text, in order. [thinking] asks this one call at another level than [thinkingLevel] (the designer
     * asks again one level lower after an answer that thinking cut off); null keeps the writer's own. [schema] names the
     * kind of answer asked for, so the provider is sent the schema of that kind.
     */
    suspend fun write(
        system: String,
        prompt: String,
        pictures: List<PromptPicture> = emptyList(),
        thinking: String? = null,
        schema: AnswerSchema = AnswerSchema.PLAN
    ): LayoutReply
}
