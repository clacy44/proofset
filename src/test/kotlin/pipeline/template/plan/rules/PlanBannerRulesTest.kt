package io.github.clacy44.creative.pipeline.template.plan.rules

import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.word
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.BannerBadge
import io.github.clacy44.creative.pipeline.template.plan.model.BannerButton
import io.github.clacy44.creative.pipeline.template.plan.model.BannerDevices
import io.github.clacy44.creative.pipeline.template.plan.model.FamilyDecor
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PlanBanners
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What refuses a plan's banner devices (PlanBannerRules.kt), and what does not. */
class PlanBannerRulesTest {
    private fun panel(shape: PanelShape = PanelShape.RULE, area: Area = Area(10, 0, 1, 12), opacity: Int = 100) = Panel(
        shape,
        area,
        Role.ACCENT,
        opacity,
        false
    )

    private fun planWith(wide: BannerDevices? = null, strip: BannerDevices? = null) = basePlan.copy(
        banners = PlanBanners(wide, strip)
    )

    private fun problems(wide: BannerDevices? = null, strip: BannerDevices? = null): List<String> = checkPlan(
        planWith(wide, strip)
    )

    @Test
    fun `a plan with no banners, with empty banners and with good devices passes every check`() {
        assertEquals(emptyList(), checkPlan(basePlan))
        assertEquals(emptyList(), problems())
        assertEquals(
            emptyList(),
            problems(
                BannerDevices(
                    listOf(
                        panel(),
                        panel(PanelShape.DOTS, Area(0, 8, 4, 4), 60),
                        panel(PanelShape.BAND_UP, Area(0, 0, 2, 12), 40),
                        panel(PanelShape.HATCH, Area(5, 0, 2, 2), 20)
                    )
                )
            )
        )
        assertEquals(
            emptyList(),
            problems(strip = BannerDevices(listOf(panel()), FamilyDecor.DROP, BannerButton.PLAN, BannerBadge.NONE))
        )
        assertEquals(emptyList(), problems(wide = BannerDevices(emptyList(), badge = BannerBadge.PILL)))
    }

    @Test
    fun `more than four panels in a shape is refused once, naming the shape, and a long list is not walked`() {
        val five = BannerDevices(List(5) { panel() })
        assertEquals(listOf("banners wide panels: has 5; use at most 4"), problems(wide = five))
        assertEquals(listOf("banners strip panels: has 5; use at most 4"), problems(strip = five))
        assertEquals(
            listOf("banners wide panels: has 5000; use at most 4"),
            problems(wide = BannerDevices(List(5000) { panel() }))
        )
    }

    @Test
    fun `a fade is refused with its word and the words to use instead`() {
        val fades = listOf(
            PanelShape.FADE_FROM_TOP,
            PanelShape.FADE_FROM_BOTTOM,
            PanelShape.FADE_FROM_LEFT,
            PanelShape.FADE_FROM_RIGHT
        )
        for (fade in fades) {
            assertEquals(listOf("banners wide panel 2: a ${fade.word} is not allowed on a banner; use a band, a lean, an outline or a mark"), problems(wide = BannerDevices(listOf(panel(), panel(fade)))), fade.word)
        }
    }

    @Test
    fun `an area outside the limits of a panel is refused for each of its numbers, and an area with too little of it on the artboard is refused`() {
        assertEquals(
            listOf("banners wide panel 1 x: 12 is too large; use a whole number from -6 to 11"),
            problems(wide = BannerDevices(listOf(panel(area = Area(12, 0, 1, 12)))))
        )
        assertEquals(
            listOf("banners strip panel 1 w: 0 is too small; use a whole number from 1 to 24"),
            problems(strip = BannerDevices(listOf(panel(area = Area(0, 0, 0, 12)))))
        )
        assertEquals(
            listOf("banners wide panel 1 h: 25 is too large; use a whole number from 1 to 24"),
            problems(wide = BannerDevices(listOf(panel(area = Area(0, 0, 4, 25)))))
        )
        assertEquals(
            listOf("banners wide panel 1: only 0 by 4 cells of it are on the artboard; at least 1 by 1 must be"),
            problems(wide = BannerDevices(listOf(panel(area = Area(-4, 0, 4, 4)))))
        )
    }

    @Test
    fun `a band too flat for its area at the proportions of the banner is refused with the rows it needs, and one that is tall enough is not`() {
        val flat = problems(wide = BannerDevices(listOf(panel(PanelShape.BAND_UP, Area(0, 10, 12, 2)))))
        assertEquals(1, flat.size, flat.toString())
        assertTrue(flat.single().startsWith("banners wide panel 1: a bandUp 12 cells wide needs at least ") && flat.single().endsWith("high or narrower"), flat.toString())
        assertEquals(1, problems(strip = BannerDevices(listOf(panel(PanelShape.BAND_DOWN_OUTLINE, Area(0, 0, 12, 12))))).size)
        assertEquals(emptyList(), problems(wide = BannerDevices(listOf(panel(PanelShape.BAND_UP, Area(0, 0, 2, 12))))), "a narrow band is as high as it needs")
        // A lean follows the band rule, as it does in a shape of the plan.
        assertEquals(1, problems(wide = BannerDevices(listOf(panel(PanelShape.LEAN_LEFT, Area(0, 10, 12, 2))))).size)
        assertEquals(
            emptyList(),
            problems(
                wide = BannerDevices(
                    listOf(
                        panel(PanelShape.RECT_OUTLINE, Area(0, 10, 12, 2)),
                        panel(PanelShape.TRIANGLE, Area(0, 10, 12, 2))
                    )
                )
            ),
            "a word with no slant has no band rule"
        )
    }

    @Test
    fun `an opacity below 20 or above 100 is refused, and 20 and 100 are not`() {
        assertEquals(
            listOf("banners wide panel 1 opacity: 19 is too small; use a whole number from 20 to 100"),
            problems(wide = BannerDevices(listOf(panel(opacity = 19))))
        )
        assertEquals(
            listOf("banners strip panel 1 opacity: 101 is too large; use a whole number from 20 to 100"),
            problems(strip = BannerDevices(listOf(panel(opacity = 101))))
        )
        assertEquals(emptyList(), problems(wide = BannerDevices(listOf(panel(opacity = 20), panel(opacity = 100)))))
    }

    @Test
    fun `a pill badge is refused on a strip and allowed on a wide banner, and the refusal says what to use`() {
        assertEquals(
            listOf("banners strip badge: a pill is for the wide banner; use family or none"),
            problems(strip = BannerDevices(listOf(panel()), badge = BannerBadge.PILL))
        )
        assertEquals(emptyList(), problems(wide = BannerDevices(listOf(panel()), badge = BannerBadge.PILL)))
        assertEquals(emptyList(), problems(strip = BannerDevices(listOf(panel()), badge = BannerBadge.NONE)))
    }

    @Test
    fun `several faults are all listed, in the order wide then strip, and a device that would meet the words is not one of them`() {
        val found = problems(
            wide = BannerDevices(listOf(panel(opacity = 5))),
            strip = BannerDevices(listOf(panel()), badge = BannerBadge.PILL)
        )
        assertEquals(2, found.size, found.toString())
        assertTrue(found[0].startsWith("banners wide") && found[1].startsWith("banners strip"), found.toString())
        // A panel over the whole banner covers the words, and no rule names it: the engine leaves it out when the
        // banner is built.
        assertEquals(emptyList(), problems(wide = BannerDevices(listOf(panel(PanelShape.RECT, Area(0, 0, 12, 12))))))
    }

    @Test
    fun `a plan with a refused device is refused by the whole acceptance, with the same sentence`() {
        val result = acceptPlan(encodePlan(planWith(wide = BannerDevices(List(5) { panel() }))), "banner-refused")
        assertTrue(
            (result as PlanResult.Refused).problems.contains("banners wide panels: has 5; use at most 4"),
            result.toString()
        )
    }
}
