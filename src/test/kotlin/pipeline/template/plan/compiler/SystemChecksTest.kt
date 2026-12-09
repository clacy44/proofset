package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.SplitExample
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.exampleLocales
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanConcept
import io.github.clacy44.creative.pipeline.template.plan.concept.conceptProblems
import io.github.clacy44.creative.pipeline.template.plan.concept.conceptsFor
import io.github.clacy44.creative.pipeline.template.plan.concept.systemProblems
import io.github.clacy44.creative.pipeline.template.plan.concept.systemSpecs
import io.github.clacy44.creative.pipeline.template.plan.fill.WordsMeter
import io.github.clacy44.creative.pipeline.template.plan.fill.airyProblems
import io.github.clacy44.creative.pipeline.template.plan.fill.campaignMeter
import io.github.clacy44.creative.pipeline.template.plan.fill.fillPlan
import io.github.clacy44.creative.pipeline.template.plan.fill.smallHeadlineProblems
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.locatedAt
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePicture
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.directionProblems
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.pipeline.template.splitExamples
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Every system plan, as it ships, passes every check a model's plan must pass (the studio's judge, LayoutDesign.kt):
 * the written rules, the concept check for its own system, the airy check and the small-headline check measured with
 * the engine's own builds of both example brands in every language, and the fill rail changes it by no more than one
 * row or column in any area.
 */
class SystemChecksTest {
    private val examples: List<SplitExample> = exampleBrands.map { brand -> splitExamples.first { it.brand === brand } }

    private fun meterOf(example: SplitExample): WordsMeter =
        campaignMeter(
            builtInFormats(),
            exampleLocales.associateWith { example.content(it) },
            example.brand.tokens,
            exampleFonts
        )

    /**
     * The meters the fill of system [id] is measured with. Three systems lie over a cut-out product and are measured
     * with the example's cut-out over its backdrop; flash-script is the one system offered for a single uncut
     * photograph (SystemPicturesTest), so it is measured as it is filled for each of the brand's photographs, with
     * their facts: the fill never cuts the subject more.
     */
    private fun fillMetersOf(id: String, example: SplitExample): List<WordsMeter> =
        if (id != "flash-script") listOf(meterOf(example)) else example.brand.products.mapNotNull { product ->
            val facts = measurePicture(ImageIO.read(Path.of(product.picture).toFile())).let { if (product.id == "citrus-sparkling-water") it.locatedAt(Frac(0.415, 0.32, 0.17, 0.435)) else it }
            facts.subject?.let {
                campaignMeter(
                    builtInFormats(),
                    exampleLocales.associateWith { example.brand.content(product, it) },
                    example.brand.tokens,
                    exampleFonts,
                    listOf(LabeledFacts("product 1", "hero/${product.id}", facts))
                )
            }
        }

    private fun accepted(id: String): AcceptedPlan =
        assertIs<PlanResult.Ok<AcceptedPlan>>(
            acceptPlan(Files.readString(Path.of("src/main/resources/layouts/systems/$id.json")), "system-$id"),
            id
        ).value

    /** The concepts that carry the system [id], one for every kind of picture the system is offered for. */
    private fun conceptsOf(id: String): List<PlanConcept> = (PictureKind.entries + null).flatMap { kind ->
        conceptsFor(3, kind, exampleBrands.first().tokens, 0, TypeSet.entries, systemSpecs, cutOut = true).filter { it.system == id }
    }

    private fun areasOf(layout: ShapeLayout): List<Pair<String, Area?>> =
        listOf(
            "picture" to layout.picture?.area,
            "text" to layout.text.area,
            "legal" to layout.legal.area,
            "button" to layout.button.area,
            "badge" to layout.badge?.area
        )

    @Test
    fun `every system plan passes the rules, the concept check of its own system, the airy check and the small-headline check for both example brands in every language`() {
        val problems = mutableListOf<String>()

        for (spec in systemSpecs) {
            val plan = accepted(spec.id)
            problems += checkPlan(plan.plan).map { "${spec.id} rules: $it" }
            val concepts = conceptsOf(spec.id)
            assertTrue(concepts.isNotEmpty(), "positive control: ${spec.id} is offered for some picture")

            for (concept in concepts)
                problems += (conceptProblems(plan.plan, concept) + directionProblems(plan.plan, concept) + systemProblems(plan.plan, concept)).map { "${spec.id} concept ${concept.id}: $it" }

            problems += airyProblems(plan.plan).map { "${spec.id} airy: $it" }

            for (example in examples)
                problems += smallHeadlineProblems(plan, meterOf(example)).map { "${spec.id} ${example.brand.id}: $it" }
        }

        assertEquals(emptyList(), problems, problems.joinToString("\n"))
    }

    @Test
    fun `the fill rail leaves every system plan as it is, or changes no area by more than one row or column`() {
        val big = mutableListOf<String>()

        for (spec in systemSpecs) {
            val plan = accepted(spec.id)

            for (example in examples)
                for (meter in fillMetersOf(spec.id, example)) {
                    val filled = fillPlan(plan, meter)

                    for (mend in filled.mends)
                        println("SYSTEM-FILL ${spec.id} ${example.brand.id}: ${mend.sentence}")

                    for (shape in planShapes) {
                        val before = plan.plan.layouts[shape] ?: continue
                        val after = filled.accepted.plan.layouts[shape] ?: continue

                        for ((what, a) in areasOf(before)) {
                            val b = areasOf(after).first { it.first == what }.second

                            if (a == null || b == null) {
                                if (a != b)
                                    big += "${spec.id} ${example.brand.id} ${shape.word} $what: $a -> $b"

                                continue
                            }

                            val move = maxOf(abs(a.x - b.x), abs(a.y - b.y), abs(a.w - b.w), abs(a.h - b.h))

                            if (move > 1)
                                big += "${spec.id} ${example.brand.id} ${shape.word} $what: $a -> $b"
                        }
                    }
                }
        }

        assertEquals(emptyList(), big, big.joinToString("\n"))
    }
}
