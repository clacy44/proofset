package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.PICTURE_WINDOW_SLOTS
import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.layout.seam.closerAdmits
import io.github.clacy44.creative.pipeline.template.layout.seam.closerCarries
import io.github.clacy44.creative.pipeline.template.layout.seam.closerClearance
import io.github.clacy44.creative.pipeline.template.layout.seam.closerCrop
import io.github.clacy44.creative.pipeline.template.layout.seam.closerKeepIn
import io.github.clacy44.creative.pipeline.template.layout.seam.subjectBox
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.HeroWindow
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowOfLayers

// The crop a photograph is drawn closer at is decided once, by the build the plan's judges read. A build that is made again for the same size (a trial of the finish, a rebuild after the
// words of a saved creative were edited) takes that crop where it still stands on its own layers and decides anew only where it does not.

/** The index of the layer that is the photograph's window in [document]: its first visible image in a picture slot, as the build's last step finds it; -1 where there is none. */
internal fun heroAt(document: CreativeDocument): Int = document.layers.indexOfFirst { it is Layer.Image && it.slot in PICTURE_WINDOW_SLOTS && it.visible }

/** The window of [document]'s photograph at [format] as the closer reads it: the layers as they stand, over the whole artboard. Null where the document has no picture window. */
internal fun windowOf(document: CreativeDocument, format: Format): HeroWindow? {
    val frame = frameOf(format)

    return heroWindowOfLayers(document.layers, aspectClassOf(format), "", Box(x = 0.0, y = 0.0, width = frame.width, height = frame.height))
}

/** The clearance the closer keeps a product's padded box from everything that lies over the picture at [format] ([closerClearance]). */
internal fun clearanceOf(format: Format): Double = closerClearance(format, frameOf(format).u)

/** The part of the frame a drawn product box must lie in at [format] ([closerKeepIn]); null at a size with no band. */
internal fun keepInOf(format: Format): Box? = closerKeepIn(format, frameOf(format).u)

/** The crop the closer drew in [document], or null where it drew none (the document records the zoom of a window it drew closer). */
internal fun closerDrawn(document: CreativeDocument): Crop? {
    val at = heroAt(document)

    if (at < 0 || document.origin?.closerZoom == null)
        return null

    return (document.layers[at] as Layer.Image).crop
}

/** [document] with the photograph at [at] drawn with [crop], and the origin telling [zoom] as the zoom the closer drew (null for none). */
private fun CreativeDocument.cropped(at: Int, crop: Crop, zoom: Double?): CreativeDocument {
    val hero = layers[at] as Layer.Image

    return copy(layers = layers.toMutableList().also { it[at] = hero.copy(crop = crop) }, origin = origin?.copy(closerZoom = zoom))
}

/**
 * [result], a build of [template] with no closer, drawn with [crop], the crop the first build of the finish drew, where [crop] still stands against the layers of this build as the finish draws them (the plate
 * held off the frame's edges and cut back from the words and from the product at [crop], [platesClamped]) and draws the window closer than this build's own crop ([closerCarries]); else [result] as it is, which keeps the template's crop, so that the finish's rule that the pictures
 * stay as they were refuses a trial that would bring something within the closer's clearance of the product. A build that failed, one with no picture window and a creative with no located product are returned as they are.
 * The one measure it runs is counted in [counts].
 */
internal fun closerCarried(
    template: Template,
    format: Format,
    content: CreativeContent,
    result: BuildResult,
    crop: Crop,
    counts: BuildCounts?
): BuildResult {
    val document = (result as? BuildResult.Built)?.document ?: return result
    val subject = content.heroSubject ?: return result
    val at = heroAt(document)

    if (!template.directed || at < 0)
        return result

    val hero = document.layers[at] as Layer.Image
    val carried = document.cropped(at, crop, crop.zoom)
    val product = subjectBox(subject, Box(hero.x, hero.y, hero.width, hero.height), crop)
    val window = windowOf(platesClamped(carried, listOf(product)), format) ?: return result

    return if (closerCarries(window, subject, hero.crop, crop, clearanceOf(format), counts, keepInOf(format))) BuildResult.Built(carried) else result
}

/**
 * [result], a build of [template] with no closer, drawn with the crop that [saved] records the closer drew, where [saved] was made by the same design with the same photograph in the same window and the crop is
 * still carried on [result]'s layers ([closerCarried]); else [result] as it is. It is how a rebuild of a saved creative takes up the crop that the creative was judged with.
 */
internal fun closerCarriedFrom(
    template: Template,
    format: Format,
    content: CreativeContent,
    result: BuildResult,
    saved: CreativeDocument,
    counts: BuildCounts?
): BuildResult {
    val document = (result as? BuildResult.Built)?.document ?: return result
    val crop = closerDrawn(saved) ?: return result
    val at = heroAt(document)
    val was = saved.layers.getOrNull(heroAt(saved)) as? Layer.Image ?: return result

    if (at < 0 || saved.origin?.templateId != document.origin?.templateId)
        return result

    val hero = document.layers[at] as Layer.Image
    val same = was.asset == hero.asset && was.x == hero.x && was.y == hero.y && was.width == hero.width && was.height == hero.height

    return if (same) closerCarried(template, format, content, result, crop, counts) else result
}

/**
 * [plain], a build of [template] with no closer, as the production run draws the first build of the same creative: with its window drawn closer on its product by the closer's own rule, on [options] (the options
 * [plain] was decided with, the window's foot and the room among them) and the closer on. It is how a rebuild of a saved creative whose window is no longer the saved one, because the words changed, is judged
 * on the crop the production run draws for those words. [plain] where the build fails or the closer draws nothing.
 */
internal fun closerDrawnOn(
    template: Template,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    options: BuildOptions,
    plain: BuildResult
): BuildResult {
    val drawn = tiltDecided(template, format, content, tokens, fonts, options.withCloser())
    val document = (drawn as? BuildResult.Built)?.document ?: return plain

    return if (closerDrawn(document) != null) drawn else plain
}

/** Whether [saved] was made by the design that built [result] with the same photograph in its window, whatever the window's size, so that the crop the production run draws is the one it was saved with or its successor. */
internal fun sameCreativeAs(result: BuildResult, saved: CreativeDocument): Boolean {
    val document = (result as? BuildResult.Built)?.document ?: return false
    val was = saved.layers.getOrNull(heroAt(saved)) as? Layer.Image ?: return false
    val now = document.layers.getOrNull(heroAt(document)) as? Layer.Image ?: return false

    return saved.origin?.templateId == document.origin?.templateId && was.asset == now.asset
}

/** [finished], a build whose photograph was drawn with a carried crop, with the photograph drawn as it is in [plain], the build it was made from: the template's crop and the zoom [plain] tells. */
internal fun closerUndone(finished: BuildResult, plain: BuildResult): BuildResult {
    val document = (finished as? BuildResult.Built)?.document ?: return finished
    val before = (plain as? BuildResult.Built)?.document ?: return finished
    val at = heroAt(document)
    val was = heroAt(before)

    if (at < 0 || was < 0)
        return finished

    return BuildResult.Built(document.cropped(at, (before.layers[was] as Layer.Image).crop, before.origin?.closerZoom))
}

/**
 * [merged], a document the studio made of a fresh build with no closer and the creative's saved layers, with the crop of its photograph settled: the saved crop where it is the template's own, or the one the
 * closer drew in [saved] and it is still carried on the merged layers ([closerCarries]: clean, clear of the person's own layers and the boxes they moved, and no words over the window), else the closer's decision
 * from the template's crop on those layers. A saved crop that the closer did not draw and that is not the template's (a template that changed since) is not kept. A crop the person changed ([Layer.overrides] names it) is theirs and is never touched.
 * [saved] is the creative as it was saved, or null where the template is to decide anew (a design that was switched, a reset to the template). A photograph the person put in (not the campaign's hero) is not read by the
 * subject, so it keeps the saved crop where the window is the same and the template's otherwise.
 */
internal fun closerSettled(template: Template, format: Format, content: CreativeContent, merged: CreativeDocument, saved: CreativeDocument?): CreativeDocument {
    val setup = layoutSetupOf(template, format)
    val spec = setup.template.layouts[aspectClassOf(setup.format)]?.hero
    val subject = content.heroSubject
    val at = heroAt(merged)

    if (setup.virtual || spec == null || subject == null || at < 0)
        return merged

    // The window is admitted as the build drew it: a layout can leave the photograph's mask off at a size (a strip does), so the mask is the layer's own.
    val hero = merged.layers[at] as Layer.Image

    if (!closerAdmits(BuildOptions(), setup.template, format, spec.copy(mask = hero.mask), content))
        return merged

    if ("crop" in hero.overrides)
        return merged

    val samePlace = saved?.takeIf { it.origin?.templateId == merged.origin?.templateId }
        ?.layers
        ?.filterIsInstance<Layer.Image>()
        ?.firstOrNull { it.slot == hero.slot }
    val kept = samePlace?.takeIf { it.asset == hero.asset && it.x == hero.x && it.y == hero.y && it.width == hero.width && it.height == hero.height }

    if (hero.asset != content.hero)
        return if (kept != null) merged.cropped(at, kept.crop, merged.origin?.closerZoom) else merged

    val plain = hero.crop
    val window = windowOf(merged, format) ?: return merged
    val clearance = clearanceOf(format)

    if (kept != null && kept.crop == plain)
        return merged

    val drawn = saved?.let(::closerDrawn)

    if (kept != null && kept.crop == drawn && closerCarries(window, subject, plain, kept.crop, clearance, null, keepInOf(format)))
        return merged.cropped(at, kept.crop, kept.crop.zoom)

    val decided = closerCrop(window, subject, plain, clearance, null, keepInOf(format))

    return merged.cropped(at, decided ?: plain, decided?.zoom)
}
