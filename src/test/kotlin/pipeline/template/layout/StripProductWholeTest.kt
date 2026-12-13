package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.HeroSubject
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.seam.stripWholeCrop
import io.github.clacy44.creative.pipeline.template.layout.seam.subjectBox
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.expandedPlanOf
import io.github.clacy44.creative.pipeline.template.plan.direct.law.fallBackToFamilyBanners
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.fit.strideon
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofFault
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * A strip of a directed design shows the located product whole, also where the strip is the family's own banner (a made design whose own strip the proof refused): the
 * family sets the photograph at its named focus, which on a low window at the right end cut the sole of a shoe that stands a little above the middle of its photograph.
 * The crop is set from the product's box: the product centered along the axis the window crops where it fits, the zoom brought down to the least the engine draws where it
 * does not, and the template's own crop left only where even that cannot hold the product.
 */
class StripProductWholeTest {
    private val formats = builtInFormats()
    private val leaderboard = formats.first { it.id == "leaderboard" }
    private val subject = checkNotNull(strideon.first().facts.heroSubject())

    /** A product that stands high in its photograph, which the family's centered focus on a low window cuts at the top. */
    private val high = HeroSubject(2048, 2048, 0.4, 0.1, 0.2, 0.2)

    /** The window the family's leaderboard gives the picture, as the recorded run drew it: 291 by 90 px at the right end. */
    private val window = Box(436.0, 0.0, 291.0, 90.0)

    private fun inside(box: Box, window: Box): Boolean =
        box.x >= window.x - 1e-6 && box.y >= window.y - 1e-6 && box.x + box.width <= window.x + window.width + 1e-6 && box.y + box.height <= window.y + window.height + 1e-6

    @Test
    fun `the family's named focus cuts the product at the top of a low window, and the crop set from the product's box does not`() {
        val named = Crop(0.5, 0.56, 1.0)
        val set = assertNotNull(stripWholeCrop(window, named, subject))

        assertTrue(!inside(subjectBox(subject, window, named), window), "positive control: the named focus draws the product cut")
        assertTrue(inside(subjectBox(subject, window, set), window), "the crop set from the box draws it whole: ${subjectBox(subject, window, set)}")
        assertEquals(subject.y + subject.h / 2, set.focusY, 1e-9, "centered on the product along the cropped axis")
    }

    @Test
    fun `a zoom that is too deep for a low window is brought down to the product, and a window lower than the product keeps the template's own crop`() {
        val deep = Crop(0.5, 0.56, 1.45)
        val set = assertNotNull(stripWholeCrop(window, deep, subject))

        assertTrue(!inside(subjectBox(subject, window, deep), window), "positive control: the template's own zoom cuts the product")
        assertTrue(set.zoom < deep.zoom && set.zoom >= 1.0, "the zoom came down: ${set.zoom}")
        assertTrue(inside(subjectBox(subject, window, set), window))

        val tall = HeroSubject(2048, 2048, 0.3, 0.1, 0.4, 0.8)

        assertNull(stripWholeCrop(Box(436.0, 0.0, 291.0, 90.0), deep, tall), "a product taller than the window shows at the least zoom: no crop holds it")
    }

    @Test
    fun `the family's own leaderboard of a directed design draws the product whole in both languages, and without the rule it cuts it`() {
        val plan = expandedPlanOf(referenceDirections.first())
        val family = fallBackToFamilyBanners(plan, listOf(ProofFault(AspectClass.STRIP, "the strip failed"))).plan
        val template = assertIs<PlanResult.Ok<Template>>(compilePlan(family, "strip-whole")).value

        fun drawn(locale: String, whole: Boolean): Pair<Box, Box> {
            val content = migasol.content(migasol.products.first(), locale).copy(heroSubject = high)
            val built = buildDocumentWith(template, leaderboard, content, migasol.tokens, exampleFonts, BuildOptions(stripProductWhole = whole))
            val hero = assertIs<BuildResult.Built>(built).document.layers.filterIsInstance<Layer.Image>().first { it.slot == "hero" }
            val window = Box(hero.x, hero.y, hero.width, hero.height)

            return window to subjectBox(high, window, hero.crop)
        }

        for (locale in listOf("en", "es-MX")) {
            val (without, cut) = drawn(locale, whole = false)
            val (with, whole) = drawn(locale, whole = true)

            assertTrue(!inside(cut, without), "positive control, $locale: the family's strip cuts the product: $cut in $without")
            assertTrue(inside(whole, with), "$locale: the strip shows the product whole: $whole in $with")
        }
    }
}
