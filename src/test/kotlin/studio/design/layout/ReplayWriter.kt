package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.generate.AnswerSchema
import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.generate.LayoutReply
import io.github.clacy44.creative.pipeline.generate.LayoutText
import io.github.clacy44.creative.pipeline.generate.LayoutWriter
import io.github.clacy44.creative.pipeline.generate.PromptPicture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/** The candidate a compose request is for, read from the line "CANDIDATE n OF m" the request carries. */
private val candidateLine = Regex("""CANDIDATE (\d+) OF""")

/**
 * The model of a replay: it answers from the records of [job] and from nothing else, so no call can leave the process.
 * The cast request gets the recorded cast answer, and the compose request of candidate n gets the recorded first answer of
 * candidate n. A repair request is not answered from the record: it fails as a call that could not be made, which ends the
 * candidate where it stood, refused at its first answer (the studio has already told that refusal when it asks for a repair).
 * With [only] set, the candidates it does not name are not answered either (the replay of a few candidates alone).
 */
internal class ReplayWriter(
    private val job: RecordedJob,
    private val only: Set<Int>? = null
) : LayoutWriter {

    override val id: String = job.provider
    override val model: String = job.model
    override val thinkingLevel: String? = job.answers.firstOrNull { it.kind == "compose" }?.thinking

    /** What was asked and how it was answered, in order, for the report. */
    val served = CopyOnWriteArrayList<String>()

    /** The first compose request of each candidate as the studio built it: its text and the labels of its pictures. */
    val requests = ConcurrentHashMap<Int, BuiltRequest>()

    override suspend fun write(
        system: String,
        prompt: String,
        pictures: List<PromptPicture>,
        thinking: String?,
        schema: AnswerSchema
    ): LayoutReply {
        if (schema == AnswerSchema.CAST) {
            val cast = job.cast ?: throw ImageGenerationException("The record holds no cast answer.")
            served += "cast: answered from the record"

            return LayoutText(cast.answer, schemaDropped = false)
        }

        val candidate = candidateLine.find(prompt)?.groupValues?.get(1)?.toInt()
        val recorded = candidate?.takeIf { only == null || it in only }?.let(job::first)

        if (isRepair(prompt) || recorded == null) {
            served += "candidate $candidate: a repair is not answered from the record; the call fails"
            throw ImageGenerationException("The replay answers from the record and holds no answer to this request.")
        }

        served += "candidate $candidate: first answer from the record"
        requests.putIfAbsent(candidate, BuiltRequest(prompt, pictures.map { it.label }))

        return LayoutText(recorded.answer, schemaDropped = false)
    }
}
