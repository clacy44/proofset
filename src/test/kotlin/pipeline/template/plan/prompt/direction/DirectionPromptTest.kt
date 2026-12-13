package io.github.clacy44.creative.pipeline.template.plan.prompt.direction

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.direct.codec.decodeDirected
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentFace
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentTarget
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AlignWord
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ButtonPlace
import io.github.clacy44.creative.pipeline.template.plan.direct.model.DEFAULT_LEAN
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ECHO_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.direct.model.GHOST_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.direct.model.LEAN_CHOICES
import io.github.clacy44.creative.pipeline.template.plan.direct.model.LineEnd
import io.github.clacy44.creative.pipeline.template.plan.direct.model.MAX_RIDERS
import io.github.clacy44.creative.pipeline.template.plan.direct.model.MIN_RIDER_LENGTH
import io.github.clacy44.creative.pipeline.template.plan.direct.model.PhotoShare
import io.github.clacy44.creative.pipeline.template.plan.direct.model.SquareSide
import io.github.clacy44.creative.pipeline.template.plan.direct.model.StripSide
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.model.UprightSide
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.DirectionCell
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.densitySentences
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.styleSentences
import io.github.clacy44.creative.pipeline.template.plan.fit.smallestWindowSentence
import io.github.clacy44.creative.pipeline.template.plan.model.BadgeStyle
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonIcon
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonShape
import io.github.clacy44.creative.pipeline.template.plan.model.EyebrowCase
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.HeadlineSize
import io.github.clacy44.creative.pipeline.template.plan.model.LogoSize
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderSide
import io.github.clacy44.creative.pipeline.template.plan.model.RiderWeight
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.SeamBulge
import io.github.clacy44.creative.pipeline.template.plan.model.SeamDepth
import io.github.clacy44.creative.pipeline.template.plan.model.SeamRise
import io.github.clacy44.creative.pipeline.template.plan.model.SeamShape
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.prompt.ASKED_IDEA_LENGTH
import io.github.clacy44.creative.pipeline.template.plan.prompt.planSystemPrompt
import io.github.clacy44.creative.pipeline.template.plan.prompt.planUserPrompt
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_NAME_LENGTH
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_NAME_LENGTH
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_OPACITY
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.serialization.serializer

/** The text a model reads when a candidate is asked for an art direction: the standing instructions and the request. */
class DirectionPromptTest {
    private val system = directionSystemPrompt()

    private val user = directionUserPrompt(directionBrief())

    private inline fun <reified E : Enum<E>> wordsOf(): List<String> =
        serializer<E>().descriptor.let { descriptor -> (0 until descriptor.elementsCount).map { descriptor.getElementName(it) } }

    @Test
    fun `the standing instructions are the same text every time and stay under 20 800 characters`() {
        assertEquals(directionSystemPrompt(), system)
        assertTrue(system.length < 20_800, "the standing instructions have ${system.length} characters")
    }

    @Test
    fun `the standing instructions name every word of every list the reader takes, in quotes`() {
        val all = listOf(
            wordsOf<Arrangement>(), wordsOf<LineEnd>(), wordsOf<SquareSide>(), wordsOf<StripSide>(), wordsOf<UprightSide>(), wordsOf<PhotoShare>(),
            wordsOf<PictureTone>(), wordsOf<PictureMask>(), wordsOf<SeamShape>(), wordsOf<SeamRise>(), wordsOf<SeamBulge>(), wordsOf<SeamDepth>(),
            wordsOf<RiderKind>(), wordsOf<RiderSide>(), wordsOf<RiderWeight>(), wordsOf<Role>(), wordsOf<TypeSet>(), wordsOf<AlignWord>(),
            wordsOf<AccentTarget>(), wordsOf<AccentFace>(), wordsOf<HeadlineSize>(), wordsOf<EyebrowCase>(), wordsOf<ButtonPlace>(),
            wordsOf<ButtonShape>(), wordsOf<ButtonIcon>(), wordsOf<FillRole>(), wordsOf<LogoSize>(), wordsOf<BadgeStyle>()
        ).flatten()

        for (word in all.distinct())
            assertTrue("\"$word\"" in system, word)
    }

    @Test
    fun `the standing instructions state the limits that the rules use, from their constants`() {
        val leans = LEAN_CHOICES.dropLast(1).joinToString(", ") + " or " + LEAN_CHOICES.last()

        for (fact in listOf(
            "$MIN_NAME_LENGTH to $MAX_NAME_LENGTH characters",
            "at most $ASKED_IDEA_LENGTH characters",
            "at most $MAX_RIDERS riders",
            "from $MIN_RIDER_LENGTH to 100",
            "from $MIN_OPACITY to $MAX_OPACITY in percent",
            "$GHOST_OPACITY for a ghost",
            "$ECHO_OPACITY for an echo",
            "one of $leans degrees",
            "it is $DEFAULT_LEAN when left out"
        ))
            assertTrue(fact in system, fact)
    }

    @Test
    fun `the standing instructions hold the specified sentences word for word`() {
        for (sentence in listOf(
            "You are the art director of a studio that makes advertising creatives. You write one art direction; the studio's laws turn it into a layout for every size, the banners and the story included.",
            "You decide the choices below. The studio decides every cell, size, line break, color value and the place of the logo, the badge and the product; never write them.",
            "Answer with one JSON object that has exactly the keys name, idea and direction, and nothing else.",
            "Write null for style, density and system, or leave them out: the studio writes them.",
            "A direction outside this candidate's style, density or cell is refused, and so is one that breaks a rule below."
        ))
            assertTrue(sentence in system, sentence)

        assertTrue(system.endsWith("Answer with one JSON object that has exactly the keys name, idea and direction, and nothing else. Write no explanation and no code fence."))
    }

    @Test
    fun `the standing instructions are not the plan's, with no grid, no cells and no plan keys`() {
        assertFalse("THE GRID" in system || "twelfths" in system, "a direction is not written in cells")
        assertFalse("headlineAccent" in system || "layouts:" in system, "a direction is not a plan")
        assertNotEquals(planSystemPrompt(), system)
    }

    @Test
    fun `the request names its brand and campaign exactly as the plain request does`() {
        val badge = listOf("2x1", "New")

        assertEquals(
            planUserPrompt(planBrief()).substringBefore("FORMATS, by shape"),
            directionUserPrompt(directionBrief(plan = planBrief())).substringBefore("FORMATS, by shape")
        )
        assertEquals(
            planUserPrompt(planBrief(pictures = listOf(packShotNote), badge = badge)).substringBefore("PICTURES"),
            directionUserPrompt(directionBrief(plan = planBrief(pictures = listOf(packShotNote), badge = badge))).substringBefore("PICTURES")
        )
    }

    @Test
    fun `the pictures carry the kind and the fit sentences and no window guide`() {
        val lines = user.lines()
        val at = lines.indexOf("PICTURES")
        val guide = checkNotNull(smallestWindowSentence(packShotFacts, AspectClass.TALL))

        assertTrue(at >= 0)
        assertEquals("picture 1, attached as image 1: product 1's photograph, 1200x1600.", lines[at + 1])
        assertEquals(packShotNote.facts.map { "  $it" }, lines.subList(at + 2, at + 2 + packShotNote.facts.size))
        assertFalse(guide in user)
        assertFalse("smallest window" in user)
    }

    @Test
    fun `the formats are listed by shape, each with the key of the direction that places the photograph`() {
        val lines = user.lines()

        for ((shape, key) in listOf(
            "skyscraper" to "photo.upright",
            "tall" to "photo.upright",
            "portrait" to "photo.upright",
            "square" to "photo.square",
            "landscape" to "photo.end",
            "wide" to "photo.end",
            "strip" to "photo.strip"
        ))
            assertTrue(lines.any { it.startsWith("$shape ($key): ") }, shape)

        assertTrue("1080x1920" in lines.single { it.startsWith("tall (") }, "the story is a tall size")
        assertFalse("1080x1920" in lines.single { it.startsWith("square (") })
    }

    @Test
    fun `the candidate is told its style, its density, its cell and the type sets it may use`() {
        val lines = user.lines()

        assertTrue("CANDIDATE 1 OF 3" in lines)
        assertTrue("style: geometric" in lines)
        assertTrue("density: rich" in lines)
        assertTrue(styleSentences(Style.GEOMETRIC).all { "  $it" in lines })
        assertTrue(densitySentences(Density.RICH).all { "  $it" in lines })
        assertTrue("  skeleton: a split with a diagonal edge" in lines)
        assertTrue("  riders: bands" in lines)
        assertTrue("  ground: a light ground" in lines)
        assertTrue("  photograph: photo.end \"end\" and photo.upright \"top\"" in lines)
        assertTrue("  type contrast: a word in the accent" in lines)
        assertTrue("type sets you may use: \"poster\", \"caps\", \"classic\"" in lines)
        assertTrue("A ground is light when its role is \"surface\", and it is dark otherwise." in user)
    }

    @Test
    fun `a candidate with no style and no density is told neither`() {
        val lines = directionUserPrompt(directionBrief(style = null, density = null, cell = DirectionCell())).lines().takeWhile { it != "WORKED DIRECTIONS" }

        assertFalse(lines.any { it.startsWith("style: ") || it.startsWith("density: ") || it.startsWith("This candidate's cell") })
        assertTrue("CANDIDATE 1 OF 3" in lines)
    }

    @Test
    fun `the other candidates and the worked directions are told in the specified words`() {
        for (sentence in listOf(
            "The other candidates of this request are listed below. Yours must differ from each of them in at least two of: skeleton, riders, ground, photograph position and type contrast. Your cell already does; keep to it.",
            "The studio also compares the layouts as they are built, size by size: where the photograph stands, how much of the frame it takes, where the words stand, and whether the headline is on the photograph. Color, riders, the badge and the seam's edge do not count there.",
            "photo.end lays 9 of the 17 sizes: the landscape, wide and strip sizes. Where a candidate below has your photo.end, set photo.share to \"compact\" or \"generous\", or the arrangement to \"inset\", so that those sizes are not one arrangement.",
            "Two directions written for other campaigns, in styles other than yours. They show the format only: do not copy their choices.",
            "layout 2: organic, a split with an arc edge, a dark ground",
            "layout 3: a plan of the arch family",
            "Answer with the art direction as one JSON object: name, idea and direction."
        ))
            assertTrue(sentence in user, sentence)

        assertTrue(user.trimEnd().endsWith("Answer with the art direction as one JSON object: name, idea and direction."))
        assertFalse("style: geometric, density" in user, "no worked direction is of the candidate's style")
    }

    @Test
    fun `the person's direction is quoted under the plain request's sentence`() {
        val lines = user.lines()
        val at = lines.indexOfFirst { it.startsWith("A person's direction, quoted.") }

        assertTrue(at > 0)
        assertEquals("\"make it feel like sunrise\"", lines[at + 1])
        assertFalse("A person's direction" in directionUserPrompt(directionBrief(plan = planBrief())))
    }

    @Test
    fun `a revision holds the direction as stored, keeps the style and density, and has no cell, sibling or worked direction`() {
        val text = directionUserPrompt(directionBrief(plan = planBrief(direction = "bigger headline"), revises = storedDirection, cell = DirectionCell()))
        val lines = text.lines()

        assertTrue(storedDirection in lines)
        assertTrue("THE DIRECTION TO REVISE" in lines)
        assertTrue("This is the direction of the layout the person is looking at, as the studio stored it. Your answer replaces it." in text)
        assertTrue("style: geometric" in lines)
        assertFalse("CANDIDATE 1 OF 3" in lines || "OTHER CANDIDATES" in lines || "WORKED DIRECTIONS" in lines)
        assertTrue(text.trimEnd().endsWith("Answer with ONE complete new direction as one JSON object: change what the person's direction asks and keep everything else of the direction above."))
    }

    @Test
    fun `the worked directions are written with no style, density or system, and read as directions`() {
        val worked = user.lines().filter { it.startsWith("{\"name\"") }

        assertEquals(2, worked.size)

        for (line in worked) {
            assertFalse("\"style\"" in line || "\"density\"" in line || "\"system\"" in line, line)
            assertIs<PlanResult.Ok<*>>(decodeDirected(line))
        }
    }

    @Test
    fun `the recorded texts are the ones written`() {
        val revision = directionUserPrompt(directionBrief(plan = planBrief(direction = "bigger headline"), revises = storedDirection, cell = DirectionCell()))

        readable("direction-system.txt", system)
        readable("direction-user.txt", user)

        if (recording()) {
            record("direction-system.sha256", sha256(system))
            record("direction-user.txt", user)
            record("direction-user-revision.txt", revision)
            return
        }

        assertEquals(recorded("direction-system.sha256"), sha256(system))
        assertEquals(recorded("direction-user.txt"), user)
        assertEquals(recorded("direction-user-revision.txt"), revision)
    }
}
