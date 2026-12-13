package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.generate.DesignLooker
import io.github.clacy44.creative.pipeline.generate.LookClean
import io.github.clacy44.creative.pipeline.generate.LookFinding
import io.github.clacy44.creative.pipeline.generate.LookFound
import io.github.clacy44.creative.pipeline.generate.LookResult
import io.github.clacy44.creative.pipeline.generate.PromptPicture
import io.github.clacy44.creative.pipeline.generate.lookFaultOf
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The looker of a replay: it serves the recorded look answers of [job] in the order of their candidates, one to each look,
 * and says the pictures are clean when the record has no more.
 */
internal class ReplayLooker(
    job: RecordedJob
) : DesignLooker {

    override val id: String = job.provider
    override val model: String = job.model
    override val thinkingLevel: String = job.looks.firstOrNull()?.thinking ?: "low"

    private val queue = ConcurrentLinkedQueue(job.looks)

    /** The number of looks served from the record and the number that found the record empty. */
    val served = CopyOnWriteArrayList<String>()

    override suspend fun look(pictures: List<PromptPicture>, sizes: List<String>): LookResult {
        val recorded = queue.poll()

        if (recorded == null) {
            served += "look: the record has no more; clean"

            return LookClean()
        }

        served += "look of candidate ${recorded.candidate}: from the record"
        val faults = Json.parseToJsonElement(recorded.answer).jsonObject["faults"]?.jsonArray.orEmpty()
        val findings = faults.mapNotNull { fault ->
            val picture = fault.jsonObject["picture"]?.jsonPrimitive?.content?.toIntOrNull()
            val kind = fault.jsonObject["fault"]?.jsonPrimitive?.content?.let(::lookFaultOf)

            if (picture == null || kind == null) null else LookFinding(picture, kind)
        }

        return if (findings.isEmpty()) LookClean() else LookFound(findings)
    }
}
