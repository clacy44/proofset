package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import java.util.Locale

/** px: how much wider the photograph of the finished build must be than the plain build's to count as having grown. */
private const val GROWTH_PX = 0.5

/**
 * The first build of the finish of [template] at [format], and the options the rest of the finish builds with. A wide banner a directed plan wrote ([writesRoomyBanner]) is built twice: as its cells place
 * it, and with the room ([BuildOptions.roomy]): the words beside the logo and the photograph at the widest share that [writtenRoomed] admits, the closer drawing the window closer on its product as every
 * first build does. The second is kept, with its options, only where its photograph grew and it lacks nothing the first draws ([firstLackOf]), so that every judge's sentence about the first is true of what is drawn; it then
 * stands as the first build of the finish, and its crop is the crop the trials carry. Any other size, and [roomy] false, gives the one build as before.
 */
internal fun roomyDecided(
    template: Template,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    options: BuildOptions,
    roomy: Boolean
): Pair<BuildResult, BuildOptions> {
    val plain = tiltDecided(template, format, content, tokens, fonts, options.roomy(false))

    if (roomy && template.writesTallRoom(format))
        return windowFootDecided(template, format, content, tokens, fonts, options, plain)

    val asked = options.roomy(true)

    if (!roomy || !template.writesRoomyBanner(format, asked))
        return plain to options.roomy(false)

    val tried = tiltDecided(template, format, content, tokens, fonts, asked)

    if (plain !is BuildResult.Built || tried !is BuildResult.Built)
        return plain to options.roomy(false)

    val context = RenderContext(tokens, fonts, { null }, Locale.forLanguageTag(content.locale))
    val grew = tried.document.photographWidth() > plain.document.photographWidth() + GROWTH_PX
    val kept = grew && tried.document.firstLackOf(plain.document, template, format, content, context) == null

    return if (kept) tried to asked else plain to options.roomy(false)
}

/**
 * The first build of the finish of a skyscraper a directed plan wrote ([writesTallRoom]) and its options: [plain], the build as the plan's cells place it, or the build with the photograph's window drawn down
 * toward the first line of words ([BuildOptions.windowFoot]). The feet tried ([windowFeet]) are measured from that line less [tallWindowGap], the widest first; the first that grows the window and lacks nothing
 * [plain] draws ([firstLackOf]) is kept, with its options, and stands as the first build of the finish; else [plain].
 */
private fun windowFootDecided(
    template: Template,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    options: BuildOptions,
    plain: BuildResult
): Pair<BuildResult, BuildOptions> {
    val plainOptions = options.roomy(false)
    val document = (plain as? BuildResult.Built)?.document ?: return plain to plainOptions
    val own = document.photographFoot() ?: return plain to plainOptions
    val top = document.firstWordTop() ?: return plain to plainOptions
    val context = RenderContext(tokens, fonts, { null }, Locale.forLanguageTag(content.locale))

    for (foot in windowFeet(own, top - tallWindowGap(frameOf(format)))) {
        val asked = plainOptions.footed(foot)
        val tried = tiltDecided(template, format, content, tokens, fonts, asked) as? BuildResult.Built ?: continue

        if ((tried.document.photographFoot() ?: 0.0) > own + GROWTH_PX && tried.document.firstLackOf(document, template, format, content, context) == null)
            return tried to asked
    }

    return plain to plainOptions
}

private fun CreativeDocument.photographWidth(): Double =
    layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "hero" || it.slot == "backdrop" }?.width ?: 0.0
