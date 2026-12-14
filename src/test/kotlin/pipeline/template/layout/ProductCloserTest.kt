package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.document.style.Stroke
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.HeroSubject
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.layout.seam.CLOSER_EDGE_SHARE
import io.github.clacy44.creative.pipeline.template.layout.seam.CLOSER_MAX_ZOOM
import io.github.clacy44.creative.pipeline.template.layout.seam.HERO_MIN_SOURCE_PER_DRAWN
import io.github.clacy44.creative.pipeline.template.layout.seam.HERO_TARGET_AREA
import io.github.clacy44.creative.pipeline.template.layout.seam.closerAdmits
import io.github.clacy44.creative.pipeline.template.layout.seam.closerCarries
import io.github.clacy44.creative.pipeline.template.layout.seam.closerCrop
import io.github.clacy44.creative.pipeline.template.layout.seam.closerDecide
import io.github.clacy44.creative.pipeline.template.layout.seam.closerStands
import io.github.clacy44.creative.pipeline.template.layout.seam.subjectBox
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.fit.paddedScenes
import io.github.clacy44.creative.pipeline.template.plan.fit.strideon
import io.github.clacy44.creative.pipeline.template.plan.fit.veilLab
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.HeroWindow
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Kind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.lineOutline
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measureHero
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.outlineOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureFindings
import java.awt.geom.Rectangle2D
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

private val defaultsWrittenJson = Json { encodeDefaults = true }

/**
 * A window whose located product takes under 15 percent of its area is drawn closer on the product as the last step of the build, once everything over the picture is final ([closerCrop]): the least zoom, in the
 * fit's steps from the template's own and up to 4.0, at which the located box takes that share, or the last step that is valid. A step is valid while the padded box lies inside the window's view, the box keeps a tenth of the
 * window's shorter side from every edge, nothing that lies over the picture is met, and no drawn pixel covers fewer than three quarters of a source pixel; each is shown to stop the zoom, on a window that is
 * made for it and in a design. A window that lies under words, one whose product already takes the share, a story whose photograph does not show the product whole (the closer is asked there and stops), a design with no story
 * of its own (its story is drawn in the virtual frame, which never has a closer), a pack shot, a photograph with no located product and a cut-out are drawn as the template has them.
 * The plan is a live design of a trail shoe's photograph (the shoe is a tenth of its width), whose campaign has a second scene with a product 47 percent of its width.
 */
class ProductCloserTest {
    private val brand = galleryBrands.first { it.id == "strideon" }
    private val formats = builtInFormats()
    private val plan: LayoutPlan = planOf("live-strideon-diagonal-surge")
    private val template: Template = templateOf(plan, "product-closer")

    private fun planOf(name: String): LayoutPlan = assertIs<PlanResult.Ok<LayoutPlan>>(
        decodePlan(Files.readString(Path.of("src/test/resources/layout-live/$name.json")), PlanForm.STORED)
    ).value

    private fun templateOf(plan: LayoutPlan, id: String): Template = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, id)).value

    private fun format(width: Int, height: Int): Format = formats.first { it.width == width && it.height == height }

    private fun contentOf(index: Int): CreativeContent =
        brand.content(brand.productIds[index], "en").copy(heroSubject = strideon[index].facts.heroSubject())

    private fun heroOf(document: CreativeDocument): Layer.Image = document.layers.filterIsInstance<Layer.Image>().first { it.slot == "hero" }

    private fun build(format: Format, content: CreativeContent, closer: Boolean = true, counts: BuildCounts? = null, using: Template = template): CreativeDocument =
        (buildDocumentWith(using, format, content, brand.tokens, exampleFonts, BuildOptions(productCloser = closer, counts = counts)) as BuildResult.Built).document

    private fun windowOf(document: CreativeDocument): Box = heroOf(document).let { Box(it.x, it.y, it.width, it.height) }

    private fun drawnOf(document: CreativeDocument, subject: HeroSubject): Box = subjectBox(subject, windowOf(document), heroOf(document).crop)

    private fun areaOf(document: CreativeDocument, subject: HeroSubject): Double {
        val window = windowOf(document)
        val drawn = drawnOf(document, subject)

        return drawn.width * drawn.height / (window.width * window.height)
    }

    private fun zoomOf(document: CreativeDocument): Double = heroOf(document).crop.zoom

    private fun edgeKept(document: CreativeDocument, subject: HeroSubject): Double {
        val window = windowOf(document)
        val drawn = drawnOf(document, subject)

        return minOf(drawn.x - window.x, drawn.y - window.y, window.x + window.width - drawn.x - drawn.width, window.y + window.height - drawn.y - drawn.height) / min(window.width, window.height)
    }

    private fun sourcePerDrawn(document: CreativeDocument, subject: HeroSubject): Double = subject.w * subject.width / drawnOf(document, subject).width

    /** The window of [document] as the picture rules read it. */
    private fun readOf(document: CreativeDocument, format: Format, using: Template = template): HeroWindow =
        checkNotNull(heroWindowOf(document, layoutClassOf(using, format), "${format.width}x${format.height}", layoutArtboardOf(using, format)))

    /** Why [closerCrop] stopped, asked of the window of the build with no closer. */
    private fun decisionAt(format: Format, content: CreativeContent, using: Template = template) = build(format, content, closer = false, using = using).let { own ->
        closerDecide(readOf(own, format, using), checkNotNull(content.heroSubject), heroOf(own).crop, CLEARANCE * min(format.width, format.height), null)
    }

    @Test
    fun `T1 a small located product is drawn closer to the area target at build, whole, and the pure function gives the crop the builder drew`() {
        val subject = checkNotNull(contentOf(0).heroSubject)

        for (size in listOf(format(300, 600) to "half page", format(160, 600) to "wide skyscraper", format(300, 250) to "medium rectangle")) {
            val own = build(size.first, contentOf(0), closer = false)
            val closer = build(size.first, contentOf(0))
            val decision = decisionAt(size.first, contentOf(0))
            val report = "${size.second}: share ${areaOf(own, subject)} -> ${areaOf(closer, subject)} at zoom ${zoomOf(closer)}, stop ${decision.stop}"
            println("closer report $report")

            assertTrue(areaOf(own, subject) < 0.05, "control: the shoe is small as the template has it: $report")
            assertTrue(zoomOf(closer) > zoomOf(own), "the window is drawn closer: $report")
            assertTrue(areaOf(closer, subject) >= 0.12 || decision.stop in setOf("edge", "pixels", "obstacle", "view", "ceiling"), "it takes 12 to 15 percent of its window, or a guard stopped it: $report")
            assertEquals(heroOf(closer).crop, decision.crop, "the pure function gives the crop the builder drew: $report")
            assertTrue(edgeKept(closer, subject) >= CLOSER_EDGE_SHARE - 1e-6 && sourcePerDrawn(closer, subject) >= HERO_MIN_SOURCE_PER_DRAWN, "off the edge and sharp: $report")
            assertEquals(closer.origin?.closerZoom, zoomOf(closer), "the origin tells the zoom")

            val measure = measureHero(readOf(closer, size.first), paddedScenes(strideon)[0], heroOf(closer).crop, alone = true, sampled = true, lines = true)
            assertTrue(measure.cut <= 1e-9 && measure.covered == 0.0 && measure.masked == 0.0 && measure.crossedBy == null, "whole, uncovered, with no line across it: $report")
        }
    }

    @Test
    fun `T2 the round-one cap is gone, a wide product keeps its own zoom, and the plan's one zoom would have held the small one under it`() {
        val wide = format(160, 600)
        val small = checkNotNull(contentOf(0).heroSubject)
        val first = build(wide, contentOf(0))
        val second = build(wide, contentOf(1))
        val firstOwn = build(wide, contentOf(0), closer = false)
        val secondOwn = build(wide, contentOf(1), closer = false)

        println("closer zoom: product 1 zoom ${zoomOf(firstOwn)} -> ${zoomOf(first)}, product 2 zoom ${zoomOf(secondOwn)} -> ${zoomOf(second)}")
        assertTrue(zoomOf(first) >= 1.5, "the shoe is drawn at zoom ${zoomOf(first)}")
        assertEquals(heroOf(secondOwn).crop, heroOf(second).crop, "product 2's crop equals its crop with the closer off")
        assertTrue(zoomOf(firstOwn) <= zoomOf(secondOwn) + 1e-9 && zoomOf(firstOwn) < 1.5, "control: with the closer off the shoe's zoom is the one product 2 allows: ${zoomOf(firstOwn)} and ${zoomOf(secondOwn)}")
        assertTrue(edgeKept(first, small) >= CLOSER_EDGE_SHARE - 1e-6, "the shoe stands whole and clear of the edge")
    }

    @Test
    fun `T3 the logo's plate is never met, no cover at the wide skyscraper or the half page, and the zoom that ignores what lies over the picture would meet it`() {
        for (name in listOf("live-strideon-crisp-trail-split", "live-strideon-full-trail-poster", "live-strideon-diagonal-surge")) {
            val using = templateOf(planOf(name), "closer-$name")

            for (size in listOf(format(160, 600), format(300, 600), format(120, 600))) {
                val findings = pictureFindings(using, listOf(size), contentOf(0), brand.tokens, exampleFonts, strideon)
                assertTrue(findings.none { it.kind == Kind.COVER || it.kind == Kind.LINE || it.kind == Kind.CUT }, "$name ${size.width}x${size.height}: ${findings.map { it.sentence }}")
            }
        }

        // The positive control: at the wide skyscraper the zoom that reaches the share with nothing in the way would put the padded box on what lies over the picture (the plate of the logo, in some plan).
        val wide = format(160, 600)
        val subject = checkNotNull(contentOf(0).heroSubject)
        val met = listOf("live-strideon-crisp-trail-split", "live-strideon-full-trail-poster", "live-strideon-diagonal-surge").map { name ->
            val using = templateOf(planOf(name), "closer-ctl-$name")
            val own = build(wide, contentOf(0), closer = false, using = using)
            val window = readOf(own, wide, using)
            val plain = heroOf(own).crop
            val ignoring = generateSequence(plain.zoom) { it + 0.05 }.map { Crop(plain.focusX, plain.focusY, it) }.first {
                val drawn = subjectBox(subject, window.window, it)
                drawn.width * drawn.height / (window.window.width * window.window.height) >= HERO_TARGET_AREA
            }
            val box = subjectBox(subject, window.window, ignoring)
            val padded = Rectangle2D.Double(box.x - 0.03 * box.width, box.y - 0.03 * box.height, box.width * 1.06, box.height * 1.06)
            val names = window.over.filter { outlineOf(it).intersects(padded) }.map { it.slot } + window.lines.filter { lineOutline(it).intersects(padded) }.map { it.slot }
            println("closer window: $name over=${window.over.map { it.slot }} lines=${window.lines.map { it.slot }} ignoring zoom=${ignoring.zoom} meets=$names")
            names
        }

        assertTrue(met.any { "logo-plate" in it }, "positive control: the zoom that ignores what lies over the picture puts the product on the plate of the logo: $met")
    }

    /** What the finish asked for at one size: its first build, every build it tried after it, and the document it kept. */
    private class FinishTrace(val first: BuildResult, val trials: List<BuildResult>, val finished: BuildResult)

    private fun imagesOf(result: BuildResult): List<Layer.Image> = (result as BuildResult.Built).document.layers.filterIsInstance<Layer.Image>()

    /** The finish of [using] at [size] with every trial building as it did before the trials carried the judged crop: each trial draws its own, so the pictures a trial draws are counted. */
    private fun finishTraced(using: Template, size: Format, content: CreativeContent): FinishTrace {
        val seen = mutableListOf<BuildResult>()
        val build = { asked: BuildOptions -> tiltDecided(using, size, content, brand.tokens, exampleFonts, asked).also { seen += it } }
        val context = RenderContext(brand.tokens, exampleFonts, { null }, Locale.forLanguageTag(content.locale))
        val options = BuildOptions()
        val first = build(options)
        val finished = finishDecided(using, first, options, content, size, context, build)

        return FinishTrace(first, seen.drop(1), finished)
    }

    @Test
    fun `the finish draws the crop the judges read, and a trial that moves the plate keeps the finish it would have kept without the closer`() {
        var asked = 0
        var moved = 0
        var differing = 0
        var regained = 0
        var cases = 0

        for (name in listOf("live-strideon-crisp-trail-split", "live-strideon-full-trail-poster", "live-strideon-diagonal-surge")) {
            val using = templateOf(planOf(name), "closer-finish-$name")

            for (size in listOf(format(160, 600), format(300, 600), format(120, 600), format(300, 250))) {
                for (index in 0..1) {
                    val content = contentOf(index)
                    val where = "$name ${size.width}x${size.height} product ${index + 1}"
                    val judged = build(size, content, using = using)
                    val finished = (buildDocumentFinished(using, size, content, brand.tokens, exampleFonts) as BuildResult.Built).document
                    val off = (buildDocumentFinishedWith(using, size, content, brand.tokens, exampleFonts, BuildOptions(productCloser = false)) as BuildResult.Built).document
                    val traced = finishTraced(using, size, content)
                    val trialsMoved = traced.trials.count { imagesOf(it) != imagesOf(traced.first) }
                    val offCrop = heroOf(off).crop
                    val reset = finished.layers.map { if (it is Layer.Image && it.slot == "hero") it.copy(crop = offCrop) else it }
                    cases++
                    asked += traced.trials.size
                    moved += trialsMoved

                    if (reset != off.layers)
                        differing++

                    if (finished != (traced.finished as BuildResult.Built).document)
                        regained++

                    println("CLOSER-FINISH $where trials=${traced.trials.size} picture-moved=$trialsMoved")
                    // A skyscraper's window the finish draws deeper is fitted to the product again, so its crop is the finish's own and must stand on the finished layers; every other crop is the judged one.
                    val deeper = (finished.photographFoot() ?: 0.0) > (judged.photographFoot() ?: 0.0) + 0.5

                    if (deeper)
                        assertEquals(heroOf(judged).crop.zoom > 1.0, heroOf(finished).crop.zoom > 1.0, "a window drawn deeper keeps the closer where the judges read it: $where")
                    else
                        assertEquals(heroOf(judged).crop, heroOf(finished).crop, "the crop the judges read is the crop drawn: $where")

                    if (closerDrawn(judged) != null) {
                        val window = checkNotNull(windowOf(finished, size))
                        assertTrue(closerStands(window, checkNotNull(content.heroSubject), heroOf(finished).crop, clearanceOf(size), null), "the drawn crop stands on the finished layers: $where")
                    }
                }
            }
        }

        println("CLOSER-FINISH-TOTAL cases=$cases trials=$asked picture-moved=$moved differs-from-closer-off=$differing finish-regained=$regained")
        assertTrue(moved > 0, "control: a trial that draws a crop of its own is found in the corpus")
        assertTrue(regained > 0, "a finish that the trials' own crops refused is kept now")
    }

    @Test
    fun `a crop decided beside a nearer obstacle is carried where it stands clear, and is not carried where it would touch the clearance`() {
        val beside = synthetic(over = listOf(slab(260.0, 0.0, 140.0, 400.0)))
        val decided = closerDecide(beside, small(), Crop(), 8.0, null)
        val judged = checkNotNull(decided.crop)
        val farther = synthetic(over = listOf(slab(275.0, 0.0, 140.0, 400.0)))
        val counts = BuildCounts()

        assertEquals("obstacle", decided.stop)
        assertTrue(closerDecide(farther, small(), Crop(), 8.0, null).crop != judged, "control: the closer decides again against the farther slab and draws another crop")
        assertTrue(closerCarries(farther, small(), Crop(), judged, 8.0, null), "the judged crop is carried where it stands clear")
        assertTrue(closerStands(beside, small(), judged, 8.0, counts))
        assertEquals(1, counts.closerChecks, "one sampled measure")

        val drawn = subjectBox(small(), beside.window, judged)
        val paddedRight = drawn.x + drawn.width * 1.03
        val touching = synthetic(over = listOf(slab(paddedRight + 8.0 - 2.0, 0.0, 140.0, 400.0)))

        assertTrue(!closerCarries(touching, small(), Crop(), judged, 8.0, null), "a slab inside the clearance of the padded box refuses the crop")
        assertTrue(!closerCarries(farther, small(), Crop(), Crop(), 8.0, null), "a crop no closer than the template's is not carried")
        assertTrue(!closerCarries(synthetic(over = listOf(words(10.0, 10.0))), small(), Crop(), judged, 8.0, null), "a window under words is never drawn closer")
    }

    @Test
    fun `the judged crop carried to the build with no closer is the build with the closer`() {
        for (size in listOf(format(300, 600), format(160, 600))) {
            val content = contentOf(0)
            val judged = build(size, content)
            val off = build(size, content, closer = false)
            val crop = checkNotNull(closerDrawn(judged))
            val unchanged = BuildResult.Built(off)

            assertEquals(BuildResult.Built(judged), closerCarried(template, size, content, unchanged, crop, null), "${size.width}x${size.height}")
            assertEquals(
                unchanged,
                closerCarried(template, size, content, unchanged, Crop(crop.focusX, crop.focusY, CLOSER_MAX_ZOOM), null),
                "control: a crop that does not stand is not carried at ${size.width}x${size.height}"
            )
        }
    }

    // ---- each guard on a window made for it: 400 by 400, a product a tenth of a 2048 px photograph's width, 1 percent of the window ----

    private fun synthetic(over: List<Layer> = emptyList(), lines: List<Layer.Shape> = emptyList(), box: Box = Box(0.0, 0.0, 400.0, 400.0)): HeroWindow =
        HeroWindow(shape = AspectClass.SQUARE, where = "synthetic", window = box, artboard = box, mask = null, maskWord = null, crop = Crop(), over = over, lines = lines)

    private fun small(width: Int = 2048, x: Double = 0.45, y: Double = 0.45, w: Double = 0.1, h: Double = 0.1) = HeroSubject(width, width, x, y, w, h, scene = true)

    private fun slab(x: Double, y: Double, width: Double, height: Double) =
        Layer.Shape(id = "slab", name = "slab", slot = "panel", x = x, y = y, width = width, height = height, shape = ShapeKind.RECT, fill = Fill.Solid("#102030"))

    private fun words(x: Double, y: Double) = Layer.Text(
        id = "words", name = "words", slot = "headline", x = x, y = y, width = 80.0, height = 30.0, text = "Words", font = FontRef("Inter"), fontSize = 20.0, color = "#ffffff"
    )

    private fun areaShare(subject: HeroSubject, window: Box, crop: Crop): Double = subjectBox(subject, window, crop).let { it.width * it.height / (window.width * window.height) }

    @Test
    fun `the share stops the zoom where nothing is in the way, with one measure for the crop it chose`() {
        val window = synthetic()
        val counts = BuildCounts()
        val decision = closerDecide(window, small(), Crop(), 3.2, counts)

        assertEquals("target", decision.stop)
        assertNotNull(decision.crop)
        assertTrue(areaShare(small(), window.window, checkNotNull(decision.crop)) >= HERO_TARGET_AREA, "the box takes the share")
        assertEquals(1, counts.closerChecks, "one sampled measure")
    }

    @Test
    fun `the ceiling stops a product too small to reach the share`() {
        val decision = closerDecide(synthetic(), small(w = 0.02, h = 0.02, x = 0.49, y = 0.49), Crop(), 3.2, null)

        assertEquals("ceiling", decision.stop)
        assertEquals(CLOSER_MAX_ZOOM, checkNotNull(decision.crop).zoom, 1e-6)
        assertTrue(decision.after < HERO_TARGET_AREA)
    }

    @Test
    fun `the pixel floor stops the zoom before the share, and a photograph of 2048 px does not stop`() {
        val coarse = small(width = 512)
        val decision = closerDecide(synthetic(), coarse, Crop(), 3.2, null)
        val crop = checkNotNull(decision.crop)
        val drawn = subjectBox(coarse, Box(0.0, 0.0, 400.0, 400.0), crop)

        assertEquals("pixels", decision.stop)
        assertTrue(decision.after < HERO_TARGET_AREA && crop.zoom > 1.0)
        assertTrue(coarse.w * coarse.width / drawn.width in HERO_MIN_SOURCE_PER_DRAWN..HERO_MIN_SOURCE_PER_DRAWN * 1.05, "one drawn pixel covers ${coarse.w * coarse.width / drawn.width}")
        assertEquals("target", closerDecide(synthetic(), small(), Crop(), 3.2, null).stop, "control")
    }

    @Test
    fun `the edge share stops a flat product a tenth of the window's side from its edge`() {
        val flat = small(x = 0.3, y = 0.475, w = 0.4, h = 0.05)
        val decision = closerDecide(synthetic(), flat, Crop(), 3.2, null)
        val box = Box(0.0, 0.0, 400.0, 400.0)
        val drawn = subjectBox(flat, box, checkNotNull(decision.crop))
        val kept = minOf(drawn.x, 400 - drawn.x - drawn.width, drawn.y, 400 - drawn.y - drawn.height) / 400

        assertEquals("edge", decision.stop)
        assertTrue(decision.after < HERO_TARGET_AREA)
        assertTrue(kept >= CLOSER_EDGE_SHARE - 1e-6 && kept < CLOSER_EDGE_SHARE * 1.2, "kept $kept")
    }

    @Test
    fun `what lies over the picture stops the zoom short of it, and the same window with nothing over it reaches the share`() {
        val beside = synthetic(over = listOf(slab(260.0, 0.0, 140.0, 400.0)))
        val decision = closerDecide(beside, small(), Crop(), 8.0, null)
        val crop = checkNotNull(decision.crop)
        val drawn = subjectBox(small(), beside.window, crop)

        assertEquals("obstacle", decision.stop)
        assertTrue(decision.after < HERO_TARGET_AREA)
        assertTrue(beside.obstacles.none { it.intersects(Rectangle2D.Double(drawn.x - 0.03 * drawn.width - 8, drawn.y - 0.03 * drawn.height - 8, drawn.width * 1.06 + 16, drawn.height * 1.06 + 16)) }, "the padded box, with the clearance, does not meet the slab")
        assertEquals("target", closerDecide(synthetic(), small(), Crop(), 8.0, null).stop, "control")

        // A line drawn after the picture is in the way too.
        val line = Layer.Shape(id = "line", name = "line", slot = "outline", x = 140.0, y = 140.0, width = 120.0, height = 120.0, shape = ShapeKind.RECT, stroke = Stroke("#ffffff", 4.0))
        val lined = closerDecide(synthetic(lines = listOf(line)), small(), Crop(), 8.0, null)

        assertEquals("obstacle", lined.stop, "the stroke of a line is in the way too")
        assertNotNull(lined.crop)
        assertTrue(lined.after < HERO_TARGET_AREA)
    }

    @Test
    fun `a product already under what lies over the picture is not drawn closer`() {
        val under = synthetic(over = listOf(slab(190.0, 190.0, 40.0, 40.0)))
        val decision = closerDecide(under, small(), Crop(), 8.0, null)

        assertNull(decision.crop)
        assertEquals("unclean", decision.stop)
    }

    @Test
    fun `a window that lies under words is never drawn closer, and the same window with its words beside it is`() {
        val under = closerDecide(synthetic(over = listOf(words(10.0, 10.0))), small(), Crop(), 8.0, null)
        val beside = closerDecide(synthetic(over = listOf(words(500.0, 10.0))), small(), Crop(), 8.0, null)

        assertNull(under.crop)
        assertEquals("words", under.stop)
        assertNotNull(beside.crop, "control: words that are not over the window do not stop it")
    }

    @Test
    fun `the pure function costs at most one sampled measure a call, and a design's builders run no more with the closer than without`() {
        val counts = BuildCounts()

        for (subject in listOf(small(), small(w = 0.02, h = 0.02), small(width = 512), small(x = 0.3, y = 0.475, w = 0.4, h = 0.05))) {
            val before = counts.closerChecks
            closerCrop(synthetic(), subject, Crop(), 3.2, counts)
            assertTrue(counts.closerChecks - before <= 1, "at most one measure a call")
        }

        val sizes = formats.filter { it.safeArea == null }
        val off = BuildCounts()
        val on = BuildCounts()
        var told = 0

        for (size in sizes) {
            build(size, contentOf(0), closer = false, counts = off)
            val closer = build(size, contentOf(0), counts = on)

            if (closer.origin?.closerZoom != null)
                told++
        }

        println("CLOSER-COST sizes=${sizes.size} builds off=${off.builds} on=${on.builds} checks=${on.closerChecks} told=$told")
        assertEquals(off.builds, on.builds, "the same builders run")
        assertEquals(0, off.closerChecks, "control: no closer, no measure")
        assertTrue(on.closerChecks <= on.builds, "one measure at most for each builder: ${on.closerChecks} for ${on.builds}")
        assertTrue(told > 0, "the origin tells the zoom where the window was drawn closer")
    }

    @Test
    fun `a product that fills its window, a story that does not show it whole, a design with no story of its own, a pack shot, no located product and a window that is already full are drawn as the template has them`() {
        val big = HeroSubject(2048, 2048, 0.2, 0.2, 0.6, 0.6, scene = true)
        val half = format(300, 600)

        assertEquals(heroOf(build(half, contentOf(0).copy(heroSubject = big), closer = false)).crop, heroOf(build(half, contentOf(0).copy(heroSubject = big))).crop, "a product that fills its window")
        assertEquals(heroOf(build(half, contentOf(0).copy(heroSubject = null), closer = false)).crop, heroOf(build(half, contentOf(0).copy(heroSubject = null))).crop, "no located product")
        assertTrue(zoomOf(build(half, contentOf(0))) > zoomOf(build(half, contentOf(0), closer = false)), "control: the located scene is drawn closer")

        val pack = checkNotNull(contentOf(0).heroSubject).copy(scene = false)
        assertEquals(heroOf(build(half, contentOf(0).copy(heroSubject = pack), closer = false)).crop, heroOf(build(half, contentOf(0).copy(heroSubject = pack))).crop, "a pack shot")

        val story = formats.first { it.safeArea != null }
        val setup = layoutSetupOf(template, story)
        val spec = checkNotNull(setup.template.layouts[AspectClass.TALL]?.hero)
        val own = windowOf(build(story, contentOf(0), closer = false), story)
        val stop = closerDecide(checkNotNull(own), checkNotNull(contentOf(0).heroSubject), heroOf(build(story, contentOf(0), closer = false)).crop, clearanceOf(story), null, keepInOf(story)).stop

        assertTrue(closerAdmits(BuildOptions(), template, story, spec, contentOf(0)), "control: the closer is asked at the story's own frame")
        assertEquals("view", stop, "and it stops there: the raw plan's story does not show the product whole")
        assertEquals(heroOf(build(story, contentOf(0), closer = false)).crop, heroOf(build(story, contentOf(0))).crop, "a story that does not show it whole")
        assertNull(build(story, contentOf(0)).origin?.closerZoom)

        val virtual = template.copy(story = null)

        assertEquals(heroOf(build(story, contentOf(0), closer = false, using = virtual)).crop, heroOf(build(story, contentOf(0), using = virtual)).crop, "a design with no story of its own")
        assertNull(build(story, contentOf(0), using = virtual).origin?.closerZoom, "the virtual frame has no closer")
    }

    @Test
    fun `the scene flag is true for a located scene and false for a pack shot, and is not written when false`() {
        val located = strideon[0].facts.heroSubject()
        assertTrue(checkNotNull(located).scene)

        val pack = veilLab[1].facts.heroSubject()
        assertEquals(false, checkNotNull(pack).scene)
        assertTrue(!Json.encodeToString(HeroSubject.serializer(), pack).contains("scene"), "never written when false")
        assertTrue(defaultsWrittenJson.encodeToString(HeroSubject.serializer(), located).contains("\"scene\":true"), "written when true")
    }
}
