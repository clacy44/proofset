package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

/**
 * A plan that writes a wide or a strip layout has it compiled with compileShape and no banner picture (the laws decide
 * the share); one that does not write it keeps the family's banner, with the least share it always carried.
 */
class WrittenBannerCompileTest {
    private val both = basePlan.withBanners(wideRow(4), stripRow(2))
    private val slots = setOf("eyebrow", "headline", "subheadline", "cta", "legal")

    @Test
    fun `a written wide and a written strip are compiled from the plan's rows, carry no banner picture and keep their own picture window`() {
        assertEquals(emptyList(), checkPlan(both))

        val template = compiled(both)

        for (shape in listOf(AspectClass.WIDE, AspectClass.STRIP)) {
            val layout = template.layouts.getValue(shape)
            assertNull(layout.bannerPicture, shape.name)
            assertNotNull(layout.hero, shape.name)
            val stacks = if (shape == AspectClass.WIDE) listOf("main", "legal") else listOf("main", "cta", "legal")
            assertEquals(stacks, layout.stacks.map { it.id }, shape.name)
            assertEquals(slots, layout.stacks.flatMap { it.items }.map { it.slot }.toSet(), shape.name)
        }
    }

    @Test
    fun `a plan that writes one banner keeps the family's for the other, and the five shapes compile as they did`() {
        val onlyWide = compiled(basePlan.withBanners(wideRow(4), null))
        assertNull(onlyWide.layouts.getValue(AspectClass.WIDE).bannerPicture)
        assertNotNull(onlyWide.layouts.getValue(AspectClass.STRIP).bannerPicture)

        val family = compiled(basePlan)
        assertNotNull(family.layouts.getValue(AspectClass.WIDE).bannerPicture)
        assertNotNull(family.layouts.getValue(AspectClass.STRIP).bannerPicture)

        val written = compiled(both)

        for (shape in AspectClass.entries - AspectClass.WIDE - AspectClass.STRIP)
            assertEquals(family.layouts.getValue(shape), written.layouts.getValue(shape), shape.name)

        assertEquals(family.layouts.getValue(AspectClass.STRIP), onlyWide.layouts.getValue(AspectClass.STRIP))
    }

    @Test
    fun `a plan with no banner of its own compiles to the same text whether the two keys are null or left out, and the strip's lacking slots are borrowed from the wide`() {
        assertEquals(encodeTemplate(compiled(basePlan)), encodeTemplate(compiled(basePlan.withBanners(null, null))))

        val diagonal = checkNotNull(builtInTemplate("diagonal"))
        val strip = diagonal.layouts.getValue(AspectClass.STRIP)
        val wide = diagonal.layouts.getValue(AspectClass.WIDE)
        assertEquals(listOf("headline", "cta"), strip.stacks.flatMap { it.items }.map { it.slot }, "the family's own strip has two slots")

        val borrowed = strip.withStylesFrom(wide)
        assertEquals(slots, borrowed.stacks.flatMap { it.items }.map { it.slot }.toSet())
        assertEquals(strip.stacks, borrowed.stacks.take(strip.stacks.size), "the strip's own stacks come first and are unchanged")
        assertSame(wide, wide.withStylesFrom(strip), "a layout that holds every slot is returned as it is")
    }
}
