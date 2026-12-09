package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.builtInPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanGround
import io.github.clacy44.creative.pipeline.template.plan.concept.conceptProblems
import io.github.clacy44.creative.pipeline.template.plan.concept.conceptsFor
import io.github.clacy44.creative.pipeline.template.plan.concept.planTypeWord
import io.github.clacy44.creative.pipeline.template.plan.fit.fitPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureProblems
import io.github.clacy44.creative.pipeline.template.plan.rules.directionProblems
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.design.picture.designLook
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * The recorded answers that stand for a good answer in the job tests
 * (src/test/resources/layout-answers/good-<family>-golden.json), each proved here: it is a plan the studio reads, it is
 * not the studio's own design of its family, it keeps to the concept that the seeded campaign asks of that family (and
 * to the other grounds that a family is asked for in the job tests, [servedGrounds]), it passes the picture rules on
 * the seeded photographs once the studio has fitted zoom and focus (as the designer does before it judges), and the
 * proof passes. A fixture that stops being so would let a job test pass on an answer the designer refuses.
 */
@Tag("slow")
class LayoutGoldenAnswersTest {
    @TempDir
    lateinit var dir: Path

    /**
     * The fixture and the concept it answers: the family of its name, except the arch concept for the one with the wide
     * text area.
     */
    private val fixtures = listOf(
        "good-arch-golden" to "arch",
        "good-diagonal-golden" to "diagonal",
        "good-orbit-golden" to "orbit",
        "good-fullbleed-golden" to "fullbleed",
        "good-arch-wide-text-golden" to "arch",
        "good-diagonal-wide-text-golden" to "diagonal"
    )

    /**
     * The grounds each fixture has, besides the one its concept asks of it in the first request: the job tests answer a
     * request of any round with the fixture of its family.
     */
    private val servedGrounds = mapOf(
        "arch" to listOf(PlanGround.WINDOWED, PlanGround.FLAT),
        "diagonal" to listOf(PlanGround.SPLIT, PlanGround.FLAT),
        "orbit" to listOf(PlanGround.FLAT, PlanGround.WINDOWED),
        "fullbleed" to listOf(PlanGround.SPLIT, PlanGround.FADED, PlanGround.TINTED)
    )

    @Test
    fun `each golden answer is a plan of its family that is not the studio's own, keeps to its concept, passes the picture rules and the proof`() = runBlocking {
        val app = layoutApp(dir, ScriptedGemini { _, input, _ -> goodAnswerFor(input) })
        val context = app.layoutContext(GOLDEN)
        val look = app.designLook(context, send = false)
        assertEquals(PictureKind.PACK_SHOT, look.kind, "the seeded photograph of the first product is a pack shot")
        val concepts = conceptsFor(4, look.kind, context.proof.tokens)
        assertEquals(listOf("arch", "diagonal", "orbit", "fullbleed"), concepts.map { planTypeWord(it.family) })
        val formats = (builtInFormats() + context.proof.customFormats).distinctBy { it.id }
        val leftOut = mutableMapOf<String, Int>()
        for ((name, conceptFamily) in fixtures) {
            val text = recordedText(name)
            val accepted = (acceptPlan(text, "golden-$name") as? PlanResult.Ok)?.value ?: error("$name is not a plan the studio reads")
            val family = planTypeWord(accepted.plan.type)
            assertEquals(conceptFamily, family, name)
            assertNotEquals(
                planDigest(builtInPlan(family)!!),
                planDigest(accepted.plan),
                "$name is the studio's own $family design"
            )
            val concept = concepts.single { planTypeWord(it.family) == conceptFamily }
            assertEquals(emptyList(), conceptProblems(accepted.plan, concept), name)
            assertEquals(emptyList(), directionProblems(accepted.plan, concept), name)
            // The fixture answers any request that asks its family for one of these grounds (the ground a family is
            // asked for depends on the kind of photograph and on the round).
            for (ground in servedGrounds.getValue(family)) assertEquals(
                emptyList(),
                directionProblems(accepted.plan, concept.copy(ground = ground)),
                "$name: ${ground.word}"
            )
            // The designer sets zoom and focus of a pack shot's window before it judges the picture, and proves and
            // stores the fitted plan: so the fixture is judged fitted.
            val proofOf = context.proof
            val fitted = fitPlan(accepted, formats, context.marketContent, proofOf.tokens, proofOf.fonts, look.labeled).accepted
            assertEquals(
                emptyList(),
                pictureProblems(
                    fitted.template,
                    formats,
                    context.marketContent,
                    proofOf.tokens,
                    proofOf.fonts,
                    look.labeled
                ),
                name
            )
            val proof = app.layoutLibrary.prove(fitted, context)
            assertTrue(proof.passed, "$name: " + proof.problems)
            leftOut[name] = proof.dropped
        }
        // DesignStageTest answers the diagonal candidate with the wide-text diagonal so that a candidate other than the
        // first is the one adopted: it must leave out fewer than the arch (candidate 1) and than every other answer a
        // candidate is given there.
        val wide = leftOut.getValue("good-diagonal-wide-text-golden")
        for (name in listOf("good-arch-golden", "good-diagonal-golden", "good-orbit-golden")) assertTrue(
            wide < leftOut.getValue(name),
            "the wide-text diagonal leaves out $wide, $name leaves out " + leftOut.getValue(name)
        )
    }
}
