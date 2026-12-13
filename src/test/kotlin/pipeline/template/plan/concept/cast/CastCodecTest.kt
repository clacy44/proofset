package io.github.clacy44.creative.pipeline.template.plan.concept.cast

import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.readPlan
import io.github.clacy44.creative.pipeline.template.plan.concept.CandidateCell
import io.github.clacy44.creative.pipeline.template.plan.direct.model.LineEnd
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.model.UprightSide
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.DirectionCell
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.GroundClass
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.PhotoPosition
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.RiderFamily
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.Skeleton
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.TypeContrast
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The reading of a cast answer (CastCodec.kt) and of an earlier design's cell (EarlierDesign.kt). */
class CastCodecTest {
    private val cell = """{"style":"bold","skeleton":"splitStraight","riders":["paint"],"ground":"dark","end":"start","upright":"top","contrast":"face","reason":"Loud."}"""

    private val answer = """{"cells":[$cell]}"""

    private fun refusal(text: String): String = assertIs<PlanResult.Refused>(decodeCast(text), text).problems.joinToString(" ")

    @Test
    fun `a fenced answer is read, and every key and word is the one the types name`() {
        val read = assertIs<PlanResult.Ok<CastAnswer>>(decodeCast("```json\n$answer\n```")).value

        assertEquals(boldPaint.copy(reason = "Loud."), read.cells.single())
        assertEquals(read, assertIs<PlanResult.Ok<CastAnswer>>(decodeCast(answer)).value)
    }

    @Test
    fun `an unknown key, a missing key, a word outside its list and a repeated key are refused with a sentence`() {
        assertTrue("which is not one of" in refusal(answer.replace("\"reason\":\"Loud.\"", "\"reason\":\"Loud.\",\"mood\":\"x\"")))
        assertTrue("missing the key \"reason\"" in refusal(answer.replace(",\"reason\":\"Loud.\"", "")))
        assertTrue("is \"glitter\", which is not one of" in refusal(answer.replace("\"paint\"", "\"glitter\"")))
        assertTrue("is \"SPLIT_ARC\", which is not one of" in refusal(answer.replace("splitStraight", "SPLIT_ARC")))
        assertTrue("is given twice" in refusal(answer.replace("\"style\":\"bold\"", "\"style\":\"bold\",\"style\":\"minimal\"")))
        assertTrue("must be a list" in refusal(answer.replace("[\"paint\"]", "\"paint\"")))
    }

    @Test
    fun `a text over the most characters is refused before it is looked at`() {
        val text = answer + " ".repeat(MAX_CAST_TEXT)

        assertEquals("The answer has ${text.length} characters; at most $MAX_CAST_TEXT are read.", refusal(text))
    }

    @Test
    fun `the schema names every key of a cell as required and every word of the enums`() {
        val text = castSchema.toString()

        val words = listOf("cells", "style", "skeleton", "riders", "ground", "end", "upright", "contrast", "reason")

        for (word in words + listOf("splitArc", "insetFramed", "paint", "tinted", "face", "bottom", "photoLed"))
            assertTrue("\"$word\"" in text, word)
    }

    @Test
    fun `the cell of a reference direction is read as an earlier design, and a plan with no direction or no style gives none`() {
        val reference = referenceDirections.first()
        val base = readPlan("src/main/resources/layouts/built-in/arch.json")
        val directed = base.copy(direction = reference.answer.direction.copy(style = Style.GEOMETRIC))
        val earlier = earlierDesignOf(directed, lightSurface)

        assertEquals(
            CandidateCell(
                Style.GEOMETRIC,
                DirectionCell(
                    skeleton = Skeleton.SPLIT_DIAGONAL,
                    riders = setOf(RiderFamily.BANDS),
                    ground = GroundClass.LIGHT,
                    position = PhotoPosition(LineEnd.END, UprightSide.TOP),
                    contrast = TypeContrast.WORD
                )
            ),
            earlier?.cell
        )
        assertNull(earlierDesignOf(base, lightSurface))
        assertNull(earlierDesignOf(base.copy(direction = reference.answer.direction), lightSurface))
    }
}
