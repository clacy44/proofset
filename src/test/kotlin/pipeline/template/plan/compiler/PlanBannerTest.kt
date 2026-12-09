package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.larkwell
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.limitCopy
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.assertOwnWithPicture
import io.github.clacy44.creative.pipeline.template.plan.builtInPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.Badge
import io.github.clacy44.creative.pipeline.template.plan.model.BadgeStyle
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.TextAlign
import io.github.clacy44.creative.pipeline.template.plan.planFamilyIds
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.pipeline.template.templateProblems
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag

/** The two shapes whose layout a plan does not write. */
private val bannerShapes = listOf(AspectClass.WIDE, AspectClass.STRIP)

private val grounds = listOf(Role.PRIMARY, Role.ACCENT, Role.SURFACE, Role.INK)

private val buttons = listOf(FillRole.PRIMARY, FillRole.ACCENT)

/** The ground and the button color each family draws its own wide and strip in. */
private val ownColors = mapOf(
    "diagonal" to (Role.PRIMARY to FillRole.ACCENT),
    "orbit" to (Role.SURFACE to FillRole.PRIMARY),
    "arch" to (Role.SURFACE to FillRole.ACCENT),
    "fullbleed" to (Role.PRIMARY to FillRole.ACCENT)
)

/**
 * Every ground and button color a landscape may pair, with the family's own pair left out: a button in the text column
 * is never the color it sits on; a button with its own area is covered by the test below.
 */
private fun recolorings(family: String): List<Pair<Role, FillRole>> =
    grounds.flatMap { ground -> buttons.map { ground to it } }.filter { (ground, button) -> ground != button.toRole() && ground to button != ownColors.getValue(family) }

private fun FillRole.toRole() = if (this == FillRole.PRIMARY) Role.PRIMARY else Role.ACCENT

private fun brandRef(role: Role) = "brand:${role.name.lowercase()}"

private fun textOn(role: Role) = when (role) {
    Role.PRIMARY -> "brand:onPrimary"
    Role.ACCENT -> "brand:onAccent"
    Role.SURFACE -> "brand:ink"
    Role.INK -> "brand:surface"
    Role.SECONDARY -> error("no text color")
}

/**
 * The built-in plan of [family] with its landscape layout set on [ground] with a button of [button]: nothing under the
 * words but the ground itself.
 */
private fun planOn(family: String, ground: Role, button: FillRole, badge: Badge? = null): LayoutPlan {
    val plan = checkNotNull(builtInPlan(family))

    return plan.withShape(AspectClass.LANDSCAPE) {
        it.copy(
            background = ground,
            panels = emptyList(),
            picture = null,
            button = it.button.copy(color = button),
            badge = badge ?: it.badge
        )
    }
}

private fun familyLayout(family: String, shape: AspectClass): ClassLayout = checkNotNull(builtInTemplate(family))
    .layouts
    .getValue(shape)

private fun ClassLayout.colors(): List<String> = buildList {
    add(background)

    for (shape in shapes) {
        shape.fill?.color?.let { add(it) }
        shape.fill?.gradient?.stops?.forEach { add(it.color) }
        shape.stroke?.let { add(it.color) }
    }
}

@Tag("slow")
class PlanBannerTest {
    @Test
    fun `a landscape on the family's own ground with the family's own button color gives the family's own layout object, in every built-in plan`() {
        for (family in planFamilyIds)
            for (shape in bannerShapes) {
                val plan = checkNotNull(builtInPlan(family))
                val own = familyLayout(family, shape)
                assertSame(own, bannerLayout(own, plan.layouts.landscape), "$family ${shape.word}")
                assertOwnWithPicture(own, compiled(plan).layouts.getValue(shape), "$family ${shape.word} compiled")
            }
    }

    @Test
    fun `the family's own pair of ground and button color gives the family's own layout in every wide and strip, and every other pair gives a different one`() {
        for (family in planFamilyIds) {
            val (ground, button) = ownColors.getValue(family)
            val template = compiled(planOn(family, ground, button))

            for (shape in bannerShapes)
                assertOwnWithPicture(familyLayout(family, shape), template.layouts.getValue(shape), "$family ${shape.word}")

            for ((otherGround, otherButton) in recolorings(family))
                for (shape in bannerShapes)
                    assertNotEquals(
                        familyLayout(family, shape),
                        compiled(planOn(family, otherGround, otherButton)).layouts.getValue(shape),
                        "$family ${shape.word} ${otherGround.name.lowercase()} ${otherButton.name.lowercase()}"
                    )
        }
    }

    @Test
    fun `a plan with the family's colors compiles its wide and strip layouts to the same text as the family's, whatever else the plan writes`() {
        val plan = checkNotNull(builtInPlan("orbit")).withShape(AspectClass.LANDSCAPE) { it.copy(badge = null, text = it.text.copy(align = TextAlign.CENTER)) }
        val template = compiled(plan)

        for (shape in bannerShapes)
            assertOwnWithPicture(familyLayout("orbit", shape), template.layouts.getValue(shape), shape.word)
    }

    @Test
    fun `the ground behind the landscape's words becomes the background of the wide and strip, and every word on it takes the text color of that ground`() {
        for (family in planFamilyIds)
            for ((ground, button) in recolorings(family)) {
                val template = compiled(planOn(family, ground, button))

                for (shape in bannerShapes) {
                    val layout = template.layouts.getValue(shape)
                    val where = "$family ${shape.word} on ${ground.name.lowercase()} with a ${button.name.lowercase()} button"
                    assertEquals(brandRef(ground), layout.background, where)

                    for (item in layout.stacks.flatMap { it.items }) {
                        val cta = item.cta

                        if (cta == null)
                            assertEquals(textOn(ground), item.style.color, "$where ${item.slot}")
                        else {
                            assertEquals(brandRef(button.toRole()), cta.fill, "$where button fill")
                            assertEquals(textOn(button.toRole()), cta.textColor, "$where button label")
                            assertEquals(textOn(button.toRole()), item.style.color, "$where button style")
                        }
                    }
                }
            }
    }

    @Test
    fun `the shapes the family draws on its own ground take the new ground, and the others the button color, in every family`() {
        for (family in planFamilyIds)
            for ((ground, button) in recolorings(family)) {
                val template = compiled(planOn(family, ground, button))

                for (shape in bannerShapes) {
                    val own = familyLayout(family, shape)
                    val own2 = own.background
                    val layout = template.layouts.getValue(shape)
                    val where = "$family ${shape.word} on ${ground.name.lowercase()} with a ${button.name.lowercase()} button"
                    assertEquals(own.shapes.size, layout.shapes.size, where)
                    own.shapes.zip(layout.shapes).forEach { (before, after) ->
                        fun expected(color: String) = if (color == own2) brandRef(ground) else brandRef(button.toRole())
                        assertEquals(before.fill?.color?.let(::expected), after.fill?.color, "$where ${before.slot} fill")
                        assertEquals(
                            before.fill?.gradient?.stops?.map { expected(it.color) },
                            after.fill?.gradient?.stops?.map { it.color },
                            "$where ${before.slot} gradient"
                        )
                        assertEquals(
                            before.fill?.gradient?.stops?.map { it.opacity },
                            after.fill?.gradient?.stops?.map { it.opacity },
                            "$where ${before.slot} stop opacities"
                        )
                        assertEquals(
                            before.stroke?.let { expected(it.color) },
                            after.stroke?.color,
                            "$where ${before.slot} stroke"
                        )
                    }
                    assertEquals(
                        own.hero?.stroke?.let { brandRef(button.toRole()) },
                        layout.hero?.stroke?.color,
                        "$where picture outline"
                    )
                    assertTrue(
                        layout.colors().all { it == brandRef(ground) || it == brandRef(button.toRole()) },
                        "$where colors ${layout.colors()}"
                    )
                }
            }
    }

    @Test
    fun `the recolored wide and strip keep every box, size, weight, shape, point and the drop order of the family's layout`() {
        for (family in planFamilyIds)
            for ((ground, button) in recolorings(family)) {
                val template = compiled(planOn(family, ground, button))

                for (shape in bannerShapes) {
                    val own = familyLayout(family, shape)
                    val layout = template.layouts.getValue(shape)
                    val where = "$family ${shape.word} on ${ground.name.lowercase()} with a ${button.name.lowercase()} button"
                    assertEquals(
                        own.shapes.map { it.copy(fill = null, stroke = null) },
                        layout.shapes.map { it.copy(fill = null, stroke = null) },
                        "$where shapes"
                    )
                    assertEquals(own.hero?.copy(stroke = null), layout.hero?.copy(stroke = null), "$where picture")
                    assertEquals(own.logo, layout.logo, "$where logo")
                    assertEquals(own.dropOrder, layout.dropOrder, "$where drop order")
                    assertEquals(own.badge?.copy(fill = "", textColor = ""), layout.badge?.copy(fill = "", textColor = ""), "$where badge")
                    assertEquals(
                        own.stacks.map { stack -> stack.copy(items = stack.items.map { it.copy(style = it.style.copy(color = ""), cta = it.cta?.copy(fill = "", textColor = "")) }) },
                        layout.stacks.map { stack -> stack.copy(items = stack.items.map { it.copy(style = it.style.copy(color = ""), cta = it.cta?.copy(fill = "", textColor = "")) }) },
                        "$where stacks"
                    )
                }
            }
    }

    @Test
    fun `the badge of a recolored wide takes the landscape badge's color, the button's color when there is none, and the other color when it is the ground`() {
        val badge = Badge(Area(9, 0, 3, 3), BadgeStyle.CIRCLE, FillRole.PRIMARY, 0)
        // The ground is the badge's own color: it switches to the other one, with that one's text color.
        val onPrimary = compiled(planOn("diagonal", Role.PRIMARY, FillRole.ACCENT, badge))
            .layouts
            .getValue(AspectClass.WIDE)
            .badge
        assertEquals(brandRef(Role.ACCENT), assertNotNull(onPrimary).fill)
        assertEquals(textOn(Role.ACCENT), onPrimary.textColor)
        // The badge's color is not the ground: it keeps it.
        val onSurface = compiled(planOn("diagonal", Role.SURFACE, FillRole.ACCENT, badge))
            .layouts
            .getValue(AspectClass.WIDE)
            .badge
        assertEquals(brandRef(Role.PRIMARY), assertNotNull(onSurface).fill)
        assertEquals(textOn(Role.PRIMARY), onSurface.textColor)
        // No badge in the landscape: the button's color, and none where the ground is that color.
        val none = checkNotNull(builtInPlan("arch")).withShape(AspectClass.LANDSCAPE) { it.copy(background = Role.INK, badge = null, panels = emptyList(), picture = null, button = it.button.copy(color = FillRole.ACCENT)) }
        val ofButton = compiled(none).layouts.getValue(AspectClass.WIDE).badge
        assertEquals(brandRef(Role.ACCENT), assertNotNull(ofButton).fill)
        assertEquals(textOn(Role.ACCENT), ofButton.textColor)
        // The strip has no badge in any family.
        for (family in planFamilyIds) assertEquals(
            null,
            compiled(planOn(family, Role.INK, FillRole.ACCENT, badge)).layouts.getValue(AspectClass.STRIP).badge,
            family
        )
    }

    @Test
    fun `a landscape whose words sit on the secondary color, which has no text color, leaves the family's layout as it is`() {
        for (family in planFamilyIds)
            for (shape in bannerShapes) {
                val landscape = checkNotNull(builtInPlan(family))
                    .layouts.landscape
                    .copy(background = Role.SECONDARY, panels = emptyList(), picture = null)
                val own = familyLayout(family, shape)
                assertSame(own, bannerLayout(own, landscape), "$family ${shape.word}")
            }
    }

    @Test
    fun `the same plan gives the same wide and strip bytes twice, and a plan on another ground gives other bytes than the family's`() {
        val plan = planOn("fullbleed", Role.INK, FillRole.PRIMARY)
        assertEquals(encodeTemplate(compiled(plan, "made-a")), encodeTemplate(compiled(plan, "made-a")))
        val family = checkNotNull(builtInPlan("fullbleed"))
        assertNotEquals(encodeTemplate(compiled(family, "made-a")), encodeTemplate(compiled(plan, "made-a")))

        for (shape in bannerShapes)
            assertNotEquals(
                familyLayout("fullbleed", shape),
                compiled(plan).layouts.getValue(shape),
                shape.word
            )
    }

    @Test
    fun `every recolored wide and strip passes the template checks and builds every wide and strip size with the longest copy, in both example brands and both languages, with every word of the color of what it sits on`() = runBlocking {
        val formats = builtInFormats().filter { aspectClassOf(it) in bannerShapes }
        assertTrue(formats.size >= 4, "the presets have ${formats.size} wide and strip sizes")
        var builds = 0

        for (family in planFamilyIds)
            for ((ground, button) in recolorings(family)) {
                val template = compiled(planOn(family, ground, button))
                assertEquals(emptyList(), templateProblems(template), "$family ${ground.name.lowercase()} ${button.name.lowercase()}")

                for (brand in listOf(migasol, larkwell))
                    for (locale in listOf("en", "es-MX"))
                        for (format in formats) {
                            val copy = limitCopy(brand.content(brand.products.first(), locale).copy(hero = "hero/proof"))
                            val where = "$family ${ground.name.lowercase()} ${button.name.lowercase()} ${brand.id} $locale ${format.id}"
                            val document = assertIs<BuildResult.Built>(buildDocument(template, format, copy, brand.tokens, exampleFonts), where).document
                            builds++

                            for (layer in document.layers)
                                when (layer) {
                                    is Layer.Text -> if (layer.slot != null) assertEquals(
                                        textOn(ground),
                                        layer.color,
                                        "$where ${layer.id}"
                                    )
                                    is Layer.Cta -> {
                                        assertEquals(textOn(button.toRole()), layer.textColor, "$where ${layer.id} label")
                                        assertEquals(
                                            brandRef(button.toRole()),
                                            (layer.fill as Fill.Solid).color,
                                            "$where ${layer.id} fill"
                                        )
                                    }
                                    is Layer.Badge -> assertEquals(
                                        (layer.fill as Fill.Solid).color.let { textOn(roleOf(it)) },
                                        layer.textColor,
                                        "$where ${layer.id}"
                                    )
                                    is Layer.Shape -> assertTrue(
                                        layer.colors().all { it == brandRef(ground) || it == brandRef(button.toRole()) },
                                        "$where ${layer.id}"
                                    )
                                    else -> {}
                                }
                        }
            }

        assertTrue(builds > 0)
    }

    @Test
    fun `a landscape button with an area of its own in the color of the words' ground takes the other color in the wide and strip`() = runBlocking {
        val formats = builtInFormats().filter { aspectClassOf(it) in bannerShapes }
        var builds = 0

        for (family in planFamilyIds)
            for (x in buttons) {
                val other = if (x == FillRole.PRIMARY) FillRole.ACCENT else FillRole.PRIMARY
                val ground = x.toRole()
                val rest = other.toRole()
                val where = "$family words on ${x.name.lowercase()}"
                val plan = checkNotNull(builtInPlan(family)).withShape(AspectClass.LANDSCAPE) {
                    it.copy(
                        background = rest,
                        picture = null,
                        panels = listOf(Panel(PanelShape.RECT, it.text.area, ground, MAX_OPACITY, false)),
                        button = it.button.copy(color = x, area = Area(6, 10, 3, 1))
                    )
                }
                assertEquals(emptyList(), checkPlan(plan), "$where plan")
                val template = compiled(plan)
                assertEquals(emptyList(), templateProblems(template), "$where template")

                for (shape in bannerShapes) {
                    val own = familyLayout(family, shape)
                    val layout = template.layouts.getValue(shape)
                    val at = "$where ${shape.word}"
                    assertEquals(brandRef(ground), layout.background, "$at background")

                    for (item in layout.stacks.flatMap { it.items })
                        item.cta?.let { cta ->
                            assertEquals(brandRef(rest), cta.fill, "$at button fill")
                            assertEquals(textOn(rest), cta.textColor, "$at button label")
                            assertEquals(textOn(rest), item.style.color, "$at button style")
                        }

                    assertEquals(own.shapes.size, layout.shapes.size, at)
                    fun expected(color: String) = if (color == own.background) brandRef(ground) else brandRef(rest)
                    own.shapes.zip(layout.shapes).forEach { (before, after) ->
                        assertEquals(before.fill?.color?.let(::expected), after.fill?.color, "$at ${before.slot} fill")
                        assertEquals(
                            before.fill?.gradient?.stops?.map { expected(it.color) },
                            after.fill?.gradient?.stops?.map { it.color },
                            "$at ${before.slot} gradient"
                        )
                        assertEquals(
                            before.stroke?.let { expected(it.color) },
                            after.stroke?.color,
                            "$at ${before.slot} stroke"
                        )
                    }
                    assertEquals(
                        own.hero?.stroke?.let { brandRef(rest) },
                        layout.hero?.stroke?.color,
                        "$at picture outline"
                    )
                    assertTrue(
                        layout.colors().all { it == brandRef(ground) || it == brandRef(rest) },
                        "$at colors ${layout.colors()}"
                    )
                }

                for (brand in listOf(migasol, larkwell))
                    for (locale in listOf("en", "es-MX"))
                        for (format in formats) {
                            val copy = limitCopy(brand.content(brand.products.first(), locale).copy(hero = "hero/proof"))
                            assertIs<BuildResult.Built>(
                                buildDocument(template, format, copy, brand.tokens, exampleFonts),
                                "$where ${brand.id} $locale ${format.id}"
                            )
                            builds++
                        }
            }

        assertTrue(builds > 0)
    }

    @Test
    fun `every recolored wide and strip passes the proof under both example campaigns`() = runBlocking {
        for (family in planFamilyIds)
            for ((ground, button) in recolorings(family)) {
                val template = compiled(planOn(family, ground, button))

                for (brand in listOf(migasol, larkwell))
                    assertEquals(
                        emptyList(),
                        proveTemplate(template, proofCampaignOf(brand)).problems,
                        "$family ${ground.name.lowercase()} ${button.name.lowercase()} ${brand.id}"
                    )
            }
    }

    private fun roleOf(color: String): Role = Role.entries.first { brandRef(it) == color }

    private fun Layer.Shape.colors(): List<String> = buildList {
        when (val f = fill) {
            is Fill.Solid -> add(f.color)
            is Fill.Linear -> f.stops.forEach { add(it.color) }
            null -> {}
        }

        stroke?.let { add(it.color) }
    }
}
