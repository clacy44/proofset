package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.generate.DesignLooker
import io.github.clacy44.creative.pipeline.generate.LookClean
import io.github.clacy44.creative.pipeline.generate.LookFailed
import io.github.clacy44.creative.pipeline.generate.LookFound
import io.github.clacy44.creative.pipeline.generate.LookRateLimited
import io.github.clacy44.creative.pipeline.generate.LookResult
import io.github.clacy44.creative.pipeline.generate.LookUnusable
import io.github.clacy44.creative.pipeline.generate.gemini.LOOK_PROMPT_VERSION
import io.github.clacy44.creative.pipeline.generate.gemini.lookPrompt
import io.github.clacy44.creative.studio.design.look.LookRender
import io.github.clacy44.creative.studio.design.look.lookRepairSentence
import io.github.clacy44.creative.studio.design.model.LayoutAnswerFile
import io.github.clacy44.creative.studio.design.store.LayoutStore
import io.github.clacy44.creative.studio.job.JobContext
import io.github.clacy44.creative.studio.keys.SecretSource
import io.github.clacy44.creative.studio.keys.redactSecrets
import java.util.Locale
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The report of a look: the providerCall event of the request and the answer file that keeps what the studio read. */
internal class LookCall(
    private val secretSource: SecretSource,
    private val layouts: LayoutStore,
    private val calls: ProviderCalls
) {

    /**
     * One look, reported with a providerCall event of the kind "look" (the writer's fields from the call's facts, and
     * the layout's number; nothing of the pictures) and kept in layouts/answers/ as the studio read it. A 429 stops the
     * job's requests, as the writer's does. The event has index 0: the call is the candidate's, made after its answer
     * was judged, so that the page, which counts a failed providerCall against the candidate it names, counts none.
     */
    internal fun report(
        jobContext: JobContext,
        plan: DesignPlan,
        looker: DesignLooker,
        index: Int,
        attempt: Int,
        ms: Long,
        renders: List<LookRender>,
        result: LookResult
    ) {
        val seconds = "%.1f".format(Locale.ROOT, ms / 1000.0)
        val provider = looker.id.replaceFirstChar { it.uppercase() }

        val failure = when (result) {
            is LookClean, is LookFound -> null
            is LookUnusable -> result.sentence
            is LookFailed -> result.sentence
            is LookRateLimited -> "$provider returned HTTP 429"
        }

        if (result is LookRateLimited)
            plan.rateLimited = plan.rateLimited ?: "$provider returned HTTP 429, so the studio sent no more requests."

        val message = if (failure == null) {
            "$provider looked at layout $index in $seconds s."
        } else {
            "$provider did not look at layout $index after $seconds s: $failure"
        }

        calls.emitProviderCall(
            jobContext = jobContext,
            message = message,
            provider = looker.id,
            model = looker.model,
            index = 0,
            attempt = attempt,
            ms = ms,
            schemaDropped = false,
            failure = failure,
            facts = result.facts,
            kind = "look",
            pictures = renders.size,
            thinking = looker.thinkingLevel
        ) { put("layout", index) }

        val seen = (result as? LookFound)?.findings.orEmpty()

        val answer = when (result) {
            is LookClean -> buildJsonObject { put("faults", JsonArray(emptyList())) }.toString()
            is LookFound -> buildJsonObject {
                val shown = result.findings.map {
                    buildJsonObject {
                        put("picture", it.picture)
                        put("fault", it.fault.word)
                    }
                }
                put("faults", JsonArray(shown))
            }.toString()
            else -> ""
        }

        val outcome = when (result) {
            is LookClean -> "clean"
            is LookFound -> "faults"
            is LookUnusable -> "unusable"
            is LookFailed -> "failed"
            is LookRateLimited -> "limited"
        }

        val problems = if (result is LookFound) {
            seen.map {
                val render = renders[it.picture - 1]

                lookRepairSentence(it.fault, render.shape, render.size)
            }
        } else {
            listOfNotNull(failure)
        }

        val secrets = secretSource.secretValues()
        val file = LayoutAnswerFile(
            promptVersion = LOOK_PROMPT_VERSION,
            provider = looker.id,
            model = looker.model,
            userPrompt = redactSecrets(lookPrompt(renders.map { it.size }), secrets),
            answer = redactSecrets(answer, secrets),
            outcome = outcome,
            problems = problems.map { redactSecrets(it, secrets) }.take(MAX_REASONS),
            schemaMode = "jsonOnly",
            schemaRefusal = null,
            kind = "look",
            pictures = renders.map { it.picture.label },
            thinkingLevel = looker.thinkingLevel
        )

        layouts.writeAnswer(
            jobId = jobContext.jobId,
            number = index,
            attempt = attempt,
            record = file
        )
    }
}
