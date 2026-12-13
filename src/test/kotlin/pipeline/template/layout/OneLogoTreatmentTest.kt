package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Artboard
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.PICTURE_WINDOW_SLOTS
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.GradientStop
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.logo.InkShare
import io.github.clacy44.creative.pipeline.render.logo.LogoInk
import io.github.clacy44.creative.pipeline.render.logo.flatGroundsUnder
import io.github.clacy44.creative.pipeline.render.logo.isReadable
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.larkwell
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import java.awt.Color
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun templateOf(name: String): Template {
    val stored = Files.readString(Path.of("src/test/resources/layout-live/$name.json"))
    val plan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(stored, PlanForm.STORED)).value

    return assertIs<PlanResult.Ok<Template>>(compilePlan(plan, name)).value
}

/** The decision before the one function: a plate where the ink cannot be read on a flat ground, and in a directed design wherever the logo's box lies over the picture's window. */
private fun beforeTheOneFunction(ink: LogoInk?, strictGrounds: List<Color>?, directed: Boolean, overPicture: Boolean): LogoTreatment {
    val unreadable = ink != null && strictGrounds != null && !isReadable(ink, strictGrounds)

    return if (unreadable || (directed && overPicture)) LogoTreatment.PLATE else LogoTreatment.BARE
}

/** Whether a logo wholly on a flat ground takes a plate by one function of the logo's ink and that ground, at every size of a design, and what a corner device keeps off. */
class OneLogoTreatmentTest {
    private val tokens = larkwell.tokens
    private val content = larkwell.content(larkwell.products.first(), "en")
    private val formats = builtInFormats().filter { it.safeArea == null }
    private val navy = Color(0x0c, 0x3b, 0x49)
    private val ownGround = LogoInk(listOf(InkShare(Color(0x0b, 0x3c, 0x49), 0.7), InkShare(Color.WHITE, 0.3)), carriesGround = true)
    private val darkInk = LogoInk(listOf(InkShare(Color(0x0a, 0x0a, 0x0e), 0.8), InkShare(Color(0xd6, 0xff, 0x1e), 0.2)), carriesGround = false)

    @Test
    fun `a logo with a ground of its own on that ground's color is bare with no ring, ink that cannot be read takes a plate, and a photograph is judged as before`() {
        for (directed in listOf(true, false))
            for (over in listOf(true, false)) {
                assertEquals(LogoTreatment.BARE, logoTreatment(ownGround, listOf(navy), directed, over), "own ground on its color, directed $directed, over the picture $over")
                assertEquals(LogoTreatment.BARE, logoTreatment(darkInk, listOf(Color(0xf4, 0xf4, 0xf0)), directed, over), "ink that reads, directed $directed, over the picture $over")
                assertEquals(LogoTreatment.PLATE, logoTreatment(darkInk, listOf(Color(0x0b, 0x0b, 0x0f)), directed, over), "ink that cannot be read, directed $directed, over the picture $over")
            }

        assertEquals(LogoTreatment.PLATE, logoTreatment(ownGround, null, directed = true, overPicture = true))
        assertEquals(LogoTreatment.BARE, logoTreatment(ownGround, null, directed = true, overPicture = false))
        assertEquals(LogoTreatment.BARE, logoTreatment(ownGround, null, directed = false, overPicture = true))
        assertEquals(LogoTreatment.PLATE, beforeTheOneFunction(ownGround, null, directed = true, overPicture = true), "control: the decision before it put a plate under a logo on its own color")
        assertNotEquals(beforeTheOneFunction(ownGround, null, directed = true, overPicture = true), logoTreatment(ownGround, listOf(navy), directed = true, overPicture = true))
    }

    @Test
    fun `a scrim that is solid where the logo stands is a flat ground there and one that lets the picture through is not`() {
        val scrim = Layer.Shape(
            id = "scrim", name = "Scrim", slot = "panel-1", x = 0.0, y = 0.0, width = 400.0, height = 100.0, shape = ShapeKind.RECT,
            fill = Fill.Linear(0.0, listOf(GradientStop(0.0, "#0c3b49", 1.0), GradientStop(0.5, "#0c3b49", 1.0), GradientStop(1.0, "#0c3b49", 0.0)))
        )
        val solid = Box(10.0, 20.0, 40.0, 20.0)
        val fading = Box(340.0, 20.0, 40.0, 20.0)

        assertNull(flatGroundsUnder(listOf(scrim), solid, tokens), "without the gradients there is no flat ground")
        assertEquals(listOf(navy.rgb), flatGroundsUnder(listOf(scrim), solid, tokens, gradients = true)?.map { it.rgb })
        assertNull(flatGroundsUnder(listOf(scrim), fading, tokens, gradients = true), "a scrim that lets the picture through is no flat ground")
    }

    private class Sized(val size: String, val plate: Boolean, val ground: String, val before: LogoTreatment, val note: String?)

    private fun sizesOf(name: String): List<Sized> {
        val template = templateOf(name)

        return formats.mapNotNull { format ->
            val document = (buildDocumentFinished(template, format, content, tokens, exampleFonts) as? BuildResult.Built)?.document ?: return@mapNotNull null
            val logoAt = document.layers.indexOfFirst { it is Layer.Logo }
            val logo = document.layers[logoAt]
            val box = Box(logo.x, logo.y, logo.width, logo.height)
            val below = document.layers.subList(0, logoAt).filter { it.slot != "logo-plate" }
            val ink = tokens.logoInks[(logo as Layer.Logo).variant]
            val flat = flatGroundsUnder(below, box, tokens, gradients = true)
            val over = document.layers.any { it is Layer.Image && it.visible && it.slot in PICTURE_WINDOW_SLOTS && box.overlaps(Box(it.x, it.y, it.width, it.height)) }
            val key = flat?.map { it.rgb and 0xffffff }?.sorted()?.joinToString("/") { "%06x".format(it) } ?: "photograph"

            Sized(format.id, document.layers.any { it.slot == "logo-plate" }, key, beforeTheOneFunction(ink, flatGroundsUnder(below, box, tokens), directed = true, overPicture = over), document.origin?.logoNote)
        }
    }

    @Test
    fun `at every size of a design the logo on one flat ground has one treatment, and the decision before the one function differed at some size`() {
        val sizes = sizesOf("live-larkwell-deep-scrim-corner")
        val flat = sizes.filter { it.ground != "photograph" }.groupBy { it.ground }
        val faults = flat.filter { (_, onIt) -> onIt.map { it.plate }.distinct().size > 1 }.map { (ground, onIt) -> "$ground: " + onIt.joinToString { it.size + "=" + it.plate } }
        val onNavy = flat.getValue("0c3b49")

        assertEquals(emptyList(), faults)
        assertTrue(onNavy.size >= 10, "positive control: the logo stands on the navy panel at ${onNavy.size} sizes")
        assertTrue(onNavy.none { it.plate }, "the logo on the navy panel is bare at every size")
        assertTrue(sizes.count { it.ground == "photograph" && it.plate } >= 3, "positive control: the logo on the photograph takes its plate at ${sizes.count { it.ground == "photograph" && it.plate }} sizes")
        val differed = sizes.filter { (it.before == LogoTreatment.PLATE) != it.plate }
        assertTrue(differed.size >= 3, "control: the decision before the one function drew a plate at sizes that are bare now: ${differed.map { it.size }}")
        assertTrue(differed.all { it.note == LOGO_BARE_NOTE }, "the origin says that the plan's plate was left out at ${differed.filter { it.note != LOGO_BARE_NOTE }.map { it.size }}")
    }

    /** The pixels, among those of [device] drawn alone, that are inked inside [box]. */
    private fun inkedIn(device: CreativeDocument, box: Box, context: RenderContext): Int {
        val image = renderDocument(device, context, 1.0).image
        var inked = 0

        for (y in max(0, box.y.toInt())..min(image.height - 1, (box.y + box.height).toInt()))
            for (x in max(0, box.x.toInt())..min(image.width - 1, (box.x + box.width).toInt()))
                if (image.getRGB(x, y) ushr 24 > 0) inked++

        return inked
    }

    private fun deviceInk(name: String, options: BuildOptions, where: MutableList<String> = mutableListOf()): Pair<Int, Int> {
        val template = templateOf(name)
        val context = RenderContext(tokens, exampleFonts, { null }, Locale.ENGLISH)
        var checked = 0
        var inked = 0

        for (format in formats) {
            val document = (buildDocumentWith(template, format, content, tokens, exampleFonts, options) as? BuildResult.Built)?.document ?: continue
            val plate = document.layers.firstOrNull { it.slot == "logo-plate" } ?: continue
            val devices = document.layers.filter { it is Layer.Shape && it.visible && (it.slot ?: "").startsWith("rider-") && !(it.slot ?: "").endsWith("outline") }

            if (devices.isEmpty())
                continue

            val air = CLEARANCE * min(format.width, format.height)
            val kept = Box(plate.x - air, plate.y - air, plate.width + 2 * air, plate.height + 2 * air)
            val alone = CreativeDocument(artboard = Artboard(document.artboard.width, document.artboard.height, null, document.artboard.safeArea), layers = devices)
            checked++
            val here = inkedIn(alone, kept, context)

            if (here > 0)
                where += "$name ${format.id}: $here px from ${devices.map { it.slot }}, plate ${plate.x.toInt()},${plate.y.toInt()} ${plate.width.toInt()}x${plate.height.toInt()}"

            inked += here
        }

        return checked to inked
    }

    @Test
    fun `no pixel of a corner device lies inside the plate and its air at any size that draws both, and with the rule off some pixel does`() {
        var checked = 0
        var withRule = 0
        var withoutRule = 0
        val where = mutableListOf<String>()
        val reached = mutableListOf<String>()

        // Dots are drawn only on a ground the build knows, so with the rule off it is the strokes of the two summer designs that reach a plate, at the narrowest sizes.
        for (name in listOf("live-larkwell-warm-arc-script", "live-larkwell-deep-scrim-corner", "live-summer-refresh-angled-brush-cut", "live-summer-refresh-strip")) {
            val on = deviceInk(name, BuildOptions(), where)
            val off = deviceInk(name, BuildOptions().withoutPlateKeepOff(), reached)
            checked += on.first
            withRule += on.second
            withoutRule += off.second
        }

        assertTrue(checked >= 3, "positive control: a device and a plate are drawn together at $checked sizes")
        assertEquals(0, withRule, "inked pixels of a corner device inside a plate and its air: $where")
        assertTrue(withoutRule > 0 && reached.size >= 2, "control: with the rule off the devices ink $withoutRule pixels inside the plates, at ${reached.size} sizes: $reached")
    }
}
