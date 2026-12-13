package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.generate.PromptPicture

/**
 * One request to the writer: its [text] and its [pictures], in the order they are sent. A repair request after a plan
 * that was refused starts with the drawings of that plan, then the campaign's photographs; [renderMs] is the time those
 * drawings took, null when none were made.
 */
internal class RepairRequest(
    val text: String,
    val pictures: List<PromptPicture>,
    val renderMs: Long? = null
)
