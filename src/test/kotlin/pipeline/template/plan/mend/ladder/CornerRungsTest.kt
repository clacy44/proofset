package io.github.clacy44.creative.pipeline.template.plan.mend.ladder

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.seam.PictureSet
import io.github.clacy44.creative.pipeline.template.layout.seam.cellContent
import io.github.clacy44.creative.pipeline.template.layout.seam.cellFacts
import io.github.clacy44.creative.pipeline.template.layout.seam.subjectOf
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.fit.fitPlan
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPictures
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.Badge
import io.github.clacy44.creative.pipeline.template.plan.model.BadgeStyle
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Finding
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Kind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PROOF_HERO
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureFindings
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val square = AspectClass.SQUARE

/** The logo and the badge over a product whose box the studio knows: their steps, and the ladder on the located photograph. */
class CornerRungsTest {
    private val formats = builtInFormats()

    /** The boxes the product is put in, as shares of the photograph: the studio knows where it lies. */
    private val boxes = listOf(
        Frac(0.0, 0.0, 0.3, 0.3),
        Frac(0.35, 0.0, 0.3, 0.3),
        Frac(0.7, 0.0, 0.3, 0.3),
        Frac(0.0, 0.7, 0.3, 0.3),
        Frac(0.35, 0.7, 0.3, 0.3),
        Frac(0.7, 0.7, 0.3, 0.3),
        Frac(0.35, 0.35, 0.3, 0.3)
    )

    private class Scene(val plan: LayoutPlan, val content: CreativeContent, val shown: List<LabeledFacts>)

    private fun scene(plan: LayoutPlan, box: Frac): Scene {
        val facts = cellFacts(PictureSet.PHOTO).copy(subject = box)
        val content = cellContent(PictureSet.PHOTO).copy(heroSubject = subjectOf(facts))

        return Scene(plan, content, listOf(LabeledFacts("product 1", content.hero ?: PROOF_HERO, facts)))
    }

    private fun badge(area: Area) = Badge(area, BadgeStyle.CIRCLE, FillRole.ACCENT, 0)

    private fun planWith(change: (ShapeLayout) -> ShapeLayout): LayoutPlan = basePlan.withShape(square, change)

    private fun fitted(scene: Scene): AcceptedPlan =
        fitPlan(AcceptedPlan(scene.plan, compiled(scene.plan)), formats, scene.content, migasol.tokens, exampleFonts, scene.shown).accepted

    private fun findings(of: AcceptedPlan, scene: Scene): List<Finding> =
        pictureFindings(of.template, formats, scene.content, migasol.tokens, exampleFonts, scene.shown).filter { it.shape == square }

    private fun covers(of: AcceptedPlan, scene: Scene, device: String): Boolean =
        findings(of, scene).any { it.kind == Kind.COVER && " $device (" in it.sentence || it.kind == Kind.COVER && " $device plate (" in it.sentence }

    private fun mended(scene: Scene) = mendPictures(fitted(scene), formats, scene.content, migasol.tokens, exampleFonts, scene.shown)

    /** The first scene of [plans] over [boxes] that the plan rules pass and whose [device] covers the product on the square. */
    private fun covering(device: String, plans: List<LayoutPlan>): Scene {
        val scenes = plans.filter { checkPlan(it).isEmpty() }.flatMap { plan -> boxes.map { scene(plan, it) } }

        return assertNotNull(scenes.firstOrNull { covers(fitted(it), it, device) }, "no scene puts the $device over the product")
    }

    @Test
    fun `the logo goes to the other corners nearest first, and only a cover is its fault`() {
        val layout = basePlan.layouts.square.copy(logo = basePlan.layouts.square.logo.copy(place = LogoCorner.TOP_LEFT))
        val rungs = logoRungs(square, layout, LadderFault.COVER)

        assertEquals(
            listOf(LogoCorner.TOP, LogoCorner.TOP_RIGHT, LogoCorner.BOTTOM_LEFT, LogoCorner.BOTTOM, LogoCorner.BOTTOM_RIGHT),
            rungs.map { it.layout.logo.place }
        )
        assertEquals(List(5) { MendKind.LOGO_MOVED }, rungs.map { it.kind })
        assertEquals("square: the logo was moved to the top, so that it no longer covers the product.", rungs.first().sentence)
        assertEquals(layout.copy(logo = layout.logo.copy(place = LogoCorner.TOP)), rungs.first().layout, "nothing but the corner changes")
        assertEquals(emptyList(), logoRungs(square, layout, LadderFault.WORDS))
        assertEquals(emptyList(), logoRungs(square, layout, LadderFault.LINE))
    }

    @Test
    fun `the badge goes to the corners of the picture's window nearest first, and last it is left out`() {
        val window = checkNotNull(basePlan.layouts.square.picture).area
        val layout = basePlan.layouts.square.copy(badge = badge(Area(window.x, window.y, 2, 2)))
        val rungs = badgeRungs(square, layout, LadderFault.COVER)

        assertEquals(List(rungs.size - 1) { MendKind.BADGE_MOVED } + MendKind.BADGE_REMOVED, rungs.map { it.kind })
        assertNull(rungs.last().layout.badge)
        assertTrue(rungs.dropLast(1).all { it.layout.badge?.area != layout.badge?.area && it.layout.badge?.shape == BadgeStyle.CIRCLE })
        assertEquals("square: the badge was left out because it covered the product however it was moved.", rungs.last().sentence)
        assertEquals(emptyList(), badgeRungs(square, basePlan.layouts.square.copy(badge = null), LadderFault.COVER), "no badge, no step")
        assertEquals(emptyList(), badgeRungs(square, layout, LadderFault.LEFTOVER))
    }

    @Test
    fun `a sentence of the picture rules names the logo, its plate or the badge by its start`() {
        val layout = basePlan.layouts.square

        assertEquals(listOf(LadderDevice.Logo), devicesOf("tall logo plate (Vertical story 1080x1920): it covers 6% of product 2", layout))
        assertEquals(listOf(LadderDevice.Logo), devicesOf("square logo (Square social 1080x1080): it covers 6% of product 2", layout))
        assertEquals(listOf(LadderDevice.BadgeLayer), devicesOf("square badge (Square social 1080x1080): it covers 10% of product 2", layout))
        assertEquals(listOf(LadderDevice.PanelAt(0)), devicesOf("square panel 1 (Square social 1080x1080): it covers 10% of product 2", layout))
    }

    private val moves = setOf(MendKind.LOGO_MOVED, MendKind.BADGE_MOVED, MendKind.BADGE_REMOVED)

    @Test
    fun `a badge over the located product is moved to a corner of the window that clears it, or left out`() {
        val window = checkNotNull(basePlan.layouts.square.picture).area
        val plans = (window.y..window.y + window.h - 2).flatMap { y ->
            (window.x..window.x + window.w - 2).map { x -> planWith { it.copy(badge = badge(Area(x, y, 2, 2))) } }
        }
        val scene = covering("badge", plans)

        val made = assertNotNull(mended(scene))
        val own = made.mends.filter { it.shape == square && it.kind in moves }

        assertEquals(1, own.size, made.mends.toString())
        assertTrue(own.single().kind == MendKind.BADGE_REMOVED || made.accepted.plan.layouts.square.badge != null)
        assertTrue(!covers(made.accepted, scene, "badge"), "the badge no longer covers the product")
        assertEquals(emptyList(), checkPlan(made.accepted.plan))
        assertEquals(scene.plan.layouts.square.copy(badge = null, picture = null), made.accepted.plan.layouts.square.copy(badge = null, picture = null), "nothing but the badge moved")
        assertEquals(scene.plan.layouts.landscape.logo, made.accepted.plan.layouts.landscape.logo, "another shape's logo is as it was")
        assertEquals(scene.plan.layouts.landscape.badge, made.accepted.plan.layouts.landscape.badge, "another shape's badge is as it was")
    }

    @Test
    fun `a logo over the located product is moved to the nearest corner that clears it`() {
        val scene = covering("logo", LogoCorner.entries.map { corner -> planWith { it.copy(logo = it.logo.copy(place = corner), badge = null) } })

        val made = assertNotNull(mended(scene))
        val own = made.mends.filter { it.shape == square && it.kind in moves }

        assertEquals(listOf(MendKind.LOGO_MOVED), own.map { it.kind }, made.mends.toString())
        assertTrue(made.accepted.plan.layouts.square.logo.place != scene.plan.layouts.square.logo.place)
        assertTrue(!covers(made.accepted, scene, "logo"), "the logo no longer covers the product")
        assertEquals(
            scene.plan.layouts.square.copy(logo = made.accepted.plan.layouts.square.logo, picture = null),
            made.accepted.plan.layouts.square.copy(picture = null),
            "nothing but the corner moved"
        )
    }

    @Test
    fun `a logo and a badge that are clear stay, and with no known box nothing moves`() {
        val clear = scene(planWith { it.copy(badge = null) }, Frac(0.35, 0.7, 0.3, 0.3))
        assertTrue(!covers(fitted(clear), clear, "logo"), "positive control: the logo is clear of the product")
        assertTrue(mended(clear)?.mends.orEmpty().none { it.kind in moves })

        val covered = covering("logo", LogoCorner.entries.map { corner -> planWith { it.copy(logo = it.logo.copy(place = corner), badge = null) } })
        val unlocated = Scene(covered.plan, cellContent(PictureSet.PHOTO, located = false), covered.shown.map { LabeledFacts(it.label, it.asset, it.facts.copy(subject = null)) })

        assertTrue(mended(unlocated)?.mends.orEmpty().none { it.kind in moves })
    }
}
