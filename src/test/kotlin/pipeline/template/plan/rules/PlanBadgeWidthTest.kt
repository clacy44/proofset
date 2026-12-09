package io.github.clacy44.creative.pipeline.template.plan.rules

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.format.customFormat
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.Badge
import io.github.clacy44.creative.pipeline.template.plan.model.BadgeStyle
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/**
 * A badge area as wide or as high as the artboard passes every check, so the engine must build it at every size: a box
 * as large as the safe area is placed, never refused with an exception (LayoutBoxes.kt, moveInside).
 */
class PlanBadgeWidthTest {
    /**
     * Sizes whose safe area, in pixels, makes the sum of its left edge and its width differ from the artboard's by a
     * rounding error.
     */
    private val oddSizes: List<Format> = listOf(
        customFormat(419, 322),
        customFormat(426, 322),
        customFormat(433, 322),
        customFormat(333, 777),
        customFormat(777, 333)
    )

    /**
     * The first row of [shape] where a badge across the whole width shares no cell with the copy, so that the plan
     * passes every check.
     */
    private fun fullWidthBadge(shape: AspectClass, columns: Int): LayoutPlan {
        for (row in 0 until GRID) {
            val plan = basePlan.withShape(shape) { it.copy(badge = Badge(Area(0, row, columns, 1), BadgeStyle.PILL, FillRole.PRIMARY, 0)) }

            if (checkPlan(plan).isEmpty())
                return plan
        }

        error("no row of the ${shape.name.lowercase()} shape is free for a badge")
    }

    @Test
    fun `a badge across the whole width passes every check and builds at every preset and at sizes that round, in every shape that has a badge`() {
        val brand = exampleBrands.first()

        for (shape in planShapes - AspectClass.SKYSCRAPER)
            for (columns in listOf(11, GRID)) {
                val plan = fullWidthBadge(shape, columns)
                val template = assertIs<PlanResult.Ok<AcceptedPlan>>(acceptPlan(encodePlan(plan), "made-wide-badge")).value.template

                for (format in builtInFormats() + oddSizes) {
                    val result = buildDocument(
                        template,
                        format,
                        brand.content(brand.products.first(), "en"),
                        brand.tokens,
                        exampleFonts
                    )
                    assertIs<BuildResult.Built>(result, "${shape.name.lowercase()} $columns columns, ${format.id}: $result")
                }
            }
    }

    @Test
    fun `a layout that passes the proof with a badge eleven columns wide on the landscape also builds at the sizes a campaign adds later`() = runBlocking {
        val plan = basePlan.withShape(AspectClass.LANDSCAPE) { it.copy(badge = Badge(Area(0, 0, 11, 1), BadgeStyle.PILL, FillRole.PRIMARY, 0)) }
        assertEquals(emptyList(), checkPlan(plan))
        val template = compiled(plan)
        assertTrue(proveTemplate(template, proofCampaignOf(migasol)).passed)
        val proof = proveTemplate(template, proofCampaignOf(migasol, oddSizes))
        assertEquals(emptyList(), proof.problems)
        assertEquals(emptyList(), proof.engineErrors)
    }
}
