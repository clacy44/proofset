package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument

/** The slots a built story leaves out or squeezes, over every story size of [stories]. */
internal fun leftOutAt(template: Template, stories: List<Format>, content: CreativeContent, tokens: BrandTokens, fonts: FontRegistry): Set<String> =
    stories.flatMap { format ->
        when (val built = buildDocument(template, format, content, tokens, fonts)) {
            is BuildResult.Built -> built.document.origin?.let { origin -> origin.dropped.map { it.slot } + origin.squeezed.map { it.slot } }.orEmpty()
            else -> listOf("${format.id} is not built")
        }
    }.toSet()
