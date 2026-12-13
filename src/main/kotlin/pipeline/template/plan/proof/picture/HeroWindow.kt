package io.github.clacy44.creative.pipeline.template.plan.proof.picture

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.PICTURE_WINDOW_SLOTS
import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import io.github.clacy44.creative.pipeline.render.draw.strokeOf
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.layout.HeroCropper
import io.github.clacy44.creative.pipeline.template.layout.heroCropperAt
import io.github.clacy44.creative.pipeline.template.layout.isFadePanel
import io.github.clacy44.creative.pipeline.template.layout.layoutArtboardOf
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import java.awt.Shape
import java.awt.geom.Area as ShapeArea
import java.awt.geom.Rectangle2D
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * What was measured of one picture window of one size for one pack shot. [cutLeft] to [cutBottom] are the shares of the
 * product's width or height out of view on each side; [masked] and [covered] are shares of the points sampled over the
 * product; [margin] is the least gap to a window edge inside the artboard, as a share of the window's width or height,
 * and [marginSide] is that edge; [size] is the larger of the product's drawn width over the artboard's and its drawn
 * height over the artboard's.
 */
internal class HeroMeasure(
    val shape: AspectClass,
    val where: String,
    val label: String?,
    val name: String,
    val drawn: Box,
    val artboard: Box,
    val maskWord: String?,
    val cutLeft: Double,
    val cutRight: Double,
    val cutTop: Double,
    val cutBottom: Double,
    val masked: Double,
    val covered: Double,
    val coveredBy: String?,
    val coveredByShare: Double,
    val margin: Double?,
    val marginSide: String?,
    val size: Double,
    /**
     * True for the product of a scene, which has a located box: it is judged for the cut, the mask, the cover and a
     * line that crosses it only (see [heroFindings]).
     */
    val scene: Boolean = false,
    /**
     * What the name of the first line drawn after the picture whose stroke crosses the product's visible box is, or
     * null when none does (see [PICTURE_LINE_INSET]).
     */
    val crossedBy: String? = null,
    /**
     * True for a cut-out product over the whole frame of a story ([HeroWindow.fullStory]): the studio sets the rows of that window, so the sentence about the
     * product's size names what the direction can change instead of a larger window.
     */
    val rowsSet: Boolean = false
) {

    val cutWide: Double = min(1.0, cutLeft + cutRight)
    val cutHigh: Double = min(1.0, cutTop + cutBottom)
    val cut: Double = max(cutWide, cutHigh)
}

/**
 * One picture window of one size as the measures read it: the window's box ([window]) and the [artboard] it lies on,
 * the outline of its [mask] (null for none; [maskWord] says what it is called in a sentence), the [crop] the document
 * gives it and the layers [over] it that cover what lies under them. The measures and the fit both read a window
 * through this, so that they use the same crop, the same outline and the same sampling.
 */
internal class HeroWindow(
    val shape: AspectClass,
    val where: String,
    val window: Box,
    val artboard: Box,
    val mask: Shape?,
    val maskWord: String?,
    val crop: Crop,
    val over: List<Layer>,
    /**
     * The lines drawn after the picture: shapes with a stroke and no fill, which [over] does not hold because they hide
     * nothing.
     */
    val lines: List<Layer.Shape> = emptyList(),
    /**
     * The box of the Product layer when the document holds the picture as a backdrop and the product alone: the engine
     * places the product in the clear part of its window (ProductClear.kt), so that is where the rules judge it,
     * whatever the crop. Null for one photograph, whose product is where the photograph and the crop put it.
     */
    val product: Box? = null,
    /**
     * The label of the only picture this window is for: a campaign that has several located subjects is built once per
     * picture, with that picture as the hero and its subject known to the builder ([ownDocuments]). Null when one
     * document serves every picture.
     */
    val picture: String? = null,
    /**
     * The crop the builder draws this window with when the template's own pair is the one given: the one [HeroCropper.drawn] gives
     * for the document's size and content, which moves the single photograph clear of a seam when its subject is known and then draws the located product of a scene closer ([closerCrop]). The
     * identity when the window was not read from a build.
     */
    val drawnCrop: (Crop) -> Crop = { it },
    /**
     * The box the builder let the product stand in when it crosses the seam's edge onto the ground (the document's recorded reach, kept to what
     * [honoredReach] allows); null in every other window.
     */
    val reach: Box? = null,
    /**
     * The crop the plan has for the pair given: what [heroCropperAt] gives with the template's own crop and no closer ([HeroCropper.planned]), which is [drawnCrop] where the window was not read from a build. A plan
     * value that is chosen by the product's size (the size ranking of a full photograph's pairs, the words' meter) reads this one: the closer only draws the product larger, so a judgment made on this crop is the cautious one.
     */
    val plannedCrop: (Crop) -> Crop = drawnCrop,
    /**
     * True when the window is the whole frame of a story ([isFullStory]): where the product is a cut-out over it, the window's rows are the studio's to set, and a
     * sentence about the product's size cannot ask the model to make the window larger.
     */
    val fullStory: Boolean = false
) {

    /** The part of the window that lies on the artboard; null when none does. */
    val view: Box? = intersection(window, artboard)

    /**
     * The part of the artboard where the product is shown and not cut: the reach on the artboard when the product crosses the seam, else the
     * [view]. A part of the product past it is out of view, and the points sampled over it are counted for the cover.
     */
    val shownBox: Box? = reach?.let { intersection(it, artboard) } ?: view

    /**
     * What lies over the picture and hides what is under it, as outlines: the layers of [over] and the strokes of the [lines], laid as the renderer lays them (the geometry the picture rules measure with). [closerCrop] keeps a product clear of every
     * one of them.
     */
    val obstacles: List<Shape> by lazy { over.map { outlineOf(it) } + lines.map { lineOutline(it) } }
}

internal fun heroWindowOf(
    document: CreativeDocument,
    shape: AspectClass,
    where: String,
    artboard: Box = artboardOf(document),
    picture: String? = null,
    drawnCrop: (Crop) -> Crop = { it },
    plannedCrop: (Crop) -> Crop = drawnCrop,
    fullStory: Boolean = false
): HeroWindow? = heroWindowOfLayers(document.layers, shape, where, artboard, document.origin?.productReach, picture, drawnCrop, plannedCrop, fullStory)

/** [heroWindowOf] for [layers] as they stand (a build that is not finished too), with [productReach] as the document's origin would record it. */
internal fun heroWindowOfLayers(
    layers: List<Layer>,
    shape: AspectClass,
    where: String,
    artboard: Box,
    productReach: Box? = null,
    picture: String? = null,
    drawnCrop: (Crop) -> Crop = { it },
    plannedCrop: (Crop) -> Crop = drawnCrop,
    fullStory: Boolean = false
): HeroWindow? {
    val images = layers.filterIsInstance<Layer.Image>()
    val hero = images.firstOrNull { it.slot in PICTURE_WINDOW_SLOTS && it.visible } ?: return null
    val window = boxOf(hero)
    val mask: Shape? = maskOutline(hero)
    val everyAfter = layers.drop(layers.indexOf(hero) + 1).filter { it.visible }
    // Where the picture is a Backdrop and a Product (a cut-out) the seam's layers lie between them and the product stands over them:
    // only the layers above the Product cover it, draw a line across it or lie over it. A single photograph has no Product layer, and
    // every layer after it counts.
    val above = everyAfter.indexOfFirst { it is Layer.Image && it.slot == "product" }
    // A fade the build draws beneath the Product (a full photograph's scrim, which never tints the product) is judged as if it lay over it, as it did when it was drawn there: the
    // draw order decides how the picture looks, never which classes keep their photograph.
    val faded = if (above >= 0) everyAfter.take(above).filterIsInstance<Layer.Shape>().filter { it.isFadePanel() } else emptyList()
    val after = if (above >= 0) faded + everyAfter.drop(above + 1) else everyAfter

    // Only a window of a cut-out that is not masked has a reach (the seam of a masked window is its mask's edge).
    val reach = if (above >= 0 && mask == null) honoredReach(productReach, window, artboard) else null

    return HeroWindow(
        shape = shape,
        where = where,
        window = window,
        artboard = artboard,
        mask = mask,
        maskWord = hero.mask?.let { maskWord(it.shape) },
        crop = hero.crop,
        over = after.filter { covers(it) },
        lines = after.filterIsInstance<Layer.Shape>().filter { isLine(it) },
        product = everyAfter
            .filterIsInstance<Layer.Image>()
            .firstOrNull { it.slot == "product" }
            ?.let { boxOf(it) },
        picture = picture,
        drawnCrop = drawnCrop,
        reach = reach,
        plannedCrop = plannedCrop,
        fullStory = fullStory
    )
}

/**
 * [this] content as the picture rules build it with the first of [pictures] as the hero: its asset, and where its
 * product is in it ([heroSubject]), which the builder fits the single photograph to. With no picture the content's own
 * subject stays.
 */
internal fun CreativeContent.heroedBy(pictures: List<LabeledFacts>): CreativeContent {
    val first = pictures.firstOrNull() ?: return copy(hero = heroAssetOf(this, pictures))

    return copy(hero = heroAssetOf(this, pictures), heroSubject = first.facts.heroSubject())
}

/** [this] content as the picture rules build it for [picture] alone: its asset as the hero, and its subject. */
internal fun CreativeContent.heroedBy(picture: LabeledFacts): CreativeContent =
    copy(hero = picture.asset, heroSubject = picture.facts.heroSubject())

/**
 * The pictures that each have a document of their own: those of [pictures] whose product is judged, when there are
 * several and one of them has a located subject for the builder (the builder fits the crop to the subject, so a window
 * is only right for the picture it was built with). Empty otherwise: one document, built with the first picture, serves
 * every picture, as it always did.
 */
internal fun ownDocuments(pictures: List<LabeledFacts>): List<LabeledFacts> {
    val judged = pictures.filter { it.facts.subject != null }

    return if (judged.size > 1 && judged.any { it.facts.heroSubject() != null }) judged else emptyList()
}

/**
 * The hero windows of [shape] in every size of [formats] that has that shape, of [template] built with [content] and
 * the hero set to the first of [pictures] (with its subject, for the builder), or, for a campaign with several located
 * subjects, once per picture ([ownDocuments]), each window naming its picture. Every window carries the crop the
 * builder draws it with ([HeroWindow.drawnCrop]); where [ownCrop] gives a size a crop of its own (a story drawn with the crop the story's
 * law chose), that size is drawn with it whatever the pair asked about.
 */
internal fun heroWindowsOf(
    template: Template,
    shape: AspectClass,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts>,
    ownCrop: (Format) -> Crop? = { null }
): List<HeroWindow> = heroWindowsRead(template.planReading(), shape, formats, content, tokens, fonts, pictures, ownCrop)

/**
 * [heroWindowsOf] with [template] read as it is given, with its crossing of the seam if it has one: the plan's stages never read it so (they
 * call [heroWindowsOf], which reads [Template.planReading]); a test gives it the crossing template to show what that protects.
 */
internal fun heroWindowsRead(
    template: Template,
    shape: AspectClass,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts>,
    ownCrop: (Format) -> Crop? = { null }
): List<HeroWindow> {
    val own = ownDocuments(pictures)

    val drawings = if (own.isEmpty()) {
        listOf(content.heroedBy(pictures) to null)
    } else {
        own.map { content.heroedBy(it) to it.label }
    }

    return drawings.flatMap { (shown, picture) ->
        formats.filter { layoutClassOf(template, it) == shape }.mapNotNull { format ->
            val where = "${format.name} ${format.width}x${format.height}"
            val built = builtFor(
                template = template,
                format = format,
                content = shown,
                tokens = tokens,
                fonts = fonts
            )

            built?.let {
                val cropper by lazy { heroCropperAt(template, format, shown, tokens, fonts) }
                val artboard = layoutArtboardOf(template, format)
                // The window as the document has it: what lies over the picture is what the drawn crop is decided against ([HeroCropper.drawn]).
                val bare = heroWindowOf(document = it, shape = shape, where = where, artboard = artboard, picture = picture)
                // A size that has a crop of its own is drawn with it as it stands, except the story's real frame, where the closer starts from that crop ([closerAdmits]).
                val planned = { crop: Crop -> ownCrop(format)?.let { own -> cropper.planned(own) ?: own } ?: cropper.planned(crop) ?: crop }

                heroWindowOf(
                    document = it,
                    shape = shape,
                    where = where,
                    artboard = artboard,
                    picture = picture,
                    drawnCrop = { crop -> drawnBy(template, format, ownCrop(format), bare, cropper, crop, planned) },
                    plannedCrop = planned
                )
            }
        }
    }
}

/**
 * The crop the builder draws a window with for the pair [crop] at [format]: [planned] where the window was not read from a build ([bare] null) and where a size has a crop of its own ([own]) but is not the story's real frame; the
 * closer's own function from the story's crop at the story's real frame; else the closer's from the template's pair.
 */
private fun drawnBy(
    template: Template,
    format: Format,
    own: Crop?,
    bare: HeroWindow?,
    cropper: HeroCropper,
    crop: Crop,
    planned: (Crop) -> Crop
): Crop {
    val story = own != null && format.safeArea != null && template.story != null

    return when {
        bare == null -> planned(crop)
        own == null -> cropper.drawn(crop, bare) ?: crop
        story -> cropper.drawn(own, bare) ?: planned(crop)
        else -> planned(crop)
    }
}

/** The outline of the picture's mask in the artboard, or null for a picture with none. */
internal fun maskOutline(picture: Layer.Image): Shape? = picture.mask?.let {
    shapePath(
        kind = it.shape,
        box = boxOf(picture),
        cornerRadius = it.cornerRadius,
        points = it.points
    )
}

/** Whether a layer draws a line and no surface: no fill, and a stroke that shows. */
internal fun isLine(layer: Layer.Shape): Boolean = layer.fill == null && (layer.stroke?.width ?: 0.0) > 0.0 && layer.opacity > 0.0

internal fun heroAssetOf(content: CreativeContent, pictures: List<LabeledFacts>): String =
    pictures.firstOrNull()?.asset ?: content.hero ?: PROOF_HERO

internal fun heroMeasures(
    window: HeroWindow?,
    packShots: List<LabeledFacts>,
    alone: Boolean = packShots.size == 1
): List<HeroMeasure> {
    if (window == null)
        return emptyList()

    return packShots.map {
        measureHero(
            heroWindow = window,
            picture = it,
            crop = window.crop,
            alone = alone,
            lines = true
        )
    }
}

/**
 * What one pack shot's product comes to in [heroWindow] when the window is drawn with [crop]. [alone] is true when the
 * campaign has one pack shot, which the sentences then call "the product". With [sampled] false the points that are
 * sampled over the product are not (what hides it, and what covers it, are 0): the measures that are arithmetic on the
 * product's box are all the same, and the fit asks for them often. [lines] true (with [sampled]) also finds the line of
 * the window's [HeroWindow.lines] that crosses the product ([lineCrossing]), which takes the area of a stroked outline:
 * the picture rules ask for it once per built document, the fit never does.
 */
internal fun measureHero(
    heroWindow: HeroWindow,
    picture: LabeledFacts,
    crop: Crop,
    alone: Boolean,
    sampled: Boolean = true,
    lines: Boolean = false
): HeroMeasure {
    val subject = checkNotNull(picture.facts.subject)
    val window = heroWindow.window
    val shownBox = heroWindow.shownBox
    val artboard = heroWindow.artboard
    val edges = edgesOf(picture.facts, subject, window, shownBox, crop, heroWindow.product)
    val drawn = edges.drawn
    val (left, right, top, bottom) = edges.cuts
    val points = if (sampled) samplePoints(drawn) else emptyList()
    val inView = if (shownBox == null) emptyList() else points.filter { shownBox.contains(it) }
    val shown = if (heroWindow.mask == null) inView else inView.filter { heroWindow.mask.contains(it) }
    val hiddenBy = heroWindow.over
        .associateWith { layer -> shown.filter { hides(layer, it) } }
        .filterValues { it.isNotEmpty() }
    val top1 = hiddenBy.entries.maxByOrNull { it.value.size }
    val union = hiddenBy.values.flatten().toSet().size

    // A product with a cut to report is reported as cut; the margin is judged only when it is not, so a product that
    // runs a little past an edge is not let through.
    val worst = if (edges.reportedCut) null else gapsOf(drawn, window, artboard, heroWindow.reach).minByOrNull { (_, gap, _) -> gap }
    val share = { count: Int -> if (points.isEmpty()) 0.0 else count.toDouble() / points.size }
    val label = if (alone) null else picture.label
    val name = if (alone) "the product" else picture.label

    return HeroMeasure(
        shape = heroWindow.shape,
        where = heroWindow.where,
        label = label,
        name = name,
        drawn = drawn,
        artboard = artboard,
        maskWord = heroWindow.maskWord,
        cutLeft = left,
        cutRight = right,
        cutTop = top,
        cutBottom = bottom,
        masked = share(inView.size - shown.size),
        covered = share(union),
        coveredBy = top1?.key?.let { nameOf(it) },
        coveredByShare = share(top1?.value?.size ?: 0),
        margin = worst?.let { (_, gap, _) -> gap },
        marginSide = worst?.let { (side, _, _) -> side },
        size = max(drawn.width / artboard.width, drawn.height / artboard.height),
        scene = picture.facts.kind == PictureKind.SCENE,
        crossedBy = if (sampled && lines) lineCrossing(heroWindow, drawn) else null,
        rowsSet = heroWindow.fullStory && heroWindow.product != null
    )
}

/**
 * The name of the first line of [window] whose stroke, as the renderer draws it, meets the visible part of the product
 * drawn in [drawn] inside [PICTURE_LINE_INSET]; null when none does.
 */
private fun lineCrossing(window: HeroWindow, drawn: Box): String? {
    val seen = window.shownBox?.let { intersection(drawn, it) } ?: return null
    val core = ShapeArea(
        Rectangle2D.Double(
            seen.x + PICTURE_LINE_INSET * seen.width,
            seen.y + PICTURE_LINE_INSET * seen.height,
            seen.width * (1 - 2 * PICTURE_LINE_INSET),
            seen.height * (1 - 2 * PICTURE_LINE_INSET)
        )
    )
    val crossing = window.lines.firstOrNull { layer ->
        ShapeArea(lineOutline(layer)).apply { intersect(core) }.isEmpty.not()
    }

    return crossing?.let { nameOf(it) }
}

/**
 * What a line draws: its outline, turned as the renderer turns it, with the width of its stroke laid over the outline's
 * edge as the renderer lays it.
 */
internal fun lineOutline(layer: Layer.Shape): Shape {
    val stroke = strokeOf(checkNotNull(layer.stroke))

    return stroke.createStrokedShape(outlineOf(layer))
}

/**
 * The findings of one measured window. A pack shot's product is judged for all six: the cut, the mask, the cover, a
 * line that crosses it, the margin and the size. A scene's product, whose box was located by the model and is
 * approximate, is judged for the first four only, with the same limits and the same sentences: a scene is worth its
 * surroundings, so no size floor and no margin apply.
 */
internal fun heroFindings(measure: HeroMeasure): List<Finding> = buildList {
    val shape = measure.shape
    val name = measure.name

    if (measure.cut > PICTURE_MAX_CUT) {
        val cuts = listOf("left" to measure.cutLeft, "right" to measure.cutRight, "top" to measure.cutTop, "bottom" to measure.cutBottom)
        val sides = cuts
            .filter { (_, cut) -> cut > SIDE_REPORTED }
            .map { (side, _) -> side }
        val vertical = measure.cutHigh >= measure.cutWide

        val focus = when {
            vertical && measure.cutTop > measure.cutBottom -> "top"
            vertical -> "bottom"
            measure.cutLeft > measure.cutRight -> "left"
            else -> "right"
        }

        val cutSides = sides.joinToString(" and ").ifEmpty { focus }
        val extent = if (vertical) "height" else "width"
        val growth = if (vertical) "taller" else "wider"

        // The studio sets zoom and focus of a pack shot's window (PlanFit.kt), and for a pack shot or a scene alike
        // what the model can change is the window.
        add(
            Finding(
                kind = Kind.CUT,
                shape = shape,
                label = measure.label,
                sentence = "${shape.word} picture (${measure.where}): $name is cut at the $cutSides (${percent(measure.cut)}% of its $extent is out of view); make the window $growth"
            )
        )
    }

    if (measure.masked > PICTURE_MAX_MASKED)
        add(
            Finding(
                kind = Kind.MASK,
                shape = shape,
                label = measure.label,
                sentence = "${shape.word} picture (${measure.where}): the ${measure.maskWord} window hides ${percent(measure.masked)}% of $name at its edges; use a window with no mask or make the window larger"
            )
        )

    if (measure.covered > PICTURE_MAX_COVERED) {
        val by = checkNotNull(measure.coveredBy)
        val named = objectOf(by)
        val lies = liesIn(measure)
        val alone = measure.coveredByShare > PICTURE_MAX_COVERED || measure.coveredByShare >= measure.covered * 0.9

        val sentence = if (alone) {
            "${shape.word} $by (${measure.where}): it covers ${percent(measure.coveredByShare)}% of $name, $lies; slide $named along its edge or shrink it until it clears the product, or move the window; lay it behind the picture only when neither clears it"
        } else {
            "${shape.word} $by (${measure.where}): it and other layers over the picture cover ${percent(measure.covered)}% of $name, $lies; slide $named and the others along their edges or shrink them until they clear the product, or move the window; lay them behind the picture only when neither clears them"
        }

        add(
            Finding(
                kind = Kind.COVER,
                shape = shape,
                label = measure.label,
                sentence = sentence
            )
        )
    }

    measure.crossedBy?.let { by ->
        add(
            Finding(
                kind = Kind.LINE,
                shape = shape,
                label = measure.label,
                sentence = "${shape.word} $by (${measure.where}): its line crosses $name, ${liesIn(measure)}; slide ${objectOf(by)} along its edge or shrink it until it clears the product, or move the window; lay it behind the picture only when neither clears it"
            )
        )
    }

    if (measure.scene)
        return@buildList

    val margin = measure.margin

    if (margin != null && margin < PICTURE_MIN_MARGIN) {
        val sideways = measure.marginSide == "left" || measure.marginSide == "right"
        val extent = if (sideways) "width" else "height"

        val relation = if (margin < 0) {
            val past = "%.1f".format(Locale.ROOT, -margin * 100)
            "runs $past% of the window's $extent past its ${measure.marginSide} edge"
        } else {
            val within = "%.1f".format(Locale.ROOT, margin * 100)
            "comes within $within% of the window's $extent of its ${measure.marginSide} edge"
        }

        val widening = if (sideways) "wider" else "taller"
        add(
            Finding(
                kind = Kind.MARGIN,
                shape = shape,
                label = measure.label,
                sentence = "${shape.word} picture (${measure.where}): $name $relation; keep at least ${percent(PICTURE_MIN_MARGIN)}% clear by making the window $widening"
            )
        )
    }

    val least = sizeFloor(shape)

    if (measure.size < least) {
        val drawnPercent = "%.1f".format(Locale.ROOT, measure.size * 100)
        add(
            Finding(
                kind = Kind.SIZE,
                shape = shape,
                label = measure.label,
                sentence = "${shape.word} picture (${measure.where}): $name is drawn at $drawnPercent% of the artboard; it needs at least ${percent(least)}%; ${if (measure.rowsSet) STORY_SIZE_ADVICE else "make the window larger"}"
            )
        )
    }
}
