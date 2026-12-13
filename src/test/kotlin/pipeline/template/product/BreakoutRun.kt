package io.github.clacy44.creative.pipeline.template.product

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.exampleLocales
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.floorUnroomed
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.fit.cutoutPictures
import io.github.clacy44.creative.pipeline.template.plan.fit.fitLawWords
import io.github.clacy44.creative.pipeline.template.plan.fit.fitPlan
import io.github.clacy44.creative.pipeline.template.plan.fit.lawWordsMeter
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.splitExamples
import kotlin.test.assertIs

/** The references of a loud style that cast a cut-out in a split, each with the style the studio stamps on it: the red cut (geometric) and the flash (bold). */
internal val breakoutReferences = listOf("ref-5-red" to Style.GEOMETRIC, "ref-3-flash" to Style.BOLD)

/**
 * A reference direction taken through the plan stages as the sheet takes it (LawSheetTest): the laws' expansion, the mend, the fit of the words and the
 * fit of the windows, for the cut-out of the first split example. [formats] are the built-in sizes; [accepted] is what the stages made of it, and [mends] every
 * mend they made. With [plain] the template the stages start from is read as the plan reads it ([Template.planReading]), without the product's crossing.
 */
internal class BreakoutRun(
    val formats: List<Format>,
    val pictures: List<LabeledFacts>,
    val accepted: AcceptedPlan,
    val mends: List<Mend>
) {

    /** The creative of the first split example at [format], built from [template], which is the plan's own unless given. */
    fun build(format: Format, template: Template = accepted.template): CreativeDocument =
        assertIs<BuildResult.Built>(
            buildDocument(template, format, splitExamples.first().content("en"), exampleBrands.first().tokens, exampleFonts),
            format.id
        ).document
}

/** The creative of the first split example at [format] as it is built before the words give the product room at the seam ([floorUnroomed]). */
internal fun BreakoutRun.buildUnroomed(format: Format, template: Template = accepted.template): CreativeDocument =
    assertIs<BuildResult.Built>(
        floorUnroomed(template, format, splitExamples.first().content("en"), exampleBrands.first().tokens, exampleFonts).second,
        format.id
    ).document

internal fun breakoutRun(file: String, style: Style, plain: Boolean = false): BreakoutRun {
    val brand = exampleBrands.first()
    val content = splitExamples.first().content("en")
    val formats = builtInFormats()
    val pictures = cutoutPictures(content)
    val reference = referenceDirections.first { it.file == file }
    val answer = reference.answer
    val direction = answer.direction.copy(style = style)
    val expanded = expandDirection(direction, DirectionCampaign(answer.name, answer.idea, PlanType.DIAGONAL)).plan
    val corrected = mendPlan(expanded)
    val compiled = assertIs<PlanResult.Ok<Template>>(compilePlan(corrected.plan, "break-$file"), file).value
    val meter = lawWordsMeter(formats, exampleLocales.associateWith { content }, brand.tokens, exampleFonts, pictures)
    val filled = fitLawWords(AcceptedPlan(corrected.plan, if (plain) compiled.planReading() else compiled), meter)
    val fitted = fitPlan(filled.accepted, formats, content, brand.tokens, exampleFonts, pictures)

    return BreakoutRun(formats, pictures, fitted.accepted, corrected.mends + filled.mends + fitted.mends)
}
