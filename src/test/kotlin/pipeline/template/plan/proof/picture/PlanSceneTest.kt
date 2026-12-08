package io.github.clacy44.creative.pipeline.template.plan.proof.picture

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.larkwell
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.Area
import io.github.clacy44.creative.pipeline.template.plan.Frac
import io.github.clacy44.creative.pipeline.template.plan.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.Picture
import io.github.clacy44.creative.pipeline.template.plan.PictureFacts
import io.github.clacy44.creative.pipeline.template.plan.PictureFocus
import io.github.clacy44.creative.pipeline.template.plan.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.fitPlan
import io.github.clacy44.creative.pipeline.template.plan.fitSentence
import io.github.clacy44.creative.pipeline.template.plan.located
import io.github.clacy44.creative.pipeline.template.plan.locatedAt
import io.github.clacy44.creative.pipeline.template.plan.measured
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.pictureFactSentence
import io.github.clacy44.creative.pipeline.template.plan.pictureProblems
import io.github.clacy44.creative.pipeline.template.plan.smallestWindowSentence
import io.github.clacy44.creative.pipeline.template.plan.windowGuides
import java.awt.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val CITRUS_FILE_SIZE = 2048

/**
 * A scene photograph whose product the model located: the product keeps the photograph a scene, the box is its subject,
 * three picture rules judge it (the cut, the mask and the cover, with the pack shot's limits and sentences), and the
 * fit never raises the zoom. The box is the can of the seeded Larkwell photograph as a model boxed it: from 41.5 to
 * 58.5 percent of the width and 32 to 75.5 percent of the height.
 */
class PlanSceneTest {
    private val copy get() = proofCampaignOf(larkwell).copy.getValue("en")
    private val can = Frac(0.415, 0.32, 0.17, 0.435)
    private val scene = PictureFacts(CITRUS_FILE_SIZE, CITRUS_FILE_SIZE, PictureKind.SCENE, null, null)
    private val located = scene.locatedAt(can)
    private val asPackShot = located.copy(kind = PictureKind.PACK_SHOT, ground = Color.WHITE)
    private val formats = builtInFormats()

    private fun pictures(facts: PictureFacts) = listOf(LabeledFacts("product 1", "hero/citrus-sparkling-water", facts))

    /**
     * The example plan with its tall shape rebuilt: the window [picture] in the upper rows, one panel behind the words
     * below, and no badge, so that nothing lies over the window.
     */
    private fun tallWith(picture: Picture): AcceptedPlan {
        val plan = basePlan.withShape(AspectClass.TALL) {
            it.copy(
                panels = listOf(it.panels.first().copy(area = Area(0, 8, 12, 4))),
                picture = picture,
                text = it.text.copy(area = Area(1, 8, 10, 3)),
                legal = it.legal.copy(area = Area(1, 11, 10, 1)),
                badge = null
            )
        }
        return AcceptedPlan(plan, compiled(plan))
    }

    private fun window(area: Area, focus: PictureFocus, zoom: Int, mask: PictureMask = PictureMask.NONE) = tallWith(
        Picture(area, mask, focus, zoom)
    )

    private fun problems(accepted: AcceptedPlan, facts: PictureFacts = located) =
        pictureProblems(accepted.template, formats, copy, larkwell.tokens, exampleFonts, pictures(facts)).filter { it.startsWith("tall ") }

    private fun fit(accepted: AcceptedPlan, facts: PictureFacts = located) = fitPlan(
        accepted,
        formats,
        copy,
        larkwell.tokens,
        exampleFonts,
        pictures(facts)
    )

    private fun tallPicture(plan: AcceptedPlan) = checkNotNull(plan.plan.layouts.tall.picture)

    // ---- what the facts are, and what the model is told ----

    @Test
    fun `a scene with a located product keeps its kind and carries the box as its subject, and a pack shot is never changed by a box`() {
        assertEquals(PictureKind.SCENE, located.kind)
        assertEquals(can, located.subject)
        assertNull(located.ground)
        assertTrue(located.located)
        assertFalse(scene.located, "a scene with no box is not located")
        assertFalse(located.measured, "a located subject is not a measured one")
        val pack = PictureFacts(100, 100, PictureKind.PACK_SHOT, Frac(0.1, 0.1, 0.5, 0.5), Color.WHITE)
        assertEquals(pack, pack.locatedAt(Frac(0.3, 0.3, 0.3, 0.3)))
        assertTrue(pack.measured)
    }

    @Test
    fun `the request says where the located product is, with no window guide and no sentence about the fit, and says the old words for a scene with no box`() {
        assertEquals(
            "It is a scene; the product spans 41 to 59 percent of the width and 32 to 76 percent of the height of the photograph. Keep all of it in view, and put no panel, " +
                "gradient or words over it; the studio moves the photograph inside your window to help, but cannot move your panels.",
            pictureFactSentence(located)
        )
        assertEquals(emptyList(), windowGuides(located))
        assertNull(fitSentence(located))
        assertNull(smallestWindowSentence(located, AspectClass.TALL))
        assertEquals("It is a scene; the studio found no single product in it.", pictureFactSentence(scene))
        assertTrue(pictureFactSentence(asPackShot).startsWith("It is a pack shot: "))
    }

    // ---- the three findings, and no others ----

    @Test
    fun `a window that cuts the located product is told as the pack shot's cut sentence, which names the window only, and the fit mends it at focus center`() {
        val own = window(Area(2, 2, 8, 6), PictureFocus.TOP, 160)
        assertEquals(
            listOf("tall picture (Half-page 300x600): the product is cut at the bottom (30% of its height is out of view); make the window taller"),
            problems(own)
        )
        // The sentence names the window only: the studio sets zoom and focus, so it is the fit, not the model, that
        // goes to focus center.
        val fitted = fit(own)
        assertEquals(listOf(AspectClass.TALL), fitted.shapes)
        assertEquals(
            Picture(Area(2, 2, 8, 6), PictureMask.NONE, PictureFocus.CENTER, 160),
            tallPicture(fitted.accepted)
        )
        assertEquals(emptyList(), problems(fitted.accepted))
    }

    @Test
    fun `a window that hides the located product behind its mask is told with the pack shot's sentence`() {
        val wide = scene.locatedAt(Frac(0.1, 0.1, 0.8, 0.8))
        val told = problems(window(Area(3, 2, 6, 6), PictureFocus.CENTER, 100, PictureMask.ARCH), wide)
        assertTrue(told.any { it == "tall picture (Half-page 300x600): the arch window hides 5% of the product at its edges; use a window with no mask or make the window larger" }, told.toString())
    }

    @Test
    fun `a panel over the located product is told with the pack shot's sentence, and the fit cannot move it`() {
        // The example plan's tall panels: the second lies over the picture, in the third row of the window.
        val accepted = AcceptedPlan(basePlan, compiled(basePlan))
        val told = problems(accepted)
        assertTrue(told.any { it.startsWith("tall panel 2 (Half-page 300x600): it covers 38% of the product, which lies in columns 4 to 7 and rows 0 to 3 (counted from 0); move panel 2 off the product") }, told.toString())
        assertEquals(told.filter { " it covers " in it }, problems(fit(accepted).accepted).filter { " it covers " in it }, "the fit leaves the panel where the model put it")
    }

    @Test
    fun `a scene is judged for the cut, the mask and the cover only, with no size floor and no margin, which a pack shot of the same box is judged for`() {
        val small = window(Area(3, 3, 6, 4), PictureFocus.CENTER, 100)
        assertEquals(emptyList(), problems(small))
        assertEquals(
            listOf("tall picture (Half-page 300x600): the product is drawn at 14.5% of the artboard; it needs at least 20%; make the window larger"),
            problems(small, asPackShot)
        )
        val everySize = pictureProblems(small.template, formats, copy, larkwell.tokens, exampleFonts, pictures(located))
        assertTrue(
            everySize.none { "is drawn at" in it || "clear by" in it || "of the window's" in it },
            everySize.toString()
        )
    }

    @Test
    fun `two scenes with located products are named product 1 and product 2 as two pack shots are, and one is the product`() {
        val second = LabeledFacts(
            "product 2",
            "hero/sea-salt-dark-chocolate",
            scene.locatedAt(Frac(0.37, 0.34, 0.24, 0.33))
        )
        val cut = window(Area(2, 2, 8, 6), PictureFocus.TOP, 160)
        val both = pictureProblems(
            cut.template,
            formats,
            copy,
            larkwell.tokens,
            exampleFonts,
            pictures(located) + second
        ).filter { it.startsWith("tall ") }
        assertTrue(both.any { "product 1 is cut at the bottom" in it }, both.toString())
        assertTrue(problems(cut).all { "the product" in it && "product 1" !in it })
    }

    // ---- the fit: a scene is worth its surroundings ----

    @Test
    fun `a window that already shows the located product whole stays as it is, where a pack shot of the same box is drawn larger`() {
        val own = window(Area(2, 2, 8, 6), PictureFocus.CENTER, 100)
        val fitted = fit(own)
        assertEquals(emptyList(), fitted.shapes.filter { it == AspectClass.TALL })
        assertEquals(
            Picture(Area(2, 2, 8, 6), PictureMask.NONE, PictureFocus.CENTER, 100),
            tallPicture(fitted.accepted)
        )
        assertEquals(
            165,
            tallPicture(fit(own, asPackShot).accepted).zoom,
            "the pack shot's fit raises the zoom; a scene's never does"
        )
    }

    @Test
    fun `a located product that the answer's zoom cuts is fitted to the first lower zoom, in steps of 5, that shows the box with 3 percent added on every side`() {
        val own = window(Area(0, 2, 12, 4), PictureFocus.CENTER, 150)
        assertEquals(listOf("tall picture (Half-page 300x600): the product is cut at the bottom (8% of its height is out of view); make the window taller"), problems(own))
        val fitted = fit(own)
        assertEquals(120, tallPicture(fitted.accepted).zoom)
        assertEquals(PictureFocus.CENTER, tallPicture(fitted.accepted).focus)
        assertEquals(emptyList(), problems(fitted.accepted))
        // The rules alone (the box as it is) would let zoom 125 pass; the fit asks for the room that an approximate box
        // needs, and so stops at 120 (the half-page, the tall shape alone since the story is laid out as a square).
        assertEquals(emptyList(), problems(window(Area(0, 2, 12, 4), PictureFocus.CENTER, 125)))
        assertEquals(emptyList(), problems(window(Area(0, 2, 12, 4), PictureFocus.CENTER, 120)))
    }

    @Test
    fun `the fit never raises the zoom, and takes the focus nearest the answer's own that shows the product`() {
        for ((focus, zoom) in listOf(PictureFocus.TOP to 160, PictureFocus.LEFT to 100, PictureFocus.BOTTOM to 120, PictureFocus.CENTER to 180)) {
            for (area in listOf(Area(2, 2, 8, 6), Area(0, 2, 12, 4), Area(4, 2, 4, 6))) {
                val fitted = fit(window(area, focus, zoom))
                assertTrue(
                    tallPicture(fitted.accepted).zoom <= zoom,
                    "$area $focus $zoom -> ${tallPicture(fitted.accepted)}"
                )
            }
        }
        val left = fit(window(Area(4, 2, 4, 6), PictureFocus.LEFT, 100))
        assertEquals(
            PictureFocus.CENTER to 100,
            tallPicture(left.accepted).let { it.focus to it.zoom },
            "the focus nearest the answer's own that shows the product"
        )
    }

    @Test
    fun `when no zoom and focus keep the located product whole the answer's own stay and the rules report the cut`() {
        val own = window(Area(0, 2, 12, 3), PictureFocus.CENTER, 120)
        val fitted = fit(own)
        assertEquals(emptyList(), fitted.shapes.filter { it == AspectClass.TALL })
        assertEquals(PictureFocus.CENTER to 120, tallPicture(fitted.accepted).let { it.focus to it.zoom })
        assertEquals(listOf("tall picture (Half-page 300x600): the product is cut at the bottom (11% of its height is out of view); make the window taller"), problems(fitted.accepted))
    }

    // ---- a pack shot and a located scene in one campaign ----

    private val packShot = PictureFacts(CITRUS_FILE_SIZE, CITRUS_FILE_SIZE, PictureKind.PACK_SHOT, can, Color.WHITE)
    private val syrup = Frac(0.05, 0.35, 0.20, 0.55)

    private fun mixed(second: PictureFacts) = pictures(packShot) + LabeledFacts("product 2", "hero/maple-style-syrup", second)

    private fun mixedProblems(accepted: AcceptedPlan, second: PictureFacts) =
        pictureProblems(accepted.template, formats, copy, larkwell.tokens, exampleFonts, mixed(second)).filter { it.startsWith("tall ") }

    private fun mixedFit(accepted: AcceptedPlan, second: PictureFacts) = fitPlan(
        accepted,
        formats,
        copy,
        larkwell.tokens,
        exampleFonts,
        mixed(second)
    )

    private fun secondProductTold(problems: List<String>) = problems.filter { "product 2 is cut" in it || ("covers" in it && "product 2" in it) }

    @Test
    fun `a pack shot's fit keeps a located scene's product in view, where the fit of the pack shot alone would cut it`() {
        val own = window(Area(2, 2, 8, 6), PictureFocus.CENTER, 100)
        val alone = fitPlan(own, formats, copy, larkwell.tokens, exampleFonts, pictures(packShot))
        assertEquals(165, tallPicture(alone.accepted).zoom, "the pack shot's own fit raises the zoom")
        assertTrue(
            secondProductTold(mixedProblems(alone.accepted, scene.locatedAt(syrup))).isNotEmpty(),
            "the pack shot's fit alone cuts the located product of the scene"
        )

        val fitted = mixedFit(own, scene.locatedAt(syrup))
        assertEquals(emptyList(), secondProductTold(mixedProblems(fitted.accepted, scene.locatedAt(syrup))))
        assertTrue(tallPicture(fitted.accepted).zoom <= 165, tallPicture(fitted.accepted).toString())
    }

    @Test
    fun `a pack shot and a scene whose product was not located are fitted as the pack shot alone is`() {
        val own = window(Area(2, 2, 8, 6), PictureFocus.CENTER, 100)
        val alone = fitPlan(own, formats, copy, larkwell.tokens, exampleFonts, pictures(packShot))
        val withScene = mixedFit(own, scene)
        assertEquals(alone.shapes, withScene.shapes)
        assertEquals(tallPicture(alone.accepted), tallPicture(withScene.accepted))
        assertEquals(165, tallPicture(withScene.accepted).zoom)
    }

    @Test
    fun `a window where no pair keeps both the pack shot and the located scene's product whole is left as the answer wrote it`() {
        val own = window(Area(0, 2, 12, 4), PictureFocus.CENTER, 100)
        val far = scene.locatedAt(Frac(0.0, 0.0, 1.0, 1.0))
        val fitted = mixedFit(own, far)
        assertEquals(emptyList(), fitted.shapes.filter { it == AspectClass.TALL })
        assertEquals(
            Picture(Area(0, 2, 12, 4), PictureMask.NONE, PictureFocus.CENTER, 100),
            tallPicture(fitted.accepted)
        )
    }

    @Test
    fun `a scene with no located product is not fitted and not judged for a product, as before`() {
        val own = window(Area(0, 2, 12, 4), PictureFocus.CENTER, 150)
        assertEquals(emptyList(), fit(own, scene).shapes)
        assertEquals(emptyList(), problems(own, scene))
    }
}
