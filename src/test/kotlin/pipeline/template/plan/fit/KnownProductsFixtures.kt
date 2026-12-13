package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import java.awt.Color
import kotlin.test.assertIs

// The photographs and the recorded answers that the tests of the relay, the combination and the second fit share.

/** A scene's located box as the live run stored it: [ymin, xmin, ymax, xmax] in thousandths of the photograph. */
internal fun located(label: String, ymin: Int, xmin: Int, ymax: Int, xmax: Int): LabeledFacts {
    val box = Frac(xmin / 1000.0, ymin / 1000.0, (xmax - xmin) / 1000.0, (ymax - ymin) / 1000.0)

    return LabeledFacts(label, "hero/$label", PictureFacts(2048, 2048, PictureKind.SCENE, box, null))
}

/** Strideon (as a live run recorded it): two scene photographs; product 2 is 47 percent of the photograph's width, wider than a skyscraper shows. */
internal val strideon = listOf(located("product 1", 375, 458, 595, 556), located("product 2", 356, 300, 656, 767))

/** Strideon's products as a flatter, wide pair: product 2 as wide as recorded and 15 percent of the photograph's height. */
internal val flatStrideon = listOf(located("product 1", 375, 458, 595, 556), located("product 2", 450, 300, 600, 767))

/** Scorchline's two tall bottles as the live run located them, 13 percent wide and 46 percent tall. */
internal val scorchline = listOf(located("product 1", 256, 434, 716, 565), located("product 2", 257, 441, 680, 559))

/**
 * Veil Lab (as a live run recorded it): a located scene whose product is 57 percent of the photograph's height, and a pack shot that spans 41 to 59
 * percent of the width and 25 to 80 percent of the height of its photograph, on a plain light ground (as the request told the model).
 */
internal val veilLab = listOf(
    located("product 1", 254, 410, 825, 589),
    LabeledFacts(
        label = "product 2",
        asset = "hero/product-2",
        facts = PictureFacts(2048, 2048, PictureKind.PACK_SHOT, Frac(0.41, 0.25, 0.18, 0.55), Color(0xEBF2F9))
    )
)

/** Calm: the first of Strideon's products alone, which every recorded answer shows whole as it is written. */
internal val calm = listOf(located("product 1", 375, 458, 595, 556))

/**
 * The plan of the recorded answer [name] (the test resource known-products/[name]) as the judging takes it to the fit of the windows:
 * expanded for the first of [pictures], mended, compiled under [id], with the fit of the words and the clearing of the full photographs.
 */
internal fun wordedAnswer(
    name: String,
    pictures: List<LabeledFacts>,
    id: String,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens
): AcceptedPlan {
    val answer = directedAnswerOf("/known-products/$name.json")
    val campaign = DirectionCampaign(answer.name, answer.idea, PlanType.DIAGONAL, pictures.first().facts.kind)
    val corrected = mendPlan(expandDirection(answer.direction, campaign).plan).plan
    val first = assertIs<PlanResult.Ok<Template>>(compilePlan(corrected, id)).value
    val meter = lawWordsMeter(formats, mapOf("en" to content), tokens, exampleFonts, pictures)
    val words = fitLawWords(AcceptedPlan(corrected, first), meter).accepted

    return clearFullPhotographs(words, formats, content, tokens, exampleFonts, pictures).accepted
}
