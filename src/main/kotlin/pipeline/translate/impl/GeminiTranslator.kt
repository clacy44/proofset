package io.github.clacy44.creative.pipeline.translate.impl

import io.github.clacy44.creative.pipeline.generate.impl.DEFAULT_RETRY_WAIT
import io.github.clacy44.creative.pipeline.generate.impl.Send
import io.github.clacy44.creative.pipeline.generate.asQuotedLine
import io.github.clacy44.creative.pipeline.generate.impl.DEFAULT_GEMINI_LAYOUT_MODEL
import io.github.clacy44.creative.pipeline.generate.LayoutCallFacts
import io.github.clacy44.creative.pipeline.generate.impl.COULD_NOT_BE_ASKED
import io.github.clacy44.creative.pipeline.generate.impl.GEMINI_URL
import io.github.clacy44.creative.pipeline.generate.impl.GeminiOutcome
import io.github.clacy44.creative.pipeline.generate.impl.geminiTextRequest
import io.github.clacy44.creative.pipeline.generate.impl.geminiTextSend
import io.github.clacy44.creative.pipeline.generate.impl.mapTo
import io.github.clacy44.creative.pipeline.generate.impl.sendTextRequest
import io.github.clacy44.creative.pipeline.generate.providerFailure
import io.github.clacy44.creative.pipeline.onOneLine
import io.github.clacy44.creative.pipeline.translate.CopyField
import io.github.clacy44.creative.pipeline.translate.TranslationDeclined
import io.github.clacy44.creative.pipeline.translate.TranslationFailed
import io.github.clacy44.creative.pipeline.translate.TranslationRateLimited
import io.github.clacy44.creative.pipeline.translate.TranslationRequest
import io.github.clacy44.creative.pipeline.translate.TranslationResult
import io.github.clacy44.creative.pipeline.translate.TranslationTimedOut
import io.github.clacy44.creative.pipeline.translate.TranslationUnusable
import io.github.clacy44.creative.pipeline.translate.TranslationWritten
import io.github.clacy44.creative.pipeline.translate.Translator
import java.util.Locale
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

/** The longest a translating call may take, from the first request to the last retry. */
val TRANSLATE_CALL_TIMEOUT: Duration = 60.seconds

/**
 * The thinking level of a translating call: the words are a handful of short lines, and the model is told what to
 * adapt.
 */
const val TRANSLATE_THINKING = "low"

/** The most tokens one answer may use, the model's thinking counted; the answer itself is a few hundred characters. */
const val TRANSLATE_MAX_OUTPUT_TOKENS = 8_192

/** What the model is told as standing instructions of every translating call, word for word. */
const val TRANSLATE_SYSTEM =
    "You are a copywriter who writes social ads in the language and the idiom of one market, for a brand's tone of voice. Answer only JSON."

/** The most characters of any one text of the brief (the tone, the audience) that go into a request. */
private const val MAX_BRIEF_TEXT = 600

/** The language [tag] names, in English ("Spanish (Mexico)"); the tag itself when the platform does not know it. */
internal fun languageNameOf(tag: String): String =
    Locale.forLanguageTag(tag).getDisplayName(Locale.ENGLISH).takeIf { it.isNotBlank() && !it.equals(tag, ignoreCase = true) } ?: tag

/**
 * [text] on one line (each run of white space is one space), trimmed and cut to [MAX_BRIEF_TEXT] characters, so that it
 * cannot add a line to the request.
 */
private fun oneLine(text: String): String = text.onOneLine().take(MAX_BRIEF_TEXT).dropLastWhile { it.isHighSurrogate() }

/**
 * A text as a JSON string, quotes included, so that the words of a brief are shown to the model as data and cannot end
 * the line they are on.
 */
private fun quoted(text: String): String = JsonPrimitive(text).toString()

/** How a field is described to the model: its name, its limit and, for the badge, its lines. */
private fun shape(field: CopyField): String =
    if (field.lines == 1) "${field.key} (one line, at most ${field.limit} characters)"
    else "${field.key} (a list of at most ${field.lines} lines, each at most ${field.limit} characters)"

/** The source words of [field] as the model is shown them: a JSON string, or a JSON list of strings for the badge. */
private fun shown(field: CopyField, lines: List<String>): String =
    if (field.lines == 1) quoted(oneLine(lines.joinToString(" "))) else JsonArray(lines.map { JsonPrimitive(oneLine(it)) }).toString()

/**
 * What the model is asked for [request]: the words to adapt, for whom, in which tone, which names stay and which words
 * never appear, and the shape of the answer. The model is told to write as a native copywriter of the market would and
 * not word for word. Every text of the brief is cut to one line.
 */
fun translatePrompt(request: TranslationRequest): String {
    val target = languageNameOf(request.targetLocale)
    val source = languageNameOf(request.sourceLocale)
    val asked = request.source.keys.sortedBy { it.ordinal }
    return buildList {
        add("Write the words of one social ad in $target (language tag ${request.targetLocale}) for the market ${quoted(oneLine(request.region))}.")
        add("Audience: ${quoted(oneLine(request.audience))}.")
        add(if (request.tone.isBlank()) "The brand has set no tone of voice." else "The brand's tone of voice: ${quoted(oneLine(request.tone))}.")
        add(
            "Adapt the words so that they read as if they were first written for that market, in its own idiom. Keep what they mean and what they promise, " +
                "but do not translate them word for word."
        )
        if (request.namesToKeep.isNotEmpty()) {
            add("Keep these brand and product names exactly as they are written here: " + request.namesToKeep.joinToString(", ") { quoted(oneLine(it)) } + ".")
        }
        if (request.wordsToAvoid.isNotEmpty()) {
            add("Never use these words or phrases, in any form: " + request.wordsToAvoid.joinToString(", ") { quoted(oneLine(it)) } + ".")
        }
        add("The words in $source (language tag ${request.sourceLocale}), by field:")
        asked.forEach { add("- ${shape(it)}: ${shown(it, request.source.getValue(it))}") }
        add(
            "Answer with one JSON object whose keys are exactly these fields: ${asked.joinToString(", ") { it.key }}. " +
                "Each value is a string with no line break, and the badge is a list of strings. Keep to each limit; a line that is too long is thrown away. " +
                "If you will not write these words, answer {\"refusal\": \"one short sentence that says why\"} and nothing else."
        )
    }.joinToString("\n")
}

/**
 * The request body of one translating call: [translatePrompt] under [TRANSLATE_SYSTEM], nothing kept on the provider's
 * side, JSON as the answer's type.
 */
internal fun geminiTranslateRequestBody(model: String, request: TranslationRequest): String =
    geminiTextRequest(
        model,
        TRANSLATE_SYSTEM,
        translatePrompt(request),
        emptyList(),
        TRANSLATE_THINKING,
        TRANSLATE_MAX_OUTPUT_TOKENS
    ).toJson()

/**
 * Writes a campaign's words in another language with the Gemini Interactions API; [send] is the transport
 * ([geminiTranslator] wires the real one, tests script it). A request is sent and timed out as the locator's and the
 * looker's are ([sendTextRequest], [timeout]). The time of a call is read from [clock], and the token counts are the
 * reply's own ([GeminiOutcome]). No schema is sent: the shape of the answer is asked for in words and read strictly
 * ([readTranslation]).
 */
class GeminiTranslator(
    override val model: String = DEFAULT_GEMINI_LAYOUT_MODEL,
    private val retryWait: Duration = DEFAULT_RETRY_WAIT,
    private val timeout: Duration = TRANSLATE_CALL_TIMEOUT,
    private val clock: TimeSource = TimeSource.Monotonic,
    private val send: Send
) : Translator {
    override val id = "gemini"

    override val thinkingLevel: String get() = TRANSLATE_THINKING

    override suspend fun translate(request: TranslationRequest): TranslationResult {
        val body = geminiTranslateRequestBody(model, request)
        val started = clock.markNow()
        val outcome = try {
            withTimeoutOrNull(timeout) { sendTextRequest(send, body, retryWait) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return TranslationFailed(e.providerFailure?.summary ?: "$COULD_NOT_BE_ASKED.", started.elapsedNow())
        } ?: return TranslationTimedOut(timeout, started.elapsedNow())
        val elapsed = started.elapsedNow()
        return outcome.mapTo(
            answer = { text, facts -> read(text, request, elapsed, facts) },
            unusable = { sentence, facts -> TranslationUnusable(sentence, elapsed, facts) },
            failed = { sentence, facts -> TranslationFailed(sentence, elapsed, facts) },
            rateLimited = { TranslationRateLimited(elapsed) }
        )
    }

    /**
     * The answer's text as a result: the fields that passed their checks, a refusal, or an answer that is not in the
     * shape asked for.
     */
    private fun read(
        text: String,
        request: TranslationRequest,
        elapsed: Duration,
        facts: LayoutCallFacts
    ): TranslationResult =
        when (val reading = readTranslation(text, request)) {
            is AnswerReading.Fields -> TranslationWritten(reading.fields, elapsed, facts)
            is AnswerReading.Refused -> TranslationDeclined(reading.reason?.asQuotedLine(), elapsed, facts)
            is AnswerReading.Unusable -> TranslationUnusable(reading.sentence, elapsed, facts)
        }
}

/**
 * Builds the translator for the real service ([url] is the service's, and another only in a test); the [apiKey] only
 * ever travels in a request header.
 */
fun geminiTranslator(apiKey: String, model: String, url: String = GEMINI_URL): GeminiTranslator = GeminiTranslator(
    model,
    send = geminiTextSend(apiKey, url)
)
