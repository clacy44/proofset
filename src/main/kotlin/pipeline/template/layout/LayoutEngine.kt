package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template

internal const val BADGE_MARGIN = 0.012 // of u: how close a badge may come to the copy
// of the width: the strip of a widened banner picture, beside its inner edge, that the product stays out of
internal const val PRODUCT_EDGE_BAND = 0.06

private val bannerSlotPattern = Regex("banner-\\d+(-m\\d+|-arc\\d+)?")

/**
 * True when [slot] is the slot of a device a plan adds to a banner (plan/PlanBanner.kt): "banner-3", "banner-3-m2" (a
 * small shape of a mark), "banner-3-arc2".
 */
internal fun isBannerSlot(slot: String?): Boolean = slot != null && bannerSlotPattern.matches(slot)

// The Product's soft shadow, in fractions of u (the artboard's shorter side); Shadow's offset and blur are artboard
// pixels, its blur the full reach of the fade.
internal const val PRODUCT_SHADOW_COLOR = "#000000"
internal const val PRODUCT_SHADOW_DROP = 0.012
internal const val PRODUCT_SHADOW_BLUR = 0.03
internal const val PRODUCT_SHADOW_OPACITY = 0.28

/**
 * Lays out one creative: template + format + content + brand to a document, or the reason it does not fit. Build order,
 * which is also the layer order: background, shapes below the hero, hero, shapes above it, logo, the text stacks, badge
 * (C.4). A creative whose content names the product alone and a backdrop has those two pictures, the Backdrop then the
 * Product, where the hero would be. Text is fitted by [fitStack]; whatever the layout leaves out is listed in the
 * document's origin.
 */
fun buildDocument(
    template: Template,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry
): BuildResult {
    if (template.virtualFrame && format.safeArea != null)
        return buildInVirtualFrame(template, format, content, tokens, fonts)

    val first = buildWithRetries(
        template = template,
        format = format,
        content = content,
        tokens = tokens,
        fonts = fonts,
        bannerShare = null
    )
    val shape = aspectClassOf(format.width, format.height)
    val layout = template.layouts[shape]
    val picture = layout?.bannerPicture

    if (first !is BuildResult.Built || layout == null || picture == null)
        return first

    // A banner of a made design asks for a larger picture (BannerShare.kt). The share is decided for this copy and
    // locale against the headline the build above gave it: the widest share, from the largest the layout names down, at
    // which the headline is as large, and no slot is left out or squeezed that the build above kept, so the same copy
    // always gives the same share.
    val frame = frameOf(format)
    val family = layout.familyPictureShare(frame) ?: return first

    if (family >= picture.maxShare)
        return first

    val floor = (first.document.headlineSize() ?: return first) * BANNER_HEADLINE_KEEP

    for (share in bannerShares(picture, family)) {
        val tried = buildWithRetries(
            template = template,
            format = format,
            content = content,
            tokens = tokens,
            fonts = fonts,
            bannerShare = share
        )

        if (tried !is BuildResult.Built)
            continue

        val headlineKept = tried.document.headlineSize()?.let { it >= floor - HEADLINE_TOLERANCE } == true

        if (headlineKept && tried.document.leavesNoMoreThan(first.document))
            return tried
    }

    return first
}

/**
 * The share of its size the headline must keep in a build with a larger picture, against the build without it. The
 * references' strips set the headline's capital height at .20 to .45 of the strip's height and the made designs' is .25
 * to .30 today, so 85 percent of today stays inside that range. Measured on the example brands, both languages: at 1.0
 * the picture reaches the target share (a quarter of the width on a strip, three tenths on a wide banner) in 26 of 32
 * builds at 728 by 90, 24 of 32 at 970 by 250, 22 of 32 at 600 by 200 and 24 of 32 at 1920 by 640; at 0.8 in every one
 * of those; at 0.85 in every one but the six builds of MigaSol's Spanish headlines at 728 by 90, which stop at 20
 * percent.
 */
internal const val BANNER_HEADLINE_KEEP = 0.85

/**
 * px: how much smaller than the build without the larger picture a headline may be and still count as the same size.
 */
private const val HEADLINE_TOLERANCE = 0.01

private fun CreativeDocument.headlineSize(): Double? = layers
    .filterIsInstance<Layer.Text>()
    .firstOrNull { it.slot == "headline" }
    ?.fontSize

/**
 * Whether this document leaves out or squeezes no slot [other] does not: the badge, which a picture that grows may
 * cover, is the one slot allowed to go.
 */
private fun CreativeDocument.leavesNoMoreThan(other: CreativeDocument): Boolean {
    val left = origin?.dropped.orEmpty().map { it.slot }.filter { it != "badge" }
    val had = other.origin?.dropped.orEmpty().map { it.slot }

    val squeezed = origin?.squeezed.orEmpty().map { it.slot }
    val squeezedBefore = other.origin?.squeezed.orEmpty().map { it.slot }

    return had.containsAll(left) && squeezedBefore.containsAll(squeezed)
}

/** The retries of a build whose widened logo crowded the copy: the flags each sets on its builder. */
private enum class LayoutTry(
    val raiseWidenedLogo: Boolean = false,
    val besideWidenedLogo: Boolean = false,
    val lowStripFloor: Boolean = false
) {

    RAISED(raiseWidenedLogo = true),
    BESIDE(besideWidenedLogo = true),
    RAISED_LOW_STRIP(raiseWidenedLogo = true, lowStripFloor = true),
    BESIDE_LOW_STRIP(besideWidenedLogo = true, lowStripFloor = true)
}

/**
 * One build of the creative with the retries below, for a picture of [bannerShare] of the width (null: the layout as it
 * is). A logo that had to be widened can crowd the copy. The tries run in this order and the first that builds is the
 * result, so a build that succeeds at an earlier try never changes: the logo set against the top of its box (it leaves
 * the copy more height), then the copy beside the logo instead of under it, then on a strip class format under 60 px
 * tall the headline down to 8 px, the same two ways again.
 */
private fun buildWithRetries(
    template: Template,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    bannerShare: Double?
): BuildResult {
    val builder = LayoutBuilder(template, format, content, tokens, fonts, bannerShare = bannerShare)
    val first = builder.run()

    if (first !is BuildResult.Failed || !builder.logoWidened)
        return first

    val lowStrip = format.height < LOW_STRIP_HEIGHT && aspectClassOf(format.width, format.height) == AspectClass.STRIP

    for (retry in LayoutTry.entries) {
        if (retry.lowStripFloor && !lowStrip)
            return first

        val retried = LayoutBuilder(
            template = template,
            format = format,
            content = content,
            tokens = tokens,
            fonts = fonts,
            raiseWidenedLogo = retry.raiseWidenedLogo,
            besideWidenedLogo = retry.besideWidenedLogo,
            lowStripFloor = retry.lowStripFloor,
            bannerShare = bannerShare
        ).run()

        if (retried is BuildResult.Built)
            return retried
    }

    return first
}
