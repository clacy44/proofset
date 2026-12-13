package io.github.clacy44.creative.pipeline.template.plan.direct.codec

import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentFace
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentTarget
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.DirectedAnswer
import io.github.clacy44.creative.pipeline.template.plan.direct.model.HeadlineTilt
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.model.BadgeStyle
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderSide
import io.github.clacy44.creative.pipeline.template.plan.model.SeamRise
import io.github.clacy44.creative.pipeline.template.plan.model.SeamShape
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

/** The strict reader of the art direction: it refuses an answer that is not exactly the model, in a sentence that names the path. */
class DirectionStrictReaderTest {
    private val compact = Json.parseToJsonElement(referenceDirections.first().text).toString()
    private val digits = "write a whole number in digits only, with no fraction, exponent, plus sign or leading zero"

    private fun problemsOf(text: String): List<String> = assertIs<PlanResult.Refused>(decodeDirected(text), text).problems

    private fun problemOf(from: String, to: String): String {
        check(from in compact) { "anchor missing: $from" }

        return problemsOf(compact.replaceFirst(from, to)).single()
    }

    private fun direction(body: String) = "{\"name\":\"Plain\",\"idea\":\"\",\"direction\":$body}"

    @Test
    fun `all four reference directions are read, with the words they were written with`() {
        val answers = referenceDirections.associate { it.file to it.answer }
        assertEquals(setOf("ref-5-red", "ref-4-curve", "ref-3-flash", "ref-2-navy"), answers.keys)

        val red = answers.getValue("ref-5-red")
        assertEquals("Red Cut", red.name)
        assertEquals("red-geometric", red.direction.system)
        assertEquals(SeamShape.DIAGONAL, red.direction.seam?.shape)
        assertEquals(30, red.direction.seam?.lean)
        assertEquals(SeamRise.START, red.direction.seam?.rise)
        assertEquals(PictureTone.DEEP, red.direction.photo.tone)
        assertEquals(listOf(RiderKind.BAND, RiderKind.GHOST, RiderKind.OUTLINE), red.direction.riders.map { it.kind })
        assertEquals(RiderSide.ACROSS, red.direction.riders.last().side)
        assertEquals(AccentTarget.FIRST_WORD, red.direction.type.accent)

        val flash = answers.getValue("ref-3-flash").direction
        assertEquals(AccentFace.SCRIPT, flash.type.accentFace)
        assertNull(flash.riders.first().side)
        assertEquals(BadgeStyle.PILL, flash.badge?.shape)

        assertEquals(Arrangement.FULL, answers.getValue("ref-2-navy").direction.arrangement)
        assertEquals(PictureMask.NONE, answers.getValue("ref-4-curve").direction.photo.mask)
    }

    @Test
    fun `a direction may leave out every key that has a default, and a value that is its default is not written`() {
        val text = direction("{}")
        val answer = assertIs<PlanResult.Ok<DirectedAnswer>>(decodeDirected(text)).value
        assertEquals(DirectedAnswer("Plain", "", ArtDirection()), answer)
        assertEquals(text, encodeDirected(answer))
    }

    @Test
    fun `null is read for the keys that may be null, and refused for the others`() {
        val nulls = direction(
            "{\"seam\":null,\"badge\":null,\"system\":null,\"style\":null,\"density\":null,\"photo\":{\"strip\":null},\"riders\":[{\"kind\":\"echo\",\"color\":\"ink\",\"side\":null,\"opacity\":null}]}"
        )
        assertIs<PlanResult.Ok<DirectedAnswer>>(decodeDirected(nulls))
        assertEquals(
            listOf("Not valid layout data: $.direction.ground must be one of the words primary, secondary, accent, surface, ink, not null."),
            problemsOf(direction("{\"ground\":null}"))
        )
        assertEquals(
            listOf("Not valid layout data: $.direction.riders[0].kind must be one of the words band, ghost, outline, echo, swath, dots, not null."),
            problemsOf(direction("{\"riders\":[{\"kind\":null,\"color\":\"ink\"}]}"))
        )
    }

    @Test
    fun `the tilt of the headline is level when the type is empty, tilted reads back as tilted, and a word that is not one of the two is refused naming the path`() {
        val level = assertIs<PlanResult.Ok<DirectedAnswer>>(decodeDirected(direction("{\"type\":{}}"))).value
        assertEquals(HeadlineTilt.LEVEL, level.direction.type.tilt)
        assertEquals(level, assertIs<PlanResult.Ok<DirectedAnswer>>(decodeDirected(encodeDirected(level))).value)
        assertTrue("tilt" !in encodeDirected(level), "a level headline writes no key, so a stored direction keeps its text")

        val tilted = assertIs<PlanResult.Ok<DirectedAnswer>>(decodeDirected(direction("{\"type\":{\"tilt\":\"tilted\"}}"))).value
        assertEquals(HeadlineTilt.TILTED, tilted.direction.type.tilt)
        assertEquals(tilted, assertIs<PlanResult.Ok<DirectedAnswer>>(decodeDirected(encodeDirected(tilted))).value)
        assertTrue("\"tilt\":\"tilted\"" in encodeDirected(tilted), "a tilted headline writes its key")

        assertEquals(
            listOf("Not valid layout data: $.direction.type.tilt is \"slanted\", which is not one of: level, tilted."),
            problemsOf(direction("{\"type\":{\"tilt\":\"slanted\"}}"))
        )
    }

    @Test
    fun `a key given twice is refused, at the top and inside a rider`() {
        assertTrue(problemOf("{\"name\":\"Red Cut\"", "{\"name\":\"Red Cut\",\"name\":\"Other\"").startsWith("Not valid layout data: the key \"name\" is given twice"))
        assertTrue(problemOf("\"kind\":\"band\"", "\"kind\":\"band\",\"kind\":\"ghost\"").contains("given twice, at $.direction.riders[0].kind"))
    }

    @Test
    fun `an unknown key and a missing key are refused, naming the object and the path`() {
        assertEquals(
            "Not valid layout data: the top level has the key \"extra\", which is not one of: name, idea, direction.",
            problemOf("{\"name\":\"Red Cut\"", "{\"extra\":1,\"name\":\"Red Cut\"")
        )
        assertTrue(problemOf("\"arrangement\":\"split\"", "\"arrangement\":\"split\",\"mood\":\"calm\"").contains("$.direction has the key \"mood\""))
        assertEquals("Not valid layout data: $.direction.riders[0] is missing the key \"kind\".", problemOf("{\"kind\":\"band\",", "{"))
        assertEquals(
            listOf("Not valid layout data: the top level is missing the key \"direction\"."),
            problemsOf("{\"name\":\"Plain\",\"idea\":\"\"}")
        )
    }

    @Test
    fun `a word outside its list is refused with the words of the list, and a word that only resembles one too`() {
        assertEquals(
            "Not valid layout data: $.direction.arrangement is \"wide\", which is not one of: split, full, inset.",
            problemOf("\"arrangement\":\"split\"", "\"arrangement\":\"wide\"")
        )

        for (word in listOf("Split", "split ", "SPLIT", "splits"))
            problemOf("\"arrangement\":\"split\"", "\"arrangement\":\"$word\"")
    }

    @Test
    fun `the style and density words are read, and a word outside their lists is refused`() {
        val text = compact.replaceFirst("\"arrangement\":\"split\"", "\"arrangement\":\"split\",\"style\":\"photoLed\",\"density\":\"rich\"")
        val direction = assertIs<PlanResult.Ok<DirectedAnswer>>(decodeDirected(text)).value.direction
        assertEquals(Style.PHOTO_LED, direction.style)
        assertEquals(Density.RICH, direction.density)
        assertTrue(problemOf("\"arrangement\":\"split\"", "\"arrangement\":\"split\",\"style\":\"loud\"").contains("which is not one of: minimal, editorial, geometric, organic, bold, photoLed."))
        assertTrue(problemOf("\"arrangement\":\"split\"", "\"arrangement\":\"split\",\"density\":\"busy\"").contains("which is not one of: quiet, balanced, rich."))
    }

    @Test
    fun `a number or a text written as the other kind is refused`() {
        assertEquals("Not valid layout data: $.direction.seam.lean must be a whole number, not text.", problemOf("\"lean\":30", "\"lean\":\"30\""))
        assertEquals("Not valid layout data: $.direction.riders[0].color must be one of the words primary, secondary, accent, surface, ink, not a number.", problemOf("\"color\":\"accent\"", "\"color\":3"))
        assertEquals("Not valid layout data: $.name must be text, not a number.", problemOf("\"name\":\"Red Cut\"", "\"name\":3"))
        assertEquals(listOf("Not valid layout data: $.direction.riders must be a list, not an object."), problemsOf(direction("{\"riders\":{}}")))
    }

    @Test
    fun `a whole number with a fraction, a leading zero, an exponent or a plus sign is refused`() {
        assertEquals("Not valid layout data: $.direction.riders[0].at is \"35.5\"; $digits.", problemOf("\"at\":35", "\"at\":35.5"))
        assertEquals("Not valid layout data: $.direction.riders[0].at is \"035\"; $digits.", problemOf("\"at\":35", "\"at\":035"))
        assertEquals("Not valid layout data: $.direction.riders[0].at is \"3.5e1\"; $digits.", problemOf("\"at\":35", "\"at\":3.5e1"))
        assertEquals("Not valid layout data: $.direction.riders[0].at is \"+35\"; $digits.", problemOf("\"at\":35", "\"at\":+35"))
        assertEquals("Not valid layout data: $.direction.riders[0].at is outside the range of a whole number.", problemOf("\"at\":35", "\"at\":99999999999"))
    }

    @Test
    fun `text that is not JSON, text that is too long and nesting that is too deep are refused`() {
        assertTrue(problemsOf("not json").single().startsWith("Not valid layout data: "))
        assertEquals(
            listOf("The answer has ${MAX_DIRECTION_TEXT + 1} characters; at most $MAX_DIRECTION_TEXT are read."),
            problemsOf(" ".repeat(MAX_DIRECTION_TEXT + 1))
        )
        assertTrue(problemsOf("[".repeat(20) + "]".repeat(20)).single().contains("nested more than 16 levels deep"))
    }

    @Test
    fun `one fence of three backticks is removed and nothing else is cleaned up`() {
        val fenced = "```json\n" + referenceDirections.first().text + "\n```"
        assertIs<PlanResult.Ok<DirectedAnswer>>(decodeDirected(fenced))
        problemsOf("Here it is: " + referenceDirections.first().text)
        problemsOf(compact.replaceFirst("{", "{ // note\n"))
    }

    @Test
    fun `an answer is written back as it is read, in the order of the types`() {
        for (reference in referenceDirections) {
            val answer = reference.answer
            assertEquals(answer, assertIs<PlanResult.Ok<DirectedAnswer>>(decodeDirected(encodeDirected(answer))).value, reference.file)
        }
    }
}
