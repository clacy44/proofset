package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.concept.systemSpecs
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePicture
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag

/**
 * The trial of the systems on a campaign's measured pack shot (SystemTrial.kt): a system is
 * cleared when its own plan, with the tone dropped, has no picture problem on the photograph in any size.
 */
@Tag("slow")
class SystemTrialTest {
    @Test
    fun `the pack shot of the example brands clears flash-script only, because the round and the red system cover its product, and no pack shot ever clears tinted-field`() {
        val found = mutableMapOf<String, Set<String>>()

        for (brand in exampleBrands)
            for (product in brand.products) {
                val facts = measurePicture(ImageIO.read(Path.of(product.picture).toFile()))

                if (facts.kind != PictureKind.PACK_SHOT)
                    continue

                val campaign = proofCampaignOf(brand)
                val cleared = runBlocking {
                    clearedSystems(
                        specs = systemSpecs,
                        formats = builtInFormats(),
                        content = campaign.copy.values.first(),
                        tokens = campaign.tokens,
                        fonts = campaign.fonts,
                        pictures = listOf(LabeledFacts("product 1", "hero/${product.id}", facts))
                    )
                }

                found["${brand.id}/${product.id}"] = cleared
            }

        assertEquals(
            mapOf("migasol/hot-cake-mix" to setOf("flash-script")),
            found,
            "measured on the seeded photograph: the round and the red system lie over the product, the script one keeps off it; the tint is the idea of tinted-field, which a pack shot never has, so it is not tried"
        )
    }
}
