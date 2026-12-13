package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.slotSentenceName
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.render.turnedAbout
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.asksTilt
import io.github.clacy44.creative.pipeline.template.plan.rules.tintGroundProblems
import java.util.Locale
import kotlin.math.abs

/** px: how far the product's box may differ between the level build and the tilted one (the same box, as far as a person can see). */
private const val PRODUCT_SAME_PX = 0.5

/** px: how far a turned headline's ink may reach past the safe area and still be inside it, as the check of the safe area reads it. */
private const val SAFE_AREA_TOLERANCE_PX = 1.0

/** px: how far the tilted headline may be smaller than the share of the level one it keeps and still keep it (rounding of the fit). */
private const val SIZE_TOLERANCE_PX = 0.01

private const val HEADLINE_SLOT = "headline"

private const val PRODUCT_SLOT = "product"

/** The sentence that begins every note of a headline that stayed level, so that the notes read as one voice. */
private const val STAYS_LEVEL = "The headline stays level:"

/**
 * The build of [template] at [format] that the engine draws: the level build, which [floorDecided] decides, or, where the template asks
 * for an angle and the size may take it, the build with the angle, kept only if it costs the creative nothing (the conditions of
 * [tiltFault]); the room at the seam is decided before and level, and the angle is tried on the build that kept ([tiltedFrom]); otherwise the level build with the reason in its origin's tilt note. The angle is decided last and for each build,
 * so that what the plan's stages measure is the level headline (Template.planReading) and a level plan builds as it always did.
 * Every build it starts, the level one, the room's and the tilted one, carries the same [options]. [keep] is the share of the level headline's size that a tilted one must keep ([TILT_KEEP]).
 */
internal fun tiltDecided(
    template: Template,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    options: BuildOptions = BuildOptions(),
    keep: Double = TILT_KEEP,
    minBannerHeight: Int = TILT_MIN_BANNER_HEIGHT
): BuildResult {
    // The room at the seam is decided first, level; the angle is tried on the build that decision kept, with the same words columns (tiltedFrom).
    val (chosen, level, room) = floorRoomDecided(template, format, content, tokens, fonts, options)

    if (!tiltsAt(template, format, minBannerHeight))
        return level

    val levelDocument = (level as? BuildResult.Built)?.document ?: return level
    val tilted = tiltedFrom(chosen, format, content, tokens, fonts, room, options)
    val context = RenderContext(tokens, fonts, { null }, Locale.forLanguageTag(content.locale))
    val fault = tiltFault(levelDocument, tilted, format, context, keep) ?: return tilted

    return BuildResult.Built(levelDocument.copy(origin = levelDocument.origin?.copy(tiltNote = fault)))
}

/**
 * Whether the build [tiltDecided] draws at [format] has its headline turned: what a reader that lays the copy out again (heroCropperAt) must
 * lay it out as, so that what it reads is the build that is drawn. False without a build, and for a template that does not ask for an angle,
 * which is not built here.
 */
internal fun drawnTilted(template: Template, format: Format, content: CreativeContent, tokens: BrandTokens, fonts: FontRegistry): Boolean {
    if (!template.asksTilt())
        return false

    val document = (tiltDecided(template, format, content, tokens, fonts) as? BuildResult.Built)?.document ?: return false

    return document.headline()?.let { it.rotation != 0.0 } == true
}

/**
 * Whether the headline of [template] at [format] is tried at an angle: its layout asks for it, and the size is not a strip or a wide
 * banner under [minBannerHeight] px tall, whose rows the turned block would cost too much.
 */
private fun tiltsAt(template: Template, format: Format, minBannerHeight: Int): Boolean {
    val setup = layoutSetupOf(template, format)
    val shape = aspectClassOf(setup.format)
    val layout = setup.template.layouts[shape] ?: return false
    val shortBanner = shape == AspectClass.WIDE && setup.format.height < minBannerHeight

    return layout.asksTilt() && shape != AspectClass.STRIP && !shortBanner
}

private fun CreativeDocument.headline(): Layer.Text? = layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == HEADLINE_SLOT }

private fun px(value: Double): String = String.format(Locale.ROOT, "%.0f", value)

/**
 * The first condition that the build with the angle ([tilted]) fails against the [level] build, as the sentence of the origin's note; null
 * when it keeps all of them: it builds, the headline has no more lines than the level one and is no smaller than [keep] of its level size, every
 * layer of the level build is still drawn, no slot is squeezed that was not, the product's box is the same, the turned ink lies inside the
 * safe area, and it adds no "copy too close" finding and no finding of words on a tinted photograph.
 */
internal fun tiltFault(level: CreativeDocument, tilted: BuildResult, format: Format, context: RenderContext, keep: Double): String? {
    val document = (tilted as? BuildResult.Built)?.document ?: return "$STAYS_LEVEL turned, it does not fit this size."
    val before = level.headline() ?: return null
    val after = document.headline() ?: return "$STAYS_LEVEL turned, it is left out."

    val linesBefore = measureLayer(before, context).text?.lines ?: 0
    val linesAfter = measureLayer(after, context).text?.lines ?: 0

    if (linesAfter > linesBefore)
        return "$STAYS_LEVEL turned, it would take $linesAfter lines and it takes $linesBefore level."

    if (after.fontSize < keep * before.fontSize - SIZE_TOLERANCE_PX) {
        val share = (keep * 100).toInt()

        return "$STAYS_LEVEL turned, it would be set at ${px(after.fontSize)} px and it is set at ${px(before.fontSize)} px level, under the $share percent it keeps."
    }

    val missing = level.layers.filter { layer -> document.layers.none { it.id == layer.id } }

    if (missing.isNotEmpty()) {
        val names = missing.map { slotSentenceName(it.slot ?: it.id) }

        return "$STAYS_LEVEL turned, it would leave out ${names.joinToString(", ")}, which ${if (names.size == 1) "is" else "are"} drawn level."
    }

    val squeezedBefore = level.origin?.squeezed.orEmpty().map { it.slot }
    val squeezedMore = document.origin?.squeezed.orEmpty().map { it.slot }.filter { it !in squeezedBefore }

    if (squeezedMore.isNotEmpty())
        return "$STAYS_LEVEL turned, it would squeeze ${squeezedMore.joinToString(", ")} below the layout's minimum."

    if (!sameBox(level.layers.firstOrNull { it.slot == PRODUCT_SLOT }, document.layers.firstOrNull { it.slot == PRODUCT_SLOT }))
        return "$STAYS_LEVEL turned, it would move or resize the product."

    val ink = turnedAbout(measureLayer(after, context).bounds, after)
    val safe = document.artboard.safeArea

    val inside =
        ink.x >= safe.left - SAFE_AREA_TOLERANCE_PX &&
        ink.y >= safe.top - SAFE_AREA_TOLERANCE_PX &&
        ink.x + ink.width <= document.artboard.width - safe.right + SAFE_AREA_TOLERANCE_PX &&
        ink.y + ink.height <= document.artboard.height - safe.bottom + SAFE_AREA_TOLERANCE_PX

    if (!inside)
        return "$STAYS_LEVEL turned, it would reach outside the safe area."

    val closeBefore = overlapProblems(level, context, format).map { it.substringBefore(" are ") }
    val closer = overlapProblems(document, context, format).filter { it.substringBefore(" are ") !in closeBefore }

    if (closer.isNotEmpty())
        return "$STAYS_LEVEL turned, it would bring copy too close: ${closer.first()}."

    val tintBefore = tintGroundProblems(level, context)

    if (tintGroundProblems(document, context).any { it !in tintBefore })
        return "$STAYS_LEVEL turned, its words would lie on a tinted photograph that they do not read on."

    return null
}

private fun sameBox(a: Layer?, b: Layer?): Boolean {
    if (a == null || b == null)
        return a == null && b == null

    return abs(a.x - b.x) <= PRODUCT_SAME_PX &&
        abs(a.y - b.y) <= PRODUCT_SAME_PX &&
        abs(a.width - b.width) <= PRODUCT_SAME_PX &&
        abs(a.height - b.height) <= PRODUCT_SAME_PX
}
