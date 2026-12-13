package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.stripRow
import io.github.clacy44.creative.pipeline.template.plan.compiler.wideRow
import io.github.clacy44.creative.pipeline.template.plan.compiler.withBanners
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofFault
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

/** The banner fallback: a class with a fault is given back to the family, and nothing else is touched. */
class BannerFallbackTest {
    private val wide = wideRow(4)
    private val strip = stripRow(2)
    private val plan = basePlan.withBanners(wide, strip)

    private val stripFault = ProofFault(AspectClass.STRIP, "Leaderboard 728\u00D790 (strip, en and es-MX, campaign and limit copy): headline: the text does not fit its box")
    private val wideFault = ProofFault(AspectClass.WIDE, "Billboard 970\u00D7250 (wide, en, limit copy): copy too close: cta and legal")

    @Test
    fun `a fault in the strip drops only the strip, and the mend names the size and the fault`() {
        val corrected = fallBackToFamilyBanners(plan, listOf(stripFault))

        assertNull(corrected.plan.layouts.strip)
        assertSame(wide, corrected.plan.layouts.wide)
        assertSame(plan.layouts.square, corrected.plan.layouts.square)
        assertEquals(
            listOf(
                Mend(
                    AspectClass.STRIP,
                    MendKind.BANNER_FAMILY,
                    "Leaderboard 728x90: headline: the text does not fit its box; the studio drew its own banner for the strip sizes."
                )
            ),
            corrected.mends
        )
    }

    @Test
    fun `a fault in the wide drops only the wide, and a fault in both drops both with a mend each, the wide first`() {
        val onlyWide = fallBackToFamilyBanners(plan, listOf(wideFault))
        assertNull(onlyWide.plan.layouts.wide)
        assertSame(strip, onlyWide.plan.layouts.strip)
        assertEquals(
            listOf("Billboard 970x250: copy too close: cta and legal; the studio drew its own banner for the wide sizes."),
            onlyWide.mends.map { it.sentence }
        )

        val both = fallBackToFamilyBanners(plan, listOf(stripFault, wideFault))
        assertNull(both.plan.layouts.wide)
        assertNull(both.plan.layouts.strip)
        assertEquals(listOf(AspectClass.WIDE, AspectClass.STRIP), both.mends.map { it.shape })
        assertEquals(listOf(MendKind.BANNER_FAMILY), both.mends.map { it.kind }.distinct())
    }

    @Test
    fun `a fault of the picture rules reads as well, and one that is in neither form is quoted whole under the name of its shape`() {
        val picture = ProofFault(AspectClass.WIDE, "wide picture (Billboard 970x250): the product is drawn at 20.1% of the artboard; make the window larger")
        assertEquals(
            "Billboard 970x250: the product is drawn at 20.1% of the artboard; make the window larger; the studio drew its own banner for the wide sizes.",
            fallBackToFamilyBanners(plan, listOf(picture)).mends.single().sentence
        )

        val bare = ProofFault(AspectClass.STRIP, "the headline does not fit the words' area")
        assertEquals(
            "Strip: the headline does not fit the words' area; the studio drew its own banner for the strip sizes.",
            fallBackToFamilyBanners(plan, listOf(bare)).mends.single().sentence
        )
    }

    @Test
    fun `a plan with no banner fault is returned as it is, and so is one whose faulty class it does not write`() {
        val squareFault = ProofFault(AspectClass.SQUARE, "Square social 1080\u00D71080 (square, en, limit copy): headline: the text does not fit its box")
        val unfiled = ProofFault(null, "There is no copy for the language fr, so the layout cannot be proved in it")

        for (faults in listOf(emptyList(), listOf(squareFault, unfiled))) {
            val corrected = fallBackToFamilyBanners(plan, faults)
            assertSame(plan, corrected.plan)
            assertEquals(emptyList(), corrected.mends)
        }

        val family = basePlan
        val none = fallBackToFamilyBanners(family, listOf(stripFault, wideFault))
        assertSame(family, none.plan)
        assertEquals(emptyList(), none.mends)
    }

    @Test
    fun `the family banner takes over when the layout is dropped`() {
        val before = compiled(plan).layouts.getValue(AspectClass.STRIP)
        assertNull(before.bannerPicture)

        val after = compiled(fallBackToFamilyBanners(plan, listOf(stripFault)).plan)
        assertNotNull(after.layouts.getValue(AspectClass.STRIP).bannerPicture)
        assertNull(after.layouts.getValue(AspectClass.WIDE).bannerPicture)
    }
}
