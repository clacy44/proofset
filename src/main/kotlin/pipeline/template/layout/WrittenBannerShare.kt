package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.Origin
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.layout.seam.subjectBox
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.judgedFaults
import java.util.Locale
import kotlin.math.abs

/** px squared: the rounding of two areas, so that two areas count as equal. */
private const val AREA_SLACK = 1e-6

/**
 * The build of a wide banner the plan wrote ([writesRoomyBanner]) that its photograph's room leads to: the widest share of the width, from
 * [WIDE_ROOM_SHARE] down in steps of [BANNER_SHARE_STEP] to the first one above the photograph's own, at which the build keeps what the build with the option off draws
 * ([firstLackOf]); else the build with the option off, because the words' columns run to the logo's side give nothing where the photograph does not grow, and leave
 * more of the frame empty. [judged] is the template the judges read. The same copy always gives the same share. Only the finished build asks for this ([roomyDecided]); the build the
 * plan's stages read has the option off and never reaches it.
 */
internal fun writtenRoomed(
    judged: Template,
    laid: Template,
    layout: ClassLayout,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    options: BuildOptions,
    tilted: Boolean
): Level {
    val plain = buildWithRetries(
        template = laid,
        format = format,
        content = content,
        tokens = tokens,
        fonts = fonts,
        bannerShare = null,
        options = options.roomy(false),
        tilted = tilted
    )

    if (plain !is BuildResult.Built)
        return Level(plain, null, options.roomy(false))

    val context = RenderContext(tokens, fonts, { null }, Locale.forLanguageTag(content.locale))
    val shares = layout.ownPictureShare(frameOf(format))?.let { writtenShares(it, AspectClass.WIDE) }.orEmpty()

    for (share in shares) {
        val tried = buildWithRetries(
            template = laid,
            format = format,
            content = content,
            tokens = tokens,
            fonts = fonts,
            bannerShare = share,
            options = options,
            tilted = tilted
        )

        if (tried is BuildResult.Built && tried.document.firstLackOf(plain.document, judged, format, content, context) == null)
            return Level(tried, share, options)
    }

    return Level(plain, null, options.roomy(false))
}

/**
 * What this document, a build of a wide banner with its photograph grown by the room of [writtenRoomed], lacks against [plain], the same build with the option off, as a sentence; null when it lacks nothing,
 * which is the one predicate the engine admits a build by and the tests check it with. It lacks something when: the headline or the button is smaller (to [HEADLINE_TOLERANCE] px); a
 * slot is left out that [plain] does not leave out, or the other way (so that every sentence the proof tells of [plain] stays true of this), or one is squeezed that [plain] does not squeeze (a slot
 * that [plain] squeezes and this does not is better, and what the proof says of it stays a limit); the strip's note differs; the product's
 * place is not known, or its drawn area is not larger (the photograph grew); the logo meets the photograph where it did not; the logo's box is not the box of [plain]'s
 * (the logo keeps its seat); in a skyscraper, the photograph's foot stands nearer the first line of words than [tallWindowGap]; its plate, as drawn, stands nearer a line of words or the button than the words' gap ([isNearWords]); the legal line stands nearer its button than in [plain] (the finish never moves it nearer); or the judges ([judgedFaults]) find, in
 * the document as a person sees it ([plateAsDrawn]), anything that they do not find in [plain] as seen the same way (so a photograph that [plain] already cuts is never widened into a worse cut).
 */
internal fun CreativeDocument.firstLackOf(
    plain: CreativeDocument,
    judged: Template,
    format: Format,
    content: CreativeContent,
    context: RenderContext
): String? {
    if (!noSmaller(headlineSize(), plain.headlineSize(), HEADLINE_TOLERANCE))
        return "the headline is smaller"

    if (!noSmaller(buttonSize(), plain.buttonSize(), HEADLINE_TOLERANCE))
        return "the button is smaller"

    if (slots { it.dropped.map { slot -> slot.slot } } != plain.slots { it.dropped.map { slot -> slot.slot } })
        return "it leaves out other slots"

    if (!plain.slots { it.squeezed.map { slot -> slot.slot } }.containsAll(slots { it.squeezed.map { slot -> slot.slot } }))
        return "it squeezes other slots"

    if (origin?.stripNote != plain.origin?.stripNote)
        return "its strip note differs"

    val now = drawnProductArea(content)
    val was = plain.drawnProductArea(content)

    if (now == null || was == null || now <= was + AREA_SLACK)
        return "the product is not drawn larger where the photograph grew"

    if (logoMeetsPhotograph() && !plain.logoMeetsPhotograph())
        return "the logo meets the photograph"

    if (!logoBox().sameAs(plain.logoBox()))
        return "its logo's box is not the one the build with the option off draws"

    val drawn = plateAsDrawn(judged, this, content)

    if (isNearWords(drawn))
        return "its plate stands nearer a word than the words' gap"

    if (aspectClassOf(format) == AspectClass.SKYSCRAPER) {
        val foot = photographFoot()
        val top = firstWordTop()

        if (foot != null && top != null && foot + tallWindowGap(frameOf(format)) > top + GAP_SLACK_PX)
            return "the photograph's foot stands nearer the words than their gap"
    }

    val gap = legalGapUnderButton()
    val gapWas = plain.legalGapUnderButton()

    if (gap != null && gapWas != null && gap < gapWas - GAP_SLACK_PX)
        return "the legal line stands nearer its button"

    val found = judgedFaults(judged, format, content, drawn, context)
    val had = judgedFaults(judged, format, content, plateAsDrawn(judged, plain, content), context)

    return (found - had).firstOrNull()?.let { "the judges find ($it) that the build with the option off does not" }
}

/** The slots [pick] reads from this document's origin, as a set. */
private fun CreativeDocument.slots(pick: (Origin) -> List<String>): Set<String> = origin?.let(pick).orEmpty().toSet()

/**
 * The area of the product as this document draws it: the Product layer's of a cut-out pair; else the box of the located subject of [content] in the hero layer's own crop;
 * null where nothing says where the product is.
 */
internal fun CreativeDocument.drawnProductArea(content: CreativeContent): Double? {
    layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "product" }?.let { return it.width * it.height }

    val subject = content.heroSubject ?: return null
    val hero = layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "hero" } ?: return null
    val box = subjectBox(subject, layerBox(hero), hero.crop)

    return box.width * box.height
}

/** px: how much nearer the legal line may stand to its button than in the build it is compared with and still count as the same gap. */
private const val GAP_SLACK_PX = 0.01

/** The gap, in px, between the button and the legal line under it, or null where the legal line does not stand under the button (the same reading the review of the finish makes). */
private fun CreativeDocument.legalGapUnderButton(): Double? {
    val button = layers.firstOrNull { it is Layer.Cta } ?: return null
    val legal = layers.firstOrNull { it.slot == "legal" } ?: return null
    val under = legal.y >= button.y + button.height - 0.5 && legal.x < button.x + button.width && button.x < legal.x + legal.width

    return if (under) legal.y - (button.y + button.height) else null
}

/** The box of the logo of this document, or null where it has none. */
private fun CreativeDocument.logoBox(): Box? = layers.filterIsInstance<Layer.Logo>().firstOrNull()?.let(::layerBox)

/** Whether this box is [other], to [GAP_SLACK_PX] px on every side; two absent boxes are the same. */
private fun Box?.sameAs(other: Box?): Boolean =
    if (this == null || other == null) this == other
    else abs(x - other.x) <= GAP_SLACK_PX && abs(y - other.y) <= GAP_SLACK_PX && abs(width - other.width) <= GAP_SLACK_PX && abs(height - other.height) <= GAP_SLACK_PX

/** Whether the logo's box meets the photograph's window in this document. */
private fun CreativeDocument.logoMeetsPhotograph(): Boolean {
    val logo = layers.filterIsInstance<Layer.Logo>().firstOrNull() ?: return false
    val photograph = layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "hero" || it.slot == "backdrop" } ?: return false

    return layerBox(logo).overlaps(layerBox(photograph))
}

/** Whether [now] is no smaller than [was] less [slack]; a part [was] did not draw asks nothing, and a part it drew that [now] does not is smaller. */
private fun noSmaller(now: Double?, was: Double?, slack: Double): Boolean = was == null || (now != null && now >= was - slack)

private fun CreativeDocument.buttonSize(): Double? = layers.filterIsInstance<Layer.Cta>().firstOrNull()?.fontSize
