package io.github.clacy44.creative.pipeline.template.plan.truth

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocumentFinishedWith
import io.github.clacy44.creative.pipeline.template.layout.layoutArtboardOf
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import kotlinx.coroutines.CancellationException

/**
 * What the sizes of [formats] that fall in each class of [shapes] draw of their devices, as [accepted] is built with each of [contents], the
 * words and pictures of the creatives the campaign draws (the builds the person gets, not the proof's). A class has one reading for each size
 * of it and each of the contents. A build that fails is left out; each size is built once for each of the contents.
 */
internal fun deviceReadings(
    accepted: AcceptedPlan,
    formats: List<Format>,
    contents: Collection<CreativeContent>,
    tokens: BrandTokens,
    fonts: FontRegistry,
    shapes: Set<AspectClass>
): Map<AspectClass, List<SizeReading>> = shapes.associateWith { shape ->
    formats.filter { layoutClassOf(accepted.template, it) == shape }.flatMap { format ->
        contents.mapNotNull { content ->
            finishedFor(accepted, format, content, tokens, fonts)?.let { document -> readDevices(document, "${format.width}x${format.height}", layoutArtboardOf(accepted.template, format)) }
        }
    }
}

/** [accepted] built at [format] as the studio draws it for a person (the finish included), or null where it does not build. */
private fun finishedFor(accepted: AcceptedPlan, format: Format, content: CreativeContent, tokens: BrandTokens, fonts: FontRegistry): CreativeDocument? = try {
    (buildDocumentFinishedWith(accepted.template, format, content, tokens, fonts) as? BuildResult.Built)?.document
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}
