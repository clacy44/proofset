package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.ShapeSpec
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** How far, in px, a length written to three decimals may be from the length it was computed from. */
private const val ROUNDING = 0.01

/** The width, in px, the tests give a button's box: what a button hugs at its largest size. */
private const val BUTTON_WIDTH = 150.0

/**
 * The transform that gives the photograph of a wide banner or a strip the plan wrote a larger share ([withWrittenShare]), the words moved to the logo's side
 * ([withWordsToLogoSide]) and the shares tried ([writtenShares]), at the layout level, on the live plans' templates: a wide banner with its photograph on the right (the logo at the left)
 * and on the left (the logo at the right), and a strip with its photograph on the left.
 */
class WrittenBannerRoomTest {
    private fun templateOf(name: String): Template {
        val stored = Files.readString(Path.of("src/test/resources/layout-live/$name.json"))
        val plan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(stored, PlanForm.STORED), name).value

        return assertIs<PlanResult.Ok<Template>>(compilePlan(plan, name)).value
    }

    private val photographRight = templateOf("live-strideon-diagonal-surge").layouts.getValue(AspectClass.WIDE)
    private val photographLeft = templateOf("live-strideon-full-trail-poster").layouts.getValue(AspectClass.WIDE)
    private val stripLeft = templateOf("live-summer-refresh-full-frame-tide").layouts.getValue(AspectClass.STRIP)
    private val billboard = frameOf(builtInFormats().first { it.id == "billboard" })
    private val leaderboard = frameOf(builtInFormats().first { it.id == "leaderboard" })

    private fun Double.rounded(): Double = (this * 100).roundToInt() / 100.0

    private fun ClassLayout.window(frame: Frame) = frame.box(checkNotNull(hero).box)

    private fun ClassLayout.boxOf(id: String, frame: Frame) = frame.box(stacks.first { it.id == id }.box)

    @Test
    fun `the photograph's own share is read from a window at a side edge that runs the full height`() {
        assertEquals(4 / 12.0, assertNotNull(photographRight.ownPictureShare(billboard)), 1e-6)
        assertEquals(4 / 12.0, assertNotNull(photographLeft.ownPictureShare(billboard)), 1e-6)
        assertEquals(2 / 12.0, assertNotNull(stripLeft.ownPictureShare(leaderboard)), 1e-6)

        val window = checkNotNull(photographRight.hero)
        val shortened = photographRight.copy(hero = window.copy(box = window.box.copy(h = "0.5h")))
        val asked = photographRight.copy(hero = window.copy(box = window.box.copy(aspect = 1.0)))
        val inside = photographRight.copy(hero = window.copy(box = window.box.copy(x = "0.3w", w = "0.4w")))

        assertNull(shortened.ownPictureShare(billboard), "a window that does not run the full height")
        assertNull(asked.ownPictureShare(billboard), "a window with an aspect")
        assertNull(inside.ownPictureShare(billboard), "a window that stands at no edge")
        assertNull(photographRight.copy(hero = null).ownPictureShare(billboard), "a layout with no window")
    }

    @Test
    fun `the shares run from the widest down in steps of five percent to the last above the photograph's own`() {
        assertEquals(listOf(0.50, 0.45, 0.40, 0.35), writtenShares(4 / 12.0, AspectClass.WIDE).map { it.rounded() })
        assertEquals(listOf(0.40, 0.35, 0.30, 0.25, 0.20), writtenShares(2 / 12.0, AspectClass.STRIP).map { it.rounded() })
        assertEquals(emptyList(), writtenShares(0.50, AspectClass.WIDE))
        assertEquals(listOf(0.50), writtenShares(0.45, AspectClass.WIDE).map { it.rounded() })
    }

    @Test
    fun `a wide banner with its photograph on the right has the window widened and every column cut back to the air before it`() {
        val widened = assertNotNull(photographRight.withWrittenShare(0.45, billboard, AspectClass.WIDE, null))
        val window = widened.window(billboard)
        val edge = 0.55 * billboard.width - EDGE_AIR * billboard.width

        assertEquals(0.55 * billboard.width, window.x, ROUNDING)
        assertEquals(0.45 * billboard.width, window.width, ROUNDING)
        assertEquals(0.0, window.y, ROUNDING)
        assertEquals(billboard.height, window.height, ROUNDING)
        assertEquals(photographRight.hero?.tone, widened.hero?.tone)
        assertEquals(photographRight.hero?.focusX, widened.hero?.focusX)
        assertEquals(photographRight.hero?.zoom, widened.hero?.zoom)
        assertEquals(photographRight.logo, widened.logo)
        assertEquals(photographRight.shapes, widened.shapes)
        assertEquals(photographRight.seam, widened.seam)

        for (stack in widened.stacks) {
            val box = billboard.box(stack.box)
            val was = billboard.box(photographRight.stacks.first { it.id == stack.id }.box)

            assertTrue(box.x + box.width <= edge + ROUNDING, "${stack.id} ends at ${box.x + box.width}, past the edge $edge")
            assertEquals(was.x, box.x, ROUNDING)
            assertEquals(was.y, box.y, ROUNDING)
            assertEquals(was.height, box.height, ROUNDING)
        }
    }

    @Test
    fun `a wide banner with its photograph on the left has the window from the frame's edge and every column cut back from the air after it`() {
        val widened = assertNotNull(photographLeft.withWrittenShare(0.40, billboard, AspectClass.WIDE, null))
        val window = widened.window(billboard)
        val edge = 0.40 * billboard.width + EDGE_AIR * billboard.width

        assertEquals(0.0, window.x, ROUNDING)
        assertEquals(0.40 * billboard.width, window.width, ROUNDING)

        for (stack in widened.stacks) {
            val box = billboard.box(stack.box)
            val was = billboard.box(photographLeft.stacks.first { it.id == stack.id }.box)

            assertTrue(box.x >= edge - ROUNDING, "${stack.id} starts at ${box.x}, before the edge $edge")
            assertEquals(was.x + was.width, box.x + box.width, ROUNDING)
        }
    }

    @Test
    fun `a strip with its photograph on the left holds the button at its column's edge on the logo's side and starts the words after the photograph`() {
        val widened = assertNotNull(stripLeft.withWrittenShare(0.35, leaderboard, AspectClass.STRIP, BUTTON_WIDTH))
        val edge = 0.35 * leaderboard.width + EDGE_AIR * leaderboard.width
        val buttonWas = stripLeft.boxOf("cta", leaderboard)
        val button = widened.boxOf("cta", leaderboard)

        assertEquals(0.35 * leaderboard.width, widened.window(leaderboard).width, ROUNDING)
        assertEquals(buttonWas.x + buttonWas.width, button.x + button.width, ROUNDING)
        assertTrue(button.width <= BUTTON_WIDTH + 1.0 + ROUNDING, "the button's column is ${button.width} px wide")

        for (id in listOf("main", "legal")) {
            val words = widened.boxOf(id, leaderboard)

            assertTrue(words.x >= edge - ROUNDING, "$id starts at ${words.x}, before the edge $edge")
            assertEquals(button.x - BUTTON_AIR * leaderboard.width, words.x + words.width, ROUNDING)
        }
    }

    /** The strip as the plot writes it with the photograph on the right: the logo, the words, the button, then the photograph. */
    private fun stripRight(): ClassLayout {
        fun at(x: String, w: String, was: BoxSpec) = was.copy(x = x, w = w)

        val window = checkNotNull(stripLeft.hero)

        return stripLeft.copy(
            hero = window.copy(box = at("0.833333w", "0.166667w", window.box)),
            stacks = stripLeft.stacks.map { stack ->
                when (stack.id) {
                    "cta" -> stack.copy(box = at("0.5w", "0.333333w", stack.box))
                    else -> stack.copy(box = at("0.166667w", "0.333333w", stack.box))
                }
            }
        )
    }

    @Test
    fun `a strip with its photograph on the right holds the button against the photograph and ends the words before it`() {
        val right = stripRight()
        val widened = assertNotNull(right.withWrittenShare(0.35, leaderboard, AspectClass.STRIP, BUTTON_WIDTH))
        val edge = 0.65 * leaderboard.width - EDGE_AIR * leaderboard.width
        val button = widened.boxOf("cta", leaderboard)

        assertEquals(0.65 * leaderboard.width, widened.window(leaderboard).x, ROUNDING)
        assertEquals(edge, button.x + button.width, ROUNDING)
        assertTrue(button.width <= BUTTON_WIDTH + 1.0 + ROUNDING, "the button's column is ${button.width} px wide")

        for (id in listOf("main", "legal")) {
            val words = widened.boxOf(id, leaderboard)

            assertEquals(right.boxOf(id, leaderboard).x, words.x, ROUNDING)
            assertEquals(button.x - BUTTON_AIR * leaderboard.width, words.x + words.width, ROUNDING)
        }
    }

    @Test
    fun `a layout is left as it is when the parts stand in an order the plot does not write, a shape meets the band or the window cannot be widened`() {
        val swapped = stripRight().let { right ->
            right.copy(stacks = right.stacks.map { if (it.id == "cta") it.copy(box = it.box.copy(x = "0.166667w")) else it.copy(box = it.box.copy(x = "0.5w")) })
        }
        val band = ShapeSpec(
            slot = "panel",
            name = "Panel",
            shape = ShapeKind.RECT,
            box = BoxSpec("0.6w", "0h", "0.1w", "1h"),
            aboveHero = true
        )
        val under = band.copy(aboveHero = false)

        assertNull(swapped.withWrittenShare(0.35, leaderboard, AspectClass.STRIP, BUTTON_WIDTH), "the words nearer the photograph on its right")
        assertNull(photographRight.copy(shapes = listOf(band)).withWrittenShare(0.45, billboard, AspectClass.WIDE, null), "a shape drawn over the band")
        assertNotNull(photographRight.copy(shapes = listOf(under)).withWrittenShare(0.45, billboard, AspectClass.WIDE, null), "a shape under the photograph is covered by it")
        assertNull(photographRight.copy(hero = null).withWrittenShare(0.45, billboard, AspectClass.WIDE, null), "no window")
        assertNull(photographRight.withWrittenShare(0.75, billboard, AspectClass.WIDE, null), "a window of three quarters leaves the words no room")
    }

    @Test
    fun `the words of a wide banner run to the frame's edge on the logo's side and stay where they were on the photograph's side`() {
        val right = photographRight.withWordsToLogoSide(billboard)
        val left = photographLeft.withWordsToLogoSide(billboard)

        for (stack in right.stacks) {
            val was = billboard.box(photographRight.stacks.first { it.id == stack.id }.box)
            val box = billboard.box(stack.box)

            assertEquals(0.0, box.x, ROUNDING)
            assertEquals(was.x + was.width, box.x + box.width, ROUNDING)
        }

        for (stack in left.stacks) {
            val was = billboard.box(photographLeft.stacks.first { it.id == stack.id }.box)
            val box = billboard.box(stack.box)

            assertEquals(was.x, box.x, ROUNDING)
            assertEquals(billboard.width, box.x + box.width, ROUNDING)
        }

        assertEquals(photographRight.hero, right.hero)
    }

    @Test
    fun `a banner is written roomy only for a directed plan's wide banner from 600 px wide with the option on`() {
        val template = templateOf("live-summer-refresh-full-frame-tide")
        val formats = builtInFormats()
        val on = BuildOptions(roomyBanners = true)
        val off = BuildOptions()

        for (id in listOf("billboard", "email-banner", "web-hero")) {
            assertTrue(template.writesRoomyBanner(formats.first { it.id == id }, on), id)
            assertFalse(template.writesRoomyBanner(formats.first { it.id == id }, off), "$id with the option off, which is the default")
        }

        for (id in listOf("leaderboard", "large-leaderboard", "large-mobile-banner", "mobile-banner", "social-square", "story"))
            formats.firstOrNull { it.id == id }?.let { assertFalse(template.writesRoomyBanner(it, on), id) }

        assertFalse(template.copy(directed = false).writesRoomyBanner(formats.first { it.id == "billboard" }, on), "a plan with no direction")
    }
}
