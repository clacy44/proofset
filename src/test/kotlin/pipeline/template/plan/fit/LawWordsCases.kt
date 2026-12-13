package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.ExampleBrand
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.ReferenceDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.fill.WordsMeter
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePicture
import io.github.clacy44.creative.pipeline.template.splitExamples
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.assertIs

/** The languages the cases of the fit of the words run in. */
internal val wordsLocales = listOf("en", "es-MX")

/**
 * What the studio knows of the picture of a product shown as a product over its backdrop (DesignPicture.kt): the cut-out's own
 * picture, of kind [PictureKind.PRODUCT], with the product's box in it. The picture rules and the fit's meter read the product through it.
 */
internal fun cutoutPictures(content: CreativeContent): List<LabeledFacts> {
    val cut = checkNotNull(content.product)
    val box = Frac(
        x = cut.x.toDouble() / cut.canvasWidth,
        y = cut.y.toDouble() / cut.canvasHeight,
        w = cut.width.toDouble() / cut.canvasWidth,
        h = cut.height.toDouble() / cut.canvasHeight
    )

    return listOf(LabeledFacts("product 1", cut.asset, PictureFacts(cut.canvasWidth, cut.canvasHeight, PictureKind.PRODUCT, box, null)))
}

/** The family each reference builds on: the family of the system plan that reproduces it. */
private fun familyOf(reference: ReferenceDirection): PlanType = when (reference.file) {
    "ref-4-curve" -> PlanType.ORBIT
    "ref-2-navy" -> PlanType.FULLBLEED
    else -> PlanType.DIAGONAL
}

/**
 * One case of the fit of the words: a reference direction, a seeded brand and a kind of picture (the photograph of its first
 * product with the product located in it, or the product cut out over its backdrop, each with the picture facts the studio gives it), with the plan the laws expand from the
 * direction, as the studio mends it, and the campaign's words in [wordsLocales].
 */
internal class WordsCase(
    val reference: ReferenceDirection,
    val brand: ExampleBrand,
    val cutout: Boolean
) {

    val name: String = "${reference.file} ${brand.id} ${if (cutout) "cutout" else "photograph"}"
    val formats = builtInFormats()

    private val product = brand.products.first()
    private val facts = measurePicture(ImageIO.read(Path.of(product.picture).toFile()))
    private val example = splitExamples.first { it.brand === brand }

    val copy: Map<String, CreativeContent> = wordsLocales.associateWith { locale ->
        if (cutout) example.content(locale) else brand.content(product, locale).copy(heroSubject = facts.heroSubject())
    }

    val pictures: List<LabeledFacts> =
        if (cutout) cutoutPictures(copy.getValue("en")) else listOf(LabeledFacts("product 1", "hero/" + product.id, facts))

    val id: String = "law-${reference.file}"

    /** The plan the laws write for the reference, before any correction. */
    val expanded: LayoutPlan = reference.answer.let { answer ->
        expandDirection(answer.direction, DirectionCampaign(answer.name, answer.idea, familyOf(reference), pictures.first().facts.kind)).plan
    }

    /** The plan as the judge hands it to the fill: the laws' plan after the studio's mend, compiled. */
    val given: AcceptedPlan = mendPlan(expanded).plan.let { plan ->
        AcceptedPlan(plan, assertIs<PlanResult.Ok<Template>>(compilePlan(plan, id)).value)
    }

    fun meter(fonts: FontRegistry = exampleFonts): WordsMeter = lawWordsMeter(formats, copy, brand.tokens, fonts, pictures)
}

/** Every reference direction on both seeded brands, with the photograph and with the cut-out product. */
internal fun wordsCases(): List<WordsCase> = referenceDirections.flatMap { reference ->
    exampleBrands.flatMap { brand -> listOf(false, true).map { cutout -> WordsCase(reference, brand, cutout) } }
}
