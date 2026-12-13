package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** On the plain path too a single photograph with a located product is never toned: no toned system is offered for it, and its stance has no tone. */
class LocatedSceneSystemsTest {
    @Test
    fun `a located scene is offered no system that tones it, and a cut-out is`() {
        val located = systemsOffered(PictureKind.SCENE, TypeSet.entries, located = true)
        // A scene is offered no toned system on the plain path at all: such a system needs the product free of its cells (needsFreeProduct), which only a cut-out or a
        // cleared pack shot has, so the control is a cut-out, whose backdrop alone is toned.
        val plain = systemsOffered(PictureKind.PRODUCT, TypeSet.entries)

        assertTrue(located.all { it.tone == PictureTone.NONE }, located.map { it.id to it.tone }.toString())
        assertTrue(plain.any { it.tone != PictureTone.NONE }, "positive control: a cut-out, whose backdrop alone is toned, is offered a toned system")
    }

    @Test
    fun `the stance of a located scene is untoned even on a tinted ground, and a scene with no located product leaves that tone to the model`() {
        assertEquals(PictureTone.NONE, stanceFor(1, 0, PictureKind.SCENE, PlanType.FULLBLEED, PlanGround.TINTED, located = true).tone)
        assertEquals(null, stanceFor(1, 0, PictureKind.SCENE, PlanType.FULLBLEED, PlanGround.TINTED, located = false).tone, "positive control")
    }
}
