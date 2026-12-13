package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.StackSpec
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.expandedPlanOf
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The column of the words reaches down to the legal line's stack in a directed template, and only there (ColumnFoot.kt). */
class ColumnFootTest {
    private val story: Format = builtInFormats().first { it.id == "story" }
    private val content = proofCampaignOf(migasol).copy.getValue("en")

    private fun builderOf(template: Template): LayoutBuilder {
        val setup = layoutSetupOf(template, story)

        return LayoutBuilder(setup.template, setup.format, content, migasol.tokens, exampleFonts)
    }

    private fun layoutOf(template: Template): ClassLayout {
        val setup = layoutSetupOf(template, story)

        return setup.template.layouts.getValue(aspectClassOf(setup.format))
    }

    private fun boxOf(builder: LayoutBuilder, stack: StackSpec): Box {
        val base = checkNotNull(intersect(builder.frame.box(stack.box), builder.frame.safe))

        return checkNotNull(builder.belowLogo(base))
    }

    @Test
    fun `the story's main column ends at the top of the stack below it less its gap, and a template that is not directed keeps its box`() {
        for (reference in referenceDirections) {
            val template = compiled(expandedPlanOf(reference))
            val layout = layoutOf(template)
            val builder = builderOf(template)
            val main = layout.stacks.first { stack -> stack.items.any { it.slot == "headline" } }
            val box = boxOf(builder, main)
            val row = builder.frame.height / 12
            val legal = layout.stacks.filter { it !== main && boxOf(builder, it).y >= box.y + box.height - row }.minBy { boxOf(builder, it).y }
            val reached = builder.columnFoot(main, box, layout)
            val fit = assertNotNull(builder.fitColumn(legal, boxOf(builder, legal), layout) as? StackFit.Fitted, reference.file)
            val placed = fit.items.first()
            val gap = legal.items.first { it.slot == placed.slot }.let { builder.frame.length(it.gapBefore) }
            val air = if (gap > 0.0) gap else CLEARANCE * builder.frame.u
            val foot = boxOf(builder, legal).y + placed.y - air

            assertTrue(reached.height > box.height, "${reference.file}: the column did not reach down (${box.height} to ${reached.height})")
            assertEquals(foot, reached.y + reached.height, 1.0, reference.file)
            assertEquals(box.y, reached.y, 0.0, reference.file)
            assertEquals(box.x, reached.x, 0.0, reference.file)
            assertEquals(box.width, reached.width, 0.0, reference.file)

            val plain = template.copy(directed = false)
            val plainBuilder = builderOf(plain)
            val plainLayout = layoutOf(plain)
            val plainMain = plainLayout.stacks.first { stack -> stack.items.any { it.slot == "headline" } }
            val plainBox = boxOf(plainBuilder, plainMain)

            assertEquals(plainBox, plainBuilder.columnFoot(plainMain, plainBox, plainLayout), "${reference.file}: a plain template keeps its box")
        }
    }

    @Test
    fun `a stack that holds no headline keeps its box`() {
        val template = compiled(expandedPlanOf(referenceDirections.first()))
        val layout = layoutOf(template)
        val builder = builderOf(template)
        val legal = layout.stacks.first { stack -> stack.items.none { it.slot == "headline" } }
        val box = boxOf(builder, legal)

        assertEquals(box, builder.columnFoot(legal, box, layout))
    }
}
