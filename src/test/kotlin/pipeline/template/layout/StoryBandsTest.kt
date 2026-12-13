package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.template.Anchor
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.FillSpec
import io.github.clacy44.creative.pipeline.template.ShapeSpec
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.limitCopy
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.fit.strideon
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.model.LogoSize
import io.github.clacy44.creative.pipeline.template.plan.model.PlanLogo
import io.github.clacy44.creative.pipeline.template.larkwell
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * The logo of a story, with the plate round it, and its badge: the apps cover a band at the head of the frame and one at the foot, and what stands under a band is covered by the app's
 * own chrome. In a directed story the logo with its plate and the badge stand wholly between the bands, with the floor (the larger of 4 px and 2 percent of the short side) to each
 * band's line, at every corner the logo may take, in the build every reader of the story reads.
 */
class StoryBandsTest {
    private val story = builtInFormats().first { it.id == "story" }
    private val plans = listOf("live-strideon-diagonal-surge", "live-strideon-full-trail-poster", "live-strideon-crisp-trail-split")

    /** How a story is built: as the proof and the law read it, with the room the plate lacks at the frame's edge asked for, and as the studio draws it (the finishing build, which decides that room itself). */
    private enum class Build { PLAIN, PLATE_ROOM, FINISHED }

    private fun storyOf(name: String, corner: LogoCorner, how: Build = Build.PLAIN): CreativeDocument? {
        val stored = Files.readString(Path.of("src/test/resources/layout-live/$name.json"))
        val plan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(stored, PlanForm.STORED)).value
        val tall = plan.layouts.tall
        val moved = plan.copy(layouts = plan.layouts.copy(tall = tall.copy(logo = PlanLogo(corner, tall.logo.size))))
        val template = assertIs<PlanResult.Ok<Template>>(compilePlan(moved, name)).value
        val brand = galleryBrands.first { it.id == "strideon" }
        val content = brand.content(brand.productIds.first(), brand.locales.first()).copy(heroSubject = strideon.first().facts.heroSubject())

        val built = when (how) {
            Build.PLAIN -> buildDocument(template, story, content, brand.tokens, exampleFonts)
            Build.PLATE_ROOM -> buildDocumentWith(template, story, content, brand.tokens, exampleFonts, BuildOptions(plateRoom = true))
            Build.FINISHED -> buildDocumentFinished(template, story, content, brand.tokens, exampleFonts)
        } as? BuildResult.Built ?: return null

        return built.document
    }


    @Test
    fun `a story's logo with its plate and its badge stand between the bands, with the floor to each band's line, at every corner the logo may take, in the build the proof reads, with the plate's room asked for and in the finished document`() {
        val head = checkNotNull(story.safeArea).top
        val foot = story.height - checkNotNull(story.safeArea).bottom
        val floor = max(4.0, 0.02 * min(story.width, story.height))
        var built = 0
        var plates = 0
        var badges = 0
        val faults = mutableListOf<String>()

        for (name in plans)
            for (how in Build.entries)

            for (corner in LogoCorner.entries) {
                val document = storyOf(name, corner, how) ?: continue
                built++
                val plate = document.layers.firstOrNull { it.slot == "logo-plate" }
                val logo = document.layers.first { it is Layer.Logo }
                val badge = document.layers.firstOrNull { it is Layer.Badge }

                if (plate != null)
                    plates++

                if (badge != null)
                    badges++

                for ((what, layer) in listOf("plate" to (plate ?: logo), "logo" to logo, "badge" to badge)) {
                    if (layer == null)
                        continue

                    if (layer.y < head + floor - 0.01 || layer.y + layer.height > foot - floor + 0.01)
                        faults += "$name $corner $how: the $what stands at y ${layer.y} to ${layer.y + layer.height}, outside ${head + floor} to ${foot - floor}"
                }
            }

        assertTrue(built >= 36, "positive control: $built stories are built, in each of the three builds")
        assertTrue(plates >= 18, "positive control: $plates of them have a plate")
        assertTrue(badges >= 9, "positive control: $badges of them have a badge")
        assertEquals(emptyList(), faults)
    }

    /**
     * The recorded stories never reach the logo's second band seating (the plate decided again where the band seating finally puts a logo that stood bare): over the recorded live designs, at every corner, size and build, it
     * ran in none of them, and this case does not count on it. What it checks of them is only that wherever a logo is seated again its plate lies between the bands with the floor to each line; it passes with no such story. The seating is
     * reached by the constructed story of the next case.
     */
    @Test
    fun `the plate of a recorded story's logo that the band seating seated again lies between the bands, in every story where that happens`() {
        val head = checkNotNull(story.safeArea).top
        val foot = story.height - checkNotNull(story.safeArea).bottom
        val floor = max(4.0, 0.02 * min(story.width, story.height))
        val brand = galleryBrands.first { it.id == "strideon" }
        val summerPlans = listOf("live-summer-refresh-deep-scrim-corner", "live-summer-refresh-warm-arc-script", "live-summer-refresh-angled-brush-cut", "live-summer-refresh-full-frame-tide")
        var storiesBuilt = 0
        var seatedAgain = 0
        val faults = mutableListOf<String>()

        for (name in plans + summerPlans)
            for (corner in LogoCorner.entries)
                for (size in LogoSize.entries)
                    for (plateRoom in listOf(false, true)) {
                        val stored = Files.readString(Path.of("src/test/resources/layout-live/$name.json"))
                        val plan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(stored, PlanForm.STORED)).value
                        val tall = plan.layouts.tall
                        val moved = plan.copy(layouts = plan.layouts.copy(tall = tall.copy(logo = PlanLogo(corner, size))))
                        val template = assertIs<PlanResult.Ok<Template>>(compilePlan(moved, name)).value
                        val summer = name.startsWith("live-summer")
                        val content = if (summer) larkwell.content(larkwell.products.first(), "en") else brand.content(brand.productIds.first(), brand.locales.first()).copy(heroSubject = strideon.first().facts.heroSubject())
                        val setup = layoutSetupOf(template, story)
                        val builder = LayoutBuilder(setup.template, setup.format, content, if (summer) larkwell.tokens else brand.tokens, exampleFonts, options = BuildOptions(plateRoom = plateRoom))
                        val document = (builder.run() as? BuildResult.Built)?.document ?: continue
                        storiesBuilt++

                        if (!builder.logoPlatedBySeating)
                            continue

                        seatedAgain++
                        val plate = document.layers.firstOrNull { it.slot == "logo-plate" }

                        if (plate == null || plate.y < head + floor - 0.5 || plate.y + plate.height > foot - floor + 0.5)
                            faults += "$name $corner $size plateRoom=$plateRoom: the plate of a logo that was seated again stands at ${plate?.y} to ${plate?.let { it.y + it.height }}, outside ${head + floor} to ${foot - floor}"
                    }

        println("STORY-BANDS stories built=$storiesBuilt, second seating ran=$seatedAgain")
        assertTrue(storiesBuilt >= 36, "positive control: $storiesBuilt stories are built by a builder of their own")
        assertEquals(emptyList(), faults)
    }

    /** The story of the design at the top left, with no photograph, seam, badge or shapes of its own, and its logo [reach] px under the safe edge; [panel] is a flat color laid across the frame (the page is the brand's surface color) just under the logo's first box, or none. */
    private fun recipe(panel: String?, reach: Double): Triple<LayoutBuilder, CreativeDocument, Double> {
        val head = checkNotNull(story.safeArea).top
        val stored = Files.readString(Path.of("src/test/resources/layout-live/live-strideon-diagonal-surge.json"))
        val plan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(stored, PlanForm.STORED)).value
        val moved = plan.copy(layouts = plan.layouts.copy(tall = plan.layouts.tall.copy(logo = PlanLogo(LogoCorner.TOP_LEFT, plan.layouts.tall.logo.size))))
        val template = assertIs<PlanResult.Ok<Template>>(compilePlan(moved, "live-strideon-diagonal-surge")).value
        val bare = checkNotNull(template.story).copy(
            background = "brand:surface",
            hero = null,
            seam = null,
            badge = null,
            shapes = emptyList(),
            logo = BoxSpec(x = "0.06w", y = "${head + reach}px", w = "0.28w", h = "0.04h", anchor = Anchor.TOP_LEFT)
        )
        val brand = galleryBrands.first { it.id == "strideon" }
        val content = brand.content(brand.productIds.first(), brand.locales.first()).copy(heroSubject = strideon.first().facts.heroSubject())

        fun built(layout: ClassLayout): Pair<LayoutBuilder, CreativeDocument> {
            val setup = layoutSetupOf(template.copy(story = layout), story)
            val builder = LayoutBuilder(setup.template, setup.format, content, brand.tokens, exampleFonts, options = BuildOptions())

            val result = builder.run()

            return builder to (result as? BuildResult.Built ?: throw AssertionError("the story is not built: ${(result as BuildResult.Failed).failure.slot}: ${result.failure.reason}")).document
        }

        val without = built(bare).second.layers.first { it is Layer.Logo }
        val top = head + reach + without.height + 8.0

        val laid = if (panel == null) bare else bare.copy(
            shapes = listOf(ShapeSpec(slot = "panel", name = "Panel", shape = ShapeKind.RECT, box = BoxSpec("0px", "${top}px", "1w", "400px"), fill = FillSpec(color = if (panel == "page") bare.background else panel)))
        )

        val (builder, document) = built(laid)

        return Triple(builder, document, top)
    }

    /**
     * A bare logo whose box starts 5 px under the safe edge, with a flat panel across the frame beginning 8 px under that box in the brand's ink color on a page of its surface color, which the logo's ink cannot be read on: the band seating moves the logo down by
     * the floor it keeps from the band's line (about 16 px), onto the panel, where it takes a plate, and the second seating gives it the plate's padding. The control is the same story with the panel in the color of the page, which the ink reads on:
     * the logo stays bare and no plate is drawn.
     */
    @Test
    fun `a bare logo that the band seating moves onto a flat panel its ink cannot be read on is seated again with its plate, between the bands`() {
        val head = checkNotNull(story.safeArea).top
        val foot = story.height - checkNotNull(story.safeArea).bottom
        val floor = max(4.0, 0.02 * min(story.width, story.height))
        val (builder, document, top) = recipe(panel = "brand:ink", reach = 5.0)
        val logo = document.layers.first { it is Layer.Logo }
        val plate = document.layers.firstOrNull { it.slot == "logo-plate" }
        val panel = document.layers.firstOrNull { it.slot == "panel" }

        assertTrue(builder.logoPlatedBySeating, "the second seating ran: head $head, logo ${logo.y} to ${logo.y + logo.height} x ${logo.x} w ${logo.width}, panel from ${panel?.y}, plate ${plate?.y}, needs plate ${builder.logoNeedsPlate}, layers ${document.layers.map { it.slot }}")
        assertTrue(plate != null, "the plate is drawn")
        assertTrue(panel != null && panel.y == top && logo.y + logo.height > panel.y, "the logo's box lies on the panel: logo ${logo.y} to ${logo.y + logo.height}, panel from ${panel?.y}")
        assertTrue(plate!!.y >= head + floor - 0.5 && plate.y + plate.height <= foot - floor + 0.5, "the plate lies between the bands: ${plate.y} to ${plate.y + plate.height}")

        val control = recipe(panel = "page", reach = 5.0)
        assertTrue(!control.first.logoPlatedBySeating && control.second.layers.none { it.slot == "logo-plate" }, "control: with a panel the ink reads on, the logo is not seated again and has no plate")
    }
}
