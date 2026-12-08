package io.github.clacy44.creative.pipeline.template.plan

import io.github.clacy44.creative.pipeline.document.style.BadgeShape
import io.github.clacy44.creative.pipeline.document.style.CtaIcon
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanOk
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanRefused
import io.github.clacy44.creative.pipeline.template.plan.compiler.bannerLayout
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.encodeTemplate
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.MAX_LAYOUT_SHAPES
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.BannerBadge
import io.github.clacy44.creative.pipeline.template.plan.model.BannerButton
import io.github.clacy44.creative.pipeline.template.plan.model.BannerDevices
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonIcon
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonShape
import io.github.clacy44.creative.pipeline.template.plan.model.FamilyDecor
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PlanBanners
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.pipeline.template.templateProblems
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * What a plan's banner devices compile to in the wide and strip layouts (PlanBanner.kt), and that a plan without them
 * compiles to what it always did.
 */
/**
 * The layout of a wide or strip compiled from a plan is the family's [own] layout (what the plan adds apart) with the
 * picture share the compiler writes: nothing else of it moves.
 */
internal fun assertOwnWithPicture(own: ClassLayout, compiled: ClassLayout, message: String) {
    assertEquals(own, compiled.copy(bannerPicture = null), message)
    assertNotNull(compiled.bannerPicture, "$message carries bannerPicture")
}

class PlanBannerCompileTest {
    private val shapes = listOf(AspectClass.WIDE, AspectClass.STRIP)

    private fun panel(shape: PanelShape, area: Area = Area(10, 0, 1, 12), opacity: Int = 100) = Panel(
        shape,
        area,
        Role.ACCENT,
        opacity,
        false
    )

    private fun own(family: String, shape: AspectClass): ClassLayout = checkNotNull(builtInTemplate(family))
        .layouts
        .getValue(shape)

    private fun planOf(family: String, banners: PlanBanners?): LayoutPlan = checkNotNull(builtInPlan(family)).copy(
        banners = banners
    )

    @Test
    fun `no banners, empty banners and no devices for a shape give the family's own layout object, and the same bytes, in every built-in plan`() {
        for (family in planFamilyIds) {
            val plain = compiled(planOf(family, null))
            for (banners in listOf(PlanBanners(), PlanBanners(strip = BannerDevices(listOf(panel(PanelShape.RULE)))))) {
                val template = compiled(planOf(family, banners))
                assertOwnWithPicture(
                    own(family, AspectClass.WIDE),
                    template.layouts.getValue(AspectClass.WIDE),
                    "$family wide"
                )
                if (banners.strip == null) assertEquals(encodeTemplate(plain), encodeTemplate(template), family)
            }
            val landscape = checkNotNull(builtInPlan(family)).layouts.landscape
            for (shape in shapes) assertSame(
                own(family, shape),
                bannerLayout(own(family, shape), landscape, null, shape),
                "$family ${shape.word} with no devices"
            )
        }
    }

    @Test
    fun `devices for one shape change that shape's layout only, and the five shapes of the plan are as they were`() {
        for (family in planFamilyIds) {
            val plain = compiled(planOf(family, null))
            val withWide = compiled(planOf(family, PlanBanners(wide = BannerDevices(listOf(panel(PanelShape.RULE))))))
            assertOwnWithPicture(
                own(family, AspectClass.STRIP),
                withWide.layouts.getValue(AspectClass.STRIP),
                "$family strip"
            )
            for (shape in planShapes) assertEquals(
                plain.layouts.getValue(shape),
                withWide.layouts.getValue(shape),
                "$family ${shape.word}"
            )
            assertNotEquals(
                plain.layouts.getValue(AspectClass.WIDE),
                withWide.layouts.getValue(AspectClass.WIDE),
                "$family wide"
            )
        }
    }

    @Test
    fun `each device is a shape with the slot banner and its number, an arcs panel is three shapes and a mark is the small shapes of its slots, and nothing is put before the family's own shapes`() {
        val devices = BannerDevices(
            listOf(
                panel(PanelShape.BAND_UP, Area(0, 10, 12, 2)),
                panel(PanelShape.ARCS, Area(0, 0, 4, 4)),
                panel(PanelShape.DOTS, Area(0, 8, 4, 4), 60),
                panel(PanelShape.RECT_OUTLINE, Area(5, 1, 2, 2))
            )
        )
        for (family in planFamilyIds) for (shape in shapes) {
            val before = own(family, shape)
            val layout = bannerLayout(before, checkNotNull(builtInPlan(family)).layouts.landscape, devices, shape)
            assertEquals(
                before.shapes,
                layout.shapes.take(before.shapes.size),
                "$family ${shape.word}: the family's shapes come first, in order"
            )
            val added = layout.shapes.drop(before.shapes.size)
            val slots = added.map { it.slot }
            assertTrue(slots.all { isBannerSlotOf(it) }, slots.toString())
            assertEquals(listOf("banner-1", "banner-2", "banner-2-arc2", "banner-2-arc3"), slots.take(4), "$family ${shape.word}")
            assertTrue(slots.drop(4).dropLast(1).isNotEmpty() && slots.drop(4).dropLast(1).all { it.startsWith("banner-3-m") } && slots.last() == "banner-4", slots.toString())
            assertTrue(layout.shapes.size <= MAX_LAYOUT_SHAPES, "$family ${shape.word}: ${layout.shapes.size} shapes")
        }
    }

    private fun isBannerSlotOf(slot: String) = Regex("banner-\\d+(-m\\d+|-arc\\d+)?").matches(slot)

    @Test
    fun `four marks together stay inside the most shapes a layout may hold, whatever the family already draws`() {
        val marks = BannerDevices(List(4) { panel(PanelShape.DOTS, Area(it * 2, 8, 4, 4)) })
        for (family in planFamilyIds) for (shape in shapes) {
            val layout = bannerLayout(
                own(family, shape),
                checkNotNull(builtInPlan(family)).layouts.landscape,
                marks,
                shape
            )
            assertTrue(layout.shapes.size <= MAX_LAYOUT_SHAPES, "$family ${shape.word}: ${layout.shapes.size}")
            assertTrue(
                layout.shapes.any { it.slot.startsWith("banner-1-m") },
                "$family ${shape.word}: the first mark has its shapes"
            )
        }
    }

    @Test
    fun `familyDecor drop takes out the family's shapes that are not in the color of its ground, and keep takes out none`() {
        var removedSomewhere = false
        for (family in planFamilyIds) for (shape in shapes) {
            val before = own(family, shape)
            val landscape = checkNotNull(builtInPlan(family)).layouts.landscape
            val kept = bannerLayout(before, landscape, BannerDevices(emptyList(), FamilyDecor.KEEP), shape)
            val dropped = bannerLayout(before, landscape, BannerDevices(emptyList(), FamilyDecor.DROP), shape)
            assertEquals(before.shapes, kept.shapes, "$family ${shape.word} keep")
            val ground = before.background
            assertEquals(before.shapes.filter { (it.fill?.color ?: it.stroke?.color)?.let { color -> color != ground } != true }, dropped.shapes, "$family ${shape.word} drop")
            if (dropped.shapes.size < before.shapes.size) removedSomewhere = true
        }
        assertTrue(
            removedSomewhere,
            "positive control: at least one family has a shape that is not in its ground's color"
        )
    }

    @Test
    fun `button plan gives the banner button the corners and the icon of the plan's button and keeps its color and padding, and button family leaves it alone`() {
        val family = "arch"
        val before = own(family, AspectClass.WIDE).stacks.flatMap { it.items }.mapNotNull { it.cta }.first()
        for ((buttonShape, radius) in listOf(ButtonShape.PILL to "pill", ButtonShape.ROUNDED to "0.012u", ButtonShape.SQUARE to "0px")) {
            for ((buttonIcon, icon) in listOf(ButtonIcon.ARROW to CtaIcon.ARROW, ButtonIcon.CHEVRON to CtaIcon.CHEVRON, ButtonIcon.NONE to CtaIcon.NONE)) {
                val plan = checkNotNull(builtInPlan(family)).withShape(AspectClass.LANDSCAPE) { it.copy(button = it.button.copy(shape = buttonShape, icon = buttonIcon)) }
                val onPlan = compiled(plan.copy(banners = PlanBanners(wide = BannerDevices(listOf(panel(PanelShape.RULE)), button = BannerButton.PLAN))))
                val cta = onPlan.layouts.getValue(AspectClass.WIDE).stacks.flatMap { it.items }.mapNotNull { it.cta }.first()
                assertEquals(radius, cta.radius, "$buttonShape")
                assertEquals(icon, cta.icon, "$buttonIcon")
                assertEquals(before.copy(radius = radius, icon = icon), cta, "color and padding are the banner's own")
                val onFamily = compiled(
                    plan.copy(banners = PlanBanners(wide = BannerDevices(listOf(panel(PanelShape.RULE)))))
                )
                assertEquals(
                    before,
                    onFamily.layouts
                        .getValue(AspectClass.WIDE)
                        .stacks
                        .flatMap { it.items }
                        .mapNotNull { it.cta }
                        .first(),
                    "button family"
                )
            }
        }
    }

    @Test
    fun `the badge choices are that family keeps the family's badge, none takes it out, and a pill is a pill at the right edge of the wide banner`() {
        val withBadge = planFamilyIds.first { own(it, AspectClass.WIDE).badge != null }
        fun wide(badge: BannerBadge) = compiled(
            planOf(withBadge, PlanBanners(wide = BannerDevices(listOf(panel(PanelShape.RULE)), badge = badge)))
        ).layouts.getValue(AspectClass.WIDE).badge
        assertEquals(own(withBadge, AspectClass.WIDE).badge, wide(BannerBadge.FAMILY))
        assertNull(wide(BannerBadge.NONE))
        val pill = assertNotNull(wide(BannerBadge.PILL))
        assertEquals(BadgeShape.PILL, pill.shape)
        assertEquals(0.0, pill.rotation)
        assertEquals("0.11h", pill.maxSize)
        assertEquals("0.745w - 0.9h", pill.box.x)
        assertEquals(
            own(withBadge, AspectClass.WIDE).badge?.fill,
            pill.fill,
            "the color of the family's badge is kept"
        )
    }

    @Test
    fun `a compiled plan with devices passes the template's own checks, in every family`() {
        val devices = BannerDevices(
            listOf(
                panel(PanelShape.RULE),
                panel(PanelShape.ARCS, Area(0, 0, 4, 4)),
                panel(PanelShape.DOTS, Area(0, 8, 4, 4), 60),
                panel(PanelShape.RECT_OUTLINE, Area(0, 10, 12, 2))
            ),
            FamilyDecor.DROP,
            BannerButton.PLAN
        )
        for (family in planFamilyIds) {
            val plan = planOf(family, PlanBanners(devices, devices))
            assertEquals(emptyList(), checkPlan(plan), family)
            val result = compilePlan(plan, "made-test")
            assertEquals(emptyList(), (result as? PlanRefused)?.problems ?: emptyList(), family)
            assertEquals(emptyList(), templateProblems((result as PlanOk).value), family)
        }
    }
}
