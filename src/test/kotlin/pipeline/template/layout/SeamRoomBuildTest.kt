package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.DropKind
import io.github.clacy44.creative.pipeline.document.DroppedSlot
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.seam.STROKE_MOVED
import io.github.clacy44.creative.pipeline.template.layout.seam.leftOut
import io.github.clacy44.creative.pipeline.template.limitCopy
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.product.BreakoutRun
import io.github.clacy44.creative.pipeline.template.product.breakoutReferences
import io.github.clacy44.creative.pipeline.template.product.breakoutRun
import io.github.clacy44.creative.pipeline.template.product.buildUnroomed
import io.github.clacy44.creative.pipeline.template.splitExamples
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * The words give a loud cut-out's product room at the seam ([roomedAtSeam]): at a size where the second build is kept the product stands across by
 * more, no text is under [ROOM_WORDS_KEEP] of its size, and the same slots are left out; where it is not kept, or the product does not cross, the document
 * is the one built without it.
 */
@Tag("slow")
class SeamRoomBuildTest {
    private val runs = mutableMapOf<String, BreakoutRun>()

    private fun runOf(file: String, style: Style): BreakoutRun = runs.getOrPut(file + style) { breakoutRun(file, style) }

    private fun formatOf(run: BreakoutRun, id: String): Format = run.formats.first { it.id == id }

    private fun overhangOf(document: CreativeDocument): Double {
        val images = document.layers.filterIsInstance<Layer.Image>()
        val window = layerBox(images.first { it.slot == "backdrop" })
        val product = layerBox(images.first { it.slot == "product" })

        return max(max(window.x - product.x, product.x + product.width - window.x - window.width), max(window.y - product.y, product.y + product.height - window.y - window.height))
    }

    private fun wordSizes(document: CreativeDocument): Map<String, Double> = document.layers.mapNotNull {
        when (it) {
            is Layer.Text -> it.slot?.let { slot -> slot to it.fontSize }
            is Layer.Cta -> it.slot?.let { slot -> slot to it.fontSize }
            else -> null
        }
    }.toMap()

    /**
     * The sizes where the second build is kept for the references: the red cut's portrait and the flash's half page, landscape and email banner. The flash's medium rectangle is not among them: its legal line keeps
     * its room there, which gives the photograph's window one more column, so the product stands inside the window and the words have nothing to give it.
     */
    private val taken = listOf(
        Triple("ref-5-red", Style.GEOMETRIC, "social-portrait"),
        Triple("ref-3-flash", Style.BOLD, "half-page"),
        Triple("ref-3-flash", Style.BOLD, "social-landscape"),
        Triple("ref-3-flash", Style.BOLD, "email-banner")
    )

    @Test
    fun `where the words give room the product stands across further, with every text at nine tenths of its size or more and the same slots left out`() {
        for ((file, style, id) in taken) {
            val run = runOf(file, style)
            val format = formatOf(run, id)
            val short = minOf(format.width, format.height).toDouble()
            val before = run.buildUnroomed(format)
            val after = run.build(format)
            val where = "$file $id"

            assertTrue(overhangOf(after) >= overhangOf(before) + 0.02 * short, "$where: it crosses by ${overhangOf(after)}, before ${overhangOf(before)}")
            assertTrue(overhangOf(before) < 0.06 * short, "positive control, $where: without the room it crosses by only ${overhangOf(before)}")
            assertEquals(roomNote(format), after.origin?.roomNote, "$where: the note")
            assertEquals(before.origin?.leftOut().orEmpty(), after.origin?.leftOut().orEmpty(), "$where: the same slots are left out, the badge included (a stroke that stands in another corner is drawn, not left out)")

            for ((slot, size) in wordSizes(before))
                assertTrue((wordSizes(after)[slot] ?: 0.0) >= ROOM_WORDS_KEEP * size - 0.01, "$where: $slot is ${wordSizes(after)[slot]}, it was $size")
        }
    }

    @Test
    fun `the guard refuses a build whose headline is at 85 percent, or that drops a slot, and keeps one at 95 percent with the same slots`() {
        val run = runOf("ref-5-red", Style.GEOMETRIC)
        val format = formatOf(run, "social-portrait")
        val short = minOf(format.width, format.height).toDouble()
        val first = run.buildUnroomed(format)
        val second = run.build(format)
        val lines = seamLinesOf(run.accepted.template, format)

        fun scaled(share: Double): CreativeDocument = second.copy(layers = second.layers.map {
            if (it is Layer.Text && it.slot == "headline")
                it.copy(fontSize = wordSizes(first).getValue("headline") * share)
            else
                it
        })

        assertTrue(roomKept(first, second, lines, short), "control: the build that was kept is kept")
        assertTrue(roomKept(first, scaled(0.95), lines, short), "at 0.95 of its size the headline is kept")
        assertFalse(roomKept(first, scaled(0.85), lines, short), "at 0.85 it is refused")

        val lost = second.copy(origin = second.origin?.copy(dropped = second.origin?.dropped.orEmpty() + DroppedSlot("subheadline", "no room", DropKind.NO_ROOM)))
        assertFalse(roomKept(first, lost, lines, short), "a slot more left out is refused")

        val noBadge = second.copy(origin = second.origin?.copy(dropped = second.origin?.dropped.orEmpty().filter { it.slot != "badge" }))
        assertFalse(roomKept(first, noBadge, lines, short), "the badge that came back is a difference too: the same slots are required")
        assertFalse(roomKept(first, first, lines, short), "a build with no gain is refused")
    }

    @Test
    fun `the square keeps its plain document, or crosses further with the words kept at nine tenths`() {
        for ((file, style) in breakoutReferences) {
            val run = runOf(file, style)
            val format = formatOf(run, "social-square")
            val before = run.buildUnroomed(format)
            val after = run.build(format)

            if (after.origin?.roomNote == null)
                assertEquals(before, after, "$file: the square is the plain document")
            else {
                assertTrue(overhangOf(after) >= overhangOf(before) + 0.02 * format.width)

                for ((slot, size) in wordSizes(before))
                    assertTrue(wordSizes(after).getValue(slot) >= ROOM_WORDS_KEEP * size - 0.01, "$file: $slot at the square")
            }
        }
    }

    @Test
    fun `the longest copy is built as it was, or with the room only where every text keeps nine tenths and the same slots stay, at the square and the portrait`() {
        val limit = limitCopy(splitExamples.first().content("en"))
        val tokens = exampleBrands.first().tokens

        for ((file, style) in breakoutReferences) {
            val run = runOf(file, style)

            for (id in listOf("social-square", "social-portrait")) {
                val format = formatOf(run, id)
                val template = run.accepted.template
                val before = assertIs<BuildResult.Built>(floorUnroomed(template, format, limit, tokens, exampleFonts).second).document
                val after = assertIs<BuildResult.Built>(buildDocument(template, format, limit, tokens, exampleFonts)).document
                val short = minOf(format.width, format.height).toDouble()

                if (after.origin?.roomNote == null)
                    assertEquals(before, after, "$file $id: the limit copy is built as it was")
                else {
                    assertTrue(roomKept(before, after, seamLinesOf(template, format), short), "$file $id: the limit copy got the room, so the guard must hold")
                    assertEquals(before.origin?.dropped?.map { it.slot }, after.origin?.dropped?.map { it.slot }, "$file $id: the same slots")
                }
            }
        }
    }

    @Test
    fun `a size whose product records no reach is built as it was, and so is the plan's own reading, at every size of both references and of the calm one`() {
        val calm = runOf("ref-5-red", Style.EDITORIAL)
        val runsToCheck = breakoutReferences.map { (file, style) -> runOf(file, style) } + calm

        for (run in runsToCheck) {
            for (format in run.formats) {
                val after = run.build(format)

                if (after.origin?.roomNote == null)
                    assertEquals(run.buildUnroomed(format), after, "${format.id}: no second build was kept, so the document is the plain one")

                val reading = run.accepted.template.planReading()
                assertEquals(run.buildUnroomed(format, reading), run.build(format, reading), "${format.id}: the plan's reading never gets the room")
            }
        }

        assertNull(calm.build(formatOf(calm, "social-portrait")).origin?.roomNote, "the calm style never gets the room")
        assertNotEquals(null, runOf("ref-5-red", Style.GEOMETRIC).build(formatOf(calm, "social-portrait")).origin?.roomNote, "positive control: the loud one does")
    }

    /** The overhang in whole px before and after the room, as the report of the room gave it for the sizes where the second build is taken. */
    private val roomTable = listOf(
        Triple(Triple("ref-5-red", Style.GEOMETRIC, "social-portrait"), 44, 108),
        Triple(Triple("ref-3-flash", Style.BOLD, "social-landscape"), -27, 62),
        Triple(Triple("ref-3-flash", Style.BOLD, "half-page"), -15, 30),
        // The legal line keeps its room at this size: the window has one more column and the product stands inside it, so the second build is not taken and the overhang is the same before and after.
        Triple(Triple("ref-3-flash", Style.BOLD, "medium-rectangle"), -12, -12),
        Triple(Triple("ref-3-flash", Style.BOLD, "email-banner"), -9, 20)
    )

    @Test
    fun `the cheaper gate changes no size where the second build was taken, and the table of overhangs is the same to the pixel`() {
        for ((case, before, after) in roomTable) {
            val (file, style, id) = case
            val run = runOf(file, style)
            val format = formatOf(run, id)

            assertEquals(before, overhangOf(run.buildUnroomed(format)).toInt(), "$file $id: before")
            assertEquals(after, overhangOf(run.build(format)).toInt(), "$file $id: after")
        }
    }

    /** How many second builds [roomedAtSeam] makes at [id] of the run: the counter is the test's own. */
    private fun secondBuilds(run: BreakoutRun, id: String): Int {
        val format = formatOf(run, id)
        val content = splitExamples.first().content("en")
        val tokens = exampleBrands.first().tokens
        val template = run.accepted.template
        val first = floorUnroomed(template, format, content, tokens, exampleFonts).second
        var count = 0

        roomedAtSeam(template, format, content, tokens, exampleFonts, first) { laid, room ->
            count++
            buildWithRetries(laid, format, content, tokens, exampleFonts, bannerShare = null, options = BuildOptions(), seamRoom = room)
        }

        return count
    }

    @Test
    fun `a product that stands far inside its window is built once, and one near the seam is built twice`() {
        val red = runOf("ref-5-red", Style.GEOMETRIC)

        assertEquals(0, secondBuilds(red, "social-landscape"), "the red landscape: the product is a quarter of the window inside the seam")
        assertEquals(0, secondBuilds(red, "widescreen"), "the red widescreen")
        assertEquals(1, secondBuilds(red, "social-portrait"), "positive control: the red portrait is tried")
        assertEquals(1, secondBuilds(runOf("ref-3-flash", Style.BOLD), "half-page"), "positive control: the bold half page is tried")
    }

    @Test
    fun `the legal line follows the button and the product stands across at the flash half page, and a stroke that stands in another corner is not a slot that changed`() {
        val run = runOf("ref-3-flash", Style.BOLD)
        val format = formatOf(run, "half-page")
        val short = minOf(format.width, format.height).toDouble()
        val first = run.buildUnroomed(format)
        val second = run.build(format)
        val lines = seamLinesOf(run.accepted.template, format)
        val cta = second.layers.filterIsInstance<Layer.Cta>().first { it.slot == "cta" }
        val legal = second.layers.filterIsInstance<Layer.Text>().first { it.slot == "legal" }
        val gap = legal.y - (cta.y + cta.height)

        assertEquals(roomNote(format), second.origin?.roomNote, "the room is taken")
        // The legal line follows its words at the larger of 0.025 of the short side and the floor of 10 px, in the build that is judged as in the one that is drawn: 10.0 px at this half page, whose short side is 300 px.
        val follows = maxOf(FOLLOW_GAP * short, FOLLOW_GAP_FLOOR_PX)
        assertTrue(gap >= follows - 0.5 && gap <= follows + 1.0, "the legal line stands under the button at $follows px: ${gap} px")

        fun withDropped(entry: DroppedSlot) = second.copy(origin = second.origin?.copy(dropped = second.origin?.dropped.orEmpty() + entry))

        assertTrue(roomKept(first, withDropped(DroppedSlot("rider-1", STROKE_MOVED + "top right corner to the bottom right corner: it is not left out", DropKind.NO_ROOM)), lines, short), "a stroke moved to another corner is drawn")
        assertFalse(roomKept(first, withDropped(DroppedSlot("rider-1", "the seam's band was left out", DropKind.NO_ROOM)), lines, short), "control: a rider that is left out is a slot more")
    }
}
