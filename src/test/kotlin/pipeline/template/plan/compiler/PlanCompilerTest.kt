package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.document.CtaIcon
import io.github.clacy44.creative.pipeline.document.ShapeKind
import io.github.clacy44.creative.pipeline.document.TextTransform
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.Anchor
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.LengthUnit
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.decodeTemplate
import io.github.clacy44.creative.pipeline.template.parseLength
import io.github.clacy44.creative.pipeline.template.plan.Area
import io.github.clacy44.creative.pipeline.template.plan.EyebrowCase
import io.github.clacy44.creative.pipeline.template.plan.FillRole
import io.github.clacy44.creative.pipeline.template.plan.HeadlineSize
import io.github.clacy44.creative.pipeline.template.plan.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.LogoSize
import io.github.clacy44.creative.pipeline.template.plan.Panel
import io.github.clacy44.creative.pipeline.template.plan.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.Picture
import io.github.clacy44.creative.pipeline.template.plan.PictureFocus
import io.github.clacy44.creative.pipeline.template.plan.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.PlanLogo
import io.github.clacy44.creative.pipeline.template.plan.Role
import io.github.clacy44.creative.pipeline.template.plan.assertOwnWithPicture
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanRefused
import io.github.clacy44.creative.pipeline.template.plan.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.encodeTemplate
import io.github.clacy44.creative.pipeline.template.plan.planShapes
import io.github.clacy44.creative.pipeline.template.templateProblems
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PlanCompilerTest {
    private val plans = goodPlanFiles.map { it to readPlan(it) }

    @Test
    fun `every good plan compiles to a template with no problems, and the compiled text reads back as the same template`() {
        for ((file, plan) in plans) {
            val template = compiled(plan, "made-abcd1234")
            assertEquals(emptyList(), templateProblems(template), file)
            assertEquals("made-abcd1234", template.id)
            assertEquals(plan.name, template.name)
            assertEquals(AspectClass.entries.toSet(), template.layouts.keys)
            assertEquals(template, decodeTemplate(encodeTemplate(template)), file)
        }
    }

    @Test
    fun `the same plan and id give byte-identical template text, and a different id gives a different one`() {
        for ((file, plan) in plans) {
            val first = encodeTemplate(compiled(plan, "made-abcd1234"))
            repeat(3) { assertEquals(first, encodeTemplate(compiled(readPlan(file), "made-abcd1234")), file) }
            assertNotEquals(encodeTemplate(compiled(plan, "made-abcd1235")), first)
        }
    }

    @Test
    fun `the wide and strip layouts are the family's own, unchanged`() {
        for ((file, plan) in plans) {
            val base = assertNotNull(builtInTemplate(plan.type.name.lowercase()))
            val template = compiled(plan)
            // The family's own layout, drawn in the plan's landscape colors when they are not the family's
            // (PlanBannerTest); the family's object itself otherwise. Both carry the picture share the compiler writes
            // (BannerShare.kt) and nothing else is different.
            assertOwnWithPicture(
                bannerLayout(base.layouts.getValue(AspectClass.WIDE), plan.layouts.landscape),
                template.layouts.getValue(AspectClass.WIDE),
                file
            )
            assertOwnWithPicture(
                bannerLayout(base.layouts.getValue(AspectClass.STRIP), plan.layouts.landscape),
                template.layouts.getValue(AspectClass.STRIP),
                file
            )
            assertEquals(base.categories, template.categories)
        }
    }

    @Test
    fun `every item's style is the family's style for that slot in that shape, except what the plan sets`() {
        for ((file, plan) in plans) {
            val base = assertNotNull(builtInTemplate(plan.type.name.lowercase()))
            val template = compiled(plan)
            for (shape in planShapes) {
                val layout = template.layouts.getValue(shape)
                val baseLayout = base.layouts.getValue(shape)
                for (item in layout.stacks.flatMap { it.items }) {
                    val own = baseLayout.stacks.flatMap { it.items }.first { it.slot == item.slot }
                    val where = "$file ${shape.name} ${item.slot}"
                    assertEquals(own.style.font, item.style.font, where)
                    assertEquals(own.style.weight, item.style.weight, where)
                    assertEquals(own.style.maxLines, item.style.maxLines, where)
                    assertEquals(own.style.lineHeight, item.style.lineHeight, where)
                    assertEquals(own.style.letterSpacing, item.style.letterSpacing, where)
                    assertEquals(own.gapBefore, item.gapBefore, where)
                    assertEquals(own.yields, item.yields, where)
                    if (item.slot != "headline") assertEquals(own.style.maxSize, item.style.maxSize, where)
                    if (item.slot != "headline") assertEquals(own.style.minSize, item.style.minSize, where)
                    if (item.slot == "cta") {
                        assertEquals(own.cta!!.padX, item.cta!!.padX, where)
                        assertEquals(own.cta.padY, item.cta.padY, where)
                    }
                }
            }
        }
    }

    @Test
    fun `every length term of a compiled template of the five shapes the plan writes is finite and at most 2 and a half in size, or 100 in pixels`() {
        for ((file, plan) in plans) {
            val template = compiled(plan)
            for (shape in planShapes) for (length in lengthsOf(template.layouts.getValue(shape))) {
                for (term in parseLength(length).terms) {
                    val limit = if (term.unit == LengthUnit.PX) 100.0 else 2.5
                    assertTrue(term.value.isFinite() && abs(term.value) <= limit, "$file ${shape.name}: $length")
                }
            }
        }
    }

    private fun lengthsOf(layout: ClassLayout): List<String> = buildList {
        fun box(b: BoxSpec) { addAll(listOf(b.x, b.y, b.w, b.h)) }
        layout.shapes.forEach { box(it.box); it.cornerRadius?.let(::add) }
        layout.hero?.let { box(it.box) }
        box(layout.logo)
        layout.badge?.let { box(it.box); add(it.maxSize) }
        layout.stacks.forEach { stack ->
            box(stack.box)
            stack.items.forEach { item ->
                add(item.gapBefore); add(item.style.maxSize); add(item.style.minSize)
                item.cta?.let { add(it.padX); add(it.padY); if (it.radius != "pill") add(it.radius) }
            }
        }
    }

    @Test
    fun `an area compiles to twelfths of the width and the height`() {
        val template = compiled(basePlan)
        val square = template.layouts.getValue(AspectClass.SQUARE)
        assertEquals("0w", square.stacks.first().box.x)
        assertEquals("0.25h", square.stacks.first().box.y)
        // The text area's right side (x + w = 6) lies on the picture window's edge, so the column ends a fifth of a
        // cell in: 6 cells less a fifth of a cell is 5.8 twelfths, which is (6 - 0.2) / 12 = 0.483333 of the width
        // (PlanInsetsTest).
        assertEquals("0.483333w", square.stacks.first().box.w)
        assertEquals("0.5h", square.stacks.first().box.h)
        assertEquals("0.166667h", square.stacks.last().box.h)
    }

    @Test
    fun `panels become shapes in order, with the slot, shape, opacity and side of the picture the plan gave`() {
        val plan = basePlan.withShape(AspectClass.SQUARE) {
            it.copy(panels = listOf(
                Panel(PanelShape.ROUNDED, Area(0, 0, 6, 12), Role.PRIMARY, 100, false),
                Panel(PanelShape.SLANT_UP, Area(6, 8, 6, 4), Role.ACCENT, 60, true),
                Panel(PanelShape.SLANT_DOWN, Area(6, 0, 6, 2), Role.INK, 100, true),
                Panel(PanelShape.ARCH, Area(9, 0, 3, 4), Role.SURFACE, 100, true)
            ))
        }
        val shapes = compiled(plan).layouts.getValue(AspectClass.SQUARE).shapes
        assertEquals(listOf("panel-1", "panel-2", "panel-3", "panel-4"), shapes.map { it.slot })
        assertEquals(
            listOf(ShapeKind.RECT, ShapeKind.POLYGON, ShapeKind.POLYGON, ShapeKind.ARCH),
            shapes.map { it.shape }
        )
        assertEquals("0.03u", shapes[0].cornerRadius)
        assertEquals(null, shapes[1].cornerRadius)
        assertEquals(listOf(false, true, true, true), shapes.map { it.aboveHero })
        assertEquals(listOf(1.0, 0.6, 1.0, 1.0), shapes.map { it.opacity })
        assertEquals(listOf(0.0 to 0.18, 1.0 to 0.0, 1.0 to 1.0, 0.0 to 1.0), shapes[1].points.map { it.x to it.y })
        assertEquals(listOf(0.0 to 0.0, 1.0 to 0.18, 1.0 to 1.0, 0.0 to 1.0), shapes[2].points.map { it.x to it.y })
        assertEquals(
            listOf("brand:primary", "brand:accent", "brand:ink", "brand:surface"),
            shapes.map { it.fill!!.color }
        )
    }

    @Test
    fun `the picture becomes the hero with its mask, focus and zoom`() {
        val plan = basePlan.withShape(AspectClass.SQUARE) { it.copy(picture = Picture(Area(6, 0, 6, 12), PictureMask.ARCH, PictureFocus.TOP, 130)) }
        val hero = assertNotNull(compiled(plan).layouts.getValue(AspectClass.SQUARE).hero)
        assertEquals(ShapeKind.ARCH, hero.mask!!.shape)
        assertEquals(0.5 to 0.3, hero.focusX to hero.focusY)
        assertEquals(1.3, hero.zoom)
        val none = compiled(basePlan.withShape(AspectClass.SQUARE) { it.copy(picture = null) })
            .layouts
            .getValue(AspectClass.SQUARE)
        assertEquals(null, none.hero)
    }

    @Test
    fun `the text color follows what the words sit on and the button color follows the plan`() {
        val onPrimary = compiled(basePlan).layouts.getValue(AspectClass.SQUARE)
        assertEquals(
            setOf("brand:onPrimary"),
            onPrimary.stacks.asSequence()
                .flatMap { it.items }
                .filter { it.slot != "cta" }
                .map { it.style.color }
                .toSet()
        )
        assertEquals("brand:accent", onPrimary.stacks.flatMap { it.items }.first { it.slot == "cta" }.cta!!.fill)
        assertEquals("brand:onAccent", onPrimary.stacks.flatMap { it.items }.first { it.slot == "cta" }.cta!!.textColor)
        val onSurface = compiled(readPlan(goodPlanFiles[1])).layouts.getValue(AspectClass.SQUARE)
        assertEquals(
            setOf("brand:ink"),
            onSurface.stacks.asSequence()
                .flatMap { it.items }
                .filter { it.slot != "cta" }
                .map { it.style.color }
                .toSet()
        )
        assertEquals("brand:primary", onSurface.stacks.flatMap { it.items }.first { it.slot == "cta" }.cta!!.fill)
        assertEquals(
            "brand:onPrimary",
            onSurface.stacks.flatMap { it.items }.first { it.slot == "cta" }.cta!!.textColor
        )
        val onInk = compiled(
            basePlan.withShape(AspectClass.SQUARE) { it.copy(background = Role.INK, panels = listOf(it.panels[1])) }
        ).layouts.getValue(AspectClass.SQUARE)
        assertEquals(
            setOf("brand:surface"),
            onInk.stacks.asSequence().flatMap { it.items }.filter { it.slot != "cta" }.map { it.style.color }.toSet()
        )
    }

    @Test
    fun `a button with no area is the last item of the text column, and one with an area is a stack of its own`() {
        val inColumn = compiled(basePlan).layouts.getValue(AspectClass.SQUARE)
        assertEquals(listOf("main", "legal"), inColumn.stacks.map { it.id })
        assertEquals(listOf("eyebrow", "headline", "subheadline", "cta"), inColumn.stacks.first().items.map { it.slot })
        val own = compiled(readPlan(goodPlanFiles[2])).layouts.getValue(AspectClass.LANDSCAPE)
        assertEquals(listOf("main", "cta", "legal"), own.stacks.map { it.id })
        assertEquals(listOf("eyebrow", "headline", "subheadline"), own.stacks.first().items.map { it.slot })
        assertEquals(listOf("cta"), own.stacks[1].items.map { it.slot })
        assertEquals("0px", own.stacks[1].items.first().cta!!.radius)
        assertEquals(CtaIcon.NONE, own.stacks[1].items.first().cta!!.icon)
    }

    @Test
    fun `the headline is a size larger or smaller by the factor the plan names, and the eyebrow's case follows the plan`() {
        fun headline(
            size: HeadlineSize,
            eyebrow: EyebrowCase
        ) = compiled(
            basePlan.withShape(AspectClass.SQUARE) { it.copy(text = it.text.copy(size = size, eyebrow = eyebrow)) }
        )
            .layouts.getValue(AspectClass.SQUARE).stacks.first().items
        val regular = headline(HeadlineSize.REGULAR, EyebrowCase.UPPER)
        assertEquals("0.12075u", regular.first { it.slot == "headline" }.style.maxSize)
        assertEquals(TextTransform.UPPERCASE, regular.first { it.slot == "eyebrow" }.style.transform)
        val small = headline(HeadlineSize.SMALL, EyebrowCase.AS_WRITTEN)
        assertEquals("0.105u", small.first { it.slot == "headline" }.style.maxSize)
        assertEquals("0.0425u", small.first { it.slot == "headline" }.style.minSize)
        assertEquals(TextTransform.NONE, small.first { it.slot == "eyebrow" }.style.transform)
        assertEquals(
            "0.1365u",
            headline(HeadlineSize.LARGE, EyebrowCase.UPPER).first { it.slot == "headline" }.style.maxSize
        )
    }

    @Test
    fun `a badge becomes a round box for a circle or a burst, with the plan's tilt, and none for none`() {
        val round = compiled(basePlan).layouts.getValue(AspectClass.SQUARE).badge!!
        assertEquals(1.0, round.box.aspect)
        assertEquals(-8.0, round.rotation)
        assertEquals("brand:accent", round.fill)
        assertEquals("brand:onAccent", round.textColor)
        val pill = compiled(readPlan(goodPlanFiles[2])).layouts.getValue(AspectClass.TALL).badge!!
        assertEquals(null, pill.box.aspect)
        assertEquals(-6.0, pill.rotation)
        assertEquals(null, compiled(basePlan).layouts.getValue(AspectClass.SKYSCRAPER).badge)
    }

    @Test
    fun `the logo sits at the chosen place at the family's width and its height times the size`() {
        val base = builtInTemplate("diagonal")!!.layouts.getValue(AspectClass.SQUARE).logo
        assertEquals("0.12u", base.h)
        val places = LogoCorner.entries.associateWith { place ->
            compiled(basePlan.withShape(AspectClass.SQUARE) { it.copy(logo = PlanLogo(place, LogoSize.LARGE)) })
                .layouts
                .getValue(AspectClass.SQUARE)
                .logo
        }
        for (logo in places.values) {
            assertEquals(base.w, logo.w)
            assertEquals("0.15u", logo.h)
        }
        assertEquals("0w" to "0h", places.getValue(LogoCorner.TOP_LEFT).let { it.x to it.y })
        assertEquals("0.5w - 0.15w" to "0h", places.getValue(LogoCorner.TOP).let { it.x to it.y })
        assertEquals("1w - 0.3w" to "0h", places.getValue(LogoCorner.TOP_RIGHT).let { it.x to it.y })
        assertEquals("0w" to "1h - 0.15u", places.getValue(LogoCorner.BOTTOM_LEFT).let { it.x to it.y })
        assertEquals("1w - 0.3w" to "1h - 0.15u", places.getValue(LogoCorner.BOTTOM_RIGHT).let { it.x to it.y })
        assertEquals(Anchor.BOTTOM_RIGHT, places.getValue(LogoCorner.BOTTOM_RIGHT).anchor)
    }

    @Test
    fun `the drop order is the built-ins' own in every shape`() {
        for ((_, plan) in plans) for ((_, layout) in compiled(plan).layouts) assertEquals(
            listOf("badge", "subheadline", "eyebrow", "legal"),
            layout.dropOrder
        )
    }

    @Test
    fun `a plan that was not checked is refused with a sentence and never throws`() {
        val onSecondary = basePlan.copy(
            layouts = basePlan.layouts.copy(
                square = basePlan.layouts.square.copy(background = Role.SECONDARY, panels = emptyList())
            )
        )
        val refused = assertIs<PlanRefused>(compilePlan(onSecondary, "made-test"))
        assertEquals("square text area: the background behind it is secondary, which has no text color; use primary, accent, surface or ink", refused.problems.first())
        val badId = assertIs<PlanRefused>(compilePlan(basePlan, "Not An Id"))
        assertEquals(listOf("compile: template id \"Not An Id\" must be lowercase letters and digits joined by single hyphens"), badId.problems)
        val outOfRange = basePlan.withShape(AspectClass.SQUARE) { it.copy(text = it.text.copy(area = Area(Int.MAX_VALUE, Int.MIN_VALUE, Int.MAX_VALUE, Int.MIN_VALUE))) }
        val outOfBounds = assertIs<PlanRefused>(compilePlan(outOfRange, "made-test"))
        assertTrue(
            outOfBounds.problems.first().startsWith("compile: made-test/square stack \"main\" x: "),
            outOfBounds.problems.first()
        )
        assertTrue(outOfBounds.problems.all { "is not a length" in it }, outOfBounds.problems.toString())
    }

    private fun withPanel(panel: Panel) = basePlan.withShape(AspectClass.SQUARE) { it.copy(panels = it.panels + panel) }

    private fun squareShapes(plan: LayoutPlan) = compiled(plan).layouts.getValue(AspectClass.SQUARE)

    @Test
    fun `a circle panel is a filled oval in a square box, and a plain oval still fills its area`() {
        val area = Area(7, 1, 4, 3)
        val circle = squareShapes(withPanel(Panel(PanelShape.CIRCLE, area, Role.ACCENT, 100, true))).shapes.last()
        assertEquals("panel-3", circle.slot)
        assertEquals(ShapeKind.ELLIPSE, circle.shape)
        assertEquals(1.0, circle.box.aspect)
        assertEquals("brand:accent", circle.fill!!.color)
        assertEquals(null, circle.stroke)
        assertTrue(circle.aboveHero)
        val oval = squareShapes(withPanel(Panel(PanelShape.ELLIPSE, area, Role.ACCENT, 100, true))).shapes.last()
        assertEquals(null, oval.box.aspect)
        assertEquals(circle.box.copy(aspect = null), oval.box)
    }

    @Test
    fun `a ring panel is an outline in the panel's color with no fill, in a square box`() {
        val ring = squareShapes(withPanel(Panel(PanelShape.RING, Area(7, 1, 4, 3), Role.PRIMARY, 80, false)))
            .shapes
            .last()
        assertEquals(ShapeKind.ELLIPSE, ring.shape)
        assertEquals(1.0, ring.box.aspect)
        assertEquals(null, ring.fill)
        assertEquals("brand:primary", ring.stroke!!.color)
        assertEquals("0.012u", ring.stroke.width)
        assertEquals(0.8, ring.opacity)
        assertEquals(false, ring.aboveHero)
    }

    private fun heroOf(mask: PictureMask, background: Role = Role.SURFACE) =
        squareShapes(basePlan.withShape(AspectClass.SQUARE) { it.copy(background = background, panels = emptyList(), button = it.button.copy(color = if (background == Role.ACCENT) FillRole.PRIMARY else FillRole.ACCENT), picture = it.picture!!.copy(mask = mask)) }).hero!!

    @Test
    fun `the picture masks compile to a mask, a square box for the circle ones and an outline for the outlined ones`() {
        assertEquals(null, heroOf(PictureMask.NONE).mask)
        assertEquals(ShapeKind.ELLIPSE, heroOf(PictureMask.ELLIPSE).mask!!.shape)
        assertEquals(ShapeKind.ARCH, heroOf(PictureMask.ARCH).mask!!.shape)
        assertEquals(ShapeKind.ARCH, heroOf(PictureMask.ARCH_OUTLINED).mask!!.shape)
        assertEquals(ShapeKind.ELLIPSE, heroOf(PictureMask.CIRCLE).mask!!.shape)
        assertEquals(ShapeKind.ELLIPSE, heroOf(PictureMask.CIRCLE_OUTLINED).mask!!.shape)
        for (mask in listOf(PictureMask.NONE, PictureMask.ELLIPSE, PictureMask.ARCH, PictureMask.CIRCLE)) {
            assertEquals(null, heroOf(mask).stroke, mask.name)
        }
        for (mask in listOf(PictureMask.ARCH_OUTLINED, PictureMask.CIRCLE_OUTLINED)) {
            val stroke = heroOf(mask).stroke!!
            assertEquals("brand:primary", stroke.color, mask.name)
            assertEquals("0.006u", stroke.width, mask.name)
        }
        for (mask in listOf(PictureMask.NONE, PictureMask.ELLIPSE, PictureMask.ARCH, PictureMask.ARCH_OUTLINED)) assertEquals(null, heroOf(mask).box.aspect, mask.name)
        for (mask in listOf(PictureMask.CIRCLE, PictureMask.CIRCLE_OUTLINED)) assertEquals(1.0, heroOf(mask).box.aspect, mask.name)
    }

    @Test
    fun `an outlined window is outlined in the accent color where the background is primary or ink, and in the primary color elsewhere`() {
        for (mask in listOf(PictureMask.ARCH_OUTLINED, PictureMask.CIRCLE_OUTLINED)) {
            for (background in listOf(Role.PRIMARY, Role.INK)) assertEquals(
                "brand:accent",
                heroOf(mask, background).stroke!!.color,
                "$mask on $background"
            )
            for (background in listOf(Role.SURFACE, Role.ACCENT)) assertEquals(
                "brand:primary",
                heroOf(mask, background).stroke!!.color,
                "$mask on $background"
            )
        }
    }

    @Test
    fun `a plan with each of the new words compiles to a template with no problems, and it reads back as the same template`() {
        val plan = basePlan.withShape(AspectClass.SQUARE) {
            it.copy(
                panels = it.panels + listOf(Panel(PanelShape.CIRCLE, Area(8, 0, 4, 4), Role.ACCENT, 100, true), Panel(PanelShape.RING, Area(7, 6, 4, 4), Role.INK, 100, true)),
                picture = it.picture!!.copy(mask = PictureMask.CIRCLE_OUTLINED)
            )
        }.withShape(AspectClass.TALL) { it.copy(picture = it.picture!!.copy(mask = PictureMask.ARCH_OUTLINED)) }
        val template = compiled(plan)
        assertEquals(emptyList(), templateProblems(template))
        assertEquals(template, decodeTemplate(encodeTemplate(template)))
    }
}
