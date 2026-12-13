package io.github.clacy44.creative.pipeline.generate.openai

import com.openai.errors.OpenAIInvalidDataException
import com.openai.errors.OpenAIIoException
import com.openai.errors.OpenAIServiceException
import com.openai.models.responses.Response
import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.LayoutCallFacts
import io.github.clacy44.creative.pipeline.generate.ProviderFailure
import io.github.clacy44.creative.pipeline.generate.causes
import io.github.clacy44.creative.pipeline.generate.gemini.MAX_LAYOUT_REPLY_BYTES
import io.github.clacy44.creative.pipeline.generate.providerError
import io.github.clacy44.creative.pipeline.generate.providerFailure
import io.github.clacy44.creative.pipeline.generate.tooLarge
import java.util.Optional
import kotlin.jvm.optionals.getOrNull
import kotlin.time.Duration

/** The sentence of a reply larger than [MAX_LAYOUT_REPLY_BYTES], as every caller of a text request tells it. */
internal const val OPENAI_TOO_LARGE_SENTENCE = "$OPENAI sent a reply that was too large."

/** The status line of a call that threw something other than a failed reply. A caller may end it with a full stop. */
internal const val OPENAI_COULD_NOT_BE_ASKED = "$OPENAI could not be asked"

/** The status line of a call that outlasted its [timeout]: no reply, whole seconds. */
internal fun openAiTimedOutSentence(timeout: Duration) = "$OPENAI did not answer in ${timeout.inWholeSeconds} s"

/** What one text request comes to; each caller reads every case with a `when` and makes its own result. */
internal sealed interface OpenAiOutcome {
    /** Status "completed": the answer's text, which may be blank. */
    data class Answer(
        val text: String,
        val facts: LayoutCallFacts
    ) : OpenAiOutcome

    /** Status "incomplete", the reply having run out of tokens: what there is of the text. */
    data class CutOff(
        val text: String,
        val facts: LayoutCallFacts
    ) : OpenAiOutcome

    /** The model would not answer: a refusal in place of the text, or an answer the provider's filter stopped. */
    data class Declined(val facts: LayoutCallFacts) : OpenAiOutcome

    /** HTTP 429: the account is limited, and the caller sends nothing more. */
    data class RateLimited(val error: ImageGenerationException) : OpenAiOutcome

    /** A reply of more than [MAX_LAYOUT_REPLY_BYTES], refused by the reply cap. */
    data object TooLarge : OpenAiOutcome

    /** The call outlasted [limit]. */
    data class TimedOut(val limit: Duration) : OpenAiOutcome

    /**
     * Any other end: [status] is the HTTP status (0: no reply; 200: a body that is no answer), [error] carries the
     * [ProviderFailure], [summary] is its status line (never the provider's own text) and [reason] the service's own
     * error message when its reply had one.
     */
    data class Failed(
        val status: Int,
        val error: ImageGenerationException,
        val facts: LayoutCallFacts = LayoutCallFacts()
    ) : OpenAiOutcome {

        val summary: String = error.providerFailure?.summary ?: OPENAI_COULD_NOT_BE_ASKED
        val reason: String? = error.providerFailure?.reason
    }

    /** The call failed in a way that is not the provider's reply (a mistake in this code); [error] is thrown on. */
    class NotAsked(val error: Exception) : OpenAiOutcome {
        /** What a person may be told, when the failure carries it; null otherwise. */
        val summary: String? = error.providerFailure?.summary
    }
}

/**
 * What a reply comes to: only "completed" is an answer; "incomplete" is a cut-off answer, or a declined one when the
 * provider's filter stopped it; any other status is a failed call.
 */
internal fun openAiOutcomeOf(reply: Response): OpenAiOutcome {
    val status = reply.statusWord
    val facts = reply.facts

    return when (status) {
        "completed" -> when {
            reply.text.isNotBlank() -> OpenAiOutcome.Answer(reply.text, facts)
            reply.refused -> OpenAiOutcome.Declined(facts)
            else -> OpenAiOutcome.Answer("", facts)
        }
        "incomplete" ->
            if (reply.incompleteReason == FILTERED)
                OpenAiOutcome.Declined(facts)
            else
                OpenAiOutcome.CutOff(reply.text, facts)
        else -> {
            val sentence = "$OPENAI returned status ${wordOf(status)}"

            OpenAiOutcome.Failed(200, providerError(sentence, sentence), facts)
        }
    }
}

/**
 * What a call that threw [e] comes to, or null for a failure that is not the provider's reply: a reply that was too
 * large; a 429; a reply with another status, told from its code and body and never from the SDK's own message; a body
 * that is no answer (code 200); and no reply at all. The SDK's exception, its message and its raw response are never
 * kept: they hold the request.
 */
internal fun openAiFailureOutcomeOf(e: Exception): OpenAiOutcome? {
    if (e.tooLarge != null)
        return OpenAiOutcome.TooLarge

    val sdk = e.causes.firstOrNull { it is OpenAIServiceException || it is OpenAIInvalidDataException || it is OpenAIIoException }
    val failure = (sdk as? Exception)?.let { openAiFailureOf(it) } ?: return null

    return when (sdk) {
        is OpenAIServiceException ->
            if (sdk.statusCode() == RATE_LIMITED)
                OpenAiOutcome.RateLimited(failure)
            else
                OpenAiOutcome.Failed(sdk.statusCode(), failure)
        is OpenAIInvalidDataException -> OpenAiOutcome.Failed(200, failure)
        else -> OpenAiOutcome.Failed(0, failure)
    }
}

private const val RATE_LIMITED = 429

/** The blocks of the answer: the text of every output message (a thought and a tool call are not the answer). */
private val Response.text: String
    get() = messages.flatMap { it.content().getOrNull().orEmpty() }
        .mapNotNull { it.outputText().getOrNull()?.text()?.getOrNull() }
        .joinToString("")

/** True when an output message holds a refusal. */
private val Response.refused: Boolean
    get() = messages.flatMap { it.content().getOrNull().orEmpty() }.any { it.isRefusal() }

private val Response.messages
    get() = output().getOrNull().orEmpty().mapNotNull { it.message().getOrNull() }

/** The status trimmed and in lower case; empty when the reply names none. */
private val Response.statusWord: String
    get() = status().map { it.asString().trim().lowercase() }.getOrNull().orEmpty()

/** The reason an incomplete reply gives, in lower case; empty when it gives none. */
private val Response.incompleteReason: String
    get() = incompleteDetails().getOrNull()?.reason()?.getOrNull()?.asString()?.trim()?.lowercase().orEmpty()

/** The status word and the usage counts exactly as sent: a negative count is left out. */
private val Response.facts: LayoutCallFacts
    get() {
        val counts = usage().getOrNull()
        fun count(of: Optional<Long>?) = of?.getOrNull()?.takeIf { it >= 0 }

        return LayoutCallFacts(
            status = wordOf(statusWord),
            inputTokens = count(counts?.inputTokens()),
            outputTokens = count(counts?.outputTokens()),
            thoughtTokens = count(counts?.outputTokensDetails()?.getOrNull()?.reasoningTokens()),
            totalTokens = count(counts?.totalTokens())
        )
    }

/** The reason of an incomplete reply that says the provider's filter stopped the answer. */
private const val FILTERED = "content_filter"

/** A status as one short word of letters, digits and underscores, so that no text of the reply is told. */
private fun wordOf(status: String) = status
    .filter { it.isLetterOrDigit() || it == '_' }
    .take(40)
    .ifEmpty { "no reason given" }
    .lowercase()
