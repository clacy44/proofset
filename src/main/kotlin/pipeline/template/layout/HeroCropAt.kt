package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.HeroSubject
import io.github.clacy44.creative.pipeline.template.layout.seam.closerAdmits
import io.github.clacy44.creative.pipeline.template.layout.seam.closerClearance
import io.github.clacy44.creative.pipeline.template.layout.seam.closerCrop
import io.github.clacy44.creative.pipeline.template.layout.seam.closerKeepIn
import io.github.clacy44.creative.pipeline.template.layout.seam.heroCrop
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.HeroWindow
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowOf

/**
 * The crop the builder draws the single photograph of [content] with at [format] when the template's own pair is [base]
 * (its focus and its zoom): the one [heroCrop] gives, which a layout with a seam moves clear of the seam's band when
 * the content says where the product is (and keeps off the badge the builder places), and is [base] itself otherwise, drawn closer on a small located product
 * where the build does ([closerCrop]). The layout is the one [buildDocument] lays out
 * at the size (the virtual frame's for a template that takes one), with the headline at its angle where the drawn build has it. Null when the template has no layout, or no picture
 * window, at that size. A caller that asks for many pairs at one size asks [heroCropperAt] once instead (and reads the window of the built document, which this builds).
 */
internal fun heroCropAt(
    template: Template,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    base: Crop
): Crop? {
    val cropper = heroCropperAt(template, format, content, tokens, fonts)
    val built = (buildDocument(template, format, content, tokens, fonts) as? BuildResult.Built)?.document
    val window = built?.let {
        heroWindowOf(document = it, shape = layoutClassOf(template, format), where = format.name, artboard = layoutArtboardOf(template, format))
    }

    return if (window == null) cropper.planned(base) else cropper.drawn(base, window)
}

/**
 * What the crop of the single photograph is at one size, for every pair: [planned] is the template's own crop for the pair (the one [heroCrop] gives, moved clear of the seam), the crop the plan has; [drawn]
 * is the crop the build draws, which is [planned] drawn closer on a small located product ([closerCrop]) where [closer] holds the product's subject, from the window as the built document has it.
 */
internal class HeroCropper(
    private val at: (Crop) -> Crop?,
    private val closer: HeroSubject?,
    private val clearance: Double,
    private val keepIn: Box? = null
) {

    /** The plan's crop for the pair [base]; null when the template has no layout, or no picture window, at this size. */
    fun planned(base: Crop): Crop? = at(base)

    /** The crop the build draws for the pair [base] in [window] (the window of the document it built); null when the template has none at this size. */
    fun drawn(base: Crop, window: HeroWindow): Crop? {
        val plain = at(base) ?: return null
        val subject = closer ?: return plain

        return closerCrop(window, subject, plain, clearance, null, keepIn) ?: plain
    }
}

/**
 * What [heroCropAt] is, planned and drawn, for every pair at one size: the layout of the size, the builder and the placing of the copy depend
 * on the template, the size and the content, and not on the pair, so they are made once, when this is called, and each
 * pair asked of the result is answered by [heroCrop] alone. The result is null for every pair when the template has no
 * layout, or no picture window, at that size.
 */
internal fun heroCropperAt(
    template: Template,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry
): HeroCropper {
    val setup = layoutSetupOf(template, format)
    val built = setup.format
    val laid = if (flooredAt(template, format) == null) setup.template else floorDecided(template, format, content, tokens, fonts).first
    val none = HeroCropper({ _ -> null }, null, 0.0)
    val layout = laid.layouts[aspectClassOf(built)] ?: return none
    val spec = layout.hero ?: return none
    // The copy is laid out as the build that is drawn lays it, level or at its angle, since the badge goes where the copy leaves room (tiltDecided), and with the retry that build takes where the plain one does not fit:
    // the logo set against the top of its box or the copy beside it, and a strip's column beside the logo ([buildWithRetries]), at the headline's floor under 60 px.
    val tilted = drawnTilted(template, format, content, tokens, fonts)
    val strip = aspectClassOf(built) == AspectClass.STRIP
    val low = strip && built.height < LOW_STRIP_HEIGHT
    fun builderWith(raise: Boolean = false, beside: Boolean = false, floor: Boolean = false, besideStrip: Boolean = false) =
        LayoutBuilder(laid, built, content, tokens, fonts, raiseWidenedLogo = raise, besideWidenedLogo = beside, lowStripFloor = floor, besideStrip = besideStrip, tiltHeadline = tilted)

    fun placed(candidate: LayoutBuilder): Boolean = try {
        candidate.placeCopy(layout)
        true
    } catch (_: LayoutAbort) {
        false // The words do not fit here.
    } catch (_: IllegalArgumentException) {
        false // A length or a box that cannot be placed at this size: the same.
    }

    var builder = builderWith()

    if (!placed(builder)) {
        val retries = buildList {
            if (builder.logoWidened) {
                add(builderWith(raise = true))
                add(builderWith(beside = true))

                if (low) {
                    add(builderWith(raise = true, floor = true))
                    add(builderWith(beside = true, floor = true))
                }
            }

            if (strip && laid.directed) {
                add(builderWith(floor = false, besideStrip = true))

                if (low)
                    add(builderWith(floor = true, besideStrip = true))
            }
        }
        // The first that places the copy is the build that is drawn; where none does no document is built at this size, and the crop is asked of the plain builder, with no badge.
        builder = retries.firstOrNull { placed(it) } ?: builder
    }

    val admitted = closerAdmits(BuildOptions(), laid, format, spec, content)

    return HeroCropper(
        at = { base -> builder.heroCrop(spec.copy(focusX = base.focusX, focusY = base.focusY, zoom = base.zoom), layout) },
        closer = if (admitted) content.heroSubject else null,
        clearance = closerClearance(format, builder.frame.u),
        keepIn = closerKeepIn(format, builder.frame.u)
    )
}
