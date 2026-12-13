package io.github.clacy44.creative.pipeline.template.plan.prompt.cast

import io.github.clacy44.creative.pipeline.template.plan.concept.CandidateCell
import io.github.clacy44.creative.pipeline.template.plan.concept.cast.CastRules
import io.github.clacy44.creative.pipeline.template.plan.concept.cast.EarlierDesign
import io.github.clacy44.creative.pipeline.template.plan.concept.cast.castStyles
import io.github.clacy44.creative.pipeline.template.plan.concept.cellGridOf
import io.github.clacy44.creative.pipeline.template.plan.concept.splitSkeletons
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.LineEnd
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.model.UprightSide
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.DirectionCell
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.GroundClass
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.PhotoPosition
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.RiderFamily
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.Skeleton
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.TypeContrast
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.prompt.PROMPT_VERSION
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.directionBrief
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.directionUserPrompt
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.planBrief
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.readable
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.record
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.recorded
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.recording
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.sha256
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.serializer

/** The text a model reads when a request is cast: the standing instructions and the request. */
class CastPromptTest {
    private val light = setOf(Role.SURFACE)

    private val earlier = listOf(
        EarlierDesign(
            CandidateCell(
                Style.GEOMETRIC,
                DirectionCell(
                    Skeleton.SPLIT_DIAGONAL,
                    setOf(RiderFamily.BANDS),
                    GroundClass.LIGHT,
                    PhotoPosition(LineEnd.END, UprightSide.TOP),
                    TypeContrast.WORD
                )
            )
        ),
        EarlierDesign(
            CandidateCell(
                Style.PHOTO_LED,
                DirectionCell(
                    Skeleton.FULL_TINTED,
                    null,
                    GroundClass.TINTED,
                    PhotoPosition(LineEnd.START, UprightSide.BOTTOM),
                    TypeContrast.NONE
                )
            )
        )
    )

    private fun rules(
        count: Int = 3,
        style: Style? = null,
        density: Density? = null,
        earlier: List<EarlierDesign> = emptyList()
    ) = CastRules(count, style, density, 0, light, earlier, defaulted = false)

    private val brief = planBrief(direction = "make it feel like sunrise")

    private val system = castSystemPrompt()

    private val user = castUserPrompt(brief, rules(earlier = earlier), PictureKind.PACK_SHOT)

    private val riderWords = wordsOf<RiderFamily>()

    private fun occurrences(text: String, needle: String): Int = text.split(needle).size - 1

    /** [items] as a list in a sentence, as the prompts write them: "a", "a or b", "a, b or c". */
    private fun orList(items: List<String>): String =
        if (items.size <= 1) items.joinToString() else items.dropLast(1).joinToString(", ") + " or " + items.last()

    private fun quotedWords(words: List<String>): String = orList(words.map { "\"$it\"" })

    private inline fun <reified E : Enum<E>> wordsOf(): List<String> =
        serializer<E>().descriptor.let { descriptor -> (0 until descriptor.elementsCount).map { descriptor.getElementName(it) } }

    @Test
    fun `the standing instructions are the same text every time`() {
        assertEquals(castSystemPrompt(), system)
        assertEquals(castUserPrompt(brief, rules(earlier = earlier), PictureKind.PACK_SHOT), user)
    }

    @Test
    fun `every word of the enums that the answer writes appears in quotes`() {
        val answered = wordsOf<Skeleton>() + wordsOf<RiderFamily>() + wordsOf<GroundClass>() + wordsOf<TypeContrast>() +
            wordsOf<LineEnd>() + wordsOf<UprightSide>()

        for (word in answered)
            assertTrue("\"$word\"" in system, word)

        for (word in wordsOf<Style>())
            assertTrue("style \"$word\"" in user, word)
    }

    @Test
    fun `the standing instructions hold the specified sentences word for word`() {
        for (sentence in listOf(
            "You are the art director of a studio that makes advertising creatives.",
            "Before any layout is drawn, you cast the candidates of one request: you choose the system that each candidate is designed in, and a designer then writes one art direction inside each system.",
            "A system is a style and one value on each of five axes: skeleton, riders, ground, photograph position and type contrast.",
            "An empty list is no riders.",
            "Together, end and upright are the photograph position, which counts as one axis: two candidates differ in it when they differ in end or in upright.",
            "1. Each candidate's style is one of the styles that the request lists, and each of its values is one that the request lists under that style.",
            "2. When the request lists more than one style, no two candidates have the same style.",
            "Where the request's style and density leave at least as many skeletons as there are candidates, no two candidates share a skeleton, whatever their riders and grounds.",
            "5. The studio replaces a candidate that breaks rule 1, 2, 3 or 4 with a system of its own, chosen without reading the campaign. Rule 6 is not checked at the cast: the studio compares the layouts as they are built.",
            "6. No two candidates have the same photograph: their photo.end and photo.upright are not both the same.",
            "A full photograph whose product the words would cover is set in a window beside the words at photo.end, so it counts as a split at that end.",
            "The first candidate is the system that answers the campaign most directly.",
            "reason is one sentence of at most 120 characters that names what in the campaign led you to the candidate's system."
        ))
            assertTrue(sentence in system, sentence)

        assertTrue(system.endsWith("Answer with one JSON object that has exactly the key cells. cells is a list with one object for each candidate, in order, and each object has exactly the keys style, skeleton, riders, ground, end, upright, contrast and reason. Write no explanation and no code fence."))
    }

    @Test
    fun `every sentence that states the rule of a pair says it in the same plain words`() {
        val plain = "at least two of the five axes, and in at least one of skeleton, riders and ground"

        assertEquals(plain, DIFFERENCE)
        assertTrue("3. Any two candidates differ in $plain." in system)
        val already = "4. Each candidate differs from every design that the request lists as already made for this campaign in $plain."

        assertTrue(already in system)
        assertTrue("Each new candidate differs from each of these in $plain." in user)

        for (text in listOf(system, user))
            assertEquals(occurrences(text, "at least two of the five axes"), occurrences(text, plain))
    }

    @Test
    fun `the request lists the styles with the values of their grids, and only the styles that the person's choices allow`() {
        val minimal = listOf(
            "style \"minimal\"",
            "  skeleton: \"splitStraight\", \"insetRound\" or \"insetFramed\"",
            "  riders, for a split: [], [\"bands\"] or [\"rounds\"]",
            "  ground: \"light\" or \"dark\"",
            "  photograph position: end \"start\" or \"end\", upright \"top\" or \"bottom\"",
            "  contrast: \"none\" or \"line\""
        ).joinToString("\n", postfix = "\n")
        val photoLed = listOf(
            "style \"photoLed\"",
            "  skeleton: \"fullTinted\" or \"fullScrim\"",
            "  riders: [], because no skeleton of this style is a split",
            "  ground: \"dark\" or \"tinted\"",
            "  photograph position: end \"start\" or \"end\", upright \"top\" or \"bottom\"",
            "  contrast: \"none\", \"line\", \"word\" or \"face\""
        ).joinToString("\n", postfix = "\n")

        assertTrue(minimal in user)
        assertTrue(photoLed in user)

        val bold = castUserPrompt(brief, rules(style = Style.BOLD), null)

        assertTrue("The person chose the style \"bold\" for every candidate." in bold)
        assertEquals(1, Regex("^style \"", RegexOption.MULTILINE).findAll(bold).count())

        val rich = castUserPrompt(brief, rules(density = Density.RICH), null)
        val offered = Regex("^style \"(\\w+)\"", RegexOption.MULTILINE).findAll(rich).map { it.groupValues[1] }.toList()

        assertTrue("The person chose the density \"rich\" for every candidate, and the values below already keep to it." in rich)
        assertEquals(castStyles(rules(density = Density.RICH)).map { it.name.lowercase().replace("_led", "Led") }, offered)
        assertFalse("minimal" in offered)
    }

    @Test
    fun `every style's lines equal the lists of its grid`() {
        for (style in Style.entries) {
            val grid = cellGridOf(style, null, light)
            val lines = user.substringAfter("style \"${wordsOf<Style>()[style.ordinal]}\"\n").lines().take(5)
            val splits = grid.skeletons.filter { it in splitSkeletons }
            val riders = grid.riders.filter { set -> splits.any { set in grid.ridersFor(it) } }.map { set -> set.sortedBy { it.ordinal }.joinToString(",", "[", "]") { "\"${riderWords[it.ordinal]}\"" } }

            assertEquals("  skeleton: " + quotedWords(grid.skeletons.map { wordsOf<Skeleton>()[it.ordinal] }), lines[0], style.name)
            assertTrue(lines[1] == "  riders, for a split: " + orList(riders) || lines[1].startsWith("  riders: []"), style.name)
            assertEquals("  ground: " + quotedWords(grid.grounds.map { wordsOf<GroundClass>()[it.ordinal] }), lines[2], style.name)
            assertEquals("  contrast: " + quotedWords(grid.contrasts.map { wordsOf<TypeContrast>()[it.ordinal] }), lines[4], style.name)
        }
    }

    @Test
    fun `ALREADY MADE appears only with earlier designs, each by its number and its cell, with no name`() {
        assertFalse("ALREADY MADE" in castUserPrompt(brief, rules(), PictureKind.SCENE))
        assertTrue("\nALREADY MADE FOR THIS CAMPAIGN\n" in user)
        assertTrue("design 1: style \"geometric\", skeleton \"splitDiagonal\", riders [\"bands\"], ground \"light\", end \"end\", upright \"top\", contrast \"word\"" in user)
        assertTrue("design 2: style \"photoLed\", skeleton \"fullTinted\", riders [], ground \"tinted\", end \"start\", upright \"bottom\", contrast \"none\"" in user)
    }

    @Test
    fun `the brand and the campaign are the direction request's, word for word, and the person's direction is quoted`() {
        val direction = directionUserPrompt(directionBrief(plan = brief))
        val shared = direction.substringBefore("\n\nFORMATS")

        assertTrue(shared.startsWith("BRAND\n"))
        assertTrue(user.startsWith(shared + "\n\nPICTURES\n"))
        assertTrue("A person's direction, quoted." in user)
        assertTrue("\"make it feel like sunrise\"" in user)
        assertFalse("A person's direction" in castUserPrompt(planBrief(), rules(), null))
    }

    @Test
    fun `the kind of the first photograph and the number of candidates are told`() {
        assertTrue("The first product's photograph is a pack shot: the product stands on a plain ground." in user)
        assertTrue("The campaign has no photograph yet." in castUserPrompt(brief, rules(), null))
        val scene = castUserPrompt(brief, rules(), PictureKind.SCENE)

        assertTrue("The first product's photograph is a scene: the product is part of a photographed setting." in scene)
        assertTrue("candidates: 3" in user)
        assertTrue(user.endsWith("Answer with the cast as one JSON object: cells, one for each of the 3 candidates, in order."))
        val single = castUserPrompt(brief, rules(count = 1), null)

        assertTrue(single.endsWith("Answer with the cast as one JSON object: cells, one for the candidate."))
    }

    @Test
    fun `the cast's instructions have a version of their own, which the plan's version does not follow`() {
        assertEquals(
            4,
            CAST_PROMPT_VERSION,
            "version 4 (no two candidates have the same photograph position, and a full photograph whose product the words would cover counts as a split at photo.end), after version 3 (no two candidates share a skeleton where the style leaves enough), after version 2 (earlier designs are told by number, never by a name a model wrote) and version 1 (the cast of a request by the model, checked by the studio)"
        )
        assertEquals(23, PROMPT_VERSION)
    }

    @Test
    fun `a cut-out campaign of two or more candidates is told one candidate has a toned backdrop, and no other request is`() {
        val sentence = "The first photograph is a product cut out over its own backdrop, so one candidate, chosen by the studio after the cast, has a toned backdrop: the backdrop is black and white and the cut-out product stays in its colors on top."
        val cutOut = CastRules(3, null, null, 0, setOf(Role.SURFACE), cutOut = true)

        assertEquals(1, Regex(Regex.escape(sentence)).findAll(castUserPrompt(brief, cutOut, PictureKind.PRODUCT)).count())
        assertFalse(sentence in castUserPrompt(brief, CastRules(1, null, null, 0, setOf(Role.SURFACE), cutOut = true), PictureKind.PRODUCT), "one candidate: none is stamped")
        assertFalse(sentence in castUserPrompt(brief, CastRules(3, null, null, 0, setOf(Role.SURFACE)), PictureKind.SCENE), "positive control: a scene is told nothing")
    }

    @Test
    fun `the recorded texts are the ones written`() {
        readable("cast-system.txt", system)
        readable("cast-user.txt", user)

        if (recording()) {
            record("cast-system.sha256", sha256(system))
            record("cast-user.txt", user)
            return
        }

        assertEquals(recorded("cast-system.sha256"), sha256(system))
        assertEquals(recorded("cast-user.txt"), user)
    }
}
