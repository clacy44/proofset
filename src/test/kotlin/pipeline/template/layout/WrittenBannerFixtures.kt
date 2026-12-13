package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.encodeDocument
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.ExampleBrand
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.limitCopy
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePicture
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertIs

/** The live plans whose templates write a wide banner of their own (the fifth, the split plan, leaves its banners to the family) and the one that writes a strip. */
internal val liveBannerPlans = listOf(
    "live-strideon-diagonal-surge",
    "live-strideon-full-trail-poster",
    "live-summer-refresh-strip",
    "live-summer-refresh-full-frame-tide"
)

/** The live plan that writes a strip, with its photograph on the left. */
internal const val LIVE_STRIP_PLAN = "live-summer-refresh-full-frame-tide"

/** The template the stored live plan [name] compiles to. */
internal fun liveTemplate(name: String): Template {
    val stored = Files.readString(Path.of("src/test/resources/layout-live/$name.json"))
    val plan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(stored, PlanForm.STORED), name).value

    return assertIs<PlanResult.Ok<Template>>(compilePlan(plan, name)).value
}

/**
 * The encoding of the document of every live plan at the two smallest sizes, 320 by 100 and 320 by 50, for the first two example brands, by plan, brand and size (or the slot that failed),
 * built with the wide banners' room ([BuildOptions.roomyBanners]) on or off, as the build the plan's stages read ([buildDocumentWith]) and as the finished build ([buildDocumentFinishedWith]) draw them:
 * what a build of a size under 600 px wide draws, which the room may not move.
 */
internal fun smallSizeDocuments(roomy: Boolean): Map<String, String> {
    val formats = builtInFormats()
    val plans = liveBannerPlans + "live-strideon-crisp-trail-split"

    return buildMap {
        for (name in plans) {
            val template = liveTemplate(name)

            for (brand in exampleBrands.take(2)) {
                val words = limitCopy(brand.content(brand.products.first(), "en"))

                for (id in listOf("large-mobile-banner", "mobile-banner")) {
                    val format = formats.first { it.id == id }
                    val planned = buildDocumentWith(template, format, words, brand.tokens, exampleFonts, BuildOptions(roomyBanners = roomy))
                    val finished = buildDocumentFinishedWith(template, format, words, brand.tokens, exampleFonts, BuildOptions(roomyBanners = roomy), roomy = roomy)
                    val key = "$name/${brand.id}/$id"

                    put("$key planned", if (planned is BuildResult.Built) encodeDocument(planned.document) else "failed")
                    put("$key finished", if (finished is BuildResult.Built) encodeDocument(finished.document) else "failed")
                }
            }
        }
    }
}

/** The example brand's first product's copy in English, with the place of the product in its hero photograph measured, as the studio hands a build the copy of a located photograph. */
internal fun liveCopy(brand: ExampleBrand): CreativeContent {
    val product = brand.products.first()
    val subject = brand.images.image("hero/${product.id}")?.let { measurePicture(it).heroSubject() }

    return limitCopy(brand.content(product, "en")).copy(heroSubject = subject)
}

/** The layer that draws the photograph of [document]: its hero, or its backdrop where there is a cut-out product. */
internal fun photographOf(document: CreativeDocument): Layer.Image? =
    document.layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "hero" || it.slot == "backdrop" }
