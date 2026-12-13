package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.generate.DesignLooker
import io.github.clacy44.creative.pipeline.generate.LookResult
import io.github.clacy44.creative.pipeline.generate.PromptPicture

/** The looker the studio holds for a whole replay: it forwards to the looker of the job that is running. */
internal class SwitchedLooker : DesignLooker {
    @Volatile var current: ReplayLooker? = null

    override val id: String get() = checkNotNull(current).id
    override val model: String get() = checkNotNull(current).model
    override val thinkingLevel: String get() = checkNotNull(current).thinkingLevel

    override suspend fun look(pictures: List<PromptPicture>, sizes: List<String>): LookResult = checkNotNull(current).look(pictures, sizes)
}
