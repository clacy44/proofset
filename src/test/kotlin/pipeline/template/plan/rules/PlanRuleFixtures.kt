package io.github.clacy44.creative.pipeline.template.plan.rules

import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.template.ExampleBrand
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.builtInTemplateIds
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.builtInPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanOk
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.brand
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.word
import io.github.clacy44.creative.pipeline.template.plan.compiler.goodPlanFiles
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.compiler.readPlan
import io.github.clacy44.creative.pipeline.template.plan.fit.fitPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.planFamilyIds
import io.github.clacy44.creative.pipeline.template.plan.proof.SLIVER_MIN_LENGTH
import io.github.clacy44.creative.pipeline.template.plan.proof.isStub
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Measured
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PICTURE_MAX_WORDS_LINE
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PICTURE_MIN_BUTTON_CONTRAST
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePicture
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePictureRules
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measured
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureProblems
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

// What the tests of the line and button rules (PlanLineRuleTest, PlanButtonRuleTest) share: the seeded pack shot, the
// sentences of the picture rules for one design, and every design on file that neither of the rules may refuse.

private const val RULE_PACK_SHOT_FILE = "examples/migasol/assets/hot-cake-mix/reference.png"

private const val LIVE_RUN_FOLDER = "src/test/resources/layout-live-run"

/** The scene of the live runs of Larkwell: a can of citrus sparkling water, whose box was located, not measured. */
internal val citrusCan = LabeledFacts(
    "product 1",
    "hero/citrus-sparkling-water",
    PictureFacts(2048, 2048, PictureKind.SCENE, Frac(0.418, 0.321, 0.165, 0.429), null)
)

/** The seeded pack shot of MigaSol's pancake mix, measured. */
internal val rulePackShot: PictureFacts by lazy { measurePicture(ImageIO.read(Path.of(RULE_PACK_SHOT_FILE).toFile())) }

internal fun rulePictures(): List<LabeledFacts> = listOf(LabeledFacts("product 1", "hero/hot-cake-mix", rulePackShot))

/**
 * The sentences of the picture rules for [template] in every preset size, built for [brand]'s colors (or [tokens]) and
 * its words in [locale].
 */
internal fun ruleSentences(
    template: Template,
    brand: ExampleBrand = migasol,
    tokens: BrandTokens = brand.tokens,
    pictures: List<LabeledFacts> = rulePictures(),
    locale: String = "en"
): List<String> = pictureProblems(
    template,
    builtInFormats(),
    proofCampaignOf(brand).copy.getValue(locale),
    tokens,
    exampleFonts,
    pictures
)

/** The first sentence word of a plan's picture rules for the shape [word]: the sentences about one shape only. */
internal fun List<String>.inShape(word: String): List<String> = filter { it.startsWith("$word ") }

private fun jsonFilesIn(folder: String): List<Path> = Files.list(Path.of(folder)).use { s -> s
    .filter { it.toString().endsWith(".json") }
    .sorted()
    .toList() }

/**
 * The plan of an answer file the product stored: its "answer" text, which is a plan, or null for a file whose answer is
 * not one the studio reads.
 */
private fun answerPlanOf(file: Path): LayoutPlan? {
    val answer = runCatching { Json
        .parseToJsonElement(Files.readString(file))
        .jsonObject["answer"]
        ?.jsonPrimitive
        ?.content }.getOrNull() ?: return null
    return (decodePlan(answer) as? PlanOk)?.value
}

/**
 * A design on file: its [name] says where it is kept. A design that came from a plan holds the [plan] as well, which
 * the studio fits to the picture before it measures it.
 */
internal class DesignOnFile(
    val name: String,
    val template: Template,
    val plan: LayoutPlan? = null
)

/**
 * Every design the rules must leave alone: the four built-in templates, the four built-in plans, the plans written by
 * hand for the tests, every plan under src/test/resources/layout-plans, the plans of the live batch, and the answers
 * the product stored (src/test/resources/layout-answers) that hold a plan the studio reads. The plan of a real run that
 * a rule must refuse is kept apart, in src/test/resources/layout-live-run, and so are the plans that are faulty on
 * purpose, the inputs of the corrections (src/test/resources/layout-mend: PlanMendTest, PlanInsetsTest).
 */
internal fun designsOnFile(): List<DesignOnFile> {
    val designs = mutableListOf<DesignOnFile>()
    builtInTemplateIds.forEach { designs += DesignOnFile("built-in template $it", checkNotNull(builtInTemplate(it))) }
    planFamilyIds.forEach { id -> checkNotNull(builtInPlan(id)).let { designs += DesignOnFile("built-in plan $id", compiled(it), it) } }
    goodPlanFiles.forEach { file -> readPlan(file).let { designs += DesignOnFile(file, compiled(it), it) } }
    for (file in jsonFilesIn("src/test/resources/layout-plans") + jsonFilesIn("src/test/resources/layout-live-batch")) {
        val plan = (decodePlan(Files.readString(file)) as? PlanOk)?.value ?: continue
        (compilePlan(plan, "made-test") as? PlanOk)?.let { designs += DesignOnFile(file.toString().replace('\\', '/'), it.value, plan) }
    }
    for (file in jsonFilesIn("src/test/resources/layout-answers")) {
        val plan = answerPlanOf(file) ?: continue
        (compilePlan(plan, "made-test") as? PlanOk)?.let { designs += DesignOnFile(file.toString().replace('\\', '/'), it.value, plan) }
    }
    assertTrue(designs.size >= 30, "the designs on file are not found: ${designs.size}")
    return designs
}

/** The plan of the real run in [LIVE_RUN_FOLDER] called [name]. */
internal fun liveRunPlan(name: String): LayoutPlan = readPlan("$LIVE_RUN_FOLDER/$name.json")

/**
 * The rules of the picture stage that no design on file may be refused by, which [designsRefusedFor] scans for; STUB is
 * the cut shape of PlanSliverRuleTest.
 */
internal enum class PictureRule { LINE, BUTTON, STUB, SLIVER, WORDS_LINE }

/**
 * [design] as the studio measures it for [brand] in the words of [locale]: a design that came from a plan is fitted to
 * [pictures] first (fitPlan, which the designer runs before the picture rules), a built-in template and a design with
 * no photograph are measured as they are.
 */
internal fun fittedFor(
    design: DesignOnFile,
    brand: ExampleBrand,
    pictures: List<LabeledFacts>,
    locale: String = "en"
): Template {
    val plan = design.plan
    if (plan == null || pictures.isEmpty()) return design.template
    val copy = proofCampaignOf(brand).copy.getValue(locale)
    return fitPlan(AcceptedPlan(plan, design.template), builtInFormats(), copy, brand.tokens, exampleFonts, pictures).accepted.template
}

/**
 * What [rule] refuses in everything [measured] holds, as "shape name" (the words a sentence starts with), with the
 * limits of heroFindings and buttonFinding.
 */
internal fun refusedBy(rule: PictureRule, measured: Measured): List<String> = when (rule) {
    PictureRule.LINE -> measured.heroes.mapNotNull { m -> m.crossedBy?.let { "${m.shape.word} $it" } }
    PictureRule.BUTTON -> measured.buttons.filter { it.ratio < PICTURE_MIN_BUTTON_CONTRAST }.map { "${it.shape.word} ${it.name}" }
    PictureRule.STUB -> measured.cuts.filter { it.isStub() }.map { "${it.shape.word} ${it.name}" }
    PictureRule.SLIVER -> measured.slivers.filter { it.length >= SLIVER_MIN_LENGTH }.map { "${it.shape.word} ${it.what}" }
    PictureRule.WORDS_LINE -> measured.wordsLines.filter { it.cells >= PICTURE_MAX_WORDS_LINE }.map { "${it.shape.word} ${it.line}" }
}

/**
 * The designs on file that [rule] refuses, as "design (brand) shape name", under both example brands, with the seeded
 * pack shot and without a photograph. Every size is measured (measurePictureRules), not the capped sentences of
 * pictureProblems, so a finding the cap of eight would cut is found too.
 */
internal fun designsRefusedFor(rule: PictureRule): List<String> = designsOnFile().flatMap { design ->
    exampleBrands.flatMap { brand ->
        listOf(rulePictures(), emptyList()).flatMap { pictures ->
            val copy = proofCampaignOf(brand).copy.getValue("en")
            val measured = measurePictureRules(
                fittedFor(design, brand, pictures),
                builtInFormats(),
                copy,
                brand.tokens,
                exampleFonts,
                pictures
            )
            refusedBy(rule, measured).map { "${design.name} (${brand.id}) $it" }
        }
    }
}.distinct().sorted()
