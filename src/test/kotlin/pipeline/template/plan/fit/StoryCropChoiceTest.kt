package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The crop of the story's own picture, chosen by arithmetic alone: a located product, the window of a story at the foot and the bands the apps
 * cover. The window is the story's foot from row 6 (1080 by 960 px at 960 px) of a 1920 px frame whose head band is 333.6 px and foot band 448.8 px.
 */
class StoryCropChoiceTest {
    private val window = Box(0.0, 960.0, 1080.0, 960.0)

    private fun scene(box: Frac) = listOf(LabeledFacts("product 1", "hero/product 1", PictureFacts(1000, 1000, PictureKind.SCENE, box, null)))

    private fun ranked(box: Frac) = rankedStoryCrops(scene(box), window, 1920.0, 333.6, 448.8)

    @Test
    fun `a product high in its picture is drawn whole and clear of both bands by the best crop, which is not the smallest`() {
        val best = ranked(Frac(0.4, 0.1, 0.2, 0.2)).first()
        val plain = ranked(Frac(0.4, 0.1, 0.2, 0.2)).first { it.crop.zoom == 100 }

        assertEquals(0.0, best.platform, 1e-9)
        assertTrue(best.cut <= 0.01, "the best crop cuts no product: ${best.cut}")
        assertTrue(best.size >= plain.size, "it draws the product at least as large as the uncropped one")
    }

    @Test
    fun `a product that fills its picture has no crop that keeps it whole and clear of the bands, so every rank says so`() {
        val everyCrop = ranked(Frac(0.0, 0.0, 1.0, 1.0))

        assertEquals(45, everyCrop.size)
        assertTrue(everyCrop.all { it.cut > 0.01 || it.platform > 0.02 }, "positive control: no clear crop exists")
    }

    @Test
    fun `the ranking puts a crop that cuts nothing before one that cuts, and the least under a band next`() {
        val ranks = ranked(Frac(0.35, 0.3, 0.3, 0.5))
        val whole = ranks.takeWhile { it.cut <= 0.01 }

        assertTrue(ranks.drop(whole.size).none { it.cut <= 0.01 })
        assertEquals(whole.map { it.platform }, whole.map { it.platform }.sorted().let { sorted -> whole.map { it.platform }.sortedWith(compareBy { it }) })
    }

    @Test
    fun `a picture with no located subject has no ranked crop`() {
        assertEquals(emptyList(), rankedStoryCrops(listOf(LabeledFacts("p", "a", PictureFacts(10, 10, PictureKind.SCENE, null, null))), window, 1920.0, 333.6, 448.8))
    }
}
