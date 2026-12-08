package io.github.clacy44.creative.pipeline.template.plan

import io.github.clacy44.creative.pipeline.document.BadgeLayer
import io.github.clacy44.creative.pipeline.document.BadgeShape
import io.github.clacy44.creative.pipeline.document.ColorRef
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Crop
import io.github.clacy44.creative.pipeline.document.CtaLayer
import io.github.clacy44.creative.pipeline.document.Fill
import io.github.clacy44.creative.pipeline.document.ImageLayer
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.LinearFill
import io.github.clacy44.creative.pipeline.document.LogoLayer
import io.github.clacy44.creative.pipeline.document.PICTURE_WINDOW_SLOTS
import io.github.clacy44.creative.pipeline.document.ShapeKind
import io.github.clacy44.creative.pipeline.document.ShapeLayer
import io.github.clacy44.creative.pipeline.document.SolidFill
import io.github.clacy44.creative.pipeline.document.TextLayer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.FontRegistry
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.color.contrastRatio
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.render.draw.coverSource
import io.github.clacy44.creative.pipeline.render.draw.reduceTo
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import io.github.clacy44.creative.pipeline.render.draw.strokeOf
import io.github.clacy44.creative.pipeline.template.Built
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.layoutArtboardOf
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.layout.layoutFormatOf
import io.github.clacy44.creative.pipeline.template.plan.fit.enlargeToSizeFloor
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Shape
import java.awt.geom.AffineTransform
import java.awt.geom.Area as ShapeArea
import java.awt.geom.Ellipse2D
import java.awt.geom.PathIterator
import java.awt.geom.Point2D
import java.awt.geom.Rectangle2D
import java.awt.image.BufferedImage
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

// What the studio measures of a product photograph, and the rules a layout must meet to show that product well. Every
// number below is a first estimate: the four built-in templates meet them on the seeded photograph (PlanPictureTest),
// and a number moves only on that evidence.

/** The longest side, in pixels, of the copy of a photograph that is measured. */
const val PICTURE_SCAN_SIDE = 256

/**
 * The border band that gives the photograph's ground: this share of each edge, at least [PICTURE_BORDER_MIN] pixels.
 */
const val PICTURE_BORDER_SHARE = 0.03

const val PICTURE_BORDER_MIN = 2

/**
 * A pixel is foreground when its largest difference in one color channel from the ground is more than this (of 255).
 */
const val PICTURE_FOREGROUND_DISTANCE = 28

/** The ground is plain when at least this share of the border band is within [PICTURE_FOREGROUND_DISTANCE] of it. */
const val PICTURE_PLAIN_SHARE = 0.92

/**
 * A row or column is occupied when at least this share of its pixels (and at least [PICTURE_OCCUPIED_MIN] of them) are
 * foreground.
 */
const val PICTURE_OCCUPIED_SHARE = 0.015

const val PICTURE_OCCUPIED_MIN = 2

/**
 * The second pass: inside the box the first pass found, a row or column belongs to the product only when this share of
 * the box's other side is foreground. A cast shadow that runs out from under the product is a few pixels thick and
 * fails this; the product's own rows and columns, including a thin product's, are the whole of the box's other side and
 * pass.
 */
const val PICTURE_BODY_SHARE = 0.10

/**
 * A pack shot's subject covers between these shares of the photograph's area, and touches at most [PICTURE_MAX_TOUCHED]
 * of its four edges.
 */
const val PICTURE_MIN_AREA = 0.02

const val PICTURE_MAX_AREA = 0.75

const val PICTURE_MAX_TOUCHED = 2

/** The most of the product's width or height a window may leave out of view. */
const val PICTURE_MAX_CUT = 0.02

/**
 * The most of the product (as a share of the points sampled over it) that the window's mask may hide, and that layers
 * drawn over the picture may cover.
 */
const val PICTURE_MAX_MASKED = 0.05

const val PICTURE_MAX_COVERED = 0.05

/**
 * The least gap between the product and a window edge that lies inside the artboard, as a share of the window's width
 * or height.
 */
const val PICTURE_MIN_MARGIN = 0.03

/**
 * The least the product may be drawn at: the larger of its width over the artboard's and its height over the
 * artboard's. 80 percent of what the tightest of the studio's four plan families draws on the seeded pack shot (its
 * arch in the portrait shape, 34.6 percent): a floor the studio's own designs do not meet is no floor.
 */
const val PICTURE_MIN_SIZE = 0.28

/**
 * The same for the tall and skyscraper shapes, which have little width to give (80 percent of the built-in orbit's 25.2
 * percent in the tall shape).
 */
const val PICTURE_MIN_SIZE_NARROW = 0.20

/**
 * A band of whole rows (columns in the square and landscape shapes) this share of the artboard or more that holds only
 * color is a problem.
 */
const val PICTURE_MAX_EMPTY_BAND = 1.0 / 3

/**
 * A line (the stroke of an outline, a ring or arcs, drawn after the picture) crosses the product when it meets the
 * product's visible box less this share of its width and of its height on each side: a line that only grazes the edge
 * of the box is not a crossing.
 */
const val PICTURE_LINE_INSET = 0.02

/**
 * A button whose color has less contrast than this (the ratio of the words' rule, from 1 to 21) with the flat color
 * under its center has lost its shape.
 */
const val PICTURE_MIN_BUTTON_CONTRAST = 1.3

/**
 * A line drawn after a panel the words sit on (an outline, a ring or arcs, listed after the panel) of which this many
 * cells pass beyond the panel's edge into it is refused: it is drawn across the panel the words are on (a line lying on
 * the edge counts for nothing). 1.6602 is the midpoint of the longest length in any design that must pass, 0 cells
 * (every design on file, with both brands, and "Golden Sun Arch", made-s1h3dtvj, have none), and the shorter of the two
 * lengths that must be refused, 3.3204 cells (Golden Triangle Orbit, square shape, panel 4 over panel 1; its landscape
 * shape gives 5.4255).
 */
const val PICTURE_MAX_WORDS_LINE = 1.6602

/**
 * The least share of the artboard the product is drawn at in [shape]: [PICTURE_MIN_SIZE], or [PICTURE_MIN_SIZE_NARROW]
 * in the tall and skyscraper shapes.
 */
internal fun sizeFloor(shape: AspectClass): Double = if (shape == AspectClass.TALL || shape == AspectClass.SKYSCRAPER) PICTURE_MIN_SIZE_NARROW else PICTURE_MIN_SIZE

/** The points sampled along each side of the product when counting what hides it. */
const val PICTURE_SAMPLES = 24

/** The most sentences [pictureProblems] gives. */
const val MAX_PICTURE_PROBLEMS = 12

private const val PROOF_HERO = "hero/proof"
internal const val EDGE_TOLERANCE = 0.5
private const val SIDE_REPORTED = 0.005

/** A rectangle in fractions of a picture: [x] and [w] of its width, [y] and [h] of its height. */
data class Frac(
    val x: Double,
    val y: Double,
    val w: Double,
    val h: Double
)

/**
 * What the studio knows of a photograph: its size, whether it shows one product on a plain ground
 * ([PictureKind.PACK_SHOT]) or anything else ([PictureKind.SCENE]), where the product is ([subject], with no padding)
 * and the [ground] color (only for a pack shot). A pack shot's subject is measured from its pixels; a scene has none
 * unless the model located the product in it (SubjectLocator), when it keeps its kind and carries the located box as
 * its subject ([located]).
 */
data class PictureFacts(
    val width: Int,
    val height: Int,
    val kind: PictureKind,
    val subject: Frac?,
    val ground: Color?
)

/**
 * True for a scene whose product was located: it is not a pack shot, and it has a subject box that is approximate,
 * where a pack shot's is measured.
 */
val PictureFacts.located: Boolean get() = kind == PictureKind.SCENE && subject != null

/** True for a pack shot or a product on its own backdrop, with its exact subject. */
internal val PictureFacts.measured: Boolean get() = (kind == PictureKind.PACK_SHOT || kind == PictureKind.PRODUCT) && subject != null

/**
 * The scene of [this] photograph with [box] as the product's place in it; the facts of a pack shot are never changed.
 */
fun PictureFacts.locatedAt(box: Frac): PictureFacts = if (kind == PictureKind.SCENE) copy(subject = box) else this

/**
 * A photograph's facts with the name the request gives it ([label], such as "product 1") and the asset that holds it.
 */
class LabeledFacts(
    val label: String,
    val asset: String,
    val facts: PictureFacts
)

/**
 * Measures a photograph: a copy of at most [PICTURE_SCAN_SIDE] pixels is scanned; the ground is the median color of
 * the border band; a pixel far from it is foreground; the subject is the first to the last occupied row and column,
 * found in two passes (a loose one over the whole copy, then a strict one inside the box it found,
 * [PICTURE_BODY_SHARE], which sheds a cast shadow). A pack shot has a plain ground and one subject that is neither
 * tiny, nor most of the picture, nor against more than two edges; every other photograph is a scene with no subject.
 * Transparent pixels are taken as white.
 */
fun measurePicture(image: BufferedImage): PictureFacts {
    val scan = scanCopy(image)
    val w = scan.width
    val h = scan.height
    val pixels = IntArray(w * h)
    scan.getRGB(0, 0, w, h, pixels, 0, w)
    val colors = Array(w * h) { whiteBlended(pixels[it]) }
    val bandCols = max(PICTURE_BORDER_MIN, ceil(PICTURE_BORDER_SHARE * w).toInt())
    val bandRows = max(PICTURE_BORDER_MIN, ceil(PICTURE_BORDER_SHARE * h).toInt())
    val inBand = { x: Int, y: Int -> x < bandCols || x >= w - bandCols || y < bandRows || y >= h - bandRows }
    val band = (0 until h).flatMap { y -> (0 until w).filter { x -> inBand(x, y) }.map { x -> colors[y * w + x] } }
    val ground = Color(median(band.map { it[0] }), median(band.map { it[1] }), median(band.map { it[2] }))
    val far = BooleanArray(w * h) { distance(colors[it], ground) > PICTURE_FOREGROUND_DISTANCE }
    val plain = band.count { distance(it, ground) <= PICTURE_FOREGROUND_DISTANCE } >= PICTURE_PLAIN_SHARE * band.size
    val scene = PictureFacts(image.width, image.height, PictureKind.SCENE, null, null)
    if (!plain) return scene
    val rough = occupied(far, w, 0 until w, 0 until h, PICTURE_OCCUPIED_SHARE)
    if (rough.first.isEmpty() || rough.second.isEmpty()) return scene
    val (cols, rows) = occupied(
        far,
        w,
        rough.first.first()..rough.first.last(),
        rough.second.first()..rough.second.last(),
        PICTURE_BODY_SHARE
    )
    if (rows.isEmpty() || cols.isEmpty()) return scene
    val subject = Frac(
        cols.first().toDouble() / w,
        rows.first().toDouble() / h,
        (cols.last() + 1 - cols.first()).toDouble() / w,
        (rows.last() + 1 - rows.first()).toDouble() / h
    )
    val touched = listOf(
        cols.first() < bandCols,
        cols.last() >= w - bandCols,
        rows.first() < bandRows,
        rows.last() >= h - bandRows
    ).count { it }
    val area = subject.w * subject.h
    if (area !in PICTURE_MIN_AREA..PICTURE_MAX_AREA || touched > PICTURE_MAX_TOUCHED) return scene
    return PictureFacts(image.width, image.height, PictureKind.PACK_SHOT, subject, ground)
}

/**
 * The columns and rows of the window [xs] by [ys] that hold at least [share] of its rows or columns, and at least
 * [PICTURE_OCCUPIED_MIN] pixels, of foreground.
 */
private fun occupied(
    far: BooleanArray,
    w: Int,
    xs: IntRange,
    ys: IntRange,
    share: Double
): Pair<List<Int>, List<Int>> {
    val cols = xs.filter { x -> ys.count { y -> far[y * w + x] } >= max(PICTURE_OCCUPIED_MIN.toDouble(), share * ys.count()) }
    val rows = ys.filter { y -> xs.count { x -> far[y * w + x] } >= max(PICTURE_OCCUPIED_MIN.toDouble(), share * xs.count()) }
    return cols to rows
}

private fun scanCopy(image: BufferedImage): BufferedImage {
    val longest = max(image.width, image.height)
    if (longest <= PICTURE_SCAN_SIDE) return image
    val factor = PICTURE_SCAN_SIDE.toDouble() / longest
    return reduceTo(image, max(1, (image.width * factor).roundToInt()), max(1, (image.height * factor).roundToInt()))
}

/** The red, green and blue of an ARGB pixel laid over white. */
private fun whiteBlended(argb: Int): IntArray {
    val alpha = (argb ushr 24) / 255.0
    fun over(channel: Int) = (channel * alpha + 255 * (1 - alpha)).roundToInt()
    return intArrayOf(over((argb shr 16) and 0xFF), over((argb shr 8) and 0xFF), over(argb and 0xFF))
}

private fun median(values: List<Int>): Int = values.sorted()[values.size / 2]

private fun distance(color: IntArray, ground: Color): Int =
    maxOf(abs(color[0] - ground.red), abs(color[1] - ground.green), abs(color[2] - ground.blue))

private fun luminance(color: Color): Double {
    fun channel(value: Int): Double = (value / 255.0).let { if (it <= 0.03928) it / 12.92 else ((it + 0.055) / 1.055).pow(
        2.4
    )
    }
    return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
}

internal fun percent(share: Double): Int = (share * 100).roundToInt()

/** What the studio found in the photograph, as one sentence for the request. */
fun pictureFactSentence(facts: PictureFacts): String {
    val subject = facts.subject
    val ground = facts.ground
    if (facts.located && subject != null) {
        return "It is a scene; the product spans ${floor(subject.x * 100).toInt()} to ${ceil((subject.x + subject.w) * 100).toInt()} percent of the width and " +
            "${floor(subject.y * 100).toInt()} to ${ceil((subject.y + subject.h) * 100).toInt()} percent of the height of the photograph. " +
            "Keep all of it in view, and put no panel, gradient or words over it; the studio moves the photograph inside your window to help, but cannot move your panels."
    }
    if (facts.kind == PictureKind.PRODUCT && subject != null) {
        return "It is a product on its own backdrop, which rule 9 treats as a pack shot: the product spans " +
            "${floor(subject.x * 100).toInt()}% to ${ceil((subject.x + subject.w) * 100).toInt()}% of the photograph's width and " +
            "${floor(subject.y * 100).toInt()}% to ${ceil((subject.y + subject.h) * 100).toInt()}% of its height. " +
            "The window may cut the backdrop around it, never the product; draw no panel, fade or line over the product, and keep the badge, the logo and the words off it."
    }
    if (facts.kind != PictureKind.PACK_SHOT || subject == null || ground == null) return "It is a scene; the studio found no single product in it."
    val tone = if (luminance(ground) > 0.4) "light" else "dark"
    val hex = "#%02X%02X%02X".format(ground.red, ground.green, ground.blue)
    return "It is a pack shot: the product stands on a plain $tone ground ($hex) and spans " +
        "${floor(subject.x * 100).toInt()}% to ${ceil((subject.x + subject.w) * 100).toInt()}% of the photograph's width and " +
        "${floor(subject.y * 100).toInt()}% to ${ceil((subject.y + subject.h) * 100).toInt()}% of its height."
}

/** The artboard a shape is guided on: the width over the height of the first preset of that shape. */
internal fun nominalAspect(shape: AspectClass): Double = builtInFormats().first { aspectClassOf(it) == shape }.let { it.width.toDouble() / it.height }

/**
 * The window shapes, as cells of width over cells of height, in which a window of [shape] at zoom 100 and focus center
 * keeps all of a pack shot's (or a product on its own backdrop's) product in view with the margin of
 * [PICTURE_MIN_MARGIN] in every size of [formats] that has [shape] at once: found by trying every window from 2 to 12
 * cells each way and taking the least and the greatest ratio that does, to two decimals, inward. Null for a scene and
 * for a product no window can keep whole.
 */
fun windowGuide(
    facts: PictureFacts,
    shape: AspectClass,
    formats: List<Format> = builtInFormats()
): ClosedFloatingPointRange<Double>? {
    if (!facts.measured) return null
    val subject = facts.subject ?: return null
    val aspects = formats.filter { layoutClassOf(it) == shape }.map { layoutFormatOf(it).let { f -> f.width.toDouble() / f.height } }.ifEmpty { listOf(nominalAspect(shape)) }
    val keeps = (2..GRID).flatMap { w -> (2..GRID).map { h -> w to h } }.filter { (w, h) ->
        aspects.all { aspect ->
            val window = Box(0.0, 0.0, w * aspect, h.toDouble())
            val source = coverSource(facts.width.toDouble(), facts.height.toDouble(), window, Crop())
            val drawn = drawnSubject(facts, subject, window, source)
            val roomX = PICTURE_MIN_MARGIN * window.width
            val roomY = PICTURE_MIN_MARGIN * window.height
            drawn.x >= window.x + roomX && drawn.y >= window.y + roomY &&
                drawn.x + drawn.width <= window.x + window.width - roomX && drawn.y + drawn.height <= window.y + window.height - roomY
        }
    }.map { (w, h) -> w.toDouble() / h }
    if (keeps.isEmpty()) return null
    val low = ceil(keeps.min() * 100) / 100
    val high = floor(keeps.max() * 100) / 100
    return low..high
}

/**
 * For each shape in which a window can keep the pack shot's product whole, two sentences: the window shapes that keep
 * it whole, and the smallest window that draws it at the size floor ([smallestWindowSentence]); none for a scene.
 */
fun windowGuides(facts: PictureFacts, formats: List<Format> = builtInFormats()): List<String> = planShapes.flatMap { shape ->
    val range = windowGuide(facts, shape, formats) ?: return@flatMap emptyList()
    listOfNotNull(rangeSentence(shape, range), smallestWindowSentence(facts, shape, formats))
}

private fun rangeSentence(shape: AspectClass, range: ClosedFloatingPointRange<Double>): String =
    "${shape.word}: a window keeps all of the product in view when its width in cells divided by its height in cells is between " +
        "${"%.2f".format(Locale.ROOT, range.start)} and ${"%.2f".format(Locale.ROOT, range.endInclusive)}."

/**
 * For a repair after a refusal at the picture stage: the range sentence ([windowGuide]) of every shape that one of
 * [problems] names (each begins with its shape's word),
 * for every pack shot or product on its own backdrop among [pictures], worked out over every size of [formats]; the sentence of a campaign with several of them begins
 * with the name of the product it is about.
 */
fun windowRangeSentences(
    pictures: List<LabeledFacts>,
    problems: List<String>,
    formats: List<Format> = builtInFormats()
): List<String> {
    val shapes = planShapes.filter { shape -> problems.any { it.startsWith(shape.word + " ") } }
    val measured = pictures.filter { it.facts.measured }
    return measured.flatMap { picture ->
        shapes.mapNotNull { shape -> windowGuide(picture.facts, shape, formats)?.let { rangeSentence(shape, it) }?.let { if (measured.size == 1) it else "${picture.label}: $it" } }
    }
}

private fun drawnSubject(facts: PictureFacts, subject: Frac, window: Box, source: Box): Box {
    val ratio = window.width / source.width
    val x = window.x + (subject.x * facts.width - source.x) * ratio
    val y = window.y + (subject.y * facts.height - source.y) * ratio
    return Box(x, y, subject.w * facts.width * ratio, subject.h * facts.height * ratio)
}

/** The kinds of problem [pictureProblems] finds, in the order of its sentences. */
internal enum class Kind { CUT, MASK, COVER, LINE, MARGIN, SIZE, BAND, BUTTON, STUB, SLIVER, WORDS_LINE }

internal class Finding(
    val kind: Kind,
    val shape: AspectClass,
    val label: String?,
    val sentence: String
)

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

/** The longest empty band of one size: from [from] to [to] along an axis [length] long. */
internal class BandMeasure(
    val shape: AspectClass,
    val where: String,
    val byRows: Boolean,
    val from: Double,
    val to: Double,
    val length: Double
) {
    val share: Double = (to - from) / length
}

/**
 * One size's button and what lies under its center, when both are one flat color: the button's color role ([role]),
 * what it lies on as a sentence names it ([under]: "the ground" or the name of the panel) and the contrast ratio of the
 * two colors.
 */
internal class ButtonMeasure(
    val shape: AspectClass,
    val where: String,
    val name: String,
    val role: String,
    val under: String,
    val ratio: Double
)

internal class Measured(
    val heroes: List<HeroMeasure>,
    val bands: List<BandMeasure>,
    val buttons: List<ButtonMeasure> = emptyList(),
    val cuts: List<CutMeasure> = emptyList(),
    val slivers: List<SliverMeasure> = emptyList(),
    val wordsLines: List<WordsLineMeasure> = emptyList()
)

/**
 * Check 11, run by the designer on a candidate and never by [checkPlan], [acceptPlan] or [proveTemplate]: it needs the
 * photograph, which a stored layout does not know. It builds [template] in every size of [formats] that falls into one
 * of the five shapes a plan writes (the wide and strip shapes are the family's), with [content] and the hero set to the
 * first of [pictures], and measures the hero window with the renderer's own crop (coverSource) and outlines
 * (shapePath). For every picture that is a pack shot it finds that the window cuts the product (more than
 * [PICTURE_MAX_CUT] of its width or height out of view), that the mask hides it (more than [PICTURE_MAX_MASKED] of 24
 * by 24 points sampled over it), that a shape, badge, logo, text or button drawn after the picture covers it (more than
 * [PICTURE_MAX_COVERED]), that it lies within [PICTURE_MIN_MARGIN] of a window edge inside the artboard, or that it is
 * drawn smaller than [PICTURE_MIN_SIZE] (narrow shapes [PICTURE_MIN_SIZE_NARROW]) of the artboard. For a scene whose
 * product was located only the first three are found (the cut, the mask and the cover), with the same limits and
 * sentences. For every picture kind, and with no picture at all, it finds a band of whole rows or columns of
 * [PICTURE_MAX_EMPTY_BAND] or more that meets no picture window, words, button, logo, badge or shape that is not a
 * rectangle. A line drawn after the picture (an outline, a ring or arcs: a stroke and no fill) that crosses the
 * product's visible box is found, for a pack shot and for a located scene ([PICTURE_LINE_INSET]). For every picture
 * kind, and with no picture at all, a button whose flat color is within [PICTURE_MIN_BUTTON_CONTRAST] of the flat
 * color under its center ([buttonMeasures]) is found too, and so is a line drawn after a panel the words sit on that
 * runs across it ([wordsLineMeasures], [PICTURE_MAX_WORDS_LINE]). A filled decoration with straight sides with less
 * than [PICTURE_MIN_ON_ARTBOARD] of itself on the artboard is found too, for every picture kind and with no picture
 * ([cutMeasures]). One sentence per shape and kind (and picture), naming the first size that fails and what to change;
 * at most [MAX_PICTURE_PROBLEMS]. When [content] holds the product alone over a backdrop the document has a Product
 * layer, and the product is measured where the engine draws it ([HeroWindow.product]), not where it stood in its
 * photograph; for one photograph the product is where the photograph and the crop put it.
 */
fun pictureProblems(
    template: Template,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts>
): List<String> = firstOfEachShape(
    pictureFindings(template, formats, content, tokens, fonts, pictures),
    { f -> f.shape },
    MAX_PICTURE_PROBLEMS
).map { it.sentence }

/**
 * Every fault [pictureProblems] finds, before the limit of [MAX_PICTURE_PROBLEMS] is applied: one for each shape, kind
 * and picture, in the order of the shapes and then of [Kind]. The enlargement of a window ([enlargeToSizeFloor]) reads
 * the kinds to know whether the size floor is the only fault.
 */
internal fun pictureFindings(
    template: Template,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts>
): List<Finding> {
    val measured = measurePictureRules(template, formats, content, tokens, fonts, pictures)
    val found = buildList {
        measured.heroes.flatMapTo(this) { heroFindings(it) }
        measured.bands.mapNotNullTo(this) { bandFinding(it) }
        measured.buttons.mapNotNullTo(this) { buttonFinding(it) }
        addAll(cutFindings(measured.cuts))
        addAll(sliverFindings(measured.slivers))
        measured.wordsLines.groupBy { it.shape }.values.mapNotNullTo(this) { wordsLineFinding(it.maxBy { m -> m.cells }) }
    }
    val seen = mutableSetOf<Triple<AspectClass, Kind, String?>>()
    return found
        .filter { seen.add(Triple(it.shape, it.kind, it.label)) }
        .sortedWith(compareBy({ planShapes.indexOf(it.shape) }, { it.kind.ordinal }))
}

/**
 * At most [max] of [items], picked in rounds: round k takes the k-th item of each shape ([shapeOf]), the shapes in the
 * order of their first appearance, until [max] items are picked or none is left. The picked items are returned in their
 * original order, so that a list of [max] or fewer is unchanged and no shape is hidden by another.
 */
internal fun <T> firstOfEachShape(items: List<T>, shapeOf: (T) -> AspectClass, max: Int): List<T> {
    val byShape = items.withIndex().groupBy { shapeOf(it.value) }.values
    val picked = mutableSetOf<Int>()
    var round = 0
    while (picked.size < max && byShape.any { it.size > round }) {
        for (group in byShape) {
            if (picked.size < max) group.getOrNull(round)?.let { picked += it.index }
        }
        round++
    }
    return items.filterIndexed { index, _ -> index in picked }
}

/**
 * At most [max] of the picture rules' [sentences] (each begins with its shape's word), picked one shape at a time
 * ([firstOfEachShape]) and kept in their own order, so that a list cut short still names every shape it can.
 */
fun spreadByShape(sentences: List<String>, max: Int): List<String> =
    firstOfEachShape(
        sentences,
        { s -> planShapes.firstOrNull { s.startsWith(it.word + " ") } ?: planShapes.first() },
        max
    )

/** Everything [pictureProblems] measures, size by size in the order of [formats], before any threshold is applied. */
internal fun measurePictureRules(
    template: Template,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry,
    pictures: List<LabeledFacts>
): Measured {
    val hero = heroAssetOf(content, pictures)
    // A pack shot's measured subject, and a scene's located one, are judged; the findings that apply to a scene are
    // fewer (heroFindings).
    val packShots = pictures.filter { it.facts.subject != null }
    val heroes = mutableListOf<HeroMeasure>()
    val bands = mutableListOf<BandMeasure>()
    val buttons = mutableListOf<ButtonMeasure>()
    val cuts = mutableListOf<CutMeasure>()
    val slivers = mutableListOf<SliverMeasure>()
    val wordsLines = mutableListOf<WordsLineMeasure>()
    for (shape in planShapes) for (format in formats.filter { layoutClassOf(template, it) == shape }) {
        val document = builtFor(template, format, content.copy(hero = hero), tokens, fonts) ?: continue
        val where = "${format.name} ${format.width}x${format.height}"
        val window = heroWindowOf(document, shape, where, layoutArtboardOf(template, format))
        heroes += heroMeasures(window, packShots)
        bands += bandMeasure(document, shape, where)
        buttons += buttonMeasures(document, shape, where, tokens)
        cuts += cutMeasures(document, shape, where)
        slivers += sliverMeasures(document, window, tokens, shape, where)
        wordsLines += wordsLineMeasures(document, shape, where, tokens)
    }
    return Measured(heroes, bands, buttons, cuts, slivers, wordsLines)
}

private fun builtFor(
    template: Template,
    format: Format,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry
): CreativeDocument? = try {
    (buildDocument(template, format, content, tokens, fonts) as? Built)?.document
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null // the proof says that the engine stopped; this check has nothing to measure
}

internal fun boxOf(layer: Layer) = Box(layer.x, layer.y, layer.width, layer.height)

private fun artboardOf(document: CreativeDocument) = Box(
    0.0,
    0.0,
    document.artboard.width.toDouble(),
    document.artboard.height.toDouble()
)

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
private fun maskOutline(picture: ImageLayer): Shape? = picture.mask?.let { shapePath(it.shape, boxOf(picture), it.cornerRadius, it.points) }

/** Whether a layer draws a line and no surface: no fill, and a stroke that shows. */
private fun isLine(layer: ShapeLayer): Boolean = layer.fill == null && (layer.stroke?.width ?: 0.0) > 0.0 && layer.opacity > 0.0

private fun heroAssetOf(content: CreativeContent, pictures: List<LabeledFacts>): String = pictures.firstOrNull()?.asset ?: content.hero ?: PROOF_HERO

private fun heroMeasures(window: HeroWindow?, packShots: List<LabeledFacts>): List<HeroMeasure> {
    if (window == null) return emptyList()
    return packShots.map { measureHero(window, it, window.crop, packShots.size == 1, lines = true) }
}

/**
 * What one pack shot's product comes to in [w] when the window is drawn with [crop]. [alone] is true when the campaign
 * has one pack shot, which the sentences then call "the product". With [sampled] false the points that are sampled over
 * the product are not (what hides it, and what covers it, are 0): the measures that are arithmetic on the product's box
 * are all the same, and the fit asks for them often. [lines] true (with [sampled]) also finds the line of the window's
 * [HeroWindow.lines] that crosses the product ([lineCrossing]), which takes the area of a stroked outline: the picture
 * rules ask for it once per built document, the fit never does.
 */
internal fun measureHero(
    w: HeroWindow,
    picture: LabeledFacts,
    crop: Crop,
    alone: Boolean,
    sampled: Boolean = true,
    lines: Boolean = false
): HeroMeasure {
    val subject = checkNotNull(picture.facts.subject)
    val window = w.window
    val view = w.view
    val artboard = w.artboard
    val edges = edgesOf(picture.facts, subject, window, view, crop, w.product)
    val drawn = edges.drawn
    val (left, right, top, bottom) = edges.cuts
    val points = if (sampled) samplePoints(drawn) else emptyList()
    val inView = if (view == null) emptyList() else points.filter { view.contains(it) }
    val shown = if (w.mask == null) inView else inView.filter { w.mask.contains(it) }
    val hiddenBy = w.over.associateWith { layer -> shown.filter { hides(layer, it) } }.filterValues { it.isNotEmpty() }
    val top1 = hiddenBy.entries.maxByOrNull { it.value.size }
    val union = hiddenBy.values.flatten().toSet().size
    // A product with a cut to report is reported as cut; the margin is judged only when it is not, so a product that
    // runs a little past an edge is not let through.
    val worst = if (edges.reportedCut) null else gapsOf(drawn, window, artboard).minByOrNull { it.second }
    val share = { count: Int -> if (points.isEmpty()) 0.0 else count.toDouble() / points.size }
    return HeroMeasure(
        w.shape, w.where, if (alone) null else picture.label, if (alone) "the product" else picture.label, drawn, artboard, w.maskWord,
        left, right, top, bottom,
        share(inView.size - shown.size), share(union),
        top1?.key?.let { nameOf(it) }, share(top1?.value?.size ?: 0),
        worst?.second, worst?.first, max(drawn.width / artboard.width, drawn.height / artboard.height),
        picture.facts.kind == PictureKind.SCENE,
        if (sampled && lines) lineCrossing(w, drawn) else null
    )
}

/**
 * The name of the first line of [w] whose stroke, as the renderer draws it, meets the visible part of the product drawn
 * in [drawn] inside [PICTURE_LINE_INSET]; null when none does.
 */
private fun lineCrossing(w: HeroWindow, drawn: Box): String? {
    val seen = w.view?.let { intersection(drawn, it) } ?: return null
    val core = ShapeArea(
        Rectangle2D.Double(
            seen.x + PICTURE_LINE_INSET * seen.width, seen.y + PICTURE_LINE_INSET * seen.height,
            seen.width * (1 - 2 * PICTURE_LINE_INSET), seen.height * (1 - 2 * PICTURE_LINE_INSET)
        )
    )
    return w.lines.firstOrNull { layer -> ShapeArea(lineOutline(layer)).apply { intersect(core) }.isEmpty.not() }?.let { nameOf(it) }
}

/**
 * What a line draws: its outline, turned as the renderer turns it, with the width of its stroke laid over the outline's
 * edge as the renderer lays it.
 */
internal fun lineOutline(layer: ShapeLayer): Shape = strokeOf(checkNotNull(layer.stroke)).createStrokedShape(
    outlineOf(layer)
)

/**
 * Where the drawn product lies for one crop, and the shares of its width and height that `view` leaves out on each
 * side.
 */
private class Edges(
    val drawn: Box,
    val cuts: List<Double>
) {
    val cutHigh: Double = min(1.0, cuts[2] + cuts[3])
    val cutWide: Double = min(1.0, cuts[0] + cuts[1])

    /** Whether the cut is more than [PICTURE_MAX_CUT], as [heroFindings] reports it. */
    val reportedCut: Boolean = max(cutWide, cutHigh) > PICTURE_MAX_CUT
}

private fun edgesOf(facts: PictureFacts, subject: Frac, window: Box, view: Box?, crop: Crop, product: Box?): Edges {
    val drawn = product ?: drawnSubject(facts, subject, window, coverSource(facts.width.toDouble(), facts.height.toDouble(), window, crop))
    val left = if (view == null) 1.0 else ((view.x - drawn.x) / drawn.width).coerceIn(0.0, 1.0)
    val right = if (view == null) 0.0 else ((drawn.x + drawn.width - (view.x + view.width)) / drawn.width).coerceIn(0.0, 1.0)
    val top = if (view == null) 1.0 else ((view.y - drawn.y) / drawn.height).coerceIn(0.0, 1.0)
    val bottom = if (view == null) 0.0 else ((drawn.y + drawn.height - (view.y + view.height)) / drawn.height).coerceIn(0.0, 1.0)
    return Edges(drawn, listOf(left, right, top, bottom))
}

/**
 * The gap from the product to each window edge that lies inside the artboard, as a share of the window's width or
 * height; negative when the product runs past the edge.
 */
private fun gapsOf(drawn: Box, window: Box, artboard: Box): List<Triple<String, Double, Boolean>> = listOf(
    Triple("left", (drawn.x - window.x) / window.width, window.x > EDGE_TOLERANCE),
    Triple(
        "right",
        (window.x + window.width - drawn.x - drawn.width) / window.width,
        window.x + window.width < artboard.width - EDGE_TOLERANCE
    ),
    Triple("top", (drawn.y - window.y) / window.height, window.y > artboard.y + EDGE_TOLERANCE),
    Triple(
        "bottom",
        (window.y + window.height - drawn.y - drawn.height) / window.height,
        window.y + window.height < artboard.y + artboard.height - EDGE_TOLERANCE
    )
).filter { it.third }

private fun maskWord(kind: ShapeKind): String = when (kind) {
    ShapeKind.ARCH -> "arch"
    ShapeKind.ELLIPSE -> "round"
    else -> "shaped"
}

private fun intersection(a: Box, b: Box): Box? {
    val x0 = max(a.x, b.x)
    val y0 = max(a.y, b.y)
    val x1 = min(a.x + a.width, b.x + b.width)
    val y1 = min(a.y + a.height, b.y + b.height)
    return if (x1 > x0 && y1 > y0) Box(x0, y0, x1 - x0, y1 - y0) else null
}

private fun Box.contains(point: Point2D): Boolean = point.x >= x && point.x <= x + width && point.y >= y && point.y <= y + height

private fun samplePoints(rect: Box): List<Point2D> =
    (0 until PICTURE_SAMPLES).flatMap { i ->
        (0 until PICTURE_SAMPLES).map { j ->
            Point2D.Double(
                rect.x + (i + 0.5) / PICTURE_SAMPLES * rect.width,
                rect.y + (j + 0.5) / PICTURE_SAMPLES * rect.height
            )
        }
    }

private fun covers(layer: Layer): Boolean = when (layer) {
    is ShapeLayer -> layer.fill != null && layer.opacity >= MIN_COVER_OPACITY / 100.0
    is BadgeLayer, is LogoLayer, is TextLayer, is CtaLayer -> true
    else -> false
}

/** The outline of what a layer draws, turned about its center as the renderer turns it. */
internal fun outlineOf(layer: Layer): Shape {
    val box = boxOf(layer)
    val shape: Shape = when (layer) {
        is ShapeLayer -> shapePath(layer.shape, box, layer.cornerRadius, layer.points)
        // A circle badge shows only its inscribed circle; every other badge fills its box.
        is BadgeLayer if layer.shape == BadgeShape.CIRCLE -> {
            val side = min(box.width, box.height)
            Ellipse2D.Double(box.x + (box.width - side) / 2, box.y + (box.height - side) / 2, side, side)
        }

        else -> Rectangle2D.Double(box.x, box.y, box.width, box.height)
    }
    if (layer.rotation == 0.0) return shape
    return AffineTransform
        .getRotateInstance(Math.toRadians(layer.rotation), box.x + box.width / 2, box.y + box.height / 2)
        .createTransformedShape(shape)
}

/**
 * How opaque [fill] is at the point, from 0 to 1: a flat color is opaque; a gradient has the opacity of its stops
 * along its line, laid as the renderer lays it.
 */
internal fun opacityAt(fill: Fill, box: Box, point: Point2D): Double = when (fill) {
    is SolidFill -> 1.0
    is LinearFill -> {
        val angle = Math.toRadians(fill.angle)
        val dx = cos(angle)
        val dy = sin(angle)
        val length = abs(box.width * dx) + abs(box.height * dy)
        val t = if (length == 0.0) 0.0 else (((point.x - (box.x + box.width / 2)) * dx + (point.y - (box.y + box.height / 2)) * dy) / length + 0.5).coerceIn(0.0, 1.0)
        val stops = fill.stops
        val after = stops.indexOfFirst { it.offset >= t }
        when {
            after == 0 -> stops.first().opacity
            after < 0 -> stops.last().opacity
            else -> {
                val a = stops[after - 1]
                val b = stops[after]
                if (b.offset <= a.offset) b.opacity else a.opacity + (b.opacity - a.opacity) * (t - a.offset) / (b.offset - a.offset)
            }
        }
    }
}

private fun hides(layer: Layer, point: Point2D): Boolean {
    if (!outlineOf(layer).contains(point)) return false
    val fill = (layer as? ShapeLayer)?.fill ?: return true
    return opacityAt(fill, boxOf(layer), point) * layer.opacity >= MIN_COVER_OPACITY / 100.0
}

/**
 * The end of the slot of the second and third circle of an arcs panel ("panel-4-arc3"), which the plan wrote as one
 * panel.
 */
private val arcSlotSuffix = Regex("-arc\\d+$")

/**
 * What a layer is called in a sentence: "panel 1", "button", "badge", "logo", "headline"; a circle of an arcs panel is
 * called by the panel.
 */
internal fun nameOf(layer: Layer): String = when (layer) {
    is CtaLayer -> "button"
    is BadgeLayer -> "badge"
    is LogoLayer -> "logo"
    else -> (layer.slot ?: layer.id).replace(arcSlotSuffix, "").replace('-', ' ')
}

/**
 * The name as an object in a sentence: "panel 1" and "scrim" stand alone, "the button" and "the headline" take an
 * article.
 */
private fun objectOf(name: String): String = if (name.any { it.isDigit() }) name else "the $name"

private fun cellsOf(from: Double, to: Double, length: Double): String {
    val first = floor(from / length * GRID + 1e-9).toInt().coerceIn(0, GRID - 1)
    val last = (ceil(to / length * GRID - 1e-9).toInt() - 1).coerceIn(first, GRID - 1)
    return "$first to $last"
}

/** Where the product lies as a sentence says it: "which lies in columns 7 to 10 and rows 3 to 10 (counted from 0)". */
private fun liesIn(m: HeroMeasure): String =
    "which lies in columns ${cellsOf(m.drawn.x, m.drawn.x + m.drawn.width, m.artboard.width)} and rows " +
        "${cellsOf(m.drawn.y - m.artboard.y, m.drawn.y - m.artboard.y + m.drawn.height, m.artboard.height)} (counted from 0)"

/**
 * The findings of one measured window. A pack shot's product is judged for all five: the cut, the mask, the cover, the
 * margin and the size. A scene's product, whose box was located by the model and is approximate, is judged for the
 * first three only, with the same limits and the same sentences: a scene is worth its surroundings, so no size floor
 * and no margin apply.
 */
private fun heroFindings(m: HeroMeasure): List<Finding> = buildList {
    val shape = m.shape
    val name = m.name
    if (m.cut > PICTURE_MAX_CUT) {
        val sides = listOf("left" to m.cutLeft, "right" to m.cutRight, "top" to m.cutTop, "bottom" to m.cutBottom)
            .filter { it.second > SIDE_REPORTED }
            .map { it.first }
        val vertical = m.cutHigh >= m.cutWide
        val focus = if (vertical) (if (m.cutTop > m.cutBottom) "top" else "bottom") else (if (m.cutLeft > m.cutRight) "left" else "right")
        // The studio sets zoom and focus of a pack shot's window (PlanFit.kt), and every measure here is of a pack
        // shot: what the model can change is the window.
        add(Finding(
            Kind.CUT, shape, m.label,
            "${shape.word} picture (${m.where}): $name is cut at the ${sides.joinToString(" and ").ifEmpty { focus }} (${percent(m.cut)}% of its " +
                "${if (vertical) "height" else "width"} is out of view); make the window ${if (vertical) "taller" else "wider"}"
        ))
    }
    if (m.masked > PICTURE_MAX_MASKED) {
        add(Finding(
            Kind.MASK, shape, m.label,
            "${shape.word} picture (${m.where}): the ${m.maskWord} window hides ${percent(m.masked)}% of $name at its edges; use a window with no mask or make the window larger"
        ))
    }
    if (m.covered > PICTURE_MAX_COVERED) {
        val by = checkNotNull(m.coveredBy)
        val named = objectOf(by)
        val lies = liesIn(m)
        add(Finding(
            Kind.COVER, shape, m.label,
            if (m.coveredByShare > PICTURE_MAX_COVERED || m.coveredByShare >= m.covered * 0.9) {
                "${shape.word} $by (${m.where}): it covers ${percent(m.coveredByShare)}% of $name, $lies; move $named off the product or move the window"
            } else {
                "${shape.word} $by (${m.where}): it and other layers over the picture cover ${percent(m.covered)}% of $name, $lies; move $named and the others off the product or move the window"
            }
        ))
    }
    m.crossedBy?.let { by ->
        add(Finding(Kind.LINE, shape, m.label, "${shape.word} $by (${m.where}): its line crosses $name, ${liesIn(m)}; move ${objectOf(by)} off the product or move the window"))
    }
    if (m.scene) return@buildList
    val margin = m.margin
    if (margin != null && margin < PICTURE_MIN_MARGIN) {
        val sideways = m.marginSide == "left" || m.marginSide == "right"
        val extent = if (sideways) "width" else "height"
        val relation = if (margin < 0) {
            "runs ${"%.1f".format(Locale.ROOT, -margin * 100)}% of the window's $extent past its ${m.marginSide} edge"
        } else {
            "comes within ${"%.1f".format(Locale.ROOT, margin * 100)}% of the window's $extent of its ${m.marginSide} edge"
        }
        add(Finding(
            Kind.MARGIN, shape, m.label,
            "${shape.word} picture (${m.where}): $name $relation; keep at least ${percent(PICTURE_MIN_MARGIN)}% clear by making the window ${if (sideways) "wider" else "taller"}"
        ))
    }
    val least = sizeFloor(shape)
    if (m.size < least) {
        add(Finding(
            Kind.SIZE, shape, m.label,
            "${shape.word} picture (${m.where}): $name is drawn at ${"%.1f".format(Locale.ROOT, m.size * 100)}% of the artboard; it needs at least ${percent(least)}%; make the window larger"
        ))
    }
}

private fun bandMeasure(document: CreativeDocument, shape: AspectClass, where: String): BandMeasure {
    val artboard = artboardOf(document)
    val byRows = shape == AspectClass.TALL || shape == AspectClass.PORTRAIT || shape == AspectClass.SKYSCRAPER
    val length = if (byRows) artboard.height else artboard.width
    val spans = document.layers.filter { it.visible && holdsMore(it) }.mapNotNull { layer ->
        intersection(boxOf(layer), artboard)?.let { if (byRows) it.y to it.y + it.height else it.x to it.x + it.width }
    }.sortedBy { it.first }
    var reach = 0.0
    var bestFrom = 0.0
    var bestTo = 0.0
    for ((from, to) in spans) {
        if (from - reach > bestTo - bestFrom) { bestFrom = reach; bestTo = from }
        reach = max(reach, to)
    }
    if (length - reach > bestTo - bestFrom) { bestFrom = reach; bestTo = length }
    return BandMeasure(shape, where, byRows, bestFrom, bestTo, length)
}

private fun bandFinding(m: BandMeasure): Finding? {
    if (m.share < PICTURE_MAX_EMPTY_BAND - 1e-9) return null
    return Finding(
        Kind.BAND, m.shape, null,
        "${m.shape.word} layout (${m.where}): ${if (m.byRows) "rows" else "columns"} ${cellsOf(m.from, m.to, m.length)} hold only color, " +
            "${percent(m.share)}% of the ${if (m.byRows) "height" else "width"}; put the picture, the words or a shape in them, or make what is next to them larger"
    )
}

/**
 * The color of [fill] when it is one flat color that shows as it is: a solid fill that is not see-through. Null for
 * no fill, a gradient and a see-through color.
 */
internal fun flatColor(fill: Fill?, tokens: BrandTokens): Color? = (fill as? SolidFill)
    ?.let { resolveColor(it.color, tokens) }
    ?.takeIf { it.alpha == 255 }

/**
 * What lies under [point] among the [before] layers (drawn before it, bottom first) and the artboard's [background]:
 * the topmost visible layer that holds the point and hides what is below it, as the cover rule counts one ([covers] and
 * [hides]), or the ground. The sentence's name of it and its flat color; null when it is a picture, words, a badge, a
 * logo or a shape that is not one flat opaque color at that point (a fade, a gradient, a tint), because no one color
 * is under the point.
 */
private fun groundUnder(
    before: List<Layer>,
    point: Point2D,
    background: ColorRef?,
    tokens: BrandTokens
): Pair<String, Color>? {
    for (layer in before.asReversed()) {
        if (!layer.visible) continue
        if (layer is ImageLayer) {
            if ((maskOutline(layer) ?: outlineOf(layer)).contains(point)) return null
            continue
        }
        if (!covers(layer) || !hides(layer, point)) {
            // A tint or a fade that does not hide what is below it still shows over it: the color under the point is
            // then a blend, and no one color is.
            if (layer is ShapeLayer && layer.fill != null && outlineOf(layer).contains(point) && opacityAt(layer.fill, boxOf(layer), point) * layer.opacity > 0.0) return null
            continue
        }
        val panel = layer as? ShapeLayer ?: return null
        val color = flatColor(panel.fill, tokens)?.takeIf { panel.opacity >= 1.0 } ?: return null
        return (if (panel.slot == "background") "the ground" else objectOf(nameOf(panel))) to color
    }
    val color = background?.let { resolveColor(it, tokens) }?.takeIf { it.alpha == 255 } ?: return null
    return "the ground" to color
}

/**
 * For each visible button of [document] that is one flat color with no stroke that shows, the contrast ratio of that
 * color and the flat color under the button's center ([groundUnder]); a button on the photograph, or on a fade or a
 * gradient, or with a stroke, has no measure. The button's box is what is drawn: the renderer fills its box.
 */
internal fun buttonMeasures(
    document: CreativeDocument,
    shape: AspectClass,
    where: String,
    tokens: BrandTokens
): List<ButtonMeasure> =
    document.layers.withIndex().mapNotNull { (index, layer) ->
        if (layer !is CtaLayer || !layer.visible || layer.opacity < 1.0) return@mapNotNull null
        val stroke = layer.stroke
        if (stroke != null && stroke.width > 0.0 && resolveColor(stroke.color, tokens).alpha > 0) return@mapNotNull null
        val role = (layer.fill as? SolidFill)?.color?.removePrefix("brand:") ?: return@mapNotNull null
        val color = flatColor(layer.fill, tokens) ?: return@mapNotNull null
        val before = document.layers.subList(0, index)
        val center = Point2D.Double(layer.x + layer.width / 2, layer.y + layer.height / 2)
        val (under, ground) = groundUnder(before, center, document.artboard.background, tokens) ?: groundSideOf(layer, before, center, document.artboard.background, tokens) ?: return@mapNotNull null
        ButtonMeasure(shape, where, nameOf(layer), role, under, contrastRatio(color, ground))
    }

/**
 * What a button that straddles the picture lies on, on its ground side: where the center of [button] is on a picture,
 * the ground under the first of the four middles of its sides (a fifth of its shorter side in from the edge) that is
 * not on one; null where there is none, or where the center is not on a picture (the button has no measure there, as
 * before).
 */
private fun groundSideOf(
    button: CtaLayer,
    before: List<Layer>,
    center: Point2D,
    background: ColorRef?,
    tokens: BrandTokens
): Pair<String, Color>? {
    val onPicture = before.any { it is ImageLayer && it.visible && (maskOutline(it) ?: outlineOf(it)).contains(center) }
    if (!onPicture) return null
    val inset = min(button.width, button.height) / 5
    val sides = listOf(
        Point2D.Double(button.x + inset, center.y), Point2D.Double(button.x + button.width - inset, center.y),
        Point2D.Double(center.x, button.y + inset), Point2D.Double(center.x, button.y + button.height - inset)
    )
    return sides.firstNotNullOfOrNull { groundUnder(before, it, background, tokens) }
}

private fun buttonFinding(m: ButtonMeasure): Finding? {
    if (m.ratio >= PICTURE_MIN_BUTTON_CONTRAST) return null
    return Finding(
        Kind.BUTTON, m.shape, null,
        "${m.shape.word} ${m.name} (${m.where}): the button is ${m.role}, which for this brand is the same color as ${m.under} under it; give the button another color or move it"
    )
}

/**
 * One line of one size that is drawn after a panel the words sit on and runs inside it: the line's name ([line], as a
 * sentence says it: "panel 4"), that panel's name ([panel]) and the length of the line's visible stroke inside the
 * panel, in cells of the artboard's grid ([cells], the smaller side of a cell).
 */
internal class WordsLineMeasure(
    val shape: AspectClass,
    val where: String,
    val line: String,
    val panel: String,
    val cells: Double
)

/**
 * The layers of words a panel is the ground of: the eyebrow, the headline and the subheadline. The legal line is small
 * print and is not one of them.
 */
private val wordSlots = setOf("eyebrow", "headline", "subheadline")

/**
 * The area of [area], in square pixels: its edges cut into straight pieces at 0.25 px, and the shoelace sum of them (a
 * hole has the opposite turn, so it takes its share off).
 */
private fun areaOf(area: ShapeArea): Double {
    var twice = 0.0
    val c = DoubleArray(6)
    var startX = 0.0
    var startY = 0.0
    var x = 0.0
    var y = 0.0
    val edges = area.getPathIterator(null, 0.25)
    while (!edges.isDone) {
        when (edges.currentSegment(c)) {
            PathIterator.SEG_MOVETO -> { startX = c[0]; startY = c[1]; x = startX; y = startY }
            PathIterator.SEG_LINETO -> { twice += x * c[1] - c[0] * y; x = c[0]; y = c[1] }
            PathIterator.SEG_CLOSE -> { twice += x * startY - startX * y; x = startX; y = startY }
        }
        edges.next()
    }
    return abs(twice) / 2
}

/**
 * How much of [line] passes beyond the edge of [panel] into it, as a length in pixels: the area of its stroke, as the
 * renderer draws it ([lineOutline]), that lies inside the panel shrunk inward by half the stroke's width and inside
 * [artboard], over the width of the stroke. A line lying on the panel's edge counts for nothing.
 */
private fun strokeInside(line: ShapeLayer, panel: Shape, artboard: Rectangle2D): Double {
    val width = checkNotNull(line.stroke).width
    val interior = ShapeArea(panel).apply { subtract(ShapeArea(BasicStroke(width.toFloat()).createStrokedShape(panel))) }
    val inside = ShapeArea(lineOutline(line)).apply { intersect(interior); intersect(ShapeArea(artboard)) }
    return areaOf(inside) / width
}

/**
 * For each line of [document] drawn after a panel the words sit on, the length of it that passes beyond that panel's
 * edge into the panel (more than 0 only; a line lying on the edge counts for nothing). A panel the words sit on is a
 * visible shape that is not the background, is one flat color that shows as it is and is not see-through (as
 * [flatColor] and the button rule count one), and whose outline holds the center
 * of every visible eyebrow, headline and subheadline; there may be none (the words lie on the ground or on the picture) or several (nested panels count each). A line is a [isLine] layer;
 * its stroke is what the renderer draws of it ([strokeInside]), as far as it lies on the artboard (a line drawn before
 * the panel passes behind it and is not measured). The layers a plan line compiles to are one line ([nameOf] gives them
 * one name): the circles of an arcs panel are summed into one length, as the sentence names the one panel.
 */
internal fun wordsLineMeasures(
    document: CreativeDocument,
    shape: AspectClass,
    where: String,
    tokens: BrandTokens
): List<WordsLineMeasure> {
    val layers = document.layers
    val words = layers.filter { it is TextLayer && it.visible && it.slot in wordSlots && it.width > 0.0 && it.height > 0.0 }
    if (words.isEmpty() || layers.none { it is ShapeLayer && it.visible && isLine(it) }) return emptyList()
    val artboard = artboardOf(document)
    val bounds = Rectangle2D.Double(artboard.x, artboard.y, artboard.width, artboard.height)
    val cell = min(artboard.width, artboard.height) / GRID
    return layers.withIndex().flatMap { (index, panel) ->
        if (panel !is ShapeLayer || !panel.visible || panel.slot == "background" || flatColor(panel.fill, tokens) == null || panel.opacity < 1.0) return@flatMap emptyList()
        val outline = outlineOf(panel)
        if (outline.contains(bounds)) return@flatMap emptyList()
        if (!words.all { outline.contains(it.x + it.width / 2, it.y + it.height / 2) }) return@flatMap emptyList()
        layers.asSequence().drop(index + 1).filterIsInstance<ShapeLayer>().filter { it.visible && isLine(it) }.groupBy { nameOf(it) }.mapNotNull { (name, parts) ->
            parts.sumOf { strokeInside(it, outline, bounds) }.takeIf { it > 0.0 }?.let { WordsLineMeasure(shape, where, name, nameOf(panel), it / cell) }
        }.toList()
    }
}

private fun wordsLineFinding(m: WordsLineMeasure): Finding? {
    if (m.cells < PICTURE_MAX_WORDS_LINE) return null
    return Finding(
        Kind.WORDS_LINE, m.shape, null,
        "${m.shape.word} ${m.line} (${m.where}): its line is drawn across ${objectOf(m.panel)}, the panel the words sit on; move it off that panel, or give it that panel's overPicture and list it before the panel so that it passes behind"
    )
}

/**
 * Whether a layer is something to look at: the picture window, words, a button, the logo, a badge or a shape that is
 * not a rectangle. The background and plain rectangles are color only.
 */
private fun holdsMore(layer: Layer): Boolean = when (layer) {
    is ImageLayer, is TextLayer, is CtaLayer, is LogoLayer, is BadgeLayer -> true
    is ShapeLayer -> layer.slot != "background" && layer.shape != ShapeKind.RECT
    else -> false
}
