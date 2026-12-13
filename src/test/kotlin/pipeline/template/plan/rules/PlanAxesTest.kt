package io.github.clacy44.creative.pipeline.template.plan.rules

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.word
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.isMark
import io.github.clacy44.creative.pipeline.template.plan.compiler.planText
import io.github.clacy44.creative.pipeline.template.plan.compiler.readPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanConcept
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanGround
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanMotif
import io.github.clacy44.creative.pipeline.template.plan.concept.checkedGroundsOfFamily
import io.github.clacy44.creative.pipeline.template.plan.concept.conceptProblems
import io.github.clacy44.creative.pipeline.template.plan.concept.conceptsFor
import io.github.clacy44.creative.pipeline.template.plan.concept.groundIsChecked
import io.github.clacy44.creative.pipeline.template.plan.concept.groundSentence
import io.github.clacy44.creative.pipeline.template.plan.concept.groundsOfFamily
import io.github.clacy44.creative.pipeline.template.plan.concept.motifPreference
import io.github.clacy44.creative.pipeline.template.plan.concept.motifSentence
import io.github.clacy44.creative.pipeline.template.plan.concept.planTypeWord
import io.github.clacy44.creative.pipeline.template.plan.concept.textureMotifs
import io.github.clacy44.creative.pipeline.template.plan.concept.wordsOfMotif
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.Picture
import io.github.clacy44.creative.pipeline.template.plan.model.PictureFocus
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The motif and the ground of a concept: how candidates are given them, what the model is told of them and what the
 * check refuses.
 */
class PlanAxesTest {
    private val roomy = listOf(AspectClass.SQUARE, AspectClass.PORTRAIT, AspectClass.LANDSCAPE)

    private fun conceptOf(motif: PlanMotif?, ground: PlanGround?) = conceptsFor(
        1,
        PictureKind.PACK_SHOT,
        migasol.tokens
    ).single().copy(motif = motif, ground = ground)

    /** The plan with [change] applied to the layout of every shape. */
    private fun everywhere(plan: LayoutPlan = basePlan, change: (ShapeLayout) -> ShapeLayout) = planShapes.fold(plan) { acc, shape -> acc.withShape(shape, change) }

    private fun onRoomy(plan: LayoutPlan = basePlan, change: (ShapeLayout) -> ShapeLayout) = roomy.fold(plan) { acc, shape -> acc.withShape(shape, change) }

    private fun panel(shape: PanelShape, area: Area = Area(0, 0, 4, 4), opacity: Int = 100, over: Boolean = true) = Panel(shape, area, Role.ACCENT, opacity, over)

    private fun picture(area: Area, mask: PictureMask = PictureMask.NONE) = Picture(area, mask, PictureFocus.CENTER, 100)

    private fun problems(plan: LayoutPlan, motif: PlanMotif?, ground: PlanGround?) = axisProblems(plan, conceptOf(motif, ground))

    // ---- the assignment ----

    @Test
    fun `three candidates of a request differ on the motif and on the ground, for a pack shot and for a scene`() {
        for (kind in listOf(PictureKind.PACK_SHOT, PictureKind.SCENE)) {
            val concepts = conceptsFor(3, kind, migasol.tokens)
            assertEquals(3, concepts.map { it.motif }.toSet().size, "$kind motifs " + concepts.map { it.motif })
            assertEquals(3, concepts.map { it.ground }.toSet().size, "$kind grounds " + concepts.map { it.ground })
            assertTrue(concepts.all { it.motif != null && it.ground != null })
        }
    }

    @Test
    fun `the first candidate of each family takes the motif and the ground the family prefers, in the order of preference`() {
        val pack = conceptsFor(3, PictureKind.PACK_SHOT, migasol.tokens)
        assertEquals(listOf("arch", "diagonal", "orbit"), pack.map { planTypeWord(it.family) })
        // The orbit family prefers ROUNDS, then RAYS (motifPreference); the arch candidate has taken ROUNDS, and RAYS is
        // of the same style as ROUNDS, so with no style asked (three candidates, three styles) the orbit candidate takes
        // its next motif of another style: TICKET.
        assertEquals(listOf(PlanMotif.ROUNDS, PlanMotif.BANDS, PlanMotif.TICKET), pack.map { it.motif })
        assertEquals(listOf(PlanGround.WINDOWED, PlanGround.SPLIT, PlanGround.FLAT), pack.map { it.ground })
        val scene = conceptsFor(3, PictureKind.SCENE, migasol.tokens)
        assertEquals(listOf("fullbleed", "diagonal", "arch"), scene.map { planTypeWord(it.family) })
        // The diagonal asks for bands, which is of the same style as the full-bleed's triangles, so with no style asked
        // it takes its next motif of another style: rays. The arch asks for rounds, but a round of three with no texture
        // motif gives its last candidate the first one of the arch family that is left: print.
        assertEquals(listOf(PlanMotif.TRIANGLES, PlanMotif.RAYS, PlanMotif.PRINT), scene.map { it.motif })
        assertEquals(listOf(PlanGround.FADED, PlanGround.SPLIT, PlanGround.WINDOWED), scene.map { it.ground })
    }

    @Test
    fun `four candidates differ on the motif, and a campaign with no photograph has the flat ground for every candidate but a full-bleed one, which has none`() {
        val four = conceptsFor(4, PictureKind.PACK_SHOT, migasol.tokens)
        assertEquals(4, four.map { it.motif }.toSet().size)
        assertEquals(4, four.map { it.ground }.toSet().size)
        val none = conceptsFor(3, null, migasol.tokens)
        // The order with no photograph is arch, diagonal, fullbleed: a full-bleed photograph covers most of the page,
        // so no flat ground is asked of it.
        assertEquals(listOf(PlanGround.FLAT, PlanGround.FLAT, null), none.map { it.ground })
        assertEquals(listOf("arch", "diagonal", "fullbleed"), none.map { planTypeWord(it.family) })
        assertEquals(3, none.map { it.motif }.toSet().size)
        assertEquals(6, conceptsFor(6, PictureKind.PACK_SHOT, migasol.tokens).size)
    }

    @Test
    fun `a concept built without the axes asks for neither, and a plan of any motif and ground has no axis problem against it`() {
        val plain = PlanConcept("arch-1", PlanType.ARCH, Role.SURFACE, FillRole.ACCENT, "brief")
        assertEquals(null, plain.motif)
        assertEquals(null, plain.ground)
        assertEquals(emptyList(), axisProblems(basePlan, plain))
    }

    // ---- what the model is told ----

    @Test
    fun `the sentences of a motif and a ground are in plain words with the motif's words`() {
        assertTrue("bands: use at least two of slantUp, slantDown, bandUp, bandDown, cornerTopLeft, cornerTopRight, cornerBottomLeft, cornerBottomRight, bandUpOutline, bandDownOutline, leanRight, leanLeft, chevrons in each of square, portrait and landscape" in motifSentence(PlanMotif.BANDS))
        assertTrue("windowed: the photograph is in a window with a mask of arch, archOutlined, circle, circleOutlined, ellipse, framed, and the words sit on the background" in groundSentence(PlanGround.WINDOWED))
    }

    @Test
    fun `no ground sentence holds an unfilled placeholder, and the tinted and faded ones give the picture size and the tint opacities`() {
        for (ground in PlanGround.entries)
            assertFalse('$' in groundSentence(ground), groundSentence(ground))

        assertTrue("100 or more of the 144 cells" in groundSentence(PlanGround.TINTED), groundSentence(PlanGround.TINTED))
        assertTrue("opacity 20 to 79" in groundSentence(PlanGround.TINTED), groundSentence(PlanGround.TINTED))
        assertTrue("100 or more of the 144 cells" in groundSentence(PlanGround.FADED), groundSentence(PlanGround.FADED))
    }

    @Test
    fun `the quiet sentence names every decoration word the check refuses under it`() {
        val quiet = motifSentence(PlanMotif.QUIET)

        for (word in listOf("circle", "ring", "slantUp", "arcs"))
            assertTrue(word in quiet, "$word in $quiet")
    }

    // ---- the motif ----

    @Test
    fun `a plan with two panels of the motif in square, portrait and landscape and one in tall and skyscraper has no motif problem, whichever the neutral panels`() {
        val neutral = listOf(panel(PanelShape.RECT), panel(PanelShape.ROUNDED), panel(PanelShape.FADE_FROM_LEFT), panel(PanelShape.RECT, opacity = 40))
        val bands = everywhere { it.copy(panels = listOf(panel(PanelShape.BAND_UP), panel(PanelShape.BAND_DOWN_OUTLINE)) + neutral) }
        assertEquals(emptyList(), problems(bands, PlanMotif.BANDS, null))
        val triangles = everywhere { it.copy(panels = listOf(panel(PanelShape.TRIANGLE), panel(PanelShape.CORNER_TOP_LEFT))) }
        assertEquals(emptyList(), problems(triangles, PlanMotif.TRIANGLES, null))
        val rounds = everywhere { it.copy(panels = listOf(panel(PanelShape.ARCS), panel(PanelShape.CIRCLE))) }
        assertEquals(emptyList(), problems(rounds, PlanMotif.ROUNDS, null))
        val quiet = everywhere { it.copy(panels = neutral) }
        assertEquals(emptyList(), problems(quiet, PlanMotif.QUIET, null))
    }

    @Test
    fun `the corner words are of the bands and of the triangles, and of no other motif`() {
        val corners = everywhere { it.copy(panels = listOf(panel(PanelShape.CORNER_TOP_LEFT), panel(PanelShape.CORNER_BOTTOM_RIGHT))) }
        assertEquals(emptyList(), problems(corners, PlanMotif.BANDS, null))
        assertEquals(emptyList(), problems(corners, PlanMotif.TRIANGLES, null))
        val refused = problems(corners, PlanMotif.ROUNDS, null)
        assertTrue("square motif: panel 1 is a cornerTopLeft, a word of bands and triangles; this candidate's motif is rounds, so leave it out" in refused, refused.toString())
    }

    @Test
    fun `a motif with too few of its panels is refused in the shape, with the number it has, the number it needs and its words`() {
        val one = everywhere { it.copy(panels = listOf(panel(PanelShape.BAND_UP))) }
        val refused = problems(one, PlanMotif.BANDS, null)
        val wordList = "slantUp, slantDown, bandUp, bandDown, cornerTopLeft, cornerTopRight, cornerBottomLeft, cornerBottomRight, bandUpOutline, bandDownOutline, leanRight, leanLeft, chevrons"
        assertEquals(planShapes.filter { it in roomy }.map { "${it.word} motif: this candidate's motif is bands; the layout has 1 of its panels and needs at least 2; use $wordList" }, refused)
        val none = everywhere { it.copy(panels = emptyList()) }
        val refusedAll = problems(none, PlanMotif.ROUNDS, null)
        assertEquals(planShapes.map { it.word }, refusedAll.map { it.substringBefore(" motif") })
        assertTrue(refusedAll.all { "needs at least" in it && "ellipse, arch, circle, ring, arcs" in it })
    }

    @Test
    fun `a panel of another motif is refused with its number and the words of its motif, in every shape`() {
        val mixed = everywhere { it.copy(panels = listOf(panel(PanelShape.BAND_UP), panel(PanelShape.BAND_DOWN), panel(PanelShape.TRIANGLE), panel(PanelShape.RING))) }
        val refused = problems(mixed, PlanMotif.BANDS, null)
        assertEquals(planShapes.flatMap { listOf(
            "${it.word} motif: panel 3 is a triangle, a word of triangles; this candidate's motif is bands, so leave it out",
            "${it.word} motif: panel 4 is a ring, a word of rounds; this candidate's motif is bands, so leave it out"
        ) }, refused)
    }

    @Test
    fun `the frames count one outline panel or the framed picture mask, and the quiet motif refuses every decoration word`() {
        val outline = everywhere { it.copy(panels = listOf(panel(PanelShape.RECT_OUTLINE))) }
        assertEquals(emptyList(), problems(outline, PlanMotif.FRAMES, null))
        val framed = everywhere { it.copy(panels = emptyList(), picture = it.picture!!.copy(mask = PictureMask.FRAMED)) }
        assertEquals(emptyList(), problems(framed, PlanMotif.FRAMES, null))
        assertEquals(planShapes.map { "${it.word} motif" }, problems(everywhere { it.copy(panels = emptyList()) }, PlanMotif.FRAMES, null).map { it.substringBefore(":") })
        val quietBad = everywhere { it.copy(panels = listOf(panel(PanelShape.SLANT_UP))) }
        assertEquals(planShapes.map { "${it.word} motif: panel 1 is a slantUp, a word of bands; this candidate's motif is quiet, so leave it out" }, problems(quietBad, PlanMotif.QUIET, null))
        assertEquals(planShapes.map { "${it.word} motif: the picture mask is framed, a word of frames; this candidate's motif is quiet, so use another mask" }, problems(framed, PlanMotif.QUIET, null))
    }

    // ---- the ground ----

    @Test
    fun `the flat ground allows a photograph of half the artboard and refuses a larger one, in square, portrait and landscape only`() {
        assertEquals(emptyList(), problems(basePlan, null, PlanGround.FLAT))
        val big = onRoomy { it.copy(picture = picture(Area(0, 0, 12, 12))) }
        assertEquals(roomy.map { "${it.word} ground: this candidate's ground is flat; the photograph covers 144 of 144 cells and at most 72 are allowed" }, problems(big, null, PlanGround.FLAT))
        val tallBig = basePlan.withShape(AspectClass.TALL) { it.copy(picture = picture(Area(0, 0, 12, 12))) }
        assertEquals(emptyList(), problems(tallBig, null, PlanGround.FLAT))
    }

    @Test
    fun `the split ground wants the photograph across the whole height or width at 40 to 70 percent with the words on the background or an opaque panel`() {
        assertEquals(emptyList(), problems(basePlan, null, PlanGround.SPLIT))
        val window = onRoomy { it.copy(picture = picture(Area(3, 3, 6, 6))) }
        assertEquals(roomy.map { "${it.word} ground: this candidate's ground is split; the photograph does not span the full height or the full width of the artboard" } .flatMap { listOf(it) },
            problems(window, null, PlanGround.SPLIT).filter { "span" in it })
        assertTrue(problems(window, null, PlanGround.SPLIT).any { "covers 36 of 144 cells and 40 to 70 percent are needed" in it })
        val underWords = onRoomy { it.copy(panels = emptyList(), picture = picture(Area(0, 0, 12, 12))) }
        val refused = problems(underWords, null, PlanGround.SPLIT)
        assertTrue(roomy.all { "${it.word} ground: this candidate's ground is split; the words must sit on the background or on an opaque panel and not on the photograph" in refused }, refused.toString())
    }

    @Test
    fun `the windowed ground wants a window mask and the words on the background`() {
        val refused = problems(basePlan, null, PlanGround.WINDOWED)
        assertEquals(roomy.map { "${it.word} ground: this candidate's ground is windowed; the photograph needs a window with a mask of arch, archOutlined, circle, circleOutlined, ellipse, framed" } , refused.filter { "needs a window" in it })

        for (mask in listOf(PictureMask.ARCH, PictureMask.ARCH_OUTLINED, PictureMask.CIRCLE, PictureMask.CIRCLE_OUTLINED, PictureMask.ELLIPSE, PictureMask.FRAMED)) {
            val windowed = onRoomy { it.copy(panels = emptyList(), picture = picture(Area(2, 2, 4, 4), mask), text = it.text.copy(area = Area(0, 7, 12, 4))) }
            assertEquals(emptyList(), problems(windowed, null, PlanGround.WINDOWED), mask.name)
        }

        val onPanel = onRoomy { it.copy(picture = picture(Area(2, 2, 4, 4), PictureMask.ARCH)) }
        assertEquals(roomy.map { "${it.word} ground: this candidate's ground is windowed; the words must sit on the background" }, problems(onPanel, null, PlanGround.WINDOWED))
    }

    @Test
    fun `the tinted ground wants a large photograph with a rect panel of opacity 20 to 79 on at least half of it`() {
        val tinted = onRoomy { it.copy(picture = picture(Area(0, 0, 12, 12)), panels = listOf(panel(PanelShape.RECT, Area(0, 0, 12, 12), opacity = 50))) }
        assertEquals(emptyList(), problems(tinted, null, PlanGround.TINTED))
        val noTint = onRoomy { it.copy(picture = picture(Area(0, 0, 12, 12)), panels = listOf(panel(PanelShape.RECT, Area(0, 0, 12, 12), opacity = 80))) }
        assertEquals(roomy.map { "${it.word} ground: this candidate's ground is tinted; no rect panel over the picture at opacity 20 to 79 lies on at least half of it" }, problems(noTint, null, PlanGround.TINTED))
        val small = onRoomy { it.copy(picture = picture(Area(0, 0, 12, 6)), panels = listOf(panel(PanelShape.RECT, Area(0, 0, 12, 6), opacity = 50))) }
        assertEquals(roomy.map { "${it.word} ground: this candidate's ground is tinted; the photograph covers 72 of 144 cells and at least 100 are needed" }, problems(small, null, PlanGround.TINTED))
        val corner = onRoomy { it.copy(picture = picture(Area(0, 0, 12, 12)), panels = listOf(panel(PanelShape.RECT, Area(0, 0, 4, 4), opacity = 50))) }
        assertEquals(roomy.size, problems(corner, null, PlanGround.TINTED).size)
    }

    @Test
    fun `the faded ground wants a large photograph and a fade over it that holds the text area`() {
        val faded = onRoomy { it.copy(picture = picture(Area(0, 0, 12, 12)), panels = listOf(panel(PanelShape.FADE_FROM_LEFT, Area(0, 0, 12, 12))), text = it.text.copy(area = Area(0, 2, 5, 8))) }
        assertEquals(emptyList(), problems(faded, null, PlanGround.FADED))
        val short = onRoomy { it.copy(picture = picture(Area(0, 0, 12, 12)), panels = listOf(panel(PanelShape.FADE_FROM_LEFT, Area(0, 0, 4, 12))), text = it.text.copy(area = Area(0, 2, 5, 8))) }
        assertEquals(roomy.map { "${it.word} ground: this candidate's ground is faded; no fade over the picture holds the text area" }, problems(short, null, PlanGround.FADED))
    }

    @Test
    fun `a ground and a motif that a plan shows are checked together and a plan with neither refused says the shape and the axis`() {
        val refused = problems(basePlan, PlanMotif.BANDS, PlanGround.WINDOWED)
        assertTrue(refused.all { it.startsWith("skyscraper motif") || it.startsWith("tall motif") || it.startsWith("portrait motif") || it.startsWith("square motif") || it.startsWith("landscape motif") || it.endsWith("ground") || " ground: " in it }, refused.toString())
        assertTrue(refused.any { it.startsWith("square motif: ") })
        assertTrue(refused.any { it.startsWith("landscape ground: ") })
        assertFalse(refused.any { it.startsWith("tall ground") }, "the ground is not checked in tall")
    }

    // ---- the concept check as a whole ----

    @Test
    fun `the axis check and the concept check are separate, and the recorded good arch plan passes both for the first candidate of a pack shot`() {
        val arch = conceptsFor(1, PictureKind.PACK_SHOT, migasol.tokens).single()
        assertEquals(PlanMotif.ROUNDS, arch.motif)
        assertEquals(PlanGround.WINDOWED, arch.ground)
        val reply = (object {}.javaClass.getResourceAsStream("/layout-answers/good-arch-golden.json") ?: error("no recorded answer")).use { String(it.readAllBytes(), Charsets.UTF_8) }
        val text = Json.parseToJsonElement(reply).jsonObject.getValue("steps").jsonArray.first().jsonObject.getValue("content").jsonArray.first().jsonObject.getValue("text").jsonPrimitive.content
        val plan = (decodePlan(text) as PlanResult.Ok).value
        assertEquals(emptyList(), conceptProblems(plan, arch))
        assertEquals(emptyList(), axisProblems(plan, arch))
        val left = plan.copy(layouts = everywhere(plan) { it.copy(panels = listOf(panel(PanelShape.BAND_UP), panel(PanelShape.BAND_DOWN))) }.layouts)
        assertEquals(emptyList(), conceptProblems(left, arch), "the family and the color are still right")
        val problems = axisProblems(left, arch)
        assertTrue(problems.any { it.startsWith("square motif: ") }, problems.toString())
    }

    // ---- the direction the studio checks: the ground, in square, portrait and landscape ----

    /**
     * The plan against one ground by the thresholds of the check, whether or not the studio checks that ground for a
     * family.
     */
    private fun direction(plan: LayoutPlan, ground: PlanGround) = groundDirectionProblems(plan, ground)

    private fun worked(family: String) = readPlan("src/main/resources/layouts/worked/$family.json")

    private fun conceptOfFamily(family: PlanType, ground: PlanGround?) = conceptOf(null, ground).copy(family = family)

    private fun answerPlan(): LayoutPlan {
        val text = Json
            .parseToJsonElement(planText("src/test/resources/layout-answers/real-2026-12-06-color-frame.json"))
            .jsonObject
            .getValue("answer")
            .jsonPrimitive.content
        return (decodePlan(text) as PlanResult.Ok).value
    }

    @Test
    fun `a concept with no ground asks nothing of a plan, whatever the plan is`() {
        for (family in PlanType.entries)
            assertEquals(
                emptyList(),
                directionProblems(worked(planTypeWord(family)), conceptOfFamily(family, null)),
                family.name
            )

        assertEquals(
            emptyList(),
            directionProblems(basePlan, conceptOf(PlanMotif.BANDS, null)),
            "the motif is not checked by the studio"
        )
    }

    @Test
    fun `the studio checks a ground only for the family whose worked plan meets it, and the set is exactly what the worked plans meet in square, portrait and landscape`() {
        for (family in PlanType.entries)
            for (ground in groundsOfFamily.getValue(family)) {
                val meets = groundDirectionProblems(worked(planTypeWord(family)), ground).isEmpty()
                assertEquals(ground in checkedGroundsOfFamily.getValue(family), meets, "the worked ${planTypeWord(family)} plan on the ${ground.word} ground: a worked plan that is redrawn needs checkedGroundsOfFamily to follow")
            }

        assertEquals(setOf(PlanGround.WINDOWED, PlanGround.FLAT), checkedGroundsOfFamily.getValue(PlanType.ARCH))
        assertEquals(setOf(PlanGround.WINDOWED, PlanGround.FLAT), checkedGroundsOfFamily.getValue(PlanType.ORBIT))
        assertEquals(setOf(PlanGround.FLAT), checkedGroundsOfFamily.getValue(PlanType.DIAGONAL))
        assertEquals(emptySet(), checkedGroundsOfFamily.getValue(PlanType.FULLBLEED))
    }

    @Test
    fun `a ground is checked only when it belongs to the family and is one of its checked grounds`() {
        assertTrue(groundIsChecked(conceptOfFamily(PlanType.ARCH, PlanGround.WINDOWED)))
        assertTrue(groundIsChecked(conceptOfFamily(PlanType.DIAGONAL, PlanGround.FLAT)))
        assertFalse(groundIsChecked(conceptOfFamily(PlanType.DIAGONAL, PlanGround.SPLIT)))
        assertFalse(groundIsChecked(conceptOfFamily(PlanType.FULLBLEED, PlanGround.FADED)))
        assertFalse(groundIsChecked(conceptOfFamily(PlanType.ARCH, null)))
    }

    @Test
    fun `the studio's worked plans are never refused under the concept of their own family, for any ground that family can be given`() {
        for (family in PlanType.entries)
            for (ground in groundsOfFamily.getValue(family))
                assertEquals(
                    emptyList(),
                    directionProblems(worked(planTypeWord(family)), conceptOfFamily(family, ground)),
                    "${planTypeWord(family)} on the ${ground.word} ground"
                )

        for (ground in listOf(PlanGround.FADED, PlanGround.TINTED, PlanGround.SPLIT))
            assertEquals(
                emptyList(),
                directionProblems(worked("fullbleed"), conceptOfFamily(PlanType.FULLBLEED, ground)),
                "fullbleed on the ${ground.word} ground"
            )

        assertEquals(
            emptyList(),
            directionProblems(worked("diagonal"), conceptOfFamily(PlanType.DIAGONAL, PlanGround.SPLIT))
        )
    }

    @Test
    fun `the recorded real full-bleed answer is not refused under a full-bleed concept with the faded, tinted or split ground`() {
        val plan = answerPlan()
        assertEquals(PlanType.FULLBLEED, plan.type)

        for (ground in listOf(PlanGround.FADED, PlanGround.TINTED, PlanGround.SPLIT))
            assertEquals(
                emptyList(),
                directionProblems(plan, conceptOfFamily(PlanType.FULLBLEED, ground)),
                ground.word
            )
    }

    @Test
    fun `a plan that does not have a checked ground is refused with the sentence, and the same plan under an unchecked ground is not`() {
        val big = onRoomy { it.copy(picture = picture(Area(0, 0, 12, 12))) }
        assertEquals(
            roomy.map { "${it.word} ground: this candidate's ground is flat; the photograph covers 144 of 144 cells; this ground asks for at most 72, and the studio refuses above 86" },
            directionProblems(big, conceptOfFamily(PlanType.ARCH, PlanGround.FLAT))
        )
        assertEquals(
            emptyList(),
            directionProblems(worked("arch"), conceptOfFamily(PlanType.FULLBLEED, PlanGround.FADED)),
            "told and not checked"
        )
    }

    @Test
    fun `the refusal of a ground names the number the candidate was told and the number the studio refuses at`() {
        assertEquals(
            listOf(
                "square ground: this candidate's ground is faded; the photograph covers 50 of 144 cells; this ground asks for 100 or more, and the studio refuses below 72",
                "portrait ground: this candidate's ground is faded; the photograph covers 36 of 144 cells; this ground asks for 100 or more, and the studio refuses below 72",
                "landscape ground: this candidate's ground is faded; the photograph covers 40 of 144 cells; this ground asks for 100 or more, and the studio refuses below 72"
            ),
            direction(worked("arch"), PlanGround.FADED)
        )
        assertEquals(
            roomy.map { "${it.word} ground: this candidate's ground is split; the photograph does not span the full height or the full width of the artboard" },
            direction(worked("arch"), PlanGround.SPLIT)
        )
        assertEquals(
            roomy.map { "${it.word} ground: this candidate's ground is windowed; the photograph needs a window with a mask of arch, archOutlined, circle, circleOutlined, ellipse, framed" },
            direction(worked("diagonal"), PlanGround.WINDOWED)
        )
    }

    @Test
    fun `the flat ground is refused only for a photograph that covers clearly more than half of the artboard, 86 of the 144 cells, and the large grounds only below 72`() {
        val cells = { w: Int, h: Int -> onRoomy { it.copy(picture = picture(Area(0, 0, w, h))) } }
        assertEquals(emptyList(), direction(cells(12, 7), PlanGround.FLAT), "84 cells")
        assertEquals(roomy.map { "${it.word} ground: this candidate's ground is flat; the photograph covers 96 of 144 cells; this ground asks for at most 72, and the studio refuses above 86" }, direction(cells(12, 8), PlanGround.FLAT))
        val faded = { w: Int, h: Int -> onRoomy { it.copy(picture = picture(Area(0, 0, w, h)), panels = listOf(panel(PanelShape.FADE_FROM_LEFT, Area(0, 0, w, h))), text = it.text.copy(area = Area(0, 2, 5, 8))) } }
        assertEquals(emptyList(), direction(faded(12, 6), PlanGround.FADED), "72 cells")
        assertEquals(roomy.map { "${it.word} ground: this candidate's ground is faded; the photograph covers 66 of 144 cells; this ground asks for 100 or more, and the studio refuses below 72" }, direction(faded(11, 6), PlanGround.FADED))
    }

    @Test
    fun `the ground is judged in square, portrait and landscape only, so a tall or skyscraper layout that does not fit it is not named`() {
        val tallBig = basePlan
            .withShape(AspectClass.TALL) { it.copy(picture = picture(Area(0, 0, 12, 12))) }
            .withShape(AspectClass.SKYSCRAPER) { it.copy(picture = picture(Area(0, 0, 12, 12))) }
        assertEquals(emptyList(), direction(tallBig, PlanGround.FLAT))
        assertTrue(
            direction(worked("arch"), PlanGround.FADED).none { it.startsWith("tall") || it.startsWith("skyscraper") }
        )
    }

    @Test
    fun `a refusal of the direction is the studio's own sentence and holds no placeholder, so a repair can say it as it stands`() {
        for (family in listOf("arch", "orbit", "diagonal", "fullbleed"))
            for (ground in PlanGround.entries) {
                for (sentence in direction(worked(family), ground)) {
                    assertTrue(sentence.startsWith("square ground: ") || sentence.startsWith("portrait ground: ") || sentence.startsWith("landscape ground: "), sentence)
                    assertFalse('$' in sentence || '{' in sentence, sentence)
                }
            }
    }

    // ---- the motifs of texture marks ----

    @Test
    fun `the four texture motifs have their own words and the bands motif has the leans and the chevrons`() {
        assertEquals(listOf("dots", "hatch", "brush"), wordsOfMotif(PlanMotif.SCREEN))
        assertEquals(listOf("perforation", "barcode"), wordsOfMotif(PlanMotif.TICKET))
        assertEquals(setOf("rays", "rule"), wordsOfMotif(PlanMotif.RAYS).toSet())
        assertEquals(setOf("rule", "cornerMarks"), wordsOfMotif(PlanMotif.PRINT).toSet())
        assertTrue(listOf("leanRight", "leanLeft", "chevrons").all { it in wordsOfMotif(PlanMotif.BANDS) })
        assertEquals(setOf(PlanMotif.SCREEN, PlanMotif.TICKET, PlanMotif.RAYS, PlanMotif.PRINT), textureMotifs)

        for (family in PlanType.entries)
            assertEquals(
                PlanMotif.entries.toSet(),
                motifPreference.getValue(family).toSet(),
                family.name
            )
    }

    @Test
    fun `each new motif sentence carries one example panel that reads back as a panel of its own words, and holds no placeholder`() {
        val words = mapOf(
            PlanMotif.SCREEN to "dots",
            PlanMotif.TICKET to "perforation",
            PlanMotif.RAYS to "rays",
            PlanMotif.PRINT to "cornerMarks"
        )

        for ((motif, word) in words) {
            val sentence = motifSentence(motif)
            assertFalse('$' in sentence, sentence)
            val example = sentence.substringAfter("for example ").removeSuffix(".")
            val panel = Json.decodeFromString<Panel>(example)
            assertEquals(word, panel.shape.word, motif.name)
            assertTrue(panel.shape.isMark, motif.name)
            assertEquals(1, Regex("\"shape\"").findAll(sentence).count(), "one example panel: $sentence")
            assertTrue(sentence.length <= 420, "$motif: ${sentence.length} characters")
        }
    }

    @Test
    fun `the quiet motif allows texture marks and refuses no mark word, and another motif is not refused for a mark`() {
        val quiet = motifSentence(PlanMotif.QUIET)

        for (word in listOf("dots", "hatch", "perforation", "barcode", "rays", "rule", "cornerMarks"))
            assertFalse(word in quiet.substringBefore("texture marks"), "$word is not listed as refused: $quiet")

        assertTrue("texture marks are fine" in quiet, quiet)
        val marks = listOf(
            PanelShape.DOTS,
            PanelShape.HATCH,
            PanelShape.PERFORATION,
            PanelShape.BARCODE,
            PanelShape.RAYS,
            PanelShape.RULE,
            PanelShape.CORNER_MARKS,
            PanelShape.CHEVRONS
        )
        val onlyMarks = everywhere { it.copy(panels = marks.map { shape -> panel(shape, over = false) }) }
        assertEquals(emptyList(), problems(onlyMarks, PlanMotif.QUIET, null))
        val bandsAndMarks = everywhere { it.copy(panels = listOf(panel(PanelShape.BAND_UP), panel(PanelShape.BAND_DOWN)) + marks.filter { shape -> shape != PanelShape.CHEVRONS }.map { shape -> panel(shape, over = false) }) }
        assertEquals(emptyList(), problems(bandsAndMarks, PlanMotif.BANDS, null))
        val roundsAndMarks = everywhere { it.copy(panels = listOf(panel(PanelShape.CIRCLE), panel(PanelShape.RING), panel(PanelShape.DOTS, over = false))) }
        assertEquals(emptyList(), problems(roundsAndMarks, PlanMotif.ROUNDS, null))
        val leans = everywhere { it.copy(panels = listOf(panel(PanelShape.LEAN_RIGHT), panel(PanelShape.LEAN_LEFT))) }
        assertEquals(emptyList(), problems(leans, PlanMotif.BANDS, null), "two leans are the bands motif")
    }

    @Test
    fun `a texture motif is met by two of its own marks and refused with the number it has, as the other motifs are`() {
        val screen = everywhere { it.copy(panels = listOf(panel(PanelShape.DOTS, over = false), panel(PanelShape.HATCH, over = false))) }
        assertEquals(emptyList(), problems(screen, PlanMotif.SCREEN, null))
        val none = everywhere { it.copy(panels = emptyList()) }
        val refused = problems(none, PlanMotif.TICKET, null)
        assertEquals(planShapes.map { it.word }, refused.map { it.substringBefore(" motif") })
        assertTrue(refused.all { "needs at least" in it && "perforation, barcode" in it }, refused.toString())
    }
}
