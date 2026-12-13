package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.ColorRef
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.HeroSubject
import io.github.clacy44.creative.pipeline.template.SplitExample
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.frameOf
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Finding
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Kind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.HeroMeasure
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroFindings
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroMeasures
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePicture
import io.github.clacy44.creative.pipeline.template.splitExamples
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import io.github.clacy44.creative.pipeline.template.seam.SeamSpec
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The ids of the sizes of the P1 matrix and of the sheets that are named by id; the sixth is a strip. */
private val matrixIds = listOf("social-square", "social-portrait", "social-landscape", "billboard", "skyscraper")

/** The first built-in size whose shape is the strip, found by its shape and not by its id. */
private val stripFormat = builtInFormats().first { aspectClassOf(it.width, it.height) == AspectClass.STRIP }

/** The sizes of the P1 matrix and of the sheets: the square, portrait, landscape, billboard, skyscraper and a strip. */
internal val matrixFormats: List<Format> = matrixIds.map { id -> builtInFormats().single { it.id == id } } + stripFormat

/** The two ways the creative holds its picture: one photograph, or the product cut out over its backdrop. */
internal enum class PictureSet(val word: String) {
    PHOTO("photo"),

    /** One photograph whose located subject is small: a box of 0.25 by 0.30 of the photograph, as SubjectClearTest uses. */
    SMALL("small"),
    CUTOUT("cutout")
}

/** The box of the small subject, as shares of the photograph. */
private val smallSubject = Frac(0.375, 0.35, 0.25, 0.30)

/** The seeded product the cells are built with. */
private val cellProduct get() = migasol.products.first()

/** The facts of the seeded product's hero photograph, measured from its pixels as the studio measures a pack shot. */
internal val heroFacts: PictureFacts by lazy { measurePicture(ImageIO.read(Path.of(cellProduct.picture).toFile())) }

/** The seeded product as the seeded campaigns show it: the product cut out over its backdrop. */
internal val cutoutExample: SplitExample by lazy {
    splitExamples.single { it.brand.id == migasol.id && it.product.id == cellProduct.id }
}

/** The hero subject of a photograph whose [facts] hold a subject. */
internal fun subjectOf(facts: PictureFacts): HeroSubject {
    val subject = assertNotNull(facts.subject, "the photograph has a subject")

    return HeroSubject(facts.width, facts.height, subject.x, subject.y, subject.w, subject.h)
}

/** The content of a cell: one photograph with its subject located when [located], or the cut-out product over its backdrop. */
internal fun cellContent(set: PictureSet, located: Boolean = true): CreativeContent = when (set) {
    PictureSet.PHOTO -> migasol.content(cellProduct, "en").copy(heroSubject = if (located) subjectOf(heroFacts) else null)
    PictureSet.SMALL -> migasol.content(cellProduct, "en")
        .copy(heroSubject = if (located) subjectOf(heroFacts.copy(subject = smallSubject)) else null)
    PictureSet.CUTOUT -> cutoutExample.content("en")
}

/** The context that draws the pictures of a cell. */
internal fun cellContext(set: PictureSet): RenderContext = when (set) {
    PictureSet.PHOTO, PictureSet.SMALL -> migasol.context("en")
    PictureSet.CUTOUT -> cutoutExample.context("en")
}

/**
 * The facts a cell is measured with: the photograph's own, or, for a cut-out whose product is measured where the engine
 * draws it, a pack shot whose subject is all of its canvas.
 */
internal fun cellFacts(set: PictureSet): PictureFacts = when (set) {
    PictureSet.PHOTO -> heroFacts
    PictureSet.SMALL -> heroFacts.copy(subject = smallSubject)
    PictureSet.CUTOUT -> PictureFacts(
        width = cutoutExample.facts.canvasWidth,
        height = cutoutExample.facts.canvasHeight,
        kind = PictureKind.PACK_SHOT,
        subject = Frac(0.0, 0.0, 1.0, 1.0),
        ground = null
    )
}

/** [template] built at [format] with [content], which must build. */
internal fun builtDocument(template: Template, format: Format, content: CreativeContent, label: String): CreativeDocument =
    assertIs<BuildResult.Built>(buildDocument(template, format, content, migasol.tokens, exampleFonts), label).document

/**
 * One cell of the P1 matrix: the diagonal template with a [shape] seam built at [format] with the pictures of [set] (the
 * photograph's subject located in the content when [located]), and what the product-cover check ([heroMeasures],
 * [heroFindings]) finds of that very build, with the photograph's facts as those of a located scene when [scene]. The seam
 * is the sheets' ([sheetSeam], with an [echo] when asked) unless [seam] gives another.
 */
internal class SeamCell(
    val set: PictureSet,
    val shape: SeamKind,
    val format: Format,
    val located: Boolean = true,
    val scene: Boolean = false,
    val echo: Boolean = false,
    seam: SeamSpec? = null,
    tint: ColorRef? = null
) {

    val template: Template = seamTemplate(seam ?: sheetSeam(shape, echo)).let { base -> if (tint == null) base else tintedHero(base, tint) }
    val label = "${set.word}${if (scene) " scene" else ""} ${shape.name.lowercase()} ${format.id}${if (echo) " echo" else ""}"
    val document: CreativeDocument = builtDocument(template, format, cellContent(set, located), label)
    val measure: HeroMeasure
    val findings: List<Finding>

    init {
        val window = assertNotNull(
            heroWindowOf(document, aspectClassOf(format.width, format.height), "${format.name} ${format.width}x${format.height}"),
            "$label has a picture window"
        )
        val facts = cellFacts(set).let { if (scene) it.copy(kind = PictureKind.SCENE) else it }
        measure = heroMeasures(window, listOf(LabeledFacts("product", "hero/${cellProduct.id}", facts))).single()
        findings = heroFindings(measure)
    }
}

/**
 * What [discOnSeam] did with the circle button of [cell], read from the document: null when the seam asks for no disc;
 * TOO_LARGE or TOO_SMALL by the button's size; otherwise, by comparing with the same build in which the seam asks for no
 * disc (where the stack put the button), ON_SEAM when the button's center lies on the seam at that place, SLID when it
 * lies on the seam elsewhere and NO_ROOM when it has not moved.
 */
internal fun discPlaceOf(cell: SeamCell): DiscPlace? {
    val shape = aspectClassOf(cell.format.width, cell.format.height)
    val layout = cell.template.layouts.getValue(shape)
    val seam = layout.seam

    if (seam == null || !seam.discOnSeam)
        return null

    val frame = frameOf(cell.format)
    val line = seamLines(seam, layout.hero, frame).first()
    val button = cell.document.layers.filterIsInstance<Layer.Cta>().single { it.slot == "cta" }
    val diameter = min(button.width, button.height)

    if (diameter > DISC_MAX_SIZE * frame.u)
        return DiscPlace.TOO_LARGE

    if (diameter < DISC_MIN_PX)
        return DiscPlace.TOO_SMALL

    val asked = cell.template.layouts.mapValues { (_, own) -> own.copy(seam = own.seam?.copy(discOnSeam = false)) }
    val unasked = cell.template.copy(layouts = asked)
    val plain = builtDocument(unasked, cell.format, cellContent(cell.set, cell.located), cell.label)
    val first = plain.layers.filterIsInstance<Layer.Cta>().single { it.slot == "cta" }

    fun alongOf(layer: Layer.Cta): Double {
        val center = Vec(layer.x + layer.width / 2, layer.y + layer.height / 2)

        return ((center - line.edge.start) dot line.edge.direction) / line.edge.length
    }

    val moved = abs(button.x - first.x) > 0.5 || abs(button.y - first.y) > 0.5
    val wanted = alongOf(first).coerceIn(DISC_T_MIN, DISC_T_MAX)

    return when {
        !moved -> DiscPlace.NO_ROOM
        abs(alongOf(button) - wanted) < 1e-6 -> DiscPlace.ON_SEAM
        else -> DiscPlace.SLID
    }
}

/** The slots of the layers the seam of [document] draws, in document order. */
internal fun seamSlots(document: CreativeDocument): List<String> = document.layers.mapNotNull { it.slot }.filter { drawnBySeam(it) }

/**
 * The seam of [cell] after it yielded to the product (see [seamYield]), computed from the same inputs the builder had:
 * the planned lines and riders of its layout and the subject's box as the built hero draws it; null for a cut-out, and
 * for a build with no located subject, where every line is drawn as planned.
 */
internal fun yieldOf(cell: SeamCell): SeamYield? {
    val subject = cellContent(cell.set, cell.located).heroSubject

    if (cell.set == PictureSet.CUTOUT || subject == null)
        return null

    val layout = cell.template.layouts.getValue(aspectClassOf(cell.format.width, cell.format.height))
    val frame = frameOf(cell.format)
    val planned = seamLines(layout.seam, layout.hero, frame)
    val hero = cell.document.layers.filterIsInstance<Layer.Image>().first { it.slot == "hero" }
    val riders = drawnRiders(checkNotNull(layout.seam), planned.first(), frame)

    return seamYield(planned, riders, subjectBox(subject, layerBox(hero), hero.crop), frame)
}

/**
 * The measure and the findings of [cell]'s picture as they would be if its seam were drawn as planned, over the same crop
 * (the located build's, the seam not yielded): the seam layers of the document replaced by those of the planned lines and
 * riders ([seamLayers] with no subject). The control that shows what the yield is for.
 */
internal fun plannedSeamFindings(cell: SeamCell): Pair<HeroMeasure, List<Finding>> {
    val shape = aspectClassOf(cell.format.width, cell.format.height)
    val layout = cell.template.layouts.getValue(shape)
    val planned = seamLayers(layout.seam, layout.hero, frameOf(cell.format))
    val rest = cell.document.layers.filterNot { drawnBySeam(it.slot) }
    val at = rest.indexOfFirst { it is Layer.Image && it.slot == "hero" } + 1
    val document = cell.document.copy(layers = rest.take(at) + planned + rest.drop(at))
    val window = assertNotNull(
        heroWindowOf(document, shape, "${cell.format.name} ${cell.format.width}x${cell.format.height}"),
        "${cell.label} has a picture window"
    )
    val facts = cellFacts(cell.set).let { if (cell.scene) it.copy(kind = PictureKind.SCENE) else it }
    val measure = heroMeasures(window, listOf(LabeledFacts("product", "hero/${cellProduct.id}", facts))).single()

    return measure to heroFindings(measure)
}

/** What a COVER or LINE finding names: a layer of the seam, the circle button, or some other layer. */
internal enum class Cause { SEAM, BUTTON, OTHER }

/**
 * The cause of [finding] of [measure] when it is a COVER or LINE finding (the faults of the product's drawn box), else
 * null: the layer the measure names as covering the product, or as the first whose line crosses it.
 */
internal fun causeOf(measure: HeroMeasure, finding: Finding): Cause? {
    return when (finding.kind) {
        Kind.COVER -> causeOfLabel(measure.coveredBy.orEmpty())
        Kind.LINE -> causeOfLabel(measure.crossedBy.orEmpty())
        else -> null
    }
}

/** What the layer the measure calls [label] is: a layer of the seam, the circle button, or some other layer. */
internal fun causeOfLabel(label: String): Cause = when {
    label.startsWith("seam wedge") || label.startsWith("rider") -> Cause.SEAM
    label == "button" -> Cause.BUTTON
    else -> Cause.OTHER
}

/** [part] as a share of [whole], written as a decimal with two places. */
private fun shareOf(part: Double, whole: Double): String = "%.2f".format(part / whole)

/**
 * The lines that say what the seam of [cell] drew: per line the planned and the drawn reach, the lean, the gap, and the
 * riders left out.
 */
internal fun yieldLines(cell: SeamCell): List<String> {
    val yielded = yieldOf(cell) ?: return listOf("seam drawn as planned")

    return yielded.lines.mapIndexed { i, line ->
        val info = yielded.perLine[i]
        val depth = line.edge.depth
        val lean = if (cell.shape == SeamKind.DIAGONAL) ", lean ${"%.1f".format(line.lean)} deg" else ""
        val gap = info.gap?.let { "${it.roundToInt()} px" } ?: "none (the product is beside the span)"
        val dropped = info.dropped.joinToString(" ") { it.slot }.ifEmpty { "none" }

        "seam ${line.edge.side.name.lowercase()}: planned ${info.planned.roundToInt()} px (${shareOf(info.planned, depth)} D), drawn ${info.drawn.roundToInt()} px (${shareOf(info.drawn, depth)} D)$lean, gap $gap, riders dropped $dropped"
    }
}

/**
 * The lines that caption [cell]: its size, the cover check's verdict, the disc, the riders, what the seam drew
 * ([yieldLines]) and the findings, each fault named by its cause: a seam layer, the button where the disc was placed, the
 * button where the disc has no room ("needs the ladder (S11)"), or another layer ("not the seam's").
 */
internal fun captionOf(cell: SeamCell): List<String> {
    val measure = cell.measure
    val covered = (measure.covered * 100).toInt()
    val disc = discPlaceOf(cell)
    val head = listOf(
        "${cell.format.id} ${cell.format.width}x${cell.format.height}",
        "cover $covered% by ${measure.coveredBy ?: "none"}; line ${measure.crossedBy ?: "none"}",
        "disc ${disc ?: "none"}",
        "riders ${seamSlots(cell.document).filter { it.startsWith("rider-") }.joinToString(" ").ifEmpty { "none" }}"
    )
    val findings = cell.findings.map { finding ->
        val tag = when (causeOf(measure, finding)) {
            Cause.SEAM -> "SEAM LAYER"
            Cause.BUTTON -> if (disc == DiscPlace.NO_ROOM) "needs the ladder (S11)" else "BUTTON"
            Cause.OTHER -> "not the seam's"
            null -> "other"
        }

        "$tag: ${finding.sentence}"
    }

    return head + yieldLines(cell) + findings.ifEmpty { listOf("no product finding") }
}
