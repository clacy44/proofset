package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePicture
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.campaign.model.ProductMedia
import io.github.clacy44.creative.studio.production.splitPictures
import io.github.clacy44.creative.studio.realApp
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * The words a layout is proved with carry where the product is in the campaign's single photograph, as the creatives are drawn with it, so that the plate the
 * proof reads is cut back from the same product box as the plate the finish draws. A product shown as a product and a backdrop has no such photograph: the
 * layout places it, and its words carry no subject.
 */
@Tag("slow")
class LayoutContextSubjectTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `the proof of a campaign with one photograph carries the measured subject of that photograph in every language, and a split product carries none`() = runBlocking {
        val app = realApp(dir)
        val campaign = app.campaigns.require(GOLDEN)
        val images = app.renderContexts.forBrand(campaign.brandId).images
        val product = campaign.brief.products.first()
        val hero = checkNotNull(campaign.media[product.id]?.heroAssetId)
        val expected = measurePicture(checkNotNull(images.image(hero))).heroSubject()

        assertNotNull(app.assets.splitPictures(campaign, product.id), "positive control: the seeded product is shown as a product and a backdrop")
        assertEquals(emptySet(), app.layoutContexts.layoutContext(GOLDEN).proof.copy.values.mapTo(mutableSetOf()) { it.heroSubject }.filterNotNull().toSet())

        app.campaigns.write(campaign.copy(media = campaign.media + (product.id to ProductMedia(heroAssetId = hero))))
        val context = app.layoutContexts.layoutContext(GOLDEN)

        assertNull(app.assets.splitPictures(app.campaigns.require(GOLDEN), product.id), "the campaign now shows one photograph")
        assertNotNull(expected, "positive control: the seeded photograph has a subject")
        assertEquals(context.proof.copy.keys.associateWith { expected }, context.proof.copy.mapValues { it.value.heroSubject })
    }
}
