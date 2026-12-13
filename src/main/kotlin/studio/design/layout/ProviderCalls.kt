package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.generate.AnswerSchema
import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.LayoutCallFacts
import io.github.clacy44.creative.pipeline.generate.LayoutCutOff
import io.github.clacy44.creative.pipeline.generate.LayoutDeclined
import io.github.clacy44.creative.pipeline.generate.LayoutNone
import io.github.clacy44.creative.pipeline.generate.LayoutReply
import io.github.clacy44.creative.pipeline.generate.LayoutText
import io.github.clacy44.creative.pipeline.generate.LayoutWriter
import io.github.clacy44.creative.pipeline.generate.MAX_QUOTED_CHARACTERS
import io.github.clacy44.creative.pipeline.generate.PromptPicture
import io.github.clacy44.creative.pipeline.generate.SchemaDroppedFailure
import io.github.clacy44.creative.pipeline.generate.SubjectFailed
import io.github.clacy44.creative.pipeline.generate.SubjectFound
import io.github.clacy44.creative.pipeline.generate.SubjectLocator
import io.github.clacy44.creative.pipeline.generate.SubjectNotFound
import io.github.clacy44.creative.pipeline.generate.SubjectRateLimited
import io.github.clacy44.creative.pipeline.generate.SubjectUnusable
import io.github.clacy44.creative.pipeline.generate.gemini.RateLimitedFailure
import io.github.clacy44.creative.pipeline.template.plan.codec.MAX_PLAN_TEXT
import io.github.clacy44.creative.pipeline.template.plan.prompt.PROMPT_VERSION
import io.github.clacy44.creative.pipeline.template.plan.prompt.cast.castSystemPrompt
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.directionSystemPrompt
import io.github.clacy44.creative.pipeline.template.plan.prompt.planSystemPrompt
import io.github.clacy44.creative.studio.design.model.LayoutAnswerFile
import io.github.clacy44.creative.studio.design.picture.LocateCall
import io.github.clacy44.creative.studio.design.picture.PictureLocating
import io.github.clacy44.creative.studio.design.store.LayoutStore
import io.github.clacy44.creative.studio.job.JobContext
import io.github.clacy44.creative.studio.keys.SecretSource
import io.github.clacy44.creative.studio.keys.holdsKey
import io.github.clacy44.creative.studio.keys.redactSecrets
import io.github.clacy44.creative.studio.picture.providerFailureMessage
import io.github.clacy44.creative.studio.serverLog
import java.io.IOException
import java.util.Locale
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** What the providerCall event and the answer file call a call that asked for an art direction. */
private const val DIRECTION_ANSWER = "direction"

/** What the providerCall event and the answer file call a call that asked for the cast of a request. */
private const val CAST_ANSWER = "cast"

/** The word that names [answer] in the providerCall event and the answer file; null for a plan, which is not named. */
private fun answerWordOf(answer: AnswerSchema): String? = when (answer) {
    AnswerSchema.PLAN -> null
    AnswerSchema.DIRECTION -> DIRECTION_ANSWER
    AnswerSchema.CAST -> CAST_ANSWER
}

/**
 * The calls of a layout job to the provider: the locating call and the layout calls, with the providerCall event, the
 * sentence of a failure and the answer file of each.
 */
class ProviderCalls(
    private val secretSource: SecretSource,
    private val layouts: LayoutStore
) {

    /**
     * What the designer locates a scene's product with: the job's locator, with its requests reported as providerCall
     * events, and a 429 or a cancelled job stopping every later request.
     */
    internal fun locating(jobContext: JobContext, plan: DesignPlan): PictureLocating? =
        plan.locator?.let { locator ->
            PictureLocating(
                locator,
                { call -> locateCall(jobContext, plan, locator, call) },
                { plan.rateLimited != null || jobContext.isCancelled }
            )
        }

    /**
     * One request to the locator, reported with a providerCall event of the kind "locate" (the writer's fields from the
     * call's facts, and the product's number; nothing of the photograph). Only a found or not found answer is an answer
     * that was usable ("ok"). A 429 stops the job's requests, as the writer's does. The event has index 0: the call is
     * the job's, made before any candidate, so that the page, which counts a failed providerCall against the candidate
     * it names, counts none.
     */
    private fun locateCall(jobContext: JobContext, plan: DesignPlan, locator: SubjectLocator, call: LocateCall) {
        val seconds = "%.1f".format(Locale.ROOT, call.ms / 1000.0)
        val provider = providerLabelOf(locator.id)
        val location = call.location

        val failure = when (location) {
            is SubjectFound, is SubjectNotFound -> null
            is SubjectUnusable -> location.sentence
            is SubjectFailed -> location.sentence
            is SubjectRateLimited -> "$provider returned HTTP 429"
        }

        if (location is SubjectRateLimited)
            plan.rateLimited = plan.rateLimited ?: "$provider returned HTTP 429, so the studio sent no more requests."

        val message = when (location) {
            is SubjectFound -> "$provider located the product in picture ${call.number} in $seconds s."
            is SubjectNotFound -> "$provider did not find the product in picture ${call.number} ($seconds s)."
            else -> "$provider did not locate the product in picture ${call.number} after $seconds s: $failure"
        }

        emitProviderCall(
            jobContext = jobContext,
            message = message,
            provider = locator.id,
            model = locator.model,
            index = 0,
            attempt = 1,
            ms = call.ms,
            schemaDropped = false,
            failure = failure,
            facts = location.facts,
            kind = "locate",
            pictures = 1,
            thinking = locator.thinkingLevel
        ) { put("product", call.number) }
    }

    /** True for a call the provider answered with 429, also when its schema had been dropped before it. */
    internal fun isRateLimited(failure: Exception): Boolean {
        val original = (failure as? SchemaDroppedFailure)?.original ?: failure

        return original is RateLimitedFailure
    }

    /**
     * One call, reported with a providerCall event that holds its measured time, whether it came back or not. [renderMs]
     * is the time the drawings that go with a repair request took, in the event as "renderMs" when there were some.
     */
    internal suspend fun call(
        jobContext: JobContext,
        plan: DesignPlan,
        index: Int,
        attempt: Int,
        prompt: String,
        pictures: List<PromptPicture>,
        kind: String,
        thinking: String?,
        layout: Int? = null,
        renderMs: Long? = null,
        answer: AnswerSchema = AnswerSchema.PLAN
    ): LayoutReply {
        val started = TimeSource.Monotonic.markNow()

        try {
            val reply = plan.writer.write(
                system = when (answer) {
                    AnswerSchema.PLAN -> planSystemPrompt()
                    AnswerSchema.DIRECTION -> directionSystemPrompt()
                    AnswerSchema.CAST -> castSystemPrompt()
                },
                prompt = prompt,
                pictures = pictures,
                thinking = thinking,
                schema = answer
            )
            providerCall(
                jobContext = jobContext,
                plan = plan,
                index = index,
                attempt = attempt,
                ms = started.elapsedNow().inWholeMilliseconds,
                schemaDropped = reply.schemaDropped,
                failure = null,
                facts = reply.facts,
                kind = kind,
                pictures = pictures.size,
                thinking = thinking,
                layout = layout,
                renderMs = renderMs,
                answer = answer
            )

            return reply
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val facts = LayoutCallFacts(schemaRefusal = (e as? SchemaDroppedFailure)?.schemaRefusal)
            providerCall(
                jobContext = jobContext,
                plan = plan,
                index = index,
                attempt = attempt,
                ms = started.elapsedNow().inWholeMilliseconds,
                schemaDropped = e is SchemaDroppedFailure,
                failure = failureSentence(plan.writer, e),
                facts = facts,
                kind = kind,
                pictures = pictures.size,
                thinking = thinking,
                layout = layout,
                renderMs = renderMs,
                answer = answer
            )

            throw e
        }
    }

    private fun providerCall(
        jobContext: JobContext,
        plan: DesignPlan,
        index: Int,
        attempt: Int,
        ms: Long,
        schemaDropped: Boolean,
        failure: String?,
        facts: LayoutCallFacts,
        kind: String,
        pictures: Int,
        thinking: String?,
        layout: Int? = null,
        renderMs: Long? = null,
        answer: AnswerSchema = AnswerSchema.PLAN
    ) {
        val seconds = "%.1f".format(Locale.ROOT, ms / 1000.0)

        val message = if (failure == null) {
            "${providerName(plan.writer)} returned a layout in $seconds s."
        } else {
            "${providerName(plan.writer)} did not return a layout after $seconds s: $failure"
        }

        emitProviderCall(
            jobContext = jobContext,
            message = message,
            provider = plan.writer.id,
            model = plan.writer.model,
            index = index,
            attempt = attempt,
            ms = ms,
            schemaDropped = schemaDropped,
            failure = failure,
            facts = facts,
            kind = kind,
            pictures = pictures,
            thinking = thinking
        ) {
            layout?.let { put("layout", it) }
            renderMs?.let { put("renderMs", it) }
            answerWordOf(answer)?.let { put("answer", it) }
        }
    }

    /**
     * The providerCall event of any call of the job, a layout's or a locating one: [more] adds the fields that only
     * that kind of call has.
     */
    internal fun emitProviderCall(
        jobContext: JobContext,
        message: String,
        provider: String,
        model: String,
        index: Int,
        attempt: Int,
        ms: Long,
        schemaDropped: Boolean,
        failure: String?,
        facts: LayoutCallFacts,
        kind: String,
        pictures: Int,
        thinking: String?,
        more: JsonObjectBuilder.() -> Unit = {}
    ) {
        jobContext.emit(
            type = "providerCall",
            message = message,
            stage = null,
            data = buildJsonObject {
                put("provider", provider)
                put("model", model)
                put("purpose", "layout")
                put("index", index)
                put("attempt", attempt)
                put("ms", ms)
                put("ok", failure == null)
                put("kind", kind)
                put("pictures", pictures)
                more()
                thinking?.let { put("thinkingLevel", it) }

                if (schemaDropped)
                    put("schemaMode", "jsonOnly")

                refusalShown(facts.schemaRefusal)?.let { put("schemaRefusal", it) }
                facts.status?.let { put("replyStatus", it) }
                facts.inputTokens?.let { put("inputTokens", it) }
                facts.outputTokens?.let { put("outputTokens", it) }
                facts.thoughtTokens?.let { put("thoughtTokens", it) }
                facts.totalTokens?.let { put("totalTokens", it) }
                failure?.let { put("error", it) }
            }
        )
    }

    /**
     * The provider's own message when it refused the schema, which the writer has made one line of at most 300
     * characters with no link; it is a third party's text, so the configured keys are removed from it here like from
     * all that a job shows, and it is cut again in case that made it longer.
     */
    private fun refusalShown(message: String?): String? = message?.let {
        val redacted = redactSecrets(it, secretSource.secretValues())

        redacted.take(MAX_QUOTED_CHARACTERS).dropLastWhile { c -> c.isHighSurrogate() }
    }

    /**
     * What a person may be told of a failed call: the status line and the service's own reason, or what kind of failure
     * it was, and never a class name. A call that is not for a layout says what it was asked to do with [verb] and [what].
     */
    internal fun failureSentence(writer: LayoutWriter, failure: Exception, verb: String = "make", what: String = "a layout"): String {
        // A call that failed after its schema was dropped is told as the failure it came to.
        val e = (failure as? SchemaDroppedFailure)?.original ?: failure
        val known = e is ImageGenerationException || e is IOException

        if (known)
            return providerFailureMessage(
                providerId = providerName(writer),
                e = e,
                secrets = secretSource.secretValues(),
                what = what,
                verb = verb
            )

        // Only the kind of failure is logged: the message of an unexpected exception may hold what a provider or a
        // transport echoed, a key among it.
        serverLog.error("A layout call failed with an unexpected ${e.javaClass.name}.")

        return "${providerName(writer)} could not $verb $what."
    }

    /** The provider as a person reads it: "Gemini", "OpenAI". */
    private fun providerName(writer: LayoutWriter) = providerLabelOf(writer.id)

    /**
     * The text of an answer, for the file and for a repair: what the provider said, cut to what is read, and with no
     * key in it.
     */
    internal fun answerOf(reply: LayoutReply): String {
        val text = when (reply) {
            is LayoutText -> reply.text
            is LayoutCutOff -> reply.text
            is LayoutDeclined, is LayoutNone -> ""
        }

        val secrets = secretSource.secretValues()

        // A value that the text writes with JSON unicode escapes is not in it as it stands: the file and the repair
        // hold the plan as it reads, or else the text with its escapes read (an answer that is no plan, or was cut
        // off), with the value removed.
        val decoded = decodedPlanText(text)?.takeIf { holdsKey(it, secrets) }
        val shown = decoded ?: escapesRead(text).takeIf { it != text && holdsKey(it, secrets) } ?: text

        return redactSecrets(shown.take(MAX_PLAN_TEXT), secrets)
    }

    /**
     * Keeps the answer of call [attempt] of the candidate (or, for [index] 0, of the job's own cast) in its file, with what came
     * of it; the file says which instructions asked by [promptVersion], the plan's unless the call has its own.
     */
    internal fun record(
        plan: DesignPlan,
        jobContext: JobContext,
        index: Int,
        attempt: Int,
        prompt: String,
        answer: String,
        outcome: String,
        problems: List<String>,
        schemaDropped: Boolean = false,
        schemaRefusal: String? = null,
        kind: String = "compose",
        pictures: List<PromptPicture> = emptyList(),
        thinking: String? = null,
        fitted: List<String> = emptyList(),
        schema: AnswerSchema = AnswerSchema.PLAN,
        promptVersion: Int = PROMPT_VERSION
    ) {
        val secrets = secretSource.secretValues()
        val file = LayoutAnswerFile(
            promptVersion = promptVersion,
            provider = plan.writer.id,
            model = plan.writer.model,
            userPrompt = redactSecrets(prompt, secrets),
            answer = redactSecrets(answer, secrets),
            outcome = outcome,
            problems = problems.map { redactSecrets(it, secrets) }.take(MAX_REASONS),
            schemaMode = if (schemaDropped) "jsonOnly" else "schema",
            schemaRefusal = refusalShown(schemaRefusal),
            kind = kind,
            pictures = pictures.map { it.label },
            thinkingLevel = thinking,
            fitted = fitted,
            answerKind = answerWordOf(schema)
        )

        layouts.writeAnswer(
            jobId = jobContext.jobId,
            number = index,
            attempt = attempt,
            record = file
        )
    }
}
