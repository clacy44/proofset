package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.mergeRebuild
import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.layout.seam.closerAdmits
import io.github.clacy44.creative.pipeline.template.layout.seam.closerDecide
import io.github.clacy44.creative.pipeline.template.layout.seam.closerStands
import io.github.clacy44.creative.pipeline.template.layout.seam.subjectBox
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.fill.campaignMeterWith
import io.github.clacy44.creative.pipeline.template.plan.fit.fitLawWords
import io.github.clacy44.creative.pipeline.template.plan.fit.fitPlan
import io.github.clacy44.creative.pipeline.template.plan.fit.lawWordsMeter
import io.github.clacy44.creative.pipeline.template.plan.fit.paddedScenes
import io.github.clacy44.creative.pipeline.template.plan.fit.storyCropAt
import io.github.clacy44.creative.pipeline.template.plan.fit.strideon
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowsOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measureHero
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.hypot
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val strideonBrand = galleryBrands.first { it.id == "strideon" }

private val storyNames = listOf("live-strideon-diagonal-surge", "live-strideon-full-trail-poster", "live-strideon-crisp-trail-split")

private fun storyPlanOf(name: String): LayoutPlan = assertIs<PlanResult.Ok<LayoutPlan>>(
    decodePlan(Files.readString(Path.of("src/test/resources/layout-live/$name.json")), PlanForm.STORED)
).value

/** The plans of the story closer's designs as the studio's pipeline leaves them (the story's law has chosen the rows, the crop and the logo), made once for the class. */
private val storyFits: Map<String, AcceptedPlan> by lazy {
    val formats = builtInFormats()
    val first = strideonBrand.productIds.first()
    val subject = strideon.first().facts.heroSubject()
    val content = strideonBrand.content(first, "en").copy(heroSubject = subject)
    val copy = strideonBrand.locales.associateWith { strideonBrand.content(first, it).copy(heroSubject = subject) }
    val meter = lawWordsMeter(formats, copy, strideonBrand.tokens, exampleFonts, strideon)

    storyNames.associateWith { name ->
        val corrected = mendPlan(storyPlanOf(name))
        val compiled = assertIs<PlanResult.Ok<Template>>(compilePlan(corrected.plan, "story-closer-$name")).value
        val filled = fitLawWords(AcceptedPlan(corrected.plan, compiled), meter)

        fitPlan(filled.accepted, formats, content, strideonBrand.tokens, exampleFonts, strideon).accepted
    }
}

/**
 * The closer in the story of a design whose picture is one photograph with a located product. It acts at the story's real frame only, keeps the product's drawn box inside the band air (the plate's edge floor from the line of
 * each band the apps cover) and the plate's gap from everything over the picture, and is measured here on the drawn documents: the product's box against the two band lines, the plate, the badge and the words.
 */
class StoryCloserTest {
    private val brand = strideonBrand
    private val story: Format = builtInFormats().first { it.id == "story" }
    private val names = storyNames
    private val wordSlots = setOf("eyebrow", "headline", "subheadline", "cta", "legal")

    private fun templateOf(name: String): Template = storyFits.getValue(name).template

    private fun contentOf(index: Int): CreativeContent =
        brand.content(brand.productIds[index], "en").copy(heroSubject = strideon[index].facts.heroSubject())

    private fun build(template: Template, content: CreativeContent, closer: Boolean = true, counts: BuildCounts? = null): CreativeDocument =
        (buildDocumentWith(template, story, content, brand.tokens, exampleFonts, BuildOptions(productCloser = closer, counts = counts)) as BuildResult.Built).document

    private fun heroOf(document: CreativeDocument): Layer.Image = document.layers.filterIsInstance<Layer.Image>().first { it.slot == "hero" }

    private fun drawnBox(document: CreativeDocument, content: CreativeContent): Box {
        val hero = heroOf(document)

        return subjectBox(checkNotNull(content.heroSubject), Box(hero.x, hero.y, hero.width, hero.height), hero.crop)
    }

    private fun share(box: Box): Double = box.width * box.height / (story.width.toDouble() * story.height)

    private fun gap(a: Box, b: Box): Double =
        hypot(max(0.0, max(a.x - (b.x + b.width), b.x - (a.x + a.width))), max(0.0, max(a.y - (b.y + b.height), b.y - (a.y + a.height))))

    /** The least distance from the drawn product box to the plate, the badge and every line of words: what the closer keeps the plate's gap from. */
    private fun nearest(document: CreativeDocument, box: Box): Double = document.layers
        .filter { it.slot == "logo-plate" || it is Layer.Badge || it.slot in wordSlots }
        .minOf { gap(box, Box(it.x, it.y, it.width, it.height)) }

    private val head = checkNotNull(story.safeArea).top
    private val foot = story.height - checkNotNull(story.safeArea).bottom
    private val air = plateEdgeFloor(story.width.toDouble())

    @Test
    fun `the shoe of the first product is drawn plainly larger in each story, between the bands with the air, clear of the plate, the badge and the words`() {
        val content = contentOf(0)

        for (name in names) {
            val template = templateOf(name)
            val off = build(template, content, closer = false)
            val on = build(template, content)
            val before = drawnBox(off, content)
            val after = drawnBox(on, content)
            val report = "$name: share ${share(before)} -> ${share(after)}, zoom ${on.origin?.closerZoom}, top air ${after.y - head}, foot air ${foot - after.y - after.height}, nearest ${nearest(on, after)}"
            println("story closer $report")

            assertNull(off.origin?.closerZoom, "control: with the closer off the story is as the plan draws it: $report")
            assertTrue(share(before) < 0.015, "control: the shoe is a speck as the plan draws it: $report")
            assertNotNull(on.origin?.closerZoom, "the story is drawn closer: $report")
            assertTrue(share(after) > share(before) * 1.2, "the shoe is drawn at least a fifth larger: $report")
            assertTrue(share(after) >= 0.02 || name == "live-strideon-diagonal-surge", "the shoe takes at least 2 percent of the frame: $report")
            assertTrue(after.y >= head + air - 0.5 && after.y + after.height <= foot - air + 0.5, "the box keeps the band air from both band lines: $report")
            assertTrue(nearest(on, after) >= 27.0 - 0.5, "the box keeps the plate's gap from the plate, the badge and every line of words: $report")
        }
    }

    @Test
    fun `the wedge and the band of the diagonal design hold its shoe at the plate's gap, and the same shoe goes as far as the band air allows where nothing is near`() {
        val content = contentOf(0)
        val subject = checkNotNull(content.heroSubject)

        for ((name, stop) in listOf("live-strideon-diagonal-surge" to "obstacle", "live-strideon-full-trail-poster" to "edge")) {
            val template = templateOf(name)
            val off = build(template, content, closer = false)
            val window = checkNotNull(heroWindowOf(off, AspectClass.TALL, "story", layoutArtboardOf(template, story)))
            val decision = closerDecide(window, subject, heroOf(off).crop, clearanceOf(story), null, keepInOf(story))

            println("story closer stop $name: ${decision.stop} ${decision.before} -> ${decision.after}")
            assertEquals(stop, decision.stop, name)
            assertNotNull(decision.crop, name)
        }

        val template = templateOf("live-strideon-full-trail-poster")
        val off = build(template, content, closer = false)
        val window = checkNotNull(heroWindowOf(off, AspectClass.TALL, "story", layoutArtboardOf(template, story)))
        val withoutBand = closerDecide(window, subject, heroOf(off).crop, clearanceOf(story), null)

        assertTrue(share(drawnBox(off, content)) < 0.015, "control: the plan's shoe is a speck")
        assertNotEquals(withoutBand.crop, closerDecide(window, subject, heroOf(off).crop, clearanceOf(story), null, keepInOf(story)).crop, "control: without the band air the shoe is drawn into the band")
    }

    @Test
    fun `the second product is left as the plan has it, and no story is cut, covered or crossed by a line that was not`() {
        for (name in names) {
            val template = templateOf(name)

            for (index in 0..1) {
                val content = contentOf(index)
                val off = build(template, content, closer = false)
                val on = build(template, content)
                val where = "$name product ${index + 1}"
                println("story closer $where: zoom ${heroOf(off).crop.zoom} -> ${heroOf(on).crop.zoom}")

                val (was, now) = listOf(off, on).map { document ->
                    val window = checkNotNull(heroWindowOf(document, AspectClass.TALL, "story", layoutArtboardOf(template, story)))

                    measureHero(window, paddedScenes(strideon)[index], heroOf(document).crop, alone = false, sampled = true, lines = true)
                }

                assertTrue(now.cut <= was.cut + 1e-9 && now.covered <= was.covered && now.masked <= was.masked, "nothing is cut or covered that was not: $where")
                assertTrue(now.crossedBy == null || now.crossedBy == was.crossedBy, "no line across the product that was not: $where")
            }
        }

        val boot = contentOf(1)
        val template = templateOf(names.first())

        assertEquals(heroOf(build(template, boot, closer = false)).crop, heroOf(build(template, boot)).crop, "the second product is past the share and is not moved")
    }

    @Test
    fun `the readers draw the story as the builder does, and the meter's builds without the closer draw none`() {
        val content = contentOf(0)

        for (name in names) {
            val accepted = storyFits.getValue(name)
            val template = accepted.template
            val off = build(template, content, closer = false)
            val on = build(template, content)
            val windows = heroWindowsOf(
                template = template,
                shape = AspectClass.TALL,
                formats = listOf(story),
                content = content,
                tokens = brand.tokens,
                fonts = exampleFonts,
                pictures = strideon,
                ownCrop = { format -> storyCropAt(accepted, AspectClass.TALL, format) }
            )

            assertTrue(windows.isNotEmpty(), "positive control: the story is read")
            assertNotEquals(heroOf(off).crop, heroOf(on).crop, "control: the closer acted on $name")
            assertEquals(heroOf(on).crop, windows.first().drawnCrop(Crop(0.5, 0.4, 1.0)), "the picture rules draw the story as the builder does: $name")
            assertEquals(heroOf(off).crop, windows.first().plannedCrop(Crop(0.5, 0.4, 1.0)), "the law reads the plan's crop: $name")
            assertNotNull(storyCropAt(accepted, AspectClass.TALL, story), "positive control: the story has a crop of its own: $name")
            assertNull(off.origin?.closerZoom, "control: the build with no closer draws none")
        }
    }

    @Test
    fun `the words meter reads the story with no closer, where the closer is asked in every build of the story otherwise`() {
        val content = contentOf(0)

        for (name in names) {
            val template = templateOf(name)
            val metered = BuildCounts()
            val meter = campaignMeterWith(listOf(story), mapOf("en" to content), brand.tokens, exampleFonts, strideon, true, BuildOptions(counts = metered))
            val readings = meter.readStory(template)
            val asked = BuildCounts()

            build(template, content, counts = asked)

            assertTrue(readings.isNotEmpty(), "positive control: the story is read: $name")
            assertTrue(metered.builds > 0, "positive control: the meter builds the story: $name")
            assertTrue(asked.closerChecks > 0, "control: a build of the story that has the closer measures: $name")
            assertEquals(0, metered.closerChecks, "the meter's builds of the story measure no closer: $name")
        }
    }

    @Test
    fun `the closer never acts in the story's virtual frame, never at an exact photograph of a size with no safe area, and costs at most one measure a builder`() {
        val content = contentOf(0)
        val template = templateOf(names.first())
        val virtual = template.copy(story = null)
        val counts = BuildCounts()

        assertNull(build(virtual, content).origin?.closerZoom, "a design with no story of its own draws the virtual frame")
        assertNotNull(build(template, content, counts = counts).origin?.closerZoom, "control: its own story is drawn closer")
        assertTrue(counts.closerChecks <= counts.builds, "one measure at most for each builder: ${counts.closerChecks} for ${counts.builds}")

        val spec = checkNotNull(layoutSetupOf(template, story).template.layouts[AspectClass.TALL]?.hero)
        val half = builtInFormats().first { it.width == 300 && it.height == 600 }

        assertTrue(closerAdmits(BuildOptions(), template, story, spec, content), "control: the story's frame is admitted")
        assertTrue(!closerAdmits(BuildOptions(), template, half, spec.copy(exact = true), content), "an exact photograph at a size with no safe area is not")
        assertTrue(!closerAdmits(BuildOptions(), template.copy(story = null), story, spec, content), "a safe area without a story is not")
    }

    @Test
    fun `the story's crop is carried by the finish, kept by a rebuild for new words while it stands, and the finished story is the judged one`() {
        val content = contentOf(0)

        for (name in names) {
            val template = templateOf(name)
            val off = build(template, content, closer = false)
            val on = build(template, content)
            val judged = checkNotNull(closerDrawn(on))
            val finished = (buildDocumentFinished(template, story, content, brand.tokens, exampleFonts) as BuildResult.Built).document

            assertEquals(heroOf(on).crop, heroOf(finished).crop, "the finish draws the judged crop: $name")
            assertEquals(BuildResult.Built(on), closerCarried(template, story, content, BuildResult.Built(off), judged, null), "the judged crop is carried to the build with no closer: $name")

            val plain = heroOf(off).crop
            val own = Crop(judged.focusX, judged.focusY, judged.zoom - 0.05)
            val saved = on.copy(layers = on.layers.map { if (it is Layer.Image && it.slot == "hero") it.copy(crop = own) else it })
            val reworded = content.copy(headline = content.headline + " on every trail")
            val fresh = (buildDocumentFinishedWith(template, story, reworded, brand.tokens, exampleFonts, BuildOptions().withoutCloser()) as BuildResult.Built).document
            val merged = mergeRebuild(fresh, saved)
            val window = checkNotNull(windowOf(merged, story))

            assertTrue(plain.zoom < own.zoom, "precondition: the saved crop is closer than the plan's")
            assertTrue(closerStands(window, checkNotNull(content.heroSubject), own, clearanceOf(story), null, keepInOf(story)), "precondition: the saved crop stands in the story: $name")
            assertEquals(own, heroOf(closerSettled(template, story, reworded, merged, saved)).crop, "a saved crop that stands is kept: $name")
        }
    }


    @Test
    fun `at the story the clearance is the plate's gap and the band air lies inside each band line, and at no other size`() {
        val half = builtInFormats().first { it.width == 300 && it.height == 600 }
        val keepIn = checkNotNull(keepInOf(story))

        assertEquals(27.0, clearanceOf(story), 1e-9)
        assertEquals(head + air, keepIn.y, 1e-9)
        assertEquals(foot - air, keepIn.y + keepIn.height, 1e-9)
        assertEquals(0.0, keepIn.x, 1e-9)
        assertEquals(story.width.toDouble(), keepIn.width, 1e-9)
        assertEquals(CLEARANCE * 300, clearanceOf(half), 1e-9, "control: a size with no band keeps the clearance it kept")
        assertNull(keepInOf(half), "control: and has no band air")
    }

}
