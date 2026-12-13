package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.HeroSubject
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.fit.strideon
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.hypot
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** In a story the plate of the logo keeps the words' gap from the located product, by the logo's own means, and the story of a product the plate never came near is as it was. */
class LogoOffProductTest {
    private val brand = galleryBrands.first { it.id == "strideon" }
    private val story = builtInFormats().first { it.id == "story" }
    private val gap = max(LOGO_GAP * minOf(story.width, story.height), LOGO_WORDS_GAP_FLOOR_PX)

    private class Seat(
        val logo: Box,
        val align: HAlign,
        val plate: Box,
        val product: Box,
        val words: List<Box>,
        val bands: Pair<Double, Double>
    )

    private fun seatOf(name: String, product: Int, finished: Boolean, subject: HeroSubject? = strideon[product].facts.heroSubject()): Seat {
        val plan = assertIs<PlanResult.Ok<io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan>>(
            decodePlan(Files.readString(Path.of("src/test/resources/layout-live/$name.json")), PlanForm.STORED)
        ).value
        val template = assertIs<PlanResult.Ok<io.github.clacy44.creative.pipeline.template.Template>>(compilePlan(plan, name)).value
        val content = brand.content(brand.productIds.first(), "en").copy(heroSubject = subject)
        val built = if (finished) buildDocumentFinished(template, story, content, brand.tokens, exampleFonts) else buildDocument(template, story, content, brand.tokens, exampleFonts)
        val document = assertIs<BuildResult.Built>(built, name).document
        val logo = document.layers.filterIsInstance<Layer.Logo>().first()
        val plate = document.layers.first { it.slot == "logo-plate" }
        val safe = checkNotNull(story.safeArea)

        return Seat(
            Box(logo.x, logo.y, logo.width, logo.height),
            logo.align,
            Box(plate.x, plate.y, plate.width, plate.height),
            productBoxes(document, content).firstOrNull() ?: Box(0.0, 0.0, 0.0, 0.0),
            document.layers.filter { it.slot in wordSlots }.map { Box(it.x, it.y, it.width, it.height) },
            safe.top to story.height - safe.bottom
        )
    }

    private fun gapOf(a: Box, b: Box): Double = hypot(max(0.0, max(a.x - (b.x + b.width), b.x - (a.x + a.width))), max(0.0, max(a.y - (b.y + b.height), b.y - (a.y + a.height))))

    @Test
    fun `in the story of the second product the plate keeps the words' gap from the located product, between the bands and clear of the words`() {
        for (finished in listOf(false, true)) {
            val first = seatOf("live-strideon-full-trail-poster", 0, finished)
            val second = seatOf("live-strideon-full-trail-poster", 1, finished)

            assertTrue(gapOf(first.plate, second.product) < 2.0, "control: the plate where the first product's story puts it stands ${gapOf(first.plate, second.product)} px from the second product")
            assertTrue(gapOf(second.plate, second.product) >= gap - 0.01, "finished $finished: the plate stands ${gapOf(second.plate, second.product)} px from the product, under the gap of $gap px")
            assertTrue(second.logo.height >= 16.0 - 0.01, "the logo is ${second.logo.height} px tall")
            assertTrue(second.plate.y >= second.bands.first && second.plate.y + second.plate.height <= second.bands.second, "the plate lies between the bands: ${second.plate}")
            assertTrue(second.words.none { it.overlaps(second.plate) }, "the plate lies under a word")
        }
    }

    @Test
    fun `a plate that no corner and no size takes clear of the product stays where the layout seated it, near the product`() {
        // The product is the whole photograph, so it lies under the logo in every corner and at every size the logo may be drawn.
        val everywhere = HeroSubject(1000, 1000, 0.0, 0.0, 1.0, 1.0, scene = true)
        val boxOf = { seat: Seat -> listOf(seat.logo.x, seat.logo.y, seat.logo.width, seat.logo.height).map { it.toInt() } }

        for (finished in listOf(false, true)) {
            val unaided = seatOf("live-strideon-full-trail-poster", 1, finished, null)
            val covered = seatOf("live-strideon-full-trail-poster", 1, finished, everywhere)

            assertTrue(gapOf(covered.plate, covered.product) < gap, "positive control, finished $finished: the plate stands ${gapOf(covered.plate, covered.product)} px from the product")
            assertEquals(boxOf(unaided), boxOf(covered), "finished $finished: the logo keeps the seat the layout gave it where no corner and no size clears the product")
        }
    }

    @Test
    fun `a logo the step moves to the other top corner is aligned to that corner after the band seating`() {
        // The product stands at the left of the photograph, so the plate at the top left comes near it and the top right corner clears it.
        val left = strideon[1].facts.heroSubject()?.copy(x = 0.0, w = 0.35)

        for (finished in listOf(false, true)) {
            val seat = seatOf("live-strideon-full-trail-poster", 1, finished, left)

            assertTrue(seat.logo.x > story.width / 2.0, "positive control, finished $finished: the logo stands at ${seat.logo}, not at the top right")
            assertEquals(HAlign.RIGHT, seat.align, "finished $finished: the logo at the top right is aligned to its corner")
        }
    }

    @Test
    fun `the story of a product the plate stands clear of keeps the logo where the layout put it`() {
        for (name in listOf("live-strideon-diagonal-surge", "live-strideon-full-trail-poster", "live-strideon-crisp-trail-split")) {
            val seat = seatOf(name, 0, false)

            assertTrue(gapOf(seat.plate, seat.product) >= gap, "positive control: $name keeps ${gapOf(seat.plate, seat.product)} px from the first product")
            assertEquals(Box(64.8, 377.0, 302.0, 75.0).let { listOf(it.x.toInt(), it.y.toInt(), it.width.toInt(), it.height.toInt()) }, seat.logo.let { listOf(it.x.toInt(), it.y.toInt(), it.width.toInt(), it.height.toInt()) }, name)
        }
    }
}
