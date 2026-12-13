package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.fill.airyProblems
import io.github.clacy44.creative.pipeline.template.plan.fill.campaignMeter
import io.github.clacy44.creative.pipeline.template.plan.fill.smallHeadlineProblems
import io.github.clacy44.creative.pipeline.template.plan.fit.fitLawWords
import io.github.clacy44.creative.pipeline.template.plan.fit.fitPlan
import io.github.clacy44.creative.pipeline.template.plan.fit.lawWordsMeter
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPictures
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofCampaign
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureProblems
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import kotlin.test.assertIs
import kotlinx.coroutines.runBlocking

/** One finding of the studio's checks: the check that made it, the shape it is about and its sentence; [key] is what two findings are compared by. */
internal class TiltFinding(
    val check: String,
    val shapeWord: String?,
    val sentence: String
) {

    val key: String get() = "$check|$shapeWord|$sentence"
}

/** A plan as the studio's own pipeline leaves it: the accepted plan, the mends made on the way and every finding it still has. */
internal class TiltJudged(
    val accepted: AcceptedPlan,
    val mends: List<Mend>,
    val findings: List<TiltFinding>
)

/** The brand's side of a judging: its tokens, the words of the first language, the words of every language and the pictures. */
internal class TiltWorld(
    val tokens: BrandTokens,
    val content: CreativeContent,
    val copy: Map<String, CreativeContent>,
    val pictures: List<LabeledFacts>
)

/**
 * The studio's own pipeline for [plan] as LawSheetTest runs it: the mends of the plan, the fit of the words (fitLawWords, with the words of every
 * language), the fit of the windows, the picture mend, and the findings of the airy check, the small headline check, the picture rules and the
 * proof, which builds every size with the engine's own decision about the angle.
 */
internal fun judgedPlan(plan: LayoutPlan, id: String, world: TiltWorld): TiltJudged {
    val formats = builtInFormats()
    val corrected = mendPlan(plan)
    val first = assertIs<PlanResult.Ok<Template>>(compilePlan(corrected.plan, id), id).value
    val meter = campaignMeter(formats, mapOf("en" to world.content), world.tokens, exampleFonts, world.pictures)
    val wordsMeter = lawWordsMeter(formats, world.copy, world.tokens, exampleFonts, world.pictures)
    val filled = fitLawWords(AcceptedPlan(corrected.plan, first), wordsMeter)
    val fitted = fitPlan(filled.accepted, formats, world.content, world.tokens, exampleFonts, world.pictures)
    val faults = pictureProblems(fitted.accepted.template, formats, world.content, world.tokens, exampleFonts, world.pictures)
    val mended = if (faults.isEmpty()) null else mendPictures(fitted.accepted, formats, world.content, world.tokens, exampleFonts, world.pictures)
    val accepted = mended?.accepted ?: fitted.accepted
    val campaign = ProofCampaign(world.tokens, exampleFonts, listOf("en"), emptyList(), mapOf("en" to world.content))
    val proof = runBlocking { proveTemplate(accepted.template, campaign) }
    val findings = buildList {
        airyProblems(accepted.plan).forEach { add(TiltFinding("airy", it.substringBefore(' '), it)) }
        smallHeadlineProblems(accepted, meter).forEach { add(TiltFinding("small headline", it.substringBefore(' '), it)) }
        pictureProblems(accepted.template, formats, world.content, world.tokens, exampleFonts, world.pictures)
            .forEach { add(TiltFinding("picture", it.substringBefore(' '), it)) }
        proof.faults.forEach { add(TiltFinding("proof", it.shape?.word, it.sentence)) }
    }

    return TiltJudged(accepted, corrected.mends + filled.mends + mended?.mends.orEmpty(), findings)
}

/** The findings of [tilted] that [level] does not have: compared whole, by check, shape and sentence, for every kind. */
internal fun newFindings(tilted: TiltJudged, level: TiltJudged): List<TiltFinding> {
    val had = level.findings.map { it.key }.toSet()

    return tilted.findings.filter { it.key !in had }
}

/** The caption of a tile that shows [document]: the angle where the headline is turned, the note where it stayed level. */
internal fun tiltCaption(document: CreativeDocument): String {
    val headline = document.layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == "headline" }

    return if (headline != null && headline.rotation != 0.0) "headline ${headline.rotation}°" else document.origin?.tiltNote.orEmpty()
}

/** The sizes in [formats] where [template] asked for the angle and kept the headline level, each with the note that says why. */
internal fun leveledSizes(template: Template, formats: List<Format>, content: CreativeContent, tokens: BrandTokens): List<String> = formats.mapNotNull { format ->
    (buildDocument(template, format, content, tokens, exampleFonts) as? BuildResult.Built)?.document?.origin?.tiltNote?.let { format.id + ": " + it }
}

/** The ids of the sizes in [formats] at which [template] turns its headline, with the template's own engine. */
internal fun turnedSizes(template: Template, formats: List<Format>, content: CreativeContent, tokens: BrandTokens): List<String> = formats.filter { format ->
    (buildDocument(template, format, content, tokens, exampleFonts) as? BuildResult.Built)?.document?.let { tiltCaption(it).startsWith("headline") } == true
}.map { it.id + " (" + aspectClassOf(format = it).word + ")" }
