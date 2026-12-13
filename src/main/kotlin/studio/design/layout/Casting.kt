package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.generate.AnswerSchema
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.generate.LayoutCallFacts
import io.github.clacy44.creative.pipeline.generate.LayoutCutOff
import io.github.clacy44.creative.pipeline.generate.LayoutDeclined
import io.github.clacy44.creative.pipeline.generate.LayoutNone
import io.github.clacy44.creative.pipeline.generate.LayoutReply
import io.github.clacy44.creative.pipeline.generate.LayoutText
import io.github.clacy44.creative.pipeline.generate.SchemaDroppedFailure
import io.github.clacy44.creative.pipeline.generate.gemini.LAYOUT_THINKING_LEVELS
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.concept.cast.CastPick
import io.github.clacy44.creative.pipeline.template.plan.concept.cast.CastRules
import io.github.clacy44.creative.pipeline.template.plan.concept.cast.RequestCast
import io.github.clacy44.creative.pipeline.template.plan.concept.cast.castCells
import io.github.clacy44.creative.pipeline.template.plan.concept.cast.decodeCast
import io.github.clacy44.creative.pipeline.template.plan.concept.cast.studioCast
import io.github.clacy44.creative.pipeline.template.plan.concept.lightRolesOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.located
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.directionWord
import io.github.clacy44.creative.pipeline.template.plan.prompt.cast.CAST_PROMPT_VERSION
import io.github.clacy44.creative.pipeline.template.plan.prompt.cast.castSystemPrompt
import io.github.clacy44.creative.pipeline.template.plan.prompt.cast.castUserPrompt
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.cellPhrases
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.joinedBy
import io.github.clacy44.creative.studio.design.picture.DesignLook
import io.github.clacy44.creative.studio.job.JobContext
import io.github.clacy44.creative.studio.keys.ProviderService
import io.github.clacy44.creative.studio.keys.redactSecrets
import io.github.clacy44.creative.studio.serverLog
import java.util.Locale
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** How long the call that casts a request may take, measured around the writer's call: the cast runs inside the design clock. */
internal val CAST_DEADLINE: Duration = 10.seconds

/** The kind of the providerCall event and of the answer file of the call that casts a request. */
private const val CAST_KIND = "cast"

/** The place of the cast's call among a job's calls: it is the job's own, made before any candidate, as the locator's is. */
private const val CAST_INDEX = 0

/** What a failed cast call says it was asked to do: "could not choose the designs' systems". */
private const val CAST_VERB = "choose"

/** What a failed cast call says it was asked to choose. */
private const val CAST_WHAT = "the designs' systems"

/** The milliseconds in a second, as a sentence counts the seconds a call took. */
private const val MS_PER_SECOND = 1000L

/** The sentence that says an answer was not kept because it repeated a key. */
private const val REPEATED_KEY_SENTENCE = "The answer repeated a configured key."

/** What came of reading an answer: the cast it gave, the word the answer file carries for it and the sentences that say why. */
private class Read(
    val cast: RequestCast,
    val outcome: String,
    val problems: List<String>
)

/**
 * The cast of a directed job's request (LAYOUT_CAST=model): one short call, made before the first candidate is asked, in
 * which the job's writer reads the campaign and chooses the system of each candidate from closed words. The studio keeps
 * what its checks keep ([castCells]) and casts the rest, or the whole request when the call fails, takes more than
 * [deadline] or cannot be read ([studioCast]), so a candidate never waits on more than the deadline and never goes without
 * a system. Every outcome is told with a providerCall event and a layoutsCast event.
 */
internal class Casting(
    private val calls: ProviderCalls,
    private val saved: SavedDesigns,
    private val providerService: ProviderService
) {

    /** How long the call may take; a test may shorten it. */
    internal var deadline: Duration = CAST_DEADLINE

    /**
     * The cast of [plan]'s request, made once for the job by the first candidate that asks and shared by the others; null
     * unless the job is a new directed request that [LayoutCast.MODEL] casts.
     */
    suspend fun castOf(jobContext: JobContext, plan: DesignPlan, look: DesignLook): RequestCast? {
        if (!asks(plan))
            return null

        return plan.cast.get { cast(jobContext, plan, look) }
    }

    /** True when the job of [plan] will ask the model for a cast: a new directed request, with the setting on model. */
    fun asks(plan: DesignPlan): Boolean = plan.castMode == LayoutCast.MODEL && plan.path == LayoutPath.DIRECTED && plan.source == null

    private suspend fun cast(jobContext: JobContext, plan: DesignPlan, look: DesignLook): RequestCast {
        val lightRoles = lightRolesOf(plan.context.proof.tokens)
        val rules = CastRules(
            count = plan.count,
            style = plan.style,
            density = plan.density,
            round = plan.round,
            lightRoles = lightRoles,
            earlier = earlierDesigns(saved, plan, lightRoles),
            campaignId = plan.context.campaign.id,
            defaulted = plan.defaultDensity,
            toned = look.labeled.firstOrNull()?.facts?.located != true,
            cutOut = look.labeled.firstOrNull()?.facts?.kind == PictureKind.PRODUCT
        )

        if (plan.castAsked.getAndSet(true))
            return told(jobContext, plan, studioCast(rules, "the first cast was stopped before it answered"))

        if (plan.rateLimited != null || jobContext.isCancelled)
            return told(jobContext, plan, studioCast(rules, "no call could be sent"))

        return try {
            asked(jobContext, plan, look, rules)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Only the kind of failure is logged: the message of an unexpected exception may hold what a provider echoed.
            serverLog.error("The cast could not be finished: an unexpected ${e.javaClass.name}.")
            told(jobContext, plan, studioCast(rules, "the studio could not finish the cast"))
        }
    }

    /** The call that casts the request, made and read: the cast it gave, or the studio's own when the call or the answer failed. */
    private suspend fun asked(jobContext: JobContext, plan: DesignPlan, look: DesignLook, rules: CastRules): RequestCast {
        val prompt = castUserPrompt(plan.context.brief(concept = null, direction = plan.direction, of = plan.count), rules, look.kind)
        val started = TimeSource.Monotonic.markNow()

        val reply = try {
            withTimeoutOrNull(deadline) {
                plan.writer.write(castSystemPrompt(), prompt, emptyList(), LAYOUT_THINKING_LEVELS.first(), AnswerSchema.CAST)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return failed(jobContext, plan, rules, e, started.elapsedNow().inWholeMilliseconds)
        }

        val ms = started.elapsedNow().inWholeMilliseconds

        if (reply == null) {
            val provider = providerLabelOf(plan.writer.id)
            val within = secondsText(deadline.inWholeMilliseconds)

            val message = "$provider did not cast ${layoutsWord(plan)} within $within."
            val sentence = "$provider did not answer within $within"

            providerCall(jobContext, plan, message, ms, sentence, LayoutCallFacts(), false)

            return told(jobContext, plan, studioCast(rules, sentence))
        }

        val message = "${providerLabelOf(plan.writer.id)} cast ${layoutsWord(plan)} in ${secondsText(ms)}."

        providerCall(jobContext, plan, message, ms, null, reply.facts, reply.schemaDropped)

        return told(jobContext, plan, kept(jobContext, plan, rules, reply, prompt))
    }

    /** The whole request cast by the studio because the call to the provider failed with [e]; a 429 stops the job's later calls. */
    private fun failed(jobContext: JobContext, plan: DesignPlan, rules: CastRules, e: Exception, ms: Long): RequestCast {
        val provider = providerLabelOf(plan.writer.id)
        val failure = calls.failureSentence(plan.writer, e, CAST_VERB, CAST_WHAT)

        if (calls.isRateLimited(e))
            plan.rateLimited = plan.rateLimited ?: "$provider returned HTTP 429, so the studio sent no more requests."

        val message = "$provider did not cast ${layoutsWord(plan)} after ${secondsText(ms)}: $failure"
        val facts = LayoutCallFacts(schemaRefusal = (e as? SchemaDroppedFailure)?.schemaRefusal)

        providerCall(jobContext, plan, message, ms, failure, facts, e is SchemaDroppedFailure)

        return told(jobContext, plan, studioCast(rules, "the call failed: $failure"))
    }

    /** Reads what [reply] says, keeps what the checks keep, and records the answer in its file with what came of it. */
    private fun kept(jobContext: JobContext, plan: DesignPlan, rules: CastRules, reply: LayoutReply, prompt: String): RequestCast {
        val read = when (reply) {
            is LayoutCutOff -> unread(rules, "cutOff", "The answer was cut off.")
            is LayoutDeclined -> unread(rules, "declined", reply.sentence)
            is LayoutNone -> unread(rules, "declined", "${providerLabelOf(plan.writer.id)} returned no choice of the designs' systems.")
            is LayoutText -> readText(reply.text, rules)
        }

        calls.record(
            plan = plan,
            jobContext = jobContext,
            index = CAST_INDEX,
            attempt = 1,
            prompt = prompt,
            answer = calls.answerOf(reply),
            outcome = read.outcome,
            problems = read.problems,
            schemaDropped = reply.schemaDropped,
            schemaRefusal = reply.facts.schemaRefusal,
            kind = CAST_KIND,
            thinking = LAYOUT_THINKING_LEVELS.first(),
            schema = AnswerSchema.CAST,
            promptVersion = CAST_PROMPT_VERSION
        )

        return read.cast
    }

    private fun unread(rules: CastRules, outcome: String, problem: String) =
        Read(studioCast(rules, "the answer could not be read: $problem"), outcome, listOf(problem))

    private fun readText(text: String, rules: CastRules): Read {
        if (answerRepeatsKey(text, providerService.secretValues()))
            return Read(studioCast(rules, "the answer repeated a configured key"), "refusedAsAnswer", listOf(REPEATED_KEY_SENTENCE))

        return when (val decoded = decodeCast(text)) {
            is PlanResult.Refused -> unread(rules, "refusedAsAnswer", decoded.problems.first())
            is PlanResult.Ok -> {
                val cast = castCells(decoded.value, rules)

                val outcome = when (cast.picks.count { it.byModel }) {
                    rules.count -> "accepted"
                    0 -> "refusedAsAnswer"
                    else -> "acceptedInPart"
                }

                Read(cast, outcome, cast.notes)
            }
        }
    }

    /** The providerCall event of the cast's call: a failure when [failure] is not null. */
    private fun providerCall(
        jobContext: JobContext,
        plan: DesignPlan,
        message: String,
        ms: Long,
        failure: String?,
        facts: LayoutCallFacts,
        schemaDropped: Boolean
    ) {
        calls.emitProviderCall(
            jobContext = jobContext,
            message = message,
            provider = plan.writer.id,
            model = plan.writer.model,
            index = CAST_INDEX,
            attempt = 1,
            ms = ms,
            schemaDropped = schemaDropped,
            failure = failure,
            facts = facts,
            kind = CAST_KIND,
            pictures = 0,
            thinking = LAYOUT_THINKING_LEVELS.first()
        ) { put("answer", CAST_KIND) }
    }

    /** Tells the cast with a layoutsCast event, once, and returns it with the configured keys removed from every text the model wrote. */
    private fun told(jobContext: JobContext, plan: DesignPlan, cast: RequestCast): RequestCast {
        val secrets = providerService.secretValues()
        val shown = RequestCast(
            cast.picks.map {
                val reason = it.reason?.let { text -> redactSecrets(text, secrets) }

                CastPick(it.cell, it.byModel, reason, it.note?.let { text -> redactSecrets(text, secrets) })
            },
            cast.notes.map { redactSecrets(it, secrets) }
        )
        val byModel = shown.picks.count { it.byModel }

        val by = when (byModel) {
            0 -> "studio"
            shown.picks.size -> "model"
            else -> "both"
        }

        val provider = providerLabelOf(plan.writer.id)
        val modelPlaces = shown.picks.withIndex().filter { it.value.byModel }.map { it.index + 1 }

        val message = when (by) {
            "model" -> "$provider cast ${layoutsWord(plan)}: ${shown.picks.map { it.cell.style.directionWord() }.joinedBy("and")}."
            "both" -> "$provider cast ${placesWord(modelPlaces)}. ${shown.notes.joinToString(" ")}"
            else -> shown.notes.joinToString(" ")
        }

        jobContext.emit(
            type = "layoutsCast",
            message = message,
            stage = "ask",
            data = buildJsonObject {
                put("by", by)
                put("cells", JsonArray(shown.picks.mapIndexed { place, pick -> cellData(place + 1, pick) }))

                if (shown.notes.isNotEmpty())
                    put("notes", JsonArray(shown.notes.map { JsonPrimitive(it) }))
            }
        )

        return shown
    }

    /**
     * One place of the cast as the layoutsCast event carries it: its number, who chose it, its style, its cell, and the
     * model's reason or the studio's note.
     */
    private fun cellData(number: Int, pick: CastPick) = buildJsonObject {
        put("index", number)
        put("by", castWordOf(pick))
        put("style", pick.cell.style.directionWord())
        put("cell", buildJsonObject { cellPhrases(pick.cell.cell).forEach { put(it.axis, it.phrase) } })
        pick.reason?.let { put("reason", it) }
        pick.note?.let { put("note", it) }
    }

    /** "the layout" or "the 3 layouts": what a sentence calls the candidates of the request. */
    private fun layoutsWord(plan: DesignPlan): String = if (plan.count == 1) "the layout" else "the ${plan.count} layouts"

    /** "layout 2" or "layouts 1 and 3": what a sentence calls the places [numbers] of the request. */
    private fun placesWord(numbers: List<Int>): String =
        (if (numbers.size == 1) "layout " else "layouts ") + numbers.map { it.toString() }.joinedBy("and")

    /** [ms] in seconds as a sentence tells them: "10 s" for a whole number of seconds, else one decimal. */
    private fun secondsText(ms: Long): String =
        if (ms % MS_PER_SECOND == 0L) "${ms / MS_PER_SECOND} s" else "%.1f s".format(Locale.ROOT, ms / MS_PER_SECOND.toDouble())
}
