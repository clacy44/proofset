package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.seam.cornerFitted
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.product.breakoutReferences
import io.github.clacy44.creative.pipeline.template.product.breakoutRun
import io.github.clacy44.creative.pipeline.template.splitExamples
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * An outline of a seam's rider that lies for more than half its length inside the product's box is not drawn at that size, and the origin says so in one
 * sentence; it is no left-out entry, so the lists of what was left out are what they were before the rule. An outline that is mostly clear of the product is taken out as well where
 * the product would still cut it, by the rule of lines and dots, which is not this rule's and is told in the device note.
 */
@Tag("slow")
class OutlineUnderProductTest {
    private val red = "ref-5-red"
    private val redRun by lazy { breakoutRun(red, Style.GEOMETRIC) }

    private fun outlinesOf(layers: List<Layer>): List<Layer.Shape> = layers.filterIsInstance<Layer.Shape>().filter { Regex("rider-\\d+-outline(-\\d+)?").matches(it.slot.orEmpty()) }

    /** The sizes of the red reference whose outline lies for more than half its length under the product (measured before the rule: 0.51 to 0.97 of it). */
    private val under = mapOf(
        "social-square" to "square",
        "social-portrait" to "portrait",
        "widescreen" to "widescreen",
        "medium-rectangle" to "medium",
        "large-rectangle" to "large",
        "half-page" to "half",
        "wide-skyscraper" to "wide",
        "skyscraper" to "skyscraper"
    )

    @Test
    fun `the outline under the product is not drawn and the origin says so, and one that is mostly clear stays with no note`() {
        for (format in redRun.formats) {
            val document = redRun.build(format)
            val note = document.origin?.outlineNote

            if (format.id in under) {
                assertEquals(emptyList(), outlinesOf(document.layers).map { it.slot }, "${format.id}: no outline is drawn under the product")
                assertTrue(note != null && note.endsWith("draws no outline on the seam: the product stands over it.") && note.startsWith("The "), "${format.id}: the note is '$note'")
            } else
                assertNull(note, "${format.id}: nothing was taken out, so no note")
        }

        val kept = listOf("story", "social-landscape").map { id -> redRun.formats.first { it.id == id } }

        // Where the product stands over less than half of the outline this rule says nothing; a line the product would cut at all is taken out by the rule of lines and dots
        // (DeviceStrength.kt), which tells it in the device note.
        for (format in kept) {
            val document = redRun.build(format)
            val device = document.origin?.deviceNote.orEmpty()

            assertNull(document.origin?.outlineNote, "control, ${format.id}: this rule says nothing where the outline is mostly clear")
            assertEquals(emptyList(), outlinesOf(document.layers).map { it.slot }, "control, ${format.id}: the line the product would cut is not drawn")
            assertTrue(device.contains("leaves out the seam's outline: the product would stand over it and cut it in pieces."), "control, ${format.id}: the device note is '$device'")
        }
    }

    /**
     * The lists of what was left out in each size of both references, as the build left them before the rule; the bold half page no longer leaves rider 2 out, since
     * a corner stroke that does not fit slides along its edge and is told as moved (seam/CornerSlide.kt), which is not this rule's. A stroke that moved to another corner is
     * listed too, with the reason "its stroke was moved ... it is not left out", and is drawn: the bold large rectangle's rider-1 is one. The bold half
     * page, wide-skyscraper and skyscraper list no reason: earlier builds had moved rider-1 (half page) and rider-2 (skyscrapers) to the corner another rider's stroke stands in,
     * and drew it in that stroke's own box, hiding it (as at the portrait, where rider-1 moved onto rider-2). A move now takes only a corner that no placed stroke stands in and no
     * other rider's swath asks for (seam/CornerFit.kt): the portrait, the half page and both skyscrapers list no moved stroke, and no rider's stroke lies on another's. Two later rules
     * moved a list each: a frame under 100 px high draws no eyebrow (LayoutStacks.kt, [EYEBROW_SMALL_REASON]), so the leaderboards and the mobile banner list the eyebrow, and the leaderboards
     * keep the subheadline the one-line headline's room allows; and a legal line whose own column is too low takes the missing height from the gap above it ([BuildOptions.legalRoom]), so the
     * large rectangle of the red reference and the medium and large rectangles of the flash keep it (and the flash's large rectangle keeps rider 1).
     */
    private val leftOut = mapOf(
        "ref-5-red" to mapOf(
            "social-square" to listOf("badge"), "social-portrait" to listOf("badge"), "story" to listOf("badge"), "social-landscape" to listOf("badge"),
            "widescreen" to listOf("badge"), "medium-rectangle" to listOf("badge", "legal"), "large-rectangle" to listOf("badge"),
            "leaderboard" to listOf("badge", "eyebrow", "legal"), "large-leaderboard" to listOf("badge", "eyebrow", "legal"), "billboard" to listOf("badge"),
            "half-page" to listOf("badge"), "wide-skyscraper" to listOf("badge"), "skyscraper" to listOf("badge"),
            "mobile-banner" to listOf("badge", "eyebrow", "subheadline", "legal"), "large-mobile-banner" to listOf("badge", "subheadline", "legal"),
            "web-hero" to listOf("badge", "subheadline"), "email-banner" to listOf("badge", "subheadline")
        ),
        "ref-3-flash" to mapOf(
            "social-square" to emptyList(), "social-portrait" to emptyList(), "story" to listOf("badge"), "social-landscape" to emptyList(),
            "widescreen" to emptyList(), "medium-rectangle" to emptyList(), "large-rectangle" to emptyList(),
            "leaderboard" to listOf("badge", "eyebrow", "legal"), "large-leaderboard" to listOf("badge", "eyebrow", "legal"), "billboard" to emptyList(),
            "half-page" to listOf("badge"), "wide-skyscraper" to listOf("badge"), "skyscraper" to listOf("badge"),
            "mobile-banner" to listOf("badge", "eyebrow", "subheadline", "legal"), "large-mobile-banner" to listOf("subheadline", "legal"),
            "web-hero" to listOf("subheadline"), "email-banner" to listOf("subheadline")
        )
    )

    @Test
    fun `the lists of what was left out are what they were before the rule, in every size of both references, and the bold one draws no outline to lose`() {
        for ((file, style) in breakoutReferences) {
            val run = breakoutRun(file, style)

            for (format in run.formats) {
                val document = run.build(format)
                val origin = checkNotNull(document.origin)

                assertEquals(leftOut.getValue(file).getValue(format.id), origin.dropped.map { it.slot }, "$file ${format.id}: what was left out")
                assertEquals(emptyList(), origin.squeezed.map { it.slot }, "$file ${format.id}: what was squeezed")

                if (format.height < SMALL_FRAME_HEIGHT)
                    assertTrue(origin.dropped.any { it.slot == "eyebrow" && it.reason == EYEBROW_SMALL_REASON }, "$file ${format.id}: a frame under 100 px high draws no eyebrow and says so")

                if (file == "ref-3-flash")
                    assertNull(origin.outlineNote, "flash ${format.id}: no outline, so no note")
            }
        }
    }

    @Test
    fun `control, without the room the legal line takes from the gap above it, the three sizes that keep it leave it out as they did`() {
        val before = listOf(
            Triple("ref-5-red", "large-rectangle", listOf("badge", "legal")),
            Triple("ref-3-flash", "medium-rectangle", listOf("legal")),
            Triple("ref-3-flash", "large-rectangle", listOf("legal", "rider-1"))
        )

        for ((file, id, expected) in before) {
            val run = breakoutRun(file, breakoutReferences.toMap().getValue(file))
            val format = run.formats.first { it.id == id }
            val built = assertIs<BuildResult.Built>(
                buildDocumentWith(run.accepted.template, format, splitExamples.first().content("en"), exampleBrands.first().tokens, exampleFonts, BuildOptions().withoutLegalRoom()),
                "$file $id"
            )

            assertEquals(expected, checkNotNull(built.document.origin).dropped.map { it.slot }, "$file $id: what was left out without the legal line's room")
            assertTrue(leftOut.getValue(file).getValue(id) != expected, "$file $id: the legal line's room changes this size's list")
        }
    }

    /** The swath strokes of [layers] with the rider each belongs to. */
    private fun strokesOf(layers: List<Layer>): List<Pair<String, Layer.Shape>> = layers.filterIsInstance<Layer.Shape>().mapNotNull { layer ->
        Regex("(rider-\\d+)-swath-\\d+").matchEntire(layer.slot.orEmpty())?.let { it.groupValues[1] to layer }
    }

    @Test
    fun `no stroke of one rider lies wholly on a stroke of another, in any size of both references, so that none is hidden under another`() {
        var checked = 0

        for ((file, style) in breakoutReferences) {
            val run = breakoutRun(file, style)

            // The wide banner and the strip keep the marks they always had (cornerFitted): their riders may share a corner by design.
            for (format in run.formats.filter { cornerFitted(aspectClassOf(it.width, it.height)) }) {
                val strokes = strokesOf(run.build(format).layers)

                for ((index, first) in strokes.withIndex())
                    for (second in strokes.drop(index + 1).filter { it.first != first.first }) {
                        val a = first.second
                        val b = second.second
                        val same = Math.abs(a.x - b.x) < 1.0 && Math.abs(a.y - b.y) < 1.0 && Math.abs(a.width - b.width) < 1.0 && Math.abs(a.height - b.height) < 1.0

                        assertTrue(!same, "$file ${format.id}: ${a.slot} and ${b.slot} stand in the same box (${a.x}, ${a.y}, ${a.width}, ${a.height}): the later hides the earlier")
                        checked++
                    }
            }
        }

        assertTrue(checked >= 10, "positive control: pairs of strokes of different riders were compared: $checked")
    }
}
