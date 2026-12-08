package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.template.CopyVariant
import io.github.clacy44.creative.pipeline.template.ExampleBrand
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.briefOf
import io.github.clacy44.creative.pipeline.template.campaignContent
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.localesOf
import io.github.clacy44.creative.pipeline.template.plan.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanOk
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofCampaign
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertIs

/**
 * The plans written by hand that every part of the plan language is tested against; each passes every check and the
 * proof.
 */
internal val goodPlanFiles = listOf(
    "src/main/resources/layouts/example-plan.json",
    "src/test/resources/layout-plans/good-arch-and-sun.json",
    "src/test/resources/layout-plans/good-edge-to-edge.json",
    "src/main/resources/layouts/built-in/arch.json",
    "src/main/resources/layouts/built-in/diagonal.json",
    "src/main/resources/layouts/built-in/fullbleed.json",
    "src/main/resources/layouts/built-in/orbit.json"
)

internal fun planText(file: String): String = Files.readString(Path.of(file))

internal fun readPlan(file: String): LayoutPlan = assertIs<PlanOk<LayoutPlan>>(decodePlan(planText(file)), file).value

/** The example plan, which is the one the tests change one thing in. */
internal val basePlan: LayoutPlan by lazy { readPlan(goodPlanFiles.first()) }

internal fun LayoutPlan.withShape(shape: AspectClass, change: (ShapeLayout) -> ShapeLayout): LayoutPlan {
    val l = layouts
    return copy(layouts = when (shape) {
        AspectClass.SKYSCRAPER -> l.copy(skyscraper = change(l.skyscraper))
        AspectClass.TALL -> l.copy(tall = change(l.tall))
        AspectClass.PORTRAIT -> l.copy(portrait = change(l.portrait))
        AspectClass.SQUARE -> l.copy(square = change(l.square))
        AspectClass.LANDSCAPE -> l.copy(landscape = change(l.landscape))
        else -> error("a plan has no ${shape.name.lowercase()} layout")
    })
}

internal fun compiled(plan: LayoutPlan, id: String = "made-test"): Template = assertIs<PlanOk<Template>>(
    compilePlan(plan, id)
).value

/**
 * One example campaign as a proof is run against it: its tokens, its fonts, its languages and the words the studio
 * seeds for its first product.
 */
internal fun proofCampaignOf(brand: ExampleBrand, customFormats: List<Format> = emptyList()) = ProofCampaign(
    brand.tokens, exampleFonts, localesOf(brand), customFormats,
    localesOf(brand).associateWith { campaignContent(brand, CopyVariant.STUDIO, briefOf(brand).products.first(), it) }
)
