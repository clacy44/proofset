package io.github.clacy44.creative.studio.design.library

import io.github.clacy44.creative.pipeline.template.plan.compiler.readPlan
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.GroundClass
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.Skeleton
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** The system of a saved design in the words of the layoutsCast event, read from the design's own art direction. */
class LayoutSystemViewsTest {
    private val base = readPlan("src/main/resources/layouts/built-in/arch.json")

    private val direction = referenceDirections.first().answer.direction

    @Test
    fun `a plan with an art direction has its style and the phrase of each axis, and one with none has no system`() {
        val system = assertNotNull(systemViewOf(base.copy(direction = direction.copy(style = Style.GEOMETRIC)), setOf(Role.SURFACE)))

        assertEquals("geometric", system.style)
        assertEquals(listOf("skeleton", "riders", "ground", "photograph", "type contrast"), system.cell.keys.toList())
        assertEquals(Skeleton.SPLIT_DIAGONAL.phrase, system.cell.getValue("skeleton"))
        assertNull(systemViewOf(base, setOf(Role.SURFACE)), "a plan with no direction has no system")
        assertNull(systemViewOf(base.copy(direction = direction.copy(style = null)), setOf(Role.SURFACE)), "nor one with no style")
    }

    @Test
    fun `the ground is read against the roles that are light in the brand`() {
        val plan = base.copy(direction = direction.copy(style = Style.GEOMETRIC))
        val ground = checkNotNull(plan.direction).ground
        val light = assertNotNull(systemViewOf(plan, setOf(ground)))
        val dark = assertNotNull(systemViewOf(plan, emptySet()))

        assertEquals(GroundClass.LIGHT.phrase, light.cell.getValue("ground"))
        assertEquals(GroundClass.DARK.phrase, dark.cell.getValue("ground"))
    }
}
