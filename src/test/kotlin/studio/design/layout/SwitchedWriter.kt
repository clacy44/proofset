package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.generate.AnswerSchema
import io.github.clacy44.creative.pipeline.generate.LayoutReply
import io.github.clacy44.creative.pipeline.generate.LayoutWriter
import io.github.clacy44.creative.pipeline.generate.PromptPicture

/** The writer the studio holds for a whole replay: it forwards to the writer of the job that is running. */
internal class SwitchedWriter : LayoutWriter {
    @Volatile var current: ReplayWriter? = null

    override val id: String get() = checkNotNull(current).id
    override val model: String get() = checkNotNull(current).model
    override val thinkingLevel: String? get() = current?.thinkingLevel

    override suspend fun write(
        system: String,
        prompt: String,
        pictures: List<PromptPicture>,
        thinking: String?,
        schema: AnswerSchema
    ): LayoutReply = checkNotNull(current).write(system, prompt, pictures, thinking, schema)
}
