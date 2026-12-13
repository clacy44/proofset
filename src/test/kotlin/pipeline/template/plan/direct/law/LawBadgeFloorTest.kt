package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.DropKind
import io.github.clacy44.creative.pipeline.document.DroppedSlot
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.BadgeShape
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The least size the layout keeps a badge's words at; a badge in a directed plan that would be drawn under it is left out. */
private const val BADGE_FLOOR = 10.0

/** The beginning of the note a badge left out under the floor carries. */
private const val NOTE_START = "its words would be set at"

/**
 * A badge whose words would be set under the layout's floor for a badge (10 px) cannot be read; in a directed plan it is left out at
 * that size with a note in the document's list of what was left out, and a badge at the floor or over it is drawn. A round or a burst badge of a
 * directed plan is a seal, a sixth of the artboard's short side, so its words are set at the size the seal gives them and the floor judges that
 * size; any other shape is drawn at the size the plan that is not directed gives it.
 */
class LawBadgeFloorTest {
    private val brand = exampleBrands.first()
    private val base = brand.content(brand.products.first(), "en")
    private val formats: List<Format> = builtInFormats()
    private val lengths = listOf(2, 4, 6, 8, 10, 12, 14, 16, 18, 20, 22, 24)

    private fun built(template: Template, format: Format, length: Int): CreativeDocument? {
        val content = base.copy(badge = listOf("W".repeat(length)))

        return (buildDocument(template, format, content, brand.tokens, exampleFonts) as? BuildResult.Built)?.document
    }

    private fun CreativeDocument.badge(): Layer.Badge? = layers.filterIsInstance<Layer.Badge>().firstOrNull()

    private fun CreativeDocument.drawnSize(): Double? =
        badge()?.let { renderDocument(this, brand.context("en"), 1.0).metrics[it.id]?.text?.fontSize }

    private fun CreativeDocument.floorNote(): DroppedSlot? =
        origin?.dropped.orEmpty().firstOrNull { it.slot == "badge" && it.reason.startsWith(NOTE_START) }

    @Test
    fun `a badge set under 10 px in a plan that is not directed is left out with a note in a directed one, and one at 10 px or over is kept`() {
        val diagonal = checkNotNull(builtInTemplate("diagonal"))
        var under = 0
        var over = 0

        for (format in formats)
            for (length in lengths) {
                val plain = built(diagonal, format, length) ?: continue
                val directed = built(diagonal.copy(directed = true), format, length) ?: continue
                val size = plain.drawnSize() ?: continue
                val seal = plain.badge()?.shape.let { it == BadgeShape.CIRCLE || it == BadgeShape.BURST }
                val note = directed.floorNote()
                val drawn = directed.drawnSize()
                val where = "${format.id} ${length} letters at ${size} px"

                if (note != null) {
                    under++

                    assertTrue(directed.badge() == null, "$where: not drawn")
                    assertEquals(DropKind.NO_ROOM, note.kind, where)
                    assertTrue(note.reason.endsWith("under the 10 px they are read at"), note.reason)

                    if (!seal)
                        assertTrue(size < BADGE_FLOOR, "$where: a badge that is not a seal is judged at the size it has")
                } else if (drawn != null) {
                    over++

                    assertTrue(drawn >= BADGE_FLOOR - 0.01, "$where: drawn at $drawn px")

                    if (!seal)
                        assertEquals(size, drawn, "$where: drawn as before")
                } else {
                    assertTrue(seal, "$where: only a seal, set smaller than the plan that is not directed sets it, is left out here for another reason")
                    assertTrue(directed.origin?.dropped.orEmpty().any { it.slot == "badge" }, "$where: left out with its reason")
                }
            }

        assertTrue(under > 5, "positive control: some badges would be set under the floor ($under)")
        assertTrue(over > 5, "positive control: some badges are set at or over it ($over)")
    }

    @Test
    fun `no badge of the four references is drawn under 10 px, and one that would be is left out with its note`() {
        var noted = 0
        var drawn = 0

        for (reference in referenceDirections) {
            val template = referenceTemplate(reference)

            for (format in formats)
                for (length in lengths) {
                    val document = built(template, format, length) ?: continue
                    val size = document.drawnSize()

                    if (size != null) {
                        drawn++
                        assertTrue(size >= BADGE_FLOOR - 0.01, "${reference.file} ${format.id} ${length} letters: drawn at ${size} px")
                    }

                    if (document.floorNote() != null)
                        noted++
                }
        }

        assertTrue(drawn > 20, "positive control: badges are drawn ($drawn)")
        assertTrue(noted > 0, "positive control: some badge of the four references is left out under the floor")
    }
}
