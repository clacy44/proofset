package io.github.clacy44.creative.pipeline.template.plan.proof.picture

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.ImageLayer
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.PICTURE_WINDOW_SLOTS
import io.github.clacy44.creative.pipeline.document.ShapeLayer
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
     * True for the product of a scene, which has a located box: it is judged for the cut, the mask and the cover only
     * (see [heroFindings]).
     */
    val scene: Boolean = false,
    /**
     * What the name of the first line drawn after the picture whose stroke crosses the product's visible box is, or
     * null when none does (see [PICTURE_LINE_INSET]).
     */
    val crossedBy: String? = null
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
    val lines: List<ShapeLayer> = emptyList(),
    /**
     * The box of the Product layer when the document holds the picture as a backdrop and the product alone: the engine
     * places the product in the clear part of its window (ProductClear.kt), so that is where the rules judge it,
     * whatever the crop. Null for one photograph, whose product is where the photograph and the crop put it.
     */
    val product: Box? = null
) {
    /** The part of the window that lies on the artboard; null when none does. */
    val view: Box? = intersection(window, artboard)
}

internal fun heroWindowOf(
    document: CreativeDocument,
    shape: AspectClass,
    where: String,
    artboard: Box = artboardOf(document)
): HeroWindow? {
    val hero = document.layers.filterIsInstance<ImageLayer>().firstOrNull { it.slot in PICTURE_WINDOW_SLOTS && it.visible } ?: return null
    val window = boxOf(hero)
    val mask: Shape? = maskOutline(hero)
    val after = document.layers.drop(document.layers.indexOf(hero) + 1).filter { it.visible }
    return HeroWindow(
        shape,
        where,
        window,
        artboard,
        mask,
        hero.mask?.let { maskWord(it.shape) },
        hero.crop,
        after.filter { covers(it) },
        after.filterIsInstance<ShapeLayer>().filter { isLine(it) },
        after.filterIsInstance<ImageLayer>().firstOrNull { it.slot == "product" }?.let { boxOf(it) }
    )
}

/**
 * The hero windows of [shape] in every size of [formats] that has that shape, of [template] built with [content] and
 * the hero set to the first of [pictures].
 */
internal fun heroWindowsOf(
    template: Template,
    shape: AspectClass,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts>
): List<HeroWindow> {
    val hero = heroAssetOf(content, pictures)
    return formats.filter { layoutClassOf(template, it) == shape }.mapNotNull { format ->
        builtFor(template, format, content.copy(hero = hero), tokens, fonts)?.let { heroWindowOf(it, shape, "${format.name} ${format.width}x${format.height}", layoutArtboardOf(template, format)) }
    }
}

/** The outline of the picture's mask in the artboard, or null for a picture with none. */
internal fun maskOutline(picture: ImageLayer): Shape? = picture.mask?.let { shapePath(it.shape, boxOf(picture), it.cornerRadius, it.points) }

/** Whether a layer draws a line and no surface: no fill, and a stroke that shows. */
internal fun isLine(layer: ShapeLayer): Boolean = layer.fill == null && (layer.stroke?.width ?: 0.0) > 0.0 && layer.opacity > 0.0

internal fun heroAssetOf(content: CreativeContent, pictures: List<LabeledFacts>): String = pictures.firstOrNull()?.asset ?: content.hero ?: PROOF_HERO

internal fun heroMeasures(window: HeroWindow?, packShots: List<LabeledFacts>): List<HeroMeasure> {
    if (window == null) return emptyList()
    return packShots.map { measureHero(window, it, window.crop, packShots.size == 1, lines = true) }
}

/**
 * What one pack shot's product comes to in [heroWindow] when the window is drawn with [crop]. [alone] is true when the campaign
 * has one pack shot, which the sentences then call "the product". With [sampled] false the points that are sampled over
 * the product are not (what hides it, and what covers it, are 0): the measures that are arithmetic on the product's box
 * are all the same, and the fit asks for them often. [lines] true (with [sampled]) also finds the line of the window's
 * [HeroWindow.lines] that crosses the product ([lineCrossing]), which takes the area of a stroked outline: the picture
 * rules ask for it once per built document, the fit never does.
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
    val view = heroWindow.view
    val artboard = heroWindow.artboard
    val edges = edgesOf(picture.facts, subject, window, view, crop, heroWindow.product)
    val drawn = edges.drawn
    val (left, right, top, bottom) = edges.cuts
    val points = if (sampled) samplePoints(drawn) else emptyList()
    val inView = if (view == null) emptyList() else points.filter { view.contains(it) }
    val shown = if (heroWindow.mask == null) inView else inView.filter { heroWindow.mask.contains(it) }
    val hiddenBy = heroWindow.over.associateWith { layer -> shown.filter { hides(layer, it) } }.filterValues { it.isNotEmpty() }
    val top1 = hiddenBy.entries.maxByOrNull { it.value.size }
    val union = hiddenBy.values.flatten().toSet().size
    // A product with a cut to report is reported as cut; the margin is judged only when it is not, so a product that
    // runs a little past an edge is not let through.
    val worst = if (edges.reportedCut) null else gapsOf(drawn, window, artboard).minByOrNull { it.second }
    val share = { count: Int -> if (points.isEmpty()) 0.0 else count.toDouble() / points.size }
    return HeroMeasure(
        heroWindow.shape, heroWindow.where, if (alone) null else picture.label, if (alone) "the product" else picture.label, drawn, artboard, heroWindow.maskWord,
        left, right, top, bottom,
        share(inView.size - shown.size), share(union),
        top1?.key?.let { nameOf(it) }, share(top1?.value?.size ?: 0),
        worst?.second, worst?.first, max(drawn.width / artboard.width, drawn.height / artboard.height),
        picture.facts.kind == PictureKind.SCENE,
        if (sampled && lines) lineCrossing(heroWindow, drawn) else null
    )
}

/**
 * The name of the first line of [window] whose stroke, as the renderer draws it, meets the visible part of the product drawn
 * in [drawn] inside [PICTURE_LINE_INSET]; null when none does.
 */
private fun lineCrossing(window: HeroWindow, drawn: Box): String? {
    val seen = window.view?.let { intersection(drawn, it) } ?: return null
    val core = ShapeArea(
        Rectangle2D.Double(
            seen.x + PICTURE_LINE_INSET * seen.width, seen.y + PICTURE_LINE_INSET * seen.height,
            seen.width * (1 - 2 * PICTURE_LINE_INSET), seen.height * (1 - 2 * PICTURE_LINE_INSET)
        )
    )
    return window.lines.firstOrNull { layer -> ShapeArea(lineOutline(layer)).apply { intersect(core) }.isEmpty.not() }?.let { nameOf(it) }
}

/**
 * What a line draws: its outline, turned as the renderer turns it, with the width of its stroke laid over the outline's
 * edge as the renderer lays it.
 */
internal fun lineOutline(layer: ShapeLayer): Shape = strokeOf(checkNotNull(layer.stroke)).createStrokedShape(
    outlineOf(layer)
)

/**
 * The findings of one measured window. A pack shot's product is judged for all five: the cut, the mask, the cover, the
 * margin and the size. A scene's product, whose box was located by the model and is approximate, is judged for the
 * first three only, with the same limits and the same sentences: a scene is worth its surroundings, so no size floor
 * and no margin apply.
 */
internal fun heroFindings(measure: HeroMeasure): List<Finding> = buildList {
    val shape = measure.shape
    val name = measure.name
    if (measure.cut > PICTURE_MAX_CUT) {
        val sides = listOf("left" to measure.cutLeft, "right" to measure.cutRight, "top" to measure.cutTop, "bottom" to measure.cutBottom)
            .filter { it.second > SIDE_REPORTED }
            .map { it.first }
        val vertical = measure.cutHigh >= measure.cutWide
        val focus = if (vertical) (if (measure.cutTop > measure.cutBottom) "top" else "bottom") else (if (measure.cutLeft > measure.cutRight) "left" else "right")
        // The studio sets zoom and focus of a pack shot's window (PlanFit.kt), and every measure here is of a pack
        // shot: what the model can change is the window.
        add(Finding(
            Kind.CUT, shape, measure.label,
            "${shape.word} picture (${measure.where}): $name is cut at the ${sides.joinToString(" and ").ifEmpty { focus }} (${percent(measure.cut)}% of its " +
                "${if (vertical) "height" else "width"} is out of view); make the window ${if (vertical) "taller" else "wider"}"
        ))
    }
    if (measure.masked > PICTURE_MAX_MASKED) {
        add(Finding(
            Kind.MASK, shape, measure.label,
            "${shape.word} picture (${measure.where}): the ${measure.maskWord} window hides ${percent(measure.masked)}% of $name at its edges; use a window with no mask or make the window larger"
        ))
    }
    if (measure.covered > PICTURE_MAX_COVERED) {
        val by = checkNotNull(measure.coveredBy)
        val named = objectOf(by)
        val lies = liesIn(measure)
        add(Finding(
            Kind.COVER, shape, measure.label,
            if (measure.coveredByShare > PICTURE_MAX_COVERED || measure.coveredByShare >= measure.covered * 0.9) {
                "${shape.word} $by (${measure.where}): it covers ${percent(measure.coveredByShare)}% of $name, $lies; move $named off the product or move the window"
            } else {
                "${shape.word} $by (${measure.where}): it and other layers over the picture cover ${percent(measure.covered)}% of $name, $lies; move $named and the others off the product or move the window"
            }
        ))
    }
    measure.crossedBy?.let { by ->
        add(Finding(Kind.LINE, shape, measure.label, "${shape.word} $by (${measure.where}): its line crosses $name, ${liesIn(measure)}; move ${objectOf(by)} off the product or move the window"))
    }
    if (measure.scene) return@buildList
    val margin = measure.margin
    if (margin != null && margin < PICTURE_MIN_MARGIN) {
        val sideways = measure.marginSide == "left" || measure.marginSide == "right"
        val extent = if (sideways) "width" else "height"
        val relation = if (margin < 0) {
            "runs ${"%.1f".format(Locale.ROOT, -margin * 100)}% of the window's $extent past its ${measure.marginSide} edge"
        } else {
            "comes within ${"%.1f".format(Locale.ROOT, margin * 100)}% of the window's $extent of its ${measure.marginSide} edge"
        }
        add(Finding(
            Kind.MARGIN, shape, measure.label,
            "${shape.word} picture (${measure.where}): $name $relation; keep at least ${percent(PICTURE_MIN_MARGIN)}% clear by making the window ${if (sideways) "wider" else "taller"}"
        ))
    }
    val least = sizeFloor(shape)
    if (measure.size < least) {
        add(Finding(
            Kind.SIZE, shape, measure.label,
            "${shape.word} picture (${measure.where}): $name is drawn at ${"%.1f".format(Locale.ROOT, measure.size * 100)}% of the artboard; it needs at least ${percent(least)}%; make the window larger"
        ))
    }
}
