package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.PhotoDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A product is never recolored: the laws never tone a single photograph whose product is located, and a cut-out keeps the tone of its backdrop. */
class LocatedSceneToneTest {
    private val tinted = ArtDirection(
        arrangement = Arrangement.FULL,
        photo = PhotoDirection(tone = PictureTone.TINTED),
        ground = Role.PRIMARY,
        style = Style.PHOTO_LED
    )
    private val deep = ArtDirection(photo = PhotoDirection(tone = PictureTone.DEEP))

    private fun tones(plan: LayoutPlan): Set<PictureTone?> = AspectClass.entries.mapNotNull { plan.layouts[it] }.map { it.picture?.tone }.toSet()

    private fun campaign(kind: PictureKind, located: Boolean) = DirectionCampaign("Tone", "A tone.", PlanType.DIAGONAL, kind, emptyMap(), located)

    @Test
    fun `a tinted full photograph and a deep split over a located scene are drawn in their own colors, with a note that the product keeps them`() {
        for (direction in listOf(tinted, deep)) {
            val expansion = expandDirection(direction, campaign(PictureKind.SCENE, true))

            assertEquals(setOf<PictureTone?>(PictureTone.NONE), tones(expansion.plan), direction.photo.tone.name)
            assertEquals(1, expansion.notes.count { "keeps its colors" in it.sentence || "keeps its colors" in it.sentence.replace("the product keeps its colors", "keeps its colors") }, direction.photo.tone.name)
        }
    }

    @Test
    fun `a cut-out keeps the tone of its backdrop, and a scene whose product is not located may be toned, which are the controls`() {
        assertTrue(PictureTone.DEEP in tones(expandDirection(deep, campaign(PictureKind.PRODUCT, false)).plan))
        assertTrue(PictureTone.DEEP in tones(expandDirection(deep, campaign(PictureKind.SCENE, false)).plan))
        assertTrue(PictureTone.TINTED in tones(expandDirection(tinted, campaign(PictureKind.SCENE, false)).plan))
    }
}
