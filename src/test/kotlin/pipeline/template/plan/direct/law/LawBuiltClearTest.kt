package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.check.of
import io.github.clacy44.creative.pipeline.check.review
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.DropKind
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.PICTURE_WINDOW_SLOTS
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.exampleLocales
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.CLEARANCE
import io.github.clacy44.creative.pipeline.template.layout.FOLLOW_GAP_FLOOR_PX
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.overlaps
import io.github.clacy44.creative.pipeline.template.layout.seam.subjectBox
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.UprightSide
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.fit.cutoutPictures
import io.github.clacy44.creative.pipeline.template.plan.fit.fitLawWords
import io.github.clacy44.creative.pipeline.template.plan.fit.PRODUCT_KEPT_SIZE
import io.github.clacy44.creative.pipeline.template.plan.fit.fitPlan
import io.github.clacy44.creative.pipeline.template.plan.fit.lawWordsMeter
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderSide
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.wordLineBoxes
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PICTURE_MIN_MARGIN
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePicture
import io.github.clacy44.creative.pipeline.template.splitExamples
import java.awt.geom.Area
import java.awt.geom.PathIterator
import java.awt.geom.Rectangle2D
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.TestInstance

/**
 * What the laws' plans draw, measured in built documents at every built-in size, for the four reference directions with the
 * single photograph (whose located subject the content carries) and with the product cut out: no text box and no button box
 * meets the wedge the seam draws, no dot, no paint of the ground and no echo line meets the words, the button, the
 * logo or the badge, no dot, no stroke of paint and no line of an echo meets the product's box, the story
 * (a tall size laid out from its own rows) carries no mark on its words, its button or its legal line, and no two of the
 * logo, the text boxes, the button and the product's box overlap in a wide banner or a strip.
 * The two fixtures, which take most of the run, are built once for the class: the tests only read them.
 */
@Tag("slow")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class LawBuiltClearTest {
    private val brand = exampleBrands.first()
    private val product = brand.products.first()
    private val facts = measurePicture(ImageIO.read(Path.of(product.picture).toFile()))
    private val photograph = brand.content(product, "en").copy(heroSubject = facts.heroSubject())
    private val cutout = splitExamples.first().content("en")
    private val formats = builtInFormats()

    private class Built(
        val label: String,
        val restaged: Boolean,
        val format: Format,
        val layers: List<Layer>,
        val subject: Box?,
        val product: Box?,
        val discOnSeam: Boolean,
        val dotsSide: RiderSide?,
        val document: CreativeDocument,
        val context: RenderContext,
        val template: Template,
        val content: CreativeContent
    )

    private fun familyOf(file: String): PlanType = when (file) {
        "ref-4-curve" -> PlanType.ORBIT
        "ref-2-navy" -> PlanType.FULLBLEED
        else -> PlanType.DIAGONAL
    }

    private class Kind(
        val word: String,
        val content: CreativeContent,
        val pictures: List<LabeledFacts>,
        val copy: Map<String, CreativeContent>
    )

    private val kinds = listOf(
        Kind(
            "photograph",
            photograph,
            listOf(LabeledFacts("product 1", "hero/" + product.id, facts)),
            exampleLocales.associateWith { brand.content(product, it).copy(heroSubject = facts.heroSubject()) }
        ),
        Kind("cutout", cutout, cutoutPictures(cutout), exampleLocales.associateWith { splitExamples.first().content(it) })
    )

    /**
     * Every reference direction, [turn]ed, built at every size, with the photograph (first) and with the cut-out product, through the
     * stage the studio runs on a directed plan: the plan mended, then the fit of the words (fitLawWords), which re-lays a class with
     * other photograph cells where the headline asks for them, and the corner marks are measured again for that layout.
     */
    private fun cellsOf(turn: (ArtDirection) -> ArtDirection): List<Built> = referenceDirections.flatMap { reference ->
        val answer = reference.answer
        val expanded = expandDirection(turn(answer.direction), DirectionCampaign(answer.name, answer.idea, familyOf(reference.file))).plan

        kinds.flatMap { kindOf ->
            val kind = kindOf.word
            val content = kindOf.content
            val corrected = mendPlan(expanded).plan
            val first = assertIs<PlanResult.Ok<Template>>(compilePlan(corrected, "law-${reference.file}"), reference.file).value
            val meter = lawWordsMeter(formats, kindOf.copy, brand.tokens, exampleFonts, kindOf.pictures)
            val fit = fitLawWords(AcceptedPlan(corrected, first), meter)
            val plan = fit.accepted.plan
            val template = fit.accepted.template
            val restaged = fit.mends.map { it.shape }.toSet()

            formats.map { format ->
                val result = assertIs<BuildResult.Built>(buildDocument(template, format, content, brand.tokens, exampleFonts), "${reference.file} ${format.id}")
                val hero = result.document.layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "hero" && it.visible }
                val subject = if (kind == "photograph" && hero != null) subjectBox(checkNotNull(content.heroSubject), layerBox(hero), hero.crop) else null
                val cut = result.document.layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "product" && it.visible }
                val product = subject ?: cut?.let { layerBox(it) }

                val laid = plan.layouts[aspectClassOf(format)]
                val disc = laid?.button?.straddle == true
                val dotsSide = laid?.riders?.firstOrNull { it.kind == RiderKind.DOTS }?.side

                Built("${reference.file} ${format.name} ${format.width}x${format.height} ${kind}", aspectClassOf(format) in restaged, format, result.document.layers, subject, product, disc, dotsSide, result.document, if (kind == "photograph") brand.context("en") else splitExamples.first().context("en"), template, content)
            }
        }
    }

    private val built: List<Built> = cellsOf { it }

    /** The same cells with the photograph at the bottom of the tall classes, built when a test asks for them. */
    private val photoAtBottom: List<Built> by lazy { cellsOf { it.copy(photo = it.photo.copy(upright = UprightSide.BOTTOM)) } }

    /**
     * Every reference direction expanded for a pack shot (the kind of the picture the studio measures), fitted as the studio fits
     * it, and built at every size with the photograph: the product is the photograph itself there.
     */
    private val packShots: List<Built> = referenceDirections.flatMap { reference ->
        val answer = reference.answer
        val expanded = expandDirection(answer.direction, DirectionCampaign(answer.name, answer.idea, familyOf(reference.file), facts.kind)).plan
        // as the studio does: the plan is mended (the ladder returns a disc that cannot stand on its words' axis to the column) before the fit
        val plan = mendPlan(expanded).plan
        val written = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "law-${reference.file}"), reference.file).value
        val pictures = listOf(LabeledFacts("product 1", "hero/" + product.id, facts))
        val template = fitPlan(AcceptedPlan(plan, written), formats, photograph, brand.tokens, exampleFonts, pictures).accepted.template

        formats.map { format ->
            val result = assertIs<BuildResult.Built>(buildDocument(template, format, photograph, brand.tokens, exampleFonts), "${reference.file} ${format.id}")
            val hero = result.document.layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "hero" && it.visible }
            val subject = hero?.let { subjectBox(checkNotNull(photograph.heroSubject), layerBox(it), it.crop) }?.cutTo(layerBox(checkNotNull(hero)))

            Built("${reference.file} ${format.name} ${format.width}x${format.height} pack shot", false, format, result.document.layers, subject, subject, false, null, result.document, brand.context("en"), template, photograph)
        }
    }

    private val dotsSlot = Regex("rider-\\d+-dots-\\d+")
    private val swathSlot = Regex("rider-\\d+-swath-\\d+")
    private val echoSlot = Regex("rider-\\d+-echo-\\d+")
    private val edgeTolerance = 0.5
    private val washSlot = Regex("wash-\\d+")

    private fun Layer.Shape.area(): Area = Area(shapePath(shape, layerBox(this), cornerRadius, points))

    /** [this] cut to [window]: the part of the box the window draws (a box wholly outside it has no width or no height). */
    private fun Box.cutTo(window: Box): Box {
        val left = maxOf(x, window.x)
        val top = maxOf(y, window.y)

        val right = minOf(x + width, window.x + window.width)
        val bottom = minOf(y + height, window.y + window.height)

        return Box(left, top, maxOf(0.0, right - left), maxOf(0.0, bottom - top))
    }

    private fun Box.isDrawn(): Boolean = width > 0.0 && height > 0.0

    private fun Box.area(): Area = Area(Rectangle2D.Double(x, y, width, height))

    private fun Built.shapes(slot: Regex): List<Layer.Shape> =
        layers.filterIsInstance<Layer.Shape>().filter { it.visible && slot.matches(it.slot.orEmpty()) }

    /**
     * The dots and the strokes of paint that lie at a corner of the artboard: a corner mark is anchored at a corner and bleeds off
     * its two edges (clipped to the artboard, its box touches both), which a mark along the seam does not do on both.
     */
    private fun Built.cornerMarks(): List<Layer.Shape> = (shapes(dotsSlot) + shapes(swathSlot)).filter {
        val box = layerBox(it)
        val sideways = box.x <= edgeTolerance || box.x + box.width >= format.width - edgeTolerance
        val vertical = box.y <= edgeTolerance || box.y + box.height >= format.height - edgeTolerance

        // A stroke that slid along an edge of its corner (the edge slide of the corner marks) bleeds off that one edge alone, so a stroke counts at one.
        if (swathSlot.matches(it.slot.orEmpty()))
            sideways || vertical
        else
            sideways && vertical
    }

    private fun Built.washes(): List<Layer.Shape> = shapes(washSlot)

    /** The share of the artboard the wash shows on: its bands, less the windows of the pictures that lie over them. */
    private fun Built.washShare(): Double {
        val shown = Area()
        washes().forEach { shown.add(it.area()) }
        val windows = layers.filterIsInstance<Layer.Image>().filter { it.visible && it.slot in PICTURE_WINDOW_SLOTS }

        windows.forEach { shown.subtract(layerBox(it).area()) }

        return areaOf(shown) / (format.width.toDouble() * format.height)
    }

    /** The area of [shape]: the shoelace sum over its flattened outline, whose holes run the other way round. */
    private fun areaOf(shape: Area): Double {
        val path = shape.getPathIterator(null, 0.25)
        val corners = DoubleArray(6)
        var sum = 0.0
        var startX = 0.0
        var startY = 0.0
        var lastX = 0.0
        var lastY = 0.0

        while (!path.isDone) {
            when (path.currentSegment(corners)) {
                PathIterator.SEG_MOVETO -> {
                    startX = corners[0]
                    startY = corners[1]
                    lastX = startX
                    lastY = startY
                }
                PathIterator.SEG_LINETO -> {
                    sum += lastX * corners[1] - corners[0] * lastY
                    lastX = corners[0]
                    lastY = corners[1]
                }
                PathIterator.SEG_CLOSE -> {
                    sum += lastX * startY - startX * lastY
                    lastX = startX
                    lastY = startY
                }
            }

            path.next()
        }

        return abs(sum) / 2
    }

    /**
     * The words as set: the box of every laid line of each text (the boxes the words-ground proof judges the ground under, ascent to descent),
     * and the whole box of each button. A corner mark may lie inside a text layer's column where no word is set, so it is no longer measured
     * against the layer's box, and never touches a line.
     */
    private fun Built.words(): List<Box> =
        wordLineBoxes(document, brand.tokens, exampleFonts) + layers.filter { it.visible && it is Layer.Cta }.map { layerBox(it) }

    private fun Built.logoAndBadge(): List<Box> =
        layers.filter { it.visible && (it is Layer.Logo || it is Layer.Badge) }.map { layerBox(it) }

    private fun meets(shape: Layer.Shape, boxes: List<Box>, margin: Double): Boolean {
        val area = shape.area()

        return boxes.any { box ->
            val reach = Area(Rectangle2D.Double(box.x - margin, box.y - margin, box.width + 2 * margin, box.height + 2 * margin))
            reach.intersect(area)

            !reach.isEmpty
        }
    }

    @Test
    fun `on a pack shot in the photograph kind no word box meets the visible product, its box cut to its window, at any built-in size, for the four references`() {
        assertEquals(referenceDirections.size * formats.size, packShots.size)
        assertTrue(packShots.all { it.subject != null }, "positive control: every size draws the photograph and locates the product in it")

        val failures = packShots.flatMap { cell ->
            val product = checkNotNull(cell.product)

            cell.layers.filter { it.visible && (it is Layer.Text || it is Layer.Cta) && product.isDrawn() && layerBox(it).overlaps(product) }
                .map { "${cell.label}: ${it.slot} meets the visible product" }
        }

        assertEquals(emptyList(), failures)
    }

    @Test
    fun `every cell is built, and the wedge, the dots, the paint and the echoes are in the documents the checks read`() {
        assertEquals(referenceDirections.size * 2 * formats.size, built.size)
        assertTrue(built.any { it.shapes(Regex("seam-wedge-.*")).isNotEmpty() }, "positive control: some size draws a wedge")
        assertTrue(built.any { it.shapes(echoSlot).isNotEmpty() }, "positive control: some size draws an echo")
    }

    /** A disc button rides the seam by design, its center on the line (DiscOnSeam.kt), so it is the one box the wedge may meet. */
    @Test
    fun `no text box and no button box, a disc on the seam aside, meets the wedge the seam draws, with the seam's own clearance`() {
        assertTrue(built.any { it.discOnSeam }, "positive control: some size has a disc on the seam")

        val failures = built.flatMap { cell ->
            val margin = CLEARANCE * min(cell.format.width, cell.format.height)

            cell.shapes(Regex("seam-wedge-.*")).flatMap { wedge ->
                cell.layers.filter { it.visible && (it is Layer.Text || (it is Layer.Cta && !cell.discOnSeam)) }
                    .filter { meets(wedge, listOf(layerBox(it)), margin) }
                    .map { "${cell.label}: ${it.slot} meets ${wedge.slot}" }
            }
        }

        assertEquals(emptyList(), failures)
    }

    @Test
    fun `no dot, no stroke of paint and no line of an echo meets the words, the button, the logo or the badge`() {
        val failures = built.flatMap { cell ->
            val words = cell.words()
            val dots = cell.shapes(dotsSlot).filter { meets(it, words + cell.logoAndBadge(), 0.0) }
            val paint = cell.shapes(swathSlot).filter { meets(it, words + cell.logoAndBadge(), 0.0) }
            val echo = cell.shapes(echoSlot).filter { meets(it, words, 0.0) }

            (dots + paint + echo).map { "${cell.label}: ${it.slot} meets the words" }
        }

        assertEquals(emptyList(), failures)
    }

    @Test
    fun `no dot, no stroke of paint and no line of an echo meets the product's box, and the dots of Flash Paint are drawn at some sizes of the photograph`() {
        val failures = built.flatMap { cell ->
            val product = cell.product
            // In a cut-out the seam's layers lie beneath the Product layer, which stands over them: only what is drawn above it counts.
            val productAt = cell.layers.indexOfFirst { it is Layer.Image && it.slot == "product" }

            (cell.shapes(dotsSlot) + cell.shapes(swathSlot) + cell.shapes(echoSlot))
                .filter { product != null && cell.layers.indexOf(it) > productAt && meets(it, listOf(product), 0.0) }
                .map { "${cell.label}: ${it.slot} meets the product" }
        }

        assertEquals(emptyList(), failures)

        val flash = built.filter { it.label.startsWith("ref-3-flash") && it.label.endsWith("photograph") }

        assertTrue(flash.any { it.shapes(dotsSlot).isNotEmpty() }, "positive control: Flash draws its dots at some size of the photograph")
    }

    @Test
    fun `no corner mark, at any size or in the story, meets the words, the button, the legal line, the logo, the badge or the product`() {
        val failures = built.flatMap { cell ->
            val product = cell.product
            val others = cell.words() + cell.logoAndBadge() + listOfNotNull(product)

            cell.cornerMarks().filter { meets(it, others, 0.0) }.map { "${cell.label}: ${it.slot} meets something it keeps clear of" }
        }

        assertEquals(emptyList(), failures)
        assertTrue(built.any { it.cornerMarks().isNotEmpty() }, "positive control: some size draws a corner mark")
        val stories = built.filter { it.format.safeArea != null }

        assertTrue(stories.any { it.cornerMarks().isNotEmpty() }, "positive control: a story draws a corner mark")
    }

    /**
     * Flash Paint written with its swath and dots on the seam: at the tall, the portrait, the square and the landscape of one kind
     * of picture, both are drawn, the swath has a stroke at a corner, and the dots are at a corner or on the ground, not on the
     * photograph, where their color is the photograph's own (the written side, a corner, the photograph's side, left out).
     */
    @Test
    fun `positive control, Flash Paint draws a swath stroke and dots at the tall, portrait, square and landscape sizes of a kind`() {
        val classes = listOf(AspectClass.TALL, AspectClass.PORTRAIT, AspectClass.SQUARE, AspectClass.LANDSCAPE)
        val drawn = listOf("photograph", "cutout").associateWith { kind ->
            classes.filter { shape ->
                built.filter { it.label.startsWith("ref-3-flash") && it.label.endsWith(kind) && aspectClassOf(it.format) == shape }
                    .any { cell ->
                        val strokeAtCorner = cell.cornerMarks().any { swathSlot.matches(it.slot.orEmpty()) }

                        val dotsOffPhotograph = cell.cornerMarks().any { dotsSlot.matches(it.slot.orEmpty()) } || cell.dotsSide == RiderSide.GROUND

                        strokeAtCorner && cell.shapes(dotsSlot).isNotEmpty() && dotsOffPhotograph
                    }
            }
        }

        assertTrue(drawn.values.any { it == classes }, "Flash draws both at every one of ${classes} in some kind: ${drawn}")
    }

    /**
     * The edge slide: in the square and the landscape sizes, where every corner has an occupant, Flash Paint's stroke slides along an edge of its corner
     * and is drawn at a reach that is seen: its box is at least 0.28 of the short side (a stroke fitted at 0.22 of it is about 1.3 times that across).
     */
    @Test
    fun `positive control, Flash Paint draws a stroke of at least twenty-eight hundredths of the short side at the square and landscape sizes`() {
        val sizes = listOf("social-square", "medium-rectangle", "large-rectangle", "social-landscape", "widescreen")
        val reach = sizes.associateWith { id ->
            built.filter { it.label.startsWith("ref-3-flash") && it.format.id == id }.maxOfOrNull { cell ->
                cell.cornerMarks().filter { swathSlot.matches(it.slot.orEmpty()) }.maxOfOrNull { stroke ->
                    val box = layerBox(stroke)

                    maxOf(box.width, box.height) / minOf(cell.format.width, cell.format.height)
                } ?: 0.0
            } ?: 0.0
        }

        assertTrue(reach.values.any { it >= 0.28 }, "Flash draws a seen stroke at some of ${sizes}: $reach")
        assertTrue(reach.getValue("social-square") >= 0.28, "and at the square: $reach")
    }

    /**
     * The corner marks are fitted to the product where it stands once it is set (a loud style's may be larger than where the engine first put it and stand
     * across the seam), so a cut-out keeps the marks it fitted: Flash Paint's cut-out draws a stroke of paint at the square and at the widescreen.
     */
    @Test
    fun `positive control, Flash Paint's cut-out draws a corner mark at the square and at the widescreen`() {
        val marked = listOf("social-square", "widescreen").associateWith { id ->
            built.filter { it.label.startsWith("ref-3-flash") && it.label.endsWith("cutout") && it.format.id == id }
                .sumOf { cell -> cell.cornerMarks().count { swathSlot.matches(it.slot.orEmpty()) } }
        }

        assertTrue(marked.values.all { it > 0 }, "Flash Paint's cut-out has a stroke of paint at both sizes: $marked")
    }


    /**
     * What follows the words of a directed upright frame whose window is on top stands right under them: the legal line lies within the larger of five hundredths of the
     * short side and [FOLLOW_GAP_FLOOR_PX] (the floor the legal line keeps under the button in every build), and half a pixel of rounding, under the lowest text or button above it, at every
     * size where the layout draws one, for the four references in both kinds; and at the two skyscrapers, where the floor is the larger of the two, it is no smaller than the floor less that half pixel.
     */
    @Test
    fun `the legal line of an upright frame with its window on top stands right under the button`() {
        // The story is laid from its own rows and keeps its legal line at the safe foot; it is not this rule's.
        val gaps = built.filter { it.format.height >= 1.11 * it.format.width && it.format.safeArea == null }.mapNotNull { cell ->
            val legal = cell.layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == "legal" && it.visible } ?: return@mapNotNull null
            val window = cell.layers.filterIsInstance<Layer.Image>().firstOrNull { it.visible && (it.slot == "hero" || it.slot == "backdrop") } ?: return@mapNotNull null

            if (window.y + window.height / 2 >= cell.format.height / 2.0)
                return@mapNotNull null

            val above = cell.layers.filter { (it is Layer.Text || it is Layer.Cta) && it.visible && it.slot != "legal" && layerBox(it).let { box -> box.y + box.height <= legal.y + 1 } }
            val lowest = above.maxOfOrNull { layerBox(it).let { box -> box.y + box.height } } ?: return@mapNotNull null

            Triple(cell.label, legal.y - lowest, cell.format)
        }

        assertTrue(gaps.isNotEmpty(), "positive control: some upright size has its window on top and a legal line")
        assertEquals(
            emptyList(),
            gaps.filter { (_, gap, format) -> gap > max(0.05 * min(format.width, format.height), FOLLOW_GAP_FLOOR_PX) + 0.5 }.map { (label, gap, format) -> "$label: ${"%.1f".format(gap)} px, ${"%.3f".format(gap / min(format.width, format.height))} of the short side" }
        )

        // The floor's side is real: at the skyscrapers five hundredths of the short side is under the floor, so a legal line closer than the floor would be one the bound above lets through.
        val skyscrapers = gaps.filter { (_, _, format) -> format.width <= 160 && format.height >= 600 }

        assertTrue(skyscrapers.isNotEmpty(), "positive control: a skyscraper has its window on top and a legal line")
        assertEquals(emptyList(), skyscrapers.filter { (_, gap, _) -> gap < FOLLOW_GAP_FLOOR_PX - 0.5 }.map { (label, gap, _) -> "$label: ${"%.1f".format(gap)} px under the button, under the floor" })
    }

    /** The stage re-lays a class with other cells where the headline asks for them; the checks read the corner marks of such a class. */
    @Test
    fun `positive control, the stage re-lays a class with other photograph cells, and its corner marks are among the clear ones`() {
        val restaged = built.filter { it.restaged }

        assertTrue(restaged.isNotEmpty(), "positive control: the stage re-lays some class of some reference in some kind")
        assertTrue(restaged.any { it.cornerMarks().isNotEmpty() }, "positive control: a re-laid class draws a corner mark")
    }

    @Test
    fun `the wash lies right after the ground and under everything else, and only a swath draws one`() {
        val withWash = built.filter { it.washes().isNotEmpty() }

        assertTrue(withWash.isNotEmpty(), "positive control: some size draws a wash")
        val bare = built.filter { !it.label.startsWith("ref-3-flash") }

        assertTrue(bare.all { it.washes().isEmpty() }, "a direction with no swath has no wash")

        val failures = withWash.flatMap { cell ->
            val at = cell.layers.indices.filter { washSlot.matches(cell.layers[it].slot.orEmpty()) }
            val first = cell.layers.indexOfFirst { it.slot == "background" }

            listOfNotNull(
                "${cell.label}: the wash is not right after the background: $at".takeIf { at != (first + 1..first + at.size).toList() },
                "${cell.label}: a wash is not a polygon".takeIf { cell.washes().any { it.shape != ShapeKind.POLYGON } }
            )
        }

        assertEquals(emptyList(), failures)
    }

    @Test
    fun `no text is made less readable by the wash, in either kind, at every size`() {
        val failures = built.filter { it.washes().isNotEmpty() }.flatMap { cell ->
            val bare = cell.document.copy(layers = cell.document.layers.filter { !washSlot.matches(it.slot.orEmpty()) })
            val kit = brand.kit
            val worse = { document: CreativeDocument ->
                val warned = review(document, cell.context, kit).of("text_contrast").filter { it.status == Status.WARNING }

                warned.mapNotNull { it.layerId }.toSet()
            }

            (worse(cell.document) - worse(bare)).map { "${cell.label}: $it has less contrast with the wash" }
        }

        assertEquals(emptyList(), failures)
    }

    @Test
    fun `positive control, Flash Paint draws a wash on at least 10 percent of the frame at four classes`() {
        val classes = listOf(AspectClass.TALL, AspectClass.PORTRAIT, AspectClass.SQUARE, AspectClass.LANDSCAPE)
        val shares = built.filter { it.label.startsWith("ref-3-flash") && aspectClassOf(it.format) in classes }
            .associate { it.label to it.washShare() }

        assertEquals(emptyList(), shares.filterValues { it < 0.10 }.keys.toList(), "the shares of the frame the wash shows on: $shares")
    }

    @Test
    fun `the story carries no dot, no stroke of paint and no line of an echo on its words, its button or its legal line, for all four references in both kinds`() {
        val stories = built.filter { it.format.safeArea != null }

        assertEquals(referenceDirections.size * 2, stories.size)
        assertTrue(stories.any { it.shapes(Regex("seam-wedge-.*")).isNotEmpty() }, "positive control: some story draws a wedge")

        val failures = stories.flatMap { cell ->
            val words = cell.words()

            (cell.shapes(dotsSlot) + cell.shapes(swathSlot) + cell.shapes(echoSlot))
                .filter { meets(it, words + cell.logoAndBadge(), 0.0) }
                .map { ring ->
                    val hit = (words + cell.logoAndBadge()).filter { meets(ring, listOf(it), 0.0) }

                    "${cell.label}: ${ring.slot} meets the words (ring ${layerBox(ring)}, met ${hit})"
                }
        }

        assertEquals(emptyList(), failures)
    }

    @Test
    fun `no two of the logo, the text boxes, the button and the product's box overlap in a wide banner or a strip`() {
        val banners = built.filter { aspectClassOf(it.format) in listOf(AspectClass.WIDE, AspectClass.STRIP) }
        val failures = banners.flatMap { cell ->
            val named = cell.layers.filter { it.visible && (it is Layer.Text || it is Layer.Cta || it is Layer.Logo) }
                .map { "${it::class.simpleName} ${it.slot}" to layerBox(it) } + listOfNotNull(cell.subject?.let { "product" to it })

            named.indices.flatMap { i ->
                val meeting = (i + 1 until named.size).filter { j -> named[i].second.overlaps(named[j].second) }

                meeting.map { j -> "${cell.label}: ${named[i].first} overlaps ${named[j].first}" }
            }
        }

        assertEquals(emptyList(), failures)
    }

    /** The words, the button and the legal line of [cell] that stand above its photograph at the bottom, by their boxes. */
    private fun Built.aboveWindow(window: Layer.Image): List<Layer> = layers.filter {
        val box = layerBox(it)
        val words = it is Layer.Text && it.slot != "legal" || it is Layer.Cta && !discOnSeam

        it.visible && words && box.y + box.height <= window.y + edgeTolerance
    }

    @Test
    fun `with the photograph at the bottom the legal line stands under the words and the button, and above the photograph, at the portrait, half-page and skyscraper sizes`() {
        val sizes = listOf(AspectClass.PORTRAIT, AspectClass.TALL, AspectClass.SKYSCRAPER)
        var checked = 0

        val failures = photoAtBottom.filter { aspectClassOf(it.format) in sizes }.flatMap { cell ->
            val window = cell.layers.filterIsInstance<Layer.Image>().firstOrNull { it.visible && it.slot in PICTURE_WINDOW_SLOTS }
            val legal = cell.layers.firstOrNull { it.visible && it.slot == "legal" }
            val headline = cell.layers.firstOrNull { it.visible && it.slot == "headline" }

            // the law is for the words that stand above the photograph: not for a full photograph, which they lie on, for a cut-out
            // product, which has no window, or for the story, whose photograph stands beside them
            if (window == null || legal == null || headline == null || layerBox(headline).let { it.y + it.height } > window.y + edgeTolerance)
                return@flatMap emptyList()

            checked++
            val words = cell.aboveWindow(window)
            val under = words.filter { layerBox(it).let { box -> box.y + box.height > legal.y + edgeTolerance } }
            val clear = legal.y + legal.height <= window.y + edgeTolerance

            under.map { "${cell.label}: ${it.slot} is under the legal line" } +
                listOfNotNull("${cell.label}: the legal line meets the photograph".takeIf { !clear })
        }

        assertEquals(emptyList(), failures)
        assertTrue(checked >= 6, "positive control: the photograph at the bottom leaves its words above it in some sizes of some references ($checked)")
    }

    @Test
    fun `a logo over the picture window has its plate directly under it, in both kinds, at every size of the four references`() {
        var over = 0

        val failures = built.flatMap { cell ->
            val logo = cell.layers.filterIsInstance<Layer.Logo>().firstOrNull() ?: return@flatMap emptyList()
            val windows = cell.layers.filterIsInstance<Layer.Image>().filter { it.visible && it.slot in PICTURE_WINDOW_SLOTS }

            if (windows.none { layerBox(logo).overlaps(layerBox(it)) })
                return@flatMap emptyList()

            over++
            listOfNotNull("${cell.label}: the logo lies over the picture without a plate".takeIf { cell.layers.getOrNull(cell.layers.indexOf(logo) - 1)?.slot != "logo-plate" })
        }

        assertEquals(emptyList(), failures)
        assertTrue(over >= 20, "positive control: the logo lies over the picture in some cells ($over)")
    }

    @Test
    fun `a strip's headline is at least as large as its button's label, at 728x90, 970x90 and 320x50, for the four references in both kinds`() {
        val strips = built.filter { aspectClassOf(it.format) == AspectClass.STRIP }

        assertEquals(referenceDirections.size * 2 * 3, strips.size)

        val failures = strips.mapNotNull { cell ->
            val headline = cell.layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == "headline" && it.visible }
            val label = cell.layers.filterIsInstance<Layer.Cta>().firstOrNull { it.visible }

            "${cell.label}: headline ${headline?.fontSize} is under the label ${label?.fontSize}"
                .takeIf { headline != null && label != null && headline.fontSize < label.fontSize - 0.01 }
        }

        assertEquals(emptyList(), failures)
        assertTrue(strips.all { cell -> cell.layers.any { it.slot == "headline" } && cell.layers.any { it is Layer.Cta } }, "positive control: every strip draws both")
    }

    @Test
    fun `a badge whose words would be set under 10 px is left out with its note, and none is drawn under it, for the four references at every size`() {
        val lengths = listOf(8, 16, 24)
        var noted = 0
        var drawn = 0

        val failures = built.flatMap { cell ->
            lengths.flatMap { length ->
                val words = cell.content.copy(badge = listOf("W".repeat(length)))
                val document = (buildDocument(cell.template, cell.format, words, brand.tokens, exampleFonts) as? BuildResult.Built)?.document
                    ?: return@flatMap emptyList()
                val badge = document.layers.filterIsInstance<Layer.Badge>().firstOrNull()
                val size = badge?.let { renderDocument(document, cell.context, 1.0).metrics[it.id]?.text?.fontSize }
                val note = document.origin?.dropped.orEmpty().firstOrNull { it.slot == "badge" && it.reason.startsWith("its words would be set at") }

                if (size != null)
                    drawn++

                if (note != null)
                    noted++

                listOfNotNull(
                    "${cell.label} ${length} letters: drawn at ${size} px".takeIf { size != null && size < 10.0 - 0.01 },
                    "${cell.label} ${length} letters: the note is not a drop for want of room".takeIf { note != null && note.kind != DropKind.NO_ROOM },
                    "${cell.label} ${length} letters: a badge is drawn and noted".takeIf { badge != null && note != null }
                )
            }
        }

        assertEquals(emptyList(), failures)
        assertTrue(drawn > 20, "positive control: badges are drawn ($drawn)")
        assertTrue(noted > 0, "positive control: some badge is left out under the floor ($noted)")
    }

    /** The cut-out product of [this] and the picture window it stands in, as drawn. */
    private fun Built.productAndWindow(): Pair<Box, Box>? {
        val images = layers.filterIsInstance<Layer.Image>().filter { it.visible }
        val cut = images.firstOrNull { it.slot == "product" } ?: return null
        val window = images.firstOrNull { it.slot == "backdrop" } ?: return null

        return layerBox(cut) to layerBox(window)
    }

    /** The share of its height the room's shares left a story's product, which the least share of the fallback is taken of: the second room share (0.96) about the window's center. */
    private val HEIGHT_SHARE_KEPT = 0.96

    @Test
    fun `at the story the cut-out product stands on the floor of its clear part, at four fifths of its size or more where the photograph is at the foot and wholly below the band where it is at the top, for the four references`() {
        val stories = built.filter { it.format.safeArea != null && it.label.endsWith("cutout") }
        assertEquals(referenceDirections.size, stories.size)

        val report = mutableListOf<String>()
        val failures = stories.flatMap { cell ->
            val (box, window) = checkNotNull(cell.productAndWindow()) { cell.label }
            val coveredTop = checkNotNull(cell.format.safeArea).top

            // The same story with no band asked for (the safe area's top at 0): where the product would stand on the floor of its clear part
            val open = cell.format.copy(safeArea = checkNotNull(cell.format.safeArea).copy(top = 0.0))
            val free = (buildDocument(cell.template, open, cell.content, brand.tokens, exampleFonts) as BuildResult.Built).document.layers
                .filterIsInstance<Layer.Image>().first { it.slot == "product" && it.visible }.let { layerBox(it) }
            // The rows a story's product stands in are not shrunk in height about their center any more (only in width): the product with no band asked for is as tall as the rows allow, while the least share the
            // product is drawn at where the rows leave it too little is taken of the height that the shares left it ([HEIGHT_SHARE_KEPT]); and its foot stands within the picture rules' margin of the room's floor, which a
            // wedge or a grid cell of the room's search may take.
            // A photograph at the top has its window begin over the band: the product stands wholly below the band, on the floor of its window, and its size is what the rows below the band leave it.
            val atTop = window.y < coveredTop
            val below = box.y >= coveredTop - 0.5
            val reachable = free.y + free.height - PRODUCT_KEPT_SIZE * free.height / 2 >= coveredTop
            report += "${cell.label}: product y ${box.y.toInt()}..${(box.y + box.height).toInt()} height ${box.height.toInt()} of ${free.height.toInt()}, window ${window.y.toInt()}..${(window.y + window.height).toInt()}, covered band to ${coveredTop.toInt()}, reachable ${reachable}"

            listOfNotNull(
                "${cell.label}: the center of the product is under the covered band".takeIf { !(atTop && below) && reachable && box.y + box.height / 2 < coveredTop },
                "${cell.label}: the product is drawn at ${box.height / free.height} of its size".takeIf { !(atTop && below) && box.height < PRODUCT_KEPT_SIZE * HEIGHT_SHARE_KEPT * free.height - 1.0 },
                "${cell.label}: the product is not inside its window".takeIf { box.y < window.y - 0.5 || box.y + box.height > window.y + window.height + 0.5 },
                "${cell.label}: the product stands higher than the floor of its clear part".takeIf { box.y + box.height < free.y + free.height - PICTURE_MIN_MARGIN * window.height - 0.5 }
            )
        }

        Files.createDirectories(Path.of("build/law-sheets"))
        Files.writeString(Path.of("build/law-sheets/story-product-report.txt"), report.joinToString("\n"))

        assertEquals(emptyList(), failures, report.joinToString("\n"))
        assertTrue(report.any { it.endsWith("reachable true") }, "positive control: the band can be avoided in some story: " + report.joinToString("; "))
    }
}
