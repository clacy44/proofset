package io.github.clacy44.creative.pipeline.template.plan.mend.ladder

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.fit.FittedPlan
import io.github.clacy44.creative.pipeline.template.plan.fit.clearFullPhotographs
import io.github.clacy44.creative.pipeline.template.plan.fit.directedAnswerOf
import io.github.clacy44.creative.pipeline.template.plan.fit.fitLawWords
import io.github.clacy44.creative.pipeline.template.plan.fit.fitPlan
import io.github.clacy44.creative.pipeline.template.plan.fit.lawWordsMeter
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPictures
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.with
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Finding
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Kind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureFindings
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

private val square = AspectClass.SQUARE

private const val MIN_COLUMNS = 3

private fun located(label: String, ymin: Int, xmin: Int, ymax: Int, xmax: Int): LabeledFacts {
    val box = Frac(xmin / 1000.0, ymin / 1000.0, (xmax - xmin) / 1000.0, (ymax - ymin) / 1000.0)

    return LabeledFacts(label, "hero/$label", PictureFacts(2048, 2048, PictureKind.SCENE, box, null))
}

/** Strideon as the live run located it: two scene photographs, product 2 as wide as 47 percent of the photograph. */
private val strideon = listOf(located("product 1", 375, 458, 595, 556), located("product 2", 356, 300, 656, 767))

/**
 * The logo's plate and the badge on the recorded Strideon answers, taken to the picture rules as the judging takes them: a plate across
 * the window's edge ([LadderFault.EDGE]) is mended by the logo's corner where one has the plate wholly on or wholly off the window and
 * clear of the product, else by the window's edge; a plate that lies wholly on the window or wholly off it is let alone; a badge that
 * the seam's ground would hide at every corner is left out, and the mend says so.
 */
@Tag("slow")
class EdgeRungsTest {
    private val brand = exampleBrands.first()
    private val formats = builtInFormats()
    private val content = brand.content(brand.products.first(), "en")

    /** The recorded answer [name] as the judging takes it to the fit of the windows, and then through it. */
    private fun fitted(name: String): AcceptedPlan {
        val answer = directedAnswerOf("/known-products/$name.json")
        val campaign = DirectionCampaign(answer.name, answer.idea, PlanType.DIAGONAL, PictureKind.SCENE)
        val corrected = mendPlan(expandDirection(answer.direction, campaign).plan).plan
        val first = assertIs<PlanResult.Ok<Template>>(compilePlan(corrected, "edge-$name")).value
        val meter = lawWordsMeter(formats, mapOf("en" to content), brand.tokens, exampleFonts, strideon)
        val words = fitLawWords(AcceptedPlan(corrected, first), meter).accepted
        val cleared = clearFullPhotographs(words, formats, content, brand.tokens, exampleFonts, strideon).accepted

        return fitPlan(cleared, formats, content, brand.tokens, exampleFonts, strideon).accepted
    }

    private fun accepted(base: AcceptedPlan, layout: ShapeLayout): AcceptedPlan? {
        val plan = base.plan.with(square, layout)

        if (checkPlan(plan).isNotEmpty())
            return null

        return (compilePlan(plan, "edge") as? PlanResult.Ok<Template>)?.let { AcceptedPlan(plan, it.value) }
    }

    private fun findings(of: AcceptedPlan): List<Finding> =
        pictureFindings(of.template, formats, content, brand.tokens, exampleFonts, strideon).filter { it.shape == square }

    /** The square of [base] with the window as [area] says and the logo in [corner]. */
    private fun placed(base: AcceptedPlan, area: Area, corner: LogoCorner): Pair<ShapeLayout, AcceptedPlan> {
        val layout = base.plan.layouts.square
        val picture = checkNotNull(layout.picture)
        val own = layout.copy(picture = picture.copy(area = area), logo = layout.logo.copy(place = corner))

        return own to assertNotNull(accepted(base, own), "the plan rules pass the window $area with the logo at $corner")
    }

    private fun platedOn(of: AcceptedPlan): Boolean {
        val format = formats.first { it.id == "social-square" }
        val document = (buildDocument(of.template, format, content, brand.tokens, exampleFonts) as BuildResult.Built).document

        return document.layers.any { it.slot == "logo-plate" && it.visible }
    }

    private val moves = setOf(MendKind.LOGO_MOVED, MendKind.WINDOW_SIZE)

    @Test
    fun `a plate across the window's edge is mended by the logo's corner where the plate lies wholly on or off the window, clear of the product`() {
        val base = fitted("strideon-3")
        val window = checkNotNull(base.plan.layouts.square.picture).area
        val (layout, across) = placed(base, window.copy(x = 1, w = 11), LogoCorner.TOP_LEFT)

        val before = findings(across)
        assertTrue(before.any { it.kind == Kind.PLATE && it.sentence.startsWith("square logo plate (") }, "positive control: $before")

        val made = assertNotNull(mendPictures(across, formats, content, brand.tokens, exampleFonts, strideon))
        val own = made.mends.filter { it.shape == square && it.kind in moves }

        assertEquals(listOf(MendKind.LOGO_MOVED), own.map { it.kind }, made.mends.toString())
        assertTrue("has its plate wholly on the picture or wholly off it" in own.single().sentence, own.single().sentence)
        assertEquals(emptyList(), findings(made.accepted).filter { it.kind == Kind.PLATE || it.kind == Kind.COVER })
        assertEquals(layout.copy(logo = made.accepted.plan.layouts.square.logo), made.accepted.plan.layouts.square, "nothing but the corner moved")
    }

    @Test
    fun `where no corner has the plate clear the edge rung moves the window's edge, and a move that would cut a product is not kept`() {
        val base = fitted("strideon-3")
        val window = checkNotNull(base.plan.layouts.square.picture).area
        val (layout, across) = placed(base, window.copy(w = GRID - 2), LogoCorner.TOP_LEFT)

        assertTrue(findings(across).any { it.kind == Kind.PLATE }, "positive control: the plate lies across the edge")

        val corners = logoRungs(square, layout, LadderFault.EDGE).filter { it.kind == MendKind.LOGO_MOVED }
        val clearAt = corners.mapNotNull { accepted(across, it.layout) }.filter { moved ->
            findings(moved).none { it.kind == Kind.PLATE || it.kind == Kind.COVER }
        }
        assertEquals(emptyList(), clearAt.map { it.plan.layouts.square.logo.place }, "no corner has the plate clear of the edge and the product")

        val windows = edgeWindowRungs(square, layout)
        assertTrue(windows.all { it.kind == MendKind.WINDOW_SIZE })

        val picture = checkNotNull(layout.picture)
        val cutting = (0 until GRID).flatMap { x -> (MIN_COLUMNS..GRID - x).map { w -> picture.area.copy(x = x, w = w) } }
            .mapNotNull { area -> accepted(across, layout.copy(picture = picture.copy(area = area)))?.let { area to findings(it).map { f -> f.kind } } }
            .filter { (_, kinds) -> Kind.CUT in kinds && Kind.PLATE !in kinds }
        assertTrue(cutting.isNotEmpty(), "positive control: some window clears the plate and cuts a product")

        val judge = Judge(square, findings(across).map { it.kind }.toSet(), { FittedPlan(it, emptyList()) }, { findings(it) })
        val named = LadderFault.EDGE to LadderDevice.Logo
        val cutRung = Rung(MendKind.WINDOW_SIZE, layout.copy(picture = picture.copy(area = cutting.first().first)), "a window that cuts")
        assertNull(judge.keep(across, cutRung, named), "a window that clears the plate and cuts a product is not kept")

        val made = assertNotNull(mendPictures(across, formats, content, brand.tokens, exampleFonts, strideon))
        val own = made.mends.filter { it.shape == square && it.kind in moves }

        assertEquals(listOf(MendKind.WINDOW_SIZE), own.map { it.kind }, made.mends.toString())
        assertEquals(emptyList(), findings(made.accepted).filter { it.kind == Kind.PLATE || it.kind == Kind.CUT })
        assertEquals(emptyList(), checkPlan(made.accepted.plan))
        assertEquals(layout.logo, made.accepted.plan.layouts.square.logo, "the logo stays where it was")

        val kept = checkNotNull(made.accepted.plan.layouts.square.picture).area
        assertTrue(cutting.none { it.first == kept }, "the window kept is not one that cuts: $kept")
    }

    @Test
    fun `the window an edge step tells is the window the design has, whatever the fit would lay in its place`() {
        val base = fitted("strideon-3")
        val window = checkNotNull(base.plan.layouts.square.picture).area
        val edge = Regex("the picture's window was (widened|narrowed) by (\\d) on the (left|right)")
        var told = 0

        for (corner in listOf(LogoCorner.TOP_LEFT, LogoCorner.TOP_RIGHT))
            for (x in 0..3)
                for (w in GRID - 5..GRID - x) {
                    val area = window.copy(x = x, w = w)
                    val across = accepted(base, base.plan.layouts.square.let { it.copy(picture = it.picture?.copy(area = area), logo = it.logo.copy(place = corner)) })

                    if (across == null || findings(across).none { it.kind == Kind.PLATE })
                        continue

                    val own = mendPictures(across, formats, content, brand.tokens, exampleFonts, strideon)?.let { made ->
                        made.mends.filter { it.shape == square && it.kind == MendKind.WINDOW_SIZE }.map { made to it }
                    }.orEmpty()

                    for ((made, mend) in own) {
                        val (way, columns, side) = edge.find(mend.sentence)?.destructured ?: continue
                        val by = columns.toInt() * if (way == "widened") 1 else -1
                        val expected = if (side == "left") area.copy(x = area.x - by, w = area.w + by) else area.copy(w = area.w + by)

                        assertEquals(expected, checkNotNull(made.accepted.plan.layouts.square.picture).area, "$corner $area: ${mend.sentence}")
                        told++
                    }
                }

        assertTrue(told > 0, "positive control: some plate across the edge is mended by a step of the window")
    }

    @Test
    fun `a plate wholly on the window and a logo with no plate are let alone`() {
        val base = fitted("strideon-3")
        val window = checkNotNull(base.plan.layouts.square.picture).area
        val (_, whollyOn) = placed(base, window.copy(x = 0, w = GRID), LogoCorner.TOP_LEFT)

        assertTrue(platedOn(whollyOn), "positive control: the logo has a plate over the photograph")
        assertEquals(emptyList(), findings(whollyOn).filter { it.kind == Kind.PLATE })

        val layout = base.plan.layouts.square
        val picture = checkNotNull(layout.picture)
        val free = (0 until GRID).flatMap { x -> (MIN_COLUMNS..GRID - x).map { w -> window.copy(x = x, w = w) } }
            .mapNotNull { area -> accepted(base, layout.copy(picture = picture.copy(area = area), logo = layout.logo.copy(place = LogoCorner.TOP_LEFT))) }
            .filter { !platedOn(it) }
        assertTrue(free.isNotEmpty(), "positive control: some window leaves the logo wholly off the photograph, with no plate")

        for (plan in listOf(whollyOn, free.first())) {
            assertEquals(emptyList(), findings(plan).filter { it.kind == Kind.PLATE })
            val made = mendPictures(plan, formats, content, brand.tokens, exampleFonts, strideon)
            assertTrue(made?.mends.orEmpty().none { it.shape == square && it.kind in moves }, made?.mends.toString())
        }
    }

    @Test
    fun `a badge that the seam's ground would hide at every corner is left out, and the mend says it was left out`() {
        val base = fitted("strideon-1")
        val layout = base.plan.layouts.square
        val badge = assertNotNull(layout.badge, "positive control: the recorded square has a badge")

        assertTrue(layout.seam != null, "positive control: a seam lies along the window")
        assertEquals(listOf(MendKind.BADGE_REMOVED), badgeRungs(square, layout, LadderFault.COVER).map { it.kind }, badge.toString())

        val made = assertNotNull(mendPictures(base, formats, content, brand.tokens, exampleFonts, strideon))
        val told = made.mends.filter { it.shape == square && it.kind.name.startsWith("BADGE") }

        assertEquals(listOf(MendKind.BADGE_REMOVED), told.map { it.kind }, made.mends.toString())
        assertTrue("was left out because it covered the product however it was moved." in told.single().sentence, told.single().sentence)
        assertTrue("fainter" !in told.single().sentence, "a badge has no fade: ${told.single().sentence}")
        assertNull(made.accepted.plan.layouts.square.badge)
    }

    @Test
    fun `a badge with a wholly visible corner moves there, and every step is a corner of the window clear of what the plan holds`() {
        val layout = basePlan.layouts.square.copy(seam = null, riders = emptyList())
        val window = checkNotNull(layout.picture).area
        val badge = checkNotNull(basePlan.layouts.square.badge ?: layout.badge).copy(area = Area(window.x, window.y, 2, 2))
        val rungs = badgeRungs(square, layout.copy(badge = badge), LadderFault.COVER)
        val moved = rungs.filter { it.kind == MendKind.BADGE_MOVED }
        val taken = listOfNotNull(layout.text.area, layout.button.area, layout.legal.area)

        assertTrue(moved.isNotEmpty(), "positive control: a plan with no seam has a corner where the badge shows: ${rungs.map { it.kind }}")
        assertEquals(MendKind.BADGE_REMOVED, rungs.last().kind)

        for (rung in moved) {
            val area = checkNotNull(rung.layout.badge).area
            assertTrue(area.x == window.x || area.x + area.w == window.x + window.w, "a corner of the window: $area")
            assertTrue(taken.none { it.x < area.x + area.w && area.x < it.x + it.w && it.y < area.y + area.h && area.y < it.y + it.h }, "clear of the words: $area")
        }
    }
}
