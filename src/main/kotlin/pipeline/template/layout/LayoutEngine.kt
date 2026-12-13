package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.layout.seam.isRiderSlot
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import java.util.Locale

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
 * which is also the layer order: background, shapes below the hero, hero, shapes above it, logo, the text stacks, badge.
 * A creative whose content names the product alone and a backdrop has those two pictures, the Backdrop then the
 * Product, where the hero would be. Text is fitted by [fitStack]; whatever the layout leaves out is listed in the
 * document's origin.
 */
fun buildDocument(
    template: Template,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry
): BuildResult = buildDocumentWith(template, format, content, tokens, fonts)

/** [buildDocument] with the [options] a test hands to the build; the options every other caller gets are the real ones. */
internal fun buildDocumentWith(
    template: Template,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    options: BuildOptions = BuildOptions()
): BuildResult = tiltDecided(template, format, content, tokens, fonts, options)

/**
 * The document as the studio draws it: [buildDocument]'s build with the finish that no fit reads. The logo's plate is held inside the frame and yields to the words, and the words are polished
 * (the legal line a gap under the button, a subheadline not ending on one word), with the logo seated inward and the words kept off the plate's padding, where the judges admit each trial
 * ([finishDecided]): it moved what its sentence names and the judges find nothing in it that they do not find in the first build. The plan's stages and the picture fit read [buildDocument] and never
 * reach this, so no fit moves for it; a directed design only. The finish never changes the picture: the first build draws the window closer on its product as [buildDocument] does,
 * and a trial carries that crop where the closer's own check passes on the trial's layers ([closerCarried]), so a trial that moves the plate is judged on the words and the plate and not
 * on a crop of its own.
 */
fun buildDocumentFinished(
    template: Template,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry
): BuildResult = buildDocumentFinishedWith(template, format, content, tokens, fonts)

/**
 * [buildDocumentFinished] with the [options] a test hands to the build. [roomy] false draws a written wide banner as its cells place it, the build before the finish gave its photograph more room
 * ([roomyDecided]): a test turns it off to read what the room changed. With a [saved] creative, for a rebuild that builds with no closer, the finish judges against the document that production judged: the
 * first build draws the crop that [saved] records the closer drew ([closerCarriedFrom]) where the same photograph stands in the same window of the same design and the crop is still carried, and every trial
 * carries it too. The document returned has the template's own crop again, as a build with no closer has it, so that [closerSettled] settles the crop on the layers that are merged; its layers are those of the
 * finish that was judged. Where [saved] is another design or photograph, or is null, nothing is carried and the build is as it was with no closer, so [closerSettled] decides the crop; where it is the same design and photograph in another window (the words changed
 * what the window can take), the first build draws the crop the closer draws on that window ([closerDrawnOn]), as the production run does, and the finish judges on it.
 */
internal fun buildDocumentFinishedWith(
    template: Template,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    options: BuildOptions = BuildOptions(),
    saved: CreativeDocument? = null,
    roomy: Boolean = true
): BuildResult {
    val (plain, chosen) = roomyDecided(template, format, content, tokens, fonts, options, roomy)
    val carried = if (saved == null) plain else closerCarriedFrom(template, format, content, plain, saved, options.counts)
    val redrawn = saved != null && carried === plain && !options.productCloser && sameCreativeAs(plain, saved)
    val first = if (redrawn) closerDrawnOn(template, format, content, tokens, fonts, chosen, plain) else carried
    val judged = (first as? BuildResult.Built)?.document?.let(::closerDrawn)
    val build = { asked: BuildOptions ->
        val trial = tiltDecided(template, format, content, tokens, fonts, asked.withoutCloser())

        if (judged == null) trial else closerCarried(template, format, content, trial, judged, asked.counts)
    }
    val context = RenderContext(tokens, fonts, { null }, Locale.forLanguageTag(content.locale))

    val finished = finishDecided(template, first, chosen, content, format, context, build)

    return if (first === plain) finished else closerUndone(finished, plain)
}

/**
 * The template that is drawn at [format], with its build: [template] itself, or, for a directed template at a landscape
 * class size, [template] with the landscape floor written in ([flooredAt]), whichever the copy allows. The floor is kept
 * only when the build with it sets the headline no smaller than the build without it and leaves out or squeezes no line that
 * the build without it draws, so the button and the small text keep the square's share where that costs the words nothing; all
 * three slots take it or none does. This is the one place
 * that decides, and everything that lays out or measures a document asks it ([buildDocument], [heroCropAt]).
 */
internal fun floorDecided(
    template: Template,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    options: BuildOptions = BuildOptions(),
    tilted: Boolean = false
): Pair<Template, BuildResult> {
    val (chosen, result, room) = floorRoomDecided(template, format, content, tokens, fonts, options)

    return chosen to if (tilted) tiltedFrom(chosen, format, content, tokens, fonts, room, options) else result
}

/**
 * [floorDecided] with the room it took: the template that is drawn, its level build, and the px from the seam that the words' columns begin at where the
 * build that gives a loud cut-out's product room was kept ([roomedAtSeam]), else null. The room is decided first, level; the angle is tried on the build this
 * kept ([tiltedFrom]). Every build it starts carries the [options] of the build it stands in for.
 */
internal fun floorRoomDecided(
    template: Template,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    options: BuildOptions = BuildOptions()
): Triple<Template, BuildResult, Double?> {
    val (chosen, result) = floorUnroomed(template, format, content, tokens, fonts, options)
    val (kept, room) = roomDecided(chosen, format, content, tokens, fonts, result, options)

    return Triple(chosen, kept, room)
}

/**
 * The build with the headline at its angle on the build that [floorRoomDecided] kept: the same template [chosen] and, where the room was taken, the same words
 * columns ([room] from the seam), so that it is compared with its own level twin, and the same [options]. A tilt never changes whether the room is taken.
 */
internal fun tiltedFrom(
    chosen: Template,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    room: Double?,
    options: BuildOptions = BuildOptions()
): BuildResult {
    if (room == null)
        return buildAsDesigned(chosen, format, content, tokens, fonts, options, tilted = true)

    val built = buildWithRetries(layoutSetupOf(chosen, format).template, format, content, tokens, fonts, bannerShare = null, options = options, tilted = true, seamRoom = room)

    return if (built is BuildResult.Built) BuildResult.Built(built.document.copy(origin = built.document.origin?.copy(roomNote = roomNote(format)))) else built
}

/**
 * [floorDecided] before the words give a loud cut-out's product room at the seam ([roomedAtSeam], the one place it is decided, called from
 * [floorRoomDecided] alone): the template that is drawn and its build as the landscape floor decides them.
 */
internal fun floorUnroomed(
    template: Template,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    options: BuildOptions = BuildOptions()
): Pair<Template, BuildResult> {
    val plain = buildAsDesigned(template, format, content, tokens, fonts, options)
    val floored = flooredAt(template, format) ?: return template to plain
    val plainDocument = (plain as? BuildResult.Built)?.document ?: return template to plain
    val before = plainDocument.headlineSize() ?: return template to plain

    val raised = buildAsDesigned(floored, format, content, tokens, fonts, options)
    val raisedDocument = (raised as? BuildResult.Built)?.document ?: return template to plain
    val after = raisedDocument.headlineSize() ?: return template to plain

    val keeps = after >= before - HEADLINE_TOLERANCE && raisedDocument.leavesNoMoreThan(plainDocument)

    return if (keeps) floored to raised else template to plain
}

internal fun buildAsDesigned(
    template: Template,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    options: BuildOptions = BuildOptions(),
    tilted: Boolean = false
): BuildResult {
    val level = buildAsDesignedLevel(template, format, content, tokens, fonts, options, tilted)
    val built = level.result as? BuildResult.Built ?: return level.result

    // A strip whose headline fell back to the family's own type gives way first: the set's case at every strip, if what a strip may give up gives it room.
    return stripYielded(layoutSetupOf(template, format).template, format, content, tokens, fonts, level.options, tilted, built, level.share) ?: level.result
}

/**
 * A build of [buildAsDesignedLevel] and the share of the banner's width its picture was given (null: the layout's own, the family's,
 * was kept).
 */
internal class Level(
    val result: BuildResult,
    val share: Double?,
    /** The options the build was made with: the asked ones, or those without the logo's gap where the build failed with it ([BuildOptions.smallGap]). */
    val options: BuildOptions
)

/** [buildAsDesigned] before a strip gives way to keep its headline in the set's case ([stripYielded]). */
private fun buildAsDesignedLevel(
    template: Template,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    options: BuildOptions = BuildOptions(),
    tilted: Boolean = false
): Level {
    val setup = layoutSetupOf(template, format)

    if (setup.virtual)
        return Level(buildInVirtualFrame(template, format, content, tokens, fonts, options, tilted), null, options)

    val laid = setup.template
    var first = buildWithRetries(
        template = laid,
        format = format,
        content = content,
        tokens = tokens,
        fonts = fonts,
        bannerShare = null,
        options = options,
        tilted = tilted
    )
    // The gap a logo keeps from the button in a small frame is taken where the column still fits with it; where the build fails with it, the build is made again with the gap it had before, and every
    // later try of this size (a larger picture, a strip that gives way) is made so too: a design's own banner is never lost to the gap.
    var options = options

    if (first is BuildResult.Failed && options.smallGap && laid.directed && format.height < SMALL_FRAME_HEIGHT) {
        val before = options.withoutSmallGap()
        val again = buildWithRetries(laid, format, content, tokens, fonts, bannerShare = null, options = before, tilted = tilted)
        // Where it fails without the gap too, the gap is not the reason: the failure told is the one of the build as it was before the gap.
        first = again

        if (again is BuildResult.Built)
            options = before
    }

    val shape = aspectClassOf(format.width, format.height)
    val layout = laid.layouts[shape]
    val picture = layout?.bannerPicture

    if (first !is BuildResult.Built || layout == null)
        return Level(first, null, options)

    // A banner the plan wrote asks for no share of its own: where the room is, its photograph is tried at larger ones (WrittenBannerShare.kt).
    if (picture == null) return if (laid.writesRoomyBanner(format, options)) writtenRoomed(template, laid, layout, format, content, tokens, fonts, options, tilted) else Level(first, null, options)

    // A banner of a made design asks for a larger picture (BannerShare.kt). The share is decided for this copy and
    // locale against the headline the build above gave it: the widest share, from the largest the layout names down, at
    // which the headline is as large, and no slot is left out or squeezed that the build above kept, so the same copy
    // always gives the same share.
    val frame = frameOf(format)
    val family = layout.familyPictureShare(frame) ?: return Level(first, null, options)

    if (family >= picture.maxShare)
        return Level(first, null, options)

    val floor = (first.document.headlineSize() ?: return Level(first, null, options)) * BANNER_HEADLINE_KEEP

    for (share in bannerShares(picture, family)) {
        // Under the floor a strip's picture is not tried: the headline gives way at the floor below instead.
        if (options.floorStrips && shape == AspectClass.STRIP && share < STRIP_PICTURE_FLOOR - 0.001)
            continue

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

        if (tried !is BuildResult.Built)
            continue

        val headlineKept = tried.document.headlineSize()?.let { it >= floor - HEADLINE_TOLERANCE } == true

        if (headlineKept && tried.document.leavesNoMoreThan(first.document))
            return Level(tried, share, options)
    }

    // A strip's picture is never narrower than [STRIP_PICTURE_FLOOR]: where the family's own is narrower and no share kept the headline, the headline gives way at the floor.
    if (options.floorStrips && shape == AspectClass.STRIP && family < STRIP_PICTURE_FLOOR - 0.001) {
        val floored = buildWithRetries(
            template = laid,
            format = format,
            content = content,
            tokens = tokens,
            fonts = fonts,
            bannerShare = STRIP_PICTURE_FLOOR,
            options = options,
            tilted = tilted
        )

        if (floored is BuildResult.Built)
            return Level(floored, STRIP_PICTURE_FLOOR, options)
    }

    return Level(first, null, options)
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
internal const val HEADLINE_TOLERANCE = 0.01

/** The font size of the headline text layer, or null where the document has none. */
internal fun CreativeDocument.headlineSize(): Double? = layers
    .filterIsInstance<Layer.Text>()
    .firstOrNull { it.slot == "headline" }
    ?.fontSize

/**
 * Whether this document leaves out or squeezes no slot [other] does not: the badge, which a picture that grows may
 * cover, is the one slot allowed to go, and a rider of a seam that is left out ([isRiderSlot]) is a decoration, which never
 * outweighs the words and so is not counted.
 */
internal fun CreativeDocument.leavesNoMoreThan(other: CreativeDocument): Boolean {
    val left = origin?.dropped.orEmpty().map { it.slot }.filter { it != "badge" && !isRiderSlot(it) }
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
internal fun buildWithRetries(
    template: Template,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    bannerShare: Double?,
    options: BuildOptions,
    tilted: Boolean = false,
    seamRoom: Double? = null
): BuildResult {
    val builder = LayoutBuilder(template, format, content, tokens, fonts, bannerShare = bannerShare, options = options, seamRoom = seamRoom, tiltHeadline = tilted)
    options.counts?.let { it.builds++ }
    val first = builder.run()

    if (first !is BuildResult.Failed)
        return first

    val strip = aspectClassOf(format.width, format.height) == AspectClass.STRIP
    val lowStrip = format.height < LOW_STRIP_HEIGHT && strip
    val widened = if (builder.logoWidened) widenedLogoRetried(template, format, content, tokens, fonts, bannerShare, options, tilted, seamRoom, lowStrip) else null

    if (widened != null)
        return widened

    // A strip of a directed design whose copy did not fit under its logo tries the column beside the logo, from the logo's plate to the column's own far edge, at the size it was given and then, under 60 px tall, with the headline down to 8 px:
    // the retries above ask for it only of a logo that was widened, and only on the logo's side of the column.
    // Only the build of the layout as it is: a build for a wider picture, the build that gives the product room at the seam (its columns begin further from the seam, so that it is expected to fail where the build without the room
    // built, and the plain build is then kept), or a step of a strip that gives way (which already stands its column beside the logo), is expected to fail, and does not try again.
    if (!strip || !template.directed || bannerShare != null || seamRoom != null || options.stripYield !== NO_YIELD)
        return first

    for (low in listOf(false, true)) {
        if (low && !lowStrip)
            break

        options.counts?.let { it.builds++ }
        val beside = LayoutBuilder(template, format, content, tokens, fonts, lowStripFloor = low, besideStrip = true, bannerShare = bannerShare, options = options, seamRoom = seamRoom, tiltHeadline = tilted).run()

        if (beside is BuildResult.Built)
            return BuildResult.Built(beside.document.copy(origin = beside.document.origin?.copy(besideNote = besideNote(format))))
    }

    return first
}

/** The sentence that says the words of a strip stand beside the logo because the column under it was too low for them ([buildWithRetries]). */
internal fun besideNote(format: Format): String = "The ${aspectClassOf(format).word} sets its words beside the logo: the column under the logo is too low for them."

/** The first of the [LayoutTry] retries that builds, for a creative whose widened logo crowded the copy; null when none does. */
private fun widenedLogoRetried(
    template: Template,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    bannerShare: Double?,
    options: BuildOptions,
    tilted: Boolean,
    seamRoom: Double?,
    lowStrip: Boolean
): BuildResult? {
    for (retry in LayoutTry.entries) {
        if (retry.lowStripFloor && !lowStrip)
            return null

        options.counts?.let { it.builds++ }
        val retried = LayoutBuilder(
            template = template,
            format = format,
            content = content,
            tokens = tokens,
            fonts = fonts,
            raiseWidenedLogo = retry.raiseWidenedLogo,
            besideWidenedLogo = retry.besideWidenedLogo,
            lowStripFloor = retry.lowStripFloor,
            bannerShare = bannerShare,
            options = options,
            seamRoom = seamRoom,
            tiltHeadline = tilted
        ).run()

        if (retried is BuildResult.Built)
            return retried
    }

    return null
}
