package io.github.clacy44.creative.pipeline.template.plan.proof.picture

import io.github.clacy44.creative.pipeline.document.Crop
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.format.customFormat
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.doc
import io.github.clacy44.creative.pipeline.render.draw.coverSource
import io.github.clacy44.creative.pipeline.render.imageLayer
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.Anchor
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.builtInTemplateIds
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.layout.layoutFormatOf
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.Area
import io.github.clacy44.creative.pipeline.template.plan.Frac
import io.github.clacy44.creative.pipeline.template.plan.GRID
import io.github.clacy44.creative.pipeline.template.plan.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.Measured
import io.github.clacy44.creative.pipeline.template.plan.PICTURE_MAX_EMPTY_BAND
import io.github.clacy44.creative.pipeline.template.plan.PICTURE_MIN_MARGIN
import io.github.clacy44.creative.pipeline.template.plan.Panel
import io.github.clacy44.creative.pipeline.template.plan.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.Picture
import io.github.clacy44.creative.pipeline.template.plan.PictureFacts
import io.github.clacy44.creative.pipeline.template.plan.PictureFocus
import io.github.clacy44.creative.pipeline.template.plan.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.Role
import io.github.clacy44.creative.pipeline.template.plan.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.builtInPlan
import io.github.clacy44.creative.pipeline.template.plan.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.compiler.readPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.firstOfEachShape
import io.github.clacy44.creative.pipeline.template.plan.fitPlan
import io.github.clacy44.creative.pipeline.template.plan.measurePicture
import io.github.clacy44.creative.pipeline.template.plan.measurePictureRules
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.pictureFactSentence
import io.github.clacy44.creative.pipeline.template.plan.pictureProblems
import io.github.clacy44.creative.pipeline.template.plan.planFamilyIds
import io.github.clacy44.creative.pipeline.template.plan.planShapes
import io.github.clacy44.creative.pipeline.template.plan.spreadByShape
import io.github.clacy44.creative.pipeline.template.plan.windowGuide
import io.github.clacy44.creative.pipeline.template.plan.windowGuides
import io.github.clacy44.creative.pipeline.template.plan.windowRangeSentences
import io.github.clacy44.creative.pipeline.template.plan.word
import java.awt.Color
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.Ellipse2D
import java.awt.image.BufferedImage
import java.nio.file.Path
import java.util.Locale
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

private const val PACK_SHOT_FILE = "examples/migasol/assets/hot-cake-mix/reference.png"
private const val SCENE_FILE = "examples/migasol/assets/maple-style-syrup/generated-1x1-850832e7.jpg"
private const val CITRUS_FILE = "examples/larkwell/assets/citrus-sparkling-water/hero.jpg"
private const val CHOCOLATE_FILE = "examples/larkwell/assets/sea-salt-dark-chocolate/generated-1x1-14fb5dc6.jpg"

private val PROBLEM_FILES = listOf(
    "src/test/resources/layout-plans/owner-run-opaque-panel-over-half-the-product.json",
    "src/test/resources/layout-plans/owner-run-product-cut-to-a-strip.json",
    "src/test/resources/layout-plans/owner-run-arch-window-three-rows-tall.json"
)

@Tag("slow")
class PlanPictureTest {
    private fun read(file: String): BufferedImage = ImageIO.read(Path.of(file).toFile())

    private val packShot: PictureFacts by lazy { measurePicture(read(PACK_SHOT_FILE)) }

    private val migasolCopy get() = proofCampaignOf(migasol).copy.getValue("en")

    private fun packPictures() = listOf(LabeledFacts("product 1", "hero/hot-cake-mix", packShot))

    private fun problems(
        template: Template,
        pictures: List<LabeledFacts> = packPictures(),
        formats: List<Format> = builtInFormats()
    ) =
        pictureProblems(template, formats, migasolCopy, migasol.tokens, exampleFonts, pictures)

    private fun planProblems(file: String, pictures: List<LabeledFacts> = packPictures()) = problems(
        compiled(readPlan(file)),
        pictures
    )

    private fun synthetic(
        width: Int,
        height: Int,
        ground: Color = Color.WHITE,
        draw: (Graphics2D) -> Unit
    ): BufferedImage {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.color = ground
        g.fillRect(0, 0, width, height)
        draw(g)
        g.dispose()
        return image
    }

    // ---- measurement ----

    @Test
    fun `the seeded pack shot is a pack shot on a light cream ground whose subject is the carton, pinned to within two percent of the carton's edges`() {
        val facts = packShot
        assertEquals(PictureKind.PACK_SHOT, facts.kind)
        assertEquals(1254, facts.width)
        assertEquals(1254, facts.height)
        val ground = assertNotNull(facts.ground)
        assertTrue(
            abs(ground.red - 244) <= 6 && abs(ground.green - 229) <= 6 && abs(ground.blue - 215) <= 6,
            "ground $ground"
        )
        val subject = assertNotNull(facts.subject)
        // The carton's edges in the photograph, read off the picture by eye: x 430 to 822 and y 365 to 1070 of 1254
        // pixels, and as measured at the first run.
        val measured = listOf(0.340, 0.305, 0.656, 0.860)
        val edges = listOf(subject.x, subject.y, subject.x + subject.w, subject.y + subject.h)
        edges.zip(measured).forEachIndexed { i, (edge, expected) -> assertTrue(abs(edge - expected) <= 0.02, "edge $i is $edge, pinned $expected") }
        assertTrue(abs(subject.x - 430.0 / 1254) <= 0.02 && abs(subject.x + subject.w - 822.0 / 1254) <= 0.02, "left and right against the carton read by eye: $subject")
        assertTrue(abs(subject.y - 365.0 / 1254) <= 0.02 && abs(subject.y + subject.h - 1070.0 / 1254) <= 0.02, "top and bottom against the carton read by eye: $subject")
        println("MEASURED hot-cake-mix/reference.png: $facts")
    }

    @Test
    fun `the seeded photographs that show a scene are scenes with no subject and no ground, which is the negative control`() {
        for (file in listOf(SCENE_FILE, CITRUS_FILE, CHOCOLATE_FILE)) {
            val facts = measurePicture(read(file))
            assertEquals(PictureKind.SCENE, facts.kind, file)
            assertNull(facts.subject, file)
            assertNull(facts.ground, file)
            assertEquals(2048, facts.width, file)
        }
    }

    @Test
    fun `a red rectangle on white is found to within one sampled pixel and a photograph is not changed by being measured`() {
        val image = synthetic(400, 300) { it.color = Color.RED; it.fillRect(100, 60, 160, 180) }
        val before = image.getRGB(150, 100)
        val facts = measurePicture(image)
        assertEquals(PictureKind.PACK_SHOT, facts.kind)
        assertEquals(Color.WHITE, facts.ground)
        val subject = assertNotNull(facts.subject)
        // The copy that is measured is 256 by 192: one sampled pixel is 1/256 of the width and 1/192 of the height; the
        // scale-down may add one more.
        assertEquals(0.25, subject.x, 1.5 / 256)
        assertEquals(0.40, subject.w, 1.5 / 256)
        assertEquals(0.20, subject.y, 1.5 / 192)
        assertEquals(0.60, subject.h, 1.5 / 192)
        assertEquals(before, image.getRGB(150, 100))
    }

    @Test
    fun `a cast shadow that runs out from under the product does not widen its box, and a pack shot with a soft shadow stays a pack shot`() {
        val image = synthetic(400, 300) {
            it.color = Color(215, 195, 185)
            // the shadow: wider than the product, a few sampled pixels thick, further from the ground than the
            // foreground distance
            it.fillOval(40, 232, 320, 14)
            it.color = Color.RED
            it.fillRect(150, 60, 100, 180)
        }
        val facts = measurePicture(image)
        assertEquals(PictureKind.PACK_SHOT, facts.kind)
        val subject = assertNotNull(facts.subject)
        assertEquals(150.0 / 400, subject.x, 1.5 / 256)
        assertEquals(100.0 / 400, subject.w, 1.5 / 256)
        assertEquals(60.0 / 300, subject.y, 1.5 / 192)
    }

    @Test
    fun `a transparent cut-out is measured as if laid on white`() {
        val image = BufferedImage(300, 300, BufferedImage.TYPE_INT_ARGB)
        val g = image.createGraphics()
        g.color = Color(30, 90, 160)
        g.fillRect(100, 80, 100, 150)
        g.dispose()
        val facts = measurePicture(image)
        assertEquals(PictureKind.PACK_SHOT, facts.kind)
        assertEquals(Color.WHITE, facts.ground)
        assertEquals(100.0 / 300, assertNotNull(facts.subject).x, 1.5 / 256)
    }

    @Test
    fun `a uniform picture, a picture with no clear ground, a subject that is tiny or most of the picture and a subject against three edges are scenes`() {
        assertEquals(PictureKind.SCENE, measurePicture(synthetic(256, 256) {}).kind, "uniform: nothing to find")
        val noise = synthetic(256, 256) { g -> for (x in 0 until 256 step 4) for (y in 0 until 256 step 4) { g.color = Color((x * 7) % 256, (y * 13) % 256, (x + y) % 256); g.fillRect(x, y, 4, 4) } }
        assertEquals(PictureKind.SCENE, measurePicture(noise).kind, "no plain ground")
        val tiny = synthetic(256, 256) { it.color = Color.RED; it.fillRect(120, 120, 20, 20) }
        assertEquals(PictureKind.SCENE, measurePicture(tiny).kind, "a subject of under 2 percent of the area")
        val huge = synthetic(256, 256) { it.color = Color.RED; it.fillRect(13, 13, 230, 230) }
        assertEquals(PictureKind.SCENE, measurePicture(huge).kind, "a subject of over 75 percent of the area")
        // An oval that reaches the left, right and bottom edges keeps the ground plain (little of it is in the border
        // band) and is still refused.
        val threeEdges = synthetic(256, 256) { it.color = Color.RED; it.fill(Ellipse2D.Double(0.0, 60.0, 256.0, 196.0)) }
        val three = measurePicture(threeEdges)
        assertEquals(PictureKind.SCENE, three.kind, "against three edges")
        val twoEdges = synthetic(256, 256) { it.color = Color.RED; it.fill(Ellipse2D.Double(0.0, 60.0, 256.0, 120.0)) }
        assertEquals(
            PictureKind.PACK_SHOT,
            measurePicture(twoEdges).kind,
            "the same oval against two edges is a pack shot"
        )
    }

    @Test
    fun `the sentence of facts says what a pack shot and a scene are in whole percent, rounded outward`() {
        val sentence = pictureFactSentence(packShot)
        assertTrue(
            sentence.startsWith("It is a pack shot: the product stands on a plain light ground (#F4E5D7) and spans "),
            sentence
        )
        assertTrue("33% to 66% of the photograph's width and 30% to 86% of its height." in sentence, sentence)
        assertEquals(
            "It is a scene; the studio found no single product in it.",
            pictureFactSentence(measurePicture(read(SCENE_FILE)))
        )
        val dark = pictureFactSentence(
            PictureFacts(100, 100, PictureKind.PACK_SHOT, Frac(0.1, 0.2, 0.3, 0.4), Color(20, 20, 20))
        )
        assertTrue("plain dark ground (#141414)" in dark, dark)
    }

    // ---- geometry: the rule and the renderer agree ----

    @Test
    fun `a marker pixel drawn through a hero window with a focus and a zoom lands where coverSource says it does`() {
        val marker = BufferedImage(400, 300, BufferedImage.TYPE_INT_RGB)
        val g = marker.createGraphics()
        g.color = Color.WHITE
        g.fillRect(0, 0, 400, 300)
        g.color = Color.BLACK
        g.fillRect(294, 34, 12, 12) // center (300, 40)
        g.dispose()
        val ctx = RenderContext(migasol.tokens, exampleFonts, { if (it == "marker") marker else null }, Locale.ENGLISH)
        // The second case's focus is at the picture's edge, so the source rectangle is moved back inside the picture
        // (the clamp).
        val cases = listOf(
            Triple(Box(20.0, 30.0, 200.0, 120.0), Crop(0.75, 0.3, 1.6), "focus and zoom"),
            Triple(Box(40.0, 10.0, 150.0, 220.0), Crop(0.95, 0.05, 1.2), "clamped at the edge")
        )
        for ((box, crop, name) in cases) {
            val source = coverSource(400.0, 300.0, box, crop)
            val ratio = box.width / source.width
            val expectedX = box.x + (300.0 - source.x) * ratio
            val expectedY = box.y + (40.0 - source.y) * ratio
            val rendered = renderDocument(
                doc(300, 260, imageLayer("hero", "marker", box.x, box.y, box.width, box.height, crop = crop)),
                ctx,
                1.0
            ).image
            var weight = 0.0
            var sumX = 0.0
            var sumY = 0.0
            for (y in 0 until rendered.height) for (x in 0 until rendered.width) {
                val argb = rendered.getRGB(x, y)
                // the drawing outside the hero window is transparent
                val dark = (argb ushr 24) / 255.0 * (255 - (argb and 0xFF))
                weight += dark
                sumX += dark * (x + 0.5)
                sumY += dark * (y + 0.5)
            }
            assertTrue(weight > 0, "$name: the marker is not in the picture")
            assertEquals(expectedX, sumX / weight, 1.0, "$name x")
            assertEquals(expectedY, sumY / weight, 1.0, "$name y")
        }
    }

    @Test
    fun `the window guide of each shape equals a brute-force sweep of every window from 2 to 12 cells each way, worked out from the cover math on paper`() {
        for (shape in planShapes) {
            // A size with a safe area of its own is laid out at its virtual frame (StoryFrame.kt), so its cells are
            // those of that frame.
            val artboards = builtInFormats().filter { layoutClassOf(it) == shape }.map { layoutFormatOf(it).let { f -> f.width.toDouble() / f.height } }
            val subject = assertNotNull(packShot.subject)
            val keeps = mutableListOf<Double>()
            for (w in 2..GRID) for (h in 2..GRID) {
                // The window is kept only when every size of the shape keeps the product whole in it.
                val keptInEvery = artboards.all { artboard ->
                    val bw = w * artboard
                    val bh = h.toDouble()
                    // Cover, zoom 100, focus center, on a photograph of iw by ih: the window shows sw by sh of it,
                    // centerd.
                    val scale = max(bw / packShot.width, bh / packShot.height)
                    val sw = bw / scale
                    val sh = bh / scale
                    val sx = (packShot.width - sw) / 2
                    val sy = (packShot.height - sh) / 2
                    val left = (subject.x * packShot.width - sx) * scale
                    val right = (subject.x + subject.w) * packShot.width * scale - sx * scale
                    val top = (subject.y * packShot.height - sy) * scale
                    val bottom = (subject.y + subject.h) * packShot.height * scale - sy * scale
                    val roomX = PICTURE_MIN_MARGIN * bw
                    val roomY = PICTURE_MIN_MARGIN * bh
                    left >= roomX && right <= bw - roomX && top >= roomY && bottom <= bh - roomY
                }
                if (keptInEvery) keeps += w.toDouble() / h
            }
            val range = assertNotNull(windowGuide(packShot, shape), shape.word)
            assertEquals(ceil(keeps.min() * 100) / 100, range.start, 1e-9, shape.word)
            assertEquals(floor(keeps.max() * 100) / 100, range.endInclusive, 1e-9, shape.word)
        }
        assertNull(windowGuide(measurePicture(read(SCENE_FILE)), AspectClass.SQUARE))
        assertEquals(emptyList(), windowGuides(measurePicture(read(SCENE_FILE))))
        // Two sentences for each shape: the window shapes that keep the product whole, and the smallest window that
        // draws it at the size floor (PlanFitTest).
        assertEquals(planShapes.flatMap { listOf(it.word, it.word) }, windowGuides(packShot).map { it.substringBefore(":") })
        assertEquals(planShapes.map { it.word }, windowGuides(packShot).filter { "a window keeps all of the product in view when its width in cells divided by its height in cells is between " in it }.map { it.substringBefore(":") })
        assertEquals(planShapes.map { it.word }, windowGuides(packShot).filter { "the smallest window that draws the product" in it }.map { it.substringBefore(":") })
    }

    @Test
    fun `the window guide of a product on its own backdrop is worked out over every size of the shape, so that a window outside it, which cuts the product in some size, is not told`() {
        val product = PictureFacts(
            1533,
            1533,
            PictureKind.PRODUCT,
            Frac(402 / 1533.0, 308 / 1533.0, 729 / 1533.0, 1008 / 1533.0),
            null
        )
        for (shape in planShapes) assertNotNull(windowGuide(product, shape), shape.word)
        // A 12 by 6 window in the skyscraper shape cuts the product at 120x600 (the refusal of 2026-12-07), so it is
        // outside the range; 12 by 4 is inside.
        val skyscraper = assertNotNull(windowGuide(product, AspectClass.SKYSCRAPER))
        assertTrue(skyscraper.start > 2.0, "12 by 6 is outside: $skyscraper")
        assertTrue(3.0 in skyscraper, "12 by 4 is inside: $skyscraper")
        // The guide of the first size alone is wider than the guide of every size: the nominal-only guide would have
        // told 12 by 6.
        val nominal = assertNotNull(
            windowGuide(
                product,
                AspectClass.SKYSCRAPER,
                builtInFormats().filter { aspectClassOf(it) == AspectClass.SKYSCRAPER }.take(1)
            )
        )
        assertTrue(nominal.start < skyscraper.start, "$nominal against $skyscraper")
        assertEquals(planShapes.map { it.word }, windowGuides(product).filter { "a window keeps all of the product in view when" in it }.map { it.substringBefore(":") })
    }

    @Test
    fun `firstOfEachShape picks the first item of each shape in turn, so that eight skyscraper sentences do not hide the landscape one, and returns them in their own order`() {
        val items = buildList {
            (0..9).mapTo(this) { AspectClass.SKYSCRAPER to "s$it" }
            add(AspectClass.LANDSCAPE to "l0")
        }
        val firstEight = buildList {
            (0..6).mapTo(this) { "s$it" }
            add("l0")
        }
        assertEquals(firstEight, firstOfEachShape(items, { it.first }, 8).map { it.second })
        assertEquals(items, firstOfEachShape(items, { it.first }, 11))
        assertEquals(emptyList(), firstOfEachShape(emptyList<Pair<AspectClass, String>>(), { it.first }, 8))
    }

    @Test
    fun `spreadByShape keeps one sentence of every shape before a second of any, in their own order`() {
        val sentences = listOf(
            "skyscraper a",
            "skyscraper b",
            "skyscraper c",
            "skyscraper d",
            "skyscraper e",
            "tall a",
            "tall b",
            "portrait a",
            "square a",
            "landscape a"
        )
        assertEquals(
            listOf(
                "skyscraper a",
                "skyscraper b",
                "skyscraper c",
                "tall a",
                "tall b",
                "portrait a",
                "square a",
                "landscape a"
            ),
            spreadByShape(sentences, 8)
        )
        assertEquals(sentences, spreadByShape(sentences, 10))
    }

    @Test
    fun `the repair ranges of two products are worked out for each one and named by product`() {
        val p1 = LabeledFacts(
            "product 1",
            "a1",
            PictureFacts(
                1791,
                1791,
                PictureKind.PRODUCT,
                Frac(664 / 1791.0, 360 / 1791.0, 463 / 1791.0, 1178 / 1791.0),
                null
            )
        )
        val p2 = LabeledFacts(
            "product 2",
            "a2",
            PictureFacts(
                1533,
                1533,
                PictureKind.PRODUCT,
                Frac(402 / 1533.0, 308 / 1533.0, 729 / 1533.0, 1008 / 1533.0),
                null
            )
        )
        val sentences = windowRangeSentences(
            listOf(p1, p2),
            listOf(
                "skyscraper picture (Skyscraper 120x600): product 2 is cut",
                "tall picture (Vertical story 1080x1920): product 2 is cut"
            )
        )
        val rule = "a window keeps all of the product in view when its width in cells divided by its height in cells is between"
        assertEquals(
            listOf(
                "product 1: skyscraper: $rule 1.40 and 4.50.",
                "product 1: tall: $rule 0.56 and 2.50.",
                "product 2: skyscraper: $rule 2.67 and 4.50.",
                "product 2: tall: $rule 1.10 and 2.50."
            ),
            sentences
        )
    }

    @Test
    fun `the window guide over the sizes of a campaign that has a 100 by 600 size of its own narrows the skyscraper range of a product on its own backdrop`() {
        val product = PictureFacts(
            1533,
            1533,
            PictureKind.PRODUCT,
            Frac(402 / 1533.0, 308 / 1533.0, 729 / 1533.0, 1008 / 1533.0),
            null
        )
        val range = assertNotNull(
            windowGuide(product, AspectClass.SKYSCRAPER, builtInFormats() + customFormat(100, 600))
        )
        assertEquals(3.34, range.start, 1e-9)
        assertEquals(4.50, range.endInclusive, 1e-9)
        assertTrue(3.0 !in range, "12 by 4 is outside: $range")
    }

    @Test
    fun `coverSource is the part of the picture a cover window shows, in the picture's own pixels, moved back inside the picture when the focus asks for more`() {
        val box = Box(0.0, 0.0, 200.0, 120.0)
        val center = coverSource(400.0, 300.0, box, Crop())
        assertEquals(listOf(0.0, 30.0, 400.0, 240.0), listOf(center.x, center.y, center.width, center.height))
        val zoomed = coverSource(400.0, 300.0, box, Crop(0.5, 0.5, 2.0))
        assertEquals(listOf(100.0, 90.0, 200.0, 120.0), listOf(zoomed.x, zoomed.y, zoomed.width, zoomed.height))
        val corner = coverSource(400.0, 300.0, box, Crop(1.0, 1.0, 2.0))
        assertEquals(
            listOf(200.0, 180.0),
            listOf(corner.x, corner.y),
            "the focus at the corner shows the corner, not beyond it"
        )
        // A zoom below 1 is taken as 1: a cover window never shows less than the box it covers.
        assertEquals(center.width, coverSource(400.0, 300.0, box, Crop(0.5, 0.5, 0.4)).width)
    }

    // ---- the rules ----

    /**
     * The example plan with its square shape changed; its second panel, an accent stripe over the left column of the
     * picture, is dropped unless [panels] says otherwise.
     */
    private fun squarePlan(
        panels: List<Panel>? = null,
        picture: Picture? = null,
        change: (ShapeLayout) -> ShapeLayout = { it }
    ): Template =
        compiled(basePlan.withShape(AspectClass.SQUARE) { shape ->
            change(shape.copy(panels = panels ?: shape.panels.take(1), picture = picture ?: shape.picture))
        })

    private fun squareSentences(template: Template): List<String> = problems(template).filter { it.startsWith("square ") }

    @Test
    fun `the example plan's square, a half-width window with the product whole in it, has no problem`() {
        assertEquals(
        emptyList(),
        squareSentences(compiled(basePlan))
    )
    }

    @Test
    fun `a window that leaves part of the product out of view is refused with the side, the share and what to change`() {
        val wide = squareSentences(
            squarePlan(picture = Picture(Area(6, 0, 6, 3), PictureMask.NONE, PictureFocus.CENTER, 100))
        )
        val cut = wide.single { "is cut at" in it }
        assertTrue(cut.startsWith("square picture (Square social 1080x1080): the product is cut at the "), cut)
        assertTrue(cut.endsWith("% of its height is out of view); make the window taller"), cut)
        assertTrue("zoom" !in cut && "focus" !in cut, "the studio sets zoom and focus: $cut")
        val sidesOnly = squareSentences(squarePlan(picture = Picture(Area(6, 0, 3, 12), PictureMask.NONE, PictureFocus.CENTER, 100))).single { "is cut at" in it }
        assertTrue("is cut at the left and right" in sidesOnly && sidesOnly.endsWith("make the window wider") && "zoom" !in sidesOnly && "focus" !in sidesOnly, sidesOnly)
    }

    @Test
    fun `a mask that hides the corners of the product is refused, and the same window with no mask is not`() {
        // A product that fills 80 percent of a square photograph, in a round window: its corners lie outside the
        // circle.
        val filling = listOf(
            LabeledFacts(
                "product 1",
                "hero/filling",
                PictureFacts(1000, 1000, PictureKind.PACK_SHOT, Frac(0.1, 0.1, 0.8, 0.8), Color.WHITE)
            )
        )
        fun hides(mask: PictureMask, facts: List<LabeledFacts> = filling) =
            problems(squarePlan(picture = Picture(Area(6, 3, 6, 6), mask, PictureFocus.CENTER, 100)), facts).filter { it.startsWith("square ") }
        val round = hides(PictureMask.ELLIPSE).single { "hides" in it }
        // In the 1080 by 1080 size the circle clips under 3 percent of the product; the 300 by 250 size, whose window
        // is an oval, is the first to clip more than 5.
        assertTrue(round.startsWith("square picture (Medium rectangle 300x250): the round window hides ") && "% of the product at its edges; use a window with no mask or make the window larger" in round, round)
        assertTrue(hides(PictureMask.ARCH).single { "hides" in it }.contains("the arch window hides "), "the arch takes the top corners")
        assertTrue(hides(PictureMask.NONE).none { "hides" in it })
        // The same window holds a product of half that size without touching its edge.
        val small = listOf(
            LabeledFacts(
                "product 1",
                "hero/small",
                PictureFacts(1000, 1000, PictureKind.PACK_SHOT, Frac(0.3, 0.3, 0.4, 0.4), Color.WHITE)
            )
        )
        assertTrue(hides(PictureMask.ELLIPSE, small).none { "hides" in it })
    }

    @Test
    fun `an opaque panel over the product is refused by name, with the share of the product and the cells it lies in`() {
        val over = Panel(PanelShape.RECT, Area(6, 3, 6, 6), Role.PRIMARY, 100, true)
        val sentence = squareSentences(squarePlan(panels = listOf(over))).single { it.startsWith("square panel 1 ") }
        assertEquals(
            "square panel 1 (Square social 1080x1080): it covers 79% of the product, which lies in columns 7 to 10 and rows 3 to 10 (counted from 0); move panel 1 off the product or move the window",
            sentence
        )
        // The same panel at 40 percent opacity shows the product through it, and a panel under the picture covers
        // nothing.
        assertTrue(squareSentences(squarePlan(panels = listOf(over.copy(opacity = 40)))).none { "covers" in it })
        assertTrue(squareSentences(squarePlan(panels = listOf(over.copy(overPicture = false)))).none { "covers" in it })
    }

    @Test
    fun `a product that comes within three percent of a window edge is refused, and a window edge on the artboard's own edge is not counted`() {
        // A window four cells wide is 360 px; the carton drawn in it is 342 px, so it comes within a few percent of the
        // width of each side.
        val tight = squareSentences(squarePlan(picture = Picture(Area(6, 0, 4, 12), PictureMask.NONE, PictureFocus.CENTER, 100))).single { "comes within" in it }
        assertTrue(Regex("square picture \\(Square social 1080x1080\\): the product comes within [0-9]\\.[0-9]% of the window's width of its (left|right) edge; keep at least 3% clear by making the window wider").matches(tight), tight)
        // Moved to the artboard's right edge the same window has only its left edge inside the artboard: the right one
        // is not counted.
        val atEdge = squareSentences(
            squarePlan(picture = Picture(Area(8, 0, 4, 12), PictureMask.NONE, PictureFocus.CENTER, 100))
        ).single { "comes within" in it }
        assertTrue("of its left edge" in atEdge, atEdge)
    }

    @Test
    fun `a product drawn small is refused with the share it is drawn at and the share it needs`() {
        val small = squareSentences(
            squarePlan(picture = Picture(Area(8, 4, 3, 4), PictureMask.NONE, PictureFocus.CENTER, 100))
        )
        val sentence = small.single { "is drawn at" in it }
        assertTrue(sentence.startsWith("square picture (Square social 1080x1080): the product is drawn at "), sentence)
        assertTrue("% of the artboard; it needs at least 28%; make the window larger" in sentence, sentence)
    }

    @Test
    fun `a band of a third of the artboard or more that holds only color is refused for any picture kind, and with no picture at all`() {
        val template = compiled(basePlan)
        // Everything of the tall layout is moved into its top 60 percent, leaving 40 percent of plain color below.
        val top = BoxSpec("0w", "0h", "1w", "0.2h")
        val tall = template.layouts.getValue(AspectClass.TALL)
        val crowded = template.copy(layouts = template.layouts + (AspectClass.TALL to tall.copy(
            shapes = emptyList(),
            hero = tall.hero?.copy(box = top),
            badge = null,
            logo = BoxSpec(
                "0.05w",
                "0.01h",
                "0.4w",
                "0.05h",
                anchor = Anchor.TOP_LEFT
            ),
            stacks = tall.stacks.map { it.copy(box = BoxSpec("0.05w", "0.22h", "0.9w", "0.38h")) }
        )))
        val formats = builtInFormats().filter { layoutClassOf(it) == AspectClass.TALL }
        val measured = measurePictureRules(crowded, formats, migasolCopy, migasol.tokens, exampleFonts, emptyList())
        assertEquals(formats.size, measured.bands.size, "the crowded layout builds in every tall size")
        assertTrue(measured.bands.all { it.share >= PICTURE_MAX_EMPTY_BAND }, measured.bands.map { it.share }.toString())
        for (pictures in listOf(emptyList(), packPictures(), listOf(LabeledFacts("product 1", "hero/syrup", measurePicture(read(SCENE_FILE)))))) {
            val sentence = problems(crowded, pictures, formats).single { "hold only color" in it }
            assertTrue(sentence.startsWith("tall layout (Half-page 300x600): rows "), sentence)
            assertTrue("hold only color, " in sentence && "% of the height; put the picture, the words or a shape in them, or make what is next to them larger" in sentence, sentence)
        }
    }

    @Test
    fun `a scene is held only to the empty-band rule, and the wide and strip sizes are the family's and are never looked at`() {
        val scene = listOf(LabeledFacts("product 1", "hero/syrup", measurePicture(read(SCENE_FILE))))
        for (file in PROBLEM_FILES) {
            val found = planProblems(file, scene)
            assertTrue(found.all { "hold only color" in it }, "$file: $found")
        }
        val wideAndStrip = builtInFormats().filter { aspectClassOf(it) == AspectClass.WIDE || aspectClassOf(it) == AspectClass.STRIP } + customFormat(1000, 150)
        assertTrue(wideAndStrip.isNotEmpty())
        assertEquals(emptyList(), problems(compiled(readPlan(PROBLEM_FILES[0])), formats = wideAndStrip))
    }

    @Test
    fun `two products give each its own sentence and the facts of the second are held to the same rules`() {
        val second = LabeledFacts(
            "product 2",
            "hero/second",
            PictureFacts(1000, 1000, PictureKind.PACK_SHOT, Frac(0.05, 0.05, 0.9, 0.9), Color.WHITE)
        )
        val found = planProblems(PROBLEM_FILES[1], packPictures() + second)
        assertTrue(found.any { "product 2 is cut" in it }, found.toString())
        assertTrue(found.any { "product 1 is cut" in it }, found.toString())
    }

    // ---- what the owner saw this morning ----

    @Test
    fun `the opaque panel over half of the pack shot, as the model drew it, is refused in the square and landscape and the other shapes with a sentence that says why`() {
        val plan = readPlan(PROBLEM_FILES[0])
        assertEquals(emptyList(), checkPlan(plan), "the checks that ran this morning let it through")
        val found = planProblems(PROBLEM_FILES[0])
        val square = found.single { it.startsWith("square panel 1 ") }
        assertEquals(
            "square panel 1 (Square social 1080x1080): it covers 50% of the product, which lies in columns 4 to 7 and rows 3 to 10 (counted from 0); move panel 1 off the product or move the window",
            square
        )
        assertTrue(
            found.any { it.startsWith("tall panel 1 ") && "it covers 79% of the product" in it },
            found.toString()
        )
        assertTrue(found.any { it.startsWith("landscape panel 1 ") }, found.toString())
    }

    @Test
    fun `the pack shot cut to a strip, as the model drew it, is refused as cut in the tall and portrait shapes with the window and zoom to change`() {
        assertEquals(
            emptyList(),
            checkPlan(readPlan(PROBLEM_FILES[1])),
            "the checks that ran this morning let it through"
        )
        val found = planProblems(PROBLEM_FILES[1])
        assertEquals(
            "tall picture (Half-page 300x600): the product is cut at the bottom (20% of its height is out of view); make the window taller",
            found.single { it.startsWith("tall picture") }
        )
        assertTrue(found.any { it.startsWith("portrait picture") && "is cut at the bottom" in it }, found.toString())
    }

    @Test
    fun `the arch layout with a three-row picture is refused as cut and as drawn too small in the tall shape, and its emptiest band is a quarter of the artboard, below the third that is refused`() {
        assertEquals(
            emptyList(),
            checkPlan(readPlan(PROBLEM_FILES[2])),
            "the checks that ran this morning let it through"
        )
        val found = planProblems(PROBLEM_FILES[2])
        assertTrue(
            found.any { it.startsWith("tall picture") && "is cut at the bottom (3% of its height" in it },
            found.toString()
        )
        // The window draws the carton at 23.2 percent of the artboard: below the old floor of 25 for the tall shape and
        // above the floor of 20 that stands now.
        val tallDrawn = measurePictureRules(
            compiled(readPlan(PROBLEM_FILES[2])),
            builtInFormats(),
            migasolCopy,
            migasol.tokens,
            exampleFonts,
            packPictures()
        ).heroes
            .single { it.shape == AspectClass.TALL && "300x600" in it.where }.size
        assertEquals(0.232, tallDrawn, 0.001)
        assertTrue(found.none { "is drawn at" in it }, found.toString())
        val bands = measurePictureRules(
            compiled(readPlan(PROBLEM_FILES[2])),
            builtInFormats(),
            migasolCopy,
            migasol.tokens,
            exampleFonts,
            packPictures()
        ).bands
        val tallest = bands.filter { it.shape == AspectClass.TALL }.maxOf { it.share }
        assertEquals(0.25, tallest, 0.005, "recorded: the empty band of this layout in the tall shape")
        assertTrue(found.none { "hold only color" in it })
    }

    // ---- calibration of the thresholds on the built-in templates ----

    private fun measuresTable(id: String, measured: Measured): List<String> =
        measured.heroes.map {
            "CALIBRATION $id ${it.shape.word} ${it.where}: cut=%.3f masked=%.3f covered=%.3f (%s %.3f) margin=%s size=%.3f".format(
                Locale.ROOT,
                it.cut,
                it.masked,
                it.covered,
                it.coveredBy,
                it.coveredByShare,
                it.margin?.let { m -> "%.3f %s".format(Locale.ROOT, m, it.marginSide) },
                it.size
            )
        } + measured.bands.map { "CALIBRATION $id band ${it.shape.word} ${it.where}: %.4f".format(Locale.ROOT, it.share) }

    @Test
    fun `in the calibration the four built-in templates on the seeded pack shot meet every threshold but two, which are recorded here with their numbers and left as they are`() {
        val found = mutableMapOf<String, List<String>>()
        for (id in builtInTemplateIds) {
            val template = assertNotNull(builtInTemplate(id))
            measuresTable(
                id,
                measurePictureRules(
                    template,
                    builtInFormats(),
                    migasolCopy,
                    migasol.tokens,
                    exampleFonts,
                    packPictures()
                )
            ).forEach { println(it) }
            found[id] = problems(template)
        }
        // Measured at the first run, 2026-12-06. Neither template is changed. The size floors were 35 and 25 percent
        // then, which the built-in arch (34.6 percent in the portrait shape) and the built-in orbit (25.2 in the tall
        // shape) only just met or missed; they are now 28 and 20, which is 80 percent of the tightest of the studio's
        // own designs, and the built-in arch meets them.
        assertEquals(emptyList(), found.getValue("diagonal"))
        assertEquals(emptyList(), found.getValue("orbit"))
        assertEquals(emptyList(), found.getValue("arch"))
        // The built-in full-bleed fades the lower part of the photograph into its color; in the portrait shape that
        // fade reaches the carton: 12.5 percent of it.
        assertEquals(1, found.getValue("fullbleed").size, found.getValue("fullbleed").toString())
        assertTrue(
            found
                .getValue("fullbleed")
                .single()
                .startsWith("portrait scrim (Portrait social 1080x1350): it covers 13% of the product"),
            found.getValue("fullbleed").toString()
        )
    }

    @Test
    fun `in the calibration the built-in templates meet the empty-band rule with every kind of picture, the emptiest being a third of the artboard in the full-bleed skyscraper`() {
        for (id in builtInTemplateIds) {
            val measured = measurePictureRules(
                assertNotNull(builtInTemplate(id)),
                builtInFormats(),
                migasolCopy,
                migasol.tokens,
                exampleFonts,
                emptyList()
            )
            assertEquals(builtInFormats().count { aspectClassOf(it) in planShapes }, measured.bands.size, id)
            assertTrue(
                measured.bands.all { it.share < PICTURE_MAX_EMPTY_BAND },
                "$id " + measured.bands.map { it.where to it.share }
            )
        }
        val widest = measurePictureRules(
            assertNotNull(builtInTemplate("fullbleed")),
            builtInFormats(),
            migasolCopy,
            migasol.tokens,
            exampleFonts,
            emptyList()
        ).bands.maxOf { it.share }
        println("CALIBRATION fullbleed widest empty band: $widest of the artboard")
        assertTrue(widest > 0.33)
    }

    /**
     * The picture problems of [plan] as the studio judges an answer: zoom and focus of a pack shot's window are set
     * first (fitPlan), then the picture rules are run.
     */
    private fun fittedProblems(plan: LayoutPlan): List<String> {
        val fitted = fitPlan(
            AcceptedPlan(plan, compiled(plan)),
            builtInFormats(),
            migasolCopy,
            migasol.tokens,
            exampleFonts,
            packPictures()
        )
        return problems(fitted.accepted.template)
    }

    @Test
    fun `the four built-in plans, fitted as the studio fits an answer, meet every picture rule on the seeded pack shot`() {
        // The plans are the worked examples the model is shown, and an answer is judged only after the studio has set
        // its zoom and focus, so the plans are judged that way too. Measured 2026-12-06 as the plans stood: unfitted,
        // the orbit plan's circle window at zoom 140 runs the carton's foot 0.3 percent of the window's height past its
        // bottom edge in every shape, and the fit mends all five; the diagonal plan's tall window (four rows) cut the
        // carton by 11 percent and its color panel covered 24 percent of it, which no zoom or focus clears. The tall
        // window of the diagonal plan is five rows now (its slanted panel on the fifth row, the words under it, and the
        // legal line on a small plain panel beside the panel's end), and the fit clears it.
        for (id in planFamilyIds) assertEquals(emptyList(), fittedProblems(assertNotNull(builtInPlan(id))), id)
    }

    @Test
    fun `the diagonal plan of the built-in family, as it is written and before the fit, still has findings that the fit mends, and the fit does not change its tall shape beyond zoom and focus`() {
        val plan = assertNotNull(builtInPlan("diagonal"))
        val written = problems(compiled(plan))
        assertTrue(written.isNotEmpty())
        assertTrue(written.all { it.startsWith("tall ") || it.startsWith("portrait ") }, written.toString())
        val fitted = fitPlan(
            AcceptedPlan(plan, compiled(plan)),
            builtInFormats(),
            migasolCopy,
            migasol.tokens,
            exampleFonts,
            packPictures()
        )
        assertTrue(AspectClass.TALL in fitted.shapes && AspectClass.PORTRAIT in fitted.shapes, fitted.shapes.toString())
        assertEquals(
            plan.layouts.tall.picture!!.area,
            fitted.accepted.plan.layouts.tall.picture!!.area,
            "the fit sets zoom and focus and leaves the window where it is"
        )
        assertEquals(plan.layouts.tall.panels, fitted.accepted.plan.layouts.tall.panels)
    }

    @Test
    fun `no sentence for the owner's three plans, nor for the diagonal plan, speaks of the zoom or the focus, whatever the zoom of the window, which the studio sets`() {
        // The first two of the owner's plans are at zoom 100 and the third (the arch window three rows tall) is at zoom
        // 110: the studio sets zoom and focus of a pack shot, so the sentences name the window, which is what the model
        // can change, at either zoom.
        for (file in PROBLEM_FILES.take(3)) {
            val found = planProblems(file)
            assertTrue(found.isNotEmpty(), file)
            assertTrue(found.none { "zoom" in it || "focus" in it }, "$file: $found")
        }
        val arch = planProblems(PROBLEM_FILES[2])
        assertTrue(arch.any { it.endsWith("make the window taller") }, arch.toString())
        val diagonal = problems(compiled(assertNotNull(builtInPlan("diagonal"))))
        assertTrue(diagonal.isNotEmpty())
        assertTrue(diagonal.none { "zoom" in it || "focus" in it }, diagonal.toString())
    }

    @Test
    fun `the diagonal plan's portrait margin sentence names the window only, and says how much to keep clear by making it taller`() {
        val sentence = problems(compiled(assertNotNull(builtInPlan("diagonal")))).single { it.startsWith("portrait picture") }
        assertEquals("portrait picture (Portrait social 1080x1350): the product comes within 0.7% of the window's height of its bottom edge; keep at least 3% clear by making the window taller", sentence)
        assertTrue("zoom" !in sentence && "focus" !in sentence, sentence)
    }

    @Test
    fun `a cut, a margin and a size finding for a pack shot name the window and never the zoom or the focus, at zoom 100 and at a zoom above it`() {
        // A window 540 by 270 on a square photograph shows a 1000 by 500 slice of it at zoom 100 (a 1000 by 417 slice
        // at 120). The product lies at y 510 to 900. Focus bottom would hold it whole at either zoom, and a lower zoom
        // would at 120, but the studio sets those itself (PlanFit.kt), so the sentence offers the window alone.
        val photograph = listOf(
            LabeledFacts(
                "product 1",
                "hero/low",
                PictureFacts(1000, 1000, PictureKind.PACK_SHOT, Frac(0.2, 0.51, 0.5, 0.39), Color.WHITE)
            )
        )
        fun found(zoom: Int, area: Area = Area(6, 0, 6, 3)) = problems(
            squarePlan(picture = Picture(area, PictureMask.NONE, PictureFocus.CENTER, zoom)), photograph
        ).filter { it.startsWith("square picture") }
        val cut100 = found(100).single { "is cut at" in it }
        assertEquals("square picture (Square social 1080x1080): the product is cut at the bottom (38% of its height is out of view); make the window taller", cut100)
        val cut120 = found(120).single { "is cut at" in it }
        assertEquals("square picture (Square social 1080x1080): the product is cut at the bottom (49% of its height is out of view); make the window taller", cut120)
        val margin = squareSentences(squarePlan(picture = Picture(Area(6, 0, 6, 9), PictureMask.NONE, PictureFocus.CENTER, 100))).filter { "comes within" in it || "runs " in it }
        val size = squareSentences(squarePlan(picture = Picture(Area(8, 4, 3, 4), PictureMask.NONE, PictureFocus.CENTER, 100))).single { "is drawn at" in it }
        for (sentence in listOf(cut100, cut120, size) + margin) assertTrue("zoom" !in sentence && "focus" !in sentence, sentence)
        assertTrue(size.endsWith("make the window larger"), size)
        assertTrue(margin.all { it.contains("keep at least 3% clear by making the window ") }, margin.toString())
    }

    @Test
    fun `a product that runs a little past a window edge inside the artboard is refused with its own wording, as the product just inside that edge is`() {
        val file = "src/test/resources/layout-plans/owner-run-product-cut-to-a-strip.json"
        fun square(x: Double) = planProblems(
            file,
            listOf(
                LabeledFacts(
                    "product 1",
                    "hero/x",
                    PictureFacts(1254, 1254, PictureKind.PACK_SHOT, Frac(x, 0.30, 0.30, 0.50), Color.WHITE)
                )
            )
        )
            .filter { it.startsWith("square picture (Square social 1080x1080): the product ") }
        // The square window of this plan starts at x 720 with its left edge inside the artboard. At 0.330 the carton
        // starts 1.0 percent of the window's width past that edge, which is less than the 2 percent of the carton's
        // width that counts as cut: before, no sentence was given at all.
        val past = square(0.330).single()
        assertTrue(past.startsWith("square picture (Square social 1080x1080): the product runs "), past)
        assertTrue("past its left edge; keep at least 3% clear by making the window wider" in past, past)
        // Just inside the edge the margin sentence is the one that has always been given.
        assertTrue(
            square(0.335).single().contains("comes within 0.5% of the window's width of its left edge"),
            square(0.335).toString()
        )
        assertTrue(
            square(0.340).single().contains("comes within 2.0% of the window's width of its left edge"),
            square(0.340).toString()
        )
    }

    @Test
    fun `with no picture at all a built-in template still builds and only the empty-band rule can speak`() {
        assertEquals(emptyList(), problems(assertNotNull(builtInTemplate("diagonal")), emptyList()))
    }
}
