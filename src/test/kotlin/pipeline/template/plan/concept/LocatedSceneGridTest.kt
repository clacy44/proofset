package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.GroundClass
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.Skeleton
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The cells the cast is offered hold no tinted full photograph for a campaign whose scene has its product located; a campaign of cut-outs is offered them. */
class LocatedSceneGridTest {
    private val light = lightRolesOf(exampleBrands.first().tokens)

    @Test
    fun `a located scene is offered no tinted full photograph and no tinted ground, and a campaign of cut-outs is`() {
        for (density in listOf(null, Density.QUIET, Density.RICH)) {
            val offered = cellGridOf(Style.PHOTO_LED, density, light, toned = true)
            val located = cellGridOf(Style.PHOTO_LED, density, light, toned = false)

            if (density != Density.RICH)
                assertTrue(Skeleton.FULL_TINTED in offered.skeletons && GroundClass.TINTED in offered.grounds, "positive control for $density")

            assertFalse(Skeleton.FULL_TINTED in located.skeletons || GroundClass.TINTED in located.grounds, "$density")
        }
    }
}
