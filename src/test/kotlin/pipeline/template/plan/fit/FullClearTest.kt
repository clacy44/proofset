package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.ImageSource
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.SheetSection
import io.github.clacy44.creative.pipeline.template.SheetTile
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.contactSheet
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.seam.subjectBox
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.HeroWindow
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Kind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowsOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroedBy
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measureHero
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureFindings
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.pipeline.template.writeFlat
import java.awt.BasicStroke
import java.awt.Color
import java.awt.GradientPaint
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/** Where the sheets of the clearing are written (the tests run from the repository root). */
private val sheetFolder: Path = Path.of("build/full-clear-sheets")

/** The kinds of finding that say a product is cut, hidden or covered. */
private val productKinds = setOf(Kind.CUT, Kind.MASK, Kind.COVER, Kind.LINE)

/**
 * The saved design of a live run (Pepper Blackout: a full photograph under an ink scrim, the share compact), expanded as the
 * studio expands a direction for a scene, with two scenes whose located products (bottles about 12 percent wide and 42 to 46
 * percent tall, centered) the full photograph's scrim covers at the tall, portrait and square sizes. The plan is taken through the
 * stage the judging runs on it (the fit of the words, the clearing of the full photographs, the fit of the windows): the picture
 * rules find no cut and no cover of either product in any class and any of the 17 built-in sizes, the story included; the same
 * plan with no clearing has them (the positive control). The sheets of the saved direction at all 17 sizes, with the product's box
 * drawn on each, are written to build/full-clear-sheets.
 */
@Tag("slow")
class FullClearTest {
    private val brand = exampleBrands.first()
    private val product = brand.products.first()
    private val formats = builtInFormats()
    private val answer = pepperBlackout()

    /** The two located products of the live run, as [ymin, xmin, ymax, xmax] in thousandths. */
    private val boxes = listOf(listOf(257, 441, 680, 559), listOf(256, 434, 716, 565))

    private val pictures = boxes.mapIndexed { index, (ymin, xmin, ymax, xmax) ->
        val box = Frac(xmin / 1000.0, ymin / 1000.0, (xmax - xmin) / 1000.0, (ymax - ymin) / 1000.0)

        LabeledFacts("product ${index + 1}", "hero/scene-${index + 1}", PictureFacts(2048, 2048, PictureKind.SCENE, box, null))
    }

    private val scenes: Map<String, BufferedImage> = pictures.associate { it.asset to sceneOf(checkNotNull(it.facts.subject)) }
    private val context = RenderContext(brand.tokens, exampleFonts, ImageSource { ref -> scenes[ref] ?: brand.images.image(ref) }, Locale.ENGLISH)
    private val content = brand.content(product, "en")

    /** A dark red photograph of 512 pixels with a bottle where [box] says the product is. */
    private fun sceneOf(box: Frac): BufferedImage {
        val side = 512
        val image = BufferedImage(side, side, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.paint = GradientPaint(0f, 0f, Color(0x7A1A12), 0f, side.toFloat(), Color(0x2B0B08))
        g.fillRect(0, 0, side, side)

        for (stripe in 0 until 12) {
            g.color = Color(0xB5301F)
            g.fillOval((stripe * 53) % side - 30, (stripe * 97) % side - 30, 90, 90)
        }

        val x = (box.x * side).toInt()
        val y = (box.y * side).toInt()
        val w = (box.w * side).toInt()
        val h = (box.h * side).toInt()
        g.color = Color(0xF2E6C8)
        g.fillRoundRect(x, y + h / 6, w, h - h / 6, w / 2, w / 4)
        g.fillRoundRect(x + w / 4, y, w / 2, h / 4, w / 6, w / 6)
        g.color = Color(0xD9A400)
        g.fillRect(x, y + h / 2, w, h / 5)
        g.dispose()

        return image
    }

    /** The plan of [answer] as the studio takes it to the clearing: expanded for a scene, mended, and with the words fitted. */
    private fun fitted(): AcceptedPlan {
        val expanded = expandDirection(answer.direction, DirectionCampaign(answer.name, answer.idea, PlanType.DIAGONAL, PictureKind.SCENE)).plan
        val corrected = mendPlan(expanded).plan
        val first = assertIs<PlanResult.Ok<Template>>(compilePlan(corrected, "full-clear")).value
        val meter = lawWordsMeter(formats, mapOf("en" to content), brand.tokens, exampleFonts, pictures)

        return fitLawWords(AcceptedPlan(corrected, first), meter).accepted
    }

    private fun findingsOf(accepted: AcceptedPlan): List<String> =
        pictureFindings(accepted.template, formats, content, brand.tokens, exampleFonts, pictures)
            .filter { it.kind in productKinds }
            .map { "${it.shape.word} ${it.label}: ${it.kind} ${it.sentence}" }

    private fun tilesOf(accepted: AcceptedPlan, scene: LabeledFacts, drawBox: Boolean): List<SheetTile> = formats.map { format ->
        val shown = content.heroedBy(scene)

        when (val built = buildDocument(accepted.template, format, shown, brand.tokens, exampleFonts)) {
            is BuildResult.Failed -> SheetTile(format, null, "cannot lay out: ${built.failure.reason}")
            is BuildResult.Built -> {
                val image = renderDocument(built.document, context, 1.0).image
                val hero = built.document.layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "hero" && it.visible }

                if (drawBox && hero != null)
                    outline(image, subjectBox(checkNotNull(shown.heroSubject), layerBox(hero), hero.crop))

                SheetTile(format, image, "")
            }
        }
    }

    private fun outline(image: BufferedImage, box: Box) {
        val g = image.createGraphics()
        g.color = Color(0x00FFFF)
        g.stroke = BasicStroke(3f)
        g.drawRect(box.x.toInt(), box.y.toInt(), box.width.toInt(), box.height.toInt())
        g.dispose()
    }

    private fun write(name: String, accepted: AcceptedPlan, scene: LabeledFacts, title: String) {
        Files.createDirectories(sheetFolder)
        writeFlat(sheetFolder.resolve(name), contactSheet(listOf(SheetSection(title, tilesOf(accepted, scene, drawBox = true)))))
    }

    @Test
    fun `the saved direction expanded for a scene is cleared of both products in every class at all 17 sizes, the story included`() {
        val base = fitted()
        val asGiven = fitPlan(base, formats, content, brand.tokens, exampleFonts, pictures).accepted

        val before = findingsOf(asGiven)
        assertTrue(before.isNotEmpty(), "positive control: the plan as the laws give it has a product cut or covered in some class: ${before}")
        assertEquals(17, formats.size)

        val cleared = clearFullPhotographs(base, formats, content, brand.tokens, exampleFonts, pictures)
        val fitted = fitPlan(cleared.accepted, formats, content, brand.tokens, exampleFonts, pictures).accepted
        val report = report(base, fitted, cleared.mends)
        println("full clear findings before: ${before}")
        println(report)

        for (scene in pictures) {
            write("full-clear-before-${scene.label.replace(' ', '-')}.png", asGiven, scene, "The saved direction as the laws give it, ${scene.label}")
            write("full-clear-${scene.label.replace(' ', '-')}.png", fitted, scene, "The saved direction after the clearing, ${scene.label}")
        }

        assertEquals(emptyList(), findingsOf(fitted), report)
        assertTrue(cleared.mends.isNotEmpty(), "positive control: the clearing changed some class")
        assertTrue(planShapes.all { fitted.plan.layouts[it] != null })
    }

    /** The windows of [shape] in [accepted], and the padded box of each scene in each window as drawn with the plan's own crop. */
    private fun paddedBoxes(accepted: AcceptedPlan, shape: AspectClass): List<Pair<HeroWindow, Box>> {
        val padded = paddedScenes(pictures)

        return heroWindowsOf(accepted.template, shape, formats, content, brand.tokens, exampleFonts, pictures).flatMap { window ->
            padded.filter { window.judges(it) }.map { window to measureHero(window, it, window.crop, alone = true, sampled = false).drawn }
        }
    }

    @Test
    fun `at the classes the clearing changed no part of a scrim lies over either product's padded box, and the plan as given has one`() {
        val base = fitted()
        val asGiven = fitPlan(base, formats, content, brand.tokens, exampleFonts, pictures).accepted
        val cleared = clearFullPhotographs(base, formats, content, brand.tokens, exampleFonts, pictures)
        val after = fitPlan(cleared.accepted, formats, content, brand.tokens, exampleFonts, pictures).accepted

        assertTrue(AspectClass.SQUARE in cleared.shapes, "the square is one of the classes the clearing changed: ${cleared.shapes}")

        val covered = cleared.shapes.flatMap { shape ->
            paddedBoxes(after, shape).filter { (window, box) -> window.scrimOver(box) }.map { (window, _) -> "${shape.word} ${window.where}" }
        }

        assertEquals(emptyList(), covered)
        assertTrue(
            cleared.shapes.any { shape -> paddedBoxes(asGiven, shape).any { (window, box) -> window.scrimOver(box) } },
            "positive control: the plan as given has a scrim over a product's padded box in some class the clearing changed"
        )
    }

    /** The lines [accepted] leaves out or squeezes at each size, as the judging reads them (LeftOut.kt), or that a size does not build. */
    private fun leftOutOf(accepted: AcceptedPlan): Set<String> = formats.flatMap { format ->
        when (val built = buildDocument(accepted.template, format, content, brand.tokens, exampleFonts)) {
            is BuildResult.Built -> built.document.origin?.let { origin ->
                origin.dropped.map { "${format.id} left out ${it.slot}" } + origin.squeezed.map { "${format.id} squeezed ${it.slot}" }
            }.orEmpty()
            else -> listOf("${format.id} does not build")
        }
    }.toSet()

    /** The pairs of shape and kind that the picture rules find in [accepted], as the judging compares them. */
    private fun kindsOf(accepted: AcceptedPlan): Set<Pair<AspectClass, Kind>> =
        pictureFindings(accepted.template, formats, content, brand.tokens, exampleFonts, pictures).map { it.shape to it.kind }.toSet()

    @Test
    fun `the guard of the judging does not throw the cleared plan away`() {
        val base = fitted()
        val asGiven = fitPlan(base, formats, content, brand.tokens, exampleFonts, pictures).accepted
        val cleared = fitPlan(
            clearFullPhotographs(base, formats, content, brand.tokens, exampleFonts, pictures).accepted,
            formats,
            content,
            brand.tokens,
            exampleFonts,
            pictures
        ).accepted

        val findingsAfter = kindsOf(cleared)
        val leftOutAfter = leftOutOf(cleared)

        val kept =
            (findingsAfter.isEmpty() || kindsOf(asGiven).containsAll(findingsAfter)) &&
            (leftOutAfter.isEmpty() || leftOutOf(asGiven).containsAll(leftOutAfter))

        assertTrue(kept, "the cleared plan has findings ${findingsAfter} and leaves out ${leftOutAfter}; the plan as given has ${kindsOf(asGiven)} and ${leftOutOf(asGiven)}")
    }

    /** [pictures] as the studio reads them when the product is of [kind]: the same photographs and boxes. */
    private fun picturesOf(kind: PictureKind): List<LabeledFacts> = pictures.map { LabeledFacts(it.label, it.asset, it.facts.copy(kind = kind)) }

    @Test
    fun `a product cut out with its exact box is cleared as a located one is, and a pack shot's photograph, which the laws set in a window, is left`() {
        val base = fitted()
        val cutOut = clearFullPhotographs(base, formats, content, brand.tokens, exampleFonts, picturesOf(PictureKind.PRODUCT))
        val packShot = clearFullPhotographs(base, formats, content, brand.tokens, exampleFonts, picturesOf(PictureKind.PACK_SHOT))

        assertTrue(cutOut.mends.isNotEmpty(), "the clearing changed some class of the cut-out")
        assertEquals(emptyList(), packShot.mends)
        assertEquals(base, packShot.accepted)
    }

    private fun report(before: AcceptedPlan, after: AcceptedPlan, mends: List<Mend>): String = buildString {
        for (shape in planShapes) {
            val was = checkNotNull(before.plan.layouts[shape]).picture
            val now = checkNotNull(after.plan.layouts[shape]).picture
            appendLine("full clear ${shape.word}: was ${was?.area} ${was?.focus} ${was?.zoom} ${was?.tone}; is ${now?.area} ${now?.focus} ${now?.zoom} ${now?.tone}")
        }

        mends.forEach { appendLine("full clear mend ${it.shape?.word}: ${it.sentence}") }
    }
}
